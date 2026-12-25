package app.mpvnova.player

import java.util.Locale
/**
 * Picker UI state snapshots for the subtitle controls (sub scale, sub
 * position, secondary sub position, secondary sub picker). Each value
 * gets a [MediaPickerDialog.ValueState] describing whether the +/- buttons
 * can move further, whether the slot is in the "on" state, and the label
 * text the picker should render.
 *
 * Read-only state shaping: the actual property writes that change subtitle
 * scale/position live in MPVActivitySubtitleApply.kt.
 */

internal fun MPVActivity.currentSubScaleState(): MediaPickerDialog.ValueState {
    val maxLevel = SUB_SCALE_STEPS.lastIndex
    return MediaPickerDialog.ValueState(
        label = getSubScaleLabel(),
        active = isSubScaleOn(),
        canDecrease = subtitleState.subScaleLevel > 0,
        canIncrease = subtitleState.subScaleLevel < maxLevel,
    )
}

internal fun MPVActivity.currentSubPosState(): MediaPickerDialog.ValueState {
    val maxLevel = SUB_POSITION_STEPS.lastIndex
    return MediaPickerDialog.ValueState(
        label = getSubPosLabel(),
        active = isSubPosOn(),
        canDecrease = subtitleState.subPosLevel > 0,
        canIncrease = subtitleState.subPosLevel < maxLevel,
    )
}

internal fun MPVActivity.currentSecondaryPosState(): MediaPickerDialog.ValueState {
    val maxLevel = SUB_POSITION_STEPS.lastIndex
    // Secondary subs only render when a secondary track is on, so the
    // position controls are useless otherwise — dim and disable them
    // until the user actually enables a secondary track.
    val secondaryOn = psc.secondarySid != -1
    return MediaPickerDialog.ValueState(
        label = getSecondaryPosLabel(),
        active = isSecondaryPosOn() && secondaryOn,
        enabled = secondaryOn,
        canDecrease = secondaryOn && subtitleState.secondaryPosLevel > 0,
        canIncrease = secondaryOn && subtitleState.secondaryPosLevel < maxLevel,
    )
}

internal fun MPVActivity.currentSecondarySubState(): MediaPickerDialog.ValueState {
    val available = availableSecondarySubTracks()
    if (available.isEmpty()) {
        return MediaPickerDialog.ValueState(
            label = getString(R.string.sub_secondary_unavailable),
            active = false,
            enabled = false,
            canDecrease = false,
            canIncrease = false,
        )
    }
    val currentSid = psc.secondarySid
    val on = currentSid != -1 && available.any { it.mpvId == currentSid }
    return MediaPickerDialog.ValueState(
        label = if (on) "#$currentSid" else getString(R.string.status_off),
        active = on,
        // +/- now cycles through Off → every available track → back to Off,
        // so both directions are always available when there's at least
        // one alternate track to choose from.
        canDecrease = true,
        canIncrease = true,
    )
}

internal fun MPVActivity.currentSubFilterStates(): MediaPickerDialog.SubFilterStates {
    return MediaPickerDialog.SubFilterStates(
        subScale = currentSubScaleState(),
        subPos = currentSubPosState(),
        secondaryPos = currentSecondaryPosState(),
        secondarySub = currentSecondarySubState(),
    )
}

internal fun MPVActivity.isSubScaleOn() = SUB_SCALE_STEPS[subtitleState.subScaleLevel] != DEFAULT_SUB_SCALE

internal fun MPVActivity.isSubPosOn() = SUB_POSITION_STEPS[subtitleState.subPosLevel] != DEFAULT_SUB_POSITION_PERCENT

internal fun MPVActivity.isSecondaryPosOn() =
    SUB_POSITION_STEPS[subtitleState.secondaryPosLevel] != DEFAULT_SECONDARY_SUB_POSITION_PERCENT

internal fun MPVActivity.getSubScaleLabel(): String =
    if (isSubScaleOn()) String.format(Locale.US, "%.2fx", SUB_SCALE_STEPS[subtitleState.subScaleLevel])
    else getString(R.string.sub_scale_default)

internal fun MPVActivity.getSubPosLabel(): String =
    if (isSubPosOn()) "${SUB_POSITION_STEPS[subtitleState.subPosLevel]}%"
    else getString(R.string.sub_pos_default)

internal fun MPVActivity.getSecondaryPosLabel(): String =
    if (isSecondaryPosOn()) "${SUB_POSITION_STEPS[subtitleState.secondaryPosLevel]}%"
    else getString(R.string.sub_pos_default)
