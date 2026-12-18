package com.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.data.HabitEntity
import com.example.ui.HabitEditorBottomSheet
import com.example.ui.HabitQuickTapCard
import com.example.ui.PastActivityBottomSheet
import com.example.ui.theme.IronWillTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeHabitsUiTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun `side by side must do and dont do cards align equally, disable after check, and preserve three-dot menu`() {
    val mustDo = HabitEntity(id = 1L, title = "Deep Focus 45m", points = 25)
    val dontDo = HabitEntity(id = 2L, title = "Mindless Scrolling", points = -15)

    var editedId: Long? = null
    var deletedId: Long? = null

    composeRule.setContent {
      var xpTotal by remember { mutableIntStateOf(0) }
      var completedIds by remember { mutableStateOf(emptySet<Long>()) }

      IronWillTheme {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "MUST DO",
              modifier = Modifier.weight(1f),
            )
            Text(
              text = "DON'T DO",
              modifier = Modifier.weight(1f),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            HabitQuickTapCard(
              habit = mustDo,
              isCompletedToday = mustDo.id in completedIds,
              onTap = {
                if (mustDo.id !in completedIds) {
                  completedIds = completedIds + mustDo.id
                  xpTotal += mustDo.points
                }
              },
              onEdit = { editedId = mustDo.id },
              onRequestDelete = { deletedId = mustDo.id },
              modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            HabitQuickTapCard(
              habit = dontDo,
              isCompletedToday = dontDo.id in completedIds,
              onTap = {
                if (dontDo.id !in completedIds) {
                  completedIds = completedIds + dontDo.id
                  xpTotal += dontDo.points
                }
              },
              onEdit = { editedId = dontDo.id },
              onRequestDelete = { deletedId = dontDo.id },
              modifier = Modifier.weight(1f).fillMaxHeight(),
            )
          }
          Text(text = "XP:$xpTotal")
        }
      }
    }

    composeRule.waitForIdle()

    // Verify MUST DO (left) and DON'T DO (right) appear side by side with equal widths
    val mustDoBounds = composeRule.onNodeWithTag("habit_card_1").getUnclippedBoundsInRoot()
    val dontDoBounds = composeRule.onNodeWithTag("habit_card_2").getUnclippedBoundsInRoot()
    assertTrue(
      "MUST DO card must sit strictly to the left of DON'T DO card",
      mustDoBounds.right < dontDoBounds.left,
    )
    assertTrue(
      "Both columns must have equal width",
      abs((mustDoBounds.right - mustDoBounds.left).value - (dontDoBounds.right - dontDoBounds.left).value) < 1f,
    )
    assertTrue(
      "Cards in the same row must align at the same top Y coordinate",
      abs(mustDoBounds.top.value - dontDoBounds.top.value) < 1f,
    )

    // Both circular check buttons start enabled
    composeRule.onNodeWithTag("habit_check_1").assertIsDisplayed().assertIsEnabled()
    composeRule.onNodeWithTag("habit_check_2").assertIsDisplayed().assertIsEnabled()

    // Tap MUST DO circular check -> adds +25 XP once and disables button
    composeRule.onNodeWithTag("habit_check_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("habit_check_1").assertIsNotEnabled()
    composeRule.onNodeWithText("XP:25").assertIsDisplayed()

    // Tap DON'T DO circular check -> deducts -15 XP once and disables button
    composeRule.onNodeWithTag("habit_check_2").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("habit_check_2").assertIsNotEnabled()
    composeRule.onNodeWithText("XP:10").assertIsDisplayed()

    // Three-dot menu still exposes Edit & Delete
    composeRule.onNodeWithTag("habit_menu_1").performClick()
    composeRule.onNodeWithTag("edit_habit_1").assertIsDisplayed().performClick()
    assertEquals(1L, editedId)

    composeRule.onNodeWithTag("habit_menu_2").performClick()
    composeRule.onNodeWithTag("delete_habit_2").assertIsDisplayed().performClick()
    assertEquals(2L, deletedId)
  }

  @Test
  fun `habit editor blocks XP above 100 and allows saving up to 100 XP`() {
    var savedPoints: Int? = null
    composeRule.setContent {
      IronWillTheme {
        HabitEditorBottomSheet(
          initialHabit = null,
          onDismiss = {},
          onSave = { _, pointsMagnitude, _ -> savedPoints = pointsMagnitude },
        )
      }
    }

    composeRule.onNodeWithTag("habit_title_input").performScrollTo().performTextInput("Deep Work")
    composeRule.onNodeWithTag("habit_points_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("habit_points_input").performTextInput("101")
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Max 100 XP per entry").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("save_habit_button").performScrollTo().assertIsNotEnabled()

    composeRule.onNodeWithTag("habit_points_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("habit_points_input").performTextInput("100")
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("save_habit_button").performScrollTo().assertIsEnabled().performClick()
    assertEquals(100, savedPoints)
  }

  @Test
  fun `past activity editor blocks XP above 100 and allows saving up to 100 XP`() {
    var submittedPoints: Int? = null
    composeRule.setContent {
      IronWillTheme {
        PastActivityBottomSheet(
          dateLabel = "Dec 16",
          existingHabits = emptyList(),
          initialLog = null,
          onDismiss = {},
          onSubmit = { _, pointsMagnitude, _ -> submittedPoints = pointsMagnitude },
        )
      }
    }

    composeRule.onNodeWithTag("past_activity_title_input").performScrollTo().performTextInput("Study Session")
    composeRule.onNodeWithTag("past_activity_points_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("past_activity_points_input").performTextInput("150")
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Max 100 XP per entry").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("save_past_activity_button").performScrollTo().assertIsNotEnabled()

    composeRule.onNodeWithTag("past_activity_points_input").performScrollTo().performTextClearance()
    composeRule.onNodeWithTag("past_activity_points_input").performTextInput("100")
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("save_past_activity_button").performScrollTo().assertIsEnabled().performClick()
    assertEquals(100, submittedPoints)
  }
}
