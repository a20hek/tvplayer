package app.mpvnova.player.playback

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import app.mpvnova.player.ui.number

/** Tells Android what is playing, so the Assistant, headphones and other remotes can pause it or skip. */
internal class RemoteSession(context: Context, private val player: Player) {
    private val session = MediaSession(context, "player").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = player.setPaused(false)
            override fun onPause() = player.setPaused(true)
            override fun onStop() = player.setPaused(true)
            override fun onSeekTo(position: Long) = player.seek(position)
            override fun onFastForward() = player.seek(player.positionMs + player.skipMs)
            override fun onRewind() = player.seek(player.positionMs - player.skipMs)
            override fun onSkipToNext() { player.next?.let { player.open(it) } }
            override fun onSkipToPrevious() { player.previous?.let { player.open(it) } }
        })
    }
    private var knownDuration = -1L

    fun opened() {
        knownDuration = -1
        session.isActive = true
        update()
    }

    fun update() {
        if (!session.isActive) return
        if (player.durationMs != knownDuration) {
            knownDuration = player.durationMs
            session.setMetadata(
                MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, player.title.name)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, player.video.number().orEmpty())
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, knownDuration).build(),
            )
        }
        val state = when {
            player.paused -> PlaybackState.STATE_PAUSED
            player.busy -> PlaybackState.STATE_BUFFERING
            else -> PlaybackState.STATE_PLAYING
        }
        val speed = if (state == PlaybackState.STATE_PLAYING) player.speed.toFloat() else 0f
        session.setPlaybackState(
            PlaybackState.Builder().setActions(ACTIONS).setState(state, player.positionMs, speed).build(),
        )
    }

    fun close() {
        session.isActive = false
        session.release()
    }

    private companion object {
        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
    }
}
