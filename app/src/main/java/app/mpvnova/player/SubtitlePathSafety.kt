package app.mpvnova.player

import java.io.File

internal fun File.resolveConfinedChildFromCanonical(childName: String): File? =
    File(this, childName).canonicalFileOrNull()?.takeIf { it.startsWith(this) }

internal fun File.canonicalFileOrNull(): File? =
    runCatching { canonicalFile }.getOrNull()
