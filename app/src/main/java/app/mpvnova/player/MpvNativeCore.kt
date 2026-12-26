package app.mpvnova.player

internal const val MPV_FIRE_AND_FORGET_COMMAND_ID = Long.MAX_VALUE

internal fun mpvCommandFireAndForget(vararg cmd: String) {
    MPVLib.commandAsync(MPV_FIRE_AND_FORGET_COMMAND_ID, cmd)
}

internal fun mpvSetPropertyAsync(name: String, value: String) {
    mpvCommandFireAndForget("no-osd", "set", name, value)
}
