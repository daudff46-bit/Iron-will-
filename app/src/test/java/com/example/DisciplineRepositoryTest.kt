package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.DayHistoryEntity
import com.example.data.DisciplineDao
import com.example.data.DisciplineDatabase
import com.example.data.DisciplineRepository
import com.example.data.DisciplineStatusEntity
import com.example.data.FinishDayOutcome
import com.example.data.HabitEntity
import com.example.data.HabitTemplate
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DisciplineRepositoryTest {
  private lateinit var db: DisciplineDatabase
  private lateinit var dao: DisciplineDao
  private lateinit var repo: DisciplineRepository

  @Before
  fun setUp() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    db =
      Room.inMemoryDatabaseBuilder(context, DisciplineDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    dao = db.disciplineDao()
    repo = DisciplineRepository(db, dao)
  }

  @After
  fun tearDown() {
    db.close()
  }

  private fun localMillis(year: Int, month: Int, day: Int, hour: Int = 12): Long {
    return Calendar.getInstance(TimeZone.getDefault()).apply {
      set(year, month - 1, day, hour, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
  }

  @Test
  fun `fresh install starts with zero xp, level 1, zero streak, empty habits and history, and locked rewards`() =
    runBlocking {
      val now = localMillis(2026, 12, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)

      val status = repo.status.first()
      val habits = repo.habits.first()
      val history = repo.allHistory.first()
      val rewards = repo.rewards.first()

      assertEquals(0, status.totalXp)
      assertEquals(1, status.currentLevel)
      assertEquals(0, status.currentStreak)
      assertEquals(0, status.totalDaysCompleted)
      assertFalse(status.hasCompletedOnboarding)
      assertTrue(habits.isEmpty())
      assertTrue(history.isEmpty())
      assertEquals(7, rewards.size)
      assertTrue(rewards.first { it.requiredLevel == 1 }.isUnlocked)
      assertTrue(rewards.filter { it.requiredLevel > 1 }.none { it.isUnlocked })
    }

  @Test
  fun `xp additions, deductions, undo, level progression, and reward unlocking work end to end`() =
    runBlocking {
      val t0 = localMillis(2026, 12, 10, 9)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = t0)
      repo.completeOnboarding(listOf(HabitTemplate("Deep Work", 100), HabitTemplate("Reels", -30)))

      val habits = repo.habits.first()
      val positive = habits.first { it.points > 0 }
      val negative = habits.first { it.points < 0 }

      val dayNext = localMillis(2026, 12, 11, 9)
      // Custom reward CRUD (one-time edit)
      repo.addCustomReward("Silver Treat", "Earned espresso", requiredLevel = 2, nowMillis = t0)
      repo.addCustomReward("Diamond Gear", "Desk upgrade", requiredLevel = 5, nowMillis = t0)
      val gear = repo.rewards.first().first { it.title == "Diamond Gear" }
      assertTrue(repo.updateReward(gear, "Diamond Setup", "Monitor arm", 5, nowMillis = t0))
      assertTrue(repo.rewards.first().any { it.title == "Diamond Setup" })

      // Log +100 on day 1 -> duplicate tap same day is ignored; log +100 on next day -> 200 XP -> Silver III (Tier 2) -> unlocks rewards
      repo.logActivity(positive, nowMillis = t0 + 1_000L)
      assertEquals(100, repo.status.first().totalXp)
      repo.logActivity(positive, nowMillis = t0 + 2_000L) // same day duplicate tap blocked
      assertEquals(100, repo.status.first().totalXp)

      val unlocked = repo.logActivity(positive, nowMillis = dayNext)
      assertTrue(unlocked.any { it.title == "Guilt-Free Break" })
      assertTrue(unlocked.any { it.title == "Silver Treat" })

      var status = repo.status.first()
      assertEquals(200, status.totalXp)
      assertEquals(2, status.currentLevel)

      // Negative log (-30 -> 170 XP -> demotes to Bronze I / Tier 1), then Undo back to 200 XP (Silver III / Tier 2)
      repo.logActivity(negative, nowMillis = dayNext + 3_000L)
      status = repo.status.first()
      assertEquals(170, status.totalXp)
      assertEquals(1, status.currentLevel)
      val latestNegLog = repo.todayLogs.first().first { it.points < 0 }
      repo.undoActivityLog(latestNegLog.id, nowMillis = dayNext + 4_000L)
      status = repo.status.first()
      assertEquals(200, status.totalXp)
      assertEquals(2, status.currentLevel)

      // Delete custom reward
      val setupReward = repo.rewards.first().first { it.title == "Diamond Setup" }
      repo.deleteReward(setupReward.id)
      assertFalse(repo.rewards.first().any { it.title == "Diamond Setup" })
    }

  @Test
  fun `finish day allows only one completion per calendar date and tracks consecutive vs missed days`() =
    runBlocking {
      val day1Morning = localMillis(2026, 12, 10, 10)
      val day1Night = localMillis(2026, 12, 10, 22)
      val day2Noon = localMillis(2026, 12, 11, 12)
      val day4Noon = localMillis(2026, 12, 13, 12) // skipped Dec 12

      repo.ensureInitializedAndCheckMissedDays(nowMillis = day1Morning)
      repo.addHabit("Focus Block", 25)
      val habit = repo.habits.first().single()

      repo.logActivity(habit, nowMillis = day1Morning + 1_000L)
      val firstFinish = repo.finishDay(nowMillis = day1Morning + 2_000L)
      assertTrue(firstFinish is FinishDayOutcome.Completed)
      assertEquals(1, (firstFinish as FinishDayOutcome.Completed).result.newStreak)

      // Attempt duplicate Finish Day later on the same calendar date -> blocked
      val duplicateFinish = repo.finishDay(nowMillis = day1Night)
      assertTrue(duplicateFinish is FinishDayOutcome.AlreadyCompletedToday)
      assertEquals(1, repo.allHistory.first().size)
      assertEquals(1, repo.status.first().currentStreak)

      // Day 2: streak stays intact on resume and advances to 2 after finishing Day 2
      repo.ensureInitializedAndCheckMissedDays(nowMillis = day2Noon)
      assertEquals(1, repo.status.first().currentStreak)
      repo.logActivity(habit, nowMillis = day2Noon + 1_000L)
      val secondFinish = repo.finishDay(nowMillis = day2Noon + 2_000L)
      assertTrue(secondFinish is FinishDayOutcome.Completed)
      assertEquals(2, (secondFinish as FinishDayOutcome.Completed).result.newStreak)
      assertEquals(2, repo.allHistory.first().size)

      // Day 4 (missed Dec 12): streak resets cleanly on resume
      repo.ensureInitializedAndCheckMissedDays(nowMillis = day4Noon)
      assertEquals(0, repo.status.first().currentStreak)
    }

  @Test
  fun `existing user progress is preserved and never automatically reset`() =
    runBlocking {
      val dayYesterday = localMillis(2026, 12, 15, 18)
      val dayToday = localMillis(2026, 12, 16, 10)

      dao.insertHabit(HabitEntity(title = "Existing Routine", points = 40, isStarter = true))
      dao.insertDayHistory(
        DayHistoryEntity(
          dayNumber = 1,
          score = 130,
          isWin = true,
          penaltyDaysAssigned = 0,
          completedAt = dayYesterday,
          dateKey = "2026-12-15",
        )
      )
      dao.upsertStatus(
        DisciplineStatusEntity(
          id = 1,
          currentStreak = 5,
          remainingPenaltyDays = 0,
          totalDaysCompleted = 1,
          hasSeeded = true,
          lastEvaluatedAt = dayYesterday,
          lastEvaluatedDateKey = "2026-12-15",
          totalBonusXp = 250,
          lastBonusStreakAwarded = 0,
          hasCompletedOnboarding = true,
        )
      )

      repo.ensureInitializedAndCheckMissedDays(nowMillis = dayToday)

      val status = repo.status.first()
      val habits = repo.habits.first()
      val history = repo.allHistory.first()
      assertEquals(1, habits.size)
      assertEquals("Existing Routine", habits.single().title)
      assertEquals(1, history.size)
      assertEquals(5, status.currentStreak)
      assertEquals(380, status.totalXp) // 130 + 250 bonus -> Silver I (Tier 2)
      assertEquals(2, status.currentLevel)
      assertTrue(status.hasCompletedOnboarding)
    }

  @Test
  fun `resetAllAppData clears progress, history, habits, and custom rewards back to level 1`() =
    runBlocking {
      val now = localMillis(2026, 12, 16, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)
      repo.completeOnboarding(listOf(HabitTemplate("Deep Work", 120)))
      val habit = repo.habits.first().single()
      repo.logActivity(habit, nowMillis = now + 1_000L)
      repo.addCustomReward("Custom Trophy", "Treat", requiredLevel = 2, nowMillis = now)
      repo.finishDay(nowMillis = now + 2_000L)
      val sessionId = repo.createChatSession("Coaching", now)
      repo.saveChatMessage(sessionId, "user", "Hello coach", now)

      repo.resetAllAppData(clearChatHistory = true, nowMillis = now + 5_000L)

      val status = repo.status.first()
      assertEquals(0, status.totalXp)
      assertEquals(1, status.currentLevel)
      assertEquals(0, status.currentStreak)
      assertEquals(0, status.totalDaysCompleted)
      assertTrue(repo.habits.first().isEmpty())
      assertTrue(repo.allHistory.first().isEmpty())
      assertTrue(repo.todayLogs.first().isEmpty())
      assertTrue(repo.chatSessions.first().isEmpty())
      val resetRewards = repo.rewards.first()
      assertEquals(7, resetRewards.size)
      assertTrue(resetRewards.first { it.requiredLevel == 1 }.isUnlocked)
      assertTrue(resetRewards.filter { it.requiredLevel > 1 }.none { it.isUnlocked })
    }

  @Test
  fun `editing past history recalculates 7-day streak bonus XP and restores it when fixed`() =
    runBlocking {
      val day1 = localMillis(2026, 12, 1, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = day1)
      repo.addHabit("Focus", 30)
      val habit = repo.habits.first().single()

      // Finish 7 consecutive days (+30 XP each = 210 base + 250 7-day bonus = 460 XP)
      for (offset in 0..6) {
        val ts = localMillis(2026, 12, 1 + offset, 12)
        repo.logActivity(habit, nowMillis = ts)
        val outcome = repo.finishDay(nowMillis = ts + 1_000L)
        assertTrue(outcome is FinishDayOutcome.Completed)
      }

      var status = repo.status.first()
      assertEquals(7, status.currentStreak)
      assertEquals(250, status.totalBonusXp)
      assertEquals(460, status.totalXp)

      // Break Day 4 (Dec 4) by updating its activity to -20 XP -> streak breaks, 7-day bonus removed
      val day4 = repo.allHistory.first().first { it.dateKey == "2026-12-04" }
      val day4Log = dao.getLogsForHistoryDay(day4.id).single()
      repo.updatePastActivity(
        log = day4Log,
        newTitle = "Slip",
        newPoints = -20,
        nowMillis = localMillis(2026, 12, 7, 15),
      )

      status = repo.status.first()
      assertEquals(3, status.currentStreak)
      assertEquals(0, status.totalBonusXp)
      assertEquals(160, status.totalXp) // 6 * 30 - 20 = 160

      // Fix Day 4 back to +30 XP -> 7-day streak and +250 bonus XP restored
      val updatedDay4Log = dao.getLogsForHistoryDay(day4.id).single()
      repo.updatePastActivity(
        log = updatedDay4Log,
        newTitle = "Focus",
        newPoints = 30,
        nowMillis = localMillis(2026, 12, 7, 16),
      )

      status = repo.status.first()
      assertEquals(7, status.currentStreak)
      assertEquals(250, status.totalBonusXp)
      assertEquals(460, status.totalXp)
    }

  @Test
  fun `deleting the last activity of a past day removes the ghost history day entry`() =
    runBlocking {
      val now = localMillis(2026, 12, 10, 10)
      val pastDate = localMillis(2026, 12, 5, 12)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)

      repo.addPastActivity(
        dateMillis = pastDate,
        dateKey = "2026-12-05",
        title = "Evening Walk",
        points = 40,
        nowMillis = now,
      )
      assertEquals(1, repo.allHistory.first().size)
      assertEquals(40, repo.status.first().totalXp)

      val pastDay = repo.allHistory.first().single()
      val pastLog = dao.getLogsForHistoryDay(pastDay.id).single()
      repo.deletePastActivity(pastLog, nowMillis = now + 1_000L)

      assertTrue(repo.allHistory.first().isEmpty())
      val status = repo.status.first()
      assertEquals(0, status.totalDaysCompleted)
      assertEquals(0, status.currentStreak)
      assertEquals(0, status.totalXp)
    }

  @Test
  fun `rewards allow only one edit and re-evaluate lock state on required level change`() =
    runBlocking {
      val now = localMillis(2026, 12, 10, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)
      repo.addHabit("Deep Focus", 180)
      val habit = repo.habits.first().single()

      repo.addCustomReward("Coffee Break", "Treat", requiredLevel = 2, nowMillis = now)
      repo.addCustomReward("Wishlist Item", "Gear", requiredLevel = 5, nowMillis = now + 10L)
      repo.logActivity(habit, nowMillis = now + 1_000L) // 180 XP -> Silver III (Tier 2)

      var rewardA = repo.rewards.first().first { !it.isMilestone && it.title == "Coffee Break" }
      var rewardB = repo.rewards.first().first { !it.isMilestone && it.title == "Wishlist Item" }
      assertEquals(2, repo.status.first().currentLevel)
      assertTrue(rewardA.isUnlocked)
      assertFalse(rewardB.isUnlocked)

      // Edit Reward A once (raise 2 -> 5): relocks cleanly and marks hasBeenEdited = true
      assertTrue(repo.updateReward(rewardA, "New Monitor", "Big goal", 5, nowMillis = now + 2_000L))
      rewardA = repo.rewards.first().first { it.id == rewardA.id }
      assertEquals(5, rewardA.requiredLevel)
      assertFalse(rewardA.isUnlocked)
      assertTrue(rewardA.hasBeenEdited)
      assertEquals(null, rewardA.unlockedAt)

      // Second edit on Reward A must be rejected
      assertFalse(repo.updateReward(rewardA, "Changed Again", "Blocked", 1, nowMillis = now + 2_500L))
      rewardA = repo.rewards.first().first { it.id == rewardA.id }
      assertEquals("New Monitor", rewardA.title)
      assertEquals(5, rewardA.requiredLevel)

      // Edit Reward B once (lower 5 -> 2): unlocks immediately and locks further edits
      assertTrue(repo.updateReward(rewardB, "Earned Keyboard", "Unlocked now", 2, nowMillis = now + 3_000L))
      rewardB = repo.rewards.first().first { it.id == rewardB.id }
      assertTrue(rewardB.isUnlocked)
      assertTrue(rewardB.hasBeenEdited)
      assertFalse(repo.updateReward(rewardB, "Second Edit", "Blocked", 1, nowMillis = now + 3_500L))
    }

  @Test
  fun `reward completion checkboxes only toggle unlocked rewards, preserve on edit, and never mutate XP, level, or streak`() =
    runBlocking {
      val now = localMillis(2026, 12, 12, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)

      repo.addCustomReward(
        title = "Watch Movie",
        description = "Weekend treat",
        requiredLevel = 1,
        category = "Entertainment",
        nowMillis = now,
      )
      repo.addCustomReward(
        title = "Buy Book",
        description = "Philosophy",
        requiredLevel = 3,
        category = "Gear",
        nowMillis = now + 10L,
      )

      val rewardsInitial = repo.rewards.first()
      val unlockedCustom = rewardsInitial.first { it.title == "Watch Movie" }
      val lockedCustom = rewardsInitial.first { it.title == "Buy Book" }
      val unlockedMilestone = rewardsInitial.first { it.isMilestone && it.requiredLevel == 1 }
      val lockedMilestone = rewardsInitial.first { it.isMilestone && it.requiredLevel == 2 }

      assertTrue(unlockedCustom.isUnlocked)
      assertFalse(lockedCustom.isUnlocked)
      assertTrue(unlockedMilestone.isUnlocked)
      assertFalse(lockedMilestone.isUnlocked)

      // Ticking locked rewards must be ignored; ticking unlocked rewards works without altering XP/level/streak
      repo.toggleRewardCompletion(lockedCustom.id, isCompleted = true, nowMillis = now + 50L)
      repo.toggleRewardCompletion(lockedMilestone.id, isCompleted = true, nowMillis = now + 60L)
      repo.toggleRewardCompletion(unlockedCustom.id, isCompleted = true, nowMillis = now + 100L)
      repo.toggleRewardCompletion(unlockedMilestone.id, isCompleted = true, nowMillis = now + 200L)

      val afterTick = repo.rewards.first()
      assertFalse(afterTick.first { it.id == lockedCustom.id }.isCompleted)
      assertFalse(afterTick.first { it.id == lockedMilestone.id }.isCompleted)
      assertTrue(afterTick.first { it.id == unlockedCustom.id }.isCompleted)
      assertTrue(afterTick.first { it.id == unlockedMilestone.id }.isCompleted)

      val statusAfter = repo.status.first()
      assertEquals(0, statusAfter.totalXp)
      assertEquals(1, statusAfter.currentLevel)
      assertEquals(0, statusAfter.currentStreak)

      // Edit unlockedCustom once in place (keeping Level 1 so it stays unlocked) -> zero duplicates & isCompleted preserved
      assertTrue(
        repo.updateReward(
          reward = afterTick.first { it.id == unlockedCustom.id },
          newTitle = "Cinema Night",
          newDescription = "Updated description",
          newRequiredLevel = 1,
          newCategory = "Treat",
          nowMillis = now + 300L,
        )
      )

      val afterEdit = repo.rewards.first()
      val updatedCustom1 = afterEdit.first { it.id == unlockedCustom.id }
      assertEquals("Cinema Night", updatedCustom1.title)
      assertEquals("Treat", updatedCustom1.category)
      assertEquals(1, updatedCustom1.requiredLevel)
      assertTrue(updatedCustom1.isCompleted)
      assertTrue(updatedCustom1.hasBeenEdited)
      assertEquals(1, afterEdit.count { it.id == unlockedCustom.id })

      // Untick unlockedCustom -> only unlockedCustom becomes false; unlockedMilestone stays true
      repo.toggleRewardCompletion(unlockedCustom.id, isCompleted = false, nowMillis = now + 400L)
      val afterUntick = repo.rewards.first()
      assertFalse(afterUntick.first { it.id == unlockedCustom.id }.isCompleted)
      assertTrue(afterUntick.first { it.id == unlockedMilestone.id }.isCompleted)

      // Delete unlockedCustom -> removed cleanly without touching other rewards
      repo.deleteReward(unlockedCustom.id)
      val afterDelete = repo.rewards.first()
      assertFalse(afterDelete.any { it.id == unlockedCustom.id })
      assertTrue(afterDelete.any { it.id == lockedCustom.id })
      assertTrue(afterDelete.first { it.id == unlockedMilestone.id }.isCompleted)
    }

  @Test
  fun `database migration 6 to 7 preserves existing rewards and defaults new columns cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_v6_v7.db"
    context.deleteDatabase(dbName)

    val v6Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(6) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `rewards` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `requiredLevel` INTEGER NOT NULL,
                    `isMilestone` INTEGER NOT NULL,
                    `isUnlocked` INTEGER NOT NULL,
                    `unlockedAt` INTEGER,
                    `createdAt` INTEGER NOT NULL
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  """
                  INSERT INTO `rewards` (`id`, `title`, `description`, `requiredLevel`, `isMilestone`, `isUnlocked`, `unlockedAt`, `createdAt`)
                  VALUES (7, 'Legacy Custom Reward', 'Keep me safe', 3, 0, 1, 99999, 12345)
                  """.trimIndent()
                )
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
          )
          .build()
      )
    v6Helper.writableDatabase.close()
    v6Helper.close()

    val v7Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(7) {
              override fun onCreate(db: SupportSQLiteDatabase) = Unit

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                if (oldVersion == 6 && newVersion == 7) {
                  DisciplineDatabase.MIGRATION_6_7.migrate(db)
                }
              }
            }
          )
          .build()
      )

    try {
      val upgradedDb = v7Helper.writableDatabase
      upgradedDb.query(
        "SELECT title, description, requiredLevel, isMilestone, isUnlocked, unlockedAt, createdAt, category, isCompleted, completedAt FROM rewards WHERE id = 7"
      ).use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals("Legacy Custom Reward", cursor.getString(0))
        assertEquals("Keep me safe", cursor.getString(1))
        assertEquals(3, cursor.getInt(2))
        assertEquals(0, cursor.getInt(3))
        assertEquals(1, cursor.getInt(4))
        assertEquals(99999L, cursor.getLong(5))
        assertEquals(12345L, cursor.getLong(6))
        assertEquals("General", cursor.getString(7))
        assertEquals(0, cursor.getInt(8))
        assertTrue(cursor.isNull(9))
      }
    } finally {
      v7Helper.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `preloaded milestone reward can be edited once in place and persists across restarts`() =
    runBlocking {
      val now = localMillis(2026, 12, 12, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)

      val originalMilestone = repo.rewards.first().first { it.isMilestone && it.requiredLevel == 1 }
      repo.toggleRewardCompletion(originalMilestone.id, isCompleted = true, nowMillis = now + 50L)

      assertTrue(
        repo.updateReward(
          reward = originalMilestone,
          newTitle = "Custom Milestone Reward",
          newDescription = "Updated milestone goal",
          newRequiredLevel = 1,
          newCategory = "Treat",
          nowMillis = now + 100L,
        )
      )

      // Simulate restart -> edited milestone must remain updated and not be overwritten by defaults
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now + 200L)

      val allRewards = repo.rewards.first()
      val updated = allRewards.first { it.id == originalMilestone.id }
      assertEquals("Custom Milestone Reward", updated.title)
      assertEquals("Updated milestone goal", updated.description)
      assertEquals("Treat", updated.category)
      assertEquals(1, updated.requiredLevel)
      assertTrue(updated.isMilestone)
      assertTrue(updated.isUnlocked)
      assertTrue(updated.isCompleted)
      assertTrue(updated.hasBeenEdited)

      // Second edit on same milestone must fail
      assertFalse(
        repo.updateReward(
          reward = updated,
          newTitle = "Blocked Second Edit",
          newDescription = "No",
          newRequiredLevel = 1,
          newCategory = "Gear",
          nowMillis = now + 300L,
        )
      )
      assertEquals("Custom Milestone Reward", repo.rewards.first().first { it.id == originalMilestone.id }.title)
    }

  @Test
  fun `reward custom image upload succeeds only once per reward`() =
    runBlocking {
      val now = localMillis(2026, 12, 12, 10)
      repo.ensureInitializedAndCheckMissedDays(nowMillis = now)
      val milestone = repo.rewards.first().first { it.isMilestone }

      assertTrue(repo.setRewardCustomImageOnce(milestone.id, "/tmp/reward_first.jpg"))
      assertEquals("/tmp/reward_first.jpg", repo.rewards.first().first { it.id == milestone.id }.customImagePath)

      assertFalse(repo.setRewardCustomImageOnce(milestone.id, "/tmp/reward_second.jpg"))
      assertEquals("/tmp/reward_first.jpg", repo.rewards.first().first { it.id == milestone.id }.customImagePath)
    }

  @Test
  fun `database migration 7 to 8 replaces old milestones with 1 to 7 rewards and preserves custom rewards`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_v7_v8.db"
    context.deleteDatabase(dbName)

    val v7Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(7) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `discipline_status` (
                    `id` INTEGER NOT NULL PRIMARY KEY,
                    `currentStreak` INTEGER NOT NULL,
                    `remainingPenaltyDays` INTEGER NOT NULL,
                    `totalDaysCompleted` INTEGER NOT NULL,
                    `hasSeeded` INTEGER NOT NULL,
                    `lastEvaluatedAt` INTEGER NOT NULL,
                    `totalBonusXp` INTEGER NOT NULL,
                    `lastBonusStreakAwarded` INTEGER NOT NULL,
                    `totalXp` INTEGER NOT NULL,
                    `currentLevel` INTEGER NOT NULL,
                    `lastEvaluatedDateKey` TEXT NOT NULL,
                    `hasCompletedOnboarding` INTEGER NOT NULL
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  """
                  INSERT INTO `discipline_status` VALUES (1, 2, 0, 2, 1, 1000, 0, 0, 250, 3, '2026-12-10', 1)
                  """.trimIndent()
                )
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `rewards` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `requiredLevel` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `isMilestone` INTEGER NOT NULL,
                    `isUnlocked` INTEGER NOT NULL,
                    `unlockedAt` INTEGER,
                    `isCompleted` INTEGER NOT NULL,
                    `completedAt` INTEGER,
                    `createdAt` INTEGER NOT NULL
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  """
                  INSERT INTO `rewards` (`id`, `title`, `description`, `requiredLevel`, `category`, `isMilestone`, `isUnlocked`, `unlockedAt`, `isCompleted`, `completedAt`, `createdAt`)
                  VALUES
                    (1, 'IronWill Legend Crown', 'Old lv100', 100, 'General', 1, 0, NULL, 0, NULL, 100),
                    (2, 'My Custom Treat', 'Keep custom', 2, 'Treat', 0, 1, 500, 1, 600, 200)
                  """.trimIndent()
                )
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
          )
          .build()
      )
    v7Helper.writableDatabase.close()
    v7Helper.close()

    val v8Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(8) {
              override fun onCreate(db: SupportSQLiteDatabase) = Unit

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                if (oldVersion == 7 && newVersion == 8) {
                  DisciplineDatabase.MIGRATION_7_8.migrate(db)
                }
              }
            }
          )
          .build()
      )

    try {
      val upgradedDb = v8Helper.writableDatabase
      // Custom reward preserved with new defaults
      upgradedDb.query(
        "SELECT title, isMilestone, isCompleted, customImagePath, hasBeenEdited FROM rewards WHERE id = 2"
      ).use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals("My Custom Treat", cursor.getString(0))
        assertEquals(0, cursor.getInt(1))
        assertEquals(1, cursor.getInt(2))
        assertTrue(cursor.isNull(3))
        assertEquals(0, cursor.getInt(4))
      }
      // Old 1..100 milestone removed and replaced with 7 milestones (Levels 1..7), unlocked up to Level 3
      upgradedDb.query(
        "SELECT requiredLevel, isUnlocked FROM rewards WHERE isMilestone = 1 ORDER BY requiredLevel ASC"
      ).use { cursor ->
        val levels = mutableListOf<Pair<Int, Int>>()
        while (cursor.moveToNext()) {
          levels.add(cursor.getInt(0) to cursor.getInt(1))
        }
        assertEquals(7, levels.size)
        assertEquals((1..7).toList(), levels.map { it.first })
        assertEquals(listOf(1, 1, 1, 0, 0, 0, 0), levels.map { it.second })
      }
    } finally {
      v8Helper.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `habits enforce one-time daily check, stay locked after finishDay, reset next day, and re-enable on undo`() =
    runBlocking {
      val day1Morning = localMillis(2026, 12, 16, 9)
      val day1Afternoon = localMillis(2026, 12, 16, 15)
      val day1Night = localMillis(2026, 12, 16, 22)
      val day2Morning = localMillis(2026, 12, 17, 8)

      repo.ensureInitializedAndCheckMissedDays(nowMillis = day1Morning)
      repo.addHabit("Deep Focus 45m", 30)
      repo.addHabit("Scrolled Reels", -20)
      val mustDo = repo.habits.first().first { it.points > 0 }
      val dontDo = repo.habits.first().first { it.points < 0 }

      // 1. Tap MUST DO twice on same day -> awards +30 XP strictly ONCE
      repo.logActivity(mustDo, nowMillis = day1Morning)
      repo.logActivity(mustDo, nowMillis = day1Morning + 500L)
      assertEquals(30, repo.status.first().totalXp)
      assertEquals(1, repo.todayLogs.first().size)
      assertEquals("2026-12-16", repo.habits.first().first { it.id == mustDo.id }.lastCompletedDateKey)

      // 2. Tap DON'T DO twice on same day -> deducts -20 XP strictly ONCE
      repo.logActivity(dontDo, nowMillis = day1Afternoon)
      repo.logActivity(dontDo, nowMillis = day1Afternoon + 500L)
      assertEquals(10, repo.status.first().totalXp)
      assertEquals(2, repo.todayLogs.first().size)
      assertEquals("2026-12-16", repo.habits.first().first { it.id == dontDo.id }.lastCompletedDateKey)

      // 3. Edit MUST DO title while checked today -> remains checked for today (no double claim)
      repo.updateHabit(mustDo, "Deep Focus 60m", 40)
      repo.logActivity(repo.habits.first().first { it.id == mustDo.id }, nowMillis = day1Afternoon + 1_000L)
      assertEquals(10, repo.status.first().totalXp)

      // 4. Undo DON'T DO log -> XP returns to +30 and DON'T DO becomes checkable again today
      val dontDoLog = repo.todayLogs.first().first { it.points < 0 }
      repo.undoActivityLog(dontDoLog.id, nowMillis = day1Afternoon + 2_000L)
      assertEquals(30, repo.status.first().totalXp)
      assertEquals("", repo.habits.first().first { it.id == dontDo.id }.lastCompletedDateKey)

      // Check DON'T DO again -> 10 XP, locked again
      repo.logActivity(repo.habits.first().first { it.id == dontDo.id }, nowMillis = day1Afternoon + 3_000L)
      assertEquals(10, repo.status.first().totalXp)

      // 5. Finish day on Dec 16 -> MUST DO and DON'T DO MUST still remain locked for the rest of Dec 16
      val finishResult = repo.finishDay(nowMillis = day1Night)
      assertTrue(finishResult is FinishDayOutcome.Completed)
      assertEquals("2026-12-16", repo.habits.first().first { it.id == mustDo.id }.lastCompletedDateKey)
      assertEquals("2026-12-16", repo.habits.first().first { it.id == dontDo.id }.lastCompletedDateKey)
      repo.logActivity(repo.habits.first().first { it.id == mustDo.id }, nowMillis = day1Night + 1_000L)
      assertEquals(10, repo.status.first().totalXp)

      // 6. Next day (Dec 17) daily reset clears stale completion state and allows checking again
      repo.ensureInitializedAndCheckMissedDays(nowMillis = day2Morning)
      assertEquals("", repo.habits.first().first { it.id == mustDo.id }.lastCompletedDateKey)
      assertEquals("", repo.habits.first().first { it.id == dontDo.id }.lastCompletedDateKey)

      repo.logActivity(repo.habits.first().first { it.id == mustDo.id }, nowMillis = day2Morning + 1_000L)
      assertEquals(50, repo.status.first().totalXp) // 10 + 40 from updated MUST DO habit
      assertEquals("2026-12-17", repo.habits.first().first { it.id == mustDo.id }.lastCompletedDateKey)
    }

  @Test
  fun `database migration 8 to 9 preserves existing habits and syncs today logs completion`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_v8_v9.db"
    context.deleteDatabase(dbName)
    val now = System.currentTimeMillis()
    val todayKey = DisciplineRepository.formatDateKey(now)

    val v8Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(8) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `habits` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `points` INTEGER NOT NULL,
                    `isStarter` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `activity_logs` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `habitTitle` TEXT NOT NULL,
                    `points` INTEGER NOT NULL,
                    `loggedAt` INTEGER NOT NULL,
                    `historyDayId` INTEGER
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  "INSERT INTO `habits` (`id`, `title`, `points`, `isStarter`, `createdAt`) VALUES (1, 'Morning Walk', 20, 0, 100), (2, 'Junk Food', -15, 0, 200)"
                )
                db.execSQL(
                  "INSERT INTO `activity_logs` (`id`, `habitTitle`, `points`, `loggedAt`, `historyDayId`) VALUES (1, 'Morning Walk', 20, ?, NULL)",
                  arrayOf<Any>(now),
                )
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
          )
          .build()
      )
    v8Helper.writableDatabase.close()
    v8Helper.close()

    val v9Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(9) {
              override fun onCreate(db: SupportSQLiteDatabase) = Unit

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                if (oldVersion == 8 && newVersion == 9) {
                  DisciplineDatabase.MIGRATION_8_9.migrate(db)
                }
              }
            }
          )
          .build()
      )

    try {
      val upgradedDb = v9Helper.writableDatabase
      upgradedDb.query("SELECT id, title, points, lastCompletedDateKey FROM habits ORDER BY id ASC").use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals("Morning Walk", cursor.getString(1))
        assertEquals(20, cursor.getInt(2))
        assertEquals(todayKey, cursor.getString(3))

        assertTrue(cursor.moveToNext())
        assertEquals("Junk Food", cursor.getString(1))
        assertEquals(-15, cursor.getInt(2))
        assertEquals("", cursor.getString(3))
      }
      upgradedDb.query("SELECT habitId FROM activity_logs WHERE id = 1").use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertTrue(cursor.isNull(0))
      }
    } finally {
      v9Helper.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `database migration 9 to 10 converts saved totalXp into rank tier and preserves edited rewards`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_v9_v10.db"
    context.deleteDatabase(dbName)

    val v9Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(9) {
              override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `discipline_status` (
                    `id` INTEGER NOT NULL PRIMARY KEY,
                    `currentStreak` INTEGER NOT NULL,
                    `remainingPenaltyDays` INTEGER NOT NULL,
                    `totalDaysCompleted` INTEGER NOT NULL,
                    `hasSeeded` INTEGER NOT NULL,
                    `lastEvaluatedAt` INTEGER NOT NULL,
                    `totalBonusXp` INTEGER NOT NULL,
                    `lastBonusStreakAwarded` INTEGER NOT NULL,
                    `totalXp` INTEGER NOT NULL,
                    `currentLevel` INTEGER NOT NULL,
                    `lastEvaluatedDateKey` TEXT NOT NULL,
                    `hasCompletedOnboarding` INTEGER NOT NULL
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  "INSERT INTO `discipline_status` VALUES (1, 4, 0, 5, 1, 1000, 0, 0, 500, 5, '2026-12-16', 1)"
                )
                db.execSQL(
                  """
                  CREATE TABLE IF NOT EXISTS `rewards` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `requiredLevel` INTEGER NOT NULL,
                    `category` TEXT NOT NULL,
                    `isMilestone` INTEGER NOT NULL,
                    `isUnlocked` INTEGER NOT NULL,
                    `unlockedAt` INTEGER,
                    `isCompleted` INTEGER NOT NULL,
                    `completedAt` INTEGER,
                    `customImagePath` TEXT,
                    `hasBeenEdited` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL
                  )
                  """.trimIndent()
                )
                db.execSQL(
                  """
                  INSERT INTO `rewards` (`id`, `title`, `description`, `requiredLevel`, `category`, `isMilestone`, `isUnlocked`, `unlockedAt`, `isCompleted`, `completedAt`, `customImagePath`, `hasBeenEdited`, `createdAt`)
                  VALUES
                    (1, 'Day One Spark', 'Old lv1', 1, 'General', 1, 1, 100, 0, NULL, NULL, 0, 100),
                    (7, '7-Level Champion Feast', 'Old lv7', 7, 'Treat', 1, 0, NULL, 0, NULL, NULL, 0, 700),
                    (8, 'My Custom Edited Milestone', 'User edited', 2, 'Treat', 0, 1, 200, 1, 300, '/tmp/img.jpg', 1, 800)
                  """.trimIndent()
                )
              }

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
          )
          .build()
      )
    v9Helper.writableDatabase.close()
    v9Helper.close()

    val v10Helper =
      FrameworkSQLiteOpenHelperFactory().create(
        SupportSQLiteOpenHelper.Configuration.builder(context)
          .name(dbName)
          .callback(
            object : SupportSQLiteOpenHelper.Callback(10) {
              override fun onCreate(db: SupportSQLiteDatabase) = Unit

              override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                if (oldVersion == 9 && newVersion == 10) {
                  DisciplineDatabase.MIGRATION_9_10.migrate(db)
                }
              }
            }
          )
          .build()
      )

    try {
      val upgradedDb = v10Helper.writableDatabase
      upgradedDb.query("SELECT totalXp, currentLevel, currentStreak FROM discipline_status WHERE id = 1").use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals(500, cursor.getInt(0))
        // 500 RP maps cleanly to Gold III (RankTier 3)
        assertEquals(3, cursor.getInt(1))
        assertEquals(4, cursor.getInt(2))
      }
      upgradedDb.query("SELECT title FROM rewards WHERE id = 1").use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals("Bronze Spark", cursor.getString(0))
      }
      upgradedDb.query("SELECT title FROM rewards WHERE id = 7").use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals("Master Rank Feast", cursor.getString(0))
      }
      upgradedDb.query("SELECT title, customImagePath FROM rewards WHERE id = 8").use { cursor ->
        assertTrue(cursor.moveToFirst())
        assertEquals("My Custom Edited Milestone", cursor.getString(0))
        assertEquals("/tmp/img.jpg", cursor.getString(1))
      }
    } finally {
      v10Helper.close()
      context.deleteDatabase(dbName)
    }
  }
}
