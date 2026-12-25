package app.mpvnova.player.preferences

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.OneShotPreDrawListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.mpvnova.player.R
import app.mpvnova.player.StackedDialogManager
import app.mpvnova.player.databinding.DialogSettingsTextViewerBinding
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

private const val TEXT_VIEWER_WIDTH_FRACTION = 0.68f
private const val TEXT_VIEWER_MAX_WIDTH_DP = 760f
private const val TEXT_VIEWER_MAX_HEIGHT_DP = 340f
private const val TEXT_VIEWER_MAX_HEIGHT_FRACTION = 0.52f

private val LICENSE_IO_EXECUTOR = Executors.newSingleThreadExecutor { task ->
    Thread(task, "mpvNova-license-io").apply { isDaemon = true }
}

internal fun Activity.showOpenSourceLicensesDialog() {
    if (isFinishing || isDestroyed) return
    val items = listOf(
        SettingsChoiceItem(
            title = getString(R.string.license_third_party_title),
            detail = getString(R.string.license_third_party_detail),
            checked = false,
            onClick = {
                showAssetTextDialog(
                    getString(R.string.license_third_party_title),
                    "licenses/THIRD_PARTY_LICENSES.txt",
                )
            },
        ),
        SettingsChoiceItem(
            title = getString(R.string.license_gplv3_title),
            detail = getString(R.string.license_gplv3_detail),
            checked = false,
            onClick = {
                showAssetTextDialog(
                    getString(R.string.license_gplv3_title),
                    "licenses/COPYING.GPLv3",
                )
            },
        ),
        SettingsChoiceItem(
            title = getString(R.string.license_mit_title),
            detail = getString(R.string.license_mit_detail),
            checked = false,
            onClick = {
                showAssetTextDialog(
                    getString(R.string.license_mit_title),
                    "licenses/LICENSE.MIT",
                )
            },
        ),
    )
    showSettingsChoiceDialog(
        title = getString(R.string.pref_open_source_licenses_title),
        items = items,
        message = getString(R.string.license_picker_message),
    )
}

internal fun Activity.showPrivacySummaryDialog() {
    showAssetTextDialog(
        getString(R.string.pref_privacy_summary_title),
        "licenses/PRIVACY_SUMMARY.txt",
    )
}

private fun Activity.showAssetTextDialog(title: CharSequence, assetPath: String) {
    if (isFinishing || isDestroyed) return
    val binding = DialogSettingsTextViewerBinding.inflate(LayoutInflater.from(this))
    binding.viewerTitle.text = title
    binding.viewerBody.typeface = Typeface.MONOSPACE
    binding.viewerBody.setText(R.string.license_loading)
    val metrics = resources.displayMetrics
    val maxHeightDpPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        TEXT_VIEWER_MAX_HEIGHT_DP,
        metrics,
    ).toInt()
    binding.viewerScroll.maxHeightPx = minOf(
        maxHeightDpPx,
        (metrics.heightPixels * TEXT_VIEWER_MAX_HEIGHT_FRACTION).toInt(),
    )
    val dialog = AlertDialog.Builder(this).setView(binding.root).create()
    binding.viewerCloseBtn.setOnClickListener { dialog.dismiss() }
    dialog.dismissOnHostDestroy(this)
    dialog.show()
    dialog.styleAsWideTvTextPanel()
    binding.viewerScroll.post { binding.viewerScroll.requestFocus() }
    loadAssetTextAsync(
        assetPath = assetPath,
        dialog = dialog,
        bodyView = binding.viewerBody,
        scrollView = binding.viewerScroll,
        closeButton = binding.viewerCloseBtn,
    )
}

private fun Activity.loadAssetTextAsync(
    assetPath: String,
    dialog: Dialog,
    bodyView: TextView,
    scrollView: ScrollView,
    closeButton: View,
) {
    val activityRef = WeakReference(this)
    val dialogRef = WeakReference(dialog)
    val bodyRef = WeakReference(bodyView)
    val scrollRef = WeakReference(scrollView)
    val closeRef = WeakReference(closeButton)
    val appAssets = applicationContext.assets
    val fallbackError = getString(R.string.license_load_failed)
    LICENSE_IO_EXECUTOR.execute {
        val text = try {
            appAssets.open(assetPath).bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            fallbackError
        }
        val host = activityRef.get() ?: return@execute
        host.runOnUiThread {
            val activeDialog = dialogRef.get() ?: return@runOnUiThread
            val activeBody = bodyRef.get() ?: return@runOnUiThread
            if (host.isFinishing || host.isDestroyed || !activeDialog.isShowing) return@runOnUiThread
            activeBody.text = text
            updateViewerFocusAfterLoad(scrollRef, closeRef)
        }
    }
}

private fun updateViewerFocusAfterLoad(
    scrollRef: WeakReference<ScrollView>,
    closeRef: WeakReference<View>,
) {
    val scroll = scrollRef.get() ?: return
    OneShotPreDrawListener.add(scroll) {
        val activeScroll = scrollRef.get() ?: return@add
        if (!activeScroll.isAttachedToWindow) return@add
        if (!activeScroll.canScrollVertically(1)) {
            activeScroll.isFocusable = false
            closeRef.get()?.requestFocus()
        }
    }
}

private fun Dialog.dismissOnHostDestroy(activity: Activity) {
    val lifecycle = (activity as? LifecycleOwner)?.lifecycle ?: return
    val dialogRef = WeakReference(this)
    val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_DESTROY) {
            dialogRef.get()?.dismiss()
        }
    }
    lifecycle.addObserver(observer)
    setOnDismissListener { lifecycle.removeObserver(observer) }
}

private fun Dialog.styleAsWideTvTextPanel() {
    val metrics = context.resources.displayMetrics
    val maxWidthPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        TEXT_VIEWER_MAX_WIDTH_DP,
        metrics,
    ).toInt()
    window?.apply {
        setBackgroundDrawableResource(android.R.color.transparent)
        decorView.setPadding(0, 0, 0, 0)
        setLayout(
            minOf((metrics.widthPixels * TEXT_VIEWER_WIDTH_FRACTION).toInt(), maxWidthPx),
            WindowManager.LayoutParams.WRAP_CONTENT,
        )
    }
    StackedDialogManager.register(context, this)
}
