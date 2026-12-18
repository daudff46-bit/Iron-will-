package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ai.ConnectionStatus
import com.example.ai.VoiceSessionController
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleOrange
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors

@Composable
fun AiAssistantScreen(
  viewModel: DisciplineViewModel,
  dashboardData: DisciplineDashboardData,
  onBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val assistantTab by viewModel.assistantTab.collectAsStateWithLifecycle()
  val geminiConfig by viewModel.geminiConfig.collectAsStateWithLifecycle()
  val geminiKeyTestState by viewModel.geminiKeyTestState.collectAsStateWithLifecycle()
  val geminiModelNotice by viewModel.geminiModelNotice.collectAsStateWithLifecycle()
  val isRefreshingModels by viewModel.isRefreshingModels.collectAsStateWithLifecycle()
  val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
  val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
  val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
  val chatTurnStatus by viewModel.chatTurnStatus.collectAsStateWithLifecycle()

  val elevenLabsConfig by viewModel.elevenLabsConfig.collectAsStateWithLifecycle()
  val elevenLabsTestState by viewModel.elevenLabsTestState.collectAsStateWithLifecycle()
  val voiceChoices by viewModel.voiceChoices.collectAsStateWithLifecycle()
  val hasLoadedAccountVoices by viewModel.hasLoadedAccountVoices.collectAsStateWithLifecycle()
  val isFetchingVoices by viewModel.isFetchingVoices.collectAsStateWithLifecycle()
  val voiceTurns by viewModel.voiceTurns.collectAsStateWithLifecycle()
  val voiceTurnStatus by viewModel.voiceTurnStatus.collectAsStateWithLifecycle()
  val autoListenNextTurn by viewModel.autoListenNextTurn.collectAsStateWithLifecycle()
  val lastVoiceRetryAction by viewModel.lastVoiceRetryAction.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val canAutoListenNextTurn by
    rememberUpdatedState(
      autoListenNextTurn &&
        assistantTab == AiAssistantTab.VOICE &&
        elevenLabsConfig.isConfigured &&
        geminiConfig.hasKey &&
        voiceTurnStatus is VoiceTurnStatus.Idle
    )
  lateinit var voiceController: VoiceSessionController
  voiceController = remember(context) {
    VoiceSessionController(
      context = context,
      onSpeechRecognized = { transcript -> viewModel.sendVoiceTranscript(transcript) },
      onAudioCapturedForTranscription = { audioFile ->
        viewModel.transcribeAndSendVoiceAudio(
          audioFile = audioFile,
          onTranscribingFinished = { voiceController.setProcessing(false) },
          onTranscriptionFailed = { errMsg -> voiceController.reportProcessingError(errMsg) },
        )
      },
      onTurnPlaybackFinished = {
        voiceController.scheduleAutoListenAfterPlayback(delayMs = 360L) {
          canAutoListenNextTurn &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        }
      },
    )
  }
  val voiceEngineState by voiceController.state.collectAsStateWithLifecycle()

  LaunchedEffect(voiceEngineState.errorMessage) {
    if (voiceEngineState.errorMessage != null) {
      viewModel.markVoiceSpeechCaptureFailed()
    }
  }

  LaunchedEffect(viewModel.voiceSpeakRequests) {
    viewModel.voiceSpeakRequests.collect { req ->
      voiceController.speakReply(
        apiKey = req.apiKey,
        voiceId = req.voiceId,
        text = req.text,
        turnId = req.turnId,
        onError = { err, kind ->
          viewModel.reportElevenLabsRuntimeError(err, kind)
        },
      )
    }
  }

  LaunchedEffect(assistantTab) {
    if (assistantTab != AiAssistantTab.VOICE) {
      voiceController.cancelListening()
      voiceController.stopAudioPlayback()
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, voiceController) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        voiceController.cancelListening()
        voiceController.stopAudioPlayback()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      voiceController.release()
    }
  }

  if (onBack != null) {
    BackHandler {
      voiceController.cancelListening()
      voiceController.stopAudioPlayback()
      onBack()
    }
  }

  val geminiConnectionStatus =
    remember(geminiConfig, geminiKeyTestState) { viewModel.computeGeminiConnectionStatus() }
  val elevenLabsConnectionStatus =
    remember(elevenLabsConfig, elevenLabsTestState) { viewModel.computeElevenLabsConnectionStatus() }

  val onSelectTab = remember(viewModel) { { tab: AiAssistantTab -> viewModel.selectAssistantTab(tab) } }
  val onHeaderBack =
    remember(onBack, voiceController) {
      onBack?.let { cb ->
        {
          voiceController.cancelListening()
          voiceController.stopAudioPlayback()
          cb()
        }
      }
    }
  val onGetSavedGeminiKey = remember(viewModel) { { viewModel.getSavedGeminiKeyForEditing() } }
  val onTestGeminiKey = remember(viewModel) { { key: String, model: String -> viewModel.testGeminiApiKey(key, model) } }
  val onSaveGeminiKey = remember(viewModel) { { key: String, model: String -> viewModel.saveGeminiApiKey(key, model) } }
  val onRemoveGeminiKey = remember(viewModel) { { viewModel.removeGeminiApiKey() } }
  val onRefreshModels = remember(viewModel) { { key: String -> viewModel.refreshGeminiModels(key) } }
  val onDismissModelNotice = remember(viewModel) { { viewModel.dismissGeminiModelNotice() } }
  val onResetGeminiTestState = remember(viewModel) { { viewModel.resetGeminiTestState() } }
  val onSelectModel = remember(viewModel) { { modelId: String -> viewModel.selectGeminiModel(modelId) } }
  val onNewChat = remember(viewModel) { { viewModel.startNewChat() } }
  val onSelectSession = remember(viewModel) { { sessionId: Long -> viewModel.selectChatSession(sessionId) } }
  val onRenameSession =
    remember(viewModel) { { sessionId: Long, title: String -> viewModel.renameChatSession(sessionId, title) } }
  val onDeleteSession = remember(viewModel) { { sessionId: Long -> viewModel.deleteChatSession(sessionId) } }
  val onSendChatMessage = remember(viewModel) { { text: String -> viewModel.sendChatMessage(text) } }
  val onRetryChat = remember(viewModel) { { viewModel.retryLastChatMessage() } }
  val onSwitchModelAndRetry =
    remember(viewModel) { { modelId: String -> viewModel.switchModelAndRetryChat(modelId) } }
  val onDismissChatError = remember(viewModel) { { viewModel.dismissChatError() } }

  val onGetSavedElevenLabsKey = remember(viewModel) { { viewModel.getSavedElevenLabsKeyForEditing() } }
  val onFetchVoices = remember(viewModel) { { key: String -> viewModel.fetchElevenLabsVoices(key) } }
  val onPreviewVoice =
    remember(viewModel, voiceController, context) {
      { keyInput: String, voiceIdInput: String, voiceName: String ->
        voiceController.stopAudioPlayback()
        viewModel.testAndPreviewElevenLabsVoice(
          keyInput = keyInput,
          voiceIdInput = voiceIdInput,
          voiceNameInput = voiceName,
          cacheDir = context.cacheDir,
          onAudioReadyToPlay = { file -> voiceController.playPreviewFile(file) },
        )
      }
    }
  val onSaveVoiceConfig =
    remember(viewModel) {
      { keyInput: String, voiceIdInput: String, voiceName: String ->
        viewModel.saveElevenLabsConfig(keyInput, voiceIdInput, voiceName)
      }
    }
  val onClearVoiceConfig =
    remember(viewModel, voiceController) {
      {
        voiceController.stopAudioPlayback()
        voiceController.clearCachedTurnAudio()
        viewModel.removeElevenLabsConfig()
      }
    }
  val onResetElevenLabsTestState = remember(viewModel) { { viewModel.resetElevenLabsTestState() } }
  val onStartListening = remember(voiceController) { { voiceController.startListening() } }
  val onStopListening = remember(voiceController) { { voiceController.stopListening() } }
  val onReplayTurn =
    remember(viewModel, voiceController) {
      { turn: VoiceTurnItem ->
        val creds = viewModel.getActiveElevenLabsCredentials()
        if (creds != null) {
          voiceController.speakReply(
            apiKey = creds.first,
            voiceId = creds.second,
            text = turn.text,
            turnId = turn.id,
            onError = { err, kind -> viewModel.reportElevenLabsRuntimeError(err, kind) },
          )
        } else {
          viewModel.reportElevenLabsTestResult(
            success = false,
            message = "Save your ElevenLabs API key and Voice ID to play voice audio.",
          )
        }
      }
    }
  val onPauseAudioPlayback = remember(voiceController) { { voiceController.pauseAudioPlayback() } }
  val onResumeAudioPlayback = remember(voiceController) { { voiceController.resumeAudioPlayback() } }
  val onStopAudioPlayback = remember(voiceController) { { voiceController.stopAudioPlayback() } }
  val onClearVoiceSession =
    remember(viewModel, voiceController) {
      {
        voiceController.stopAudioPlayback()
        voiceController.clearCachedTurnAudio()
        viewModel.clearVoiceSession()
      }
    }
  val onToggleAutoListen = remember(viewModel) { { viewModel.toggleAutoListenNextTurn() } }
  val onToggleDirectMicMode =
    remember(voiceController) { { enabled: Boolean -> voiceController.setDirectMicMode(enabled) } }
  val onDismissVoiceError =
    remember(viewModel, voiceController) {
      {
        voiceController.clearError()
        viewModel.dismissVoiceError()
      }
    }
  val currentRetryAction by rememberUpdatedState(lastVoiceRetryAction)
  val currentEngineError by rememberUpdatedState(voiceEngineState.errorMessage)
  val onRetryVoice =
    remember(viewModel, voiceController, onReplayTurn) {
      {
        voiceController.clearError()
        viewModel.dismissVoiceError()
        when (val action = currentRetryAction) {
          is VoiceRetryAction.RetryGeminiTurn ->
            viewModel.retryLastVoiceGeminiTurn(action.transcript, action.userTurnAlreadyAdded)
          is VoiceRetryAction.RetryTtsTurn -> onReplayTurn(action.turn)
          VoiceRetryAction.RetryListening, null -> {
            if (currentEngineError != null || action == VoiceRetryAction.RetryListening) {
              voiceController.startListening()
            } else {
              voiceController.startListening()
            }
          }
        }
      }
    }
  val onOpenChatSetup = remember(viewModel) { { viewModel.selectAssistantTab(AiAssistantTab.CHAT) } }

  Box(
    modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier.fillMaxSize().widthIn(max = 720.dp),
    ) {
      AssistantTopHeader(
        dashboardData = dashboardData,
        selectedTab = assistantTab,
        onSelectTab = onSelectTab,
        onBack = onHeaderBack,
      )

      when (assistantTab) {
        AiAssistantTab.CHAT -> {
          ChatModeContent(
            geminiConfig = geminiConfig,
            geminiConnectionStatus = geminiConnectionStatus,
            geminiKeyTestState = geminiKeyTestState,
            geminiModelNotice = geminiModelNotice,
            isRefreshingModels = isRefreshingModels,
            sessions = chatSessions,
            activeSessionId = activeSessionId,
            messages = chatMessages,
            chatTurnStatus = chatTurnStatus,
            getSavedKeyForEditing = onGetSavedGeminiKey,
            onTestGeminiKey = onTestGeminiKey,
            onSaveGeminiKey = onSaveGeminiKey,
            onRemoveGeminiKey = onRemoveGeminiKey,
            onRefreshModels = onRefreshModels,
            onDismissModelNotice = onDismissModelNotice,
            onResetGeminiTestState = onResetGeminiTestState,
            onSelectModel = onSelectModel,
            onNewChat = onNewChat,
            onSelectSession = onSelectSession,
            onRenameSession = onRenameSession,
            onDeleteSession = onDeleteSession,
            onSendMessage = onSendChatMessage,
            onRetry = onRetryChat,
            onSwitchModelAndRetry = onSwitchModelAndRetry,
            onDismissError = onDismissChatError,
            modifier = Modifier.weight(1f).fillMaxWidth(),
          )
        }

        AiAssistantTab.VOICE -> {
          VoiceAssistantModeContent(
            elevenLabsConfig = elevenLabsConfig,
            elevenLabsConnectionStatus = elevenLabsConnectionStatus,
            elevenLabsTestState = elevenLabsTestState,
            voiceChoices = voiceChoices,
            hasLoadedAccountVoices = hasLoadedAccountVoices,
            isFetchingVoices = isFetchingVoices,
            hasGeminiKey = geminiConfig.hasKey,
            voiceTurns = voiceTurns,
            voiceTurnStatus = voiceTurnStatus,
            voiceEngineState = voiceEngineState,
            autoListenNextTurn = autoListenNextTurn,
            canRetryVoice =
              lastVoiceRetryAction != null || voiceEngineState.errorMessage != null,
            getSavedElevenLabsKeyForEditing = onGetSavedElevenLabsKey,
            onFetchVoices = onFetchVoices,
            onPreviewVoice = onPreviewVoice,
            onSaveVoiceConfig = onSaveVoiceConfig,
            onClearVoiceConfig = onClearVoiceConfig,
            onResetElevenLabsTestState = onResetElevenLabsTestState,
            onStartListening = onStartListening,
            onStopListening = onStopListening,
            onReplayTurn = onReplayTurn,
            onPauseAudioPlayback = onPauseAudioPlayback,
            onResumeAudioPlayback = onResumeAudioPlayback,
            onStopAudioPlayback = onStopAudioPlayback,
            onClearVoiceSession = onClearVoiceSession,
            onToggleAutoListen = onToggleAutoListen,
            onToggleDirectMicMode = onToggleDirectMicMode,
            onRetryVoice = onRetryVoice,
            onDismissVoiceError = onDismissVoiceError,
            onOpenChatSetup = onOpenChatSetup,
            modifier = Modifier.weight(1f).fillMaxWidth(),
          )
        }
      }
    }
  }
}

