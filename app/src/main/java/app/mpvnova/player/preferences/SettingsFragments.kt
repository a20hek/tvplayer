package app.mpvnova.player.preferences

import android.os.Bundle
import android.text.InputType
import android.view.View
import androidx.annotation.XmlRes
import androidx.fragment.app.Fragment
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.Preference.SummaryProvider
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import androidx.recyclerview.widget.RecyclerView
import app.mpvnova.player.AUDIO_PASSTHROUGH_MANUAL
import app.mpvnova.player.BuildConfig
import app.mpvnova.player.PREF_AUDIO_PASSTHROUGH_CODECS
import app.mpvnova.player.PREF_AUDIO_PASSTHROUGH_MODE
import app.mpvnova.player.R
import app.mpvnova.player.SEEK_STEP_DEFAULT_SEC
import app.mpvnova.player.SEEK_STEP_MAX_SEC
import app.mpvnova.player.SEEK_STEP_MIN_SEC
import app.mpvnova.player.SubtitleProviderSettings
import app.mpvnova.player.TvWeightedLinearLayoutManager
import app.mpvnova.player.UiScale

private object PreferenceFocusMemory {
    var pendingKey: String? = null

    fun consumeIfMatches(key: String): String? {
        val current = pendingKey ?: return null
        if (current != key) return null
        pendingKey = null
        return current
    }
}

interface SettingsHostNavigator {
    val hasSettingsBackTarget: Boolean
    val isSettingsPaneFocused: Boolean
    fun navigateSettingsBack(): Boolean
    fun returnFocusToRail()
    fun popSettingsSubScreen(): Boolean
}

internal fun Fragment.resetSettingsScrollbarThumb() {
    activity?.findViewById<View>(R.id.settingsScrollbarThumb)?.let { thumb ->
        app.mpvnova.player.TvScrollbars.resetThumb(thumb)
        thumb.scaleY = 1f
    }
}

abstract class StyledPreferenceFragment(
    @param:XmlRes private val preferencesRes: Int,
) : PreferenceFragmentCompat() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(preferencesRes, rootKey)
        styleCategoryHeaders()
        onPreferencesLoaded()
    }

    override fun onCreateLayoutManager(): RecyclerView.LayoutManager =
        TvWeightedLinearLayoutManager(requireContext()).apply {
            revealNonFocusableTopHeader = true
        }

    private fun styleCategoryHeaders() {
        val screen = preferenceScreen ?: return
        for (index in 0 until screen.preferenceCount) {
            (screen.getPreference(index) as? PreferenceCategory)?.layoutResource =
                R.layout.preference_category_header
        }
    }

    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> =
        createStyledPreferenceAdapter(preferenceScreen)

    protected open fun onPreferencesLoaded() = Unit

    override fun onDisplayPreferenceDialog(preference: Preference) {
        when (preference) {
            is ListPreference -> showStyledListPreferenceDialog(preference)
            is EditTextPreference -> showStyledEditTextPreferenceDialog(preference)
            is MultiSelectListPreference -> showStyledMultiSelectListPreferenceDialog(preference)
            else -> super.onDisplayPreferenceDialog(preference)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setDivider(null)
        setDividerHeight(0)
        configureStyledPreferenceListView()
    }

    override fun onDestroyView() {
        resetSettingsScrollbarThumb()
        super.onDestroyView()
    }

    protected fun restorePreferenceRowFocus(key: String) {
        val rv = listView ?: return
        val allowFocus = (activity as? SettingsHostNavigator)?.isSettingsPaneFocused ?: true
        if (!allowFocus) return
        rv.post {
            val adapter = rv.adapter as? StyledPreferenceAdapter ?: return@post
            val position = adapter.positionForKey(key)
            if (position == RecyclerView.NO_POSITION) return@post
            rv.scrollToPosition(position)
            rv.post {
                rv.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
            }
        }
    }
}

