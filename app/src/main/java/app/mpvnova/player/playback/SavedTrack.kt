package app.mpvnova.player.playback

import app.mpvnova.player.library.sameLanguage
import java.util.Locale

private const val MIN_LIKENESS = 0.5
private const val SHORTEST_WORD = 3

/** A chosen track as it can be found again in another file, where numbers and names may differ. */
internal data class SavedTrack(
    val title: String,
    val language: String,
    val forced: Boolean = false,
    /** Subtitles were turned off, which is a choice too. */
    val off: Boolean = false,
    /** Which one it was of several tracks with the same name. */
    val duplicateIndex: Int = -1,
    val duplicateCount: Int = 0,
) {
    /** The id of the track among [tracks] that is most like this one, or null. */
    fun match(tracks: List<Track>, type: String): Int? {
        if (off) return null
        val signs = type == Track.SUBTITLE && isCompanionSubtitleTrack(title, forced, language)
        // Signs must never become full dialogue, or the other way round.
        val fitting = tracks.filter {
            (language.isBlank() || sameLanguage(language, it.lang)) &&
                (type != Track.SUBTITLE || signs == isCompanionSubtitleTrack(it.title, it.forced, it.lang))
        }
        val exact = sameTwin(fitting) ?: fitting.firstOrNull { it.title.equals(title, ignoreCase = true) }
        return (exact ?: mostAlike(fitting, signs) ?: fitting.singleOrNull())?.id
    }

    private fun sameTwin(tracks: List<Track>): Track? =
        twinsOf(tracks, title, language, forced).takeIf { it.size == duplicateCount }?.getOrNull(duplicateIndex)

    private fun mostAlike(tracks: List<Track>, signs: Boolean): Track? {
        val words = wordsOf(title)
        val best = tracks.maxByOrNull { likeness(words, it.title) } ?: return null
        return best.takeIf { likeness(words, it.title) >= if (signs) 0.0 else MIN_LIKENESS }
    }
}

/** How to find [track] again. Null stands for "no subtitles". */
internal fun saved(track: Track?, tracks: List<Track>): SavedTrack {
    if (track == null) return SavedTrack("", "", off = true)
    val twins = twinsOf(tracks.filter { it.type == track.type }, track.title, track.lang, track.forced)
    val several = twins.size > 1
    return SavedTrack(
        track.title, track.lang, track.forced,
        duplicateIndex = if (several) twins.indexOf(track) else -1, duplicateCount = if (several) twins.size else 0,
    )
}

private fun twinsOf(tracks: List<Track>, title: String, language: String, forced: Boolean) = tracks.filter {
    it.title.equals(title, ignoreCase = true) && it.lang.equals(language, ignoreCase = true) && it.forced == forced
}

/** How many of the saved [words] a track named [title] has, from 0 to 1. Extra words in the title don't matter. */
internal fun likeness(words: Set<String>, title: String): Double {
    if (words.isEmpty()) return 0.0
    val others = wordsOf(title)
    return words.count { it in others }.toDouble() / words.size
}

/** The words of a track's name that say something. */
internal fun wordsOf(title: String): Set<String> = title.lowercase(Locale.ROOT).split(NOT_A_WORD)
    .filter { it.length >= SHORTEST_WORD && it !in EMPTY_WORDS }.toSet()

private val NOT_A_WORD = Regex("""[^\p{L}\p{N}]+""")
private val EMPTY_WORDS = setOf("the", "and", "for")

/** Whether the subtitle only translates signs and songs, or the few foreign lines of a film. */
internal fun isCompanionSubtitleTrack(title: String, forced: Boolean, language: String = ""): Boolean {
    if (forced) return true
    val label = title.replace('_', ' ')
    if (FULL.containsMatchIn(label)) return false
    // "With English Audio" on an English track names the companion of the dub. "With Japanese Audio" doesn't.
    val dub = WITH_AUDIO.find(label)?.groupValues?.get(1).orEmpty()
    return SIGNS.containsMatchIn(label) || sameLanguage(language, dub) ||
        (FORCED.containsMatchIn(label) && !NOT_FORCED.containsMatchIn(label))
}

private val SIGNS = Regex(
    """(?i)\bsigns\b|\bsign\s*(?:[&+/]|and)?\s*songs?\b|\bsign\s+only\b|\bs\s*[&+/]\s*s\b""",
)
private val FULL = Regex("""(?i)\b(?:full|dialog(?:ue)?s?|sdh|closed\s+captions?)\b""")
private val FORCED = Regex("""(?i)\bforced\b""")
private val NOT_FORCED = Regex("""(?i)\b(?:not|non|no)[\s-]+forced\b|\bforced\s*[:=]\s*(?:no|false|0)\b""")
private val WITH_AUDIO = Regex("""(?i)\b(?:with|for)\s+(?:the\s+)?([a-z]{2,})\s+(?:audio|dub)\b""")
