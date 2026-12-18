package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.ActivityLogEntity
import com.example.data.HabitEntity
import com.example.data.RankTransitionEvent
import com.example.data.XpDeltaNotice
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleMutedGray
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors
import java.util.Calendar
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private object IronWillRoute {
  const val HOME = "home"
  const val REWARDS = "rewards"
  const val HISTORY = "history"
  const val AI_COACH = "ai_coach"
  const val SETTINGS = "settings"
}

private data class NavTabItem(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val IRONWILL_TABS =
  listOf(
    NavTabItem(
      route = IronWillRoute.HOME,
      labelRes = R.string.nav_home,
      selectedIcon = Icons.Filled.Home,
      unselectedIcon = Icons.Outlined.Home,
      testTag = "nav_tab_home",
    ),
    NavTabItem(
      route = IronWillRoute.REWARDS,
      labelRes = R.string.nav_rewards,
      selectedIcon = Icons.Filled.EmojiEvents,
      unselectedIcon = Icons.Outlined.EmojiEvents,
      testTag = "nav_tab_rewards",
    ),
    NavTabItem(
      route = IronWillRoute.HISTORY,
      labelRes = R.string.nav_history,
      selectedIcon = Icons.Filled.History,
      unselectedIcon = Icons.Outlined.History,
      testTag = "nav_tab_history",
    ),
    NavTabItem(
      route = IronWillRoute.AI_COACH,
      labelRes = R.string.nav_ai_coach,
      selectedIcon = Icons.Filled.AutoAwesome,
      unselectedIcon = Icons.Outlined.AutoAwesome,
      testTag = "nav_tab_ai_coach",
    ),
    NavTabItem(
      route = IronWillRoute.SETTINGS,
      labelRes = R.string.nav_settings,
      selectedIcon = Icons.Filled.Settings,
      unselectedIcon = Icons.Outlined.Settings,
      testTag = "nav_tab_settings",
    ),
  )

private data class PendingPastActivityEdit(
  val log: ActivityLogEntity,
  val newTitle: String,
  val newPointsMagnitude: Int,
  val isPositive: Boolean,
  val dateLabel: String,
)

@Composable
fun DisciplineScreen(
  viewModel: DisciplineViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val aiServiceEnabled by viewModel.aiServiceEnabled.collectAsStateWithLifecycle()
  val rankTransitionEvent by viewModel.rankTransitionEvent.collectAsStateWithLifecycle()
  val latestXpDelta by viewModel.latestXpDelta.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }
  val haptic = LocalHapticFeedback.current
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshStreakStatus()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(viewModel) {
    viewModel.snackbarMessages.collect { message ->
      snackbarHostState.showSnackbar(message)
    }
  }

  LaunchedEffect(viewModel) {
    while (isActive) {
      val now = System.currentTimeMillis()
      val nextMidnight =
        Calendar.getInstance().apply {
          timeInMillis = now
          add(Calendar.DAY_OF_YEAR, 1)
          set(Calendar.HOUR_OF_DAY, 0)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 1)
          set(Calendar.MILLISECOND, 0)
        }.timeInMillis
      delay((nextMidnight - now).coerceAtLeast(1_000L))
      viewModel.refreshStreakStatus()
    }
  }

  when (val state = uiState) {
    is DisciplineUiState.Loading -> {
      Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
      ) { innerPadding ->
        Box(
          modifier = Modifier.fillMaxSize().padding(innerPadding),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
      }
    }

    is DisciplineUiState.Ready -> {
      val data = state.data
      if (!data.hasCompletedOnboarding) {
        OnboardingScreen(
          onComplete = { templates -> viewModel.completeOnboarding(templates) },
          modifier = modifier,
        )
        return
      }

      val navController = rememberNavController()
      val backStackEntry by navController.currentBackStackEntryAsState()
      val currentRoute = backStackEntry?.destination?.route ?: IronWillRoute.HOME

      fun navigateToTab(route: String) {
        navController.navigate(route) {
          popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
          }
          launchSingleTop = true
          restoreState = true
        }
      }

      var showAddHabitSheet by rememberSaveable { mutableStateOf(false) }
      var showTemplatesSheet by rememberSaveable { mutableStateOf(false) }
      var editingHabit by remember { mutableStateOf<HabitEntity?>(null) }
      var deletingHabit by remember { mutableStateOf<HabitEntity?>(null) }
      var showTodayLogs by rememberSaveable { mutableStateOf(false) }
      var showFireStreakDialog by rememberSaveable { mutableStateOf(false) }
      var showFinishConfirmation by rememberSaveable { mutableStateOf(false) }
      var showAllRanksSheet by rememberSaveable { mutableStateOf(false) }

      var showPastDatePicker by rememberSaveable { mutableStateOf(false) }
      var selectedPastDate by remember { mutableStateOf<SelectedPastDate?>(null) }
      var editingPastActivity by remember { mutableStateOf<ActivityLogEntity?>(null) }
      var pendingPastActivityEdit by remember { mutableStateOf<PendingPastActivityEdit?>(null) }
      var deletingPastActivity by remember { mutableStateOf<ActivityLogEntity?>(null) }

      val finishResult = data.latestFinishResult
      LaunchedEffect(finishResult) {
        if (finishResult != null && finishResult.isWin && finishResult.weeklyBonusAwarded == 0) {
          snackbarHostState.showSnackbar(
            message =
              "Day locked in as WIN (${formatSignedXp(finishResult.finalScore)} XP) · Streak: ${finishResult.newStreak}",
          )
          viewModel.dismissFinishResult()
        }
      }

      val visibleTabs =
        remember(aiServiceEnabled) {
          if (aiServiceEnabled) IRONWILL_TABS
          else IRONWILL_TABS.filterNot { it.route == IronWillRoute.AI_COACH }
        }

      LaunchedEffect(aiServiceEnabled, currentRoute) {
        if (!aiServiceEnabled && currentRoute == IronWillRoute.AI_COACH) {
          navigateToTab(IronWillRoute.HOME)
        }
      }

      Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
          ) {
            Column(modifier = Modifier.fillMaxWidth()) {
              HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.appleColors.subtleDivider)
              NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
              ) {
                visibleTabs.forEach { tab ->
                  val selected = currentRoute == tab.route
                  val labelText = stringResource(tab.labelRes)
                  NavigationBarItem(
                    selected = selected,
                    onClick = { navigateToTab(tab.route) },
                    icon = {
                      Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = labelText,
                      )
                    },
                    label = {
                      Text(
                        text = labelText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    colors =
                      NavigationBarItemDefaults.colors(
                        selectedIconColor = AppleBlue,
                        selectedTextColor = AppleBlue,
                        indicatorColor = AppleBlue.copy(alpha = 0.12f),
                        unselectedIconColor = AppleMutedGray,
                        unselectedTextColor = AppleMutedGray,
                      ),
                    modifier = Modifier.testTag(tab.testTag),
                  )
                }
              }
            }
          }
        },
      ) { innerPadding ->
        Box(
          modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
          NavHost(
            navController = navController,
            startDestination = IronWillRoute.HOME,
            modifier = Modifier.fillMaxSize(),
          ) {
            composable(IronWillRoute.HOME) {
              HomeDashboardTab(
                data = data,
                xpDeltaNotice = latestXpDelta,
                showTodayLogs = showTodayLogs,
                onToggleTodayLogs = { showTodayLogs = !showTodayLogs },
                onStreakClick = { showFireStreakDialog = true },
                onFinishDayClick = { showFinishConfirmation = true },
                onAddHabitClick = { showAddHabitSheet = true },
                onBrowseTemplatesClick = { showTemplatesSheet = true },
                onTapHabit = { habit ->
                  haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                  viewModel.logHabit(habit)
                },
                onEditHabit = { habit -> editingHabit = habit },
                onRequestDeleteHabit = { habit -> deletingHabit = habit },
                onUndoLog = { logId -> viewModel.undoActivityLog(logId) },
                onXpBarClick = { navigateToTab(IronWillRoute.REWARDS) },
                onSeeAllRanksClick = { showAllRanksSheet = true },
              )
            }

            composable(IronWillRoute.REWARDS) {
              RewardsScreen(
                data = data,
                onAddCustomReward = { title, desc, level, category, imageUri ->
                  viewModel.addCustomReward(title, desc, level, category, imageUri)
                },
                onUpdateReward = { reward, title, desc, level, category, imageUri ->
                  viewModel.updateReward(reward, title, desc, level, category, imageUri)
                },
                onDeleteReward = { rewardId -> viewModel.deleteReward(rewardId) },
                onToggleRewardCompleted = { rewardId, isCompleted ->
                  viewModel.toggleRewardCompletion(rewardId, isCompleted)
                },
                onUploadRewardImageOnce = { rewardId, uri ->
                  viewModel.uploadRewardCustomImageOnce(rewardId, uri)
                },
                onSeeAllRanksClick = { showAllRanksSheet = true },
              )
            }

            composable(IronWillRoute.HISTORY) {
              HistoryScreen(
                data = data,
                onLogPastDateClick = { showPastDatePicker = true },
                onAddActivityToDay = { picked -> selectedPastDate = picked },
                onEditPastActivity = { log -> editingPastActivity = log },
                onDeletePastActivity = { log -> deletingPastActivity = log },
              )
            }

            composable(IronWillRoute.AI_COACH) {
              if (aiServiceEnabled) {
                AiAssistantScreen(
                  viewModel = viewModel,
                  dashboardData = data,
                  onBack = null,
                )
              }
            }

            composable(IronWillRoute.SETTINGS) {
              SettingsScreen(
                data = data,
                aiServiceEnabled = aiServiceEnabled,
                onToggleAiService = { enabled -> viewModel.setAiServiceEnabled(enabled) },
                onAddTemplates = { templates -> viewModel.addHabitTemplates(templates) },
                onOpenAiCoach = {
                  if (aiServiceEnabled) {
                    navigateToTab(IronWillRoute.AI_COACH)
                  }
                },
                onReplayOnboarding = { viewModel.replayOnboarding() },
                onResetAppData = { clearChats -> viewModel.resetAllAppData(clearChats) },
              )
            }
          }
        }
      }

      if (showFireStreakDialog) {
        FireStreakDialog(
          currentStreak = data.currentStreak,
          totalBonusXp = data.totalBonusXp,
          nextMilestoneDays = data.nextMilestoneDays,
          nextMilestoneXp = data.nextMilestoneXp,
          onDismiss = { showFireStreakDialog = false },
        )
      }

      if (showAddHabitSheet) {
        HabitEditorBottomSheet(
          initialHabit = null,
          onDismiss = { showAddHabitSheet = false },
          onSave = { title, magnitude, isPositive ->
            viewModel.addCustomHabit(title, magnitude, isPositive)
            showAddHabitSheet = false
          },
        )
      }

      if (showTemplatesSheet) {
        HabitTemplatesBottomSheet(
          onDismiss = { showTemplatesSheet = false },
          onAddSelected = { templates ->
            viewModel.addHabitTemplates(templates)
            showTemplatesSheet = false
          },
        )
      }

      val currentEditingHabit = editingHabit
      if (currentEditingHabit != null) {
        HabitEditorBottomSheet(
          initialHabit = currentEditingHabit,
          onDismiss = { editingHabit = null },
          onSave = { title, magnitude, isPositive ->
            viewModel.updateHabit(currentEditingHabit, title, magnitude, isPositive)
            editingHabit = null
          },
        )
      }

      val currentDeletingHabit = deletingHabit
      if (currentDeletingHabit != null) {
        DeleteHabitConfirmationDialog(
          habit = currentDeletingHabit,
          onDismiss = { deletingHabit = null },
          onConfirm = {
            viewModel.deleteHabit(currentDeletingHabit.id)
            deletingHabit = null
          },
        )
      }

      if (showPastDatePicker) {
        PastDatePickerModal(
          onDismiss = { showPastDatePicker = false },
          onDateSelected = { picked ->
            showPastDatePicker = false
            selectedPastDate = picked
          },
        )
      }

      val activePastDate = selectedPastDate
      if (activePastDate != null) {
        PastActivityBottomSheet(
          dateLabel = activePastDate.displayLabel,
          existingHabits = data.allHabits,
          initialLog = null,
          onDismiss = { selectedPastDate = null },
          onSubmit = { title, magnitude, isPositive ->
            viewModel.addPastActivity(
              dateMillis = activePastDate.localMiddayMillis,
              dateKey = activePastDate.dateKey,
              title = title,
              pointsMagnitude = magnitude,
              isPositive = isPositive,
              targetHistoryDayId = activePastDate.targetHistoryDayId,
            )
            selectedPastDate = null
          },
        )
      }

      val activeEditingPastLog = editingPastActivity
      if (activeEditingPastLog != null) {
        val dateLabel = formatDisplayDate(activeEditingPastLog.loggedAt)
        PastActivityBottomSheet(
          dateLabel = dateLabel,
          existingHabits = data.allHabits,
          initialLog = activeEditingPastLog,
          onDismiss = { editingPastActivity = null },
          onSubmit = { title, magnitude, isPositive ->
            editingPastActivity = null
            pendingPastActivityEdit =
              PendingPastActivityEdit(
                log = activeEditingPastLog,
                newTitle = title,
                newPointsMagnitude = magnitude,
                isPositive = isPositive,
                dateLabel = dateLabel,
              )
          },
        )
      }

      val activePendingEdit = pendingPastActivityEdit
      if (activePendingEdit != null) {
        val signed =
          if (activePendingEdit.isPositive) activePendingEdit.newPointsMagnitude
          else -activePendingEdit.newPointsMagnitude
        EditPastActivityConfirmationDialog(
          title = activePendingEdit.newTitle,
          signedPoints = signed,
          dateLabel = activePendingEdit.dateLabel,
          onDismiss = { pendingPastActivityEdit = null },
          onConfirm = {
            viewModel.updatePastActivity(
              log = activePendingEdit.log,
              title = activePendingEdit.newTitle,
              pointsMagnitude = activePendingEdit.newPointsMagnitude,
              isPositive = activePendingEdit.isPositive,
            )
            pendingPastActivityEdit = null
          },
        )
      }

      val activeDeletingPastLog = deletingPastActivity
      if (activeDeletingPastLog != null) {
        DeletePastActivityConfirmationDialog(
          log = activeDeletingPastLog,
          dateLabel = formatDisplayDate(activeDeletingPastLog.loggedAt),
          onDismiss = { deletingPastActivity = null },
          onConfirm = {
            viewModel.deletePastActivity(activeDeletingPastLog)
            deletingPastActivity = null
          },
        )
      }

      if (showFinishConfirmation) {
        FinishDayConfirmationDialog(
          todayScore = data.todayScore,
          remainingPenaltyDays = data.remainingPenaltyDays,
          projectedPenaltyDays = data.projectedPenaltyDays,
          onDismiss = { showFinishConfirmation = false },
          onConfirm = {
            showFinishConfirmation = false
            viewModel.finishDay()
          },
        )
      }

      if (finishResult != null && !finishResult.isWin) {
        PenaltyTriggeredDialog(
          result = finishResult,
          onDismiss = { viewModel.dismissFinishResult() },
        )
      } else if (finishResult != null && finishResult.weeklyBonusAwarded > 0) {
        WeeklyBonusMilestoneDialog(
          result = finishResult,
          onDismiss = { viewModel.dismissFinishResult() },
        )
      }

      when (val rankEvent = rankTransitionEvent) {
        is RankTransitionEvent.RankUp -> {
          RankUpAnimationOverlay(
            event = rankEvent,
            onFinished = {
              viewModel.dismissRankTransitionEvent()
              if (currentRoute != IronWillRoute.HOME) {
                navigateToTab(IronWillRoute.HOME)
              }
            },
          )
        }
        is RankTransitionEvent.RankDown -> {
          RankDownNotificationOverlay(
            event = rankEvent,
            onDismiss = { viewModel.dismissRankTransitionEvent() },
          )
        }
        null -> Unit
      }

      if (showAllRanksSheet) {
        AllRanksBottomSheet(
          rankInfo = data.rankInfo,
          onDismiss = { showAllRanksSheet = false },
        )
      }
    }
  }
}

