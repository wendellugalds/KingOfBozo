package com.wendellugalds.kingofbozo.ui

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.setFragmentResult
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.databinding.BottomSheetPremiumBinding
import com.wendellugalds.kingofbozo.util.BillingManager
import com.wendellugalds.kingofbozo.util.PremiumManager

class PremiumBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetPremiumBinding? = null
    private val binding get() = _binding!!
    private var dismissRunnable: Runnable? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetPremiumBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): android.app.Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog

        dialog.setOnShowListener { dialogInterface ->
            val bottomSheetDialog = dialogInterface as BottomSheetDialog
            val bottomSheet = bottomSheetDialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)

            val corDoPainel = ContextCompat.getColor(requireContext(), R.color.premium_background_deep_black)

            bottomSheet?.let { sheet ->
                val behavior = BottomSheetBehavior.from(sheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true

                val radius55 = 55f * resources.displayMetrics.density
                val shapeDrawable = android.graphics.drawable.GradientDrawable().apply {
                    setColor(corDoPainel)
                    cornerRadii = floatArrayOf(radius55, radius55, radius55, radius55, 0f, 0f, 0f, 0f)
                }
                sheet.background = shapeDrawable
            }

            bottomSheetDialog.window?.let { window ->
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
                window.navigationBarColor = corDoPainel

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = true
                }
            }
        }

        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        updateUiState()

        binding.btnUnlockPremium.setOnClickListener {
            if (PremiumManager.isUserPremium(requireContext())) {
                Toast.makeText(requireContext(), getString(R.string.premium_active_status), Toast.LENGTH_SHORT).show()
                scheduleDismiss(500L)
            } else {
                BillingManager.launchBillingFlow(
                    activity = requireActivity(),
                    onSuccess = {
                        handleSuccessfulUnlock()
                    },
                    onError = { errorMsg ->
                        if (isAdded) {
                            Toast.makeText(
                                requireContext(),
                                errorMsg.ifBlank { "Erro ao conectar com a Google Play" },
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
    }

    private fun handleSuccessfulUnlock() {
        context?.let { ctx ->
            PremiumManager.setUserPremium(ctx, true)
            Toast.makeText(ctx, getString(R.string.premium_toast_unlocked), Toast.LENGTH_SHORT).show()
        }
        if (!isAdded || _binding == null) return

        updateUiState()
        setFragmentResult(REQUEST_KEY_PREMIUM_UNLOCKED, Bundle())
        scheduleDismiss(800L)
    }

    private fun scheduleDismiss(delayMillis: Long) {
        val view = _binding?.root ?: return
        dismissRunnable?.let { view.removeCallbacks(it) }
        val runnable = Runnable {
            if (isAdded && !isStateSaved) {
                dismissAllowingStateLoss()
            }
        }
        dismissRunnable = runnable
        view.postDelayed(runnable, delayMillis)
    }

    private fun updateUiState() {
        val ctx = context ?: return
        val isPremium = PremiumManager.isUserPremium(ctx)
        if (isPremium) {
            binding.textPremiumSubtitle.text = "Todos os recursos liberados"
            binding.textPremiumAnuncios.text = "Sem Anúncios"
            binding.textPremiumJoagores.text = "Jogadores ilimitados"
            binding.textPremiumJogosSalvos.text = "Jogos salvos ilimitados"
            binding.textPremiumCoresTemas.text = "Temas e cores liberados"
            binding.textPremiumNuvem.text = "Limpeza de dados liberada"

            binding.iconCrownPremium.imageTintList = ContextCompat.getColorStateList(ctx, R.color.premium_card_dark_grey)
            binding.iconCrownPremium.backgroundTintList = null
            binding.iconCrownPremium.setBackgroundResource(R.drawable.bg_gold_button)

            // ESTADO: JÁ É PREMIUM (Botão informativo desabilitado com estilo discreto)
            binding.btnUnlockPremium.text = getString(R.string.premium_active_status)
            binding.btnUnlockPremium.setIconResource(R.drawable.ic_diamond_shine)
            binding.btnUnlockPremium.setBackgroundResource(R.drawable.bg_gold_button)
            binding.btnUnlockPremium.backgroundTintList = ContextCompat.getColorStateList(ctx, R.color.premium_card_dark_grey)
            binding.btnUnlockPremium.setTextColor(ContextCompat.getColor(ctx, R.color.premium_gold_soft))
            binding.btnUnlockPremium.iconTint = ContextCompat.getColorStateList(ctx, R.color.premium_gold_soft)
            binding.btnUnlockPremium.isEnabled = false
        } else {
            // ESTADO: NÃO É PREMIUM (Botão de Compra em destaque dourado)
            val price = BillingManager.getFormattedPrice()
            binding.btnUnlockPremium.text = if (!price.isNullOrBlank()) {
                getString(R.string.premium_btn_unlock_format, price)
            } else {
                getString(R.string.premium_btn_unlock)
            }
            binding.btnUnlockPremium.setIconResource(R.drawable.ic_diamond_shine)
            binding.btnUnlockPremium.backgroundTintList = null
            binding.btnUnlockPremium.setBackgroundResource(R.drawable.bg_gold_button)
            binding.btnUnlockPremium.setTextColor(ContextCompat.getColor(ctx, R.color.premium_text_on_gold))
            binding.btnUnlockPremium.iconTint = ContextCompat.getColorStateList(ctx, R.color.premium_text_on_gold)
            binding.btnUnlockPremium.isEnabled = true
        }
    }

    override fun onDestroyView() {
        dismissRunnable?.let { _binding?.root?.removeCallbacks(it) }
        dismissRunnable = null
        BillingManager.clearCallbacks()
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val REQUEST_KEY_PREMIUM_UNLOCKED = "request_key_premium_unlocked"
    }
}
