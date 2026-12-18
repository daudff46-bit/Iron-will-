package com.example.data

import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Immutable
data class FinishDayResult(
  val finalScore: Int,
  val isWin: Boolean,
  val penaltyDaysAssigned: Int,
  val remainingPenaltyDays: Int,
  val newStreak: Int,
  val weeklyBonusAwarded: Int = 0,
  val newTotalXp: Int = 0,
  val newLevel: Int = 1,
)

sealed interface FinishDayOutcome {
  data class Completed(
    val result: FinishDayResult,
    val newlyUnlockedRewards: List<RewardEntity>,
  ) : FinishDayOutcome

  data class AlreadyCompletedToday(
    val dateKey: String,
    val existingDay: DayHistoryEntity?,
  ) : FinishDayOutcome
}

class DisciplineRepository(
  private val database: DisciplineDatabase,
  private val dao: DisciplineDao = database.disciplineDao(),
) {
  private val initMutex = Mutex()

  val habits: Flow<List<HabitEntity>> = dao.observeHabits()
  val todayLogs: Flow<List<ActivityLogEntity>> = dao.observeTodayLogs()
  val pastLogs: Flow<List<ActivityLogEntity>> = dao.observePastLogs()
  val allHistory: Flow<List<DayHistoryEntity>> = dao.observeAllHistory()
  val rewards: Flow<List<RewardEntity>> = dao.observeRewards()
  val chatSessions: Flow<List<ChatSessionEntity>> = dao.observeChatSessions()
  val status: Flow<DisciplineStatusEntity> =
    dao.observeStatus().map { it ?: DisciplineStatusEntity() }

  suspend fun getCurrentTotalXpOnce(): Int {
    return (dao.getStatusOnce()?.totalXp ?: 0).coerceAtLeast(0)
  }

  suspend fun ensureInitializedAndCheckMissedDays(nowMillis: Long = System.currentTimeMillis()) {
    initMutex.withLock {
      database.withTransaction {
        val current = dao.getStatusOnce()
        val existingRewards = dao.getAllRewardsOnce()

        if (current == null || !current.hasSeeded) {
          // Genuinely fresh installation: 0 XP, Bronze III rank, 0 streak, empty habits & history.
          if (existingRewards.isEmpty()) {
            dao.insertRewards(RankSystem.defaultMilestoneRewards(nowMillis))
          }
          val existingHistory = dao.getAllHistoryChronological()
          val existingHabits = dao.getAllHabitsOnce()
          val existingLogs = dao.getTodayLogsChronologicalOnce()
          val hasAnyPriorData =
            existingHistory.isNotEmpty() || existingHabits.isNotEmpty() || existingLogs.isNotEmpty()

          val baseStatus =
            (current ?: DisciplineStatusEntity()).copy(
              id = 1,
              hasSeeded = true,
              hasCompletedOnboarding = current?.hasCompletedOnboarding == true || hasAnyPriorData,
            )
          dao.upsertStatus(baseStatus)
          recomputeXpLevelAndRewardsLocked(nowMillis = nowMillis)
          return@withTransaction
        }

        // Existing user launch / upgrade path: never wipe habits, logs, or history.
        if (existingRewards.isEmpty()) {
          dao.insertRewards(LevelSystem.defaultMilestoneRewards(nowMillis))
        }

        val todayKey = formatDateKey(nowMillis)
        dao.clearStaleHabitCompletions(todayKey)
        var effectiveLastKey =
          current.lastEvaluatedDateKey.ifEmpty {
            if (current.lastEvaluatedAt > 0L) formatDateKey(current.lastEvaluatedAt) else ""
          }
        if (effectiveLastKey.isEmpty()) {
          val latestDay = dao.getAllHistoryChronological().lastOrNull()
          if (latestDay != null) {
            effectiveLastKey = latestDay.dateKey.ifEmpty { formatDateKey(latestDay.completedAt) }
          }
        }

        val missedTwoOrMoreDays =
          current.currentStreak > 0 &&
            effectiveLastKey.isNotEmpty() &&
            daysBetweenDateKeys(effectiveLastKey, todayKey) >= 2L

        if (missedTwoOrMoreDays || effectiveLastKey != current.lastEvaluatedDateKey) {
          dao.upsertStatus(
            current.copy(
              currentStreak = if (missedTwoOrMoreDays) 0 else current.currentStreak,
              lastBonusStreakAwarded =
                if (missedTwoOrMoreDays) 0 else current.lastBonusStreakAwarded,
              lastEvaluatedDateKey = effectiveLastKey,
            )
          )
        }

        recomputeXpLevelAndRewardsLocked(nowMillis = nowMillis)
      }
    }
  }

  suspend fun completeOnboarding(selectedTemplates: List<HabitTemplate> = emptyList()) {
    database.withTransaction {
      val now = System.currentTimeMillis()
      val current = dao.getStatusOnce() ?: DisciplineStatusEntity(id = 1, hasSeeded = true)
      if (selectedTemplates.isNotEmpty()) {
        dao.insertHabits(
          selectedTemplates.mapIndexed { idx, tpl ->
            HabitEntity(
              title = tpl.title.trim(),
              points = tpl.points,
              isStarter = false,
              createdAt = now + idx,
            )
          }
        )
      }
      dao.upsertStatus(current.copy(id = 1, hasSeeded = true, hasCompletedOnboarding = true))
    }
  }

  suspend fun setOnboardingCompleted(completed: Boolean) {
    database.withTransaction {
      val current = dao.getStatusOnce() ?: DisciplineStatusEntity(id = 1, hasSeeded = true)
      dao.upsertStatus(current.copy(id = 1, hasSeeded = true, hasCompletedOnboarding = completed))
    }
  }

  suspend fun addHabitTemplates(templates: List<HabitTemplate>) {
    if (templates.isEmpty()) return
    database.withTransaction {
      val existingTitles = dao.getAllHabitsOnce().map { it.title.lowercase() }.toSet()
      val now = System.currentTimeMillis()
      val toInsert =
        templates
          .filter { it.title.isNotBlank() && it.points != 0 && it.title.trim().lowercase() !in existingTitles }
          .mapIndexed { idx, tpl ->
            HabitEntity(
              title = tpl.title.trim(),
              points = tpl.points,
              isStarter = false,
              createdAt = now + idx,
            )
          }
      if (toInsert.isNotEmpty()) {
        dao.insertHabits(toInsert)
      }
    }
  }

  suspend fun addHabit(title: String, points: Int) {
    val trimmed = title.trim()
    if (trimmed.isEmpty() || points == 0) return
    dao.insertHabit(
      HabitEntity(
        title = trimmed,
        points = points,
        isStarter = false,
      )
    )
  }

  suspend fun updateHabit(habit: HabitEntity, newTitle: String, newPoints: Int) {
    val trimmed = newTitle.trim()
    if (trimmed.isEmpty() || newPoints == 0) return
    database.withTransaction {
      val latest = dao.getHabitById(habit.id) ?: habit
      dao.updateHabit(
        latest.copy(
          title = trimmed,
          points = newPoints,
        )
      )
    }
  }

  suspend fun deleteHabit(id: Long) {
    dao.deleteHabitById(id)
  }

  suspend fun logActivity(
    habit: HabitEntity,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<RewardEntity> {
    val todayKey = formatDateKey(nowMillis)
    return database.withTransaction {
      val latestHabit = dao.getHabitById(habit.id)
      if (latestHabit != null && latestHabit.lastCompletedDateKey == todayKey) {
        return@withTransaction emptyList()
      }
      val resolvedTitle = latestHabit?.title ?: habit.title
      val resolvedPoints = latestHabit?.points ?: habit.points
      val resolvedHabitId = latestHabit?.id ?: habit.id.takeIf { it > 0L }

      dao.insertActivityLog(
        ActivityLogEntity(
          habitTitle = resolvedTitle,
          points = resolvedPoints,
          loggedAt = nowMillis,
          historyDayId = null,
          habitId = resolvedHabitId,
        )
      )
      if (latestHabit != null) {
        dao.updateHabitCompletedDateKey(latestHabit.id, todayKey)
      }
      recomputeXpLevelAndRewardsLocked(nowMillis = nowMillis)
    }
  }

  suspend fun undoActivityLog(
    id: Long,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    database.withTransaction {
      val target = dao.getActivityLogById(id)
      dao.deleteActivityLogById(id)
      if (target != null && target.habitId != null && target.historyDayId == null) {
        val logDateKey = formatDateKey(target.loggedAt)
        val habit = dao.getHabitById(target.habitId)
        if (habit != null && habit.lastCompletedDateKey == logDateKey) {
          val remainingToday = dao.countTodayLogsForHabitId(habit.id)
          if (remainingToday == 0) {
            dao.updateHabitCompletedDateKey(habit.id, "")
          }
        }
      }
      recomputeXpLevelAndRewardsLocked(nowMillis = nowMillis)
    }
  }

  suspend fun addCustomReward(
    title: String,
    description: String,
    requiredLevel: Int,
    category: String = "General",
    customImagePath: String? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<RewardEntity> {
    val trimmedTitle = title.trim()
    if (trimmedTitle.isEmpty()) return emptyList()
    val clampedLevel = requiredLevel.coerceIn(LevelSystem.MIN_LEVEL, LevelSystem.MAX_REWARD_LEVEL)
    val cleanCategory = category.trim().ifEmpty { "General" }
    val cleanImage = customImagePath?.trim()?.ifEmpty { null }
    return database.withTransaction {
      val currentLevel =
        (dao.getStatusOnce()?.currentLevel ?: LevelSystem.MIN_LEVEL)
          .coerceIn(LevelSystem.MIN_LEVEL, LevelSystem.MAX_LEVEL)
      val unlockedNow = currentLevel >= clampedLevel
      val inserted =
        RewardEntity(
          title = trimmedTitle,
          description = description.trim(),
          requiredLevel = clampedLevel,
          category = cleanCategory,
          isMilestone = false,
          isUnlocked = unlockedNow,
          unlockedAt = if (unlockedNow) nowMillis else null,
          isCompleted = false,
          completedAt = null,
          customImagePath = cleanImage,
          hasBeenEdited = false,
          createdAt = nowMillis,
        )
      val id = dao.insertReward(inserted)
      val newlyUnlocked = syncRewardsForLevelLocked(currentLevel = currentLevel, nowMillis = nowMillis)
      if (unlockedNow && newlyUnlocked.none { it.id == id }) {
        newlyUnlocked + inserted.copy(id = id)
      } else {
        newlyUnlocked
      }
    }
  }

  suspend fun updateReward(
    reward: RewardEntity,
    newTitle: String,
    newDescription: String,
    newRequiredLevel: Int,
    newCategory: String = reward.category,
    newCustomImagePath: String? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): Boolean {
    val trimmedTitle = newTitle.trim()
    if (trimmedTitle.isEmpty()) return false
    val clampedLevel = newRequiredLevel.coerceIn(LevelSystem.MIN_LEVEL, LevelSystem.MAX_REWARD_LEVEL)
    val cleanCategory = newCategory.trim().ifEmpty { "General" }
    val candidateImage = newCustomImagePath?.trim()?.ifEmpty { null }
    val updated =
      database.withTransaction {
        val latest = dao.getRewardById(reward.id) ?: return@withTransaction false
        if (latest.hasBeenEdited) return@withTransaction false
        val currentLevel =
          (dao.getStatusOnce()?.currentLevel ?: LevelSystem.MIN_LEVEL)
            .coerceIn(LevelSystem.MIN_LEVEL, LevelSystem.MAX_LEVEL)
        val shouldUnlock = currentLevel >= clampedLevel
        val effectiveImagePath =
          if (latest.customImagePath.isNullOrBlank()) candidateImage else latest.customImagePath
        dao.updateReward(
          latest.copy(
            title = trimmedTitle,
            description = newDescription.trim(),
            requiredLevel = clampedLevel,
            category = cleanCategory,
            isUnlocked = shouldUnlock,
            unlockedAt = if (shouldUnlock) latest.unlockedAt ?: nowMillis else null,
            customImagePath = effectiveImagePath,
            hasBeenEdited = true,
          )
        )
        true
      }
    if (!updated && candidateImage != null) {
      RewardImageStorage.deleteImageFile(candidateImage)
    }
    return updated
  }

  suspend fun setRewardCustomImageOnce(rewardId: Long, imagePath: String): Boolean {
    val cleanPath = imagePath.trim()
    if (cleanPath.isEmpty()) return false
    val saved =
      database.withTransaction {
        val latest = dao.getRewardById(rewardId) ?: return@withTransaction false
        if (!latest.customImagePath.isNullOrBlank()) return@withTransaction false
        dao.updateReward(latest.copy(customImagePath = cleanPath))
        true
      }
    if (!saved) {
      RewardImageStorage.deleteImageFile(cleanPath)
    }
    return saved
  }

  suspend fun toggleRewardCompletion(
    rewardId: Long,
    isCompleted: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    database.withTransaction {
      val latest = dao.getRewardById(rewardId) ?: return@withTransaction
      if (!latest.isUnlocked) return@withTransaction
      dao.updateRewardCompletion(
        id = rewardId,
        isCompleted = isCompleted,
        completedAt = if (isCompleted) nowMillis else null,
      )
    }
  }

  suspend fun deleteReward(rewardId: Long) {
    val existing =
      database.withTransaction {
        val row = dao.getRewardById(rewardId)
        dao.deleteRewardById(rewardId)
        row
      }
    RewardImageStorage.deleteImageFile(existing?.customImagePath)
  }

  suspend fun resetAllAppData(
    clearChatHistory: Boolean = true,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    var deletedImages = emptyList<String>()
    initMutex.withLock {
      database.withTransaction {
        deletedImages = dao.getAllCustomRewardImagePathsOnce()
        dao.deleteAllActivityLogs()
        dao.deleteAllDayHistory()
        dao.deleteAllHabits()
        dao.deleteAllRewards()
        dao.insertRewards(LevelSystem.defaultMilestoneRewards(nowMillis))
        if (clearChatHistory) {
          dao.deleteAllChatSessions()
        }
        dao.upsertStatus(
          DisciplineStatusEntity(
            id = 1,
            currentStreak = 0,
            remainingPenaltyDays = 0,
            totalDaysCompleted = 0,
            hasSeeded = true,
            lastEvaluatedAt = 0L,
            lastEvaluatedDateKey = "",
            totalBonusXp = 0,
            lastBonusStreakAwarded = 0,
            totalXp = 0,
            currentLevel = 1,
            hasCompletedOnboarding = true,
          )
        )
        syncRewardsForLevelLocked(currentLevel = 1, nowMillis = nowMillis)
      }
    }
    deletedImages.forEach { RewardImageStorage.deleteImageFile(it) }
  }

  // --- Chat History Persistence ---
  fun observeMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>> {
    return dao.observeMessagesForSession(sessionId)
  }

  suspend fun getMessagesForSessionOnce(sessionId: Long): List<ChatMessageEntity> {
    return dao.getMessagesForSessionOnce(sessionId)
  }

  suspend fun createChatSession(
    title: String = DEFAULT_CHAT_TITLE,
    nowMillis: Long = System.currentTimeMillis(),
  ): Long {
    val cleanTitle = title.trim().ifEmpty { DEFAULT_CHAT_TITLE }
    return dao.insertChatSession(
      ChatSessionEntity(
        title = cleanTitle,
        createdAt = nowMillis,
        updatedAt = nowMillis,
      )
    )
  }

  suspend fun renameChatSession(
    sessionId: Long,
    newTitle: String,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    val trimmed = newTitle.trim()
    if (trimmed.isEmpty()) return
    database.withTransaction {
      val existing = dao.getChatSessionById(sessionId) ?: return@withTransaction
      dao.updateChatSession(
        existing.copy(
          title = trimmed,
          updatedAt = nowMillis,
        )
      )
    }
  }

  suspend fun deleteChatSession(sessionId: Long) {
    dao.deleteChatSessionById(sessionId)
  }

  suspend fun saveChatMessage(
    sessionId: Long,
    role: String,
    text: String,
    nowMillis: Long = System.currentTimeMillis(),
  ) {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return
    database.withTransaction {
      val session = dao.getChatSessionById(sessionId) ?: return@withTransaction
      dao.insertChatMessage(
        ChatMessageEntity(
          sessionId = sessionId,
          role = role,
          text = trimmed,
          timestamp = nowMillis,
        )
      )
      val updatedTitle =
        if (role == "user" && session.title == DEFAULT_CHAT_TITLE) {
          generateChatTitle(trimmed)
        } else {
          session.title
        }
      dao.updateChatSession(
        session.copy(
          title = updatedTitle,
          updatedAt = nowMillis,
        )
      )
    }
  }

  suspend fun clearSessionMessages(sessionId: Long) {
    dao.clearMessagesForSession(sessionId)
  }

  // --- Daily Evaluation & Streak Tracking (Strictly 1 completion per calendar day) ---
  suspend fun finishDay(nowMillis: Long = System.currentTimeMillis()): FinishDayOutcome {
    return database.withTransaction {
      val current =
        dao.getStatusOnce()
          ?: DisciplineStatusEntity(id = 1, hasSeeded = true, hasCompletedOnboarding = true)
      val todayKey = formatDateKey(nowMillis)

      val existingByDate = dao.getHistoryByDateKey(todayKey)
      val lastEvaluatedKey =
        current.lastEvaluatedDateKey.ifEmpty {
          if (current.lastEvaluatedAt > 0L) formatDateKey(current.lastEvaluatedAt) else ""
        }

      if (existingByDate != null || lastEvaluatedKey == todayKey) {
        return@withTransaction FinishDayOutcome.AlreadyCompletedToday(
          dateKey = todayKey,
          existingDay = existingByDate,
        )
      }

      val todayHabitLogs =
        dao.getTodayLogsChronologicalOnce().filterNot { isLegacyWeeklyBonusLog(it) }
      val finalScore = todayHabitLogs.sumOf { it.points }
      val nextDayNumber = current.totalDaysCompleted + 1

      val missedDay =
        lastEvaluatedKey.isNotEmpty() && daysBetweenDateKeys(lastEvaluatedKey, todayKey) >= 2L
      val effectiveStartStreak = if (missedDay) 0 else current.currentStreak
      val effectiveLastBonusAwarded = if (missedDay) 0 else current.lastBonusStreakAwarded

      val baseResult =
        evaluateDayOutcome(
          currentStreak = effectiveStartStreak,
          remainingPenaltyDays = current.remainingPenaltyDays,
          finalScore = finalScore,
        )

      val bonusXp =
        if (
          baseResult.isWin &&
            baseResult.newStreak > 0 &&
            baseResult.newStreak % 7 == 0 &&
            baseResult.newStreak > effectiveLastBonusAwarded
        ) {
          weeklyBonusForStreak(baseResult.newStreak)
        } else {
          0
        }

      val historyId =
        dao.insertDayHistory(
          DayHistoryEntity(
            dayNumber = nextDayNumber,
            score = finalScore,
            isWin = baseResult.isWin,
            penaltyDaysAssigned = baseResult.penaltyDaysAssigned,
            completedAt = nowMillis,
            dateKey = todayKey,
          )
        )
      dao.attachTodayLogsToHistoryDay(historyId)

      dao.upsertStatus(
        current.copy(
          id = 1,
          currentStreak = baseResult.newStreak,
          remainingPenaltyDays = baseResult.remainingPenaltyDays,
          totalDaysCompleted = nextDayNumber,
          hasSeeded = true,
          lastEvaluatedAt = nowMillis,
          lastEvaluatedDateKey = todayKey,
          totalBonusXp = current.totalBonusXp + bonusXp,
          lastBonusStreakAwarded =
            when {
              !baseResult.isWin -> 0
              bonusXp > 0 -> baseResult.newStreak
              else -> effectiveLastBonusAwarded
            },
        )
      )

      val newlyUnlocked = recomputeXpLevelAndRewardsLocked(nowMillis = nowMillis)
      val updatedStatus = dao.getStatusOnce() ?: current

      FinishDayOutcome.Completed(
        result =
          baseResult.copy(
            weeklyBonusAwarded = bonusXp,
            newTotalXp = updatedStatus.totalXp,
            newLevel = updatedStatus.currentLevel,
          ),
        newlyUnlockedRewards = newlyUnlocked,
      )
    }
  }

  suspend fun addPastActivity(
    dateMillis: Long,
    dateKey: String,
    title: String,
    points: Int,
    targetHistoryDayId: Long? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<RewardEntity> {
    val trimmed = title.trim()
    if (trimmed.isEmpty() || points == 0) return emptyList()

    return database.withTransaction {
      val chronologicalAll = dao.getAllHistoryChronological()
      val existingByDate =
        if (targetHistoryDayId != null) {
          chronologicalAll.firstOrNull { it.id == targetHistoryDayId }
        } else {
          dao.getHistoryByDateKey(dateKey)
            ?: chronologicalAll.lastOrNull { formatDateKey(it.completedAt) == dateKey }
        }

      val targetDayId =
        if (existingByDate != null) {
          val existingLogs = dao.getLogsForHistoryDay(existingByDate.id)
          if (existingLogs.isEmpty() && existingByDate.score != 0) {
            dao.insertActivityLog(
              ActivityLogEntity(
                habitTitle = "Recorded day total",
                points = existingByDate.score,
                loggedAt = existingByDate.completedAt,
                historyDayId = existingByDate.id,
              )
            )
          }
          existingByDate.id
        } else {
          dao.insertDayHistory(
            DayHistoryEntity(
              dayNumber = 0,
              score = 0,
              isWin = true,
              penaltyDaysAssigned = 0,
              completedAt = dateMillis,
              dateKey = dateKey,
            )
          )
        }

      dao.insertActivityLog(
        ActivityLogEntity(
          habitTitle = trimmed,
          points = points,
          loggedAt = dateMillis,
          historyDayId = targetDayId,
        )
      )

      recalculateAllHistoryAndStatusLocked(
        recomputeScoreForDayId = targetDayId,
        nowMillis = nowMillis,
      )
    }
  }

  suspend fun updatePastActivity(
    log: ActivityLogEntity,
    newTitle: String,
    newPoints: Int,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<RewardEntity> {
    val trimmed = newTitle.trim()
    if (trimmed.isEmpty() || newPoints == 0) return emptyList()
    val dayId = log.historyDayId ?: return emptyList()

    return database.withTransaction {
      dao.updateActivityLog(
        log.copy(
          habitTitle = trimmed,
          points = newPoints,
        )
      )
      recalculateAllHistoryAndStatusLocked(
        recomputeScoreForDayId = dayId,
        nowMillis = nowMillis,
      )
    }
  }

  suspend fun deletePastActivity(
    log: ActivityLogEntity,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<RewardEntity> {
    val dayId = log.historyDayId ?: return emptyList()
    return database.withTransaction {
      dao.deleteActivityLogById(log.id)
      val remainingRealLogs =
        dao.getLogsForHistoryDay(dayId).filterNot { isLegacyWeeklyBonusLog(it) }
      if (remainingRealLogs.isEmpty()) {
        dao.deleteLogsForHistoryDay(dayId)
        dao.deleteDayHistoryById(dayId)
      }
      recalculateAllHistoryAndStatusLocked(
        recomputeScoreForDayId = dayId,
        nowMillis = nowMillis,
      )
    }
  }

  private suspend fun recalculateAllHistoryAndStatusLocked(
    recomputeScoreForDayId: Long? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): List<RewardEntity> {
    val currentStatus = dao.getStatusOnce() ?: DisciplineStatusEntity(id = 1, hasSeeded = true)
    val chronological =
      dao.getAllHistoryChronological().sortedWith(
        compareBy<DayHistoryEntity>(
          { it.dateKey.ifEmpty { formatDateKey(it.completedAt) } },
          { it.completedAt },
          { it.id },
        )
      )

    var runningStreak = 0
    var runningPenalty = 0
    var recalculatedBonusXp = 0
    var dayIndex = 0
    var prevCompletedAt = 0L
    var prevDateKey = ""

    for (day in chronological) {
      dayIndex += 1
      val dayDateKey = day.dateKey.ifEmpty { formatDateKey(day.completedAt) }
      if (prevDateKey.isNotEmpty() && daysBetweenDateKeys(prevDateKey, dayDateKey) >= 2L) {
        runningStreak = 0
      }

      val logs = dao.getLogsForHistoryDay(day.id).filterNot { isLegacyWeeklyBonusLog(it) }
      val effectiveScore =
        if (logs.isNotEmpty() || day.id == recomputeScoreForDayId) {
          logs.sumOf { it.points }
        } else {
          day.score
        }
      val outcome =
        evaluateDayOutcome(
          currentStreak = runningStreak,
          remainingPenaltyDays = runningPenalty,
          finalScore = effectiveScore,
        )
      runningStreak = outcome.newStreak
      runningPenalty = outcome.remainingPenaltyDays
      if (outcome.isWin && runningStreak > 0 && runningStreak % 7 == 0) {
        recalculatedBonusXp += weeklyBonusForStreak(runningStreak)
      }
      prevCompletedAt = day.completedAt
      prevDateKey = dayDateKey

      dao.updateDayHistory(
        day.copy(
          dayNumber = dayIndex,
          score = effectiveScore,
          isWin = outcome.isWin,
          penaltyDaysAssigned = outcome.penaltyDaysAssigned,
          dateKey = dayDateKey,
        )
      )
    }

    val todayKey = formatDateKey(nowMillis)
    if (prevDateKey.isNotEmpty() && daysBetweenDateKeys(prevDateKey, todayKey) >= 2L) {
      runningStreak = 0
    }

    val updatedLastBonusAwarded =
      if (runningStreak > 0) (runningStreak / 7) * 7 else 0

    dao.upsertStatus(
      currentStatus.copy(
        id = 1,
        currentStreak = runningStreak,
        remainingPenaltyDays = runningPenalty,
        totalDaysCompleted = dayIndex,
        hasSeeded = true,
        lastEvaluatedAt = prevCompletedAt,
        lastEvaluatedDateKey = prevDateKey,
        totalBonusXp = recalculatedBonusXp,
        lastBonusStreakAwarded = updatedLastBonusAwarded,
      )
    )

    return recomputeXpLevelAndRewardsLocked(nowMillis = nowMillis)
  }

  private suspend fun recomputeXpLevelAndRewardsLocked(nowMillis: Long): List<RewardEntity> {
    val status = dao.getStatusOnce() ?: return emptyList()
    val history =
      dao.getAllHistoryChronological().sortedWith(
        compareBy<DayHistoryEntity>(
          { it.dateKey.ifEmpty { formatDateKey(it.completedAt) } },
          { it.completedAt },
          { it.id },
        )
      )
    val logsByDayId = mutableMapOf<Long, List<ActivityLogEntity>>()
    for (day in history) {
      logsByDayId[day.id] = dao.getLogsForHistoryDay(day.id)
    }
    val todayLogs = dao.getTodayLogsChronologicalOnce()

    val newTotalXp =
      computeTotalXp(
        chronologicalHistory = history,
        logsByDayId = logsByDayId,
        todayLogsChronological = todayLogs,
        totalBonusXp = status.totalBonusXp,
      )
    val newLevel = RankSystem.calculateRankTierNumberForXp(newTotalXp)

    if (status.totalXp != newTotalXp || status.currentLevel != newLevel) {
      dao.upsertStatus(
        status.copy(
          totalXp = newTotalXp,
          currentLevel = newLevel,
        )
      )
    }

    return syncRewardsForLevelLocked(currentLevel = newLevel, nowMillis = nowMillis)
  }

  private suspend fun syncRewardsForLevelLocked(
    currentLevel: Int,
    nowMillis: Long,
  ): List<RewardEntity> {
    val allRewards = dao.getAllRewardsOnce()
    val newlyUnlocked = mutableListOf<RewardEntity>()
    for (reward in allRewards) {
      if (!reward.isUnlocked && currentLevel >= reward.requiredLevel) {
        val updated = reward.copy(isUnlocked = true, unlockedAt = nowMillis)
        dao.updateReward(updated)
        newlyUnlocked.add(updated)
      }
    }
    return newlyUnlocked
  }

  companion object {
    const val DEFAULT_CHAT_TITLE = "New Chat"

    internal fun isLegacyWeeklyBonusLog(log: ActivityLogEntity): Boolean {
      return log.habitTitle.startsWith("Fire Streak Week ") && log.habitTitle.endsWith(" Bonus")
    }

    fun computeTotalXp(
      chronologicalHistory: List<DayHistoryEntity>,
      logsByDayId: Map<Long, List<ActivityLogEntity>>,
      todayLogsChronological: List<ActivityLogEntity>,
      totalBonusXp: Int,
    ): Int {
      var runningXp = 0
      for (day in chronologicalHistory) {
        val dayLogs = logsByDayId[day.id].orEmpty().filterNot { isLegacyWeeklyBonusLog(it) }
        if (dayLogs.isNotEmpty()) {
          for (log in dayLogs) {
            runningXp = (runningXp + log.points).coerceAtLeast(0)
          }
        } else if (day.score != 0) {
          runningXp = (runningXp + day.score).coerceAtLeast(0)
        }
      }
      for (log in todayLogsChronological) {
        if (!isLegacyWeeklyBonusLog(log)) {
          runningXp = (runningXp + log.points).coerceAtLeast(0)
        }
      }
      runningXp = (runningXp + totalBonusXp).coerceAtLeast(0)
      return runningXp
    }

    fun generateChatTitle(firstMessage: String, maxChars: Int = 38): String {
      val normalized = firstMessage.trim().replace(Regex("\\s+"), " ")
      if (normalized.isEmpty()) return DEFAULT_CHAT_TITLE
      if (normalized.length <= maxChars) return normalized
      val candidate = normalized.take(maxChars - 1)
      val lastSpace = candidate.lastIndexOf(' ')
      val clipped = if (lastSpace >= 12) candidate.substring(0, lastSpace) else candidate
      return clipped.trimEnd('.', ',', '!', '?', ';', ':', ' ') + "…"
    }

    private val dateKeyFormatter =
      object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
          return SimpleDateFormat("yyyy-MM-dd", Locale.US)
        }
      }

    fun formatDateKey(millis: Long): String {
      return dateKeyFormatter.get()!!.format(Date(millis))
    }

    fun dateKeyToEpochDays(dateKey: String): Long? {
      val parts = dateKey.trim().split('-')
      if (parts.size != 3) return null
      val year = parts[0].toIntOrNull() ?: return null
      val month = parts[1].toIntOrNull() ?: return null
      val day = parts[2].toIntOrNull() ?: return null
      val utc =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
          set(year, month - 1, day, 0, 0, 0)
          set(Calendar.MILLISECOND, 0)
        }
      return utc.timeInMillis / 86_400_000L
    }

    fun daysBetweenDateKeys(earlierDateKey: String, laterDateKey: String): Long {
      val earlierDay = dateKeyToEpochDays(earlierDateKey) ?: return 0L
      val laterDay = dateKeyToEpochDays(laterDateKey) ?: return 0L
      return laterDay - earlierDay
    }

    fun daysBetweenCalendarDates(earlierMillis: Long, laterMillis: Long): Long {
      return daysBetweenDateKeys(formatDateKey(earlierMillis), formatDateKey(laterMillis))
    }

    fun weeklyBonusForStreak(streak: Int): Int {
      if (streak <= 0 || streak % 7 != 0) return 0
      val weekNumber = streak / 7
      return 250 + (weekNumber - 1) * 50
    }

    fun nextWeeklyMilestone(currentStreak: Int): Pair<Int, Int> {
      val nextWeek = (currentStreak / 7) + 1
      val targetDays = nextWeek * 7
      val rewardXp = 250 + (nextWeek - 1) * 50
      return targetDays to rewardXp
    }

    internal fun reconcileLastBonusStreakAwarded(
      runningStreak: Int,
      previousLastBonusAwarded: Int,
      streakWasReset: Boolean,
    ): Int {
      if (runningStreak <= 0) return 0
      val highestCompletedWeekDay = (runningStreak / 7) * 7
      return if (streakWasReset) {
        highestCompletedWeekDay
      } else {
        minOf(previousLastBonusAwarded, highestCompletedWeekDay)
      }
    }

    fun evaluateDayOutcome(
      currentStreak: Int,
      remainingPenaltyDays: Int,
      finalScore: Int,
    ): FinishDayResult {
      val isWin = finalScore >= 0
      val penaltyAssigned = calculatePenaltyDays(finalScore)
      val newPenaltyDays =
        if (isWin) {
          (remainingPenaltyDays - 1).coerceAtLeast(0)
        } else {
          maxOf(remainingPenaltyDays, penaltyAssigned)
        }
      val newStreak = if (isWin) currentStreak + 1 else 0
      return FinishDayResult(
        finalScore = finalScore,
        isWin = isWin,
        penaltyDaysAssigned = penaltyAssigned,
        remainingPenaltyDays = newPenaltyDays,
        newStreak = newStreak,
      )
    }

    fun calculatePenaltyDays(score: Int): Int {
      return when {
        score >= 0 -> 0
        score >= -19 -> 1
        score >= -49 -> 2
        else -> 3
      }
    }
  }
}
