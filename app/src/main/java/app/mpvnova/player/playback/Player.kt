package app.mpvnova.player.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.core.content.edit
import app.mpvnova.player.LocalMedia
import app.mpvnova.player.Preferences
import app.mpvnova.player.SubtitleCache
import app.mpvnova.player.WatchHistory
import app.mpvnova.player.library.Library
import app.mpvnova.player.library.Title
import app.mpvnova.player.library.Video
import app.mpvnova.player.library.describeVideo
import app.mpvnova.player.library.sameLanguage
import app.mpvnova.player.library.titlesOf
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.Executors

internal const val PREF_PLAY_NEXT = "play_next_episode"
internal const val PREF_SKIP_SECONDS = "skip_seconds"
private const val DEFAULT_SKIP = "10"
private const val MS_PER_SECOND = 1000L

/** What shows a [Player]. */
internal interface PlayerScreen {
    /** Something has changed: paused or not, the length, the tracks. */
    fun changed()

    /** Another video was opened. */
    fun opened()

    /** There is nothing more to play. [failed] when the video could not be played at all, or not to its end. */
    fun leave(failed: Boolean)
}

/** Plays one video after the other, and remembers how far each was watched and with which tracks. */
internal class Player(private val context: Context, private val screen: PlayerScreen) : EngineListener {
    private val engine = Engine(context, this)
    private val sound = Sound(context, pause = { setPaused(it) }, route = { applySoundDelay() })
    private val session = RemoteSession(context, this)
    private val preferences = Preferences.of(context)
    private val main = Handler(Looper.getMainLooper())
    private val disk = Executors.newSingleThreadExecutor { Thread(it, "open").apply { isDaemon = true } }
    private val keepPlace = object : Runnable {
        override fun run() {
            if (!paused) savePlace()
            main.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    @Volatile private var choices = Choices()

    private var closed = false

    /** Whether the engine plays [video] yet, and still does. Until then it tells about the video before. */
    private var hasPlace = false
    private var startsAtMs = 0L

    /** Subtitles from the internet, which are gone once this closes. */
    private val downloads = mutableSetOf<File>()

    lateinit var video: Video
        private set
    lateinit var title: Title
        private set
    var paused = false
        private set

    /** Whether the video is off the screen. It pauses then, and nothing starts it again until it's back. */
    var away = false
        set(value) {
            field = value
            if (value) setPaused(true)
        }
    var speed = 1.0
        private set
    var textSize = TextSize.of(preferences)
        private set

    val positionMs: Long get() = if (hasPlace) engine.positionMs else startsAtMs
    val durationMs: Long get() = if (hasPlace) engine.durationMs else 0L
    val busy: Boolean get() = !hasPlace || engine.busy
    val frameRate: Double get() = engine.frameRate
    val chapters: List<Chapter> get() = if (hasPlace) engine.chapters else emptyList()
    val skipMs: Long = (preferences.getString(PREF_SKIP_SECONDS, DEFAULT_SKIP)?.toLongOrNull() ?: 10) * MS_PER_SECOND

    val next: Video? get() = beside(1)
    val previous: Video? get() = beside(-1)

    /** Whether the next episode starts by itself. Saying no holds for the episode being watched. */
    var goesOn = true
        get() = field && next != null && preferences.getBoolean(PREF_PLAY_NEXT, true)

    private fun beside(step: Int): Video? =
        title.takeIf { it.isShow }?.let { it.videos.getOrNull(it.videos.indexOf(video) + step) }

    /** False while the last player is still closing. */
    fun start(): Boolean = engine.start().also { if (it) main.postDelayed(keepPlace, SAVE_EVERY_MS) }

    fun close() {
        closed = true
        savePlace()
        main.removeCallbacksAndMessages(null)
        session.close()
        sound.close()
        engine.detach()
        engine.stop()
        downloads.forEach(SubtitleCache::release)
        disk.shutdown()
    }

    fun attach(surface: Surface) = engine.attach(surface)
    fun resize(width: Int, height: Int) = engine.resize(width, height)
    fun detach() = engine.detach()

    /** Plays the file at [path], from where it was left unless [fromStart]. */
    fun open(path: String, fromStart: Boolean) {
        WatchHistory.load(context)
        val known = Library.shelf.titleOf(path)
        val alone by lazy { titlesOf(listOf(describeVideo(path, 0L, numbered = false))).first() }
        title = known ?: alone
        open(title.videos.first { it.path == path }, fromStart)
    }

    fun open(video: Video, fromStart: Boolean = false) {
        savePlace()
        hasPlace = false
        this.video = video
        goesOn = true
        paused = away
        startsAtMs = WatchHistory[video.path]?.takeIf { it.isUnderway && !fromStart }?.positionMs ?: 0L
        // The disk may have to wake up, which takes a while.
        onDisk({
            choices = SavedChoices.of(context, title.id)
            LocalMedia.resolve(video.path, LocalMedia.VIDEO_EXTENSIONS)?.let { it to matchingLocalSubtitleFiles(it) }
        }) { found ->
            if (video === this.video) {
                if (found == null) screen.leave(failed = true) else load(found.first, found.second)
            }
        }
        screen.opened()
    }

    /** Runs [work] aside and hands what it finds to [then], unless this has closed by then. */
    private fun <T> onDisk(work: () -> T, then: (T) -> Unit) = disk.execute {
        val found = work()
        main.post { if (!closed) then(found) }
    }

    private fun load(file: File, beside: List<File>) {
        // Sound that is passed on untouched can only be played at its own speed, and mpv decides that on opening.
        if (context.audioPassthroughConfigured()) changeSpeed(1.0)
        engine.set("sub-delay", seconds(choices.subtitleDelayMs))
        applySoundDelay()
        engine.load(file, startsAtMs, beside)
        hasPlace = true
        engine.pause(paused)
        sound.follow(!paused)
        session.opened()
    }

    fun setPaused(on: Boolean) {
        if (on) savePlace()
        if (paused == on || (away && !on)) return
        paused = on
        engine.pause(on)
        sound.follow(!on)
        changed()
    }

    fun seek(ms: Long) = engine.seek(ms)

    /** Notes where the video is, unless an .m3u list plays, whose parts have no place of their own. */
    private fun savePlace() {
        if (hasPlace && durationMs > 0 && engine.queueLength <= 1) {
            WatchHistory.record(context, video.path, positionMs, durationMs, completed = false)
        }
    }

    /* ---------- tracks ---------- */

    val sounds: List<Track> get() = engine.tracks.filter { it.type == Track.AUDIO }
    val subtitles: List<Track> get() = engine.tracks.filter { it.type == Track.SUBTITLE }

    /** What to call [track] in a menu. */
    fun nameOf(track: Track): String = nameOf(track, engine.tracks, downloads.map { it.path }.toSet())

    fun chooseSound(track: Track) {
        if (context.audioPassthroughConfigured()) changeSpeed(1.0)
        engine.select(TrackChoice(Track.AUDIO, track.id))
        remember(choices.copy(audio = saved(track, engine.tracks)))
    }

    /** Null turns subtitles off. */
    fun chooseSubtitle(track: Track?) {
        engine.select(TrackChoice(Track.SUBTITLE, track?.id))
        val own = preferences.getString(PREF_SUBTITLE_LANGUAGE, DEFAULT_LANGUAGE).orEmpty().substringBefore(',')
        if (sounds.any { it.selected && sameLanguage(it.lang, own) }) {
            // Whoever turns them off for sound they understand won't want them for the next film either.
            preferences.edit { putBoolean(PREF_NO_SUBTITLES_FOR_OWN_LANGUAGE, track == null) }
            engine.set("subs-with-matching-audio", if (track == null) "forced" else "yes")
        }
        if (downloads.none { it.path == track?.file }) remember(choices.copy(subtitle = saved(track, engine.tracks)))
    }

    /** Shows a subtitle that was just downloaded. [done] hears whether it could be read. */
    fun addSubtitle(file: File, language: String, done: (Boolean) -> Unit) {
        downloads += file
        engine.addSubtitle(file, "Online", language) { worked ->
            if (!worked) {
                downloads -= file
                SubtitleCache.discard(file)
            }
            done(worked)
        }
    }

    private fun remember(changed: Choices) {
        choices = changed
        SavedChoices.save(context, title.id, changed)
    }

    /** On mpv's thread. */
    override fun choose(tracks: List<Track>): List<TrackChoice> = choices.of(tracks)

    /* ---------- fine tuning ---------- */

    var subtitleDelayMs: Int
        get() = choices.subtitleDelayMs
        set(value) {
            remember(choices.copy(subtitleDelayMs = value))
            engine.set("sub-delay", seconds(value))
        }

    var soundDelayMs: Int
        get() = sound.delayMs
        set(value) {
            sound.delayMs = value
            applySoundDelay()
        }

    private fun applySoundDelay() {
        engine.set("audio-delay", seconds(sound.delayMs))
    }

    private fun seconds(ms: Int): String = (ms / MS_PER_SECOND.toDouble()).toString()

    /** False when the sound is passed on untouched, which leaves no say in its speed. */
    fun changeSpeed(value: Double): Boolean {
        val allowed = value == 1.0 || !isSpdifAudioFormat(engine.audioFormat)
        if (allowed) {
            speed = value
            engine.set("speed", value.toString())
        }
        return allowed
    }

    fun changeTextSize(size: TextSize) {
        textSize = size
        preferences.edit { putInt(PREF_TEXT_SIZE, size.ordinal) }
        engine.set("sub-scale", size.scale.toString())
    }

    /** Moves subtitles above the controls, or hides them behind a panel. */
    fun place(subtitles: SubtitlePlace) {
        engine.set("sub-visibility", if (subtitles == SubtitlePlace.HIDDEN) "no" else "yes")
        engine.set("sub-pos", if (subtitles == SubtitlePlace.RAISED) RAISED_PERCENT else "100")
    }

    /* ---------- what the engine says ---------- */

    override fun changed() {
        session.update()
        screen.changed()
    }

    override fun ended(ending: Ending) {
        savePlace()
        hasPlace = false
        if (!ending.finished) return screen.leave(ending.failed)
        val over = video
        val missing = ending.durationMs - ending.positionMs
        onDisk({ missing > MISSING_MS && !isReadable(over.file) }) { pulledOut ->
            if (video === over) if (pulledOut) screen.leave(failed = true) else finished(ending.durationMs)
        }
    }

    private fun finished(lengthMs: Long) {
        val following = next
        WatchHistory.record(context, video.path, lengthMs, lengthMs, completed = true)
        if (goesOn && following != null) open(following) else screen.leave(failed = false)
    }

    private companion object {
        const val SAVE_EVERY_MS = 30_000L
        const val RAISED_PERCENT = "75"

        /** How much of a video may be missing at its end without wondering why. */
        const val MISSING_MS = 10_000L
    }
}

/** To mpv, a drive that is pulled out looks like the end of the file. */
private fun isReadable(file: File): Boolean = try {
    RandomAccessFile(file, "r").use {
        it.seek(maxOf(0, it.length() - 1))
        it.read() >= 0
    }
} catch (_: IOException) {
    false
}

internal enum class SubtitlePlace { NORMAL, RAISED, HIDDEN }
