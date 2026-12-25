package app.mpvnova.player

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import app.mpvnova.player.databinding.DialogSettingOptionItemBinding
import app.mpvnova.player.databinding.DialogVideoProcessingBinding

private const val VIDEO_PROCESSING_ROW_TITLE_LINES = 2
private const val VIDEO_PROCESSING_ROW_DETAIL_LINES = 3
private const val VIDEO_PROCESSING_LIST_VIEW_CACHE_SIZE = 10

internal data class PlayerPanelChoice(
    val value: String,
    val title: String,
    val detail: String = "",
)

internal fun MPVActivity.pickVideoDeinterlacing() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)
    val selected = prefs.videoDeinterlaceMode()
    val choices = VideoDeinterlaceMode.entries.map { mode ->
        PlayerPanelChoice(
            value = mode.prefValue,
            title = getString(mode.titleRes),
            detail = getString(mode.detailRes),
        )
    }
    openPlayerChoicePanel(
        eyebrowRes = R.string.drawer_section_video,
        titleRes = R.string.pref_video_deinterlace_title,
        summaryRes = R.string.pref_video_deinterlace_summary,
        choices = choices,
        selectedValue = selected.prefValue,
    ) { value -> setVideoDeinterlace(VideoDeinterlaceMode.fromPref(value)) }
}

internal fun MPVActivity.ensureChoicePanelBinding(): DialogVideoProcessingBinding =
    dialogCache.choicePanelBinding ?: DialogVideoProcessingBinding.inflate(layoutInflater).also {
        configureChoicePanelListOnce(it)
        dialogCache.choicePanelBinding = it
    }

private fun MPVActivity.acquireChoicePanelBinding(): DialogVideoProcessingBinding {
    val cached = dialogCache.choicePanelBinding
    return if (cached == null) {
        ensureChoicePanelBinding()
    } else if (!cached.root.isAttachedToWindow) {
        cached.root.detachFromParent()
        cached
    } else {
        DialogVideoProcessingBinding.inflate(layoutInflater).also(::configureChoicePanelListOnce)
    }
}

private fun configureChoicePanelListOnce(binding: DialogVideoProcessingBinding) {
    binding.videoProcessingList.apply {
        itemAnimator = null
        setHasFixedSize(true)
        setItemViewCacheSize(VIDEO_PROCESSING_LIST_VIEW_CACHE_SIZE)
    }
    TvScrollbars.bind(binding.videoProcessingList, binding.videoProcessingScrollbarThumb)
}

internal fun MPVActivity.openPlayerChoicePanel(
    @StringRes eyebrowRes: Int,
    @StringRes titleRes: Int,
    @StringRes summaryRes: Int,
    choices: List<PlayerPanelChoice>,
    selectedValue: String,
    dismissOnSelection: Boolean = false,
    onSelected: (String) -> Unit,
) {
    val restore = keepPlaybackForDialog()
    val binding = acquireChoicePanelBinding()
    lateinit var dialog: AlertDialog
    binding.videoProcessingEyebrow.setText(eyebrowRes)
    binding.videoProcessingTitle.setText(titleRes)
    binding.videoProcessingSummary.setText(summaryRes)
    binding.videoProcessingScroll.visibility = View.GONE
    binding.videoProcessingList.visibility = View.VISIBLE

    binding.videoProcessingList.stopScroll()
    binding.videoProcessingList.clearFocus()
    val adapter = (binding.videoProcessingList.adapter as? PlayerChoicePanelAdapter)
        ?: PlayerChoicePanelAdapter(binding).also { binding.videoProcessingList.adapter = it }
    adapter.submit(
        choices = choices,
        selectedValue = selectedValue,
        onSelected = { value ->
            onSelected(value)
            if (dismissOnSelection) dialog.dismiss()
        },
    )
    TvScrollbars.revealAfterLayout(binding.videoProcessingList, binding.videoProcessingScrollbarThumb)

    dialog = AlertDialog.Builder(this).setView(binding.root).create()
    dialog.setOnDismissListener {
        restore()
        reopenDrawerIfPending()
    }
    binding.videoProcessingDoneBtn.setOnClickListener { dialog.dismiss() }
    showWidePlayerDialog(dialog, VIDEO_PROCESSING_DIALOG_LAYOUT)
    focusInitialChoiceRow(binding.videoProcessingList, choices, selectedValue)
}

private fun focusInitialChoiceRow(
    list: RecyclerView,
    choices: List<PlayerPanelChoice>,
    selectedValue: String,
) {
    val selectedIndex = choices.indexOfFirst { it.value == selectedValue }
    val focusPosition = when {
        selectedIndex >= 0 -> selectedIndex
        choices.isNotEmpty() -> 0
        else -> return
    }
    list.scrollToPosition(focusPosition)
    list.post {
        list.findViewHolderForAdapterPosition(focusPosition)?.itemView?.requestFocus()
    }
}

private class PlayerChoicePanelAdapter(
    private val binding: DialogVideoProcessingBinding,
) : RecyclerView.Adapter<PlayerChoicePanelAdapter.ChoiceViewHolder>() {
    private var choices: List<PlayerPanelChoice> = emptyList()
    private var currentSelected: String = ""
    private var onSelected: (String) -> Unit = {}

    fun submit(
        choices: List<PlayerPanelChoice>,
        selectedValue: String,
        onSelected: (String) -> Unit,
    ) {
        this.choices = choices
        this.currentSelected = selectedValue
        this.onSelected = onSelected
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = choices.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChoiceViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return ChoiceViewHolder(DialogSettingOptionItemBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: ChoiceViewHolder, position: Int) {
        holder.bind(choices[position])
    }

    private fun handleChoiceClick(position: Int) {
        val choice = choices.getOrNull(position) ?: return
        val value = choice.value
        val previousIndex = choices.indexOfFirst { it.value == currentSelected }
        currentSelected = value
        if (previousIndex >= 0 && previousIndex != position) notifyItemChanged(previousIndex)
        if (previousIndex != position) notifyItemChanged(position)
        onSelected(value)
    }

    inner class ChoiceViewHolder(
        private val itemBinding: DialogSettingOptionItemBinding,
    ) : RecyclerView.ViewHolder(itemBinding.root) {
        init {
            itemBinding.optionTitleText.maxLines = VIDEO_PROCESSING_ROW_TITLE_LINES
            itemBinding.optionDetailText.maxLines = VIDEO_PROCESSING_ROW_DETAIL_LINES
            itemBinding.root.setOnClickListener {
                val position = bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) handleChoiceClick(position)
            }
        }

        fun bind(choice: PlayerPanelChoice) {
            val selected = choice.value == currentSelected
            if (itemBinding.root.isActivated != selected) itemBinding.root.isActivated = selected
            itemBinding.optionTitleText.setTextIfChanged(choice.title)
            val hasDetail = choice.detail.isNotBlank()
            itemBinding.optionDetailText.setVisibilityIfChanged(if (hasDetail) View.VISIBLE else View.GONE)
            if (hasDetail) itemBinding.optionDetailText.setTextIfChanged(choice.detail)
            itemBinding.optionCheck.setVisibilityIfChanged(if (selected) View.VISIBLE else View.INVISIBLE)
        }
    }
}