class GeneralPreference : StyledPreferenceFragment(R.xml.pref_general) {
    override fun onPreferencesLoaded() {
        bindSeekStepPreference()
        bindAudioPassthroughPreferences()
        refreshOnlineSubtitlesSummary()
    }

    override fun onResume() {
        super.onResume()
        refreshOnlineSubtitlesSummary()
        refreshAudioPassthroughPreferences()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden) {
            refreshOnlineSubtitlesSummary()
            refreshAudioPassthroughPreferences()
        }
    }

    private fun bindAudioPassthroughPreferences() {
        val modePref = findPreference<ListPreference>(PREF_AUDIO_PASSTHROUGH_MODE) ?: return
        val codecsPref = findPreference<MultiSelectListPreference>(PREF_AUDIO_PASSTHROUGH_CODECS) ?: return
        modePref.setOnPreferenceChangeListener { _, newValue ->
            updateAudioPassthroughCodecsState(codecsPref, newValue as? String)
            true
        }
        codecsPref.setOnPreferenceChangeListener { _, newValue ->
            @Suppress("UNCHECKED_CAST")
            val selected = newValue as? Set<String>
            updateAudioPassthroughCodecsState(codecsPref, modePref.value, selected)
            true
        }
        updateAudioPassthroughCodecsState(codecsPref, modePref.value)
    }

    private fun refreshAudioPassthroughPreferences() {
        val modePref = findPreference<ListPreference>(PREF_AUDIO_PASSTHROUGH_MODE) ?: return
        val codecsPref = findPreference<MultiSelectListPreference>(PREF_AUDIO_PASSTHROUGH_CODECS) ?: return
        updateAudioPassthroughCodecsState(codecsPref, modePref.value)
    }

    private fun updateAudioPassthroughCodecsState(
        codecsPref: MultiSelectListPreference,
        mode: String?,
        overrideSelected: Set<String>? = null,
    ) {
        val isManual = mode == AUDIO_PASSTHROUGH_MANUAL
        codecsPref.isEnabled = isManual
        if (!isManual) {
            codecsPref.summary = getString(R.string.pref_audio_passthrough_codecs_summary)
            return
        }
        val selected = overrideSelected ?: codecsPref.values
        val entries = codecsPref.entries
        val entryValues = codecsPref.entryValues
        val labels = if (entries != null && entryValues != null) {
            entryValues.indices
                .filter { entryValues[it].toString() in selected }
                .map { entries[it].toString() }
        } else {
            emptyList()
        }
        codecsPref.summary = if (labels.isEmpty()) {
            getString(R.string.pref_audio_passthrough_codecs_none)
        } else {
            labels.joinToString(", ")
        }
    }

    private fun refreshOnlineSubtitlesSummary() {
        val pref = findPreference<Preference>("pref_sub_opensubtitles") ?: return
        pref.summary = SubtitleProviderSettings.configuredSummary(requireContext())
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        val listPref = preference as? ListPreference
        if (listPref?.key == "seek_step_seconds") {
            showSeekStepChoiceDialog(listPref)
            return
        }
        super.onDisplayPreferenceDialog(preference)
    }

    private fun bindSeekStepPreference() {
        val seekStepPref = findPreference<ListPreference>("seek_step_seconds") ?: return
        seekStepPref.summaryProvider = SummaryProvider<ListPreference> { pref ->
            seekStepSummary(pref.value)
        }
    }

    private fun showSeekStepChoiceDialog(pref: ListPreference) {
        val entries = pref.entries ?: return
        val values = pref.entryValues ?: return
        val presetValues = values.map { it.toString() }.filter { it != "custom" }
        val items = entries.indices.map { index ->
            val value = values[index].toString()
            if (value == "custom") {
                SettingsChoiceItem(title = entries[index], checked = pref.value !in presetValues) {
                    showCustomSeekStepDialog(pref)
                }
            } else {
                SettingsChoiceItem(title = entries[index], checked = pref.value == value) {
                    if (pref.callChangeListener(value)) {
                        pref.value = value
                    }
                }
            }
        }
        showSettingsChoiceDialog(
            title = pref.dialogTitle ?: pref.title ?: "",
            items = items,
            message = pref.dialogMessage,
        )
    }

    private fun seekStepSummary(value: String?): String {
        val seconds = value?.toIntOrNull()?.coerceIn(SEEK_STEP_MIN_SEC, SEEK_STEP_MAX_SEC)
            ?: SEEK_STEP_DEFAULT_SEC
        return getString(R.string.seek_step_seconds_value, seconds)
    }

    private fun showCustomSeekStepDialog(pref: ListPreference) {
        showSettingsInputDialog(
            title = getString(R.string.pref_seek_step_custom_title),
            message = getString(R.string.pref_seek_step_custom_message),
            initialValue = (pref.value?.toIntOrNull() ?: SEEK_STEP_DEFAULT_SEC).toString(),
            inputType = InputType.TYPE_CLASS_NUMBER,
        ) { value ->
            val seconds = value.toIntOrNull()
                ?.coerceIn(SEEK_STEP_MIN_SEC, SEEK_STEP_MAX_SEC)
                ?: SEEK_STEP_DEFAULT_SEC
            pref.value = seconds.toString()
        }
    }
}

