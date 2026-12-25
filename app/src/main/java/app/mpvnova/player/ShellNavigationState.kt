package app.mpvnova.player

enum class MainSection(val prefValue: String) {
    RECENT("recent"),
    STORAGE("storage"),
    SETTINGS("settings");

    companion object {
        fun fromStartupTarget(target: StartupTabTarget): MainSection = when (target) {
            StartupTabTarget.RECENT -> RECENT
            StartupTabTarget.STORAGE -> STORAGE
            StartupTabTarget.SETTINGS -> SETTINGS
        }
    }
}

enum class FocusZone { RAIL, PANE }

enum class SettingsCategory(val index: Int) {
    GENERAL(0),
    VIDEO(1),
    PLAYER_UI(2),
    ADVANCED(3),
    ABOUT(4);

    companion object {
        fun fromIndexOrNull(index: Int): SettingsCategory? =
            entries.firstOrNull { it.index == index }
    }
}

enum class StorageSortMode(val prefValue: String) {
    NAME_ASC("name_asc"),
    DATE_DESC("date_desc"),
    SIZE_DESC("size_desc");

    fun next(): StorageSortMode = when (this) {
        NAME_ASC -> DATE_DESC
        DATE_DESC -> SIZE_DESC
        SIZE_DESC -> NAME_ASC
    }

    companion object {
        fun fromPrefValue(value: String?): StorageSortMode =
            entries.firstOrNull { it.prefValue == value } ?: NAME_ASC
    }
}

data class ShellUiState(
    val mainSection: MainSection = MainSection.RECENT,
    val activeSettingsCategory: SettingsCategory? = null,
    val focusZone: FocusZone = FocusZone.RAIL,
    val settingsSubFragmentDepth: Int = 0,
    val storageDirectoryDepth: Int = 0,
)

enum class ShellNavAction {
    DPAD_UP,
    DPAD_DOWN,
    DPAD_LEFT,
    DPAD_RIGHT,
    CONFIRM,
    BACK,
}

sealed interface ShellEffect {
    data object None : ShellEffect
    data object ExitApp : ShellEffect
    data object PopSettingsSubScreen : ShellEffect
    data class CloseSettingsCategory(val closedCategory: SettingsCategory) : ShellEffect
    data object StorageGoUp : ShellEffect
    data class PersistLastUsedMainTab(val section: MainSection) : ShellEffect
}

data class ShellTransition(
    val state: ShellUiState,
    val effect: ShellEffect = ShellEffect.None,
    val consumed: Boolean = true,
)

object ShellNavigationState {
    fun initialState(target: StartupTabTarget): ShellUiState = ShellUiState(
        mainSection = MainSection.fromStartupTarget(target),
        activeSettingsCategory = null,
        focusZone = FocusZone.RAIL,
    )

    fun onKey(
        state: ShellUiState,
        action: ShellNavAction,
        atPaneLeftEdge: Boolean = true,
    ): ShellTransition = when (state.focusZone) {
        FocusZone.RAIL -> reduceMainRail(state, action)
        FocusZone.PANE -> reducePane(state, action, atPaneLeftEdge)
    }

    fun selectMainSection(
        state: ShellUiState,
        section: MainSection,
        enter: Boolean = false,
    ): ShellTransition {
        val sectionChanged = state.mainSection != section
        val persistEffect = if (sectionChanged) {
            ShellEffect.PersistLastUsedMainTab(section)
        } else {
            ShellEffect.None
        }
        val nextState = state.copy(
            mainSection = section,
            activeSettingsCategory = state.activeSettingsCategory,
            focusZone = if (enter) FocusZone.PANE else FocusZone.RAIL,
            settingsSubFragmentDepth = state.settingsSubFragmentDepth,
            storageDirectoryDepth = if (sectionChanged) 0 else state.storageDirectoryDepth,
        )
        return ShellTransition(nextState, persistEffect)
    }