@Composable
private fun AssistantTopHeader(
  dashboardData: DisciplineDashboardData,
  selectedTab: AiAssistantTab,
  onSelectTab: (AiAssistantTab) -> Unit,
  onBack: (() -> Unit)?,
) {
  val extended = MaterialTheme.appleColors
  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 2.dp,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (onBack != null) {
            IconButton(
              onClick = onBack,
              modifier = Modifier.testTag("assistant_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.ai_assistant_back),
                tint = MaterialTheme.colorScheme.onSurface,
              )
            }
          } else {
            Spacer(modifier = Modifier.width(6.dp))
          }

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.ai_assistant_title),
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            val scoreStr =
              if (dashboardData.todayScore >= 0) "+${dashboardData.todayScore}"
              else "${dashboardData.todayScore}"
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.LocalFireDepartment,
                contentDescription = null,
                tint = if (dashboardData.currentStreak > 0) AppleOrange else extended.mutedPlaceholder,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "${dashboardData.currentStreak}d streak · $scoreStr XP today",
                style = MaterialTheme.typography.bodySmall,
                color = extended.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(PillShape)
              .background(MaterialTheme.colorScheme.surfaceVariant)
              .padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ModeSegmentButton(
            label = stringResource(R.string.ai_mode_chat),
            icon = Icons.Filled.ChatBubbleOutline,
            selected = selectedTab == AiAssistantTab.CHAT,
            onClick = { onSelectTab(AiAssistantTab.CHAT) },
            modifier = Modifier.weight(1f).testTag("tab_chat_mode"),
          )
          ModeSegmentButton(
            label = stringResource(R.string.ai_mode_voice),
            icon = Icons.Filled.GraphicEq,
            selected = selectedTab == AiAssistantTab.VOICE,
            onClick = { onSelectTab(AiAssistantTab.VOICE) },
            modifier = Modifier.weight(1f).testTag("tab_voice_mode"),
          )
        }
      }
      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
    }
  }
}

