package com.wendellugalds.kingofbozo.ui.game

import android.os.Bundle
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.wendellugalds.kingofbozo.R
import com.wendellugalds.kingofbozo.PlayersApplication
import com.wendellugalds.kingofbozo.databinding.FragmentManagePlayersBinding
import com.wendellugalds.kingofbozo.model.Player
import com.wendellugalds.kingofbozo.ui.AddPlayerBottomSheet
import com.wendellugalds.kingofbozo.ui.PremiumBottomSheet
import com.wendellugalds.kingofbozo.util.PremiumManager
import com.wendellugalds.kingofbozo.util.SystemBarUtil

class ManagePlayersFragment : Fragment() {

    private var _binding: FragmentManagePlayersBinding? = null
    private val binding get() = _binding!!

    private val gameViewModel: GameViewModel by activityViewModels {
        GameViewModelFactory((requireActivity().application as PlayersApplication).repository)
    }

    private lateinit var inGameAdapter: ManagePlayersAdapter
    private lateinit var availableAdapter: ManagePlayersAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentManagePlayersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        configurarCoresDaBarra()

        inGameAdapter = ManagePlayersAdapter(
            onRemove = { player ->
                prepararTransicao()
                tryToRemovePlayer(player)
            }
        )
        availableAdapter = ManagePlayersAdapter(
            onAdd = { player ->
                prepararTransicao()
                tryToAddPlayer(player)
            }
        )

        binding.recyclerInGame.apply {
            adapter = inGameAdapter
            layoutManager = LinearLayoutManager(requireContext())
            // Desabilita animação de mudança para evitar flicker, mas mantém entrada/saída
            itemAnimator?.changeDuration = 0
        }
        binding.recyclerNoJogador.apply {
            adapter = availableAdapter
            layoutManager = LinearLayoutManager(requireContext())
            itemAnimator?.changeDuration = 0
        }

        setupDragAndDrop()

        gameViewModel.gameState.observe(viewLifecycleOwner) { state ->
            val inGamePlayers = state?.playersState?.map { pState ->
                Player(id = pState.playerId, name = pState.playerName, age = 0, imageUri = pState.playerImage)
            } ?: emptyList()
            prepararTransicao()
            inGameAdapter.submitList(inGamePlayers, true)
            binding.totalJOGADORESLISTA.text = inGamePlayers.size.toString()

            updateAvailableList(inGamePlayers)
        }

        gameViewModel.availablePlayers.observe(viewLifecycleOwner) {
            val inGamePlayers = gameViewModel.gameState.value?.playersState?.map { pState ->
                Player(id = pState.playerId, name = pState.playerName, age = 0, imageUri = pState.playerImage)
            } ?: emptyList()
            prepararTransicao()
            updateAvailableList(inGamePlayers)
        }

        binding.buttonBack.setOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnJogarMaisUm.setOnClickListener {
            val totalJogadores = gameViewModel.availablePlayers.value.orEmpty().size
            if (!PremiumManager.isUserPremium(requireContext()) && totalJogadores >= PremiumManager.MAX_FREE_PLAYERS) {
                val premiumSheet = PremiumBottomSheet()
                premiumSheet.show(parentFragmentManager, "PremiumBottomSheet")
            } else {
                val addPlayerBottomSheet = AddPlayerBottomSheet()
                addPlayerBottomSheet.show(parentFragmentManager, "AddPlayerBottomSheet")
            }
        }

