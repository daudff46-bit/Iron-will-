package com.example.data

import androidx.compose.runtime.Immutable

@Immutable
data class LevelProgressInfo(
  val level: Int,
  val totalXp: Int,
  val currentLevelFloorXp: Int,
  val nextLevelThresholdXp: Int,
  val xpIntoCurrentLevel: Int,
  val xpRequiredForNextLevel: Int,
  val xpRemainingToNextLevel: Int,
  val progressFraction: Float,
  val isMaxLevel: Boolean,
  val rankTitle: String,
)

@Immutable
data class HabitTemplate(
  val title: String,
  val points: Int,
)

object LevelSystem {
  const val MIN_LEVEL = RankSystem.MIN_RANK_TIER
  const val MAX_LEVEL = RankSystem.MAX_RANK_TIER
  const val MAX_REWARD_LEVEL = RankSystem.MAX_REWARD_RANK_TIER
  const val MAX_ENTRY_XP = 100

  fun totalXpRequiredForLevel(level: Int): Int = RankSystem.floorPointsForTierNumber(level)

  fun calculateLevelForXp(totalXp: Int): Int = RankSystem.calculateRankTierNumberForXp(totalXp)

  fun progressForXp(totalXp: Int): LevelProgressInfo {
    val rank = RankSystem.progressForXp(totalXp)
    return LevelProgressInfo(
      level = rank.tier.tierNumber,
      totalXp = rank.totalXp,
      currentLevelFloorXp = rank.currentDivisionFloorPoints,
      nextLevelThresholdXp = rank.nextDivisionThresholdPoints,
      xpIntoCurrentLevel = rank.pointsIntoCurrentDivision,
      xpRequiredForNextLevel = rank.pointsRequiredForNextDivision,
      xpRemainingToNextLevel = rank.pointsRemainingToNextRank,
      progressFraction = rank.progressFraction,
      isMaxLevel = rank.isMaxRank,
      rankTitle = rank.fullRankTitle,
    )
  }

  fun rankTitleForLevel(level: Int): String = RankSystem.rewardRankName(level)

  fun defaultMilestoneRewards(nowMillis: Long = System.currentTimeMillis()): List<RewardEntity> =
    RankSystem.defaultMilestoneRewards(nowMillis)

  fun optionalStarterHabitTemplates(): List<HabitTemplate> =
    listOf(
      HabitTemplate("Deep Focus 45m", 20),
      HabitTemplate("Workout / Walk", 15),
      HabitTemplate("Read 20 Pages", 10),
      HabitTemplate("Slept on Time", 15),
      HabitTemplate("Mindless Scrolling", -15),
      HabitTemplate("Skipped Routine", -20),
    )
}
