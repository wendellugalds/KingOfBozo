package com.wendellugalds.kingofbozo.util

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentManager
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.material.button.MaterialButton
import com.wendellugalds.kingofbozo.BuildConfig
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.ui.PremiumBottomSheet

object AdManager {

    private const val ADMOB_REWARDED_PROD_ID = "ca-app-pub-4216110504669009/8344709002"
    private const val ADMOB_REWARDED_TEST_ID = "ca-app-pub-3940256099942544/5224354917"
    private const val TAG = "AdManagerDebug"

    private val rewardedUnitId: String
        get() = if (BuildConfig.DEBUG) ADMOB_REWARDED_TEST_ID else ADMOB_REWARDED_PROD_ID

    var isRankingUnlockedTemp: Boolean = false
    var isRoundsUnlockedTemp: Boolean = false

    private var rewardedAd: RewardedAd? = null
    private var isLoadingAd = false
    private var isInitialized = false

    fun initAdMob(context: Context) {
        if (isInitialized) return
        isInitialized = true
        val appContext = context.applicationContext
        Log.d(TAG, "Inicializando MobileAds...")
        MobileAds.initialize(appContext) {
            Log.d(TAG, "MobileAds inicializado com sucesso.")
            loadRewardedAd(appContext)
        }
    }

    fun resetSessionTempAccess() {
        isRankingUnlockedTemp = false
        isRoundsUnlockedTemp = false
    }

    fun loadRewardedAd(context: Context) {
        if (rewardedAd != null) {
            Log.d(TAG, "loadRewardedAd ignorado: Anúncio já está em memória.")
            return
        }
        if (isLoadingAd) {
            Log.d(TAG, "loadRewardedAd ignorado: Anúncio já está sendo carregado...")
            return
        }
        isLoadingAd = true
        Log.d(TAG, "Iniciando requisição de carregamento do anúncio premiado...")

        val adRequest = AdRequest.Builder().build()

        RewardedAd.load(
            context.applicationContext,
            rewardedUnitId,
            adRequest,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isLoadingAd = false
                    Log.d(TAG, "SUCESSO: Anúncio carregado com sucesso!")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    isLoadingAd = false
                    Log.e(TAG, "FALHA ADMOB -> Código: ${error.code} | Mensagem: ${error.message} | Domínio: ${error.domain} | Causa: ${error.cause}")
                }
            }
        )
    }

    fun checkAndShowRankingAd(
        activity: Activity,
        fragmentManager: FragmentManager,
        onAccessGranted: () -> Unit
    ) {
        if (PremiumManager.isUserPremium(activity) || isRankingUnlockedTemp) {
            onAccessGranted()
            return
        }

        showTemporaryAccessDialog(
            activity,
            fragmentManager,
            activity.getString(R.string.ad_rewarded_ranking_msg)
        ) {
            isRankingUnlockedTemp = true
            onAccessGranted()
        }
    }

    fun checkAndShowNextRoundAd(
        activity: Activity,
        fragmentManager: FragmentManager,
        onAccessGranted: () -> Unit
    ) {
        if (PremiumManager.isUserPremium(activity)) {
            onAccessGranted()
            return
        }

        showTemporaryAccessDialog(
            activity,
            fragmentManager,
            activity.getString(R.string.ad_rewarded_round_msg)
        ) {
            onAccessGranted()
        }
    }

    private fun showTemporaryAccessDialog(
        activity: Activity,
        fragmentManager: FragmentManager,
        message: String,
        onRewardEarned: () -> Unit
    ) {
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_temporary_access, null)
        val dialog = AlertDialog.Builder(activity, R.style.CustomAlertDialog)
            .setView(dialogView)
            .create()

        val titleView = dialogView.findViewById<TextView>(R.id.dialog_title)
        val messageView = dialogView.findViewById<TextView>(R.id.dialog_message)
        val btnWatch = dialogView.findViewById<MaterialButton>(R.id.btn_watch)
        val btnPremium = dialogView.findViewById<MaterialButton>(R.id.btn_premium)
        val btnCancel = dialogView.findViewById<ImageView>(R.id.btn_cancel)

        titleView.text = activity.getString(R.string.ad_rewarded_dialog_title)
        messageView.text = message

        if (rewardedAd == null) {
            loadRewardedAd(activity)
        }

        var isFetchingForClick = false

        btnWatch.setOnClickListener {
            val ad = rewardedAd
            if (ad != null) {
                dialog.dismiss()
                showAdWithCallbacks(activity, ad, onRewardEarned)
            } else {
                if (isFetchingForClick) return@setOnClickListener
                isFetchingForClick = true
                btnWatch.isEnabled = false
                Toast.makeText(activity, "Carregando anúncio... Aguarde um instante.", Toast.LENGTH_SHORT).show()

                val adRequest = AdRequest.Builder().build()
                RewardedAd.load(
                    activity.applicationContext,
                    rewardedUnitId,
                    adRequest,
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(loadedAd: RewardedAd) {
                            isFetchingForClick = false
                            rewardedAd = loadedAd
                            if (activity.isFinishing || activity.isDestroyed) return
                            if (dialog.isShowing) {
                                dialog.dismiss()
                                showAdWithCallbacks(activity, loadedAd, onRewardEarned)
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isFetchingForClick = false
                            rewardedAd = null
                            Log.e(TAG, "FALHA ADMOB NO CLIQUE -> Código: ${error.code} | Mensagem: ${error.message} | Domínio: ${error.domain} | Causa: ${error.cause}")
                            if (!activity.isFinishing && !activity.isDestroyed) {
                                btnWatch.isEnabled = true
                                Toast.makeText(activity, "Falha ao carregar anúncio. Verifique a sua conexão.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                )
            }
        }

        btnPremium.setOnClickListener {
            dialog.dismiss()
            if (!fragmentManager.isStateSaved) {
                val premiumSheet = PremiumBottomSheet()
                premiumSheet.show(fragmentManager, "PremiumBottomSheet")
            }
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    private fun showAdWithCallbacks(
        activity: Activity,
        ad: RewardedAd,
        onRewardEarned: () -> Unit
    ) {
        var rewardEarned = false

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                Log.d(TAG, "Anúncio fechado pelo utilizador.")
                rewardedAd = null
                loadRewardedAd(activity)

                if (rewardEarned && !activity.isFinishing && !activity.isDestroyed) {
                    Toast.makeText(activity, activity.getString(R.string.ad_rewarded_unlocked_toast), Toast.LENGTH_SHORT).show()
                    onRewardEarned()
                } else {
                    Log.d(TAG, "Anúncio fechado sem assistir até o fim. Recompensa negada.")
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.e(TAG, "Falha ao exibir anúncio: ${adError.message}")
                rewardedAd = null
                loadRewardedAd(activity)
            }

            override fun onAdShowedFullScreenContent() {
                Log.d(TAG, "Anúncio exibido na tela.")
            }
        }

        ad.show(activity) { _ ->
            Log.d(TAG, "Recompensa concedida pelo Google!")
            rewardEarned = true
        }
    }
}
