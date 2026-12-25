package app.mpvnova.player

import android.content.Context
import android.content.SharedPreferences

/** The app's one settings file. */
internal object Preferences {
    fun of(context: Context): SharedPreferences =
        context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
}
