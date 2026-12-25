package app.mpvnova.player

import android.content.Context
import android.content.Intent
import java.io.File

internal const val EXTRA_FILE_PATH = "app.mpvnova.player.extra.FILE_PATH"
internal const val EXTRA_FROM_START = "app.mpvnova.player.extra.FROM_START"

/** The one way into the player: a local file and where to start it. */
internal fun playerIntent(context: Context, file: File, fromStart: Boolean): Intent =
    Intent(context, PlayerActivity::class.java)
        .putExtra(EXTRA_FILE_PATH, file.absolutePath)
        .putExtra(EXTRA_FROM_START, fromStart)