        // Ajuste de padding dinâmico para o recycler proporcional ao painel inferior
        binding.jogadoresForaJogo.post {
            if (_binding != null) {
                val height = binding.jogadoresForaJogo.height
                binding.recyclerInGame.setPadding(
                    binding.recyclerInGame.paddingLeft,
                    binding.recyclerInGame.paddingTop,
                    binding.recyclerInGame.paddingRight,
                    height
                )
            }
        }
    }

    private fun prepararTransicao() {
        val transition = AutoTransition().apply {
            duration = 300
        }
        TransitionManager.beginDelayedTransition(binding.root as ViewGroup, transition)
    }

    private fun configurarCoresDaBarra() {
        SystemBarUtil.applySystemBarColors(
            requireActivity().window,
            binding.root,
            statusBarAttr = R.attr.customBackground,
            navBarAttr = R.attr.customBackground
        )
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            binding.actionBar.setPadding(
                binding.actionBar.paddingLeft,
                topInset,
                binding.actionBar.paddingRight,
                binding.actionBar.paddingBottom
            )
            insets
        }
    }

    private fun updateAvailableList(inGamePlayers: List<Player>) {
        val all = gameViewModel.availablePlayers.value ?: emptyList()
        val available = all.filter { p ->
            inGamePlayers.none { inGame ->
                (inGame.id != 0L && inGame.id == p.id) || inGame.name == p.name
            }
        }
        availableAdapter.submitList(available, false)
        binding.totalNoJOGADORESLISTA.text = available.size.toString()
    }

    private fun tryToRemovePlayer(player: Player) {
        if (inGameAdapter.itemCount > 2) {
            gameViewModel.removePlayerFromCurrentGame(player)
        } else {
            Toast.makeText(requireContext(), "O jogo deve ter pelo menos 2 jogadores.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun tryToAddPlayer(player: Player) {
        if (inGameAdapter.itemCount >= GameViewModel.MAX_PLAYERS_PER_GAME) {
            Toast.makeText(requireContext(), getString(R.string.limite_9_jogadores), Toast.LENGTH_SHORT).show()
            return
        }
        gameViewModel.addPlayerToCurrentGame(player)
    }

    private fun setupDragAndDrop() {
        var lastDraggedCenterYInGame = -1f
        val itemTouchHelperInGame = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0) {
            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.alpha = 0.5f
                    lastDraggedCenterYInGame = -1f
                }
            }

            override fun onChildDraw(
                c: android.graphics.Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && isCurrentlyActive) {
                    val viewLocation = IntArray(2)
                    viewHolder.itemView.getLocationOnScreen(viewLocation)
                    lastDraggedCenterYInGame = viewLocation[1] + viewHolder.itemView.height / 2f
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                val droppedCenterY = lastDraggedCenterYInGame
                lastDraggedCenterYInGame = -1f
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.alpha = 1.0f

                if (_binding == null || droppedCenterY < 0f) return

                val location = IntArray(2)
                binding.jogadoresForaJogo.getLocationOnScreen(location)
                val otherListTop = location[1].toFloat()
                val otherListBottom = otherListTop + binding.jogadoresForaJogo.height

                if (droppedCenterY in otherListTop..otherListBottom) {
                    val position = viewHolder.bindingAdapterPosition
                    if (position != RecyclerView.NO_POSITION && position < inGameAdapter.currentList.size) {
                        prepararTransicao()
                        val player = inGameAdapter.currentList[position]
                        tryToRemovePlayer(player)
                    }
                }
            }
        })

        var lastDraggedCenterYAvailable = -1f
        val itemTouchHelperAvailable = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0) {
            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                    viewHolder?.itemView?.alpha = 0.5f
                    lastDraggedCenterYAvailable = -1f
                }
            }

            override fun onChildDraw(
                c: android.graphics.Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && isCurrentlyActive) {
                    val viewLocation = IntArray(2)
                    viewHolder.itemView.getLocationOnScreen(viewLocation)
                    lastDraggedCenterYAvailable = viewLocation[1] + viewHolder.itemView.height / 2f
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                val droppedCenterY = lastDraggedCenterYAvailable
                lastDraggedCenterYAvailable = -1f
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.alpha = 1.0f

                if (_binding == null || droppedCenterY < 0f) return

                val location = IntArray(2)
                binding.recyclerInGame.getLocationOnScreen(location)
                val otherListTop = location[1].toFloat()
                val otherListBottom = otherListTop + binding.recyclerInGame.height

                if (droppedCenterY in otherListTop..otherListBottom) {
                    val position = viewHolder.bindingAdapterPosition
                    if (position != RecyclerView.NO_POSITION && position < availableAdapter.currentList.size) {
                        prepararTransicao()
                        val player = availableAdapter.currentList[position]
                        tryToAddPlayer(player)
                    }
                }
            }
        })

        itemTouchHelperInGame.attachToRecyclerView(binding.recyclerInGame)
        itemTouchHelperAvailable.attachToRecyclerView(binding.recyclerNoJogador)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}