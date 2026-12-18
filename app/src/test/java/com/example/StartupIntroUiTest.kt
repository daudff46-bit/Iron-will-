package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.ui.DisciplineViewModel
import com.example.ui.IRONWILL_INTRO_DURATION_MS
import com.example.ui.IronWillStartupIntro
import com.example.ui.theme.IronWillTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupIntroUiTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun `startup intro reveals shield, brand name, tagline, and transitions to home automatically`() {
    var showIntro by mutableStateOf(true)
    var finishedCount = 0

    composeRule.mainClock.autoAdvance = false
    composeRule.setContent {
      IronWillTheme {
        Box(modifier = Modifier.fillMaxSize()) {
          Text(text = "HOME_READY")
          if (showIntro) {
            IronWillStartupIntro(
              onFinished = {
                finishedCount += 1
                showIntro = false
              },
            )
          }
        }
      }
    }

    // Initially intro is displayed and has not finished yet
    composeRule.onNodeWithTag("ironwill_startup_intro").assertIsDisplayed()
    composeRule.onNodeWithTag("intro_shield_logo").assertIsDisplayed()
    assertTrue(finishedCount == 0)

    // Mid-intro (~2.6s): IronWill brand title & DAILY DISCIPLINE LEDGER tagline are revealed
    composeRule.mainClock.advanceTimeBy(2600L)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("intro_brand_title").assertIsDisplayed()
    composeRule.onNodeWithText("DAILY DISCIPLINE LEDGER").assertIsDisplayed()
    assertTrue(finishedCount == 0)

    // Complete remaining intro duration -> transitions cleanly and removes intro overlay
    composeRule.mainClock.advanceTimeBy(IRONWILL_INTRO_DURATION_MS.toLong() + 200L)
    composeRule.waitForIdle()
    assertTrue(finishedCount == 1)
    assertFalse(showIntro)
    assertTrue(composeRule.onAllNodesWithTag("ironwill_startup_intro").fetchSemanticsNodes().isEmpty())
    composeRule.onNodeWithText("HOME_READY").assertIsDisplayed()
  }

  @Test
  fun `viewModel starts with startup intro enabled on fresh launch and stays false once finished`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = DisciplineViewModel(app)

    assertTrue(vm.showStartupIntro.value)
    vm.markStartupIntroFinished()
    assertFalse(vm.showStartupIntro.value)
  }
}
