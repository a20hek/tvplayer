package app.mpvnova.player

interface MpvEventObserver {
    fun eventProperty(property: String)
    fun eventProperty(property: String, value: Long)
    fun eventProperty(property: String, value: Boolean)
    fun eventProperty(property: String, value: String)
    fun eventProperty(property: String, value: Double)
    fun event(eventId: Int)
}

object MpvFormat {
    const val MPV_FORMAT_NONE: Int = 0
    const val MPV_FORMAT_STRING: Int = 1
    const val MPV_FORMAT_FLAG: Int = 3
    const val MPV_FORMAT_INT64: Int = 4
    const val MPV_FORMAT_DOUBLE: Int = 5
}

object MpvEvent {
    const val MPV_EVENT_START_FILE: Int = 6
    const val MPV_EVENT_PLAYBACK_RESTART: Int = 21
}
