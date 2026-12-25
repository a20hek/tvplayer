package app.mpvnova.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.ContextCompat
import java.io.File

internal const val EXTRA_FILE_PATH = "app.mpvnova.player.extra.FILE_PATH"
internal const val EXTRA_FROM_START = "app.mpvnova.player.extra.FROM_START"

/** The one way from the shell into the player: a local file and where to start it. */
internal object ShellPlaybackLauncher {
    fun intentFor(context: Context, file: File, playFromStart: Boolean): Intent =
        Intent(context, MPVActivity::class.java)
            .putExtra(EXTRA_FILE_PATH, file.absolutePath)
            .putExtra(EXTRA_FROM_START, playFromStart)
}

internal fun Int.dpToPx(context: Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

internal fun Float.dpToPx(context: Context): Int =
    (this * context.resources.displayMetrics.density).toInt()

internal fun Context.colorFromRes(resId: Int): Int = ContextCompat.getColor(this, resId)

internal fun Bundle.putShellState(state: ShellUiState) {
    putString("shell_main_section", state.mainSection.name)
    putInt("shell_active_settings_category", state.activeSettingsCategory?.index ?: -1)
    putString("shell_focus_zone", state.focusZone.name)
    putInt("shell_settings_depth", state.settingsSubFragmentDepth)
    putInt("shell_storage_depth", state.storageDirectoryDepth)
}

internal fun Bundle.readShellState(): ShellUiState? {
    val sectionName = getString("shell_main_section") ?: return null
    val mainSection = runCatching { MainSection.valueOf(sectionName) }.getOrDefault(MainSection.RECENT)
    val categoryIndex = getInt("shell_active_settings_category", -1)
    val activeCategory = if (mainSection == MainSection.SETTINGS && categoryIndex >= 0) {
        SettingsCategory.fromIndexOrNull(categoryIndex)
    } else {
        null
    }
    val zoneName = getString("shell_focus_zone")
    val focusZone = zoneName?.let { runCatching { FocusZone.valueOf(it) }.getOrNull() }
        ?: FocusZone.RAIL
    return ShellUiState(
        mainSection = mainSection,
        activeSettingsCategory = activeCategory,
        focusZone = focusZone,
        settingsSubFragmentDepth = if (activeCategory != null) getInt("shell_settings_depth", 0) else 0,
        storageDirectoryDepth = getInt("shell_storage_depth", 0),
    )
}