@Composable
private fun HomeDashboardTab(
  data: DisciplineDashboardData,
  xpDeltaNotice: XpDeltaNotice?,
  showTodayLogs: Boolean,
  onToggleTodayLogs: () -> Unit,
  onStreakClick: () -> Unit,
  onFinishDayClick: () -> Unit,
  onAddHabitClick: () -> Unit,
  onBrowseTemplatesClick: () -> Unit,
  onTapHabit: (HabitEntity) -> Unit,
  onEditHabit: (HabitEntity) -> Unit,
  onRequestDeleteHabit: (HabitEntity) -> Unit,
  onUndoLog: (Long) -> Unit,
  onXpBarClick: () -> Unit,
  onSeeAllRanksClick: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().widthIn(max = 600.dp),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        item(key = "top_bar", contentType = "top_bar") {
          DisciplineTopBar(
            currentStreak = data.currentStreak,
            isPenaltyLocked = data.isPenaltyLocked,
            onStreakClick = onStreakClick,
          )
        }

        if (data.isPenaltyLocked) {
          item(key = "penalty_banner", contentType = "penalty_banner") {
            PenaltyLockBanner(remainingDays = data.remainingPenaltyDays)
          }
        }

        item(key = "score_hero", contentType = "score_hero") {
          ScoreHeroCard(
            todayScore = data.todayScore,
            isPenaltyLocked = data.isPenaltyLocked,
            isTodayCompleted = data.isTodayCompleted,
            onFinishDayClick = onFinishDayClick,
          )
        }

        item(key = "habits_header", contentType = "section_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.section_daily_habits),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.appleColors.secondaryText,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )

            OutlinedButton(
              onClick = onAddHabitClick,
              shape = PillShape,
              modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("add_habit_button"),
              colors =
                ButtonDefaults.outlinedButtonColors(
                  containerColor = MaterialTheme.colorScheme.surface,
                  contentColor = MaterialTheme.colorScheme.onSurface,
                ),
              border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
            ) {
              Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = stringResource(R.string.cd_add_habit),
                tint = AppleBlue,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = stringResource(R.string.add_habit_button),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }

        if (data.allHabits.isEmpty()) {
          item(key = "habits_empty_state", contentType = "empty_card") {
            EmptyHabitsCard(
              onAddHabitClick = onAddHabitClick,
              onBrowseTemplatesClick = onBrowseTemplatesClick,
            )
          }
        } else {
          item(key = "must_dont_headers", contentType = "column_headers") {
            SideBySideHabitHeaders(
              mustDoCompleted = data.mustDoHabits.count { it.id in data.completedTodayHabitIds },
              mustDoTotal = data.mustDoHabits.size,
              dontDoChecked = data.dontDoHabits.count { it.id in data.completedTodayHabitIds },
              dontDoTotal = data.dontDoHabits.size,
            )
          }

          val rowCount = maxOf(data.mustDoHabits.size, data.dontDoHabits.size, 1)
          items(
            count = rowCount,
            key = { index ->
              val leftId = data.mustDoHabits.getOrNull(index)?.id ?: "emptyL_$index"
              val rightId = data.dontDoHabits.getOrNull(index)?.id ?: "emptyR_$index"
              "habit_split_${index}_${leftId}_${rightId}"
            },
            contentType = { "habit_split_row" },
          ) { index ->
            SideBySideHabitRow(
              rowIndex = index,
              mustDoHabit = data.mustDoHabits.getOrNull(index),
              dontDoHabit = data.dontDoHabits.getOrNull(index),
              showEmptyMustDoHint = data.mustDoHabits.isEmpty() && index == 0,
              showEmptyDontDoHint = data.dontDoHabits.isEmpty() && index == 0,
              completedTodayIds = data.completedTodayHabitIds,
              onTap = onTapHabit,
              onEdit = onEditHabit,
              onRequestDelete = onRequestDeleteHabit,
            )
          }
        }

        item(key = "today_log_header", contentType = "section_header") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.section_today_log),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.appleColors.secondaryText,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )

            OutlinedButton(
              onClick = onToggleTodayLogs,
              shape = PillShape,
              modifier =
                Modifier.defaultMinSize(minHeight = 48.dp)
                  .testTag("view_all_today_logs_button"),
              colors =
                ButtonDefaults.outlinedButtonColors(
                  containerColor = MaterialTheme.colorScheme.surface,
                  contentColor = MaterialTheme.colorScheme.onSurface,
                ),
              border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
            ) {
              Text(
                text =
                  if (showTodayLogs) stringResource(R.string.hide_button)
                  else stringResource(R.string.view_all_button),
                style = MaterialTheme.typography.labelLarge,
                color = AppleBlue,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Icon(
                imageVector =
                  if (showTodayLogs) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = AppleBlue,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }

        if (showTodayLogs) {
          if (data.todayLogs.isEmpty()) {
            item(key = "today_log_empty", contentType = "empty_card") {
              EmptySectionCard(
                icon = Icons.Outlined.TouchApp,
                message = stringResource(R.string.today_log_empty),
              )
            }
          } else {
            items(
              items = data.todayLogs,
              key = { log -> "log_${log.id}" },
              contentType = { "log_row" },
            ) { log ->
              val onUndoCallback = remember(log.id, onUndoLog) { { onUndoLog(log.id) } }
              ActivityLogRow(
                log = log,
                onUndo = onUndoCallback,
              )
            }
          }
        }

        item(key = "home_bottom_spacer", contentType = "spacer") {
          Spacer(modifier = Modifier.height(8.dp))
        }
      }
    }

    Box(
      modifier = Modifier.fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      RankDashboardCard(
        rankInfo = data.rankInfo,
        compact = true,
        xpDeltaNotice = xpDeltaNotice,
        onClick = onXpBarClick,
        onSeeAllRanksClick = onSeeAllRanksClick,
        modifier = Modifier.widthIn(max = 600.dp),
      )
    }
  }
}

