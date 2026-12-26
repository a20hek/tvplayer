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
        for (text in listOf("[".repeat(33) + "]".repeat(33), "[".repeat(100_000), "]", "{} {}"))
            assertThrows(text.take(20), JSONException::class.java) { parseStrictJson(text) }
        // Refused before any parser sees them: the one these tests run with is stricter than Android's.
        for (text in listOf("{'a':1}", "[1] // [", "[1] # [", "[a\"[\"]")) {
            val error = assertThrows(text, JSONException::class.java) { parseStrictJson(text) }
            assertEquals(text, "Not plain JSON", error.message)
        }
    }
}