class VideoPreference : StyledPreferenceFragment(R.xml.pref_video) {
    override fun onPreferencesLoaded() = bindDeinterlacePreference()
}

class UIPreference : StyledPreferenceFragment(R.xml.pref_ui) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val allowPaneFocus = (activity as? SettingsHostNavigator)?.isSettingsPaneFocused ?: true
        val pendingKey = PreferenceFocusMemory.consumeIfMatches(UiScale.PREF_KEY)
        if (pendingKey != null && allowPaneFocus) {
            restorePreferenceRowFocus(pendingKey)
        }
    }

    override fun onPreferencesLoaded() {
        bindUiScaleFocusMemory()
        bindTmdbPreferences()
        bindSeekDisplayExclusivity()
    }

    private fun bindUiScaleFocusMemory() {
        findPreference<ListPreference>(UiScale.PREF_KEY)?.setOnPreferenceChangeListener { pref, newValue ->
            val changed = (pref as? ListPreference)?.value != newValue?.toString()
            val allowPaneFocus = (activity as? SettingsHostNavigator)?.isSettingsPaneFocused ?: true
            if (changed && allowPaneFocus) {
                PreferenceFocusMemory.pendingKey = UiScale.PREF_KEY
            }
            true
        }
    }

    // The two seek-display options are mutually exclusive: turning one on greys out the other.
    private fun bindSeekDisplayExclusivity() {
        val hide = findPreference<SwitchPreferenceCompat>("hide_controls_while_seeking")
        val minimal = findPreference<SwitchPreferenceCompat>("minimal_seekbar_while_seeking")
        hide?.isEnabled = minimal?.isChecked != true
        minimal?.isEnabled = hide?.isChecked != true
        hide?.setOnPreferenceChangeListener { _, newValue ->
            minimal?.isEnabled = newValue != true
            true
        }
        minimal?.setOnPreferenceChangeListener { _, newValue ->
            hide?.isEnabled = newValue != true
            true
        }
    }
}

class AdvancePreference : StyledPreferenceFragment(R.xml.pref_advanced) {
    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (!handleAdvancePreferenceDialog(preference)) {
            super.onDisplayPreferenceDialog(preference)
        }
    }

    override fun onPreferencesLoaded() {
        bindAdvancePreferences()
    }
}

class AboutPreference : StyledPreferenceFragment(R.xml.pref_about) {
    override fun onPreferencesLoaded() {
        findPreference<Preference>("app_version")?.summary = BuildConfig.VERSION_NAME
        findPreference<Preference>("open_source_licenses")?.setOnPreferenceClickListener {
            activity?.showOpenSourceLicensesDialog()
            true
        }
        findPreference<Preference>("privacy_summary")?.setOnPreferenceClickListener {
            activity?.showPrivacySummaryDialog()
            true
        }
    }
}
