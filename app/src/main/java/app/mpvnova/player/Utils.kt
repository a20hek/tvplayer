package app.mpvnova.player

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.Settings
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.util.Log
import android.util.TypedValue
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val TAG = "mpv"
private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3_600
private const val MAX_SINGLE_DIGIT = 9
private const val SYSTEM_BRIGHTNESS_MAX = 255f
private const val MILLIS_PER_SECOND = 1_000L
private const val MILLIS_PER_SECOND_FLOAT = 1_000f
private const val MILLIS_PER_SECOND_DOUBLE = 1_000.0
private const val DEFAULT_PSC_SUB_MARGIN_Y = 34
private const val DEFAULT_PSC_SUB_FONT_SIZE = 55.0
private const val DEFAULT_PSC_SUB_BORDER_SIZE = 3.0
private val IGNORED_MOUNT_PREFIXES = listOf("/proc", "/sys", "/dev", "/apex")

/** Write the 'fonts.conf' for fontconfig. */
private fun writeFontsConf(context: Context, configFile: File): Boolean {
    val parts = mutableListOf(
        "<fontconfig>",
        // Android system fonts reside here
        "<dir>/system/fonts/</dir>",
        "<dir>/product/fonts/</dir>",
        // Point fontconfig to the right cache path so that caching works
        "<cachedir>${context.cacheDir.path}</cachedir>",
        // Conveniently there is *no* Java API to query the system default fonts, but we can
        // manually specify the font families we know Android uses and provides by default.
        // (compare to 60-latin.conf shipped with fontconfig)
        "<alias><family>serif</family>",
        "<prefer><family>Noto Serif</family></prefer>",
        "</alias>",
        "<alias><family>sans-serif</family>",
        "<prefer>",
        "<family>Roboto</family>",
        "<family>Noto Sans</family>", // other languages
        "</prefer>",
        "</alias>",
        "<alias><family>monospace</family>",
        "<prefer><family>Droid Sans Mono</family></prefer>",
        "</alias>",
        "</fontconfig>"
    )
    try {
        configFile.writeText(parts.joinToString("\n"))
        return true
    } catch (e: IOException) {
        Log.w(TAG, "Failed to write fonts.conf", e)
        return false
    }
}

private fun twoDigits(value: Int): String {
    return if (value in 0..MAX_SINGLE_DIGIT) "0$value" else value.toString()
}

@RequiresApi(Build.VERSION_CODES.N)
private object StorageVolumeResolver {
    @Suppress("DEPRECATION")
    fun collectCandidates(context: Context): Set<String> {
        val candidates = linkedSetOf<String>()
        candidates.add(Environment.getExternalStorageDirectory().absolutePath)
        runCatching {
            context.externalMediaDirs.forEach {
                if (it != null)
                    candidates.add(it.absolutePath)
            }
        }.onFailure { error ->
            Log.w(TAG, "Failed to inspect external media directories", error)
        }
        runCatching {
            File("/proc/mounts").forEachLine { line -> addProcMountCandidate(candidates, line) }
        }.onFailure { error ->
            Log.w(TAG, "Failed to inspect /proc/mounts", error)
        }
        return candidates
    }

    fun findRoot(storageManager: StorageManager, path: String): Pair<File, StorageVolume>? {
        var root = File(path)
        val vol = getStorageVolumeSafely(storageManager, root)
        if (vol == null || !vol.isReadableMounted())
            return null

        while (true) {
            val parent = root.parentFile
            if (parent == null || getStorageVolumeSafely(storageManager, parent) != vol)
                break
            root = parent
        }
        return root to vol
    }

    private fun getStorageVolumeSafely(storageManager: StorageManager, file: File): StorageVolume? {
        return try {
            storageManager.getStorageVolume(file)
        } catch (ignored: SecurityException) {
            null
        } catch (ignored: IllegalArgumentException) {
            null
        }
    }

    private fun StorageVolume.isReadableMounted(): Boolean {
        return state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
    }

