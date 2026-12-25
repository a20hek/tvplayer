package app.mpvnova.player.ui

import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** A word at the top of the screen that something was done. */
internal class Toast(private val stage: Stage, icon: Icon, text: String) {
    private val view = LinearLayout(stage.context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(u(26), 0, u(34), 0)
        val sign = ImageView(context).apply { setImageDrawable(IconDrawable(icon, u(SIGN))) }
        addView(sign, LinearLayout.LayoutParams(u(SIGN), u(SIGN)))
        addView(context.label(TEXT, Weight.SEMIBOLD).apply { this.text = text }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { marginStart = u(16) })
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        elevation = uf(LIFT)
    }

    init {
        stage.photograph()
        view.background = Glass(view, stage.backdrop, GlassKind.THICK, stage.uf(HEIGHT))
        stage.place(view, top = TOP, height = HEIGHT)
        (view.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        view.translationY = -stage.uf(AWAY)
        view.animate().translationY(0f).setInterpolator(Spring.POP).setDuration(Spring.GLIDE_MS).start()
        view.postDelayed(::leave, SHOWN_MS)
    }

    fun leave() {
        view.animate().translationY(-stage.uf(AWAY)).setInterpolator(Spring.GLIDE).setDuration(Spring.GLIDE_MS)
            .withEndAction { stage.removeView(view) }.start()
    }

    private companion object {
        const val SIGN = 28
        const val TEXT = 27
        const val HEIGHT = 76
        const val TOP = 60
        const val AWAY = 180
        const val LIFT = 60
        const val SHOWN_MS = 2200L
    }
}
