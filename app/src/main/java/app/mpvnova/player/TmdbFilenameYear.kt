package app.mpvnova.player

/** Recover a movie year without changing the display title or guessing a different movie. */
internal object TmdbFilenameYear {
    private val year = Regex("""(?:^|[ ._\-(\[])((?:18|19|20|21)\d{2})(?=$|[ ._\-)\]])""")
    private val releaseSuffix = Regex(
        """(?i)^(?:UHD|BluRay|Blu-ray|BDRip|BRRip|WEB-DL|WEBRip|HDTV|REMUX|TS|TC|CAM|""" +
            """2160p|1080p|720p|480p|x264|x265|HEVC|H264|H265|AV1|HDR|DV|MULTI)(?:$|[ ._\-\[])""",
    )

    fun matchingYear(title: String, filename: String): Int? {
        if (!MEDIA_EXTENSION.containsMatchIn(filename)) return null
        val stem = filename.replace(MEDIA_EXTENSION, "")
        val titleIdentity = seriesTitleIdentity(title)
        val candidates = year.findAll(stem).mapNotNull { match ->
            val prefix = stem.substring(0, match.range.first)
            val suffix = stem.substring(match.range.last + 1).trimStart(' ', '.', '_', '-', ')', ']')
            val releaseTail = suffix.isEmpty() || releaseSuffix.containsMatchIn(suffix)
            match.groupValues[1].toIntOrNull().takeIf { releaseTail && seriesTitleIdentity(prefix) == titleIdentity }
        }
        return candidates.singleOrNull()
    }
}
