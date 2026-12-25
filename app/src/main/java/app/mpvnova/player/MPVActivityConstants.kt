package app.mpvnova.player

import android.media.AudioManager

internal const val MPV_ACTIVITY_TAG = "mpv"
internal const val DEFAULT_CONTROLS_DISPLAY_TIMEOUT = 5_000L

// mpv_end_file_reason values.
internal const val END_REASON_EOF = 0L
internal const val END_REASON_ERROR = 4L
internal const val END_REASON_REDIRECT = 5L

// Controls-overlay fade-out. Snappy 180ms paired with a Material
// accelerate curve so the overlay clears in one crisp motion.
internal const val CONTROLS_FADE_DURATION = 180L
internal const val PLAYER_TOAST_FADE_IN_MS = 100L
internal const val PLAYER_TOAST_FADE_OUT_MS = 120L
internal const val TOAST_UNTITLED_BASE_MS = 1_800L
internal const val TOAST_UNTITLED_MAX_CHARS = 120
internal const val TOAST_UNTITLED_PER_CHAR_MS = 8L
internal const val TOAST_UNTITLED_MAX_MS = 3_000L
internal const val TOAST_TITLED_BASE_MS = 3_200L
internal const val TOAST_TITLED_MAX_CHARS = 180
internal const val TOAST_TITLED_PER_CHAR_MS = 14L
internal const val TOAST_TITLED_MAX_MS = 5_600L
internal const val TOAST_EDGE_MARGIN_DP = 20f
internal const val TOAST_CLEARANCE_DP = 12f
internal const val TOAST_SNUG_CLEARANCE_DP = 4f
internal const val TOAST_REPOSITION_DURATION_MS = 140L
internal val VIDEO_PROCESSING_DIALOG_LAYOUT = PlayerDialogLayout(
    widthFraction = 0.54f,
    maxWidthDp = 580f,
    heightFraction = 0.82f,
    maxHeightDp = 560f,
)
internal const val CLOCK_TICK_INTERVAL_MS = 30_000L
internal const val MIN_CLOCK_TICK_DELAY_MS = 1_000L
internal const val AUDIO_FOCUS_DUCKING = 0.5f
internal const val STREAM_TYPE = AudioManager.STREAM_MUSIC
internal const val MILLIS_PER_SECOND_LONG = 1_000L
internal const val MPV_MILLIS_PER_SECOND_FLOAT = 1_000f
internal const val MPV_MILLIS_PER_SECOND_DOUBLE = 1_000.0
internal const val SEEK_BAR_PRECISION = 1000L
internal const val SEEK_OVERLAY_BAR_MAX = 1000L
internal const val SEEK_OVERLAY_VISIBLE_MS = 1500L
internal const val PLAYER_SEEKBAR_UI_INTERVAL_MS = 125L
// Coalesce mpv's ~60Hz time-pos burst into a handful of UI updates/sec.
internal const val TIME_POS_UI_COALESCE_DELAY_MS = 200L
internal const val SEEKBAR_SEEK_DEBOUNCE_MS = 90L
internal const val DPAD_SEEK_DEBOUNCE_MS = 140L
internal const val DPAD_SEEK_APPLY_INTERVAL_MS = 250L
internal const val PLAYBACK_START_SEEK_SETTLE_MS = 1_500L
internal const val SEEK_BAR_DPAD_STEP_MS = 1000L
internal const val SEEK_DEFAULT_DPAD_STEP_MS = 10_000L
internal const val SEEK_SLOW_STEP_MS = 8_000L
internal const val SEEK_MEDIUM_STEP_MS = 10_000L
internal const val SEEK_FAST_STEP_MS = 12_000L
internal const val SEEK_SLOW_REPEAT_THRESHOLD = 1
internal const val SEEK_MEDIUM_REPEAT_THRESHOLD = 8
internal const val SEEK_FAST_REPEAT_THRESHOLD = 18
internal const val CHAPTER_SKIP_EPSILON_SEC = 0.25
internal const val CHAPTER_SEEK_MEMORY_MS = 500L
internal const val PERIODIC_SAVE_INTERVAL_MS = 30_000L
internal const val RESUME_NEAR_END_MS = 30_000L
internal const val TRACK_MEMORY_MIN_SCORE = 0.5
internal const val GPU_NEXT_FALLBACK_TOAST_MS = 5_200L
internal const val PERCENT_SCALE_DOUBLE = 100.0
internal const val DEFAULT_SUB_SCALE = 1.0
internal const val DEFAULT_SUB_POSITION_PERCENT = 100
internal const val DEFAULT_SECONDARY_SUB_POSITION_PERCENT = 0
internal const val DEFAULT_SUB_SCALE_INDEX = 10
internal const val DEFAULT_SUB_POSITION_INDEX = 125
internal const val DEFAULT_SECONDARY_SUB_POSITION_INDEX = 25
internal const val SUB_POSITION_MIN_PERCENT = -25
internal const val SUB_POSITION_MAX_PERCENT = 125
internal const val SUB_POSITION_STEP_PERCENT = 1
internal const val DPAD_LONG_PRESS_MS = 500L
internal const val DPAD_CONTROLS_SCRATCH_CAPACITY = 24
internal const val AUDIO_DELAY_MIN_SEC = -600.0
internal const val AUDIO_DELAY_MAX_SEC = 600.0
internal const val AUDIO_DELAY_STEP_MS = 25L
internal const val AUDIO_DELAY_DIALOG_WIDTH_FRACTION = 0.46f
internal const val AUDIO_DELAY_DIALOG_MAX_WIDTH_DP = 560f
internal const val PREF_BLUETOOTH_AUDIO_DELAY_MS = "bluetooth_audio_delay_ms"
internal const val PREF_AUDIO_DELAY_MS = "audio_delay_ms"
internal const val PREF_SUB_DELAY_MS = "sub_delay_ms"
internal const val PREF_SECONDARY_SUB_DELAY_MS = "secondary_sub_delay_ms"
internal const val SUB_DELAY_MIN_SEC = -600.0
internal const val SUB_DELAY_MAX_SEC = 600.0
internal const val SUB_DELAY_STEP_MS = 50L
internal const val SUB_DELAY_COARSE_STEP_MS = 500L
internal const val SUB_DELAY_HUD_WIDTH_FRACTION = 0.88f
internal const val SUB_DELAY_HUD_MAX_WIDTH_DP = 960f
internal const val SUB_DELAY_HUD_TOP_OFFSET_DP = 14f
internal const val SUB_DELAY_RECHECK_SEEK_SEC = 5
// Player settings drawer (right-edge panel). Wider than other
// in-player dialogs since it has two columns (content + tabs).
internal const val DRAWER_WIDTH_FRACTION = 0.52f
internal const val DRAWER_MAX_WIDTH_DP = 800f
// Window for "press Back twice to exit". Long enough to be comfortable,
// short enough that stray presses don't half-arm the next real exit.
internal const val DOUBLE_BACK_WINDOW_MS = 2000L
internal const val PREF_BACK_HIDES_CONTROLS_FIRST = "back_hides_controls_first"
internal const val PREF_DPAD_UP_JUMPS_TO_TOP_CONTROLS = "dpad_up_jumps_to_top_controls"
internal const val SUB_SCALE_MIN_HUNDREDTHS = 50
internal const val SUB_SCALE_MAX_HUNDREDTHS = 200
internal const val SUB_SCALE_STEP_HUNDREDTHS = 5
internal val SUB_SCALE_STEPS = buildSubScaleSteps()
internal val SUB_POSITION_STEPS =
    (SUB_POSITION_MIN_PERCENT..SUB_POSITION_MAX_PERCENT step SUB_POSITION_STEP_PERCENT)
        .toList()
        .toIntArray()

internal val TITLE_NON_ALNUM_REGEX = Regex("[^a-z0-9 ]")
internal val WHITESPACE_REGEX = Regex("\\s+")
internal val GPU_NEXT_RENDER_FAILURE_TEXT = listOf(
    "failed rendering frame"
)
internal val GPU_NEXT_GENERAL_FAILURE_TEXT = listOf(
    "struct type mismatch between shaders",
    "acquirelatestimage failed"
)
