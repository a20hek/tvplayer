package app.mpvnova.player

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private val MISSING = FakeReply(status = 404)

/** Found shows are remembered, so every test asks for one of its own. */
class TmdbTitleLookupTest {
    private val realClient = tmdbClient

    @After
    fun goBackOnline() {
        tmdbClient = realClient
    }

    private fun json(text: String) = FakeReply(body = text.toByteArray())
    private fun show(id: Int, name: String) = """{"id":$id,"name":"$name","first_air_date":"2019-04-15"}"""
    private fun found(vararg shows: String) =
        json("""{"page":1,"total_pages":1,"total_results":${shows.size},"results":[${shows.joinToString()}]}""")
    private fun episode(name: String) = json("""{"season_number":1,"episode_number":2,"name":"$name"}""")
    private fun aliases(id: Int, vararg names: String) = json(
        """{"id":$id,"alternative_titles":{"results":[${names.joinToString { """{"title":"$it"}""" }}]},""" +
            """"translations":{"translations":[]}}""",
    )

    private fun lookup(file: PlayerTitlePresentation, vararg replies: FakeReply): Int? {
        tmdbClient = FakeHttps(*replies).client
        return TmdbQueryTitle.from(file, filename = null)?.let { TmdbTitleLookup.lookup(it, "key") }
    }

    @Test
    fun theOnlyShowOfThatNameNeedsNoEpisode() {
        // The search is the only request, so whether TMDB has the episode makes no difference.
        for ((season, episode) in listOf(1 to 99, 1 to 0, 0 to 1)) {
            val name = "Dark $season-$episode"
            assertEquals(name, 7, lookup(PlayerTitlePresentation(name, season, episode), found(show(7, name), show(8, "Darker"))))
        }
        val renamed = lookup(PlayerTitlePresentation("Money Heist", 9, 9), found(show(9, "Papel")), aliases(9, "Money Heist"))
        assertEquals("an alias counts too", 9, renamed)
    }

    @Test
    fun remembersAShowButNotItsEpisode() {
        assertEquals(3, lookup(PlayerTitlePresentation("Severance", 1, 1), found(show(3, "Severance"))))
        assertEquals(3, lookup(PlayerTitlePresentation("Severance", 7, 7)))
    }

    @Test
    fun theEpisodeTellsShowsOfTheSameNameApart() {
        val both = found(show(1, "Ghosts"), show(2, "Ghosts"))
        val file = PlayerTitlePresentation("Ghosts", 1, 2, "Hello!")
        assertEquals(2, lookup(file, both, episode("Gorilla War"), episode("Hello!")))
        assertEquals(1, lookup(file, both, episode("Hello!"), MISSING))
        assertNull("both have it", lookup(file, both, episode("Hello!"), episode("Hello!")))
        assertNull("neither has it", lookup(file, both, MISSING, episode("Gorilla War")))
        assertNull("the file doesn't name it", lookup(file.copy(episodeTitle = null), both))
    }

    @Test
    fun findsNothingWhenNothingFits() {
        val file = PlayerTitlePresentation("Atlantis", 1, 2, "Pilot")
        assertNull(lookup(file, found()))
        assertNull("another name", lookup(file, found(show(5, "Stargate Atlantis")), aliases(5, "SGA")))
        assertNull("another year", lookup(file.copy(title = "Atlantis (2013)"), found(show(6, "Atlantis"))))
    }
}