    private fun addProcMountCandidate(candidates: MutableSet<String>, line: String) {
        val delimiter = line.indexOf(' ')
        if (delimiter < 0) return
        val start = delimiter + 1
        val end = line.indexOf(' ', start).takeIf { it >= 0 } ?: line.length
        val path = line.substring(start, end)
        // The rootfs mount ("/") shows up in /proc/mounts and, when
        // MANAGE_EXTERNAL_STORAGE is granted, StorageManager.getStorageVolume(/)
        // happily returns the primary volume — so "/" leaks into the list of
        // storage volumes. That breaks the picker two ways:
        //   1. File.startsWith("/") matches every absolute path, so "/"
        //      always wins as the "preferred volume" and the picker lands
        //      at filesystem root showing just ".." (see screenshot bug).
        //   2. Even after fixing the prefix match, "/" would still appear
        //      as a confusing entry in the multi-volume chooser popup.
        // Skip it outright.
        if (path == "/") return
        if (!IGNORED_MOUNT_PREFIXES.any { path.startsWith(it) }) {
            candidates.add(path)
        }
    }
}

/**
 * Sets the inset listener for the given view so that system bars are simply avoided by padding.
 * Note that this will modify the view's padding and probably leave ugly empty space at the top
 * (if using an action bar).
 */
fun handleInsetsAsPadding(view: View) {
    data class Padding(val left: Int, val top: Int, val right: Int, val bottom: Int)
    var originalPadding: Padding? = null
    ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
        val i = insets.getInsets(WindowInsetsCompat.Type.systemBars())
        // yes, really
        val orig = originalPadding ?: Padding(
            view.paddingLeft,
            view.paddingTop,
            view.paddingRight,
            view.paddingBottom
        ).also { originalPadding = it }
        view.setPadding(
            orig.left + i.left,
            orig.top + i.top,
            orig.right + i.right,
            orig.bottom + i.bottom
        )
        insets
    }
}

@RequiresApi(Build.VERSION_CODES.N)
private fun storageVolumeDisplayName(volume: StorageVolume, context: Context, root: File): String {
    val label = runCatching {
        volume.getDescription(context).trim()
    }.getOrDefault("").ifEmpty { root.path }
    val mountId = root.name
    return if (volume.isPrimary || mountId.isEmpty() || label.contains(mountId, ignoreCase = true)) {
        label
    } else {
        "$label ($mountId)"
    }
}

@Suppress("TooManyFunctions")
internal object Utils {
    /** Rewritten on every start, so an app or system update can't leave an old one behind. */
    @Synchronized
    fun prepareSubtitleFonts(context: Context) {
        if (!fontsReady) fontsReady = writeFontsConf(context, fontsConf(context))
    }

    private var fontsReady = false

    fun fontsConf(context: Context): File = File(context.filesDir, "fonts.conf")

