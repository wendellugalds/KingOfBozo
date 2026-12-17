package com.wendellugalds.kingofbozo.ui.game

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.wendellugalds.kingofbozo.data.PlayerRepository
import com.wendellugalds.kingofbozo.model.Category
import com.wendellugalds.kingofbozo.model.CategoryType
import com.wendellugalds.kingofbozo.model.GameState
import com.wendellugalds.kingofbozo.model.GameStatus
import com.wendellugalds.kingofbozo.model.Player
import com.wendellugalds.kingofbozo.model.PlayerState
import com.wendellugalds.kingofbozo.model.SavedGame
import com.wendellugalds.kingofbozo.model.ScoreEntry
import com.wendellugalds.kingofbozo.model.TieBreakerState
import com.wendellugalds.kingofbozo.util.AdManager
import com.wendellugalds.kingofbozo.util.PremiumManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class GameViewModel(private val repository: PlayerRepository) : ViewModel() {

    private val _gameState = MutableLiveData<GameState?>()
    val gameState: LiveData<GameState?> = _gameState

    private val _openedCategory = MutableLiveData<Category?>()
    val openedCategory: LiveData<Category?> = _openedCategory

    val availablePlayers: LiveData<List<Player>> = repository.allPlayers.asLiveData()
    private val _selectedPlayers = MutableLiveData<List<Player>>(emptyList())
    val selectedPlayers: LiveData<List<Player>> = _selectedPlayers

    val sortedPlayerListForSelection = MediatorLiveData<List<Player>>()

    private val _navigateToRanking = MutableLiveData<Boolean>()
    val navigateToRanking: LiveData<Boolean> = _navigateToRanking

    private val _gameSavedSuccessfully = MutableLiveData<Boolean>()
    val gameSavedSuccessfully: LiveData<Boolean> = _gameSavedSuccessfully

    private val _showPremiumLimitEvent = MutableLiveData<Int?>(null)
    val showPremiumLimitEvent: LiveData<Int?> = _showPremiumLimitEvent

    fun resetPremiumLimitEvent() {
        _showPremiumLimitEvent.value = null
    }

    private val _tieBreakerUiState = MutableLiveData<TieBreakerState>(TieBreakerState.Idle)
    val tieBreakerUiState: LiveData<TieBreakerState> = _tieBreakerUiState

    private val _tempTieBreakerValues = MutableLiveData<Map<Long, Int>>(emptyMap())
    val tempTieBreakerValues: LiveData<Map<Long, Int>> = _tempTieBreakerValues

    val allSavedGames: LiveData<List<SavedGame>> = repository.allSavedGames.asLiveData()

    private var isFinishingRound = false
    private var autoAdvanceJob: Job? = null

    init {
        viewModelScope.launch {
            repository.allPlayers.collect { allDbPlayers ->
                _gameState.value?.let { currentState ->
                    val updatedPlayersState = currentState.playersState.map { pState ->
                        val dbPlayer = allDbPlayers.find {
                            if (pState.playerId != 0L) it.id == pState.playerId else it.name == pState.playerName
                        }
                        if (dbPlayer != null && (dbPlayer.name != pState.playerName || dbPlayer.imageUri != pState.playerImage || pState.playerId == 0L)) {
                            pState.copy(
                                playerId = dbPlayer.id,
                                playerName = dbPlayer.name,
                                playerImage = dbPlayer.imageUri
                            )
                        } else {
                            pState
                        }
                    }

                    if (updatedPlayersState != currentState.playersState) {
                        val newState = currentState.copy(playersState = updatedPlayersState)
                        _gameState.value = newState

                        if (newState.status == GameStatus.WAITING_TIE_BREAKER) {
                            val tiedPlayers = updatedPlayersState.filter { it.playerId in (newState.tiedPlayerIds ?: emptyList()) }
                            _tieBreakerUiState.value = TieBreakerState.ShowTiedPlayers(tiedPlayers)
                        }
                    }
                }
            }
        }

        val merger = {
            val allPlayers = availablePlayers.value.orEmpty()
            val currentlySelected = selectedPlayers.value.orEmpty()
            val unselectedPlayers = allPlayers.filter { it !in currentlySelected }
            sortedPlayerListForSelection.value = currentlySelected + unselectedPlayers
        }
        sortedPlayerListForSelection.addSource(availablePlayers) { merger() }
        sortedPlayerListForSelection.addSource(selectedPlayers) { merger() }
    }

    fun loadPlayersForGame(ids: List<Long>): LiveData<List<Player>> {
        return repository.getPlayersByIds(ids).asLiveData()
    }

    fun togglePlayerSelection(player: Player) {
        val currentSelection = _selectedPlayers.value?.toMutableList() ?: mutableListOf()
        if (currentSelection.contains(player)) {
            currentSelection.remove(player)
        } else {
            if (currentSelection.size < MAX_PLAYERS_PER_GAME) {
                currentSelection.add(player)
            }
        }
        _selectedPlayers.value = currentSelection
    }

    fun clearSelection() {
        _selectedPlayers.value = emptyList()
    }

    fun startGame() {
        autoAdvanceJob?.cancel()
        isFinishingRound = false
        AdManager.resetSessionTempAccess()
        _tieBreakerUiState.value = TieBreakerState.Idle
        _tempTieBreakerValues.value = emptyMap()

        val playersToStart = _selectedPlayers.value.orEmpty()
        if (playersToStart.isEmpty()) return
        val initialPlayersState = playersToStart.map { player ->
            val initialScores = CategoryType.values().associateWith { null as ScoreEntry? }.toMutableMap()
            PlayerState(
                playerId = player.id,
                playerName = player.name,
                playerImage = player.imageUri,
                scores = initialScores,
                totalWins = player.wins,
                totalPoints = player.totalPoints
            )
        }
        _gameState.value = GameState(gameId = 0, playersState = initialPlayersState, currentPlayerIndex = 0, currentRound = 1)
        _navigateToRanking.value = false
    }

    // --- GERENCIAMENTO DE JOGADORES NO JOGO ATUAL ---

    fun addPlayerToCurrentGame(player: Player): Boolean {
        val currentState = _gameState.value ?: return false
        if (currentState.playersState.size >= MAX_PLAYERS_PER_GAME) return false

        val alreadyInGame = currentState.playersState.any {
            if (it.playerId != 0L && player.id != 0L) it.playerId == player.id else it.playerName == player.name
        }
        if (alreadyInGame) return false

        val initialScores = CategoryType.values().associateWith { null as ScoreEntry? }.toMutableMap()
        val newPlayerState = PlayerState(
            playerId = player.id,
            playerName = player.name,
            playerImage = player.imageUri,
            scores = initialScores,
            totalWins = player.wins,
            totalPoints = player.totalPoints
        )

        val updatedPlayers = currentState.playersState.toMutableList()
        updatedPlayers.add(newPlayerState)

        _gameState.value = currentState.copy(playersState = updatedPlayers)
        if (currentState.gameId != 0L) {
            saveCurrentGame()
        }
        return true
    }

    fun removePlayerFromCurrentGame(player: Player) {
        val currentState = _gameState.value ?: return
        if (currentState.playersState.size <= 2) return

        val updatedPlayers = currentState.playersState.filter { state ->
            if (state.playerId != 0L && player.id != 0L) {
                state.playerId != player.id
            } else {
                state.playerName != player.name
            }
        }
        if (updatedPlayers.size == currentState.playersState.size) return

        var newCurrentIndex = currentState.currentPlayerIndex
        if (newCurrentIndex >= updatedPlayers.size) {
            newCurrentIndex = 0
        }

        _gameState.value = currentState.copy(
            playersState = updatedPlayers,
            currentPlayerIndex = newCurrentIndex
        )
        if (currentState.gameId != 0L) {
            saveCurrentGame()
        }
    }

    fun setCurrentPlayer(playerIndex: Int) {
        val currentState = _gameState.value ?: return
        if (playerIndex < 0 || playerIndex >= currentState.playersState.size) return
        autoAdvanceJob?.cancel()
        _gameState.value = currentState.copy(currentPlayerIndex = playerIndex)
    }

    fun submitScore(categoryType: CategoryType, score: Int, isScratch: Boolean = false, shouldAutoAdvance: Boolean = true, isClear: Boolean = false) {
        autoAdvanceJob?.cancel()
        if (isFinishingRound) return
        val currentState = _gameState.value ?: return
        val currentPlayerIndex = currentState.currentPlayerIndex
        if (currentPlayerIndex !in currentState.playersState.indices) return

        val isBoca = when (categoryType) {
            CategoryType.FULL -> score == 15
            CategoryType.SEGUIDA -> score == 25
            CategoryType.QUADRADA -> score == 35
            CategoryType.GENERAL -> score == 1000
            else -> false
        }

        val updatedPlayers = currentState.playersState.mapIndexed { index, playerState ->
            if (index == currentPlayerIndex) {
                val newScores = playerState.scores.toMutableMap()
                val oldScore = newScores[categoryType]?.value ?: 0

                if (isClear) {
                    newScores[categoryType] = null
                } else {
                    newScores[categoryType] = ScoreEntry(
                        value = score,
                        isScratch = isScratch,
                        isBoca = isBoca,
                        isScored = true
                    )
                }

                playerState.copy(
                    scores = newScores,
                    totalScore = playerState.totalScore - oldScore + (if (isClear) 0 else score)
                )
            } else {
                playerState
            }
        }

        val newState = currentState.copy(playersState = updatedPlayers)
        _gameState.value = newState

        if (isClear) return

        if (categoryType == CategoryType.GENERAL && score == 1000) {
            finishRound(newState)
        } else if (isRoundOver(newState)) {
            finishRound(newState)
        } else if (shouldAutoAdvance) {
            autoAdvanceJob = viewModelScope.launch {
                delay(500)
                val stateAfterDelay = _gameState.value ?: return@launch
                if (stateAfterDelay.playersState.isEmpty()) return@launch
                if (stateAfterDelay.currentPlayerIndex == currentPlayerIndex) {
                    val nextPlayerIndex = (currentPlayerIndex + 1) % stateAfterDelay.playersState.size
                    _gameState.value = stateAfterDelay.copy(currentPlayerIndex = nextPlayerIndex)
                }
            }
        }
    }

    fun forceFinishRound() {
        _gameState.value?.let { finishRound(it) }
    }

    private fun isRoundOver(state: GameState): Boolean {
        if (state.playersState.isEmpty()) return false
        val hasGeneralBoca = state.playersState.any { player ->
            player.scores.values.any { it?.value == 1000 && it.isBoca }
        }
        if (hasGeneralBoca) return true

        return state.playersState.all { player ->
            player.scores.values.count { it != null && it.isScored } == 10
        }
    }

    private fun normalizeScores(rawScores: Map<*, ScoreEntry?>?): MutableMap<CategoryType, ScoreEntry?> {
        val normalizedMap = CategoryType.values().associateWith { null as ScoreEntry? }.toMutableMap()
        if (rawScores == null) return normalizedMap

        rawScores.forEach { (key, entry) ->
            val categoryType = when (key) {
                is CategoryType -> key
                is String -> try { CategoryType.valueOf(key) } catch (_: Exception) { null }
                else -> null
            }
            if (categoryType != null && entry != null) {
                normalizedMap[categoryType] = entry
            }
        }
        return normalizedMap
    }

    private fun finishRound(state: GameState) {
        if (isFinishingRound || state.playersState.isEmpty()) return

        val maxScore = state.playersState.maxOf { it.totalScore }
        val winners = state.playersState.filter { it.totalScore == maxScore }

        if (winners.size > 1) {
            val updatedState = state.copy(
                status = GameStatus.WAITING_TIE_BREAKER,
                tiedPlayerIds = winners.map { it.playerId }
            )
            _gameState.value = updatedState
            _tieBreakerUiState.value = TieBreakerState.ShowTiedPlayers(winners)
            saveCurrentGame()
            return
        }

        isFinishingRound = true

        viewModelScope.launch {
            val winner = state.playersState.maxByOrNull { it.totalScore }
            val allPlayersInDb = repository.allPlayers.first()

            val updatedPlayersState = state.playersState.map { playerState ->
                val isWinner = if (winner != null) {
                    if (playerState.playerId != 0L && winner.playerId != 0L) {
                        playerState.playerId == winner.playerId
                    } else {
                        playerState.playerName == winner.playerName
                    }
                } else {
                    false
                }
                val newSessionWins = if (isWinner) playerState.sessionWins + 1 else playerState.sessionWins
                val newSessionPoints = playerState.sessionTotalPoints + playerState.totalScore

                val dbPlayer = allPlayersInDb.find {
                    if (playerState.playerId != 0L) it.id == playerState.playerId else it.name == playerState.playerName
                }
                var updatedTotalWins = playerState.totalWins
                var updatedTotalPoints = playerState.totalPoints

                dbPlayer?.let { player ->
                    val roundGenerals = if ((playerState.scores[CategoryType.GENERAL]?.value ?: 0) > 0 && playerState.scores[CategoryType.GENERAL]?.isScratch == false) 1 else 0
                    val roundMouthPlays = playerState.scores.values.count { entry -> entry?.isBoca == true }
                    val roundRisks = playerState.scores.values.count { entry -> entry?.isScratch == true }

                    val updatedDbPlayer = player.copy(
                        totalPoints = player.totalPoints + playerState.totalScore,
                        totalRounds = player.totalRounds + 1,
                        wins = player.wins + (if (isWinner) 1 else 0),
                        generals = player.generals + roundGenerals,
                        mouthPlays = player.mouthPlays + roundMouthPlays,
                        risksTaken = player.risksTaken + roundRisks
                    )

                    updatedTotalWins = updatedDbPlayer.wins
                    updatedTotalPoints = updatedDbPlayer.totalPoints
                    repository.update(updatedDbPlayer)
                }

                playerState.copy(
                    sessionWins = newSessionWins,
                    sessionTotalPoints = newSessionPoints,
                    totalWins = updatedTotalWins,
                    totalPoints = updatedTotalPoints
                )
            }

            _gameState.value = state.copy(
                playersState = updatedPlayersState,
                status = GameStatus.FINISHED
            )
            _navigateToRanking.value = true

            saveCurrentGame()
        }
    }

    fun startNextRound() {
        autoAdvanceJob?.cancel()
        isFinishingRound = false
        val currentState = _gameState.value ?: return
        _gameState.value = prepareNextRound(currentState)
        _navigateToRanking.value = false
        saveCurrentGame()
    }

    private fun prepareNextRound(state: GameState): GameState {
        val nextRound = state.currentRound + 1
        val sortedPlayers = state.playersState.sortedByDescending { it.totalScore }

        val newPlayersState = sortedPlayers.map { player ->
            PlayerState(
                playerId = player.playerId,
                playerName = player.playerName,
                playerImage = player.playerImage,
                scores = CategoryType.values().associateWith { null as ScoreEntry? }.toMutableMap(),
                totalScore = 0,
                sessionWins = player.sessionWins,
                sessionTotalPoints = player.sessionTotalPoints,
                totalWins = player.totalWins,
                totalPoints = player.totalPoints
            )
        }
        return GameState(
            gameId = state.gameId,
            playersState = newPlayersState,
            currentPlayerIndex = 0,
            currentRound = nextRound,
            startTimeMillis = System.currentTimeMillis(),
            accumulatedTimeMillis = state.accumulatedTimeMillis + (System.currentTimeMillis() - state.startTimeMillis),
            status = GameStatus.ONGOING,
            tiedPlayerIds = null
        )
    }

    suspend fun getSavedGamesCount(): Int {
        return repository.getSavedGamesCount()
    }

    fun saveCurrentGame(context: Context? = null, notifySuccess: Boolean = false) {
        val state = _gameState.value ?: return

        if (state.gameId == 0L && context != null) {
            viewModelScope.launch {
                val savedCount = repository.getSavedGamesCount()
                if (!PremiumManager.podeSalvarNovoJogo(context, savedCount)) {
                    _showPremiumLimitEvent.value = 1
                } else {
                    executeSaveGame(state, notifySuccess)
                }
            }
            return
        }

        executeSaveGame(state, notifySuccess)
    }

    private fun executeSaveGame(state: GameState, notifySuccess: Boolean) {
        viewModelScope.launch {
            val gson = Gson()
            val playerStatesJson = gson.toJson(state.playersState)
            val savedGame = SavedGame(
                id = state.gameId,
                currentRound = state.currentRound,
                playerStatesJson = playerStatesJson,
                accumulatedTimeMillis = getCurrentAccumulatedTime(),
                currentPlayerIndex = state.currentPlayerIndex,
                status = state.status,
                tiedPlayerIdsJson = gson.toJson(state.tiedPlayerIds)
            )
            val newId = repository.saveGame(savedGame)
            if (state.gameId == 0L) {
                _gameState.value = _gameState.value?.copy(gameId = newId)
            }
            if (notifySuccess) {
                _gameSavedSuccessfully.value = true
            }
        }
    }

    fun discardUnsavedChanges() {
        autoAdvanceJob?.cancel()
        val state = _gameState.value ?: return
        if (state.gameId != 0L) {
            viewModelScope.launch {
                val allGames = repository.allSavedGames.first()
                val dbGame = allGames.find { it.id == state.gameId }
                if (dbGame != null) {
                    loadGame(dbGame)
                } else {
                    _gameState.value = null
                }
            }
        } else {
            _gameState.value = null
        }
    }

    fun deleteSavedGame(savedGame: SavedGame) {
        viewModelScope.launch {
            repository.deleteSavedGame(savedGame)
        }
    }

    fun deleteAllSavedGames() {
        viewModelScope.launch {
            repository.deleteAllSavedGames()
        }
    }

    fun loadGame(savedGame: SavedGame) {
        autoAdvanceJob?.cancel()
        isFinishingRound = false
        _tieBreakerUiState.value = TieBreakerState.Idle
        _tempTieBreakerValues.value = emptyMap()

        viewModelScope.launch {
            val gson = Gson()
            val listType = object : TypeToken<List<PlayerState>>() {}.type
            val playerStates: List<PlayerState> = gson.fromJson(savedGame.playerStatesJson, listType)

            val allPlayers = repository.allPlayers.first()
            val syncedPlayerStates = playerStates.map { pState ->
                val dbPlayer = allPlayers.find {
                    if (pState.playerId != 0L) it.id == pState.playerId else it.name == pState.playerName
                }
                val playerId = dbPlayer?.id ?: pState.playerId
                val playerName = dbPlayer?.name ?: pState.playerName
                val playerImage = dbPlayer?.imageUri ?: pState.playerImage
                val normalizedScores = normalizeScores(pState.scores)

                pState.copy(
                    playerId = playerId,
                    playerName = playerName,
                    playerImage = playerImage,
                    scores = normalizedScores
                )
            }

            val tiedPlayerIds: List<Long>? = gson.fromJson(savedGame.tiedPlayerIdsJson, object : TypeToken<List<Long>>() {}.type)
            val safePlayerIndex = savedGame.currentPlayerIndex.coerceIn(0, (syncedPlayerStates.size - 1).coerceAtLeast(0))

            val state = GameState(
                gameId = savedGame.id,
                playersState = syncedPlayerStates,
                currentPlayerIndex = safePlayerIndex,
                currentRound = savedGame.currentRound,
                startTimeMillis = System.currentTimeMillis(),
                accumulatedTimeMillis = savedGame.accumulatedTimeMillis,
                status = savedGame.status,
                tiedPlayerIds = tiedPlayerIds
            )
            _gameState.value = state

            if (savedGame.status == GameStatus.WAITING_TIE_BREAKER) {
                val tiedPlayers = syncedPlayerStates.filter { it.playerId in (tiedPlayerIds ?: emptyList()) }
                _tieBreakerUiState.value = TieBreakerState.ShowTiedPlayers(tiedPlayers)
                _navigateToRanking.value = false
            } else if (savedGame.status == GameStatus.FINISHED || isRoundOver(state)) {
                _navigateToRanking.value = true
            } else {
                _navigateToRanking.value = false
            }
        }
    }

    fun onRankingNavigated() {
        _navigateToRanking.value = false
    }

    // --- LOGICA DE DESEMPATE ---

    fun onPlayerSelectedForTieBreak(player: PlayerState) {
        _tieBreakerUiState.value = TieBreakerState.ShowScoreInput(player)
    }

    fun setTieBreakerValue(player: PlayerState, dieValue: Int) {
        val currentValues = _tempTieBreakerValues.value.orEmpty().toMutableMap()
        currentValues[player.playerId] = dieValue
        _tempTieBreakerValues.value = currentValues

        val currentState = _gameState.value ?: return
        val tiedPlayers = currentState.playersState.filter { it.playerId in (currentState.tiedPlayerIds ?: emptyList()) }
        _tieBreakerUiState.value = TieBreakerState.ShowTiedPlayers(tiedPlayers)
    }

    fun clearTieBreakerValue(player: PlayerState) {
        val currentValues = _tempTieBreakerValues.value.orEmpty().toMutableMap()
        currentValues.remove(player.playerId)
        _tempTieBreakerValues.value = currentValues

        val currentState = _gameState.value ?: return
        val tiedPlayers = currentState.playersState.filter { it.playerId in (currentState.tiedPlayerIds ?: emptyList()) }
        _tieBreakerUiState.value = TieBreakerState.ShowTiedPlayers(tiedPlayers)
    }

    fun resolveTie() {
        val currentState = _gameState.value ?: return
        val extraValues = _tempTieBreakerValues.value.orEmpty()

        val updatedPlayers = currentState.playersState.map { p ->
            val extra = extraValues[p.playerId] ?: 0
            if (extra > 0) {
                p.copy(totalScore = p.totalScore + extra)
            } else p
        }

        val newState = currentState.copy(
            playersState = updatedPlayers,
            status = GameStatus.ONGOING,
            tiedPlayerIds = null
        )

        _gameState.value = newState
        _tieBreakerUiState.value = TieBreakerState.Idle
        _tempTieBreakerValues.value = emptyMap()

        finishRound(newState)
    }

    fun dismissTieBreaker() {
        if (_gameState.value?.status == GameStatus.WAITING_TIE_BREAKER) {
            _tieBreakerUiState.value = TieBreakerState.ConfirmExit
        } else {
            _tieBreakerUiState.value = TieBreakerState.Idle
        }
    }

    fun cancelExitConfirm() {
        val currentState = _gameState.value ?: return
        if (currentState.status == GameStatus.WAITING_TIE_BREAKER) {
            val tiedPlayers = currentState.playersState.filter { it.playerId in (currentState.tiedPlayerIds ?: emptyList()) }
            _tieBreakerUiState.value = TieBreakerState.ShowTiedPlayers(tiedPlayers)
        } else {
            _tieBreakerUiState.value = TieBreakerState.Idle
        }
    }

    fun resetSaveStatus() {
        _gameSavedSuccessfully.value = false
    }

    fun getCurrentAccumulatedTime(): Long {
        val state = _gameState.value ?: return 0
        return state.accumulatedTimeMillis + (System.currentTimeMillis() - state.startTimeMillis)
    }

    companion object {
        const val MAX_PLAYERS_PER_GAME = 9
    }
}
