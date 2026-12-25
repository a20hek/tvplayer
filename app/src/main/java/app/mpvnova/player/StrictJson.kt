package app.mpvnova.player

import org.json.JSONException
import org.json.JSONTokener

private const val MAX_JSON_NESTING = 32

/** Parses a server's reply. Refuses what Android's lenient parser would let through, such as endless nesting. */
internal fun parseStrictJson(text: String): Any {
    requirePlainJson(text)
    val parser = JSONTokener(text)
    val value = parser.nextValue()
    if (parser.nextClean() != '\u0000') throw JSONException("Text after the end")
    return value
}

private fun requirePlainJson(text: String) {
    var depth = 0
    var inString = false
    var escaped = false
    var previous = '['
    for (character in text) {
        if (inString) {
            inString = escaped || character != '"'
            escaped = !escaped && character == '\\'
            continue
        }
        // Comments and single quotes could hide brackets from this count, and a quote inside an
        // unquoted word doesn't start a string for Android's parser.
        inString = character == '"'
        if (character in "/#'" || (inString && previous !in "{[:,")) throw JSONException("Not plain JSON")
        if (character in "{[") depth++
        if (character in "}]") depth--
        if (depth !in 0..MAX_JSON_NESTING) throw JSONException("Bad nesting")
        if (character !in " \t\r\n") previous = character
    }
}
