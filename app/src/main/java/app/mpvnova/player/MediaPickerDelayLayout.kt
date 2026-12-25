package app.mpvnova.player

import android.view.ViewGroup
import app.mpvnova.player.databinding.DialogMediaPickerBinding
import app.mpvnova.player.databinding.DialogMediaPickerSubFiltersBinding

/** Puts the delay row first in the side panel, under the online search buttons when they show. */
internal fun DialogMediaPickerBinding.positionDelayRow(
    options: MediaPickerDialog.Options,
    subBinding: DialogMediaPickerSubFiltersBinding?,
) {
    if (!options.showDelay || !options.showSubFilters || subBinding == null) return
    if (delayRow.parent === subBinding.root) return
    (delayRow.parent as? ViewGroup)?.removeView(delayRow)
    subBinding.root.addView(delayRow, subBinding.root.indexOfChild(subBinding.onlineSubtitleActions) + 1)
}
