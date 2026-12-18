package com.example

import com.example.data.ActivityLogEntity
import com.example.data.DayHistoryEntity
import com.example.data.DisciplineRepository
import com.example.data.LevelSystem
import com.example.data.RankDivision
import com.example.data.RankSystem
import com.example.data.RankTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisciplineLogicTest {
  @Test
  fun `tiered penalty days map accurately across score thresholds`() {
    assertEquals(0, DisciplineRepository.calculatePenaltyDays(15))
    assertEquals(0, DisciplineRepository.calculatePenaltyDays(0))
    assertEquals(1, DisciplineRepository.calculatePenaltyDays(-1))
    assertEquals(1, DisciplineRepository.calculatePenaltyDays(-19))
    assertEquals(2, DisciplineRepository.calculatePenaltyDays(-20))
    assertEquals(2, DisciplineRepository.calculatePenaltyDays(-49))
    assertEquals(3, DisciplineRepository.calculatePenaltyDays(-50))
    assertEquals(3, DisciplineRepository.calculatePenaltyDays(-120))
  }

  @Test
  fun `win day increments streak and decrements active penalty lock`() {
    val cleanWin =
      DisciplineRepository.evaluateDayOutcome(
        currentStreak = 4,
        remainingPenaltyDays = 0,
        finalScore = 0,
      )
    assertTrue(cleanWin.isWin)
    assertEquals(5, cleanWin.newStreak)
    assertEquals(0, cleanWin.remainingPenaltyDays)

    val recoveryWin =
      DisciplineRepository.evaluateDayOutcome(
        currentStreak = 0,
        remainingPenaltyDays = 2,
        finalScore = 20,
      )
    assertTrue(recoveryWin.isWin)
    assertEquals(1, recoveryWin.newStreak)
    assertEquals(1, recoveryWin.remainingPenaltyDays)
  }

  @Test
  fun `negative day resets streak and applies higher penalty tier`() {
    val penalty =
      DisciplineRepository.evaluateDayOutcome(
        currentStreak = 7,
        remainingPenaltyDays = 0,
        finalScore = -35,
      )
    assertFalse(penalty.isWin)
    assertEquals(0, penalty.newStreak)
    assertEquals(2, penalty.penaltyDaysAssigned)
    assertEquals(2, penalty.remainingPenaltyDays)

    val severePenaltyWhileLocked =
      DisciplineRepository.evaluateDayOutcome(
        currentStreak = 1,
        remainingPenaltyDays = 1,
        finalScore = -60,
      )
    assertFalse(severePenaltyWhileLocked.isWin)
    assertEquals(0, severePenaltyWhileLocked.newStreak)
    assertEquals(3, severePenaltyWhileLocked.penaltyDaysAssigned)
    assertEquals(3, severePenaltyWhileLocked.remainingPenaltyDays)
  }

  @Test
  fun `fire streak weekly bonus awards 250 on day 7 and increases by 50 each following week`() {
    assertEquals(0, DisciplineRepository.weeklyBonusForStreak(0))
    assertEquals(0, DisciplineRepository.weeklyBonusForStreak(6))
    assertEquals(250, DisciplineRepository.weeklyBonusForStreak(7))
    assertEquals(0, DisciplineRepository.weeklyBonusForStreak(10))
    assertEquals(300, DisciplineRepository.weeklyBonusForStreak(14))
    assertEquals(350, DisciplineRepository.weeklyBonusForStreak(21))
    assertEquals(400, DisciplineRepository.weeklyBonusForStreak(28))

    assertEquals(7 to 250, DisciplineRepository.nextWeeklyMilestone(0))
    assertEquals(7 to 250, DisciplineRepository.nextWeeklyMilestone(6))
    assertEquals(14 to 300, DisciplineRepository.nextWeeklyMilestone(7))
    assertEquals(21 to 350, DisciplineRepository.nextWeeklyMilestone(14))
  }

  @Test
  fun `daysBetweenDateKeys handles same day, month and year rollover, and missed day gaps`() {
    assertEquals(0L, DisciplineRepository.daysBetweenDateKeys("2026-12-16", "2026-12-16"))
    assertEquals(1L, DisciplineRepository.daysBetweenDateKeys("2026-12-31", "2027-01-01"))
    assertEquals(1L, DisciplineRepository.daysBetweenDateKeys("2026-02-28", "2026-03-01"))
    assertEquals(2L, DisciplineRepository.daysBetweenDateKeys("2026-12-14", "2026-12-16"))

    val dayMs = 86_400_000L
    val base = 1_700_000_000_000L
    assertEquals(0L, DisciplineRepository.daysBetweenCalendarDates(base, base + 1_000L))
    assertEquals(1L, DisciplineRepository.daysBetweenCalendarDates(base, base + dayMs))
    assertEquals(2L, DisciplineRepository.daysBetweenCalendarDates(base, base + 2 * dayMs))
  }

  @Test
  fun `reconcileLastBonusStreakAwarded resets milestone cap when past edit breaks streak`() {
    assertEquals(
      0,
      DisciplineRepository.reconcileLastBonusStreakAwarded(
        runningStreak = 3,
        previousLastBonusAwarded = 7,
        streakWasReset = true,
      ),
    )
    assertEquals(
      7,
      DisciplineRepository.reconcileLastBonusStreakAwarded(
        runningStreak = 9,
        previousLastBonusAwarded = 7,
        streakWasReset = true,
      ),
    )
    assertEquals(
      0,
      DisciplineRepository.reconcileLastBonusStreakAwarded(
        runningStreak = 0,
        previousLastBonusAwarded = 14,
        streakWasReset = true,
      ),
    )
  }

  @Test
  fun `rank system starts at Bronze III for 0 xp, clamps negatives at 0, and scales through Grandmaster I`() {
    val start = RankSystem.progressForXp(0)
    assertEquals(RankTier.BRONZE, start.tier)
    assertEquals(RankDivision.III, start.division)
    assertEquals("Bronze III", start.fullRankTitle)
    assertEquals("Bronze II", start.nextRankTitle)
    assertEquals(0, start.totalRankPoints)
    assertEquals(50, start.pointsRequiredForNextDivision)
    assertEquals(50, start.pointsRemainingToNextRank)
    assertFalse(start.isMaxRank)

    // Negative XP input never yields negative Rank Points or invalid rank
    val clampedNegative = RankSystem.progressForXp(-500)
    assertEquals(0, clampedNegative.totalXp)
    assertEquals(0, clampedNegative.totalRankPoints)
    assertEquals("Bronze III", clampedNegative.fullRankTitle)

    // Verify all 8 ranks and III -> II -> I divisions in strict ascending order
    assertEquals(24, RankSystem.allDivisions.size)
    assertEquals(
      listOf(
        RankTier.BRONZE,
        RankTier.SILVER,
        RankTier.GOLD,
        RankTier.PLATINUM,
        RankTier.DIAMOND,
        RankTier.HEROIC,
        RankTier.MASTER,
        RankTier.GRANDMASTER,
      ),
      RankTier.entries,
    )
    for (spec in RankSystem.allDivisions) {
      val info = RankSystem.progressForXp(spec.floorPoints)
      assertEquals(spec.tier, info.tier)
      assertEquals(spec.division, info.division)
      assertEquals(spec.fullTitle, info.fullRankTitle)
      if (spec.globalIndex > 0) {
        val below = RankSystem.progressForXp(spec.floorPoints - 1)
        assertEquals(spec.globalIndex - 1, below.globalRankIndex)
      }
    }

    // Specific promotion & demotion boundary checks
    assertEquals("Bronze II", RankSystem.progressForXp(50).fullRankTitle)
    assertEquals("Silver III", RankSystem.progressForXp(175).fullRankTitle)
    assertEquals("Gold III", RankSystem.progressForXp(450).fullRankTitle)
    assertEquals("Platinum III", RankSystem.progressForXp(900).fullRankTitle)
    assertEquals("Diamond III", RankSystem.progressForXp(1575).fullRankTitle)
    assertEquals("Heroic III", RankSystem.progressForXp(2500).fullRankTitle)
    assertEquals("Master III", RankSystem.progressForXp(3850).fullRankTitle)
    assertEquals("Grandmaster III", RankSystem.progressForXp(5700).fullRankTitle)

    val grandmasterOne = RankSystem.progressForXp(12_000)
    assertEquals("Grandmaster I", grandmasterOne.fullRankTitle)
    assertTrue(grandmasterOne.isMaxRank)
    assertEquals(1f, grandmasterOne.progressFraction, 0.0001f)
    assertEquals(12_000, grandmasterOne.totalRankPoints)
  }

  @Test
  fun `default milestone rewards span 7 rank tiers from Bronze to Master without Level wording`() {
    val milestones = LevelSystem.defaultMilestoneRewards(nowMillis = 1234L)
    assertEquals(7, milestones.size)
    assertEquals((1..7).toList(), milestones.map { it.requiredLevel })
    assertTrue(
      milestones.all {
        it.isMilestone &&
          !it.isUnlocked &&
          it.unlockedAt == null &&
          !it.hasBeenEdited &&
          it.customImagePath == null &&
          !it.title.contains("Level", ignoreCase = true) &&
          !it.description.contains("Level", ignoreCase = true)
      }
    )
  }

  @Test
  fun `computeTotalXp handles positive, negative, floor at zero, undo equivalence, and legacy bonus deduplication`() {
    val day1 =
      DayHistoryEntity(
        id = 1,
        dayNumber = 1,
        score = 25,
        isWin = true,
        penaltyDaysAssigned = 0,
        completedAt = 1_000L,
        dateKey = "2026-12-14",
      )
    val day2LegacyNoLogs =
      DayHistoryEntity(
        id = 2,
        dayNumber = 2,
        score = 40,
        isWin = true,
        penaltyDaysAssigned = 0,
        completedAt = 2_000L,
        dateKey = "2026-12-15",
      )
    val day1Logs =
      listOf(
        ActivityLogEntity(id = 1, habitTitle = "Focus", points = 20, loggedAt = 1_000L, historyDayId = 1),
        ActivityLogEntity(id = 2, habitTitle = "Reels", points = -30, loggedAt = 1_100L, historyDayId = 1), // clamped to 0 here
        ActivityLogEntity(id = 3, habitTitle = "Workout", points = 25, loggedAt = 1_200L, historyDayId = 1), // 0 + 25 = 25
        ActivityLogEntity(id = 4, habitTitle = "Fire Streak Week 1 Bonus", points = 250, loggedAt = 1_300L, historyDayId = 1),
      )
    val todayLogs =
      listOf(
        ActivityLogEntity(id = 5, habitTitle = "Study", points = 15, loggedAt = 3_000L, historyDayId = null),
        ActivityLogEntity(id = 6, habitTitle = "Doomscroll", points = -5, loggedAt = 3_100L, historyDayId = null),
      )

    val total =
      DisciplineRepository.computeTotalXp(
        chronologicalHistory = listOf(day1, day2LegacyNoLogs),
        logsByDayId = mapOf(1L to day1Logs),
        todayLogsChronological = todayLogs,
        totalBonusXp = 250,
      )

    // Day1: 20 -> 0 -> 25 (legacy bonus log excluded). Day2 fallback: +40 = 65. Today: +15 -5 = 75. Bonus: +250 = 325.
    assertEquals(325, total)

    // Fresh empty ledger starts at 0
    assertEquals(
      0,
      DisciplineRepository.computeTotalXp(
        chronologicalHistory = emptyList(),
        logsByDayId = emptyMap(),
        todayLogsChronological = emptyList(),
        totalBonusXp = 0,
      ),
    )
  }
}
