package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ActivityLogEntity
import com.example.data.DisciplineRepository
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors

@Composable
fun HistoryScreen(
  data: DisciplineDashboardData,
  onLogPastDateClick: () -> Unit,
  onAddActivityToDay: (SelectedPastDate) -> Unit,
  onEditPastActivity: (ActivityLogEntity) -> Unit,
  onDeletePastActivity: (ActivityLogEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  val totalDays = data.historyEntries.size
  val winDays = data.historyEntries.count { it.day.isWin }
  val extended = MaterialTheme.appleColors

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize().widthIn(max = 640.dp),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "history_summary_card", contentType = "summary_card") {
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("history_summary_card"),
          shape = MaterialTheme.shapes.extraLarge,
          color = MaterialTheme.colorScheme.surface,
          shadowElevation = 3.dp,
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            HistoryMetricColumn(label = "DAYS", value = totalDays.toString(), color = MaterialTheme.colorScheme.onSurface)
            HistoryMetricColumn(label = "WINS", value = winDays.toString(), color = extended.positiveText)
            HistoryMetricColumn(
              label = "STREAK",
              value = "${data.currentStreak}d",
              color = extended.streakText,
            )
            HistoryMetricColumn(
              label = "BONUS XP",
              value = "+${data.totalBonusXp}",
              color = extended.accentText,
            )
          }
        }
      }

      item(key = "history_header_row", contentType = "section_header") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.section_history_all),
            style = MaterialTheme.typography.labelMedium,
            color = extended.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          OutlinedButton(
            onClick = onLogPastDateClick,
            shape = PillShape,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("log_past_date_button"),
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Icon(
              imageVector = Icons.Filled.CalendarMonth,
              contentDescription = stringResource(R.string.cd_log_past_date),
              tint = AppleBlue,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.log_past_date_button),
              style = MaterialTheme.typography.labelLarge,
              color = AppleBlue,
            )
          }
        }
      }

      if (data.historyEntries.isEmpty()) {
        item(key = "history_empty_card", contentType = "empty_card") {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 2.dp,
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(18.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = extended.mutedPlaceholder,
                modifier = Modifier.size(22.dp),
              )
              Text(
                text = stringResource(R.string.history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = extended.secondaryText,
              )
            }
          }
        }
      } else {
        items(
          items = data.historyEntries,
          key = { item -> "history_${item.day.id}" },
          contentType = { "history_row" },
        ) { entryWithLogs ->
          val onAddToThisDay =
            remember(
              entryWithLogs.day.id,
              entryWithLogs.day.completedAt,
              entryWithLogs.day.dateKey,
              onAddActivityToDay,
            ) {
              {
                val millis = entryWithLogs.day.completedAt
                onAddActivityToDay(
                  SelectedPastDate(
                    localMiddayMillis = millis,
                    dateKey =
                      entryWithLogs.day.dateKey.ifEmpty {
                        DisciplineRepository.formatDateKey(millis)
                      },
                    displayLabel = formatDisplayDate(millis),
                    targetHistoryDayId = entryWithLogs.day.id,
                  )
                )
              }
            }
          DayHistoryRow(
            entryWithLogs = entryWithLogs,
            onAddActivityToDay = onAddToThisDay,
            onEditPastActivity = onEditPastActivity,
            onDeletePastActivity = onDeletePastActivity,
          )
        }
      }

      item(key = "history_bottom_spacer", contentType = "spacer") {
        Spacer(modifier = Modifier.height(16.dp))
      }
    }
  }
}

@Composable
private fun HistoryMetricColumn(
  label: String,
  value: String,
  color: Color,
) {
  val extended = MaterialTheme.appleColors
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(text = value, style = MonoBadgeStyle, color = color)
    Spacer(modifier = Modifier.height(2.dp))
    Text(text = label, style = MaterialTheme.typography.labelSmall, color = extended.secondaryText)
  }
}
