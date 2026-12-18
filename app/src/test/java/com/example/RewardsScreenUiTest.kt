package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.FinishDayResult
import com.example.data.LevelSystem
import com.example.data.RankSystem
import com.example.data.RewardEntity
import com.example.ui.DisciplineDashboardData
import com.example.ui.RewardsScreen
import com.example.ui.theme.IronWillTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RewardsScreenUiTest {
  @get:Rule val composeRule = createComposeRule()

  private fun sampleDashboard(rewards: List<RewardEntity>): DisciplineDashboardData {
    return DisciplineDashboardData(
      todayScore = 25,
      positiveHabitRows = emptyList(),
      negativeHabitRows = emptyList(),
      allHabits = emptyList(),
      todayLogs = emptyList(),
      historyEntries = emptyList(),
      currentStreak = 2,
      totalBonusXp = 0,
      nextMilestoneDays = 7,
      nextMilestoneXp = 250,
      remainingPenaltyDays = 0,
      projectedPenaltyDays = 0,
      latestFinishResult = null as FinishDayResult?,
      levelInfo = LevelSystem.progressForXp(110),
      rankInfo = RankSystem.progressForXp(110),
      rewards = rewards,
      isTodayCompleted = false,
      hasCompletedOnboarding = true,
      totalDaysCompleted = 2,
    )
  }

  @Test
  fun `locked reward hides checkbox and allows image upload while unlocked reward shows checkbox`() {
    val unlockedReward =
      RewardEntity(
        id = 1L,
        title = "Day One Spark",
        description = "Unlocked at Level 1",
        requiredLevel = 1,
        category = "General",
        isMilestone = true,
        isUnlocked = true,
        unlockedAt = 1_000L,
        isCompleted = false,
        hasBeenEdited = false,
      )
    val lockedReward =
      RewardEntity(
        id = 2L,
        title = "Movie / Show Time",
        description = "Locked until Level 4",
        requiredLevel = 4,
        category = "Entertainment",
        isMilestone = true,
        isUnlocked = false,
        unlockedAt = null,
        isCompleted = false,
        hasBeenEdited = true,
      )

    var toggledId: Long? = null
    var toggledValue: Boolean? = null

    composeRule.setContent {
      IronWillTheme {
        RewardsScreen(
          data = sampleDashboard(listOf(unlockedReward, lockedReward)),
          onAddCustomReward = { _, _, _, _, _ -> },
          onUpdateReward = { _, _, _, _, _, _ -> },
          onDeleteReward = {},
          onToggleRewardCompleted = { id, checked ->
            toggledId = id
            toggledValue = checked
          },
          onUploadRewardImageOnce = { _, _ -> },
        )
      }
    }

    // Scroll to unlocked milestone card -> shows checkbox and toggles cleanly
    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("reward_card_1"))
    composeRule.onNodeWithTag("reward_completed_checkbox_1").assertIsDisplayed().performClick()
    assertEquals(1L, toggledId)
    assertEquals(true, toggledValue)

    // Three-dot menu on unedited reward exposes Edit and opens editor with Rank chips
    composeRule.onNodeWithTag("reward_menu_1").performClick()
    composeRule.onNodeWithTag("edit_reward_1").assertIsDisplayed()
    composeRule.onNodeWithTag("edit_reward_1").performClick()
    composeRule.onNodeWithTag("reward_rank_chip_gold").performScrollTo().assertIsDisplayed()

    // Dismiss sheet by scrolling to save and verify locked milestone card hides checkbox and shows image upload
    composeRule.onNodeWithTag("save_reward_button").performScrollTo().performClick()
    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("reward_card_2"))
    assertTrue(composeRule.onAllNodesWithTag("reward_completed_checkbox_2").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithTag("upload_reward_image_2").assertIsDisplayed()
  }

  @Test
  fun `edited reward disables edit option inside three-dot menu`() {
    val editedReward =
      RewardEntity(
        id = 10L,
        title = "Edited Reward",
        description = "Already edited once",
        requiredLevel = 2,
        category = "Treat",
        isMilestone = false,
        isUnlocked = true,
        unlockedAt = 1_000L,
        isCompleted = false,
        customImagePath = "/tmp/already_uploaded.jpg",
        hasBeenEdited = true,
      )

    composeRule.setContent {
      IronWillTheme {
        RewardsScreen(
          data = sampleDashboard(listOf(editedReward)),
          onAddCustomReward = { _, _, _, _, _ -> },
          onUpdateReward = { _, _, _, _, _, _ -> },
          onDeleteReward = {},
          onToggleRewardCompleted = { _, _ -> },
          onUploadRewardImageOnce = { _, _ -> },
        )
      }
    }

    composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("reward_card_10"))

    // Image already uploaded -> upload button tag must NOT be present
    assertTrue(composeRule.onAllNodesWithTag("upload_reward_image_10").fetchSemanticsNodes().isEmpty())

    // Three-dot menu shows disabled Edit used (1/1) and Delete remains active
    composeRule.onNodeWithTag("reward_menu_10").performClick()
    composeRule.onNodeWithTag("edit_locked_reward_10").assertIsDisplayed().assertIsNotEnabled()
    composeRule.onNodeWithTag("delete_reward_10").assertIsDisplayed()
  }
}
