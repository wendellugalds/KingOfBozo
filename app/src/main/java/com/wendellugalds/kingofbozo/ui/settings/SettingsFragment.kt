package com.wendellugalds.kingofbozo.ui.settings

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.wendellugalds.kingofbozo.BuildConfig
import com.wendellugalds.kingofbozo.PlayersApplication
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.SobreActivity
import com.wendellugalds.kingofbozo.databinding.FragmentSettingsBinding
import com.wendellugalds.kingofbozo.ui.game.GameViewModel
import com.wendellugalds.kingofbozo.ui.game.GameViewModelFactory
import com.wendellugalds.kingofbozo.ui.players.PlayerViewModel
import com.wendellugalds.kingofbozo.ui.players.PlayerViewModelFactory
import com.wendellugalds.kingofbozo.util.ThemeStorage
import com.wendellugalds.kingofbozo.util.SystemBarUtil
import com.wendellugalds.kingofbozo.util.AnimationUtil
import com.wendellugalds.kingofbozo.util.PremiumManager
import com.wendellugalds.kingofbozo.ui.PremiumBottomSheet
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val playerViewModel: PlayerViewModel by activityViewModels {
        PlayerViewModelFactory((requireActivity().application as PlayersApplication).repository)
    }

    private val gameViewModel: GameViewModel by activityViewModels {
        GameViewModelFactory((requireActivity().application as PlayersApplication).repository)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var countdownSeconds = 0
    private var isUpdatingDevSwitch = false
    private var isUpdatingKeepScreenSwitch = false
    private val countdownRunnable = object : Runnable {
        override fun run() {
            if (_binding != null && countdownSeconds >= 0) {
                val minutes = countdownSeconds / 60
                val seconds = countdownSeconds % 60
                
                binding.textTelaDesc.text = if (minutes > 0) {
                    String.format("APAGAR EM | %02d:%02ds", minutes, seconds)
                } else {
                    String.format("APAGAR EM | %02ds", seconds)
                }
                
                countdownSeconds--
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        updateThemePreview()
        updateVersionDisplay()
        configurarCoresDaBarra()
        updateNightModeDisplay()
        updateThemeName()
        PremiumManager.updatePremiumButton(binding.buttonPremiumSettings)

        binding.cardCor.post {
            AnimationUtil.applyExpansionAnimation(binding.cardCor)
        }

        parentFragmentManager.setFragmentResultListener(
            ThemeSelectionBottomSheet.REQUEST_KEY_THEME_SELECTED,
            viewLifecycleOwner
        ) { _, bundle ->
            val themeKey = bundle.getString(ThemeSelectionBottomSheet.RESULT_THEME_KEY) ?: return@setFragmentResultListener
            if (_binding == null || !isAdded) return@setFragmentResultListener
            AnimationUtil.applyCollapseAnimation(binding.cardCor) {
                if (!isAdded) return@applyCollapseAnimation
                ThemeStorage.saveTheme(requireContext(), themeKey)
                val intent = Intent(requireContext(), ThemeLoadingActivity::class.java)
                intent.putExtra("theme_key", themeKey)
                startActivity(intent)
                requireActivity().finish()
            }
        }

        binding.cardCor.setOnClickListener {
            resetCountdown()
            if (!PremiumManager.isUserPremium(requireContext())) {
                val premiumSheet = PremiumBottomSheet()
                premiumSheet.show(parentFragmentManager, "PremiumBottomSheet")
            } else {
                val bottomSheet = ThemeSelectionBottomSheet()
                bottomSheet.show(parentFragmentManager, "ThemeSelection")
            }
        }

        binding.cardTema.setOnClickListener {
            resetCountdown()
            if (!PremiumManager.isUserPremium(requireContext())) {
                val premiumSheet = PremiumBottomSheet()
                premiumSheet.show(parentFragmentManager, "PremiumBottomSheet")
            } else {
                showNightModeDialog()
            }
        }

        binding.cardTela.setOnClickListener {
            binding.switchKeepScreenOn.isChecked = !binding.switchKeepScreenOn.isChecked
        }

        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            if (!isUpdatingKeepScreenSwitch) {
                saveKeepScreenOn(isChecked)
            }
        }
        
        binding.cardReset.setOnClickListener {
            resetCountdown()
            if (!PremiumManager.isUserPremium(requireContext())) {
                val premiumSheet = PremiumBottomSheet()
                premiumSheet.show(parentFragmentManager, "PremiumBottomSheet")
            } else {
                showResetDataDialog()
            }
        }

        binding.cardVersao.setOnClickListener {
            resetCountdown()
            val intent = Intent(requireContext(), SobreActivity::class.java)
            startActivity(intent)
        }

        binding.buttonPremiumSettings.setOnClickListener {
            resetCountdown()
            val premiumSheet = PremiumBottomSheet()
            premiumSheet.show(parentFragmentManager, "PremiumBottomSheet")
        }

        if (BuildConfig.DEBUG) {
            binding.cardPremiumDeveloper.visibility = View.VISIBLE
            updateDevPremiumDisplay()

            binding.cardPremiumDeveloper.setOnClickListener {
                resetCountdown()
                val isChecked = !binding.switchKeepPremium.isChecked
                binding.switchKeepPremium.isChecked = isChecked
            }

            binding.switchKeepPremium.setOnCheckedChangeListener { _, isChecked ->
                setDevPremium(isChecked)
            }
        } else {
            binding.cardPremiumDeveloper.visibility = View.GONE
        }
    }

    private fun setDevPremium(enabled: Boolean) {
        if (isUpdatingDevSwitch) return
        PremiumManager.setUserPremium(requireContext(), enabled)
        updateDevPremiumDisplay()
    }

    private fun updateDevPremiumDisplay() {
        if (_binding == null) return
        val isPremium = PremiumManager.isUserPremium(requireContext())
        isUpdatingDevSwitch = true
        binding.switchKeepPremium.isChecked = isPremium
        isUpdatingDevSwitch = false
        binding.textPremiumGratis.text = if (isPremium) "ATIVO" else "DESATIVADO"
        PremiumManager.updatePremiumButton(binding.buttonPremiumSettings)
    }

    private fun showResetDataDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_delete_player, null)
        val dialog = AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
            .setView(dialogView)
            .create()

        val title = dialogView.findViewById<TextView>(R.id.dialog_title)
        val message = dialogView.findViewById<TextView>(R.id.dialog_message)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btn_cancel)
        val btnDelete = dialogView.findViewById<MaterialButton>(R.id.btn_delete)

        title.text = getString(R.string.dialog_reset_dados_titulo)
        message.text = getString(R.string.dialog_reset_dados_msg)
        btnDelete.text = getString(R.string.limpar_tudo)

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        btnDelete.setOnClickListener {
            resetAllData()
            dialog.dismiss()
            Toast.makeText(requireContext(), "Todos os dados foram limpos!", Toast.LENGTH_SHORT).show()
        }

        dialog.show()
    }

    private fun resetAllData() {
        playerViewModel.resetAllPlayerStats()
        gameViewModel.deleteAllSavedGames()
    }

    override fun onResume() {
        super.onResume()
        updateKeepScreenOnDisplay()
        PremiumManager.updatePremiumButton(binding.buttonPremiumSettings)
        if (BuildConfig.DEBUG) {
            updateDevPremiumDisplay()
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(countdownRunnable)
    }

    private fun updateThemeName() {
        binding.cardCor.text = getString(R.string.cor_destaque)
    }

    private fun saveKeepScreenOn(enabled: Boolean) {
        ThemeStorage.saveKeepScreenOn(requireContext(), enabled)
        updateKeepScreenOnDisplay()
        applyKeepScreenOn(enabled)
    }

    private fun updateKeepScreenOnDisplay() {
        if (_binding == null) return
        val isKeepOn = ThemeStorage.getKeepScreenOn(requireContext())
        isUpdatingKeepScreenSwitch = true
        binding.switchKeepScreenOn.isChecked = isKeepOn
        isUpdatingKeepScreenSwitch = false
        
        handler.removeCallbacks(countdownRunnable)

        if (isKeepOn) {
            binding.textTelaDesc.text = getString(R.string.tela_ligada)
        } else {
            resetCountdown()
        }
    }

    private fun resetCountdown() {
        if (_binding == null) return
        val isKeepOn = ThemeStorage.getKeepScreenOn(requireContext())
        if (isKeepOn) {
            binding.textTelaDesc.text = getString(R.string.tela_ligada)
            handler.removeCallbacks(countdownRunnable)
            return
        }

        val timeout = try {
            Settings.System.getInt(requireContext().contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)
        } catch (e: Exception) {
            -1
        }
        
        if (timeout != -1) {
            countdownSeconds = timeout / 1000
            handler.removeCallbacks(countdownRunnable)
            handler.post(countdownRunnable)
        } else {
            binding.textTelaDesc.text = getString(R.string.padrao_sistema)
        }
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun showNightModeDialog() {
        val currentMode = ThemeStorage.getNightMode(requireContext())
        val dialogView = layoutInflater.inflate(R.layout.dialog_night_mode, null)
        
        val layoutLight = dialogView.findViewById<LinearLayout>(R.id.toogle_tema_claro)
        val layoutDark = dialogView.findViewById<LinearLayout>(R.id.toogle_tema_escuro)
        val layoutSystem = dialogView.findViewById<LinearLayout>(R.id.toogle_tema_system)
        
        val switchLight = dialogView.findViewById<MaterialSwitch>(R.id.radioLight)
        val switchDark = dialogView.findViewById<MaterialSwitch>(R.id.radioDark)
        val switchSystem = dialogView.findViewById<MaterialSwitch>(R.id.radioSystem)
        
        val btnCancelar = dialogView.findViewById<Button>(R.id.btn_cancelar)

        switchLight.isChecked = currentMode == AppCompatDelegate.MODE_NIGHT_NO
        switchDark.isChecked = currentMode == AppCompatDelegate.MODE_NIGHT_YES
        switchSystem.isChecked = currentMode == AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM

        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.Theme_KingOfBozo_AlertDialog)
            .setView(dialogView)
            .create()

        fun updateTheme(mode: Int) {
            ThemeStorage.saveNightMode(requireContext(), mode)
            updateNightModeDisplay()
            dialog.dismiss()
        }

        layoutLight.setOnClickListener { updateTheme(AppCompatDelegate.MODE_NIGHT_NO) }
        switchLight.setOnClickListener { updateTheme(AppCompatDelegate.MODE_NIGHT_NO) }

        layoutDark.setOnClickListener { updateTheme(AppCompatDelegate.MODE_NIGHT_YES) }
        switchDark.setOnClickListener { updateTheme(AppCompatDelegate.MODE_NIGHT_YES) }

        layoutSystem.setOnClickListener { updateTheme(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) }
        switchSystem.setOnClickListener { updateTheme(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM) }

        btnCancelar.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun updateNightModeDisplay() {
        val mode = ThemeStorage.getNightMode(requireContext())
        when (mode) {
            AppCompatDelegate.MODE_NIGHT_NO -> {
                binding.iconMode.setImageResource(R.drawable.ic_light_mode)
                binding.infoMode.text = "CLARO"
            }
            AppCompatDelegate.MODE_NIGHT_YES -> {
                binding.iconMode.setImageResource(R.drawable.ic_dark_mode)
                binding.infoMode.text = "ESCURO"
            }
            else -> {
                binding.iconMode.setImageResource(R.drawable.ic_system_mode)
                binding.infoMode.text = "SISTEMA"
            }
        }
    }

    private fun updateVersionDisplay() {
        binding.textVersaoNum.text = BuildConfig.VERSION_NAME
    }

    private fun configurarCoresDaBarra() {
        SystemBarUtil.applySystemBarColors(requireActivity().window, binding.root, statusBarAttr = R.attr.customBackground, navBarAttr = R.attr.cardBackgroundColor)
    }

    private fun updateThemePreview() {
        val colorPrimary = MaterialColors.getColor(requireContext(), R.attr.colorPrimary, 0)
        binding.cardCor.backgroundTintList = android.content.res.ColorStateList.valueOf(colorPrimary)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        handler.removeCallbacks(countdownRunnable)
        _binding = null
    }
}
