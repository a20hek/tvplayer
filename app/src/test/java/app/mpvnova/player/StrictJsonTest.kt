package app.mpvnova.player

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StrictJsonTest {
    @Test
    fun readsOrdinaryReplies() {
        val reply = parseStrictJson("""{"a":"it's // # \" [[[","b":[1,{"c":null}]}""") as JSONObject
        assertEquals("it's // # \" [[[", reply.getString("a"))
        assertEquals(2, (parseStrictJson("[1,2]") as JSONArray).length())
    }

    @Test
    fun refusesDeepNestingAndLenientSyntax() {
        val refused = listOf(
            "[".repeat(33) + "]".repeat(33), "[".repeat(100_000), "]", "{'a':1}", "[1] // [", "[1] # [", "{} {}", "[a\"[\"]",
        )
        for (text in refused) assertThrows(text.take(20), JSONException::class.java) { parseStrictJson(text) }
    }
}
