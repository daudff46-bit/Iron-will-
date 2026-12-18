package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.RankSystem
import com.example.data.RankTransitionEvent
import com.example.data.XpDeltaNotice
import com.example.ui.RankDashboardCard
import com.example.ui.RankDownNotificationOverlay
import com.example.ui.RankUpAnimationOverlay
import com.example.ui.theme.IronWillTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RankSystemUiTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun `rank dashboard card shows rank title, rank points, xp delta, and points to rank up`() {
    val rankInfo = RankSystem.progressForXp(500) // Gold III (450 -> 575, 50/125, 75 RP left)
    val deltaNotice = XpDeltaNotice(id = 1L, deltaXp = 50, newTotalXp = 500, rankTitle = "Gold III")

    composeRule.setContent {
      IronWillTheme {
        RankDashboardCard(
          rankInfo = rankInfo,
          compact = true,
          xpDeltaNotice = deltaNotice,
        )
      }
    }

    composeRule.onNodeWithTag("persistent_total_xp_bar").assertIsDisplayed()
    composeRule.onNodeWithText("Gold III").assertIsDisplayed()
    composeRule.onNodeWithText("500 RP").assertIsDisplayed()
    composeRule.onNodeWithText("+50 XP").assertIsDisplayed()
    composeRule.onNodeWithText("75 RP left").assertIsDisplayed()
  }

  @Test
  fun `rank up animation displays title, new rank, earned xp, and returns cleanly`() {
    composeRule.mainClock.autoAdvance = false
    val prevRank = RankSystem.progressForXp(140) // Bronze I
    val newRank = RankSystem.progressForXp(200) // Silver III
    var finished = false

    composeRule.setContent {
      IronWillTheme {
        RankUpAnimationOverlay(
          event =
            RankTransitionEvent.RankUp(
              id = 1L,
              previousRank = prevRank,
              newRank = newRank,
              xpDelta = 60,
            ),
          onFinished = { finished = true },
        )
      }
    }

    composeRule.onNodeWithTag("rank_up_overlay").assertIsDisplayed()
    composeRule.mainClock.advanceTimeBy(1_900L)
    composeRule.waitForIdle()

    composeRule.onNodeWithText("RANK UP!").assertIsDisplayed()
    composeRule.onAllNodesWithText("Silver III").onFirst().assertIsDisplayed()
    composeRule.onNodeWithText("+60 XP EARNED").assertIsDisplayed()
    composeRule.onNodeWithText("200 RP").assertIsDisplayed()

    composeRule.onNodeWithTag("rank_up_continue_button").performClick()
    assertTrue(finished)
  }

  @Test
  fun `rank down warning displays demotion transition, lost xp, and dismisses cleanly`() {
    composeRule.mainClock.autoAdvance = false
    val prevRank = RankSystem.progressForXp(190) // Silver III
    val newRank = RankSystem.progressForXp(140) // Bronze I
    var dismissed = false

    composeRule.setContent {
      IronWillTheme {
        RankDownNotificationOverlay(
          event =
            RankTransitionEvent.RankDown(
              id = 2L,
              previousRank = prevRank,
              newRank = newRank,
              xpDelta = -50,
            ),
          onDismiss = { dismissed = true },
        )
      }
    }

    composeRule.mainClock.advanceTimeBy(300L)
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("rank_down_overlay").assertIsDisplayed()
    composeRule.onNodeWithText("RANK DOWN").assertIsDisplayed()
    composeRule.onNodeWithText("-50 XP").assertIsDisplayed()
    composeRule.onNodeWithText("Silver III → Bronze I").assertIsDisplayed()
    composeRule.onNodeWithText("Current Rank Points: 140 RP").assertIsDisplayed()

    composeRule.onNodeWithTag("rank_down_dismiss_button").performClick()
    assertTrue(dismissed)
  }
}
