package app.mpvnova.player

internal val MEDIA_EXTENSION = Regex("""(?i)\.(?:mkv|mp4|m4v|webm|avi|mov|ts|m2ts)$""")

internal val SEASON_EPISODE_MARKER =
    Regex("""(?i)(?:^|[ ._\-\[(])S(\d{1,2})E(\d{1,3})(?:E\d{1,3})?(?=$|[ ._\-\])])""")

internal const val RELEASE_TAGS = "(?:^|[ ._\\-\\[(])(?:" +
    "2160p|1080p|720p|480p|web[-_. ]?dl|webrip|blu[-_. ]?ray|bluray|bd|bdrip|hdrip|remux|" +
    "nf|cr|amzn|hulu|dsnp|multi|repack|proper|x264|x265|" +
    "h[ ._-]?264|h[ ._-]?265|hevc|av1|aac|eac3|ddp?5[ ._-]?1|flac" +
    ")(?=$|[ ._\\-\\])])"

/** [value] with spaces instead of dots and underscores. Null when nothing is left. */
internal fun normalizeReleaseTitle(value: String): String? = value
    .replace(RELEASE_SEPARATOR_PATTERN, " ")
    .let(::cleanTitleBrackets)
    .replace(TITLE_WHITESPACE_PATTERN, " ")
    .trim { it.isWhitespace() || it == '-' }
    .ifEmpty { null }

internal fun cleanTitleBrackets(value: String): String {
    if (value.none { it in "()[]" }) return value
    val title = value.replace(RELEASE_GROUP_TAG_PATTERN, " ")
    val unmatched = mutableSetOf<Int>()
    val openings = ArrayDeque<Int>()
    title.forEachIndexed { index, char ->
        when (char) {
            '(', '[' -> openings.addLast(index)
            ')', ']' -> {
                val expected = if (char == ')') '(' else '['
                if (openings.isNotEmpty() && title[openings.last()] == expected) {
                    openings.removeLast()
                } else {
                    unmatched.add(index)
                }
            }
        }
    }
    unmatched.addAll(openings)
    // Splitting a filename at an episode or codec tag can leave an orphan bracket.
    // Keep matched pairs: years and parenthetical phrases can be part of real titles.
    return title.filterIndexed { index, _ -> index !in unmatched }
        .replace(TITLE_YEAR_SPACING_PATTERN, " $1")
        .replace(TITLE_WHITESPACE_PATTERN, " ")
        .trim()
}

// Only recognized release groups belong here; an arbitrary acronym may be a real title.
private const val KNOWN_RELEASE_GROUPS = "(?:CBM|TTGA)"
private val RELEASE_GROUP_TAG_PATTERN = Regex("""(?i)\(\s*$KNOWN_RELEASE_GROUPS\s*\)|\[\s*$KNOWN_RELEASE_GROUPS\s*\]""")
private val RELEASE_GROUP_CREDIT_PATTERN = Regex(
    """(?i)(?:presented\s+by\s+)?$KNOWN_RELEASE_GROUPS(?:@[\w.-]+)?""",
)
internal fun isReleaseGroupCredit(value: String): Boolean =
    RELEASE_GROUP_CREDIT_PATTERN.matches(value) ||
        (RELEASE_GROUP_TAG_PATTERN.containsMatchIn(value) && cleanTitleBrackets(value).isBlank())
private val TITLE_YEAR_SPACING_PATTERN = Regex("""(?<=\S)(\(\d{4}\))""")
private val RELEASE_SEPARATOR_PATTERN = Regex("[._]+")
private val TITLE_WHITESPACE_PATTERN = Regex("\\s+")
