package app.mpvnova.player

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import app.mpvnova.player.ui.StorageAccess

/** Asks Android for the right to read the drives. Must be made before the activity starts. */
internal class StoragePermission(private val activity: ComponentActivity, onAnswer: () -> Unit) : StorageAccess {
    private val question =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswer() }

    override val granted: Boolean
        get() = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager() -> true
            // Up to Android 12 the older permission opens videos and the subtitles beside them as well.
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2 -> ContextCompat.checkSelfPermission(
                activity, Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            else -> false
        }

    override fun ask() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return askOldWay()
        val app = Uri.fromParts("package", activity.packageName, null)
        val opened = open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app)) ||
            open(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        if (opened) return
        // Some TVs leave both pages out.
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) askOldWay()
        else open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app))
    }

    private fun askOldWay() = question.launch(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun open(page: Intent): Boolean = try {
        activity.startActivity(page)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