    fun convertDp(context: Context, dp: Float): Int {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                context.resources.displayMetrics).toInt()
    }

    fun prettyTime(d: Int, sign: Boolean = false): String {
        val duration = abs(d)
        val hours = duration / SECONDS_PER_HOUR
        val minutes = duration % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
        val seconds = duration % SECONDS_PER_MINUTE
        val formatted = if (hours == 0)
            "${twoDigits(minutes)}:${twoDigits(seconds)}"
        else
            "$hours:${twoDigits(minutes)}:${twoDigits(seconds)}"

        return if (sign)
            (if (d >= 0) "+" else "-") + formatted
        else
            formatted
    }

    fun getScreenBrightness(activity: Activity): Float? {
        val lp = activity.window.attributes
        if (lp.screenBrightness >= 0f)
            return lp.screenBrightness

        // read system pref: https://stackoverflow.com/questions/4544967/#answer-8114307
        // (doesn't work with auto-brightness mode)
        val resolver = activity.contentResolver
        return try {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS) / SYSTEM_BRIGHTNESS_MAX
        } catch (e: Settings.SettingNotFoundException) {
            Log.d(TAG, "System brightness setting is not available", e)
            null
        }
    }

    data class StoragePath(val path: File, val description: String)

    @RequiresApi(Build.VERSION_CODES.N)
    fun getStorageVolumes(context: Context): List<StoragePath> {
        val list = mutableListOf<StoragePath>()
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager

        for (path in StorageVolumeResolver.collectCandidates(context)) {
            val (root, volume) = StorageVolumeResolver.findRoot(storageManager, path) ?: continue
            if (!list.any { it.path == root }) {
                list.add(StoragePath(root, storageVolumeDisplayName(volume, context, root)))
            }
        }
        return list
    }

    class AudioMetadata {
        @Volatile
        var mediaTitle: String? = null
            private set
        @Volatile
        var mediaArtist: String? = null
            private set
        @Volatile
        var mediaAlbum: String? = null
            private set

        /** callback for properties of type <code>MPV_FORMAT_NONE</code> */
        fun update(property: String): Boolean {
            if (property == "metadata") {
                // If we observe individual keys libmpv won't notify us once they become
                // unavailable, so we observe "metadata" and read both keys on trigger.
                val nextArtist = mpvGetPropertyString("metadata/by-key/Artist")
                val nextAlbum = mpvGetPropertyString("metadata/by-key/Album")
                if (nextArtist == mediaArtist && nextAlbum == mediaAlbum) return false
                mediaArtist = nextArtist
                mediaAlbum = nextAlbum
                return true
            }
            return false
        }

        /** callback for properties of type <code>MPV_FORMAT_STRING</code> */
        fun update(property: String, value: String): Boolean {
            if (property != "media-title" || mediaTitle == value) return false
            mediaTitle = value
            return true
        }
    }

    /**
     * Helper class that keeps much more state than <code>AudioMetadata</code>, in order to facilitate
     * updating a media session.
     * @see MediaSession
     */
    class PlaybackStateCache {
        val meta = AudioMetadata()
        @Volatile
        var cachePause = false
            private set
        @Volatile
        var pause = false
            private set
        /** playback position in ms */
        @Volatile
        var position = -1L
            private set
        /** duration in ms */
        @Volatile
        var duration = 0L
            private set
        /** Estimated end of demuxer-buffered data in milliseconds, not cache-fill percent. */
        @Volatile
        var bufferedPosition = 0L
            private set
        @Volatile
        var playlistPos = 0
            private set
        @Volatile
        var playlistCount = 0
            private set
        @Volatile
        var speed = 1f
            private set
        @Volatile
        var sid = -1
            private set
        @Volatile
        var secondarySid = -1
            private set
        @Volatile
        var aid = -1
            private set
        @Volatile
        var vid = -1
            private set
        @Volatile
        var hwdecCurrent = ""
            private set
        @Volatile
        var currentVo = ""
            private set
        @Volatile
        var videoIsImage: String? = null
            private set
        @Volatile
        var subDelay = 0.0
            private set
        @Volatile
        var secondarySubDelay = 0.0
            private set
        @Volatile
        var audioDelay = 0.0
            private set
        @Volatile
        var subMarginY = DEFAULT_PSC_SUB_MARGIN_Y
            private set
        @Volatile
        var subFontSize = DEFAULT_PSC_SUB_FONT_SIZE
            private set
        @Volatile
        var subBorderSize = DEFAULT_PSC_SUB_BORDER_SIZE
            private set
        @Volatile
        var keepOpen = "no"
            private set
        @Volatile
        var eofReached = false
            private set

        /** playback position in seconds */
        val positionSec get() = (position / MILLIS_PER_SECOND).toInt()
        /** duration in seconds */
        val durationSec get() = (duration / MILLIS_PER_SECOND_FLOAT).roundToInt()

        fun setSidOptimistic(id: Int) {
            sid = id
        }

        fun setSecondarySidOptimistic(id: Int) {
            secondarySid = id
        }

        fun setAidOptimistic(id: Int) {
            aid = id
        }

        fun setAudioDelayOptimistic(seconds: Double) {
            if (seconds.isFinite()) audioDelay = seconds
        }

        fun setSubDelayOptimistic(seconds: Double) {
            if (seconds.isFinite()) subDelay = seconds
        }

        fun setSecondarySubDelayOptimistic(seconds: Double) {
            if (seconds.isFinite()) secondarySubDelay = seconds
        }

        /** callback for properties of type <code>MPV_FORMAT_NONE</code> */
        @Synchronized
        fun update(property: String): Boolean {
            when (property) {
                "demuxer-cache-time" -> bufferedPosition = 0L
                "sid" -> sid = -1
                "secondary-sid" -> secondarySid = -1
                "aid" -> aid = -1
                "vid" -> vid = -1
                "hwdec-current" -> hwdecCurrent = ""
                "current-vo" -> currentVo = ""
                "current-tracks/video/image" -> videoIsImage = null
                "eof-reached" -> eofReached = false
            }
            return meta.update(property)
        }

        /** callback for properties of type <code>MPV_FORMAT_STRING</code> */
        @Synchronized
        fun update(property: String, value: String): Boolean {
            if (meta.update(property, value)) return true
            if (property == "speed") {
                val next = value.toFloatOrNull()
                val changed = next != null && next != speed
                if (changed) speed = next
                return changed
            }
            updateCachedStringProperty(property, value)
            return false
        }

        private fun updateCachedStringProperty(property: String, value: String) {
            when (property) {
                "sid" -> sid = value.toIntOrNull() ?: -1
                "secondary-sid" -> secondarySid = value.toIntOrNull() ?: -1
                "aid" -> aid = value.toIntOrNull() ?: -1
                "vid" -> vid = value.toIntOrNull() ?: -1
                "hwdec-current" -> hwdecCurrent = value
                "current-vo" -> currentVo = value
                "current-tracks/video/image" -> videoIsImage = value
                "keep-open" -> keepOpen = value
            }
        }

        /** callback for properties of type <code>MPV_FORMAT_FLAG</code> */
        @Synchronized
        fun update(property: String, value: Boolean): Boolean {
            return when (property) {
                "pause" -> {
                    if (pause == value) return false
                    pause = value
                    true
                }
                "paused-for-cache" -> {
                    if (cachePause == value) return false
                    cachePause = value
                    true
                }
                "eof-reached" -> {
                    eofReached = value
                    false
                }
                else -> false
            }
        }

        /** callback for properties of type <code>MPV_FORMAT_INT64</code> */
        @Synchronized
        fun update(property: String, value: Long): Boolean {
            return when (property) {
                "time-pos" -> {
                    val next = value * MILLIS_PER_SECOND
                    if (position == next) {
                        false
                    } else {
                        position = next
                        true
                    }
                }
                "playlist-pos" -> {
                    val next = value.toInt()
                    if (playlistPos == next) {
                        false
                    } else {
                        playlistPos = next
                        true
                    }
                }
                "playlist-count" -> {
                    val next = value.toInt()
                    if (playlistCount == next) {
                        false
                    } else {
                        playlistCount = next
                        true
                    }
                }
                "sub-margin-y" -> {
                    subMarginY = value.toInt()
                    false
                }
                else -> false
            }
        }

        /** callback for properties of type <code>MPV_FORMAT_DOUBLE</code> */
        fun update(property: String, value: Double): Boolean {
            return when (property) {
                "time-pos/full" -> {
                    position = value.times(MILLIS_PER_SECOND_DOUBLE).coerceAtLeast(0.0).toLong()
                    false
                }
                "duration/full" -> synchronized(this) {
                    val next = ceil(value * MILLIS_PER_SECOND_DOUBLE).coerceAtLeast(0.0).toLong()
                    if (duration == next) {
                        false
                    } else {
                        duration = next
                        true
                    }
                }
                "demuxer-cache-time" -> {
                    bufferedPosition = if (value.isFinite())
                        (value * MILLIS_PER_SECOND_DOUBLE).coerceAtLeast(0.0).toLong() else 0L
                    false
                }
                "sub-delay" -> {
                    subDelay = if (value.isFinite()) value else 0.0
                    false
                }
                "secondary-sub-delay" -> {
                    secondarySubDelay = if (value.isFinite()) value else 0.0
                    false
                }
                "audio-delay" -> {
                    audioDelay = if (value.isFinite()) value else 0.0
                    false
                }
                "sub-font-size" -> {
                    if (value.isFinite()) subFontSize = value
                    false
                }
                "sub-border-size" -> {
                    if (value.isFinite()) subBorderSize = value
                    false
                }
                else -> false
            }
        }

        /** reset playback data when a file ends */
        @Synchronized
        fun eof() {
            position = -1L
            duration = 0L
            bufferedPosition = 0L
            eofReached = false
        }

        private val publishLock = Any()
        private val mediaMetadataBuilder = MediaMetadata.Builder()
        private val playbackStateBuilder = PlaybackState.Builder()
        private var publishedSession: MediaSession? = null
        private var publishedMetadata: MetadataSnapshot? = null
        private var publishedActive: Boolean? = null
        private var publishedState: PublishedPlaybackState? = null

        private data class MetadataSnapshot(
            val album: String?,
            val artist: String?,
            val title: String?,
            val duration: Long,
        )

        private data class PlaybackSnapshot(
            val metadata: MetadataSnapshot,
            val stateInt: Int,
            val actions: Long,
            val position: Long,
            val speed: Float,
        )

        private data class PublishedPlaybackState(
            val stateInt: Int,
            val actions: Long,
            val speed: Float,
            val position: Long,
        )

        @Synchronized
        private fun captureSnapshot(): PlaybackSnapshot {
            val stateInt = when {
                position < 0 || duration <= 0 -> PlaybackState.STATE_NONE
                cachePause -> PlaybackState.STATE_BUFFERING
                pause -> PlaybackState.STATE_PAUSED
                else -> PlaybackState.STATE_PLAYING
            }
            var actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_PAUSE
            if (duration > 0) actions = actions or PlaybackState.ACTION_SEEK_TO
            if (playlistCount > 1) {
                actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SKIP_TO_NEXT
            }
            val metadata = MetadataSnapshot(
                meta.mediaAlbum,
                meta.mediaArtist,
                meta.mediaTitle,
                duration.takeIf { it > 0 } ?: -1,
            )
            return PlaybackSnapshot(metadata, stateInt, actions, position, speed)
        }

        private fun buildMediaMetadata(metadata: MetadataSnapshot): MediaMetadata {
            return with (mediaMetadataBuilder) {
                putText(MediaMetadata.METADATA_KEY_ALBUM, metadata.album)
                putText(MediaMetadata.METADATA_KEY_ARTIST, metadata.artist)
                putLong(MediaMetadata.METADATA_KEY_DURATION, metadata.duration)
                putText(MediaMetadata.METADATA_KEY_TITLE, metadata.title)
                build()
            }
        }

        private fun buildPlaybackState(snapshot: PlaybackSnapshot): PlaybackState {
            return with (playbackStateBuilder) {
                setState(snapshot.stateInt, snapshot.position, snapshot.speed)
                setActions(snapshot.actions)
                build()
            }
        }

        fun write(session: MediaSession) {
            val snapshot = captureSnapshot()
            // Keep MediaSession Binder IPCs outside the state lock so mpv's event thread never stalls.
            synchronized(publishLock) {
                val sameSession = publishedSession === session
                if (!sameSession || publishedMetadata != snapshot.metadata) {
                    session.setMetadata(buildMediaMetadata(snapshot.metadata))
                    publishedSession = session
                    publishedMetadata = snapshot.metadata
                }
                val active = snapshot.stateInt != PlaybackState.STATE_NONE
                if (!sameSession || publishedActive != active) {
                    session.isActive = active
                    publishedActive = active
                }
                val prev = publishedState
                val stateChanged = !sameSession ||
                    prev == null ||
                    prev.stateInt != snapshot.stateInt ||
                    prev.actions != snapshot.actions ||
                    prev.speed != snapshot.speed ||
                    kotlin.math.abs(snapshot.position - prev.position) >= MILLIS_PER_SECOND
                if (stateChanged) {
                    session.setPlaybackState(buildPlaybackState(snapshot))
                    publishedState = PublishedPlaybackState(
                        snapshot.stateInt, snapshot.actions, snapshot.speed, snapshot.position,
                    )
                }
            }
        }
    }
}