@Composable
private fun EmptyHabitsCard(
  onAddHabitClick: () -> Unit,
  onBrowseTemplatesClick: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("habits_empty_card"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 3.dp,
    border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = stringResource(R.string.habits_empty_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = stringResource(R.string.habits_empty_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.appleColors.secondaryText,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onAddHabitClick,
          shape = PillShape,
          modifier =
            Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("empty_add_habit_button"),
          colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
        ) {
          Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.add_habit_button),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        OutlinedButton(
          onClick = onBrowseTemplatesClick,
          shape = PillShape,
          modifier =
            Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("empty_templates_button"),
          border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
        ) {
          Icon(
            Icons.Filled.AddTask,
            contentDescription = null,
            tint = AppleBlue,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.habits_browse_templates),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun SideBySideHabitHeaders(
  mustDoCompleted: Int,
  mustDoTotal: Int,
  dontDoChecked: Int,
  dontDoTotal: Int,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    HabitColumnHeaderPill(
      title = stringResource(R.string.section_positive_habits),
      countLabel = "$mustDoCompleted/$mustDoTotal",
      accentColor = AppleBlue,
      dotColor = AppleBlue,
      modifier = Modifier.weight(1f).testTag("must_do_section_header"),
    )
    HabitColumnHeaderPill(
      title = stringResource(R.string.section_negative_habits),
      countLabel = "$dontDoChecked/$dontDoTotal",
      accentColor = MaterialTheme.appleColors.negativeText,
      dotColor = MaterialTheme.appleColors.negativeAccent,
      modifier = Modifier.weight(1f).testTag("dont_do_section_header"),
    )
  }
}

@Composable
private fun HabitColumnHeaderPill(
  title: String,
  countLabel: String,
  accentColor: Color,
  dotColor: Color,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      modifier = Modifier.weight(1f),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = accentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Text(
      text = countLabel,
      style = MaterialTheme.typography.labelSmall,
      color = AppleMutedGray,
      maxLines = 1,
    )
  }
}

@Composable
private fun SideBySideHabitRow(
  rowIndex: Int,
  mustDoHabit: HabitEntity?,
  dontDoHabit: HabitEntity?,
  showEmptyMustDoHint: Boolean,
  showEmptyDontDoHint: Boolean,
  completedTodayIds: Set<Long>,
  onTap: (HabitEntity) -> Unit,
  onEdit: (HabitEntity) -> Unit,
  onRequestDelete: (HabitEntity) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.Top,
  ) {
    when {
      mustDoHabit != null -> {
        val isChecked = mustDoHabit.id in completedTodayIds
        val onTapHabit = remember(mustDoHabit, onTap) { { onTap(mustDoHabit) } }
        val onEditHabit = remember(mustDoHabit, onEdit) { { onEdit(mustDoHabit) } }
        val onDeleteHabit = remember(mustDoHabit, onRequestDelete) { { onRequestDelete(mustDoHabit) } }
        HabitQuickTapCard(
          habit = mustDoHabit,
          isCompletedToday = isChecked,
          onTap = onTapHabit,
          onEdit = onEditHabit,
          onRequestDelete = onDeleteHabit,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
      showEmptyMustDoHint -> {
        EmptyHabitColumnPlaceholder(
          message = stringResource(R.string.empty_must_do_hint),
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
      else -> Spacer(modifier = Modifier.weight(1f))
    }

    when {
      dontDoHabit != null -> {
        val isChecked = dontDoHabit.id in completedTodayIds
        val onTapHabit = remember(dontDoHabit, onTap) { { onTap(dontDoHabit) } }
        val onEditHabit = remember(dontDoHabit, onEdit) { { onEdit(dontDoHabit) } }
        val onDeleteHabit = remember(dontDoHabit, onRequestDelete) { { onRequestDelete(dontDoHabit) } }
        HabitQuickTapCard(
          habit = dontDoHabit,
          isCompletedToday = isChecked,
          onTap = onTapHabit,
          onEdit = onEditHabit,
          onRequestDelete = onDeleteHabit,
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
      showEmptyDontDoHint -> {
        EmptyHabitColumnPlaceholder(
          message = stringResource(R.string.empty_dont_do_hint),
          modifier = Modifier.weight(1f).fillMaxHeight(),
        )
      }
      else -> Spacer(modifier = Modifier.weight(1f))
    }
  }
}

@Composable
private fun EmptyHabitColumnPlaceholder(
  message: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.defaultMinSize(minHeight = 108.dp),
    shape = RoundedCornerShape(22.dp),
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 2.dp,
    border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
  ) {
    Box(
      modifier = Modifier.fillMaxSize().padding(14.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = AppleMutedGray,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun EmptySectionCard(
  icon: ImageVector,
  message: String,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 2.dp,
    border = BorderStroke(0.5.dp, MaterialTheme.appleColors.subtleDivider),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(18.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = AppleMutedGray,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.appleColors.secondaryText,
      )
    }
  }
}
