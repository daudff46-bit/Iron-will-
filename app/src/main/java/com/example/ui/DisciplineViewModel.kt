package com.example.ui

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ConnectionStatus
import com.example.ai.ELEVENLABS_STARTER_VOICES
import com.example.ai.ElevenLabsClient
import com.example.ai.ElevenLabsConfigSnapshot
import com.example.ai.ElevenLabsErrorKind
import com.example.ai.ElevenLabsSynthesisResult
import com.example.ai.ElevenLabsVoiceOption
import com.example.ai.ElevenLabsVoicesResult
import com.example.ai.GeminiChatClient
import com.example.ai.GeminiConfigSnapshot
import com.example.ai.GeminiKeyTestResult
import com.example.ai.GeminiModelDiscoveryResult
import com.example.ai.GeminiModelOption
import com.example.ai.GeminiModelUnavailableException
import com.example.ai.NormalizedTurn
import com.example.ai.UserAiConfigStore
import com.example.ai.VoiceSessionController
import com.example.data.ActivityLogEntity
import com.example.data.ChatMessageEntity
import com.example.data.ChatSessionEntity
import com.example.data.DayHistoryEntity
import com.example.data.DisciplineDatabase
import com.example.data.DisciplineRepository
import com.example.data.FinishDayOutcome
import com.example.data.FinishDayResult
import com.example.data.HabitEntity
import com.example.data.HabitTemplate
import com.example.data.LevelProgressInfo
import com.example.data.LevelSystem
import com.example.data.RankProgressInfo
import com.example.data.RankSystem
import com.example.data.RankTransitionEvent
import com.example.data.RewardEntity
import com.example.data.RewardImageStorage
import com.example.data.XpDeltaNotice
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "DisciplineViewModel"

@Immutable
data class HistoryDayWithLogs(
  val day: DayHistoryEntity,
  val activities: List<ActivityLogEntity>,
)

@Immutable
data class DisciplineDashboardData(
  val todayScore: Int,
  val positiveHabitRows: List<List<HabitEntity>>,
  val negativeHabitRows: List<List<HabitEntity>>,
  val allHabits: List<HabitEntity>,
  val todayLogs: List<ActivityLogEntity>,
  val historyEntries: List<HistoryDayWithLogs>,
  val currentStreak: Int,
  val totalBonusXp: Int,
  val nextMilestoneDays: Int,
  val nextMilestoneXp: Int,
  val remainingPenaltyDays: Int,
  val projectedPenaltyDays: Int,
  val latestFinishResult: FinishDayResult?,
  val levelInfo: LevelProgressInfo = LevelSystem.progressForXp(0),
  val rankInfo: RankProgressInfo = RankSystem.progressForXp(levelInfo.totalXp),
  val rewards: List<RewardEntity> = emptyList(),
  val isTodayCompleted: Boolean = false,
  val hasCompletedOnboarding: Boolean = true,
  val totalDaysCompleted: Int = 0,
  val mustDoHabits: List<HabitEntity> = emptyList(),
  val dontDoHabits: List<HabitEntity> = emptyList(),
  val completedTodayHabitIds: Set<Long> = emptySet(),
  val activeDateKey: String = "",
) {
  val isPenaltyLocked: Boolean
    get() = remainingPenaltyDays > 0

  val unlockedRewardsCount: Int
    get() = rewards.count { it.isUnlocked }

  val totalRewardsCount: Int
    get() = rewards.size
}

sealed interface DisciplineUiState {
  data object Loading : DisciplineUiState

  data class Ready(val data: DisciplineDashboardData) : DisciplineUiState
}

@Immutable
enum class AiAssistantTab {
  CHAT,
  VOICE,
}

@Immutable
sealed interface ChatTurnStatus {
  data object Idle : ChatTurnStatus

  data object Loading : ChatTurnStatus

  data class Streaming(val partialText: String) : ChatTurnStatus

  data class Error(
    val message: String,
    val failedPrompt: String,
    val sessionId: Long?,
    val isKeyIssue: Boolean = false,
    val suggestedModelId: String? = null,
  ) : ChatTurnStatus
}

@Immutable
sealed interface GeminiKeyTestUiState {
  data object Idle : GeminiKeyTestUiState

  data object Testing : GeminiKeyTestUiState

  data class Success(
    val verifiedModel: String,
    val availableModels: List<String>,
    val availableModelOptions: List<GeminiModelOption> = emptyList(),
    val unavailableModelNotice: String? = null,
    val testedKey: String = "",
  ) : GeminiKeyTestUiState

  data class Error(
    val message: String,
    val isPermissionIssue: Boolean = false,
  ) : GeminiKeyTestUiState
}

@Immutable
sealed interface ElevenLabsTestUiState {
  data object Idle : ElevenLabsTestUiState

  data object Testing : ElevenLabsTestUiState

  data class Success(
    val message: String,
    val testedKey: String = "",
    val testedVoiceId: String = "",
    val verifiedForTts: Boolean = false,
  ) : ElevenLabsTestUiState

  data class Error(
    val message: String,
    val isPermissionIssue: Boolean = false,
  ) : ElevenLabsTestUiState
}

@Immutable
data class VoiceTurnItem(
  val id: Long,
  val role: String,
  val text: String,
  val timestamp: Long = System.currentTimeMillis(),
)

@Immutable
sealed interface VoiceTurnStatus {
  data object Idle : VoiceTurnStatus

  data object Thinking : VoiceTurnStatus

  data class Streaming(val partialText: String) : VoiceTurnStatus

  data class Error(
    val message: String,
    val isGeminiKeyIssue: Boolean = false,
    val isElevenLabsIssue: Boolean = false,
  ) : VoiceTurnStatus
}

@Immutable
sealed interface VoiceRetryAction {
  data object RetryListening : VoiceRetryAction

  data class RetryGeminiTurn(
    val transcript: String,
    val userTurnAlreadyAdded: Boolean,
  ) : VoiceRetryAction

  data class RetryTtsTurn(val turn: VoiceTurnItem) : VoiceRetryAction
}

