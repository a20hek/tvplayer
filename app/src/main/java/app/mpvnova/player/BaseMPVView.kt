package app.mpvnova.player

import android.content.Context
import android.system.Os
import android.util.AttributeSet
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView

// Contains only the essential code needed to get a picture on the screen

abstract class BaseMPVView(
    context: Context,
    attrs: AttributeSet,
) : SurfaceView(context, attrs), SurfaceHolder.Callback {
    /**
     * Initialize libmpv.
     *
     * Call this once before the view is shown.
     */
    @Suppress("TooGenericExceptionCaught")
    fun initialize(
        filesDir: String,
        cacheDir: String,
        beforeInit: () -> Unit = {},
    ): Boolean {
        if (!MpvRuntimeOwnership.tryAcquire(this))
            return false
        ownsRuntime = true

        try {
            mpvCreate(context.applicationContext)

            for ((name, value) in lockdownOptions())
                check(mpvSetOptionString(name, value) >= 0) { "mpv refused $name" }
            // Without a config dir libass falls back to fontconfig's own lookup.
            Os.setenv("FONTCONFIG_FILE", Utils.fontsConf(context).path, true)
            mpvSetOptionString("watch-later-dir", "$filesDir/$WATCH_LATER_DIR")
            for (opt in arrayOf("gpu-shader-cache-dir", "icc-cache-dir"))
                mpvSetOptionString(opt, cacheDir)
            initOptions()
            beforeInit()

            mpvInit()

            /* set hardcoded options */
            postInitOptions()
            // could mess up VO init before surfaceCreated() is called
            mpvSetOptionString("force-window", "no")
            // need to idle at least once for playFile() logic to work
            mpvSetOptionString("idle", "once")

            holder.addCallback(this)
            observeProperties()
            return true
        } catch (error: Throwable) {
            ownsRuntime = false
            MpvRuntimeOwnership.destroyAndRelease(this) {
                runCatching { mpvDestroy() }
            }
            throw error
        }
    }

    /**
     * Deinitialize libmpv.
     *
     * Call this once before the view is destroyed.
     */
    fun destroy() {
        if (!ownsRuntime)
            return

        // Disable surface callbacks to avoid using uninitialized mpv state
        holder.removeCallback(this)

        try {
            MpvRuntimeOwnership.destroyAndRelease(this) {
                mpvDestroy()
            }
        } finally {
            ownsRuntime = false
        }
    }

    protected abstract fun initOptions()
    protected abstract fun postInitOptions()

    protected abstract fun observeProperties()

    private var filePath: String? = null
    private var ownsRuntime = false
    private var lastSurfaceWidth = -1
    private var lastSurfaceHeight = -1

    /** Set the initial file to play once ready. */
    fun playFile(filePath: String) {
        this.filePath = filePath
    }

    /** Clear any pending initial file that has not yet been sent on surface creation. */
    fun clearPendingPlayFile() {
        filePath = null
    }

    @Volatile
    private var voInUse: String? = null
    @Volatile
    private var detachedVoInUse: String? = null
    @Volatile
    private var detachedFileLocalVoActive = false

    /**
     * Sets the VO to use.
     * It is automatically disabled/enabled when the surface dis-/appears.
     */
    fun setVo(vo: String) {
        voInUse = vo
        detachedVoInUse = null
        detachedFileLocalVoActive = false
        mpvSetOptionString("vo", vo)
    }

    internal fun onStartFileSurfaceVoReset() {
        detachedVoInUse = null
        if (detachedFileLocalVoActive) {
            detachedFileLocalVoActive = false
            voInUse?.let { vo ->
                mpvSetOptionString("vo", vo)
                mpvSetPropertyString("vo", vo)
            }
        }
    }

    // Surface callbacks

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (width == lastSurfaceWidth && height == lastSurfaceHeight)
            return
        lastSurfaceWidth = width
        lastSurfaceHeight = height
        mpvSetPropertyString("android-surface-size", "${width}x$height")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Log.v(TAG, "attaching surface")
        mpvAttachSurface(holder.surface)
        // This forces mpv to render subs/osd/whatever into our surface even if it would ordinarily not
        mpvSetOptionString("force-window", "yes")

        val pendingFilePath = filePath
        if (pendingFilePath != null) {
            mpvCommand(arrayOf("loadfile", pendingFilePath))
            filePath = null
        } else {
            // We disable video output when the context disappears, enable it back
            val detachedVo = detachedVoInUse
            val configuredVo = voInUse
            if (detachedVo != null && configuredVo != null && detachedVo != configuredVo) {
                detachedFileLocalVoActive = true
            }
            val restoreVo = detachedVo ?: configuredVo
            detachedVoInUse = null
            restoreVo?.let { mpvSetPropertyString("vo", it) }
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Log.v(TAG, "detaching surface")
        lastSurfaceWidth = -1
        lastSurfaceHeight = -1
        currentVoForSurfaceRestore()?.let { detachedVoInUse = it }
        mpvSetPropertyString("vo", "null")
        mpvSetPropertyString("force-window", "no")
        // detachSurface() assumes libmpv is done using the surface; setting
        // vo=null may not wait for VO deinit on every backend.
        mpvDetachSurface()
    }

    companion object {
        private const val TAG = "mpv"
    }
}

/**
 * mpv must stay offline and run nothing but the file it is given. mpv counts http links inside a
 * playlist as safe. With its own curl client off they all go to FFmpeg, whose protocol list
 * refuses them, both when mpv opens a stream and when a demuxer opens another one.
 */
internal fun lockdownOptions(): List<Pair<String, String>> = listOf(
    "config" to "no",
    "load-scripts" to "no",
    "load-auto-profiles" to "no",
    "load-commands" to "no",
    "load-console" to "no",
    "load-context-menu" to "no",
    "load-positioning" to "no",
    "load-select" to "no",
    "load-stats-overlay" to "no",
    "osc" to "no",
    "ytdl" to "no",
    "input-ipc-server" to "",
    "load-unsafe-playlists" to "no",
    "curl-enabled" to "no",
    "stream-lavf-o" to "protocol_whitelist=[$LOCAL_PROTOCOLS]",
    "demuxer-lavf-o" to "protocol_whitelist=[$LOCAL_PROTOCOLS]",
)

private const val LOCAL_PROTOCOLS = "file,crypto,data"

private fun currentVoForSurfaceRestore(): String? {
    return mpvGetPropertyString("current-vo")
        ?.takeIf { it.isValidVoForRestore() }
        ?: mpvGetPropertyString("options/vo")
            ?.takeIf { it.isValidVoForRestore() }
}

private fun String.isValidVoForRestore(): Boolean {
    val value = trim()
    return value.isNotEmpty() && value != "null"
}
