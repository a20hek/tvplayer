package app.mpvnova.player

private const val DRAWER_SECTION_SPACER_DP = 4

internal enum class DrawerTab { VIDEO, AUDIO, SUBTITLES, PLAYBACK, INTERFACE }

internal enum class PlayerDrawerActionGroup { VIDEO, AUDIO_SUBTITLE, PLAYBACK }

internal enum class PlayerDrawerAction(val group: PlayerDrawerActionGroup) {
    DECODER(PlayerDrawerActionGroup.VIDEO),
    PREFERRED_DECODER(PlayerDrawerActionGroup.VIDEO),
    SOFTWARE_FALLBACKS(PlayerDrawerActionGroup.VIDEO),
    ASPECT(PlayerDrawerActionGroup.VIDEO),
    DEINTERLACING(PlayerDrawerActionGroup.VIDEO),
    AUDIO_TRACK(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    OPEN_AUDIO(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    AUDIO_DELAY(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    SUB_TRACK(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    OPEN_SUB(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    SEARCH_SUBTITLES(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    SUB_DELAY(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    SUB_SEEK_PREV(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    SUB_SEEK_NEXT(PlayerDrawerActionGroup.AUDIO_SUBTITLE),
    PLAYLIST(PlayerDrawerActionGroup.PLAYBACK),
    PLAYBACK_SPEED(PlayerDrawerActionGroup.PLAYBACK),
    CHAPTER_PICKER(PlayerDrawerActionGroup.PLAYBACK),
    CHAPTER_PREV(PlayerDrawerActionGroup.PLAYBACK),
    CHAPTER_NEXT(PlayerDrawerActionGroup.PLAYBACK),
    SEEK_STEP(PlayerDrawerActionGroup.PLAYBACK),
}

internal enum class PlayerDrawerPreferenceGroup {
    AUTOPAUSE,
    INTERFACE,
    VIDEO,
    PLAYBACK,
}

internal enum class PlayerDrawerPreference(
    val group: PlayerDrawerPreferenceGroup,
    val titleRes: Int,
    val summaryRes: Int,
    val key: String,
    val defaultValue: Boolean,
    // When this key is on, the row greys out and ignores taps.
    val disabledWhenOnKey: String? = null,
) {
    AUTOPAUSE_CONTROLS(
        PlayerDrawerPreferenceGroup.AUTOPAUSE,
        R.string.pref_autopause_controls_overlay_title,
        R.string.pref_autopause_controls_overlay_summary,
        "autopause_controls_overlay",
        false,
    ),
    AUTOPAUSE_HI10P(
        PlayerDrawerPreferenceGroup.AUTOPAUSE,
        R.string.pref_autopause_hi10p_title,
        R.string.pref_autopause_hi10p_summary,
        PREF_AUTOPAUSE_HI10P,
        false,
    ),
    KEEP_CONTROLS_VISIBLE(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_keep_controls_visible_paused_title,
        R.string.pref_keep_controls_visible_paused_summary,
        "keep_controls_visible_paused",
        false,
    ),
    DPAD_UP_JUMPS_TOP(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_dpad_up_jumps_top_title,
        R.string.pref_dpad_up_jumps_top_summary,
        PREF_DPAD_UP_JUMPS_TO_TOP_CONTROLS,
        false,
    ),
    SHOW_TITLE_ON_PAUSE(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_display_title_on_pause_title,
        R.string.pref_display_title_on_pause_summary,
        "display_title_on_pause",
        false,
    ),
    SHOW_CLOCK(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_display_clock_overlay_title,
        R.string.pref_display_clock_overlay_summary,
        "display_clock_overlay",
        true,
    ),
    SHOW_CLOCK_ON_PAUSE(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_display_clock_on_pause_title,
        R.string.pref_display_clock_on_pause_summary,
        "display_clock_on_pause",
        false,
    ),
    CLOCK_24_HOUR(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_display_clock_24_hour_title,
        R.string.pref_display_clock_24_hour_summary,
        "display_clock_24_hour",
        false,
    ),
    BACK_HIDES_CONTROLS(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_back_hides_controls_title,
        R.string.pref_back_hides_controls_summary,
        PREF_BACK_HIDES_CONTROLS_FIRST,
        false,
    ),
    EXIT_DOUBLE_BACK(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_exit_with_double_back_title,
        R.string.pref_exit_with_double_back_summary,
        "exit_with_double_back",
        true,
    ),
    HIDE_CONTROLS_WHILE_SEEKING(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_hide_controls_while_seeking_title,
        R.string.pref_hide_controls_while_seeking_summary,
        "hide_controls_while_seeking",
        false,
        disabledWhenOnKey = "minimal_seekbar_while_seeking",
    ),
    MINIMAL_SEEKBAR_WHILE_SEEKING(
        PlayerDrawerPreferenceGroup.INTERFACE,
        R.string.pref_minimal_seekbar_while_seeking_title,
        R.string.pref_minimal_seekbar_while_seeking_summary,
        "minimal_seekbar_while_seeking",
        false,
        disabledWhenOnKey = "hide_controls_while_seeking",
    ),
    DECODER_AUTO_FALLBACK(
        PlayerDrawerPreferenceGroup.VIDEO,
        R.string.pref_decoder_auto_fallback_title,
        R.string.pref_decoder_auto_fallback_summary,
        "decoder_auto_fallback",
        true,
    ),
    HI10P_FALLBACK(
        PlayerDrawerPreferenceGroup.VIDEO,
        R.string.pref_hi10p_fallback_title,
        R.string.pref_hi10p_fallback_summary,
        PREF_HI10P_FALLBACK,
        false,
    ),
    LOW_QUALITY_DECODING(
        PlayerDrawerPreferenceGroup.VIDEO,
        R.string.pref_video_fastdecode_title,
        R.string.pref_video_fastdecode_summary,
        "video_fastdecode",
        false,
    ),
    SAVE_POSITION(
        PlayerDrawerPreferenceGroup.PLAYBACK,
        R.string.pref_save_position_title,
        R.string.pref_save_position_summary,
        "save_position",
        true,
    ),
    LOCAL_AUTO_NEXT(
        PlayerDrawerPreferenceGroup.PLAYBACK,
        R.string.pref_local_auto_next_title,
        R.string.pref_local_auto_next_summary,
        PREF_LOCAL_AUTO_NEXT,
        true,
    ),
    FAST_SEEK(
        PlayerDrawerPreferenceGroup.PLAYBACK,
        R.string.pref_fast_seek_title,
        R.string.pref_fast_seek_summary,
        "fast_seek_enabled",
        false,
    ),
    PLAYLIST_EXIT_WARNING(
        PlayerDrawerPreferenceGroup.PLAYBACK,
        R.string.pref_playlist_exit_warning_title,
        R.string.pref_playlist_exit_warning_summary,
        "playlist_exit_warning",
        true,
    ),
    LIMIT_PREFERRED_LANGUAGE_SUBTITLES(
        PlayerDrawerPreferenceGroup.PLAYBACK,
        R.string.pref_limit_preferred_language_subtitles_title,
        R.string.pref_limit_preferred_language_subtitles_summary,
        PREF_LIMIT_PREFERRED_LANGUAGE_SUBTITLES,
        false,
    ),
}

internal data class PlayerDrawerButtonSpec(
    val action: PlayerDrawerAction,
    val textRes: Int,
)

internal enum class PlayerDrawerOption(
    val action: PlayerDrawerAction,
    val titleRes: Int,
    val summaryRes: Int,
) {
    PREFERRED_DECODER(
        PlayerDrawerAction.PREFERRED_DECODER,
        R.string.pref_preferred_decoder_mode_title,
        R.string.pref_preferred_decoder_mode_summary,
    ),
    SOFTWARE_FALLBACKS(
        PlayerDrawerAction.SOFTWARE_FALLBACKS,
        R.string.pref_software_fallbacks_title,
        R.string.pref_software_fallbacks_summary,
    ),
    DEINTERLACING(
        PlayerDrawerAction.DEINTERLACING,
        R.string.pref_video_deinterlace_title,
        R.string.pref_video_deinterlace_summary,
    ),
    SEEK_STEP(
        PlayerDrawerAction.SEEK_STEP,
        R.string.pref_seek_step_title,
        R.string.pref_seek_step_summary,
    ),
}

internal sealed class PlayerDrawerRow {
    data class Button(val button: PlayerDrawerButtonSpec) : PlayerDrawerRow()
    data class ButtonPair(
        val left: PlayerDrawerButtonSpec,
        val right: PlayerDrawerButtonSpec,
    ) : PlayerDrawerRow()
    data class Preference(val preference: PlayerDrawerPreference) : PlayerDrawerRow()
    data class Option(val option: PlayerDrawerOption) : PlayerDrawerRow()
    data class Spacer(val heightDp: Int) : PlayerDrawerRow()
}

internal fun MPVActivity.buildPlayerDrawerRows(tab: DrawerTab): List<PlayerDrawerRow> {
    val rows = mutableListOf<PlayerDrawerRow>()
    when (tab) {
        DrawerTab.VIDEO -> addVideoRows(rows)
        DrawerTab.AUDIO -> addAudioRows(rows)
        DrawerTab.SUBTITLES -> addSubtitleRows(rows)
        DrawerTab.PLAYBACK -> addPlaybackRows(rows)
        DrawerTab.INTERFACE -> addInterfaceRows(rows)
    }
    return rows
}

private fun MPVActivity.addVideoRows(rows: MutableList<PlayerDrawerRow>) {
    rows.addButton(PlayerDrawerAction.DECODER, R.string.btn_decoder)
    if (psc.vid != -1) {
        rows.addButton(PlayerDrawerAction.ASPECT, R.string.aspect_ratio)
    }
    rows.add(PlayerDrawerRow.Spacer(DRAWER_SECTION_SPACER_DP))
    rows.addPref(PlayerDrawerPreference.DECODER_AUTO_FALLBACK)
    if (!decoderFallback.autoDecoderFallback) {
        rows.addOption(PlayerDrawerOption.PREFERRED_DECODER)
    }
    rows.addPref(PlayerDrawerPreference.HI10P_FALLBACK)
    rows.addOption(PlayerDrawerOption.SOFTWARE_FALLBACKS)
    rows.addOption(PlayerDrawerOption.DEINTERLACING)
    rows.addPref(PlayerDrawerPreference.LOW_QUALITY_DECODING)
    rows.addPref(PlayerDrawerPreference.AUTOPAUSE_HI10P)
}

private fun MPVActivity.addAudioRows(rows: MutableList<PlayerDrawerRow>) {
    rows.addButton(PlayerDrawerAction.AUDIO_TRACK, R.string.btn_audio_track)
    rows.addButton(PlayerDrawerAction.OPEN_AUDIO, R.string.open_external_audio)
    if (psc.aid != -1 && psc.vid != -1) {
        rows.addButton(PlayerDrawerAction.AUDIO_DELAY, R.string.audio_delay)
    }
}

private fun MPVActivity.addSubtitleRows(rows: MutableList<PlayerDrawerRow>) {
    rows.addButton(PlayerDrawerAction.OPEN_SUB, R.string.open_external_sub)
    rows.addButton(PlayerDrawerAction.SEARCH_SUBTITLES, R.string.opensubtitles_search_title)
    rows.addButton(PlayerDrawerAction.SUB_TRACK, R.string.btn_sub_track)
    if (psc.sid != -1) {
        rows.addButton(PlayerDrawerAction.SUB_DELAY, R.string.sub_delay)
        rows.addPair(
            PlayerDrawerAction.SUB_SEEK_PREV to R.string.btn_sub_seek_prev,
            PlayerDrawerAction.SUB_SEEK_NEXT to R.string.btn_sub_seek_next,
        )
    }
    rows.addPref(PlayerDrawerPreference.LIMIT_PREFERRED_LANGUAGE_SUBTITLES)
}

private fun MPVActivity.addPlaybackRows(rows: MutableList<PlayerDrawerRow>) {
    rows.addButton(PlayerDrawerAction.PLAYLIST, R.string.action_playlist)
    rows.addButton(PlayerDrawerAction.PLAYBACK_SPEED, R.string.btn_play_speed)
    val hasChapters = playbackSession.cachedChapters.isNotEmpty() ||
        (playbackSession.chapterCache.chapters == null && (mpvGetPropertyInt("chapter-list/count") ?: 0) > 0)
    if (hasChapters) {
        rows.addButton(PlayerDrawerAction.CHAPTER_PICKER, R.string.chapter_button)
        rows.addPair(
            PlayerDrawerAction.CHAPTER_PREV to R.string.btn_chapter_prev,
            PlayerDrawerAction.CHAPTER_NEXT to R.string.btn_chapter_next,
        )
    }
    rows.add(PlayerDrawerRow.Spacer(DRAWER_SECTION_SPACER_DP))
    rows.addOption(PlayerDrawerOption.SEEK_STEP)
    rows.addPref(PlayerDrawerPreference.FAST_SEEK)
    rows.addPref(PlayerDrawerPreference.SAVE_POSITION)
    rows.addPref(PlayerDrawerPreference.LOCAL_AUTO_NEXT)
    rows.addPref(PlayerDrawerPreference.PLAYLIST_EXIT_WARNING)
}

private fun addInterfaceRows(rows: MutableList<PlayerDrawerRow>) {
    rows.addPref(PlayerDrawerPreference.DPAD_UP_JUMPS_TOP)
    rows.addPref(PlayerDrawerPreference.AUTOPAUSE_CONTROLS)
    rows.addPref(PlayerDrawerPreference.KEEP_CONTROLS_VISIBLE)
    rows.addPref(PlayerDrawerPreference.SHOW_CLOCK)
    rows.addPref(PlayerDrawerPreference.SHOW_CLOCK_ON_PAUSE)
    rows.addPref(PlayerDrawerPreference.SHOW_TITLE_ON_PAUSE)
    rows.addPref(PlayerDrawerPreference.CLOCK_24_HOUR)
    rows.addPref(PlayerDrawerPreference.BACK_HIDES_CONTROLS)
    rows.addPref(PlayerDrawerPreference.EXIT_DOUBLE_BACK)
    rows.addPref(PlayerDrawerPreference.HIDE_CONTROLS_WHILE_SEEKING)
    rows.addPref(PlayerDrawerPreference.MINIMAL_SEEKBAR_WHILE_SEEKING)
}

private fun MutableList<PlayerDrawerRow>.addButton(action: PlayerDrawerAction, textRes: Int) {
    add(PlayerDrawerRow.Button(PlayerDrawerButtonSpec(action, textRes)))
}

private fun MutableList<PlayerDrawerRow>.addPair(
    left: Pair<PlayerDrawerAction, Int>,
    right: Pair<PlayerDrawerAction, Int>,
) {
    add(PlayerDrawerRow.ButtonPair(
        left = PlayerDrawerButtonSpec(left.first, left.second),
        right = PlayerDrawerButtonSpec(right.first, right.second),
    ))
}

private fun MutableList<PlayerDrawerRow>.addPref(preference: PlayerDrawerPreference) {
    add(PlayerDrawerRow.Preference(preference))
}

private fun MutableList<PlayerDrawerRow>.addOption(option: PlayerDrawerOption) {
    add(PlayerDrawerRow.Option(option))
}
