package app.mpvnova.player.library

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.annotation.RequiresApi
import java.io.File

/** A drive, and the name Android gives it. */
internal data class Drive(val path: String, val name: String, val removable: Boolean)

/** The TV's own storage and every drive plugged into it that can be read right now. */
internal fun connectedDrives(context: Context): List<Drive> {
    val own = Environment.getExternalStorageDirectory()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return listOf(Drive(own.path, OWN_NAME, removable = false))
    val storage = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
    return storage.storageVolumes.mapNotNull { volume ->
        val folder = folderOf(volume, own)?.takeIf { it.isDirectory && it.canRead() } ?: return@mapNotNull null
        val name = if (volume.isPrimary) OWN_NAME else volume.getDescription(context) ?: folder.name
        Drive(folder.path, name, !volume.isPrimary)
    }.sortedByDescending { it.removable }
}

@RequiresApi(Build.VERSION_CODES.N)
private fun folderOf(volume: StorageVolume, own: File): File? = when {
    volume.state != Environment.MEDIA_MOUNTED && volume.state != Environment.MEDIA_MOUNTED_READ_ONLY -> null
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> volume.directory
    volume.isPrimary -> own
    else -> volume.uuid?.let { File("/storage", it) }
}

private const val OWN_NAME = "This TV"
