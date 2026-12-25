package app.mpvnova.player

internal fun buildSubScaleSteps(): DoubleArray =
    (SUB_SCALE_MIN_HUNDREDTHS..SUB_SCALE_MAX_HUNDREDTHS step SUB_SCALE_STEP_HUNDREDTHS)
        .map { hundredths -> hundredths / PERCENT_SCALE_DOUBLE }
        .toDoubleArray()
