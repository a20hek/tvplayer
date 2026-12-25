package app.mpvnova.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import app.mpvnova.player.MPV_FIRE_AND_FORGET_COMMAND_ID
import app.mpvnova.player.MpvEvent
import app.mpvnova.player.MpvEventObserver
import app.mpvnova.player.MpvFormat
import app.mpvnova.player.MpvRuntimeOwnership
import app.mpvnova.player.addMpvObserver
import app.mpvnova.player.mpvAttachSurface
import app.mpvnova.player.mpvCommandAsync
import app.mpvnova.player.mpvCommandFireAndForget
import app.mpvnova.player.mpvCreate
import app.mpvnova.player.mpvDestroy
import app.mpvnova.player.mpvDetachSurface
import app.mpvnova.player.mpvGetPropertyString
import app.mpvnova.player.mpvInit
import app.mpvnova.player.mpvObserveProperty
import app.mpvnova.player.mpvSetPropertyAsync
import app.mpvnova.player.mpvSetPropertyString
import app.mpvnova.player.removeMpvObserver
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.concurrent.thread

/** How a file came to its end. */
internal class Ending(val failed: Boolean, val finished: Boolean, val positionMs: Long, val durationMs: Long)

/** What the engine tells its owner, on the main thread unless it says otherwise. */
internal interface EngineListener {
    /** Something that is shown has changed. */
    fun changed()

    /** The file and anything that plays on after it are over. */
    fun ended(ending: Ending)

    /** Before the first picture is decoded, on mpv's own thread: the tracks to start with. */
    fun choose(tracks: List<Track>): List<TrackChoice>
}

/** A track to play, or none of its [type] when [id] is null. */
internal data class TrackChoice(val type: String, val id: Int?)

/** libmpv and the one file it plays. For the main thread, except where mpv calls back. */
internal class Engine(private val context: Context, private val listener: EngineListener) : MpvEventObserver {
    private class Load(val file: File, val startMs: Long, val subtitles: List<File>)

    private val main = Handler(Looper.getMainLooper())
    private val tellChange = Runnable { if (running) listener.changed() }
    private val replies = HashMap<Long, (Boolean) -> Unit>()
    private var lastRequest = 0L
    private var running = false
    private var surfaceReady = false
    private var waiting: Load? = null
    private var seekTargetMs: Long? = null
    private var seeks = 0
    private var seekAnswered = false

    @Volatile private var clock = 0.0
    @Volatile private var length = 0.0
    @Volatile private var ending: Ending? = null
    @Volatile private var startMs = 0L

    @Volatile var tracks: List<Track> = emptyList()
        private set
    @Volatile var chapters: List<Chapter> = emptyList()
        private set
    @Volatile var audioFormat: String? = null
        private set
    @Volatile var frameRate = 0.0
        private set

    /** Whether the picture on the screen is still on its way: a file is opening, or a seek hasn't landed. */
    @Volatile private var opening = true
    @Volatile private var starved = false
    val busy: Boolean get() = opening || starved || seekTargetMs != null

    /** More than one when an .m3u list plays; such a list has no position of its own. */
    @Volatile var queueLength = 0
        private set

    val positionMs: Long get() = seekTargetMs ?: (clock * MS).toLong()
    val durationMs: Long get() = (length * MS).toLong()

    /** False while a player that is closing still holds mpv; there can only be one. */
    fun start(): Boolean {
        if (!MpvRuntimeOwnership.tryAcquire(this)) return false
        try {
            mpvCreate(context.applicationContext)
            configure(context)
            mpvInit()
        } catch (error: IllegalStateException) {
            MpvRuntimeOwnership.destroyAndRelease(this, ::mpvDestroy)
            throw error
        }
        running = true
        addMpvObserver(this)
        for ((name, format) in WATCHED) mpvObserveProperty(name, format)
        return true
    }

    /** Lets go of mpv. That can take a moment, so it happens on a thread of its own. */
    fun stop() {
        if (!running) return
        running = false
        removeMpvObserver(this)
        main.removeCallbacksAndMessages(null)
        thread(name = "mpv-close") { MpvRuntimeOwnership.destroyAndRelease(this, ::mpvDestroy) }
    }

    fun attach(surface: Surface) {
        if (!running) return
        mpvAttachSurface(surface)
        mpvSetPropertyString("vo", VIDEO_OUTPUT)
        mpvSetPropertyString("force-window", "yes")
        surfaceReady = true
        waiting?.let(::send)
    }

    fun resize(width: Int, height: Int) {
        if (running) mpvSetPropertyString("android-surface-size", "${width}x$height")
    }

    fun detach() {
        if (!running || !surfaceReady) return
        surfaceReady = false
        // Both wait until mpv has let go of the surface, which Android is about to destroy.
        mpvSetPropertyString("vo", "null")
        mpvSetPropertyString("force-window", "no")
        mpvDetachSurface()
    }

    /** Plays [file] in place of whatever plays now, with [subtitles] from beside it. */
    fun load(file: File, startMs: Long, subtitles: List<File>) {
        seekTargetMs = null
        this.startMs = startMs
        clock = startMs / MS
        length = 0.0
        opening = true
        tracks = emptyList()
        chapters = emptyList()
        ending = null
        val load = Load(file, startMs, subtitles)
        if (surfaceReady) send(load) else waiting = load
    }

