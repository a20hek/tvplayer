package app.mpvnova.player

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.preference.PreferenceManager

internal const val PREF_VIDEO_DEINTERLACE = "video_deinterlace"
internal const val MPVNOVA_DEINT_FILTER_LABEL = "@mpvnova-deint"
internal const val MPVNOVA_DEINT_YADIF_BOB_FILTER = "$MPVNOVA_DEINT_FILTER_LABEL:yadif=mode=send_field"
internal const val MPVNOVA_DEINT_YADIF_FRAME_FILTER = "$MPVNOVA_DEINT_FILTER_LABEL:yadif=mode=send_frame"

internal enum class VideoDeinterlaceMode(
    val prefValue: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val compactLabelRes: Int,
    @param:StringRes val detailRes: Int,
) {
    OFF(
        prefValue = "no",
        titleRes = R.string.video_processing_disabled,
        compactLabelRes = R.string.video_processing_disabled,
        detailRes = R.string.video_deinterlace_off_detail,
    ),
    AUTO(
        prefValue = "auto",
        titleRes = R.string.video_deinterlace_auto_title,
        compactLabelRes = R.string.video_deinterlace_auto_compact,
        detailRes = R.string.video_deinterlace_auto_detail,
    ),
    BWDIF(
        prefValue = "bwdif",
        titleRes = R.string.video_deinterlace_bwdif_title,
        compactLabelRes = R.string.video_deinterlace_bwdif_compact,
        detailRes = R.string.video_deinterlace_bwdif_detail,
    ),
    YADIF_BOB(
        prefValue = "yadif_bob",
        titleRes = R.string.video_deinterlace_yadif_bob_title,
        compactLabelRes = R.string.video_deinterlace_yadif_bob_compact,
        detailRes = R.string.video_deinterlace_yadif_bob_detail,
    ),
    YADIF(
        prefValue = "yadif",
        titleRes = R.string.video_deinterlace_yadif_title,
        compactLabelRes = R.string.video_deinterlace_yadif_compact,
        detailRes = R.string.video_deinterlace_yadif_detail,
    );

    companion object {
        fun fromPref(value: String?): VideoDeinterlaceMode =
            entries.firstOrNull { it.prefValue == value } ?: OFF
    }
}

internal fun SharedPreferences.videoDeinterlaceMode(): VideoDeinterlaceMode =
    VideoDeinterlaceMode.fromPref(getString(PREF_VIDEO_DEINTERLACE, VideoDeinterlaceMode.OFF.prefValue))

internal fun MPVActivity.videoDeinterlaceDrawerValue(): String {
    val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
    return getString(prefs.videoDeinterlaceMode().compactLabelRes)
}

internal fun MPVActivity.setVideoDeinterlace(mode: VideoDeinterlaceMode) {
    val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
    prefs.edit().putString(PREF_VIDEO_DEINTERLACE, mode.prefValue).apply()
    mpvCommand(arrayOf("vf", "remove", MPVNOVA_DEINT_FILTER_LABEL))
    when (mode) {
        VideoDeinterlaceMode.AUTO -> setRuntimeOption("deinterlace", "auto")
        VideoDeinterlaceMode.BWDIF -> setRuntimeOption("deinterlace", "yes")
        VideoDeinterlaceMode.YADIF_BOB -> {
            setRuntimeOption("deinterlace", "no")
            mpvCommand(arrayOf("vf", "add", MPVNOVA_DEINT_YADIF_BOB_FILTER))
        }
        VideoDeinterlaceMode.YADIF -> {
            setRuntimeOption("deinterlace", "no")
            mpvCommand(arrayOf("vf", "add", MPVNOVA_DEINT_YADIF_FRAME_FILTER))
        }
        VideoDeinterlaceMode.OFF -> setRuntimeOption("deinterlace", "no")
    }
    refreshDrawerRowsIfVisible(DrawerTab.VIDEO)
}

internal fun MPVView.applyFastDecodePreference(enabled: Boolean) {
    setRuntimeOption("vd-lavc-fast", if (enabled) "yes" else "no")
    setRuntimeOption("vd-lavc-skiploopfilter", if (enabled) "nonkey" else "default")
}
