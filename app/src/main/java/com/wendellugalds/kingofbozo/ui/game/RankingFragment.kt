package com.wendellugalds.kingofbozo.ui.game

import android.animation.ValueAnimator
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.wendellugalds.kingofbozo.PlayersApplication
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.databinding.DialogExitGameBinding
import com.wendellugalds.kingofbozo.databinding.FragmentRankingBinding
import com.wendellugalds.kingofbozo.model.PlayerState
import com.wendellugalds.kingofbozo.ui.PremiumBottomSheet
import com.wendellugalds.kingofbozo.ui.game.adapter.RankingAtualAdapter
import com.wendellugalds.kingofbozo.util.AdManager
import com.wendellugalds.kingofbozo.util.SystemBarUtil

class RankingFragment : Fragment() {

    private var _binding: FragmentRankingBinding? = null
    private val binding get() = _binding!!

    private val gameViewModel: GameViewModel by activityViewModels {
        GameViewModelFactory((requireActivity().application as PlayersApplication).repository)
    }

    private lateinit var rankingAdapter: RankingAtualAdapter
    private var hasAnimatedPodium = false
    private var pendingExitAfterSave = false
    private val activeAnimators = mutableListOf<ValueAnimator>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentRankingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupRecyclerViews()
        observeGameState()
        setupButtons()
        setupOnBackPressed()
        configurarCoresDaBarra()
    }

    private fun configurarCoresDaBarra() {
        SystemBarUtil.applySystemBarColors(requireActivity().window, binding.root, statusBarAttr = R.attr.customBackground, navBarAttr = R.attr.customBackground)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            v.setPadding(v.paddingLeft, topInset, v.paddingRight, v.paddingBottom)
            insets
        }
    }

    private fun setupRecyclerViews() {
        rankingAdapter = RankingAtualAdapter(isDuranteJogo = true)
        binding.recyclerViewListaJogadoresRankingRodadaFinal.apply {
            adapter = rankingAdapter
            layoutManager = LinearLayoutManager(requireContext())
        }
    }

    private fun setupButtons() {
        binding.btnRankingGeralRodada.setOnClickListener {
            AdManager.checkAndShowRankingAd(requireActivity(), parentFragmentManager) {
                val bottomSheet = RankingGeralBottomSheet()
                bottomSheet.show(childFragmentManager, "RankingGeralBottomSheet")
            }
        }

        binding.btnJogarMaisUm.setOnClickListener {
            AdManager.checkAndShowNextRoundAd(requireActivity(), parentFragmentManager) {
                gameViewModel.startNextRound()
                if (!isAdded) return@checkAndShowNextRoundAd
                val navController = findNavController()
                if (navController.previousBackStackEntry?.destination?.id == R.id.marcadorFragment) {
                    navController.navigateUp()
                } else {
                    navController.navigate(R.id.action_rankingFragment_to_marcadorFragment)
                }
            }
        }

        binding.btnSair.setOnClickListener {
            showExitConfirmationDialog()
        }
    }

    private fun showExitConfirmationDialog() {
        val dialogBinding = DialogExitGameBinding.inflate(layoutInflater)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(dialogBinding.root)
            .create()

        val navOptions = androidx.navigation.NavOptions.Builder()
            .setPopUpTo(R.id.navigation_home, false)
            .build()

        dialogBinding.btnSave.setOnClickListener {
            dialog.dismiss()
            pendingExitAfterSave = true
            gameViewModel.saveCurrentGame(requireContext(), notifySuccess = true)
        }

        dialogBinding.btnExitNoSave.setOnClickListener {
            gameViewModel.discardUnsavedChanges()
            dialog.dismiss()
            findNavController().navigate(R.id.navigation_saved_games, null, navOptions)
        }

        dialogBinding.btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
    }

    private fun setupOnBackPressed() {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                showExitConfirmationDialog()
            }
        })
    }

    private fun observeGameState() {
        gameViewModel.gameState.observe(viewLifecycleOwner) { state ->
            state?.let {
                binding.textTitleJogadores.text = getString(R.string.rodada_format, it.currentRound)
                val sortedPlayers = it.playersState.sortedByDescending { p -> p.totalScore }

                // 1º Lugar (podio_1)
                if (sortedPlayers.isNotEmpty()) {
                    binding.podio1.visibility = View.VISIBLE
                    bindPodium1(sortedPlayers[0])
                } else {
                    binding.podio1.visibility = View.GONE
                }

                // 2º Lugar (podio_2)
                if (sortedPlayers.size >= 2) {
                    binding.podio2.visibility = View.VISIBLE
                    bindPodium2(sortedPlayers[1])
                } else {
                    binding.podio2.visibility = View.GONE
                }

                // 3º Lugar (podio_3) - Esconde caso só tenha 2 jogadores
                if (sortedPlayers.size >= 3) {
                    binding.podio3.visibility = View.VISIBLE
                    bindPodium3(sortedPlayers[2])
                } else {
                    binding.podio3.visibility = View.GONE
                }

                // Dispara as animações do pódio na abertura da tela
                if (!hasAnimatedPodium) {
                    hasAnimatedPodium = true
                    triggerPodiumEntranceAnimations(sortedPlayers)
                }

                // Lista a partir do 4º jogador (se houver mais que 3 jogadores)
                if (sortedPlayers.size > 3) {
                    binding.recyclerViewListaJogadoresRankingRodadaFinal.visibility = View.VISIBLE
                    rankingAdapter.submitList(sortedPlayers.subList(3, sortedPlayers.size))
                } else {
                    binding.recyclerViewListaJogadoresRankingRodadaFinal.visibility = View.GONE
                    rankingAdapter.submitList(emptyList())
                }
            }
        }

        gameViewModel.gameSavedSuccessfully.observe(viewLifecycleOwner) { saved ->
            if (saved) {
                gameViewModel.resetSaveStatus()
                if (pendingExitAfterSave) {
                    pendingExitAfterSave = false
                    if (isAdded && findNavController().currentDestination?.id == R.id.rankingFragment) {
                        val navOptions = androidx.navigation.NavOptions.Builder()
                            .setPopUpTo(R.id.navigation_home, false)
                            .build()
                        findNavController().navigate(R.id.navigation_saved_games, null, navOptions)
                    }
                }
            }
        }

        gameViewModel.showPremiumLimitEvent.observe(viewLifecycleOwner) { limitType ->
            if (limitType == 1) {
                pendingExitAfterSave = false
                Toast.makeText(requireContext(), getString(R.string.premium_limit_games_msg), Toast.LENGTH_LONG).show()
                val premiumSheet = PremiumBottomSheet()
                premiumSheet.show(parentFragmentManager, "PremiumBottomSheet")
                gameViewModel.resetPremiumLimitEvent()
            }
        }
    }

    private fun triggerPodiumEntranceAnimations(sortedPlayers: List<PlayerState>) {
        // 1º Lugar (podio_1) - Sobe da base (Delay 150ms)
        if (sortedPlayers.isNotEmpty()) {
            animatePodiumBlock(binding.podio1, 150L)
            animateScoreCounter(binding.textScorePodio1, sortedPlayers[0].totalScore, 150L)
        }

        // 2º Lugar (podio_2) - Sobe em seguida (Delay 400ms)
        if (sortedPlayers.size >= 2) {
            animatePodiumBlock(binding.podio2, 400L)
            animateScoreCounter(binding.textScorePodio2, sortedPlayers[1].totalScore, 400L)
        }

        // 3º Lugar (podio_3) - Sobe por último (Delay 650ms)
        if (sortedPlayers.size >= 3) {
            animatePodiumBlock(binding.podio3, 650L)
            animateScoreCounter(binding.textScorePodio3, sortedPlayers[2].totalScore, 650L)
        }
    }

    private fun animatePodiumBlock(podiumView: View, delayMillis: Long) {
        podiumView.post {
            val parentContainer = podiumView.parent as? View
            val startY = if (parentContainer != null && parentContainer.height > 0) {
                (parentContainer.height - podiumView.top).toFloat()
            } else {
                500f
            }

            podiumView.translationY = startY
            podiumView.alpha = 0f
            podiumView.animate()
                .translationY(0f)
                .alpha(1f)
                .setStartDelay(delayMillis)
                .setDuration(1300)
                .setInterpolator(DecelerateInterpolator(2.2f))
                .start()
        }
    }

    private fun animateScoreCounter(textView: TextView, targetScore: Int, delayMillis: Long) {
        if (targetScore <= 0) {
            textView.text = getString(R.string.pontos_format, 0)
            return
        }
        val animator = ValueAnimator.ofInt(0, targetScore).apply {
            duration = 1500
            startDelay = delayMillis
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { valueAnimator ->
                if (_binding != null && isAdded) {
                    val current = valueAnimator.animatedValue as Int
                    textView.text = getString(R.string.pontos_format, current)
                }
            }
            start()
        }
        activeAnimators.add(animator)
    }

    private fun formatPlayerName(fullName: String): String {
        val words = fullName.trim().split("\\s+".toRegex()).filter { it.isNotEmpty() }
        return if (words.size >= 2) {
            "${words[0]} ${words[1]}"
        } else {
            fullName.trim()
        }
    }

    private fun bindPodium1(player: PlayerState) {
        binding.textNamePodio1.text = formatPlayerName(player.playerName)
        if (!hasAnimatedPodium) {
            binding.textScorePodio1.text = getString(R.string.pontos_format, 0)
        } else {
            binding.textScorePodio1.text = getString(R.string.pontos_format, player.totalScore)
        }

        if (!player.playerImage.isNullOrEmpty()) {
            binding.imageAvatarPodio1.visibility = View.VISIBLE
            binding.siglaNomePodio1.visibility = View.GONE
            binding.imageAvatarPodio1.load(Uri.parse(player.playerImage))
        } else {
            binding.imageAvatarPodio1.visibility = View.GONE
            binding.siglaNomePodio1.visibility = View.VISIBLE
            binding.siglaNomePodio1.text = player.playerName.take(2).uppercase()
        }
    }

    private fun bindPodium2(player: PlayerState) {
        binding.textNamePodio2.text = formatPlayerName(player.playerName)
        if (!hasAnimatedPodium) {
            binding.textScorePodio2.text = getString(R.string.pontos_format, 0)
        } else {
            binding.textScorePodio2.text = getString(R.string.pontos_format, player.totalScore)
        }

        if (!player.playerImage.isNullOrEmpty()) {
            binding.imageAvatarPodio2.visibility = View.VISIBLE
            binding.siglaNomePodio2.visibility = View.GONE
            binding.imageAvatarPodio2.load(Uri.parse(player.playerImage))
        } else {
            binding.imageAvatarPodio2.visibility = View.GONE
            binding.siglaNomePodio2.visibility = View.VISIBLE
            binding.siglaNomePodio2.text = player.playerName.take(2).uppercase()
        }
    }

    private fun bindPodium3(player: PlayerState) {
        binding.textNamePodio3.text = formatPlayerName(player.playerName)
        if (!hasAnimatedPodium) {
            binding.textScorePodio3.text = getString(R.string.pontos_format, 0)
        } else {
            binding.textScorePodio3.text = getString(R.string.pontos_format, player.totalScore)
        }

        if (!player.playerImage.isNullOrEmpty()) {
            binding.imageAvatarPodio3.visibility = View.VISIBLE
            binding.siglaNomePodio3.visibility = View.GONE
            binding.imageAvatarPodio3.load(Uri.parse(player.playerImage))
        } else {
            binding.imageAvatarPodio3.visibility = View.GONE
            binding.siglaNomePodio3.visibility = View.VISIBLE
            binding.siglaNomePodio3.text = player.playerName.take(2).uppercase()
        }
    }

    override fun onDestroyView() {
        activeAnimators.forEach { it.cancel() }
        activeAnimators.clear()
        super.onDestroyView()
        _binding = null
    }
}