package app.mpvnova.player.preferences

import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import app.mpvnova.player.PREF_VIDEO_DEINTERLACE
import app.mpvnova.player.R
import app.mpvnova.player.VideoDeinterlaceMode
import app.mpvnova.player.videoDeinterlaceMode

internal fun PreferenceFragmentCompat.bindDeinterlacePreference() {
    val preference = findPreference<Preference>(PREF_VIDEO_DEINTERLACE) ?: return
    val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
    fun updateSummary() {
        preference.summary = getString(prefs.videoDeinterlaceMode().titleRes)
    }
    updateSummary()
    preference.setOnPreferenceClickListener {
        val selected = prefs.videoDeinterlaceMode()
        requireActivity().showSettingsChoiceDialog(
            title = getString(R.string.pref_video_deinterlace_title),
            items = VideoDeinterlaceMode.entries.map { mode ->
                SettingsChoiceItem(
                    title = getString(mode.titleRes),
                    detail = getString(mode.detailRes),
                    checked = mode == selected,
                ) {
                    prefs.edit().putString(PREF_VIDEO_DEINTERLACE, mode.prefValue).apply()
                    updateSummary()
                }
            },
            message = getString(R.string.pref_video_deinterlace_summary),
        )
        true
    }
}
