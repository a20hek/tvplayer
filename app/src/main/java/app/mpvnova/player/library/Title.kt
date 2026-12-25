package app.mpvnova.player.library

import app.mpvnova.player.seriesTitleIdentity

/** A film, or a show with the episodes that are on the drive. */
internal data class Title(
    val id: String,
    val name: String,
    val year: Int?,
    val isShow: Boolean,
    /** Episodes in the order to watch them, or the film's file. */
    val videos: List<Video>,
) {
    val addedMs: Long = videos.maxOf { it.modifiedMs }
    val seasons: List<Int> = videos.mapNotNull { it.season }.distinct()

    fun season(number: Int): List<Video> = videos.filter { it.season == number }
}

/** Puts the episodes of one show together, whatever folder or release they come from. */
internal fun titlesOf(videos: List<Video>): List<Title> = videos
    .groupBy { (if (it.isEpisode) "show:" else "film:") + seriesTitleIdentity(it.title).ifEmpty { it.path } }
    .flatMap { (key, group) ->
        val years = group.mapNotNull { it.year }.distinct()
        // Two years mean a remake with the same name. Files without a year go with the first.
        if (years.size < 2) listOf(titleOf(key, years.firstOrNull(), group))
        else years.sorted().mapIndexed { index, year ->
            titleOf("$key:$year", year, group.filter { it.year == year || (index == 0 && it.year == null) })
        }
    }

private fun titleOf(id: String, year: Int?, videos: List<Video>): Title {
    val isShow = videos.first().isEpisode
    val ordered = if (isShow) {
        videos.sortedByDescending { it.modifiedMs }.distinctBy { it.season to it.episode }.sortedWith(EPISODE_ORDER)
    } else {
        videos.sortedByDescending { it.modifiedMs }
    }
    val name = videos.groupingBy { it.title }.eachCount().maxBy { it.value }.key
    return Title(id, name, year, isShow, ordered)
}

/** Season 0 holds the specials, which come last. */
private val EPISODE_ORDER = compareBy<Video>({ if (it.season == 0) Int.MAX_VALUE else it.season }, { it.episode })
