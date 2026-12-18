package com.example.data

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "habits")
data class HabitEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val points: Int,
  val isStarter: Boolean = false,
  val lastCompletedDateKey: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val habitTitle: String,
  val points: Int,
  val loggedAt: Long = System.currentTimeMillis(),
  val historyDayId: Long? = null,
  val habitId: Long? = null,
)

@Immutable
@Entity(tableName = "day_history")
data class DayHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val dayNumber: Int,
  val score: Int,
  val isWin: Boolean,
  val penaltyDaysAssigned: Int,
  val completedAt: Long = System.currentTimeMillis(),
  val dateKey: String = "",
)

@Immutable
@Entity(tableName = "discipline_status")
data class DisciplineStatusEntity(
  @PrimaryKey val id: Int = 1,
  val currentStreak: Int = 0,
  val remainingPenaltyDays: Int = 0,
  val totalDaysCompleted: Int = 0,
  val hasSeeded: Boolean = false,
  val lastEvaluatedAt: Long = 0L,
  val totalBonusXp: Int = 0,
  val lastBonusStreakAwarded: Int = 0,
  val totalXp: Int = 0,
  val currentLevel: Int = 1,
  val lastEvaluatedDateKey: String = "",
  val hasCompletedOnboarding: Boolean = false,
)

@Immutable
@Entity(tableName = "rewards")
data class RewardEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val description: String = "",
  val requiredLevel: Int,
  val category: String = "General",
  val isMilestone: Boolean = false,
  val isUnlocked: Boolean = false,
  val unlockedAt: Long? = null,
  val isCompleted: Boolean = false,
  val completedAt: Long? = null,
  val customImagePath: String? = null,
  val hasBeenEdited: Boolean = false,
  val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

@Immutable
@Entity(
  tableName = "chat_messages",
  foreignKeys = [
    ForeignKey(
      entity = ChatSessionEntity::class,
      parentColumns = ["id"],
      childColumns = ["sessionId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["sessionId"])],
)
data class ChatMessageEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val sessionId: Long = 0,
  val role: String,
  val text: String,
  val timestamp: Long = System.currentTimeMillis(),
)
