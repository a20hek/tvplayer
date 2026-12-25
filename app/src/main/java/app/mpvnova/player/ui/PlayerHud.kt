package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mpvnova.player.library.Artwork
import app.mpvnova.player.playback.Player
import app.mpvnova.player.playback.SubtitlePlace

/**
 * Everything over the video. It stays out of sight until the remote is used, and leaves again by itself.
 * Left and Right skip; held down, or while paused, they move the playhead with a picture of what is there.
 */
@SuppressLint("ViewConstructor")
internal class PlayerHud(
    private val stage: Stage,
    private val player: Player,
    video: SurfaceView,
    private val leave: () -> Unit,
) : FrameLayout(stage.context), Layer {
    private enum class Zone { OFF, BAR, BUTTONS, TABS, PANEL }

    private val glass = VideoGlass(video, stage.backdrop) { canvas ->
        if (shown) (if (zone == Zone.PANEL) deepShade else shade).paintOn(canvas, canvas.height.toFloat())
    }
    private val menus = PlayerMenus(stage, player, ::findSubtitles)
    private val scrub = Scrub(player)
    private val shade = Shade(context, 0.50f to 0.0, 0.72f to 0.22, 1f to 0.42)
    private val deepShade = Shade(context, 0.30f to 0.0, 0.66f to 0.72, 1f to 0.82)
    private val skips = Skips(this, stage.backdrop)
    private val spinner = View(context).apply { background = Spinner(uf(7), Color.WHITE) }

    /** All of it rises when the panel opens below. */
    private val lift = Group(context)

    /** The part that makes room for the panel. */
    private val bar = Group(context)
    private val heading = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val episode = context.label(25).apply { shadow(10, 0.4) }
    private val name = context.label(58, Weight.BOLD, leading = 1.14, tracking = -0.034).apply { shadow(20, 0.28) }
    private val buttons = Group(context)
    private val timeline = Timeline(context)
    private val peek = Peek(this)
    private val tabRow = LinearLayout(context).apply { clipChildren = false }
    private val panel = PlayerPanel(stage, player)
    private val upNext = UpNext(stage)

    private var tabs = listOf<Tab>()
    private var tabViews = listOf<GlassButton>()
    private val buttonViews = PlayerMenus.Kind.entries.map {
        GlassButton(context, stage.backdrop, it.icon, description = it.title, kind = GlassKind.CLEAR, height = BUTTON)
    }
    private var zone = Zone.OFF
    private var button = 0
    private var tab = 0
    private var onTop = false
    private var shown = false
    private val fallAsleep = Runnable { if (!player.paused && onTop && zone != Zone.PANEL && !scrub.active) hide() }
    private val tick = object : Runnable {
        override fun run() {
            follow()
            postDelayed(this, TICK_MS)
        }
    }

    init {
        clipChildren = false
        stage.photograph = { glass.refresh() }
        for (view in listOf(shade, deepShade)) {
            addView(view, LayoutParams(FILL, FILL))
            view.alpha = 0f
        }
        skips.build()
        place(spinner, width = 96, height = 96)
        spinner.visibility = View.INVISIBLE
        addView(lift, LayoutParams(FILL, FILL))
        lift.addView(bar, LayoutParams(FILL, FILL))
        heading.addView(episode, across(bottom = 8))
        heading.addView(name)
        bar.place(heading, left = SIDE, bottom = 204, right = 480)
        bar.place(buttons, right = SIDE, bottom = 206, width = BUTTON * 3 + BUTTON_GAP * 2, height = BUTTON)
        buttonViews.forEachIndexed { index, view -> buttons.place(view, left = index * (BUTTON + BUTTON_GAP), top = 0) }
        bar.place(timeline, left = 0, right = 0, bottom = Timeline.BOTTOM, height = Timeline.HEIGHT)
        lift.place(tabRow, left = SIDE, bottom = 34)
        place(panel, left = 0, right = 0, bottom = 0, height = PlayerPanel.HEIGHT)
        upNext.put(this)
        lift.alpha = 0f
        lift.translationY = uf(SLIDE)
        lift.visibility = View.INVISIBLE
        panel.alpha = 0f
        panel.translationY = uf(PlayerPanel.HEIGHT)
        panel.visibility = View.INVISIBLE
        stage.addView(this, LayoutParams(FILL, FILL))
        stage.open(this)
    }

    /** Runs only while the player is on the screen. */
    fun run(on: Boolean) {
        removeCallbacks(tick)
        if (on) tick.run()
        glass.watch(on && shown)
    }

    fun close() {
        run(on = false)
        peek.close()
    }

    /** Another video plays. */
    fun opened() {
        scrub.cancel()
        upNext.hide()
        peek.of(player.video)
        name.text = player.title.name
        episode.say(listOfNotNull(player.video.number(), player.video.episodeTitle).joinToString(" · "))
        Artwork.details(heading, player.title) { found ->
            found?.episode(player.video)?.name?.let { episode.say("${player.video.number()} · $it") }
        }
        if (zone == Zone.PANEL) go(Zone.OFF)
        if (zone == Zone.OFF) hide()
        changed()
    }

    /** Something about the video has changed. */
    fun changed() {
        glass.moving = !player.paused
        val fitting = tabsFor(player)
        if (fitting != tabs && zone != Zone.PANEL) makeTabs(fitting)
        if (player.paused && !shown && onTop) wake()
        follow()
    }

    private fun makeTabs(fitting: List<Tab>) {
        tabs = fitting
        tab = tab.coerceAtMost(fitting.lastIndex)
        tabRow.removeAllViews()
        tabViews = fitting.map {
            GlassButton(context, stage.backdrop, null, it.title, kind = GlassKind.CLEAR, height = TAB)
        }
        tabViews.forEachIndexed { index, view ->
            tabRow.addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { if (index > 0) marginStart = u(26) })
        }
        if (zone == Zone.TABS && onTop) tabViews[tab].light(true)
    }

    /* ---------- what moves by itself ---------- */

    private fun follow() {
        if (shown) timeline.show(scrub.atMs ?: player.positionMs, player.durationMs)
        spin(player.busy && !scrub.active)
        val left = player.durationMs - player.positionMs
        val ending = player.goesOn && player.durationMs > LONG_ENOUGH_MS && left in 0..UP_NEXT_MS &&
            !scrub.active && zone != Zone.PANEL
        if (!ending) upNext.hide()
        else {
            if (!upNext.shown) {
                player.next?.let { upNext.show(player.title, it) }
                if (!player.paused && onTop) hide()
                glass.refresh()
            }
            upNext.fraction(1 - left / UP_NEXT_MS.toFloat())
        }
        glass.watch(shown || upNext.shown)
    }

    private var busySince = 0L

    /** Only waits that are long enough to wonder about get a spinner. */
    private fun spin(busy: Boolean) {
        val now = android.os.SystemClock.uptimeMillis()
        if (!busy) busySince = 0 else if (busySince == 0L) busySince = now
        val visible = busy && now - busySince > PATIENCE_MS
        if (visible == (spinner.visibility == View.VISIBLE)) return
        spinner.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        if (visible) spinner.startAnimation(Spinner.turning()) else spinner.clearAnimation()
    }

    /* ---------- coming and going ---------- */

    private fun wake(forMs: Long = STAY_MS) {
        removeCallbacks(fallAsleep)
        postDelayed(fallAsleep, forMs)
        if (shown) return
        shown = true
        glass.watch(true)
        timeline.show(player.positionMs, player.durationMs)
        arrange()
    }

    private fun hide() {
        removeCallbacks(fallAsleep)
        go(Zone.OFF)
        shown = false
        scrub.cancel()
        glass.watch(upNext.shown)
        arrange()
    }

    private fun go(next: Zone) {
        light(false)
        zone = next
        if (onTop) light(true)
        arrange()
        glass.refresh()
    }

    /** Puts everything where it belongs for the zone it is in. */
    private fun arrange() {
        val open = zone == Zone.PANEL
        val held = scrub.active
        shade.fade(shown && !open, SLOW_MS)
        deepShade.fade(shown && open, SLOW_MS)
        lift.visibility = View.VISIBLE
        val height = if (!shown) SLIDE else if (open) -RISE else 0
        lift.animate().alpha(if (shown) 1f else 0f).translationY(uf(height)).setInterpolator(Spring.GLIDE)
            .setDuration(Spring.GLIDE_MS).withEndAction { if (!shown) lift.visibility = View.INVISIBLE }.start()
        bar.fade(!open)
        heading.fade(!held)
        buttons.fade(!held)
        timeline.held = held
        peek.show(held)
        raisePanel(open && shown)
        tabViews.forEachIndexed { index, view -> view.chosen = open && index == tab }
        upNext.animate().translationY(if (shown) -uf(OVER_THE_BAR) else 0f).setDuration(Spring.FADE_MS).start()
        player.place(
            when {
                !shown -> SubtitlePlace.NORMAL
                open || held -> SubtitlePlace.HIDDEN
                else -> SubtitlePlace.RAISED
            },
        )
    }

    private fun raisePanel(up: Boolean) {
        panel.visibility = View.VISIBLE
        panel.animate().alpha(if (up) 1f else 0f).translationY(if (up) 0f else uf(PlayerPanel.HEIGHT))
            .setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS)
            .withEndAction { if (zone != Zone.PANEL) panel.visibility = View.INVISIBLE }.start()
    }

    override fun focus(on: Boolean) {
        onTop = on
        light(on)
        if (on) wake(AFTER_MENU_MS)
    }

    private fun light(on: Boolean) {
        when (zone) {
            Zone.BUTTONS -> buttonViews[button].light(on)
            Zone.TABS -> tabViews[tab].light(on)
            Zone.PANEL -> panel.light(on)
            else -> Unit
        }
    }

    /* ---------- the remote ---------- */

    override fun key(key: Key, repeats: Int) {
        when {
            upNext.shown && key == Key.OK && zone <= Zone.BAR -> player.next?.let(player::open)
            upNext.shown && key == Key.BACK && zone <= Zone.BAR -> {
                player.goesOn = false
                upNext.hide()
            }
            key == Key.PLAY -> {
                val held = scrub.active
                commit()
                player.setPaused(!held && !player.paused)
                wake()
            }
            key == Key.NEXT -> player.next?.let(player::open)
            key == Key.PREVIOUS -> back()
            scrub.active -> scrubKey(key, repeats)
            else -> zoneKey(key, repeats)
        }
    }

    /** To the start, or to the episode before when it is there already. */
    private fun back() {
        val before = player.previous
        if (before != null && player.positionMs < JUST_STARTED_MS) player.open(before) else player.seek(0)
        wake()
    }

    private fun zoneKey(key: Key, repeats: Int) {
        when (zone) {
            Zone.OFF, Zone.BAR -> barKey(key, repeats)
            Zone.BUTTONS -> buttonKey(key)
            Zone.TABS -> tabKey(key)
            Zone.PANEL -> panelKey(key)
        }
    }

    private fun barKey(key: Key, repeats: Int) {
        when (key) {
            Key.OK -> {
                player.setPaused(!player.paused)
                wake()
            }
            Key.LEFT, Key.RIGHT -> sideways(if (key == Key.LEFT) -1 else 1, repeats)
            Key.UP -> {
                button = 0
                go(Zone.BUTTONS)
                wake(STAY_LONGER_MS)
            }
            Key.DOWN -> {
                tab = if (tabs.size > 1) 1 else 0
                go(Zone.TABS)
                wake(STAY_LONGER_MS)
            }
            Key.BACK -> if (shown && !player.paused) hide() else leave()
            else -> Unit
        }
    }

    private fun sideways(direction: Int, repeats: Int) {
        if (repeats > 1 || player.paused) return drag(direction, repeats)
        if (repeats > 0) return
        val target = player.positionMs + direction * player.skipMs
        skips.show(direction, player.skipMs)
        player.seek(target)
        glass.refresh()
        wake()
    }

    private fun buttonKey(key: Key) {
        wake(STAY_LONGER_MS)
        when (key) {
            Key.LEFT, Key.RIGHT -> {
                light(false)
                button = (button + if (key == Key.LEFT) -1 else 1).coerceIn(buttonViews.indices)
                light(true)
            }
            Key.OK -> {
                removeCallbacks(fallAsleep)
                buttonViews[button].press()
                menus.open(PlayerMenus.Kind.entries[button])
            }
            Key.DOWN -> go(Zone.BAR)
            Key.BACK -> hide()
            else -> Unit
        }
    }

    private fun tabKey(key: Key) {
        wake(STAY_LONGER_MS)
        when (key) {
            Key.LEFT, Key.RIGHT -> {
                light(false)
                tab = (tab + if (key == Key.LEFT) -1 else 1).coerceIn(tabViews.indices)
                light(true)
            }
            Key.OK, Key.DOWN -> {
                panel.show(tabs[tab])
                go(Zone.PANEL)
            }
            Key.UP -> go(Zone.BAR)
            Key.BACK -> hide()
            else -> Unit
        }
    }

    private fun panelKey(key: Key) {
        when (key) {
            Key.LEFT, Key.RIGHT -> panel.move(key)
            Key.OK -> {
                panel.press()
                if (zone == Zone.PANEL) go(Zone.BAR)
                wake()
            }
            Key.UP, Key.BACK -> {
                go(Zone.TABS)
                wake(STAY_LONGER_MS)
            }
            else -> Unit
        }
    }

    /* ---------- moving the playhead ---------- */

    private fun drag(direction: Int, repeats: Int) {
        removeCallbacks(fallAsleep)
        val began = !scrub.active
        val at = scrub.move(direction, repeats)
        wake()
        removeCallbacks(fallAsleep)
        if (began) arrange()
        timeline.show(at, player.durationMs)
        peek.look(at, timeline.playhead)
    }

    private fun scrubKey(key: Key, repeats: Int) {
        when (key) {
            Key.LEFT, Key.RIGHT -> drag(if (key == Key.LEFT) -1 else 1, repeats)
            Key.OK -> {
                commit()
                player.setPaused(false)
                wake()
            }
            Key.BACK, Key.UP, Key.DOWN -> {
                scrub.cancel()
                arrange()
                wake()
            }
            else -> Unit
        }
    }

    private fun commit() {
        val target = scrub.atMs ?: return
        scrub.leave()
        player.seek(target)
        glass.refresh()
        arrange()
    }

    private fun findSubtitles() = FindPage(stage, player, glass::still)

    private companion object {
        const val SIDE = 80
        const val BUTTON = 72
        const val BUTTON_GAP = 24
        const val TAB = 66
        const val SLIDE = 26
        const val RISE = 392
        const val OVER_THE_BAR = 270
        const val TICK_MS = 200L
        const val SLOW_MS = 400L
        const val STAY_MS = 4200L
        const val STAY_LONGER_MS = 8000L
        const val AFTER_MENU_MS = 6000L
        const val PATIENCE_MS = 700L
        const val UP_NEXT_MS = 10_000L
        const val LONG_ENOUGH_MS = 60_000L
        const val JUST_STARTED_MS = 10_000L
    }
}
