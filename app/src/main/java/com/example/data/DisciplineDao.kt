package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DisciplineDao {
  @Query("SELECT * FROM habits ORDER BY CASE WHEN points >= 0 THEN 0 ELSE 1 END, createdAt ASC, id ASC")
  fun observeHabits(): Flow<List<HabitEntity>>

  @Query("SELECT * FROM habits ORDER BY createdAt ASC, id ASC")
  suspend fun getAllHabitsOnce(): List<HabitEntity>

  @Query("SELECT * FROM habits WHERE id = :id")
  suspend fun getHabitById(id: Long): HabitEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHabit(habit: HabitEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertHabits(habits: List<HabitEntity>)

  @Update
  suspend fun updateHabit(habit: HabitEntity)

  @Query("UPDATE habits SET lastCompletedDateKey = :dateKey WHERE id = :id")
  suspend fun updateHabitCompletedDateKey(id: Long, dateKey: String)

  @Query("UPDATE habits SET lastCompletedDateKey = '' WHERE lastCompletedDateKey != '' AND lastCompletedDateKey != :todayKey")
  suspend fun clearStaleHabitCompletions(todayKey: String)

  @Query("DELETE FROM habits WHERE id = :id")
  suspend fun deleteHabitById(id: Long)

  @Query("DELETE FROM habits")
  suspend fun deleteAllHabits()

  @Query("SELECT * FROM activity_logs WHERE historyDayId IS NULL ORDER BY loggedAt DESC, id DESC")
  fun observeTodayLogs(): Flow<List<ActivityLogEntity>>

  @Query("SELECT * FROM activity_logs WHERE historyDayId IS NULL ORDER BY loggedAt ASC, id ASC")
  suspend fun getTodayLogsChronologicalOnce(): List<ActivityLogEntity>

  @Query("SELECT COUNT(*) FROM activity_logs WHERE historyDayId IS NULL AND habitId = :habitId")
  suspend fun countTodayLogsForHabitId(habitId: Long): Int

  @Query("SELECT * FROM activity_logs WHERE historyDayId IS NOT NULL ORDER BY loggedAt DESC, id DESC")
  fun observePastLogs(): Flow<List<ActivityLogEntity>>

  @Query("SELECT * FROM activity_logs WHERE historyDayId = :historyDayId ORDER BY loggedAt ASC, id ASC")
  suspend fun getLogsForHistoryDay(historyDayId: Long): List<ActivityLogEntity>

  @Query("SELECT * FROM activity_logs WHERE id = :id")
  suspend fun getActivityLogById(id: Long): ActivityLogEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertActivityLog(log: ActivityLogEntity): Long

  @Update
  suspend fun updateActivityLog(log: ActivityLogEntity)

  @Query("UPDATE activity_logs SET historyDayId = :historyDayId WHERE historyDayId IS NULL")
  suspend fun attachTodayLogsToHistoryDay(historyDayId: Long)

  @Query("DELETE FROM activity_logs WHERE id = :id")
  suspend fun deleteActivityLogById(id: Long)

  @Query("DELETE FROM activity_logs WHERE historyDayId = :historyDayId")
  suspend fun deleteLogsForHistoryDay(historyDayId: Long)

  @Query("DELETE FROM activity_logs")
  suspend fun deleteAllActivityLogs()

  @Query("SELECT * FROM day_history ORDER BY completedAt DESC, id DESC")
  fun observeAllHistory(): Flow<List<DayHistoryEntity>>

  @Query("SELECT * FROM day_history ORDER BY completedAt ASC, id ASC")
  suspend fun getAllHistoryChronological(): List<DayHistoryEntity>

  @Query("SELECT * FROM day_history WHERE dateKey = :dateKey ORDER BY id DESC LIMIT 1")
  suspend fun getHistoryByDateKey(dateKey: String): DayHistoryEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertDayHistory(history: DayHistoryEntity): Long

  @Update
  suspend fun updateDayHistory(history: DayHistoryEntity)

  @Query("DELETE FROM day_history WHERE id = :id")
  suspend fun deleteDayHistoryById(id: Long)

  @Query("DELETE FROM day_history")
  suspend fun deleteAllDayHistory()

  @Query("SELECT * FROM discipline_status WHERE id = 1")
  fun observeStatus(): Flow<DisciplineStatusEntity?>

  @Query("SELECT * FROM discipline_status WHERE id = 1")
  suspend fun getStatusOnce(): DisciplineStatusEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertStatus(status: DisciplineStatusEntity)

  @Query("SELECT * FROM rewards ORDER BY requiredLevel ASC, isMilestone DESC, createdAt ASC, id ASC")
  fun observeRewards(): Flow<List<RewardEntity>>

  @Query("SELECT * FROM rewards ORDER BY requiredLevel ASC, id ASC")
  suspend fun getAllRewardsOnce(): List<RewardEntity>

  @Query("SELECT * FROM rewards WHERE id = :id")
  suspend fun getRewardById(id: Long): RewardEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertReward(reward: RewardEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertRewards(rewards: List<RewardEntity>)

  @Update
  suspend fun updateReward(reward: RewardEntity)

  @Query("UPDATE rewards SET isCompleted = :isCompleted, completedAt = :completedAt WHERE id = :id")
  suspend fun updateRewardCompletion(id: Long, isCompleted: Boolean, completedAt: Long?)

  @Query("DELETE FROM rewards WHERE id = :id")
  suspend fun deleteRewardById(id: Long)

  @Query("SELECT customImagePath FROM rewards WHERE customImagePath IS NOT NULL")
  suspend fun getAllCustomRewardImagePathsOnce(): List<String>

  @Query("DELETE FROM rewards")
  suspend fun deleteAllRewards()

  @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC, id DESC")
  fun observeChatSessions(): Flow<List<ChatSessionEntity>>

  @Query("SELECT * FROM chat_sessions WHERE id = :sessionId")
  suspend fun getChatSessionById(sessionId: Long): ChatSessionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChatSession(session: ChatSessionEntity): Long

  @Update
  suspend fun updateChatSession(session: ChatSessionEntity)

  @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
  suspend fun deleteChatSessionById(sessionId: Long)

  @Query("DELETE FROM chat_sessions")
  suspend fun deleteAllChatSessions()

  @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
  fun observeMessagesForSession(sessionId: Long): Flow<List<ChatMessageEntity>>

  @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC, id ASC")
  suspend fun getMessagesForSessionOnce(sessionId: Long): List<ChatMessageEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertChatMessage(message: ChatMessageEntity): Long

  @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
  suspend fun clearMessagesForSession(sessionId: Long)
}
