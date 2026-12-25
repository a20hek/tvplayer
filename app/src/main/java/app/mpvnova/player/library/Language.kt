package app.mpvnova.player.library

import java.util.Locale
import java.util.MissingResourceException

private const val MAX_TAG = 11
private const val SHORTEST_CODE = 2

/** What [code] is called in English, whichever way it is written. Null when it says nothing. */
internal fun languageName(code: String?): String? {
    if (code == null || code.length !in SHORTEST_CODE..MAX_TAG) return null
    val known = languageCode(code)
    if (known in NO_LANGUAGE) return null
    return Locale.forLanguageTag(SHORT_CODES[known] ?: known).getDisplayLanguage(Locale.ENGLISH)
        .takeIf { it.isNotEmpty() && !it.equals(known, ignoreCase = true) }
}

/** Whether two ways to write a language, such as "en", "eng" and "English", mean the same one. */
internal fun sameLanguage(first: String, second: String): Boolean =
    first.isNotBlank() && second.isNotBlank() && languageCode(first) == languageCode(second)

/**
 * The language that a subtitle file beside a video is in. [rest] is what its name adds to the video's:
 * "en.forced.srt" or "English.ass".
 */
internal fun languageOfFile(rest: String): String? =
    rest.trim('.', '_', '-', ' ').split('.', '_', '-', ' ').dropLast(1).firstOrNull { languageName(it) != null }

/** The three letters of a language, whichever way it is written. */
private fun languageCode(value: String): String {
    val code = value.trim().lowercase(Locale.ROOT).substringBefore('-').substringBefore('_')
    val language = ALIASES[code] ?: code
    return try {
        Locale.forLanguageTag(language).isO3Language.ifEmpty { language }
    } catch (_: MissingResourceException) {
        language
    }
}

/** The two letters of the common languages. Not every system can name one by its three. */
private val SHORT_CODES: Map<String, String> by lazy {
    Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).isO3Language }
}

private val NO_LANGUAGE = setOf("und", "mis", "zxx", "mul")

/** Names, and the older codes that Matroska files use and Android doesn't know. */
private val ALIASES = mapOf(
    "english" to "eng", "japanese" to "jpn", "german" to "deu", "french" to "fra",
    "alb" to "sqi", "arm" to "hye", "baq" to "eus", "bur" to "mya", "chi" to "zho",
    "cze" to "ces", "dut" to "nld", "fre" to "fra", "geo" to "kat", "ger" to "deu",
    "gre" to "ell", "ice" to "isl", "mac" to "mkd", "mao" to "mri", "may" to "msa",
    "per" to "fas", "rum" to "ron", "slo" to "slk", "tib" to "bod", "wel" to "cym",
)
