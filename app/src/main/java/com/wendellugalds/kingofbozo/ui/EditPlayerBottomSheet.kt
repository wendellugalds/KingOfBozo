package com.wendellugalds.kingofbozo.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.activityViewModels
import coil.load
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.wendellugalds.kingofbozo.PlayersApplication
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.databinding.BottomSheetEditPlayerBinding
import com.wendellugalds.kingofbozo.model.Player
import com.wendellugalds.kingofbozo.ui.players.PlayerViewModel
import com.wendellugalds.kingofbozo.ui.players.PlayerViewModelFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EditPlayerBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetEditPlayerBinding? = null
    private val binding get() = _binding!!

    private val playerViewModel: PlayerViewModel by activityViewModels {
        PlayerViewModelFactory((requireActivity().application as PlayersApplication).repository)
    }
    private var playerToEdit: Player? = null
    private var currentImageUri: Uri? = null
    private var tempImageUri: Uri? = null
    private var isImageInitialized = false
    private var bottomSheetView: View? = null
    private var globalLayoutListener: android.view.ViewTreeObserver.OnGlobalLayoutListener? = null

    private val imagePickerLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let {
            try {
                requireActivity().contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                currentImageUri = it
                updateAvatarPreview()
            } catch (e: SecurityException) {
                e.printStackTrace()
                currentImageUri = it
                updateAvatarPreview()
            }
        }
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            currentImageUri = tempImageUri
            updateAvatarPreview()
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isVisible) {
            if (isGranted) {
                openCamera()
            } else {
                Toast.makeText(requireContext(), getString(R.string.toast_permissao_camera_negada), Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog

        dialog.setOnShowListener { dialogInterface ->
            val bottomSheetDialog = dialogInterface as BottomSheetDialog
            val bottomSheet = bottomSheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)

            // 1. Pega a cor EXATA da Activity (Garante que vai pegar o azul, e não o branco do Dialog)
            val typedValue = android.util.TypedValue()
            requireActivity().theme.resolveAttribute(R.attr.colorPrimary, typedValue, true)
            val corDoPainel = typedValue.data

            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true

                // Converte os 55dp para pixels reais da tela
                val radius55 = 55f * resources.displayMetrics.density

                // Cria o fundo dinâmico que alterna bordas redondas/retas com o teclado
                val shapeDrawable = android.graphics.drawable.GradientDrawable().apply {
                    setColor(corDoPainel)
                    cornerRadii = floatArrayOf(radius55, radius55, radius55, radius55, 0f, 0f, 0f, 0f)
                }
                it.background = shapeDrawable

                val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
                    val r = android.graphics.Rect()
                    it.getWindowVisibleDisplayFrame(r)
                    val screenHeight = it.rootView.height
                    val keypadHeight = screenHeight - r.bottom
                    val isKeyboardVisible = keypadHeight > screenHeight * 0.15

                    if (isKeyboardVisible) {
                        shapeDrawable.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
                    } else {
                        shapeDrawable.cornerRadii = floatArrayOf(radius55, radius55, radius55, radius55, 0f, 0f, 0f, 0f)
                    }
                }
                bottomSheetView = it
                globalLayoutListener = listener
                it.viewTreeObserver.addOnGlobalLayoutListener(listener)
            }

            bottomSheetDialog.window?.let { window ->
                // 3. Remove a proteção do Android e pinta a barra com o seu azul
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
                window.navigationBarColor = corDoPainel

                // 4. Força o painel a redimensionar quando o teclado subir
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

                // 5. Desliga a sombra escura forçada da One UI (Samsung)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
            }
        }

        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetEditPlayerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (savedInstanceState != null) {
            isImageInitialized = savedInstanceState.getBoolean("is_image_initialized", false)
            savedInstanceState.getString("current_image_uri")?.let { uriString ->
                currentImageUri = Uri.parse(uriString)
            }
            savedInstanceState.getString("temp_image_uri")?.let { uriString ->
                tempImageUri = Uri.parse(uriString)
            }
        }

        val playerId = arguments?.getLong("PLAYER_ID") ?: return

        playerViewModel.getPlayerById(playerId).observe(viewLifecycleOwner) { player ->
            player?.let {
                playerToEdit = it
                if (binding.editTextName.text.isEmpty()) {
                    binding.editTextName.setText(it.name)
                    binding.editTextAge.setText(it.age.toString())
                }
                if (!isImageInitialized) {
                    isImageInitialized = true
                    currentImageUri = it.imageUri?.let { uriString -> Uri.parse(uriString) }
                }
                updateAvatarPreview()
            }
        }

        binding.buttonSave.setOnClickListener {
            updatePlayer()
        }

        binding.editTextAge.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                updatePlayer()
                true
            } else {
                false
            }
        }

        binding.layoutAddImage.setOnClickListener {
            showImageSourceOptions()
        }

        binding.deleteImage.setOnClickListener {
            isImageInitialized = true
            currentImageUri = null
            updateAvatarPreview()
            Toast.makeText(requireContext(), getString(R.string.toast_imagem_removida), Toast.LENGTH_SHORT).show()
        }
    }

    private fun showImageSourceOptions() {
        val options = arrayOf("Câmera", "Galeria")
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("Selecionar Imagem")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> checkCameraPermission()
                    1 -> imagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            .show()
    }

    private fun checkCameraPermission() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun openCamera() {
        val photoFile = createTempImageFile()
        tempImageUri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            photoFile
        )
        cameraLauncher.launch(tempImageUri)
    }

    private fun createTempImageFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile("JPEG_${timeStamp}_", ".jpg", storageDir)
    }

    private fun updateAvatarPreview() {
        if (currentImageUri != null) {
            binding.imageAvatarPreview.load(currentImageUri)
            binding.imageAvatarPreview.visibility = View.VISIBLE
            binding.imageAvatarPlaceholder.visibility = View.GONE
            binding.deleteImage.visibility = View.VISIBLE
        } else {
            binding.imageAvatarPreview.visibility = View.GONE
            binding.imageAvatarPlaceholder.visibility = View.VISIBLE
            binding.deleteImage.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("is_image_initialized", isImageInitialized)
        outState.putString("current_image_uri", currentImageUri?.toString())
        outState.putString("temp_image_uri", tempImageUri?.toString())
    }

    private fun updatePlayer() {
        val rawName = binding.editTextName.text.toString().trim()
        val currentAgeStr = binding.editTextAge.text.toString().trim()

        if (rawName.isEmpty() || currentAgeStr.isEmpty()) {
            Toast.makeText(requireContext(), getString(R.string.toast_preencha_todos_campos), Toast.LENGTH_SHORT).show()
            return
        }

        val parsedAge = currentAgeStr.toIntOrNull()
        if (parsedAge == null) {
            Toast.makeText(requireContext(), getString(R.string.toast_idade_invalida), Toast.LENGTH_SHORT).show()
            return
        }

        val currentName = rawName.split("\\s+".toRegex())
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(java.util.Locale.getDefault()) else it.toString() }
            }

        playerToEdit?.let { player ->
            val updatedPlayer = player.copy(
                name = currentName,
                age = parsedAge,
                imageUri = currentImageUri?.toString()
            )
            playerViewModel.updatePlayer(updatedPlayer)
            Toast.makeText(requireContext(), getString(R.string.toast_jogador_atualizado), Toast.LENGTH_SHORT).show()
            dismiss()
        }
    }

    override fun onDestroyView() {
        globalLayoutListener?.let { listener ->
            bottomSheetView?.viewTreeObserver?.let { vto ->
                if (vto.isAlive) vto.removeOnGlobalLayoutListener(listener)
            }
        }
        globalLayoutListener = null
        bottomSheetView = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        fun newInstance(playerId: Long): EditPlayerBottomSheet {
            val args = Bundle()
            args.putLong("PLAYER_ID", playerId)
            val fragment = EditPlayerBottomSheet()
            fragment.arguments = args
            return fragment
        }
    }
}