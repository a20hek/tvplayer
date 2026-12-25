package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import app.mpvnova.player.library.Library

/** Whether the app may read the drives, and the question to Android about it. */
internal interface StorageAccess {
    val granted: Boolean
    fun ask()
}

/** What Home says while there is nothing to watch: why, and what to do about it. */
@SuppressLint("ViewConstructor")
internal class Nothing(private val browser: Browser) : LinearLayout(browser.stage.context) {
    private val backdrop = Backdrop()
    private val sign = ImageView(context)
    private val name = context.label(58, Weight.BOLD, leading = 1.15, tracking = -0.03)
    private val words = context.label(27, color = Ink.white(0.58), leading = 1.5, lines = 3)
    private val button = GlassButton(context, backdrop, null, "Allow Access")
    private var act: (() -> Unit)? = null

    init {
        name.gravity = Gravity.CENTER
        words.gravity = Gravity.CENTER
        orientation = VERTICAL
        gravity = Gravity.CENTER
        clipChildren = false
        visibility = View.GONE
        val wrap = LayoutParams.WRAP_CONTENT
        addView(sign, LayoutParams(u(SIGN), u(SIGN)))
        addView(name, LayoutParams(wrap, wrap).apply { topMargin = u(30) })
        addView(words, LayoutParams(u(860), wrap).apply { topMargin = u(14) })
        addView(button, LayoutParams(wrap, wrap).apply { topMargin = u(44) })
    }

    fun show(visible: Boolean) {
        visibility = if (visible) View.VISIBLE else View.GONE
        sign.clearAnimation()
        if (!visible) return
        when {
            !browser.access.granted -> say(
                Icon.DRIVE, "Your Videos, Right Here",
                "Allow access to files, so the videos on this TV and on connected drives can be shown and played. " +
                    "They stay on this TV.",
                "Allow Access", browser.access::ask,
            )
            !browser.shelf.ready -> {
                say(null, "Looking Through Your Drives", "", null) {}
                sign.setImageDrawable(Spinner(uf(6), android.graphics.Color.WHITE))
                sign.startAnimation(Spinner.turning())
            }
            else -> say(
                Icon.DRIVE, "No Videos Yet", "Connect a drive with videos on it. They show up here on their own.",
                "Look Again",
            ) { Library.refresh(context) }
        }
    }

    private fun say(icon: Icon?, title: String, detail: String, action: String?, act: () -> Unit) {
        sign.setImageDrawable(icon?.let { IconDrawable(it, u(SIGN)).apply { tint(Ink.white(0.58)) } })
        name.text = title
        words.say(detail)
        button.visibility = if (action == null) View.INVISIBLE else View.VISIBLE
        action?.let(button::title)
        this.act = act.takeIf { action != null }
    }

    fun light(on: Boolean) = button.light(on && act != null)

    fun press(key: Key) {
        if (key != Key.OK && key != Key.PLAY) return
        button.press()
        act?.invoke()
    }

    private companion object { const val SIGN = 96 }
}
