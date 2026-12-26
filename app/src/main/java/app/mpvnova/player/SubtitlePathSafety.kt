package app.mpvnova.player

import java.io.File

internal fun File.resolveConfinedChildFromCanonical(childName: String): File? {
    val safeChildName = childName.takeUnless {
        it.contains('/') || it.contains('\\') || it.contains('\u0000')
    } ?: return null
    return File(this, safeChildName)
        .canonicalFileOrNull()
        ?.takeIf { it.startsWith(this) }
}

internal fun File.canonicalFileOrNull(): File? =
    runCatching { canonicalFile }.getOrNull()
