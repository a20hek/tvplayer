package app.mpvnova.player

import androidx.annotation.StringRes

internal fun MPVActivity.pickSpeed() {
    if (rejectSpeedWhilePassthrough()) return
    val picker = dialogCache.speedPickerDialog ?: SpeedPickerDialog().also {
        dialogCache.speedPickerDialog = it
    }
    val restore = keepPlaybackForDialog()
    genericPickerDialog(picker, R.string.title_speed_dialog, "speed") {
        restore()
        reopenDrawerIfPending()
    }
}

internal fun MPVActivity.genericPickerDialog(
    picker: PickerDialog,
    @StringRes titleRes: Int,
    property: String,
    restoreState: StateRestoreCallback,
) {
    val pickerView = picker.buildView(layoutInflater)
    picker.number = mpvGetPropertyDouble(property)
    showPlayerPickerDialog(
        titleRes = titleRes,
        contentView = pickerView,
        restoreState = restoreState,
        layout = PlayerDialogLayout(
            widthFraction = 0.46f,
            maxWidthDp = 560f,
        ),
    ) {
        picker.number?.let {
            if (picker.isInteger()) mpvSetPropertyInt(property, it.toInt())
            else mpvSetPropertyDouble(property, it)
        }
    }
}
