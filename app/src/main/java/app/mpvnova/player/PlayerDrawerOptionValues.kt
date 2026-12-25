package app.mpvnova.player

@Suppress("CyclomaticComplexMethod")
internal fun MPVActivity.drawerOptionValue(option: PlayerDrawerOption): String = when (option) {
    PlayerDrawerOption.PREFERRED_DECODER -> {
        val mode = normalizedPreferredDecoderMode(decoderFallback.preferredDecoderMode)
        decoderModeCompactLabel(mode)
    }
    PlayerDrawerOption.SOFTWARE_FALLBACKS -> softwareFallbackCompactValue(
        this,
        SoftwareFallbackState(
            mpeg2 = decoderFallback.mpeg2SoftwareFallbackEnabled,
            mpeg4 = decoderFallback.mpeg4SoftwareFallbackEnabled,
            interlaced = decoderFallback.interlacedSoftwareFallbackEnabled,
        ),
    )
    PlayerDrawerOption.DEINTERLACING -> videoDeinterlaceDrawerValue()
    PlayerDrawerOption.SEEK_STEP -> seekStepLabel(seekStepMs)
}