@Composable
private fun ModeSegmentButton(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  Surface(
    modifier = modifier.defaultMinSize(minHeight = 48.dp).clip(PillShape).clickable(onClick = onClick),
    shape = PillShape,
    color = if (selected) AppleBlue else Color.Transparent,
    shadowElevation = if (selected) 2.dp else 0.dp,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (selected) AppleWhite else extended.secondaryText,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = if (selected) AppleWhite else extended.secondaryText,
        maxLines = 1,
      )
    }
  }
}

@Composable
fun ConnectionStatusBadge(
  status: ConnectionStatus,
  modifier: Modifier = Modifier,
) {
  val extended = MaterialTheme.appleColors
  val (label, containerColor, contentColor) =
    when (status) {
      ConnectionStatus.UNCONFIGURED ->
        Triple(stringResource(R.string.status_unconfigured), MaterialTheme.colorScheme.surfaceVariant, extended.mutedPlaceholder)
      ConnectionStatus.SAVED ->
        Triple(stringResource(R.string.status_saved), extended.streakContainer, extended.streakText)
      ConnectionStatus.TESTING ->
        Triple(stringResource(R.string.status_testing), extended.accentSoftContainer, extended.accentText)
      ConnectionStatus.CONNECTED ->
        Triple(stringResource(R.string.status_connected), extended.positiveContainer, extended.positiveText)
      ConnectionStatus.PERMISSION_REQUIRED ->
        Triple(stringResource(R.string.status_permission_required), extended.streakContainer, extended.streakText)
      ConnectionStatus.ERROR ->
        Triple(stringResource(R.string.status_error), extended.negativeContainer, extended.negativeText)
    }

  Surface(
    modifier = modifier,
    shape = PillShape,
    color = containerColor,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Box(
        modifier = Modifier.size(7.dp).clip(CircleShape).background(contentColor),
      )
      Text(
        text = label,
        style = MonoBadgeStyle,
        color = contentColor,
        maxLines = 1,
      )
    }
  }
}
