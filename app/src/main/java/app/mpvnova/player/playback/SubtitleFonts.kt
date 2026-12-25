package app.mpvnova.player.playback

import android.annotation.SuppressLint
import android.content.Context
import app.mpvnova.player.R
import java.io.File
import java.io.IOException

/** The fonts subtitles are drawn with: the app's own, and Android's for every other alphabet. */
internal object SubtitleFonts {
    const val FAMILY = "Inter"
    private var ready = false

    /** Writes both files anew once per start, so an update can't leave old ones behind. Returns fontconfig's. */
    @Synchronized
    fun prepare(context: Context): File {
        val config = File(context.filesDir, "fonts.conf")
        if (ready) return config
        val folder = File(context.filesDir, "fonts").apply { mkdirs() }
        try {
            @SuppressLint("ResourceType") // A font is a file like any other.
            val source = context.resources.openRawResource(R.font.inter_semibold)
            source.use { font -> File(folder, "inter.ttf").outputStream().use(font::copyTo) }
            config.writeText(configFor(folder, context.cacheDir))
            ready = true
        } catch (_: IOException) {
            // Without them subtitles still show, only less nicely.
        }
        return config
    }

    private fun configFor(own: File, cache: File) = """
        <fontconfig>
        <dir>${own.path}</dir>
        <dir>/system/fonts/</dir>
        <dir>/product/fonts/</dir>
        <cachedir>${cache.path}</cachedir>
        <alias><family>serif</family><prefer><family>Noto Serif</family></prefer></alias>
        <alias><family>sans-serif</family><prefer><family>Roboto</family><family>Noto Sans</family></prefer></alias>
        <alias><family>monospace</family><prefer><family>Droid Sans Mono</family></prefer></alias>
        </fontconfig>
    """.trimIndent()
}