    fun openSettingsCategory(
        state: ShellUiState,
        category: SettingsCategory,
    ): ShellTransition {
        val nextState = state.copy(
            mainSection = MainSection.SETTINGS,
            activeSettingsCategory = category,
            focusZone = FocusZone.PANE,
            settingsSubFragmentDepth = 0,
        )
        return ShellTransition(nextState)
    }

    fun closeSettingsCategory(state: ShellUiState): ShellTransition {
        val closed = state.activeSettingsCategory ?: return ShellTransition(state)
        val nextState = state.copy(
            mainSection = MainSection.SETTINGS,
            activeSettingsCategory = null,
            focusZone = FocusZone.PANE,
            settingsSubFragmentDepth = 0,
        )
        return ShellTransition(nextState, ShellEffect.CloseSettingsCategory(closed))
    }

    fun enterPane(state: ShellUiState): ShellUiState = state.copy(focusZone = FocusZone.PANE)

    fun returnToRail(state: ShellUiState): ShellUiState = state.copy(
        focusZone = FocusZone.RAIL,
    )

    fun pushSettingsSubScreen(state: ShellUiState): ShellUiState = state.copy(
        focusZone = FocusZone.PANE,
        settingsSubFragmentDepth = state.settingsSubFragmentDepth + 1,
    )

    fun popSettingsSubScreen(state: ShellUiState): ShellUiState = state.copy(
        settingsSubFragmentDepth = (state.settingsSubFragmentDepth - 1).coerceAtLeast(0),
    )

    fun withStorageDirectoryDepth(state: ShellUiState, depth: Int): ShellUiState =
        state.copy(storageDirectoryDepth = depth.coerceAtLeast(0))

    private fun reduceMainRail(state: ShellUiState, action: ShellNavAction): ShellTransition {
        val sections = MainSection.entries
        return when (action) {
            ShellNavAction.DPAD_UP -> {
                val nextIndex = (state.mainSection.ordinal - 1).coerceAtLeast(0)
                selectMainSection(state, sections[nextIndex], enter = false)
            }
            ShellNavAction.DPAD_DOWN -> {
                val nextIndex = (state.mainSection.ordinal + 1).coerceAtMost(sections.lastIndex)
                selectMainSection(state, sections[nextIndex], enter = false)
            }
            ShellNavAction.DPAD_RIGHT, ShellNavAction.CONFIRM ->
                ShellTransition(enterPane(state))
            ShellNavAction.DPAD_LEFT -> ShellTransition(state)
            ShellNavAction.BACK -> ShellTransition(state, ShellEffect.ExitApp)
        }
    }

    private fun reducePane(
        state: ShellUiState,
        action: ShellNavAction,
        atPaneLeftEdge: Boolean,
    ): ShellTransition = when (action) {
        ShellNavAction.BACK -> reducePaneBack(state)
        ShellNavAction.DPAD_LEFT -> reducePaneLeft(state, atPaneLeftEdge)
        ShellNavAction.DPAD_UP,
        ShellNavAction.DPAD_DOWN,
        ShellNavAction.DPAD_RIGHT,
        ShellNavAction.CONFIRM,
        -> ShellTransition(state, ShellEffect.None, consumed = false)
    }

    private fun reducePaneBack(state: ShellUiState): ShellTransition = when {
        state.mainSection == MainSection.SETTINGS && state.settingsSubFragmentDepth > 0 ->
            ShellTransition(popSettingsSubScreen(state), ShellEffect.PopSettingsSubScreen)
        state.mainSection == MainSection.SETTINGS && state.activeSettingsCategory != null ->
            closeSettingsCategory(state)
        state.mainSection == MainSection.STORAGE && state.storageDirectoryDepth > 0 ->
            ShellTransition(
                state.copy(storageDirectoryDepth = state.storageDirectoryDepth - 1),
                ShellEffect.StorageGoUp,
            )
        else -> ShellTransition(returnToRail(state))
    }

    private fun reducePaneLeft(state: ShellUiState, atPaneLeftEdge: Boolean): ShellTransition {
        if (!atPaneLeftEdge) {
            return ShellTransition(state, ShellEffect.None, consumed = false)
        }
        return ShellTransition(returnToRail(state))
    }
}
