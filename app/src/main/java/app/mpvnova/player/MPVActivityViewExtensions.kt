package app.mpvnova.player

import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.View
import android.widget.ImageView
import android.widget.TextView

internal fun TextView.setTextIfChanged(newText: CharSequence?) {
    val resolvedText = newText ?: ""
    if (!TextUtils.equals(text, resolvedText))
        text = resolvedText
}

internal fun View.setVisibilityIfChanged(newVisibility: Int) {
    if (visibility != newVisibility)
        visibility = newVisibility
}

internal fun ImageView.setImageTintColorIfChanged(color: Int) {
    if (imageTintList?.defaultColor != color)
        imageTintList = ColorStateList.valueOf(color)
}
