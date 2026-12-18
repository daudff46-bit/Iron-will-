package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun SettingsScreen(
  data: DisciplineDashboardData,
  aiServiceEnabled: Boolean,
  onToggleAiService: (Boolean) -> Unit,
  onAddTemplates: (List<HabitTemplate>) -> Unit,
  onOpenAiCoach: () -> Unit,
  onReplayOnboarding: () -> Unit,
  onResetAppData: (clearChatHistory: Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  var showTemplatesSheet by rememberSaveable { mutableStateOf(false) }
  var showResetConfirm by rememberSaveable { mutableStateOf(false) }
  var alsoClearChats by rememberSaveable { mutableStateOf(true) }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item(key = "settings_profile_summary", contentType = "profile_summary") {
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("settings_summary_card"),
          shape = MaterialTheme.shapes.extraLarge,
          color = MaterialTheme.colorScheme.surface,
          shadowElevation = 3.dp,
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "IRONWILL PROFILE",
              style = MaterialTheme.typography.labelMedium,
              color = extended.accentText,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Rank & Division",
                color = extended.secondaryText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${data.rankInfo.fullRankTitle} (${data.rankInfo.totalRankPoints} RP)",
                color = MaterialTheme.colorScheme.onSurface,
                style = MonoBadgeStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Total XP",
                color = extended.secondaryText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              Text("${data.rankInfo.totalXp} XP", color = extended.accentText, style = MonoBadgeStyle, maxLines = 1)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Fire Streak",
                color = extended.secondaryText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              Text("${data.currentStreak} day(s)", color = extended.streakText, style = MonoBadgeStyle, maxLines = 1)
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Rewards Unlocked",
                color = extended.secondaryText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              Text(
                "${data.unlockedRewardsCount} / ${data.totalRewardsCount}",
                color = extended.positiveText,
                style = MonoBadgeStyle,
                maxLines = 1,
              )
            }
          }
        }
      }

      item(key = "settings_ai_service", contentType = "settings_ai_service") {
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("settings_ai_service_card"),
          shape = MaterialTheme.shapes.extraLarge,
          color = MaterialTheme.colorScheme.surface,
          shadowElevation = 3.dp,
          border = BorderStroke(0.5.dp, if (aiServiceEnabled) AppleBlue.copy(alpha = 0.45f) else extended.subtleDivider),
        ) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clickable { onToggleAiService(!aiServiceEnabled) }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.AutoAwesome,
              contentDescription = null,
              tint = if (aiServiceEnabled) AppleBlue else extended.mutedPlaceholder,
              modifier = Modifier.size(22.dp),
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = "AI Service",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text =
                  if (aiServiceEnabled) "ON — AI Coach & Voice Assistant enabled"
                  else "OFF — AI Coach tab is hidden across the app",
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryText,
              )
            }
            Switch(
              checked = aiServiceEnabled,
              onCheckedChange = onToggleAiService,
              modifier = Modifier.testTag("settings_ai_service_switch"),
              colors =
                SwitchDefaults.colors(
                  checkedThumbColor = AppleWhite,
                  checkedTrackColor = AppleBlue,
                  uncheckedThumbColor = AppleWhite,
                  uncheckedTrackColor = extended.mutedPlaceholder.copy(alpha = 0.45f),
                  uncheckedBorderColor = extended.subtleDivider,
                ),
            )
          }
        }
      }

      item(key = "settings_tools", contentType = "settings_tools") {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.extraLarge,
          color = MaterialTheme.colorScheme.surface,
          shadowElevation = 3.dp,
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "CUSTOMIZATION & TOOLS",
              style = MaterialTheme.typography.labelMedium,
              color = extended.secondaryText,
            )

            OutlinedButton(
              onClick = { showTemplatesSheet = true },
              shape = PillShape,
              modifier =
                Modifier.fillMaxWidth()
                  .defaultMinSize(minHeight = 48.dp)
                  .testTag("settings_habit_templates_button"),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Icon(Icons.Filled.AddTask, contentDescription = null, tint = AppleBlue, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Browse Habit Templates", color = MaterialTheme.colorScheme.onSurface)
            }

            if (aiServiceEnabled) {
              OutlinedButton(
                onClick = onOpenAiCoach,
                shape = PillShape,
                modifier =
                  Modifier.fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("settings_open_ai_button"),
                border = BorderStroke(0.5.dp, AppleBlue.copy(alpha = 0.55f)),
              ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AppleBlue, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Configure AI Coach & Voice Keys", color = AppleBlue)
              }
            }

            OutlinedButton(
              onClick = onReplayOnboarding,
              shape = PillShape,
              modifier =
                Modifier.fillMaxWidth()
                  .defaultMinSize(minHeight = 48.dp)
                  .testTag("settings_replay_onboarding_button"),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Icon(Icons.Filled.HelpOutline, contentDescription = null, tint = AppleBlue, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("View Welcome Guide", color = MaterialTheme.colorScheme.onSurface)
            }
          }
        }
      }

      item(key = "settings_danger_zone", contentType = "danger_zone") {
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.extraLarge,
          color = extended.negativeContainer,
          border = BorderStroke(0.5.dp, extended.negativeAccent.copy(alpha = 0.4f)),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = extended.negativeAccent)
              Text(
                text = "DANGER ZONE",
                style = MaterialTheme.typography.labelMedium,
                color = extended.negativeText,
              )
            }
            Text(
              text =
                "Reset App Data deletes your habits, activity logs, completed day history, custom rewards, and resets Total XP to 0, Rank to Bronze III, and Streak to 0.",
              style = MaterialTheme.typography.bodyMedium,
              color = extended.negativeText.copy(alpha = 0.9f),
            )
            Button(
              onClick = { showResetConfirm = true },
              shape = PillShape,
              modifier =
                Modifier.fillMaxWidth()
                  .defaultMinSize(minHeight = 48.dp)
                  .testTag("reset_app_data_button"),
              colors = ButtonDefaults.buttonColors(containerColor = AppleRed, contentColor = AppleWhite),
            ) {
              Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Reset App Data", fontWeight = FontWeight.SemiBold)
            }
          }
        }
      }
    }
  }

  if (showTemplatesSheet) {
    HabitTemplatesBottomSheet(
      onDismiss = { showTemplatesSheet = false },
      onAddSelected = { selected ->
        onAddTemplates(selected)
        showTemplatesSheet = false
      },
    )
  }

  if (showResetConfirm) {
    AlertDialog(
      onDismissRequest = { showResetConfirm = false },
      containerColor = MaterialTheme.colorScheme.surface,
      icon = {
        Icon(
          imageVector = Icons.Filled.DeleteForever,
          contentDescription = null,
          tint = extended.negativeAccent,
          modifier = Modifier.size(32.dp),
        )
      },
      title = { Text("Reset All App Data?", color = MaterialTheme.colorScheme.onSurface) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text =
              "This permanently clears your habits, daily logs, history, streak, XP, rank (back to Bronze III), and custom rewards. This cannot be undone.",
            color = extended.secondaryText,
          )
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable { alsoClearChats = !alsoClearChats },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = alsoClearChats,
              onCheckedChange = { alsoClearChats = it },
              colors = CheckboxDefaults.colors(
                checkedColor = AppleBlue,
                checkmarkColor = AppleWhite,
              ),
            )
            Text(
              text = "Also delete saved AI Coach chats",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onResetAppData(alsoClearChats)
            showResetConfirm = false
          },
          shape = PillShape,
          modifier =
            Modifier.defaultMinSize(minHeight = 48.dp).testTag("confirm_reset_app_data_button"),
          colors = ButtonDefaults.buttonColors(containerColor = AppleRed, contentColor = AppleWhite),
        ) {
          Text("Reset Everything", fontWeight = FontWeight.SemiBold)
        }
      },
      dismissButton = {
        TextButton(
          onClick = { showResetConfirm = false },
          modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
          Text("Cancel", color = extended.secondaryText)
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HabitTemplatesBottomSheet(
  onDismiss: () -> Unit,
  onAddSelected: (List<HabitTemplate>) -> Unit,
) {
  val extended = MaterialTheme.appleColors
  val templates = remember { LevelSystem.optionalStarterHabitTemplates() }
  var selectedTitles by remember { mutableStateOf(emptySet<String>()) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Optional Habit Templates",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "Select any discipline habits or distraction traps you want to add to Home.",
        style = MaterialTheme.typography.bodyMedium,
        color = extended.secondaryText,
      )
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        templates.forEach { tpl ->
          val selected = tpl.title in selectedTitles
          FilterChip(
            selected = selected,
            onClick = {
              selectedTitles =
                if (selected) selectedTitles - tpl.title else selectedTitles + tpl.title
            },
            shape = PillShape,
            leadingIcon =
              if (selected) {
                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
              } else null,
            label = { Text("${tpl.title} (${formatSignedXp(tpl.points)} XP)") },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = AppleBlue,
                selectedLabelColor = AppleWhite,
                selectedLeadingIconColor = AppleWhite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                labelColor = extended.secondaryText,
              ),
            border = null,
          )
        }
      }

      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)

      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Text("Cancel", color = extended.secondaryText)
        }
        Button(
          onClick = {
            onAddSelected(templates.filter { it.title in selectedTitles })
          },
          enabled = selectedTitles.isNotEmpty(),
          shape = PillShape,
          modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
          colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
        ) {
          Text(
            text = "Add Selected (${selectedTitles.size})",
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}
