package app.mpvnova.player

import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import app.mpvnova.player.databinding.DialogFilePickerBinding
import `is`.xyz.filepicker.AbstractFilePickerFragment
import `is`.xyz.filepicker.FilePickerFragment
import java.io.File
import kotlin.math.roundToInt

@Suppress("TooManyFunctions")
internal class FilePickerDialogFragment :
    DialogFragment(),
    AbstractFilePickerFragment.OnFilePickedListener,
    MPVFilePickerFragment.OnLocationChangedListener,
    MPVFilePickerFragment.OnPermissionGrantedListener,
    FilePickerFragment.OnPermissionRequiredListener {

    private var _binding: DialogFilePickerBinding? = null
    private val binding: DialogFilePickerBinding
        get() = checkNotNull(_binding)

    private var pickerFragment: MPVFilePickerFragment? = null
    private var availableVolumes: List<Utils.StoragePath>? = null
    private var resultDelivered = false
    private var initializedContent = false

    private val pickerLifecycleCallbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentViewCreated(
            fm: FragmentManager,
            f: Fragment,
            v: View,
            savedInstanceState: Bundle?,
        ) {
            if (f is MPVFilePickerFragment) {
                wirePickerScrollbar(v)
            }
        }
    }

    private val kind: PickedFileKind
        get() = PickedFileKind.valueOf(requireArguments().getString(ARG_KIND).orEmpty())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.registerFragmentLifecycleCallbacks(pickerLifecycleCallbacks, false)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogFilePickerBinding.inflate(layoutInflater)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(binding.root)
            .create()
        dialog.setOnKeyListener { _, keyCode, event ->
            handleDialogKeyEvent(keyCode, event)
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        return _binding?.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initializedContent = savedInstanceState?.getBoolean(STATE_INITIALIZED, false) ?: false
        val title = arguments?.getString(ARG_TITLE).orEmpty().ifBlank {
            getString(R.string.file_picker_title)
        }
        binding.pickerTitle.text = title

        bindActions()
        populateVolumeChips()
        ensurePickerFragment(restoreState = savedInstanceState != null)
    }

    override fun onStart() {
        super.onStart()
        configureDialogWindow()
        (activity as? MPVActivity)?.let { host ->
            dialog?.let { activeDialog ->
                StackedDialogManager.register(host, activeDialog)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (binding.permissionFallbackContainer.isVisible &&
            FilePickerFragment.hasPermission(requireContext(), File("/"))
        ) {
            onStoragePermissionGranted()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_INITIALIZED, initializedContent)
    }

    override fun onCancel(dialog: DialogInterface) {
        deliver(null)
        super.onCancel(dialog)
    }

    override fun onDismiss(dialog: DialogInterface) {
        deliver(null)
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        _binding?.filePickerScrollbarThumb?.let(TvScrollbars::resetThumb)
        _binding = null
        pickerFragment = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        childFragmentManager.unregisterFragmentLifecycleCallbacks(pickerLifecycleCallbacks)
        super.onDestroy()
    }

    override fun onFilePicked(file: File) {
        deliver(file)
        dismissAllowingStateLoss()
    }

    // A long press on a folder; there is nothing to do with a folder here.
    override fun onDirPicked(dir: File) = Unit

    override fun onCancelled() {
        if (!isAdded) return
        if (!FilePickerFragment.hasPermission(requireContext(), File("/"))) {
            showPermissionFallback()
        } else {
            deliver(null)
            dismissAllowingStateLoss()
        }
    }

    override fun onLocationChanged(location: String) {
        if (_binding != null) {
            binding.pickerLocation.text = location.ifEmpty { getString(R.string.file_picker_title) }
        }
    }

    override fun onStoragePermissionGranted() {
        if (!isAdded || _binding == null) return
        availableVolumes = null
        populateVolumeChips()
        showPickerContent()
        configureInitialLocation(forceReset = !initializedContent)
    }

    override fun onStoragePermissionRequired(path: File) {
        if (!isAdded || _binding == null) return
        showPermissionFallback()
    }

    private fun bindActions() {
        binding.cancelBtn.setOnClickListener {
            deliver(null)
            dismissAllowingStateLoss()
        }
        binding.grantPermissionBtn.setOnClickListener {
            pickerFragment?.requestStoragePermission()
        }
    }

    private fun ensurePickerFragment(restoreState: Boolean) {
        val existing = childFragmentManager.findFragmentById(R.id.filePickerFragmentContainer)
            as? MPVFilePickerFragment
        val fragment = existing ?: MPVFilePickerFragment().also { created ->
            created.setAutoRequestPermission(false)
            childFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.filePickerFragmentContainer, created, PICKER_CHILD_TAG)
                .commitNow()
        }
        fragment.setAutoRequestPermission(false)
        fragment.setAllowedExtensions(kind.extensions)
        pickerFragment = fragment
        fragment.view?.let(::wirePickerScrollbar)

        if (!FilePickerFragment.hasPermission(requireContext(), File("/"))) {
            showPermissionFallback()
            return
        }
        showPickerContent()
        if (!restoreState || !initializedContent) {
            configureInitialLocation(forceReset = true)
        }
    }

    private fun configureInitialLocation(forceReset: Boolean) {
        val fragment = pickerFragment ?: return
        if (!forceReset && fragment.currentDirectory() != null) {
            initializedContent = true
            return
        }
        val initialDir = resolveDefaultDirectory()
        val volumes = loadAvailableVolumes()
        val preferredVolume = volumes.find { initialDir.startsWith(it.path) }
        val targetVolume = preferredVolume ?: volumes.firstOrNull()
        val usableDefault = preferredVolume != null && initialDir.isDirectory && initialDir.canRead()
        if (targetVolume != null) {
            fragment.root = targetVolume.path
            fragment.setRootLabel(targetVolume.description)
            fragment.goToDir(if (usableDefault) initialDir else targetVolume.path)
        } else {
            openFallbackStorage(fragment, initialDir)
        }
        updateActiveVolumeChip()
        initializedContent = true
    }

    private fun openFallbackStorage(
        fragment: MPVFilePickerFragment,
        defaultPath: File,
    ) {
        val primary = Environment.getExternalStorageDirectory()
        val target = defaultPath.takeIf { it.canRead() } ?: primary.takeIf { it.canRead() }
        if (target == null) {
            Toast.makeText(requireContext(), R.string.storage_browser_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        fragment.root = if (target.startsWith(primary)) primary else target
        fragment.setRootLabel(getString(R.string.tv_tile_storage))
        fragment.goToDir(target)
    }

    private fun resolveDefaultDirectory(): File {
        val explicitArg = arguments?.getString(ARG_DEFAULT_PATH)?.takeIf { it.isNotBlank() }
        val primaryPath = Environment.getExternalStorageDirectory().path
        val pathStr = explicitArg ?: PreferenceManager.getDefaultSharedPreferences(requireContext())
            .getString(PREF_DEFAULT_FILE_MANAGER_PATH, primaryPath)
        val configured = File(pathStr?.takeIf { it.isNotBlank() } ?: primaryPath)
        return runCatching { configured.canonicalFile }.getOrDefault(configured)
    }

    private fun populateVolumeChips() {
        val container = binding.volumeChipsContainer
        container.removeAllViews()
        val volumes = loadAvailableVolumes()
        binding.volumeChipsScroll.isVisible = volumes.isNotEmpty()
        val marginEnd = dp(CHIP_MARGIN_END_DP)
        volumes.forEachIndexed { index, volume ->
            val chip = ShellChipButton(requireContext()).apply {
                text = volume.description
                isFocusable = true
                isClickable = true
                textSize = CHIP_TEXT_SIZE_SP
                setTextColor(requireContext().getColor(R.color.tv_text))
                setBackgroundResource(R.drawable.bg_list_row)
                stateListAnimator = null
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(CHIP_HEIGHT_DP),
                ).apply {
                    if (index < volumes.lastIndex) this.marginEnd = marginEnd
                }
                tag = volume.path.absolutePath
                setOnClickListener {
                    selectVolume(volume)
                }
            }
            container.addView(chip)
        }
        updateActiveVolumeChip()
    }

    private fun updateActiveVolumeChip() {
        val activeRoot = pickerFragment?.root?.absolutePath
        val container = binding.volumeChipsContainer
        for (index in 0 until container.childCount) {
            val chip = container.getChildAt(index)
            chip.isActivated = activeRoot != null && chip.tag == activeRoot
        }
    }

    private fun selectVolume(volume: Utils.StoragePath) {
        val fragment = pickerFragment ?: return
        if (!FilePickerFragment.hasPermission(requireContext(), volume.path)) {
            showPermissionFallback()
            fragment.requestStoragePermission()
            return
        }
        showPickerContent()
        fragment.clearNavigationHistory()
        fragment.root = volume.path
        fragment.setRootLabel(volume.description)
        fragment.goToDir(volume.path)
        updateActiveVolumeChip()
    }

    private fun loadAvailableVolumes(): List<Utils.StoragePath> =
        availableVolumes ?: StorageVolumesHelper.loadAvailableVolumes(requireContext()).also {
            availableVolumes = it
        }

    private fun wirePickerScrollbar(root: View) {
        val thumb = _binding?.filePickerScrollbarThumb ?: return
        val recycler = root.findViewById<RecyclerView>(android.R.id.list) ?: return
        if (recycler.getTag(R.id.shell_recycler_wired) == true) return
        recycler.setTag(R.id.shell_recycler_wired, true)
        recycler.isVerticalScrollBarEnabled = false
        (recycler.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            if (lp.marginStart != 0 || lp.marginEnd != 0) {
                lp.marginStart = 0
                lp.marginEnd = 0
                recycler.layoutParams = lp
            }
        }
        recycler.setPadding(
            dp(LIST_PADDING_START_DP),
            recycler.paddingTop,
            dp(LIST_PADDING_END_DP),
            recycler.paddingBottom,
        )
        TvScrollbars.bind(recycler, thumb)
    }

    private fun showPermissionFallback() {
        binding.filePickerFragmentContainer.isVisible = false
        binding.permissionFallbackContainer.isVisible = true
        binding.grantPermissionBtn.post { binding.grantPermissionBtn.requestFocus() }
    }

    private fun showPickerContent() {
        binding.permissionFallbackContainer.isVisible = false
        binding.filePickerFragmentContainer.isVisible = true
    }

    private fun handleDialogKeyEvent(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            val fragment = pickerFragment
            if (fragment != null && _binding?.filePickerFragmentContainer?.isVisible == true && !fragment.isBackTop) {
                fragment.goUp()
                return true
            }
        }
        return false
    }

    private fun configureDialogWindow() {
        val activeDialog = dialog ?: return
        val context = requireContext()
        val metrics = resources.displayMetrics
        val maxWidthPx = (DIALOG_MAX_WIDTH_DP * metrics.density).roundToInt()
        val maxHeightPx = (DIALOG_MAX_HEIGHT_DP * metrics.density).roundToInt()
        val width = minOf((metrics.widthPixels * DIALOG_WIDTH_FRACTION).roundToInt(), maxWidthPx)
        val height = minOf((metrics.heightPixels * DIALOG_HEIGHT_FRACTION).roundToInt(), maxHeightPx)
        activeDialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            decorView.setPadding(0, 0, 0, 0)
            setGravity(Gravity.CENTER)
            setLayout(width, height)
        }
    }

    private fun deliver(file: File?) {
        if (resultDelivered) return
        resultDelivered = true
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_PATH to file?.path))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val REQUEST_KEY = "file_picker_result"
        private const val RESULT_PATH = "path"

        private const val FRAGMENT_TAG = "mpvnova.file_picker_dialog"
        private const val PICKER_CHILD_TAG = "mpvnova.file_picker_child"
        private const val ARG_TITLE = "title"
        private const val ARG_KIND = "kind"
        private const val ARG_DEFAULT_PATH = "default_path"
        private const val STATE_INITIALIZED = "picker_initialized"
        private const val PREF_DEFAULT_FILE_MANAGER_PATH = "default_file_manager_path"
        private const val DIALOG_WIDTH_FRACTION = 0.82f
        private const val DIALOG_HEIGHT_FRACTION = 0.84f
        private const val DIALOG_MAX_WIDTH_DP = 860f
        private const val DIALOG_MAX_HEIGHT_DP = 660f
        private const val CHIP_HEIGHT_DP = 38
        private const val CHIP_MARGIN_END_DP = 8
        private const val CHIP_TEXT_SIZE_SP = 13f
        private const val LIST_PADDING_START_DP = 6
        private const val LIST_PADDING_END_DP = 14

        fun show(fragmentManager: FragmentManager, title: String, kind: PickedFileKind, defaultPath: String?) {
            if (fragmentManager.isStateSaved) return
            (fragmentManager.findFragmentByTag(FRAGMENT_TAG) as? DialogFragment)?.dismissAllowingStateLoss()
            FilePickerDialogFragment().apply {
                arguments = bundleOf(ARG_TITLE to title, ARG_KIND to kind.name, ARG_DEFAULT_PATH to defaultPath)
            }.show(fragmentManager, FRAGMENT_TAG)
        }

        /** The picked file, checked again, or null when nothing was picked. */
        fun pickedFile(result: Bundle, kind: PickedFileKind): File? =
            LocalMedia.resolve(result.getString(RESULT_PATH), kind.extensions)
    }
}

internal enum class PickedFileKind(val extensions: Set<String>) {
    AUDIO(LocalMedia.AUDIO_EXTENSIONS),
    SUBTITLE(LocalMedia.SUBTITLE_EXTENSIONS),
    VIDEO(LocalMedia.VIDEO_EXTENSIONS),
}