    private fun send(load: Load) {
        waiting = null
        mpvCommandFireAndForget("change-list", "sub-files", "clr", "")
        load.subtitles.forEach { mpvCommandFireAndForget("change-list", "sub-files", "append", it.path) }
        set("sub-auto", if (load.subtitles.isEmpty()) "fuzzy" else "no")
        val start = "start=%.3f".format(Locale.ROOT, load.startMs / MS)
        mpvCommandFireAndForget("loadfile", load.file.path, "replace", "-1", start)
    }

    fun pause(on: Boolean) = set("pause", if (on) "yes" else "no")

    /** Goes to [ms]: exactly there for a short way, to the nearest whole picture for a long one, which is instant. */
    fun seek(ms: Long) {
        val target = ms.coerceIn(0, maxOf(0, durationMs - END_MARGIN_MS))
        val far = abs(target - positionMs) > FAR_MS
        seekTargetMs = target
        seekAnswered = false
        val number = ++seeks
        val seconds = "%.3f".format(Locale.ROOT, target / MS)
        ask("seek", seconds, if (far) "absolute+keyframes" else "absolute+exact") { done ->
            // Of several quick seeks only the newest counts.
            if (number == seeks) if (done) seekAnswered = true else seekTargetMs = null
        }
        listener.changed()
    }

    fun set(name: String, value: String) { if (running) mpvSetPropertyAsync(name, value) }

    fun select(choice: TrackChoice) = set(optionOf(choice.type), choice.id?.toString() ?: "no")

    /** Adds and selects a subtitle [file]. [done] hears whether mpv could read it. */
    fun addSubtitle(file: File, title: String, language: String, done: (Boolean) -> Unit) {
        ask("sub-add", file.path, "select", title, language, done = done)
    }

    private fun ask(vararg command: String, done: (Boolean) -> Unit) {
        val request = ++lastRequest
        replies[request] = done
        if (!running || mpvCommandAsync(request, command) < 0) main.post { reply(request, worked = false) }
    }

    private fun reply(request: Long, worked: Boolean) { replies.remove(request)?.invoke(worked) }

    private fun tell() {
        main.removeCallbacks(tellChange)
        main.post(tellChange)
    }

    /* ---------- from here on mpv calls, on its own thread ---------- */

    override fun eventProperty(property: String) {
        when (property) {
            "track-list" -> tracks = tracksFrom(mpvGetPropertyString(property))
            "chapter-list" -> chapters = chaptersFrom(mpvGetPropertyString(property))
            else -> return
        }
        tell()
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "time-pos/full" -> { clock = value; return }
            "duration/full" -> length = value
            "container-fps" -> frameRate = value
        }
        tell()
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "paused-for-cache" -> starved = value
            "idle-active" -> if (value) ending?.let { over ->
                ending = null
                main.post { if (running) listener.ended(over) }
            }
        }
        tell()
    }

    override fun eventProperty(property: String, value: Long) {
        when {
            property == "playlist-count" -> queueLength = value.toInt()
            property == "hook/on_preloaded" -> chooseTracks()
            property == "end-file-reason" -> ending = Ending(
                failed = value == ENDED_BY_ERROR, finished = value == ENDED_BY_ITSELF,
                positionMs = (clock * MS).toLong(), durationMs = durationMs,
            )
            property.startsWith(REPLY) -> property.removePrefix(REPLY).toLongOrNull()
                ?.takeIf { it != MPV_FIRE_AND_FORGET_COMMAND_ID }
                ?.let { request -> main.post { reply(request, worked = value >= 0) } }
        }
    }

    override fun eventProperty(property: String, value: String) {
        if (property == "audio-params/format") audioFormat = value
    }

    /** mpv waits for this to return, so what is set here holds before anything is decoded. */
    private fun chooseTracks() {
        val found = tracksFrom(mpvGetPropertyString("track-list")).also { tracks = it }
        for (choice in listener.choose(found)) {
            mpvSetPropertyString("file-local-options/${optionOf(choice.type)}", choice.id?.toString() ?: "no")
        }
    }

    override fun event(eventId: Int) {
        when (eventId) {
            MpvEvent.MPV_EVENT_START_FILE -> {
                audioFormat = null
                opening = true
                clock = startMs / MS
                startMs = 0
                length = 0.0
                tell()
            }
            MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                opening = false
                main.post { if (seekAnswered) seekTargetMs = null }
                tell()
            }
        }
    }

    private fun optionOf(type: String) = if (type == Track.AUDIO) "aid" else "sid"

    private companion object {
        const val MS = 1000.0
        const val FAR_MS = 60_000L

        /** Seeking to the very end would end the file. */
        const val END_MARGIN_MS = 1000L
        const val ENDED_BY_ITSELF = 0L
        const val ENDED_BY_ERROR = 4L
        const val REPLY = "command-result/"
        val WATCHED = listOf(
            "time-pos/full" to MpvFormat.MPV_FORMAT_DOUBLE,
            "duration/full" to MpvFormat.MPV_FORMAT_DOUBLE,
            "container-fps" to MpvFormat.MPV_FORMAT_DOUBLE,
            "paused-for-cache" to MpvFormat.MPV_FORMAT_FLAG,
            "idle-active" to MpvFormat.MPV_FORMAT_FLAG,
            "playlist-count" to MpvFormat.MPV_FORMAT_INT64,
            "audio-params/format" to MpvFormat.MPV_FORMAT_STRING,
            "track-list" to MpvFormat.MPV_FORMAT_NONE,
            "chapter-list" to MpvFormat.MPV_FORMAT_NONE,
        )
    }
}
