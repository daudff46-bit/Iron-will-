package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.HabitTemplate
import com.example.data.LevelSystem
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleRed
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
  onComplete: (selectedTemplates: List<HabitTemplate>) -> Unit,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  val pagerState = rememberPagerState(pageCount = { 3 })
  val scope = rememberCoroutineScope()
  val templates = remember { LevelSystem.optionalStarterHabitTemplates() }
  var selectedTitles by remember { mutableStateOf(emptySet<String>()) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier.fillMaxSize().widthIn(max = 580.dp).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Surface(
              shape = CircleShape,
              color = extended.accentSoftContainer,
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Filled.Shield,
                  contentDescription = null,
                  tint = AppleBlue,
                  modifier = Modifier.size(19.dp),
                )
              }
            }
            Text(
              text = "IronWill",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onBackground,
            )
          }
          TextButton(
            onClick = { onComplete(emptyList()) },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("onboarding_skip_button"),
          ) {
            Text("Skip", color = extended.secondaryText)
          }
        }

        HorizontalPager(
          state = pagerState,
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { page ->
          when (page) {
            0 -> {
              OnboardingHighlightPage(
                icon = Icons.Filled.LocalFireDepartment,
                iconTint = extended.streakAccent,
                iconBg = extended.streakContainer,
                badge = "STEP 1 · DAILY XP",
                title = "Win Every Single Day",
                body =
                  "Log positive habits (+XP) and bad habits (-XP). Finish each calendar day at 0+ XP to keep your Fire Streak alive and avoid Penalty Lock.",
              )
            }
            1 -> {
              OnboardingHighlightPage(
                icon = Icons.Filled.EmojiEvents,
                iconTint = AppleBlue,
                iconBg = extended.accentSoftContainer,
                badge = "STEP 2 · RANKS & REWARDS",
                title = "Climb Ranks & Unlock Rewards",
                body =
                  "Every habit builds your persistent Rank Points across 8 competitive tiers from Bronze III to Grandmaster. Milestone rewards and your own custom rewards unlock automatically as you climb.",
              )
            }
            else -> {
              Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Surface(
                  shape = CircleShape,
                  color = extended.accentSoftContainer,
                  shadowElevation = 3.dp,
                  border = BorderStroke(0.5.dp, AppleBlue.copy(alpha = 0.35f)),
                  modifier = Modifier.size(72.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = Icons.Filled.AddTask,
                      contentDescription = null,
                      tint = AppleBlue,
                      modifier = Modifier.size(34.dp),
                    )
                  }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                  text = "STEP 3 · YOUR HABIT LIST",
                  style = MonoBadgeStyle,
                  color = extended.accentText,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = "Start Clean or Pick Ideas",
                  style = MaterialTheme.typography.headlineLarge,
                  color = MaterialTheme.colorScheme.onBackground,
                  textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text =
                    "You start fresh with 0 XP at Bronze III. Optionally tap any starter habit below to add it right away, or start completely blank.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = extended.secondaryText,
                  textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(16.dp))

                FlowRow(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  templates.forEach { tpl ->
                    val selected = tpl.title in selectedTitles
                    val positive = tpl.points >= 0
                    FilterChip(
                      selected = selected,
                      onClick = {
                        selectedTitles =
                          if (selected) selectedTitles - tpl.title
                          else selectedTitles + tpl.title
                      },
                      shape = PillShape,
                      leadingIcon =
                        if (selected) {
                          {
                            Icon(
                              imageVector = Icons.Filled.Check,
                              contentDescription = null,
                              modifier = Modifier.size(16.dp),
                            )
                          }
                        } else null,
                      label = {
                        Text(
                          text = "${tpl.title} (${formatSignedXp(tpl.points)} XP)",
                          color =
                            when {
                              selected -> AppleWhite
                              positive -> extended.accentText
                              else -> extended.negativeText
                            },
                        )
                      },
                      modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                      colors =
                        FilterChipDefaults.filterChipColors(
                          selectedContainerColor = if (positive) AppleBlue else AppleRed,
                          selectedLeadingIconColor = AppleWhite,
                          containerColor = MaterialTheme.colorScheme.surface,
                        ),
                      border = BorderStroke(0.5.dp, extended.subtleDivider),
                    )
                  }
                }
              }
            }
          }
        }

        // Page Indicators
        Row(
          modifier = Modifier.padding(vertical = 14.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          repeat(3) { idx ->
            val active = pagerState.currentPage == idx
            Box(
              modifier =
                Modifier.height(8.dp)
                  .width(if (active) 24.dp else 8.dp)
                  .clip(CircleShape)
                  .background(if (active) AppleBlue else extended.mutedPlaceholder.copy(alpha = 0.4f)),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (pagerState.currentPage > 0) {
            OutlinedButton(
              onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
              shape = PillShape,
              modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Text("Back", color = extended.secondaryText)
            }
          }

          Button(
            onClick = {
              if (pagerState.currentPage < 2) {
                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
              } else {
                val chosen = templates.filter { it.title in selectedTitles }
                onComplete(chosen)
              }
            },
            shape = PillShape,
            modifier =
              Modifier.weight(1.5f)
                .defaultMinSize(minHeight = 48.dp)
                .testTag("onboarding_primary_button"),
            colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
          ) {
            val label =
              when {
                pagerState.currentPage < 2 -> "Next"
                selectedTitles.isEmpty() -> "Start Clean"
                else -> "Start with ${selectedTitles.size} Habit(s)"
              }
            Text(
              text = label,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun OnboardingHighlightPage(
  icon: ImageVector,
  iconTint: Color,
  iconBg: Color,
  badge: String,
  title: String,
  body: String,
) {
  val extended = MaterialTheme.appleColors
  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 8.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      shape = CircleShape,
      color = iconBg,
      shadowElevation = 4.dp,
      border = BorderStroke(0.5.dp, extended.subtleDivider),
      modifier = Modifier.size(88.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = iconTint,
          modifier = Modifier.size(40.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(22.dp))
    Text(text = badge, style = MonoBadgeStyle, color = iconTint)
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = title,
      style = MaterialTheme.typography.headlineLarge,
      color = MaterialTheme.colorScheme.onBackground,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(10.dp))
    Text(
      text = body,
      style = MaterialTheme.typography.bodyLarge,
      color = extended.secondaryText,
      textAlign = TextAlign.Center,
    )
  }
}
