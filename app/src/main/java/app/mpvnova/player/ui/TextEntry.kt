package app.mpvnova.player.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout

/** What to ask for with a [TextEntry]. */
internal class Question(val title: String, val help: String, val icon: Icon = Icon.KEY, val hidden: Boolean = false)

/**
 * Asks for a key, a name or a password. [submit] gets the text and answers through its second argument:
 * null when all went well, otherwise what went wrong. While it is open the screen can't be recorded.
 */
internal class TextEntry(
    private val stage: Stage,
    question: Question,
    private val submit: (String, (String?) -> Unit) -> Unit,
) : Layer {
    private val context: Context = stage.context
    private val window = (context as Activity).window
    private val screen = FrameLayout(context).apply { setBackgroundColor(Ink.black(0.62)) }
    private val status = context.label(25, color = Ink.white(0.62), leading = 1.4, lines = 3)
    private val field = EditText(context).apply {
        typeface = Weight.MEDIUM.typeface(context)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, uf(32))
        setTextColor(Ink.BLACK)
        background = roundRect(Color.WHITE, uf(20))
        setPadding(u(30), 0, u(30), 0)
        isSingleLine = true
        filters = arrayOf(InputFilter.LengthFilter(MAX_LENGTH))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            if (question.hidden) InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        // Nothing typed here may be learned by the keyboard.
        @SuppressLint("InlinedApi")
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        importantForAutofill()
        setOnEditorActionListener { _, _, _ -> send(); true }
    }
    private var busy = false

    init {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        stage.photograph()
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass(this, stage.backdrop, GlassKind.THICK, uf(44))
            setPadding(u(48), u(44), u(48), u(44))
        }
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT
        val name = context.label(40, Weight.BOLD, tracking = -0.03).apply { text = question.title }
        sheet.addView(name, LinearLayout.LayoutParams(FILL, wrap))
        status.text = question.help
        sheet.addView(status, status.across(top = 10))
        sheet.addView(field, LinearLayout.LayoutParams(FILL, context.u(84)).apply { topMargin = context.u(28) })
        // Above the middle, where the keyboard doesn't cover it.
        screen.place(sheet, top = 110, width = 1000)
        (sheet.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        screen.alpha = 0f
        stage.addView(screen, FrameLayout.LayoutParams(FILL, FILL))
        screen.animate().alpha(1f).setDuration(Spring.FADE_MS).start()
        stage.open(this)
    }

    override fun focus(on: Boolean) {
        if (!on) return
        field.requestFocus()
        field.post(::showKeyboard)
    }

    override fun key(key: Key, repeats: Int) {
        when (key) {
            Key.OK -> if (field.text.isEmpty()) showKeyboard() else send()
            Key.BACK -> close()
            else -> showKeyboard()
        }
    }

    private fun showKeyboard() { keyboard().showSoftInput(field, 0) }

    private fun keyboard() = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun send() {
        val text = field.text.toString().trim()
        if (busy || text.isEmpty()) return
        busy = true
        keyboard().hideSoftInputFromWindow(field.windowToken, 0)
        status.text = "Checking…"
        submit(text) { problem ->
            busy = false
            if (problem == null) close() else status.text = problem
        }
    }

    private fun close() {
        if (screen.parent == null) return
        keyboard().hideSoftInputFromWindow(field.windowToken, 0)
        field.text.clear()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        stage.close(this)
        stage.removeView(screen)
    }

    private fun EditText.importantForAutofill() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
    }

    private companion object { const val MAX_LENGTH = 512 }
}
