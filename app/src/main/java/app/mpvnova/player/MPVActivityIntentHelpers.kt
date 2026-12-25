package app.mpvnova.player

import java.io.File
import java.util.Locale

internal fun MPVActivity.addOnloadOption(key: String, value: String) {
    playbackSession.onloadCommands.add(arrayOf("set", "file-local-options/${key}", value))
}

internal fun MPVActivity.addAutomaticSubtitleOptions(filepath: String?) {
    playbackSession.onloadCommands.removeAll(playbackSession.automaticSubtitleCommands.toSet())
    playbackSession.automaticSubtitleCommands.clear()
    val file = filepath?.toCanonicalLocalFile() ?: return
    if (!file.isFile)
        return

    val commandStart = playbackSession.onloadCommands.size
    val matchingSubtitles = matchingLocalSubtitleFiles(file)
    if (matchingSubtitles.isNotEmpty()) {
        addOnloadOption("sub-auto", "no")
        matchingSubtitles.forEachIndexed { index, subfile ->
            val flag = if (index == 0) "select" else "auto"
            playbackSession.onloadCommands.add(arrayOf("sub-add", subfile.absolutePath, flag))
        }
    } else {
        addOnloadOption("sub-auto", "fuzzy")
        addOnloadOption("sub-file-paths", AUTOMATIC_SUBTITLE_PATHS)
    }
    playbackSession.automaticSubtitleCommands.addAll(
        playbackSession.onloadCommands.subList(commandStart, playbackSession.onloadCommands.size),
    )
}

private const val AUTOMATIC_SUBTITLE_PATHS = "subs:sub:subtitles:subtitle"

internal fun matchingLocalSubtitleFiles(videoFile: File): List<File> {
    val canonicalVideo = videoFile.canonicalFileOrNull()?.takeIf { it.isFile }
    val parent = canonicalVideo?.parentFile?.canonicalFileOrNull()
    return if (canonicalVideo == null || parent == null) {
        emptyList()
    } else {
        val videoBase = canonicalVideo.nameWithoutExtension
        val searchDirs = automaticSubtitleSearchDirs(parent)
        val candidates = searchDirs.asSequence().flatMap { directory ->
            val rawChildren = directory.listFiles()
            if (rawChildren != null) {
                rawChildren.asSequence()
                    .filter { it.isMatchingSubtitleFor(videoBase, parent) }
                    .mapNotNull { it.canonicalFileOrNull()?.takeIf { canon -> canon.isUnder(parent) } }
            } else {
                // Fallback when directory listing is restricted: probe exact sidecar filenames directly.
                LocalMedia.SUBTITLE_EXTENSIONS.asSequence()
                    .mapNotNull { ext -> directory.resolveConfinedChildFromCanonical("$videoBase.$ext") }
            }
        }
        candidates
            .filter { candidate ->
                candidate.isMatchingSubtitleFor(videoBase, parent) &&
                    candidate.isFile && candidate.canRead()
            }
            .distinctBy { it.absolutePath }
            .map { candidate ->
                RankedSidecar(candidate, matchingSubtitleRank(videoBase, candidate.nameWithoutExtension),
                    candidate.name.lowercase(Locale.ROOT))
            }
            .sortedWith(compareBy<RankedSidecar> { it.rank }.thenBy { it.name })
            .map { it.file }
            .toList()
    }
}

private data class RankedSidecar(val file: File, val rank: Int, val name: String)

private val AUTOMATIC_SUBTITLE_DIRS = listOf("subs", "sub", "subtitles", "subtitle")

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
                    child.canonicalFileOrNull()?.takeIf { it.isUnder(canonicalParent) }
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

private fun matchingSubtitleRank(videoBase: String, subtitleBase: String): Int {
    return if (subtitleBase.equals(videoBase, ignoreCase = true)) 0 else 1
}
