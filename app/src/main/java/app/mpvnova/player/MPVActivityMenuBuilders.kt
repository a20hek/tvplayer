package app.mpvnova.player

import java.io.File

/** Adds a local audio or subtitle file to the playing video. */
internal fun addExternalTrack(command: String, file: File) {
    mpvCommand(arrayOf(command, file.path, "cached"))
}
