package app.mpvnova.player.playback

import app.mpvnova.player.LocalMedia
import app.mpvnova.player.canonicalFileOrNull
import app.mpvnova.player.hasExtensionIn
import app.mpvnova.player.resolveConfinedChildFromCanonical
import java.io.File
import java.util.Locale

/** The subtitles that belong to [videoFile], which has to be the real file and not a link to it. */
internal fun matchingLocalSubtitleFiles(videoFile: File): List<File> {
    val parent = videoFile.parentFile ?: return emptyList()
    val videoBase = videoFile.nameWithoutExtension
    return automaticSubtitleSearchDirs(parent).asSequence()
        .flatMap { directory -> directory.listFiles().orEmpty().asSequence() }
        .filter { it.isMatchingSubtitleFor(videoBase, parent) }
        .mapNotNull { it.canonicalFileOrNull()?.takeIf { canon -> canon.startsWith(parent) } }
        .filter { candidate ->
            candidate.isMatchingSubtitleFor(videoBase, parent) &&
                candidate.isFile && candidate.canRead()
        }
        .distinctBy { it.absolutePath }
        .sortedWith(
            compareBy<File> { !it.nameWithoutExtension.equals(videoBase, ignoreCase = true) }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )
        .toList()
}

internal val AUTOMATIC_SUBTITLE_DIRS = listOf("subs", "sub", "subtitles", "subtitle")

private fun automaticSubtitleSearchDirs(canonicalParent: File): List<File> = buildList {
    add(canonicalParent)
    AUTOMATIC_SUBTITLE_DIRS.forEach { name ->
        val directory = canonicalParent.resolveConfinedChildFromCanonical(name) ?: return@forEach
        if (directory.isDirectory) {
            add(directory)
            directory.listFiles()
                ?.asSequence()
                ?.filter { it.isDirectory }
                ?.mapNotNull { child ->
                    child.canonicalFileOrNull()?.takeIf { it.startsWith(canonicalParent) }
                }
                ?.forEach(::add)
        }
    }
}

private fun File.isMatchingSubtitleFor(videoBase: String, videoParent: File): Boolean {
    val matchesVideoSpecificDirectory = parentFile?.let { parent ->
        parent.parentFile != videoParent && subtitleBaseMatchesVideo(parent.name, videoBase)
    } == true
    return hasExtensionIn(LocalMedia.SUBTITLE_EXTENSIONS) &&
        (
            subtitleBaseMatchesVideo(nameWithoutExtension, videoBase) ||
                matchesVideoSpecificDirectory
            )
}

internal fun subtitleBaseMatchesVideo(subtitleBase: String, videoBase: String): Boolean =
    subtitleBase.equals(videoBase, ignoreCase = true) ||
        (
            subtitleBase.startsWith(videoBase, ignoreCase = true) &&
                subtitleBase.getOrNull(videoBase.length) in AUTOMATIC_SUBTITLE_SEPARATORS
            )

private val AUTOMATIC_SUBTITLE_SEPARATORS = setOf('.', '-', '_', ' ', '[', '(')