@Immutable
data class VoiceSpeakRequest(
  val turnId: Long,
  val text: String,
  val apiKey: String,
  val voiceId: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DisciplineViewModel internal constructor(
  application: Application,
  private val geminiClient: GeminiChatClient,
  private val elevenLabsClient: ElevenLabsClient,
) : AndroidViewModel(application) {
  constructor(application: Application) : this(
    application = application,
    geminiClient = GeminiChatClient(),
    elevenLabsClient = ElevenLabsClient(),
  )

  private val repository: DisciplineRepository =
    DisciplineRepository(DisciplineDatabase.getInstance(application))
  private val configStore = UserAiConfigStore(application)

  // --- Core IronWill Dashboard State ---
  private val currentDateKey =
    MutableStateFlow(DisciplineRepository.formatDateKey(System.currentTimeMillis()))
  private val latestFinishResult = MutableStateFlow<FinishDayResult?>(null)
  private val _rankTransitionEvent = MutableStateFlow<RankTransitionEvent?>(null)
  val rankTransitionEvent: StateFlow<RankTransitionEvent?> = _rankTransitionEvent.asStateFlow()
  private val _latestXpDelta = MutableStateFlow<XpDeltaNotice?>(null)
  val latestXpDelta: StateFlow<XpDeltaNotice?> = _latestXpDelta.asStateFlow()
  private var nextRankEventId = 1L
  private var xpDeltaClearJob: Job? = null
  private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
  val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

  private data class CombinedLogsAndHistory(
    val habits: List<HabitEntity>,
    val todayLogs: List<ActivityLogEntity>,
    val pastLogs: List<ActivityLogEntity>,
    val history: List<DayHistoryEntity>,
    val rewards: List<RewardEntity>,
  )

  private val logsAndHistoryFlow =
    combine(
      repository.habits,
      repository.todayLogs,
      repository.pastLogs,
      repository.allHistory,
      repository.rewards,
    ) { habits, logs, pastLogs, history, rewards ->
      CombinedLogsAndHistory(
        habits = habits,
        todayLogs = logs,
        pastLogs = pastLogs,
        history = history,
        rewards = rewards,
      )
    }

  val uiState: StateFlow<DisciplineUiState> =
    combine(
        logsAndHistoryFlow,
        repository.status,
        latestFinishResult,
        currentDateKey,
      ) { base, status, finishResult, activeTodayKey ->
        val score = base.todayLogs.sumOf { it.points }
        val logsByDayId = base.pastLogs.groupBy { it.historyDayId }
        val historyWithLogs =
          base.history.map { day ->
            HistoryDayWithLogs(
              day = day,
              activities = logsByDayId[day.id].orEmpty(),
            )
          }
        val (targetDays, rewardXp) =
          DisciplineRepository.nextWeeklyMilestone(status.currentStreak)
        val levelInfo = LevelSystem.progressForXp(status.totalXp)
        val rankInfo = RankSystem.progressForXp(status.totalXp)
        val isTodayCompleted =
          status.lastEvaluatedDateKey == activeTodayKey ||
            base.history.any { day ->
              val key =
                day.dateKey.ifEmpty { DisciplineRepository.formatDateKey(day.completedAt) }
              key == activeTodayKey
            }

        val mustDo = base.habits.filter { it.points >= 0 }
        val dontDo = base.habits.filter { it.points < 0 }
        val completedIds =
          base.habits
            .asSequence()
            .filter { it.lastCompletedDateKey == activeTodayKey }
            .map { it.id }
            .toSet()

        DisciplineUiState.Ready(
          DisciplineDashboardData(
            todayScore = score,
            positiveHabitRows = mustDo.chunked(2),
            negativeHabitRows = dontDo.chunked(2),
            allHabits = base.habits,
            todayLogs = base.todayLogs,
            historyEntries = historyWithLogs,
            currentStreak = status.currentStreak,
            totalBonusXp = status.totalBonusXp,
            nextMilestoneDays = targetDays,
            nextMilestoneXp = rewardXp,
            remainingPenaltyDays = status.remainingPenaltyDays,
            projectedPenaltyDays = DisciplineRepository.calculatePenaltyDays(score),
            latestFinishResult = finishResult,
            levelInfo = levelInfo,
            rankInfo = rankInfo,
            rewards = base.rewards,
            isTodayCompleted = isTodayCompleted,
            hasCompletedOnboarding = status.hasCompletedOnboarding,
            totalDaysCompleted = status.totalDaysCompleted,
            mustDoHabits = mustDo,
            dontDoHabits = dontDo,
            completedTodayHabitIds = completedIds,
            activeDateKey = activeTodayKey,
          )
        )
      }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DisciplineUiState.Loading,
      )

  // --- Startup Intro & Assistant Navigation ---
  private val _showStartupIntro = MutableStateFlow(true)
  val showStartupIntro: StateFlow<Boolean> = _showStartupIntro.asStateFlow()

  val aiServiceEnabled: StateFlow<Boolean> = configStore.aiServiceEnabled

  private val _assistantTab = MutableStateFlow(AiAssistantTab.CHAT)
  val assistantTab: StateFlow<AiAssistantTab> = _assistantTab.asStateFlow()

  // --- Chat Mode State (100% isolated from Voice Mode) ---
  val geminiConfig: StateFlow<GeminiConfigSnapshot> = configStore.geminiConfig

  private val _geminiKeyTestState =
    MutableStateFlow<GeminiKeyTestUiState>(GeminiKeyTestUiState.Idle)
  val geminiKeyTestState: StateFlow<GeminiKeyTestUiState> = _geminiKeyTestState.asStateFlow()

  private val _geminiModelNotice = MutableStateFlow<String?>(null)
  val geminiModelNotice: StateFlow<String?> = _geminiModelNotice.asStateFlow()

  private val _isRefreshingModels = MutableStateFlow(false)
  val isRefreshingModels: StateFlow<Boolean> = _isRefreshingModels.asStateFlow()

  private val _activeSessionId = MutableStateFlow<Long?>(null)
  val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

  private val _chatTurnStatus = MutableStateFlow<ChatTurnStatus>(ChatTurnStatus.Idle)
  val chatTurnStatus: StateFlow<ChatTurnStatus> = _chatTurnStatus.asStateFlow()

  val chatSessions: StateFlow<List<ChatSessionEntity>> =
    repository.chatSessions
      .flowOn(Dispatchers.IO)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
      )

  val chatMessages: StateFlow<List<ChatMessageEntity>> =
    _activeSessionId
      .flatMapLatest { sessionId ->
        if (sessionId == null) flowOf(emptyList())
        else repository.observeMessagesForSession(sessionId)
      }
      .flowOn(Dispatchers.IO)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
      )

  // --- Voice Assistant Mode State (100% isolated from Chat Mode) ---
  val elevenLabsConfig: StateFlow<ElevenLabsConfigSnapshot> = configStore.elevenLabsConfig

  private val _elevenLabsTestState =
    MutableStateFlow<ElevenLabsTestUiState>(ElevenLabsTestUiState.Idle)
  val elevenLabsTestState: StateFlow<ElevenLabsTestUiState> = _elevenLabsTestState.asStateFlow()

  private val _voiceChoices = MutableStateFlow(ELEVENLABS_STARTER_VOICES)
  val voiceChoices: StateFlow<List<ElevenLabsVoiceOption>> = _voiceChoices.asStateFlow()

  private val _hasLoadedAccountVoices = MutableStateFlow(false)
  val hasLoadedAccountVoices: StateFlow<Boolean> = _hasLoadedAccountVoices.asStateFlow()

  private val _isFetchingVoices = MutableStateFlow(false)
  val isFetchingVoices: StateFlow<Boolean> = _isFetchingVoices.asStateFlow()

  private val _voiceTurns = MutableStateFlow<List<VoiceTurnItem>>(emptyList())
  val voiceTurns: StateFlow<List<VoiceTurnItem>> = _voiceTurns.asStateFlow()

  private val _voiceTurnStatus = MutableStateFlow<VoiceTurnStatus>(VoiceTurnStatus.Idle)
  val voiceTurnStatus: StateFlow<VoiceTurnStatus> = _voiceTurnStatus.asStateFlow()

  private val _autoListenNextTurn = MutableStateFlow(false)
  val autoListenNextTurn: StateFlow<Boolean> = _autoListenNextTurn.asStateFlow()

  private val _lastVoiceRetryAction = MutableStateFlow<VoiceRetryAction?>(null)
  val lastVoiceRetryAction: StateFlow<VoiceRetryAction?> = _lastVoiceRetryAction.asStateFlow()

  private val _voiceSpeakRequests = MutableSharedFlow<VoiceSpeakRequest>(extraBufferCapacity = 4)
  val voiceSpeakRequests: SharedFlow<VoiceSpeakRequest> = _voiceSpeakRequests.asSharedFlow()

  private var activeChatJob: Job? = null
  private var activeVoiceJob: Job? = null
  private var voiceTranscribeJob: Job? = null
  private var geminiTestJob: Job? = null
  private var refreshModelsJob: Job? = null
  private var fetchVoicesJob: Job? = null
  private var previewVoiceJob: Job? = null
  private var hasInitializedActiveSession = false
  private var nextVoiceTurnId = 1L
  private val isFinishingDay = AtomicBoolean(false)

  init {
    refreshStreakStatus()
    viewModelScope.launch(Dispatchers.IO) {
      configStore.warmup()
      VoiceSessionController.cleanupOrphanedAudioCache(getApplication<Application>().cacheDir)
      val snap = configStore.geminiConfig.value
      if (snap.hasKey && snap.discoveredModelOptions.isEmpty()) {
        refreshGeminiModels()
      }
    }
    viewModelScope.launch {
      repository.chatSessions.flowOn(Dispatchers.IO).collect { sessions ->
        if (!hasInitializedActiveSession) {
          hasInitializedActiveSession = true
          if (sessions.isNotEmpty()) {
            _activeSessionId.value = sessions.first().id
          }
        } else {
          val currentId = _activeSessionId.value
          if (currentId != null && sessions.none { it.id == currentId }) {
            _activeSessionId.value = sessions.firstOrNull()?.id
          }
        }
      }
    }
  }

  // --- Core IronWill Methods ---
  fun refreshStreakStatus() {
    currentDateKey.value = DisciplineRepository.formatDateKey(System.currentTimeMillis())
    viewModelScope.launch(Dispatchers.IO) { repository.ensureInitializedAndCheckMissedDays() }
  }

  fun completeOnboarding(selectedTemplates: List<HabitTemplate> = emptyList()) {
    viewModelScope.launch(Dispatchers.IO) { repository.completeOnboarding(selectedTemplates) }
  }

  fun replayOnboarding() {
    viewModelScope.launch(Dispatchers.IO) { repository.setOnboardingCompleted(false) }
  }

  fun addHabitTemplates(templates: List<HabitTemplate>) {
    viewModelScope.launch(Dispatchers.IO) {
      repository.addHabitTemplates(templates)
      _snackbarMessages.tryEmit("Added ${templates.size} habit template(s) to Home.")
    }
  }

  fun logHabit(habit: HabitEntity) {
    val now = System.currentTimeMillis()
    val todayKey = DisciplineRepository.formatDateKey(now)
    if (currentDateKey.value != todayKey) {
      currentDateKey.value = todayKey
    }
    if (habit.lastCompletedDateKey == todayKey) return
    viewModelScope.launch(Dispatchers.IO) {
      val prevXp = repository.getCurrentTotalXpOnce()
      val unlocked = repository.logActivity(habit, nowMillis = now)
      evaluateRankDeltaAfterMutation(prevXp)
      if (unlocked.isNotEmpty()) {
        val names = unlocked.joinToString(", ") { it.title }
        _snackbarMessages.tryEmit("Reward unlocked: $names!")
      }
    }
  }

  fun undoActivityLog(logId: Long) {
    viewModelScope.launch(Dispatchers.IO) {
      val prevXp = repository.getCurrentTotalXpOnce()
      repository.undoActivityLog(logId)
      evaluateRankDeltaAfterMutation(prevXp)
    }
  }

  fun addCustomHabit(title: String, pointsMagnitude: Int, isPositive: Boolean) {
    val clampedMagnitude = pointsMagnitude.coerceIn(1, LevelSystem.MAX_ENTRY_XP)
    val signedPoints = if (isPositive) clampedMagnitude else -clampedMagnitude
    viewModelScope.launch(Dispatchers.IO) {
      repository.addHabit(title = title, points = signedPoints)
    }
  }

  fun updateHabit(habit: HabitEntity, title: String, pointsMagnitude: Int, isPositive: Boolean) {
    val clampedMagnitude = pointsMagnitude.coerceIn(1, LevelSystem.MAX_ENTRY_XP)
    val signedPoints = if (isPositive) clampedMagnitude else -clampedMagnitude
    viewModelScope.launch(Dispatchers.IO) {
      repository.updateHabit(habit = habit, newTitle = title, newPoints = signedPoints)
    }
  }

  fun deleteHabit(habitId: Long) {
    viewModelScope.launch(Dispatchers.IO) { repository.deleteHabit(habitId) }
  }

  fun finishDay() {
    if (!isFinishingDay.compareAndSet(false, true)) return
    currentDateKey.value = DisciplineRepository.formatDateKey(System.currentTimeMillis())
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val prevXp = repository.getCurrentTotalXpOnce()
        when (val outcome = repository.finishDay()) {
          is FinishDayOutcome.Completed -> {
            latestFinishResult.value = outcome.result
            evaluateRankDeltaAfterMutation(prevXp)
            if (outcome.newlyUnlockedRewards.isNotEmpty()) {
              val names = outcome.newlyUnlockedRewards.joinToString(", ") { it.title }
              _snackbarMessages.tryEmit("Reward unlocked: $names!")
            }
          }
          is FinishDayOutcome.AlreadyCompletedToday -> {
            _snackbarMessages.tryEmit(
              "Today (${outcome.dateKey}) is already finished. Come back tomorrow!"
            )
          }
        }
      } finally {
        isFinishingDay.set(false)
      }
    }
  }

  fun addPastActivity(
    dateMillis: Long,
    dateKey: String,
    title: String,
    pointsMagnitude: Int,
    isPositive: Boolean,
    targetHistoryDayId: Long? = null,
  ) {
    val clampedMagnitude = pointsMagnitude.coerceIn(1, LevelSystem.MAX_ENTRY_XP)
    val signedPoints = if (isPositive) clampedMagnitude else -clampedMagnitude
    viewModelScope.launch(Dispatchers.IO) {
      val prevXp = repository.getCurrentTotalXpOnce()
      val unlocked =
        repository.addPastActivity(
          dateMillis = dateMillis,
          dateKey = dateKey,
          title = title,
          points = signedPoints,
          targetHistoryDayId = targetHistoryDayId,
        )
      evaluateRankDeltaAfterMutation(prevXp)
      if (unlocked.isNotEmpty()) {
        val names = unlocked.joinToString(", ") { it.title }
        _snackbarMessages.tryEmit("Reward unlocked: $names!")
      }
    }
  }

  fun updatePastActivity(
    log: ActivityLogEntity,
    title: String,
    pointsMagnitude: Int,
    isPositive: Boolean,
  ) {
    val clampedMagnitude = pointsMagnitude.coerceIn(1, LevelSystem.MAX_ENTRY_XP)
    val signedPoints = if (isPositive) clampedMagnitude else -clampedMagnitude
    viewModelScope.launch(Dispatchers.IO) {
      val prevXp = repository.getCurrentTotalXpOnce()
      val unlocked =
        repository.updatePastActivity(
          log = log,
          newTitle = title,
          newPoints = signedPoints,
        )
      evaluateRankDeltaAfterMutation(prevXp)
      if (unlocked.isNotEmpty()) {
        val names = unlocked.joinToString(", ") { it.title }
        _snackbarMessages.tryEmit("Reward unlocked: $names!")
      }
    }
  }

  fun deletePastActivity(log: ActivityLogEntity) {
    viewModelScope.launch(Dispatchers.IO) {
      val prevXp = repository.getCurrentTotalXpOnce()
      repository.deletePastActivity(log)
      evaluateRankDeltaAfterMutation(prevXp)
    }
  }

  private suspend fun evaluateRankDeltaAfterMutation(previousTotalXp: Int) {
    val newTotalXp = repository.getCurrentTotalXpOnce()
    val delta = newTotalXp - previousTotalXp
    val prevRank = RankSystem.progressForXp(previousTotalXp)
    val nextRank = RankSystem.progressForXp(newTotalXp)
    if (delta != 0) {
      val noticeId = nextRankEventId++
      _latestXpDelta.value =
        XpDeltaNotice(
          id = noticeId,
          deltaXp = delta,
          newTotalXp = newTotalXp,
          rankTitle = nextRank.fullRankTitle,
        )
      xpDeltaClearJob?.cancel()
      xpDeltaClearJob =
        viewModelScope.launch {
          kotlinx.coroutines.delay(2_800L)
          if (_latestXpDelta.value?.id == noticeId) {
            _latestXpDelta.value = null
          }
        }
    }
    if (nextRank.globalRankIndex > prevRank.globalRankIndex) {
      _rankTransitionEvent.value =
        RankTransitionEvent.RankUp(
          id = nextRankEventId++,
          previousRank = prevRank,
          newRank = nextRank,
          xpDelta = delta,
        )
    } else if (nextRank.globalRankIndex < prevRank.globalRankIndex) {
      _rankTransitionEvent.value =
        RankTransitionEvent.RankDown(
          id = nextRankEventId++,
          previousRank = prevRank,
          newRank = nextRank,
          xpDelta = delta,
        )
    }
  }

  fun dismissRankTransitionEvent() {
    _rankTransitionEvent.value = null
  }

  fun addCustomReward(
    title: String,
    description: String,
    requiredLevel: Int,
    category: String = "General",
    customImageUri: Uri? = null,
  ) {
    viewModelScope.launch(Dispatchers.IO) {
      val savedImagePath =
        if (customImageUri != null) {
          RewardImageStorage.savePickedImageToInternalStorage(
            context = getApplication(),
            sourceUri = customImageUri,
            keyHint = "custom",
          )
        } else {
          null
        }
      val unlocked =
        repository.addCustomReward(
          title = title,
          description = description,
          requiredLevel = requiredLevel,
          category = category,
          customImagePath = savedImagePath,
        )
      if (unlocked.isNotEmpty()) {
        _snackbarMessages.tryEmit("Custom reward already unlocked!")
      }
    }
  }

  fun updateReward(
    reward: RewardEntity,
    title: String,
    description: String,
    requiredLevel: Int,
    category: String = reward.category,
    customImageUri: Uri? = null,
  ) {
    viewModelScope.launch(Dispatchers.IO) {
      if (reward.hasBeenEdited) {
        _snackbarMessages.tryEmit("This reward can only be edited once.")
        return@launch
      }
      val savedImagePath =
        if (customImageUri != null && reward.customImagePath.isNullOrBlank()) {
          RewardImageStorage.savePickedImageToInternalStorage(
            context = getApplication(),
            sourceUri = customImageUri,
            keyHint = "reward_${reward.id}",
          )
        } else {
          null
        }
      val updated =
        repository.updateReward(
          reward = reward,
          newTitle = title,
          newDescription = description,
          newRequiredLevel = requiredLevel,
          newCategory = category,
          newCustomImagePath = savedImagePath,
        )
      if (!updated) {
        _snackbarMessages.tryEmit("This reward can only be edited once.")
      }
    }
  }

  fun uploadRewardCustomImageOnce(rewardId: Long, uri: Uri) {
    viewModelScope.launch(Dispatchers.IO) {
      val savedPath =
        RewardImageStorage.savePickedImageToInternalStorage(
          context = getApplication(),
          sourceUri = uri,
          keyHint = "reward_$rewardId",
        )
      if (savedPath == null) {
        _snackbarMessages.tryEmit("Could not read selected image.")
        return@launch
      }
      val saved = repository.setRewardCustomImageOnce(rewardId = rewardId, imagePath = savedPath)
      if (saved) {
        _snackbarMessages.tryEmit("Custom reward image saved!")
      } else {
        _snackbarMessages.tryEmit("Custom image can only be uploaded once per reward.")
      }
    }
  }

  fun toggleRewardCompletion(rewardId: Long, isCompleted: Boolean) {
    viewModelScope.launch(Dispatchers.IO) {
      repository.toggleRewardCompletion(rewardId = rewardId, isCompleted = isCompleted)
    }
  }

  fun deleteReward(rewardId: Long) {
    viewModelScope.launch(Dispatchers.IO) { repository.deleteReward(rewardId) }
  }

  fun resetAllAppData(clearChatHistory: Boolean = true) {
    if (clearChatHistory) {
      activeChatJob?.cancel()
      activeChatJob = null
      _chatTurnStatus.value = ChatTurnStatus.Idle
    }
    viewModelScope.launch(Dispatchers.IO) {
      repository.resetAllAppData(clearChatHistory = clearChatHistory)
      latestFinishResult.value = null
      _rankTransitionEvent.value = null
      _latestXpDelta.value = null
      if (clearChatHistory) {
        _activeSessionId.value = null
      }
      _snackbarMessages.tryEmit("All IronWill progress has been reset to Bronze III.")
    }
  }

  fun dismissFinishResult() {
    latestFinishResult.value = null
  }

  // --- Startup Intro & Assistant Navigation ---
  fun markStartupIntroFinished() {
    _showStartupIntro.value = false
  }

  fun selectAssistantTab(tab: AiAssistantTab) {
    _assistantTab.value = tab
  }

  fun setAiServiceEnabled(enabled: Boolean) {
    configStore.setAiServiceEnabled(enabled)
    if (!enabled) {
      activeChatJob?.cancel()
      activeChatJob = null
      activeVoiceJob?.cancel()
      activeVoiceJob = null
      voiceTranscribeJob?.cancel()
      voiceTranscribeJob = null
      previewVoiceJob?.cancel()
      previewVoiceJob = null
      geminiTestJob?.cancel()
      geminiTestJob = null
      refreshModelsJob?.cancel()
      refreshModelsJob = null
      _chatTurnStatus.value = ChatTurnStatus.Idle
      _voiceTurnStatus.value = VoiceTurnStatus.Idle
      _isRefreshingModels.value = false
    }
  }

  // --- Mode 1: Chat Mode & Gemini Config ---
  fun getSavedGeminiKeyForEditing(): String = configStore.getGeminiApiKey().orEmpty()

  fun computeGeminiConnectionStatus(): ConnectionStatus {
    val cfg = geminiConfig.value
    return when (val test = _geminiKeyTestState.value) {
      is GeminiKeyTestUiState.Testing -> ConnectionStatus.TESTING
      is GeminiKeyTestUiState.Error ->
        if (test.isPermissionIssue) ConnectionStatus.PERMISSION_REQUIRED else ConnectionStatus.ERROR
      is GeminiKeyTestUiState.Success -> ConnectionStatus.CONNECTED
      is GeminiKeyTestUiState.Idle ->
        when {
          !cfg.hasKey -> ConnectionStatus.UNCONFIGURED
          cfg.isVerified -> ConnectionStatus.CONNECTED
          else -> ConnectionStatus.SAVED
        }
    }
  }

  fun dismissGeminiModelNotice() {
    _geminiModelNotice.value = null
  }

  fun resetGeminiTestState() {
    geminiTestJob?.cancel()
    _geminiKeyTestState.value = GeminiKeyTestUiState.Idle
  }

  fun selectGeminiModel(modelId: String) {
    refreshModelsJob?.cancel()
    refreshModelsJob = null
    _isRefreshingModels.value = false
    configStore.updateGeminiModelSelection(modelId)
    _geminiModelNotice.value = null
  }

  fun refreshGeminiModels(candidateKey: String = "") {
    refreshModelsJob?.cancel()
    refreshModelsJob =
      viewModelScope.launch {
        val effectiveKey =
          withContext(Dispatchers.IO) {
            candidateKey.trim().ifEmpty { configStore.getGeminiApiKey().orEmpty() }
          }
        val formatErr = UserAiConfigStore.validateGeminiApiKey(effectiveKey)
        if (formatErr != null) {
          _geminiModelNotice.value = formatErr
          return@launch
        }

        _isRefreshingModels.value = true
        try {
          when (
            val res =
              geminiClient.fetchAccessibleModels(
                apiKey = effectiveKey,
                preferredModelId = geminiConfig.value.selectedModelId,
              )
          ) {
            is GeminiModelDiscoveryResult.Success -> {
              withContext(Dispatchers.IO) {
                if (configStore.getGeminiApiKey() == effectiveKey) {
                  configStore.updateDiscoveredGeminiModels(res.selectedModel, res.modelOptions)
                }
              }
              _geminiModelNotice.value = res.unavailableModelNotice
            }
            is GeminiModelDiscoveryResult.Error -> {
              _geminiModelNotice.value = res.message
            }
          }
        } finally {
          _isRefreshingModels.value = false
        }
      }
  }

  fun testGeminiApiKey(candidateKey: String, preferredModelId: String) {
    val trimmed = candidateKey.trim()
    geminiTestJob?.cancel()
    geminiTestJob =
      viewModelScope.launch {
        val effectiveKey =
          withContext(Dispatchers.IO) { trimmed.ifEmpty { configStore.getGeminiApiKey().orEmpty() } }
        val formatErr = UserAiConfigStore.validateGeminiApiKey(effectiveKey)
        if (formatErr != null) {
          _geminiKeyTestState.value = GeminiKeyTestUiState.Error(formatErr)
          return@launch
        }

        _geminiKeyTestState.value = GeminiKeyTestUiState.Testing
        when (val res = geminiClient.testApiKey(effectiveKey, preferredModelId)) {
          is GeminiKeyTestResult.Success -> {
            withContext(Dispatchers.IO) {
              if (configStore.getGeminiApiKey() == effectiveKey) {
                configStore.markGeminiVerified(
                  verifiedModel = res.verifiedModel,
                  discoveredModels = res.availableModels,
                  discoveredModelOptions = res.availableModelOptions,
                )
              }
            }
            _geminiModelNotice.value = res.unavailableModelNotice
            _geminiKeyTestState.value =
              GeminiKeyTestUiState.Success(
                verifiedModel = res.verifiedModel,
                availableModels = res.availableModels,
                availableModelOptions = res.availableModelOptions,
                unavailableModelNotice = res.unavailableModelNotice,
                testedKey = effectiveKey,
              )
            if (_chatTurnStatus.value is ChatTurnStatus.Error &&
              (_chatTurnStatus.value as ChatTurnStatus.Error).isKeyIssue
            ) {
              _chatTurnStatus.value = ChatTurnStatus.Idle
            }
          }
          is GeminiKeyTestResult.Error -> {
            withContext(Dispatchers.IO) {
              if (configStore.getGeminiApiKey() == effectiveKey) {
                configStore.markGeminiUnverified()
              }
            }
            _geminiKeyTestState.value =
              GeminiKeyTestUiState.Error(
                message = res.message,
                isPermissionIssue = res.isPermissionIssue,
              )
          }
        }
      }
  }

  fun saveGeminiApiKey(rawKey: String, selectedModelId: String): Boolean {
    val trimmed = rawKey.trim()
    val effectiveKey = trimmed.ifEmpty { configStore.getGeminiApiKey().orEmpty() }
    val formatErr = UserAiConfigStore.validateGeminiApiKey(effectiveKey)
    if (formatErr != null) {
      _geminiKeyTestState.value = GeminiKeyTestUiState.Error(formatErr)
      return false
    }

    val existingSavedKey = configStore.getGeminiApiKey().orEmpty()
    val keyChanged = effectiveKey != existingSavedKey
    val testSuccess =
      (_geminiKeyTestState.value as? GeminiKeyTestUiState.Success)
        ?.takeIf { it.testedKey == effectiveKey }
    val effectiveModel =
      if (testSuccess != null &&
        testSuccess.availableModels.isNotEmpty() &&
        selectedModelId.trim() !in testSuccess.availableModels
      ) {
        testSuccess.verifiedModel
      } else {
        selectedModelId.trim().ifEmpty { geminiConfig.value.selectedModelId }
      }

    val saved =
      configStore.saveGeminiApiKey(
        rawKey = effectiveKey,
        selectedModelId = effectiveModel,
        verifiedModel = testSuccess?.verifiedModel,
        discoveredModels =
          testSuccess?.availableModels
            ?: if (keyChanged) emptyList() else null,
        discoveredModelOptions =
          testSuccess?.availableModelOptions?.takeIf { it.isNotEmpty() }
            ?: if (keyChanged) emptyList() else null,
        isVerified = testSuccess != null,
      )
    if (!saved) {
      _geminiKeyTestState.value =
        GeminiKeyTestUiState.Error("Could not encrypt and save Gemini API key on this device.")
      return false
    }
    if (testSuccess == null) {
      _geminiKeyTestState.value = GeminiKeyTestUiState.Idle
      if (keyChanged || geminiConfig.value.discoveredModelOptions.isEmpty()) {
        refreshGeminiModels(effectiveKey)
      }
    } else {
      _geminiModelNotice.value = testSuccess.unavailableModelNotice
    }
    if (_chatTurnStatus.value is ChatTurnStatus.Error) {
      _chatTurnStatus.value = ChatTurnStatus.Idle
    }
    if (_voiceTurnStatus.value is VoiceTurnStatus.Error &&
      (_voiceTurnStatus.value as VoiceTurnStatus.Error).isGeminiKeyIssue
    ) {
      _voiceTurnStatus.value = VoiceTurnStatus.Idle
    }
    return true
  }

  fun removeGeminiApiKey() {
    geminiTestJob?.cancel()
    geminiTestJob = null
    refreshModelsJob?.cancel()
    refreshModelsJob = null
    activeChatJob?.cancel()
    activeChatJob = null
    voiceTranscribeJob?.cancel()
    voiceTranscribeJob = null
    val hadActiveVoiceJob = activeVoiceJob?.isActive == true
    activeVoiceJob?.cancel()
    activeVoiceJob = null
    configStore.clearGeminiConfig()
    _geminiKeyTestState.value = GeminiKeyTestUiState.Idle
    _geminiModelNotice.value = null
    _isRefreshingModels.value = false
    _chatTurnStatus.value = ChatTurnStatus.Idle
    if (hadActiveVoiceJob ||
      (_voiceTurnStatus.value as? VoiceTurnStatus.Error)?.isGeminiKeyIssue == true
    ) {
      _voiceTurnStatus.value = VoiceTurnStatus.Idle
    }
  }

  fun startNewChat() {
    activeChatJob?.cancel()
    activeChatJob = null
    _chatTurnStatus.value = ChatTurnStatus.Idle
    hasInitializedActiveSession = true
    _activeSessionId.value = null
  }

  fun selectChatSession(sessionId: Long) {
    if (_activeSessionId.value == sessionId) return
    activeChatJob?.cancel()
    activeChatJob = null
    _chatTurnStatus.value = ChatTurnStatus.Idle
    hasInitializedActiveSession = true
    _activeSessionId.value = sessionId
  }

  fun renameChatSession(sessionId: Long, newTitle: String) {
    viewModelScope.launch(Dispatchers.IO) { repository.renameChatSession(sessionId, newTitle) }
  }

  fun deleteChatSession(sessionId: Long) {
    val deletingActive = _activeSessionId.value == sessionId
    if (deletingActive) {
      activeChatJob?.cancel()
      activeChatJob = null
      _chatTurnStatus.value = ChatTurnStatus.Idle
      val fallbackId = chatSessions.value.firstOrNull { it.id != sessionId }?.id
      _activeSessionId.value = fallbackId
    }
    viewModelScope.launch(Dispatchers.IO) { repository.deleteChatSession(sessionId) }
  }

  fun sendChatMessage(rawText: String) {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) return
    if (
      activeChatJob?.isActive == true ||
        _chatTurnStatus.value is ChatTurnStatus.Loading ||
        _chatTurnStatus.value is ChatTurnStatus.Streaming
    ) {
      return
    }

    val existingSessionId = _activeSessionId.value
    val dashboard = (uiState.value as? DisciplineUiState.Ready)?.data
    hasInitializedActiveSession = true
    _chatTurnStatus.value = ChatTurnStatus.Loading

    activeChatJob =
      viewModelScope.launch {
        val apiKey = withContext(Dispatchers.IO) { configStore.getGeminiApiKey().orEmpty() }
        if (apiKey.isBlank()) {
          _chatTurnStatus.value =
            ChatTurnStatus.Error(
              message = "Add and save your Gemini API key above before starting a chat.",
              failedPrompt = trimmed,
              sessionId = existingSessionId,
              isKeyIssue = true,
            )
          return@launch
        }

        val targetSessionId =
          withContext(Dispatchers.IO) {
            existingSessionId
              ?: repository.createChatSession(title = DisciplineRepository.generateChatTitle(trimmed))
          }
        if (_activeSessionId.value != targetSessionId) {
          _activeSessionId.value = targetSessionId
        }
        val priorMessages =
          withContext(Dispatchers.IO) {
            val history = repository.getMessagesForSessionOnce(targetSessionId)
            repository.saveChatMessage(targetSessionId, "user", trimmed)
            history
          }
        executeChatTurn(
          sessionId = targetSessionId,
          userPrompt = trimmed,
          priorMessages = priorMessages,
          dashboardData = dashboard,
          apiKey = apiKey,
        )
      }
  }

  fun retryLastChatMessage() {
    val err = _chatTurnStatus.value as? ChatTurnStatus.Error ?: return
    val sessionId = err.sessionId
    if (sessionId == null) {
      sendChatMessage(err.failedPrompt)
      return
    }
    if (activeChatJob?.isActive == true) return
    val dashboard = (uiState.value as? DisciplineUiState.Ready)?.data
    _chatTurnStatus.value = ChatTurnStatus.Loading

    activeChatJob =
      viewModelScope.launch {
        val apiKey = withContext(Dispatchers.IO) { configStore.getGeminiApiKey().orEmpty() }
        if (apiKey.isBlank()) {
          _chatTurnStatus.value =
            err.copy(
              message = "Add and save your Gemini API key above before retrying.",
              isKeyIssue = true,
            )
          return@launch
        }
        if (_activeSessionId.value != sessionId) {
          _activeSessionId.value = sessionId
        }
        val priorMessages =
          withContext(Dispatchers.IO) {
            val stored = repository.getMessagesForSessionOnce(sessionId)
            if (stored.lastOrNull()?.let { it.role == "user" && it.text == err.failedPrompt } == true) {
              stored.dropLast(1)
            } else {
              stored
            }
          }
        executeChatTurn(
          sessionId = sessionId,
          userPrompt = err.failedPrompt,
          priorMessages = priorMessages,
          dashboardData = dashboard,
          apiKey = apiKey,
        )
      }
  }

  fun switchModelAndRetryChat(suggestedModelId: String) {
    selectGeminiModel(suggestedModelId)
    retryLastChatMessage()
  }

  fun dismissChatError() {
    if (_chatTurnStatus.value is ChatTurnStatus.Error) {
      _chatTurnStatus.value = ChatTurnStatus.Idle
    }
  }

  private suspend fun executeChatTurn(
    sessionId: Long,
    userPrompt: String,
    priorMessages: List<ChatMessageEntity>,
    dashboardData: DisciplineDashboardData?,
    apiKey: String,
  ) {
    val cfg = geminiConfig.value
    try {
      val reply =
        geminiClient.streamReply(
          apiKey = apiKey,
          selectedModelId = cfg.selectedModelId,
          discoveredModels = cfg.discoveredModels,
          userMessage = userPrompt,
          priorMessages = priorMessages,
          dashboardData = dashboardData,
          isVoiceConversation = false,
          onStreamUpdate = { partial ->
            if (_activeSessionId.value == sessionId) {
              _chatTurnStatus.value = ChatTurnStatus.Streaming(partial)
            }
          },
        )
      if (reply.isNotBlank()) {
        withContext(Dispatchers.IO) {
          repository.saveChatMessage(sessionId, "model", reply)
        }
        if (_activeSessionId.value == sessionId) {
          _chatTurnStatus.value = ChatTurnStatus.Idle
        }
      } else if (_activeSessionId.value == sessionId) {
        _chatTurnStatus.value =
          ChatTurnStatus.Error(
            message = "Gemini returned an empty reply. Tap Retry to try again.",
            failedPrompt = userPrompt,
            sessionId = sessionId,
          )
      }
    } catch (e: CancellationException) {
      if (_chatTurnStatus.value is ChatTurnStatus.Loading ||
        _chatTurnStatus.value is ChatTurnStatus.Streaming
      ) {
        _chatTurnStatus.value = ChatTurnStatus.Idle
      }
      throw e
    } catch (e: Exception) {
      Log.e(TAG, "Chat turn failed", e)
      val errMessage = GeminiChatClient.formatUserError(e)
      val isKeyIssue = GeminiChatClient.isGeminiKeyIssue(e)
      val unavailableEx = e as? GeminiModelUnavailableException
      if (unavailableEx != null && unavailableEx.availableOptions.isNotEmpty()) {
        withContext(Dispatchers.IO) {
          configStore.updateDiscoveredGeminiModels(
            selectedModel = cfg.selectedModelId,
            options = unavailableEx.availableOptions,
          )
        }
      }
      if (isKeyIssue) {
        withContext(Dispatchers.IO) { configStore.markGeminiUnverified() }
        _geminiKeyTestState.value =
          GeminiKeyTestUiState.Error(
            message = errMessage,
            isPermissionIssue = GeminiChatClient.isGeminiPermissionIssue(e),
          )
      }
      if (_activeSessionId.value == sessionId) {
        _chatTurnStatus.value =
          ChatTurnStatus.Error(
            message = errMessage,
            failedPrompt = userPrompt,
            sessionId = sessionId,
            isKeyIssue = isKeyIssue,
            suggestedModelId = unavailableEx?.suggestedModelId,
          )
      } else {
        _chatTurnStatus.value = ChatTurnStatus.Idle
      }
    }
  }

  // --- Mode 2: Voice Assistant Mode & ElevenLabs Config ---
  fun getSavedElevenLabsKeyForEditing(): String = configStore.getElevenLabsApiKey().orEmpty()

  fun getActiveElevenLabsCredentials(): Pair<String, String>? {
    val key = configStore.getElevenLabsApiKey().orEmpty().trim()
    val voiceId = elevenLabsConfig.value.voiceId.trim()
    if (key.isEmpty() || voiceId.isEmpty()) return null
    return key to voiceId
  }

  fun computeElevenLabsConnectionStatus(): ConnectionStatus {
    val cfg = elevenLabsConfig.value
    return when (val test = _elevenLabsTestState.value) {
      is ElevenLabsTestUiState.Testing -> ConnectionStatus.TESTING
      is ElevenLabsTestUiState.Error ->
        if (test.isPermissionIssue) ConnectionStatus.PERMISSION_REQUIRED else ConnectionStatus.ERROR
      is ElevenLabsTestUiState.Success ->
        when {
          test.verifiedForTts -> ConnectionStatus.CONNECTED
          !cfg.isConfigured -> ConnectionStatus.UNCONFIGURED
          cfg.isVerified -> ConnectionStatus.CONNECTED
          else -> ConnectionStatus.SAVED
        }
      is ElevenLabsTestUiState.Idle ->
        when {
          !cfg.isConfigured -> ConnectionStatus.UNCONFIGURED
          cfg.isVerified -> ConnectionStatus.CONNECTED
          else -> ConnectionStatus.SAVED
        }
    }
  }

  fun resetElevenLabsTestState() {
    previewVoiceJob?.cancel()
    _elevenLabsTestState.value = ElevenLabsTestUiState.Idle
  }

  fun setElevenLabsTesting() {
    _elevenLabsTestState.value = ElevenLabsTestUiState.Testing
  }

  fun reportElevenLabsTestResult(
    success: Boolean,
    message: String,
    voiceId: String = "",
    voiceName: String = "",
    testedKey: String = "",
    isPermissionIssue: Boolean = false,
  ) {
    if (success) {
      val savedKey = configStore.getElevenLabsApiKey().orEmpty()
      if (voiceId.isNotBlank() && savedKey.isNotBlank() && (testedKey.isEmpty() || testedKey == savedKey)) {
        configStore.markElevenLabsVerified(voiceId, voiceName)
      }
      _elevenLabsTestState.value =
        ElevenLabsTestUiState.Success(
          message = message,
          testedKey = testedKey.ifBlank { savedKey },
          testedVoiceId = voiceId.trim(),
          verifiedForTts = true,
        )
    } else {
      _elevenLabsTestState.value =
        ElevenLabsTestUiState.Error(
          message = message,
          isPermissionIssue = isPermissionIssue,
        )
    }
  }

  fun reportElevenLabsRuntimeError(
    message: String,
    errorKind: ElevenLabsErrorKind,
  ) {
    val isPermission = errorKind == ElevenLabsErrorKind.PERMISSION_REQUIRED
    if (
      errorKind == ElevenLabsErrorKind.INVALID_KEY ||
        errorKind == ElevenLabsErrorKind.PERMISSION_REQUIRED ||
        errorKind == ElevenLabsErrorKind.VOICE_NOT_FOUND
    ) {
      configStore.markElevenLabsUnverified()
      _elevenLabsTestState.value =
        ElevenLabsTestUiState.Error(
          message = message,
          isPermissionIssue = isPermission,
        )
    }
    _voiceTurnStatus.value =
      VoiceTurnStatus.Error(
        message = message,
        isElevenLabsIssue = true,
      )
  }

  fun resolveEffectiveElevenLabsCredentials(
    keyInput: String,
    voiceIdInput: String,
  ): Result<Pair<String, String>> {
    val cleanKey = keyInput.trim().ifEmpty { configStore.getElevenLabsApiKey().orEmpty() }
    val keyErr = UserAiConfigStore.validateElevenLabsApiKey(cleanKey)
    if (keyErr != null) {
      return Result.failure(IllegalArgumentException(keyErr))
    }
    val cleanVoice = voiceIdInput.trim()
    val voiceErr = UserAiConfigStore.validateVoiceId(cleanVoice)
    if (voiceErr != null) {
      return Result.failure(IllegalArgumentException(voiceErr))
    }
    return Result.success(cleanKey to cleanVoice)
  }

  fun testAndPreviewElevenLabsVoice(
    keyInput: String,
    voiceIdInput: String,
    voiceNameInput: String,
    cacheDir: File,
    onAudioReadyToPlay: (File) -> Unit,
  ) {
    previewVoiceJob?.cancel()
    previewVoiceJob =
      viewModelScope.launch {
        val resolved =
          withContext(Dispatchers.IO) {
            resolveEffectiveElevenLabsCredentials(keyInput, voiceIdInput)
          }
        resolved.onFailure { err ->
          _elevenLabsTestState.value =
            ElevenLabsTestUiState.Error(
              err.message ?: "Enter a valid ElevenLabs API key and Voice ID."
            )
          return@launch
        }
        val (cleanKey, cleanVoiceId) = resolved.getOrThrow()

        _elevenLabsTestState.value = ElevenLabsTestUiState.Testing
        val synthResult =
          elevenLabsClient.synthesizeSpeechToFile(
            apiKey = cleanKey,
            voiceId = cleanVoiceId,
            text = "IronWill voice assistant connected. Stay focused and win today.",
            cacheDir = cacheDir,
            filePrefix = "eleven_preview",
            validateVoiceFirst = true,
          )
        when (synthResult) {
          is ElevenLabsSynthesisResult.Success -> {
            val matchedName =
              voiceNameInput.trim().ifBlank {
                _voiceChoices.value.firstOrNull { it.voiceId == cleanVoiceId }?.name
                  ?: cleanVoiceId
              }
            reportElevenLabsTestResult(
              success = true,
              message = "Voice verified & playing preview ($matchedName).",
              voiceId = cleanVoiceId,
              voiceName = matchedName,
              testedKey = cleanKey,
            )
            onAudioReadyToPlay(synthResult.audioFile)
          }
          is ElevenLabsSynthesisResult.Error -> {
            withContext(Dispatchers.IO) {
              if (configStore.getElevenLabsApiKey() == cleanKey) {
                configStore.markElevenLabsUnverified()
              }
            }
            reportElevenLabsTestResult(
              success = false,
              message = synthResult.message,
              isPermissionIssue = synthResult.isPermissionIssue,
            )
          }
        }
      }
  }

  fun fetchElevenLabsVoices(keyInput: String) {
    fetchVoicesJob?.cancel()
    fetchVoicesJob =
      viewModelScope.launch {
        val cleanKey =
          withContext(Dispatchers.IO) {
            keyInput.trim().ifEmpty { configStore.getElevenLabsApiKey().orEmpty() }
          }
        val keyErr = UserAiConfigStore.validateElevenLabsApiKey(cleanKey)
        if (keyErr != null) {
          _elevenLabsTestState.value = ElevenLabsTestUiState.Error(keyErr)
          return@launch
        }

        _isFetchingVoices.value = true
        when (val result = elevenLabsClient.fetchAccountVoices(cleanKey)) {
          is ElevenLabsVoicesResult.Success -> {
            // Replace starter presets strictly with actual verified account voices
            _voiceChoices.value = result.voices
            _hasLoadedAccountVoices.value = true
            _elevenLabsTestState.value =
              ElevenLabsTestUiState.Success(
                message =
                  "Loaded ${result.voices.size} voice(s) from your ElevenLabs account. Select one and tap Preview / Test Voice.",
                testedKey = cleanKey,
                testedVoiceId = "",
                verifiedForTts = false,
              )
          }
          is ElevenLabsVoicesResult.Error -> {
            _elevenLabsTestState.value =
              ElevenLabsTestUiState.Error(
                message = result.message,
                isPermissionIssue = result.isPermissionIssue,
              )
          }
        }
        _isFetchingVoices.value = false
      }
  }

  fun saveElevenLabsConfig(
    rawKey: String,
    voiceId: String,
    voiceName: String,
  ): Boolean {
    val effectiveKey = rawKey.trim().ifEmpty { configStore.getElevenLabsApiKey().orEmpty() }
    val keyErr = UserAiConfigStore.validateElevenLabsApiKey(effectiveKey)
    if (keyErr != null) {
      _elevenLabsTestState.value = ElevenLabsTestUiState.Error(keyErr)
      return false
    }
    val voiceErr = UserAiConfigStore.validateVoiceId(voiceId)
    if (voiceErr != null) {
      _elevenLabsTestState.value = ElevenLabsTestUiState.Error(voiceErr)
      return false
    }

    val cleanVoiceId = voiceId.trim()
    val testSuccess =
      (_elevenLabsTestState.value as? ElevenLabsTestUiState.Success)?.takeIf {
        it.verifiedForTts &&
          it.testedKey == effectiveKey &&
          it.testedVoiceId == cleanVoiceId
      }
    val saved =
      configStore.saveElevenLabsConfig(
        rawKey = effectiveKey,
        voiceId = cleanVoiceId,
        voiceName = voiceName.trim(),
        isVerified = testSuccess != null,
      )
    if (!saved) {
      _elevenLabsTestState.value =
        ElevenLabsTestUiState.Error("Unable to save ElevenLabs settings on this device.")
      return false
    }
    if (testSuccess == null) {
      _elevenLabsTestState.value = ElevenLabsTestUiState.Idle
    }
    if (_voiceTurnStatus.value is VoiceTurnStatus.Error &&
      (_voiceTurnStatus.value as VoiceTurnStatus.Error).isElevenLabsIssue
    ) {
      _voiceTurnStatus.value = VoiceTurnStatus.Idle
    }
    return true
  }

  fun removeElevenLabsConfig() {
    fetchVoicesJob?.cancel()
    fetchVoicesJob = null
    previewVoiceJob?.cancel()
    previewVoiceJob = null
    activeVoiceJob?.cancel()
    activeVoiceJob = null
    configStore.clearElevenLabsConfig()
    _voiceChoices.value = ELEVENLABS_STARTER_VOICES
    _hasLoadedAccountVoices.value = false
    _elevenLabsTestState.value = ElevenLabsTestUiState.Idle
    _voiceTurnStatus.value = VoiceTurnStatus.Idle
  }

  fun toggleAutoListenNextTurn() {
    _autoListenNextTurn.value = !_autoListenNextTurn.value
  }

  fun clearVoiceSession() {
    voiceTranscribeJob?.cancel()
    voiceTranscribeJob = null
    activeVoiceJob?.cancel()
    activeVoiceJob = null
    _voiceTurns.value = emptyList()
    _voiceTurnStatus.value = VoiceTurnStatus.Idle
    _lastVoiceRetryAction.value = null
  }

  fun dismissVoiceError() {
    if (_voiceTurnStatus.value is VoiceTurnStatus.Error) {
      _voiceTurnStatus.value = VoiceTurnStatus.Idle
    }
  }

  fun markVoiceSpeechCaptureFailed() {
    _lastVoiceRetryAction.value = VoiceRetryAction.RetryListening
  }

  fun transcribeAndSendVoiceAudio(
    audioFile: File,
    onTranscribingFinished: () -> Unit,
    onTranscriptionFailed: (String) -> Unit,
  ) {
    voiceTranscribeJob?.cancel()
    voiceTranscribeJob =
      viewModelScope.launch {
        try {
          val geminiKey = withContext(Dispatchers.IO) { configStore.getGeminiApiKey().orEmpty() }
          if (geminiKey.isBlank()) {
            _lastVoiceRetryAction.value = VoiceRetryAction.RetryListening
            _voiceTurnStatus.value =
              VoiceTurnStatus.Error(
                message = "Voice transcription needs your Gemini API key. Add it in Chat Mode first.",
                isGeminiKeyIssue = true,
              )
            onTranscribingFinished()
            return@launch
          }
          val cfg = geminiConfig.value
          val transcript =
            geminiClient.transcribeSpeechAudio(
              apiKey = geminiKey,
              selectedModelId = cfg.selectedModelId,
              discoveredModels = cfg.discoveredModels,
              audioFile = audioFile,
            )
          onTranscribingFinished()
          if (transcript.isBlank()) {
            _lastVoiceRetryAction.value = VoiceRetryAction.RetryListening
            onTranscriptionFailed("No speech detected. Speak clearly near the mic and tap Retry.")
          } else {
            sendVoiceTranscript(transcript)
          }
        } catch (e: CancellationException) {
          onTranscribingFinished()
          throw e
        } catch (e: Exception) {
          Log.e(TAG, "Direct mic audio transcription failed", e)
          onTranscribingFinished()
          val errMessage = GeminiChatClient.formatUserError(e)
          val isKeyErr = GeminiChatClient.isGeminiKeyIssue(e)
          if (isKeyErr) {
            withContext(Dispatchers.IO) { configStore.markGeminiUnverified() }
          }
          _lastVoiceRetryAction.value = VoiceRetryAction.RetryListening
          _voiceTurnStatus.value =
            VoiceTurnStatus.Error(
              message = errMessage,
              isGeminiKeyIssue = isKeyErr,
            )
          onTranscriptionFailed(errMessage)
        } finally {
          withContext(Dispatchers.IO) { runCatching { audioFile.delete() } }
        }
      }
  }

  fun retryLastVoiceGeminiTurn(transcript: String, userTurnAlreadyAdded: Boolean) {
    sendVoiceTranscript(
      rawTranscript = transcript,
      skipAppendingUserTurn = userTurnAlreadyAdded,
    )
  }

  fun sendVoiceTranscript(
    rawTranscript: String,
    skipAppendingUserTurn: Boolean = false,
  ) {
    val trimmed = rawTranscript.trim()
    if (trimmed.isEmpty()) return
    if (activeVoiceJob?.isActive == true) return

    val currentTurns = _voiceTurns.value
    val priorTurns =
      (if (skipAppendingUserTurn && currentTurns.lastOrNull()?.role == "user") {
          currentTurns.dropLast(1)
        } else {
          currentTurns
        })
        .map { NormalizedTurn(role = it.role, text = it.text) }
    val dashboard = (uiState.value as? DisciplineUiState.Ready)?.data
    val cfg = geminiConfig.value
    _lastVoiceRetryAction.value = null

    activeVoiceJob =
      viewModelScope.launch {
        val (elevenCreds, geminiKey) =
          withContext(Dispatchers.IO) {
            getActiveElevenLabsCredentials() to configStore.getGeminiApiKey().orEmpty()
          }
        if (elevenCreds == null) {
          _lastVoiceRetryAction.value =
            VoiceRetryAction.RetryGeminiTurn(trimmed, skipAppendingUserTurn)
          _voiceTurnStatus.value =
            VoiceTurnStatus.Error(
              message = "Configure and save your ElevenLabs API key and Voice ID in Voice Setup first.",
              isElevenLabsIssue = true,
            )
          return@launch
        }
        if (geminiKey.isBlank()) {
          _lastVoiceRetryAction.value =
            VoiceRetryAction.RetryGeminiTurn(trimmed, skipAppendingUserTurn)
          _voiceTurnStatus.value =
            VoiceTurnStatus.Error(
              message = "Voice replies need your Gemini API key. Add and save your Gemini key in Chat Mode first.",
              isGeminiKeyIssue = true,
            )
          return@launch
        }

        val addedUserTurn = !skipAppendingUserTurn
        if (addedUserTurn) {
          val userTurnId = nextVoiceTurnId++
          _voiceTurns.value =
            _voiceTurns.value + VoiceTurnItem(id = userTurnId, role = "user", text = trimmed)
        }
        _voiceTurnStatus.value = VoiceTurnStatus.Thinking

        val turnStartNs = System.nanoTime()
        try {
          val reply =
            geminiClient.streamReply(
              apiKey = geminiKey,
              selectedModelId = cfg.selectedModelId,
              discoveredModels = cfg.discoveredModels,
              userMessage = trimmed,
              priorMessages = emptyList(),
              priorTurnsOverride = priorTurns,
              dashboardData = dashboard,
              isVoiceConversation = true,
              onStreamUpdate = { partial ->
                _voiceTurnStatus.value = VoiceTurnStatus.Streaming(partial)
              },
            )

          if (reply.isNotBlank()) {
            val geminiMs = (System.nanoTime() - turnStartNs) / 1_000_000L
            Log.d(TAG, "Timing[VoiceTurn] geminiCompleted=${geminiMs}ms chars=${reply.length}")
            val modelTurnId = nextVoiceTurnId++
            val modelTurn = VoiceTurnItem(id = modelTurnId, role = "model", text = reply)
            _voiceTurns.value = _voiceTurns.value + modelTurn
            _voiceTurnStatus.value = VoiceTurnStatus.Idle
            _lastVoiceRetryAction.value = VoiceRetryAction.RetryTtsTurn(modelTurn)
            _voiceSpeakRequests.tryEmit(
              VoiceSpeakRequest(
                turnId = modelTurnId,
                text = reply,
                apiKey = elevenCreds.first,
                voiceId = elevenCreds.second,
              )
            )
          } else {
            _lastVoiceRetryAction.value =
              VoiceRetryAction.RetryGeminiTurn(trimmed, userTurnAlreadyAdded = true)
            _voiceTurnStatus.value =
              VoiceTurnStatus.Error(message = "Voice assistant returned an empty response. Tap Retry.")
          }
        } catch (e: CancellationException) {
          if (_voiceTurnStatus.value is VoiceTurnStatus.Thinking ||
            _voiceTurnStatus.value is VoiceTurnStatus.Streaming
          ) {
            _voiceTurnStatus.value = VoiceTurnStatus.Idle
          }
          throw e
        } catch (e: Exception) {
          Log.e(TAG, "Voice conversation turn failed", e)
          val errMessage = GeminiChatClient.formatUserError(e)
          val isGeminiKeyErr = GeminiChatClient.isGeminiKeyIssue(e)
          if (isGeminiKeyErr) {
            withContext(Dispatchers.IO) { configStore.markGeminiUnverified() }
            _geminiKeyTestState.value =
              GeminiKeyTestUiState.Error(
                message = errMessage,
                isPermissionIssue = GeminiChatClient.isGeminiPermissionIssue(e),
              )
          }
          _lastVoiceRetryAction.value =
            VoiceRetryAction.RetryGeminiTurn(trimmed, userTurnAlreadyAdded = true)
          _voiceTurnStatus.value =
            VoiceTurnStatus.Error(
              message = errMessage,
              isGeminiKeyIssue = isGeminiKeyErr,
            )
        }
      }
  }
}
