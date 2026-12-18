package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.ai.ConnectionStatus
import com.example.ai.ElevenLabsConfigSnapshot
import com.example.ai.ElevenLabsVoiceOption
import com.example.ai.VoiceSessionState
import com.example.ui.theme.AppleBlue
import com.example.ui.theme.AppleDarkSurface
import com.example.ui.theme.AppleMutedGray
import com.example.ui.theme.AppleOrangeTextLight
import com.example.ui.theme.AppleRed
import com.example.ui.theme.AppleRedTextLight
import com.example.ui.theme.AppleWhite
import com.example.ui.theme.PillShape
import com.example.ui.theme.appleColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceAssistantModeContent(
  elevenLabsConfig: ElevenLabsConfigSnapshot,
  elevenLabsConnectionStatus: ConnectionStatus,
  elevenLabsTestState: ElevenLabsTestUiState,
  voiceChoices: List<ElevenLabsVoiceOption>,
  hasLoadedAccountVoices: Boolean,
  isFetchingVoices: Boolean,
  hasGeminiKey: Boolean,
  voiceTurns: List<VoiceTurnItem>,
  voiceTurnStatus: VoiceTurnStatus,
  voiceEngineState: VoiceSessionState,
  autoListenNextTurn: Boolean,
  canRetryVoice: Boolean = false,
  getSavedElevenLabsKeyForEditing: () -> String,
  onFetchVoices: (String) -> Unit,
  onPreviewVoice: (String, String, String) -> Unit,
  onSaveVoiceConfig: (String, String, String) -> Boolean,
  onClearVoiceConfig: () -> Unit,
  onResetElevenLabsTestState: () -> Unit,
  onStartListening: () -> Unit,
  onStopListening: () -> Unit,
  onReplayTurn: (VoiceTurnItem) -> Unit,
  onPauseAudioPlayback: () -> Unit,
  onResumeAudioPlayback: () -> Unit,
  onStopAudioPlayback: () -> Unit,
  onClearVoiceSession: () -> Unit,
  onToggleAutoListen: () -> Unit,
  onToggleDirectMicMode: (Boolean) -> Unit = {},
  onRetryVoice: () -> Unit = {},
  onDismissVoiceError: () -> Unit,
  onOpenChatSetup: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val extended = MaterialTheme.appleColors
  val listState = rememberLazyListState()

  var setupExpanded by rememberSaveable(elevenLabsConfig.isConfigured) {
    mutableStateOf(!elevenLabsConfig.isConfigured)
  }
  var keyInput by remember { mutableStateOf("") }
  var keyVisible by remember { mutableStateOf(false) }
  var voiceIdInput by rememberSaveable(elevenLabsConfig.voiceId) {
    mutableStateOf(elevenLabsConfig.voiceId)
  }
  var voiceNameInput by rememberSaveable(elevenLabsConfig.voiceName) {
    mutableStateOf(elevenLabsConfig.voiceName)
  }
  var micDeniedBanner by rememberSaveable { mutableStateOf(false) }

  val lifecycleOwner = LocalLifecycleOwner.current
  androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME && micDeniedBanner) {
        val granted =
          ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
          micDeniedBanner = false
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val micPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      micDeniedBanner = !granted
      if (granted) {
        onStartListening()
      }
    }

  LaunchedEffect(elevenLabsConfig.hasKey) {
    if (!elevenLabsConfig.hasKey) {
      keyInput = ""
    }
  }

  Column(modifier = modifier.fillMaxSize()) {
    // Voice Mode Header Strip
    Surface(
      modifier = Modifier.fillMaxWidth(),
      color = MaterialTheme.colorScheme.surface,
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            modifier =
              Modifier.weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(PillShape)
                .clickable { setupExpanded = !setupExpanded }
                .testTag("toggle_elevenlabs_setup_button"),
            shape = PillShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.RecordVoiceOver,
                contentDescription = null,
                tint = if (elevenLabsConfig.isConfigured) AppleBlue else extended.mutedPlaceholder,
                modifier = Modifier.size(18.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text =
                    if (elevenLabsConfig.voiceId.isNotBlank()) {
                      elevenLabsConfig.voiceName.ifBlank { elevenLabsConfig.voiceId }
                    } else {
                      stringResource(R.string.voice_setup_title)
                    },
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              ConnectionStatusBadge(status = elevenLabsConnectionStatus)
              Icon(
                imageVector = if (setupExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = extended.secondaryText,
              )
            }
          }

          if (voiceTurns.isNotEmpty()) {
            OutlinedButton(
              onClick = onClearVoiceSession,
              shape = PillShape,
              modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("voice_clear_session_button"),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Text(stringResource(R.string.voice_mode_clear_session), color = extended.secondaryText)
            }
          }
        }
        HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
      }
    }

    if (setupExpanded) {
      Column(
        modifier = Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()),
      ) {
        ElevenLabsSetupPanel(
          config = elevenLabsConfig,
          connectionStatus = elevenLabsConnectionStatus,
          testState = elevenLabsTestState,
          voiceChoices = voiceChoices,
          hasLoadedAccountVoices = hasLoadedAccountVoices,
          isFetchingVoices = isFetchingVoices,
          isPreviewPlaying = voiceEngineState.isPreviewPlaying,
          keyInput = keyInput,
          keyVisible = keyVisible,
          voiceIdInput = voiceIdInput,
          onKeyChange = {
            keyInput = it
            if (elevenLabsTestState !is ElevenLabsTestUiState.Idle) {
              onResetElevenLabsTestState()
            }
          },
          onToggleKeyVisible = { keyVisible = !keyVisible },
          onVoiceIdChange = { id ->
            voiceIdInput = id
            val match = voiceChoices.firstOrNull { it.voiceId == id.trim() }
            voiceNameInput = match?.name.orEmpty()
            if (elevenLabsTestState !is ElevenLabsTestUiState.Idle) {
              onResetElevenLabsTestState()
            }
          },
          onSelectVoiceOption = { option ->
            voiceIdInput = option.voiceId
            voiceNameInput = option.name
            if (elevenLabsTestState !is ElevenLabsTestUiState.Idle) {
              onResetElevenLabsTestState()
            }
          },
          onFetchVoices = { onFetchVoices(keyInput) },
          onPreviewVoice = {
            if (voiceEngineState.isPreviewPlaying) {
              onStopAudioPlayback()
            } else {
              onPreviewVoice(keyInput, voiceIdInput, voiceNameInput)
            }
          },
          onSave = {
            if (onSaveVoiceConfig(keyInput, voiceIdInput, voiceNameInput)) {
              keyInput = ""
              keyVisible = false
              setupExpanded = false
            }
          },
          onClear = {
            keyInput = ""
            voiceIdInput = ""
            voiceNameInput = ""
            onClearVoiceConfig()
          },
        )
      }
      return
    }

    // Main Voice Conversation Stage
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (voiceTurns.isEmpty() && voiceTurnStatus is VoiceTurnStatus.Idle) {
        Column(
          modifier = Modifier.fillMaxSize().padding(20.dp),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 4.dp,
            border = BorderStroke(0.5.dp, extended.subtleDivider),
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Surface(
                shape = CircleShape,
                color = extended.accentSoftContainer,
                modifier = Modifier.size(56.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = AppleBlue,
                    modifier = Modifier.size(28.dp),
                  )
                }
              }
              Text(
                text = stringResource(R.string.voice_mode_empty_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
              )
              Text(
                text = stringResource(R.string.voice_mode_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = extended.secondaryText,
                textAlign = TextAlign.Center,
              )

              if (!hasGeminiKey) {
                Surface(
                  modifier = Modifier.fillMaxWidth(),
                  shape = MaterialTheme.shapes.medium,
                  color = extended.streakContainer,
                  border = BorderStroke(0.5.dp, extended.streakAccent.copy(alpha = 0.45f)),
                ) {
                  Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Text(
                      text = stringResource(R.string.voice_mode_need_gemini_key),
                      style = MaterialTheme.typography.bodyMedium,
                      color = extended.streakText,
                    )
                    OutlinedButton(
                      onClick = onOpenChatSetup,
                      shape = PillShape,
                      modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                      border = BorderStroke(0.5.dp, extended.streakAccent),
                    ) {
                      Text(stringResource(R.string.voice_mode_go_to_chat_setup), color = extended.streakText)
                    }
                  }
                }
              }
            }
          }
        }
      } else {
        VoiceTurnsList(
          listState = listState,
          voiceTurns = voiceTurns,
          streamingPartialText = (voiceTurnStatus as? VoiceTurnStatus.Streaming)?.partialText,
          speakingTurnId = voiceEngineState.speakingTurnId,
          isSynthesizing = voiceEngineState.isSynthesizing,
          isSpeaking = voiceEngineState.isSpeaking,
          isPaused = voiceEngineState.isPaused,
          onReplayTurn = onReplayTurn,
          onPauseAudioPlayback = onPauseAudioPlayback,
          onResumeAudioPlayback = onResumeAudioPlayback,
          onStopAudioPlayback = onStopAudioPlayback,
        )
      }
    }

    // Voice Error Banners
    val combinedError =
      when {
        micDeniedBanner -> stringResource(R.string.voice_mode_mic_denied)
        voiceEngineState.errorMessage != null -> voiceEngineState.errorMessage
        voiceTurnStatus is VoiceTurnStatus.Error -> voiceTurnStatus.message
        else -> null
      }
    val showGeminiAction =
      voiceTurnStatus is VoiceTurnStatus.Error && voiceTurnStatus.isGeminiKeyIssue
    val showElevenLabsAction =
      (voiceTurnStatus is VoiceTurnStatus.Error && voiceTurnStatus.isElevenLabsIssue) ||
        voiceEngineState.errorMessage?.contains("ElevenLabs", ignoreCase = true) == true ||
        voiceEngineState.errorMessage?.contains("Voice ID", ignoreCase = true) == true ||
        voiceEngineState.errorMessage?.contains("permission", ignoreCase = true) == true

    if (combinedError != null) {
      Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.medium,
        color = extended.negativeContainer,
        border = BorderStroke(0.5.dp, extended.negativeAccent.copy(alpha = 0.4f)),
      ) {
        Column(
          modifier = Modifier.padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = combinedError,
            style = MaterialTheme.typography.bodyMedium,
            color = extended.negativeText,
          )
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (micDeniedBanner) {
              TextButton(
                onClick = {
                  val intent =
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                      data = Uri.fromParts("package", context.packageName, null)
                      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                  runCatching { context.startActivity(intent) }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("open_mic_settings_button"),
              ) {
                Text(stringResource(R.string.voice_mode_open_settings), color = AppleBlue)
              }
            } else if (!showGeminiAction && !showElevenLabsAction && canRetryVoice) {
              TextButton(
                onClick = {
                  micDeniedBanner = false
                  onRetryVoice()
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("voice_retry_button"),
              ) {
                Icon(
                  imageVector = Icons.Filled.Refresh,
                  contentDescription = null,
                  tint = AppleBlue,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.chat_retry), color = AppleBlue)
              }
            }
            if (!micDeniedBanner && voiceEngineState.isSpeechRecognitionAvailable) {
              val nextDirectMic = !voiceEngineState.useDirectMicCapture
              TextButton(
                onClick = {
                  onToggleDirectMicMode(nextDirectMic)
                  micDeniedBanner = false
                  onDismissVoiceError()
                  onStartListening()
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("voice_switch_capture_button"),
              ) {
                Text(
                  text =
                    if (nextDirectMic) "Use Direct Mic"
                    else "Use System Speech",
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
            if (showGeminiAction) {
              TextButton(
                onClick = onOpenChatSetup,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
              ) {
                Text(stringResource(R.string.voice_mode_go_to_chat_setup), color = AppleBlue)
              }
            }
            if (showElevenLabsAction) {
              TextButton(
                onClick = { setupExpanded = true },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
              ) {
                Text(stringResource(R.string.voice_setup_title), color = AppleBlue)
              }
            }
            TextButton(
              onClick = {
                micDeniedBanner = false
                onDismissVoiceError()
              },
              modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
              Text(stringResource(R.string.chat_dismiss), color = extended.negativeText)
            }
          }
        }
      }
    }

    // Bottom Interactive Microphone Control Stage
    VoiceControlDock(
      elevenLabsConfigured = elevenLabsConfig.isConfigured,
      hasGeminiKey = hasGeminiKey,
      voiceTurnStatus = voiceTurnStatus,
      voiceEngineState = voiceEngineState,
      autoListenNextTurn = autoListenNextTurn,
      onToggleAutoListen = onToggleAutoListen,
      onMicTap = {
        if (!elevenLabsConfig.isConfigured) {
          setupExpanded = true
          return@VoiceControlDock
        }
        if (voiceEngineState.isListening) {
          onStopListening()
        } else {
          val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
              PackageManager.PERMISSION_GRANTED
          if (granted) {
            micDeniedBanner = false
            onStartListening()
          } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
          }
        }
      },
      onPauseAudioPlayback = onPauseAudioPlayback,
      onResumeAudioPlayback = onResumeAudioPlayback,
      onStopAudioPlayback = onStopAudioPlayback,
      onOpenSetup = { setupExpanded = true },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElevenLabsSetupPanel(
  config: ElevenLabsConfigSnapshot,
  connectionStatus: ConnectionStatus,
  testState: ElevenLabsTestUiState,
  voiceChoices: List<ElevenLabsVoiceOption>,
  hasLoadedAccountVoices: Boolean,
  isFetchingVoices: Boolean,
  isPreviewPlaying: Boolean,
  keyInput: String,
  keyVisible: Boolean,
  voiceIdInput: String,
  onKeyChange: (String) -> Unit,
  onToggleKeyVisible: () -> Unit,
  onVoiceIdChange: (String) -> Unit,
  onSelectVoiceOption: (ElevenLabsVoiceOption) -> Unit,
  onFetchVoices: () -> Unit,
  onPreviewVoice: () -> Unit,
  onSave: () -> Unit,
  onClear: () -> Unit,
) {
  var dropdownExpanded by remember { mutableStateOf(false) }
  val extended = MaterialTheme.appleColors

  Surface(
    modifier = Modifier.fillMaxWidth().padding(12.dp),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 4.dp,
    border = BorderStroke(0.5.dp, extended.subtleDivider),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.voice_setup_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        ConnectionStatusBadge(status = connectionStatus)
      }

      Text(
        text = stringResource(R.string.voice_setup_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = extended.secondaryText,
      )

      if (config.hasKey) {
        Text(
          text = "Saved ElevenLabs key: ${config.maskedKey}",
          style = MaterialTheme.typography.labelMedium,
          color = extended.positiveText,
        )
      }

      OutlinedTextField(
        value = keyInput,
        onValueChange = { onKeyChange(it.take(256)) },
        modifier = Modifier.fillMaxWidth().testTag("elevenlabs_api_key_input"),
        shape = PillShape,
        label = { Text(stringResource(R.string.voice_setup_key_label)) },
        placeholder = {
          Text(
            text =
              if (config.hasKey) "Saved (${config.maskedKey}) — paste to replace"
              else stringResource(R.string.voice_setup_key_placeholder),
            color = extended.mutedPlaceholder,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        singleLine = true,
        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
          IconButton(
            onClick = onToggleKeyVisible,
            modifier = Modifier.testTag("elevenlabs_key_visibility_toggle"),
          ) {
            Icon(
              imageVector = if (keyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
              contentDescription =
                if (keyVisible) stringResource(R.string.key_hide_cd)
                else stringResource(R.string.key_show_cd),
              tint = extended.secondaryText,
            )
          }
        },
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AppleBlue,
            unfocusedBorderColor = extended.subtleDivider,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
          ),
      )

      OutlinedTextField(
        value = voiceIdInput,
        onValueChange = { onVoiceIdChange(it.take(64)) },
        modifier = Modifier.fillMaxWidth().testTag("elevenlabs_voice_id_input"),
        shape = PillShape,
        label = { Text(stringResource(R.string.voice_setup_voice_id_label)) },
        placeholder = { Text(stringResource(R.string.voice_setup_voice_id_placeholder), color = extended.mutedPlaceholder) },
        singleLine = true,
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AppleBlue,
            unfocusedBorderColor = extended.subtleDivider,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
          ),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.voice_setup_selection_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (hasLoadedAccountVoices) {
                "Account voices loaded (${voiceChoices.size} verified)"
              } else {
                "Starter IDs shown — tap Load My Voices to verify your account"
              },
            style = MaterialTheme.typography.bodySmall,
            color = if (hasLoadedAccountVoices) extended.positiveText else extended.secondaryText,
          )
        }

        Spacer(modifier = Modifier.width(8.dp))

        OutlinedButton(
          onClick = onFetchVoices,
          enabled = !isFetchingVoices,
          shape = PillShape,
          modifier =
            Modifier.defaultMinSize(minHeight = 48.dp)
              .testTag("elevenlabs_fetch_voices_button"),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          if (isFetchingVoices) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AppleBlue)
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.voice_setup_fetching_voices), color = extended.secondaryText)
          } else {
            Icon(
              imageVector = Icons.Filled.CloudDownload,
              contentDescription = null,
              tint = AppleBlue,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(stringResource(R.string.voice_setup_fetch_voices), color = AppleBlue)
          }
        }
      }

      // Voice Selection Dropdown + Quick Chips
      Box(modifier = Modifier.fillMaxWidth()) {
        val selectedVoice = voiceChoices.firstOrNull { it.voiceId == voiceIdInput.trim() }
        OutlinedButton(
          onClick = { dropdownExpanded = true },
          shape = PillShape,
          modifier =
            Modifier.fillMaxWidth()
              .defaultMinSize(minHeight = 48.dp)
              .testTag("elevenlabs_voice_dropdown"),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text =
                selectedVoice?.let { "${it.name} · ${it.subtitle}" }
                  ?: "Choose from ${voiceChoices.size} voices",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = extended.secondaryText)
          }
        }

        DropdownMenu(
          expanded = dropdownExpanded,
          onDismissRequest = { dropdownExpanded = false },
          modifier = Modifier.background(MaterialTheme.colorScheme.surface),
        ) {
          voiceChoices.forEach { option ->
            DropdownMenuItem(
              text = {
                Column {
                  Text(option.name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                  Text(option.subtitle, color = extended.secondaryText, style = MaterialTheme.typography.labelSmall)
                }
              },
              onClick = {
                onSelectVoiceOption(option)
                dropdownExpanded = false
              },
            )
          }
        }
      }

      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        voiceChoices.take(5).forEach { option ->
          val selected = voiceIdInput.trim() == option.voiceId
          FilterChip(
            selected = selected,
            onClick = { onSelectVoiceOption(option) },
            shape = PillShape,
            label = { Text(option.name) },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            colors =
              FilterChipDefaults.filterChipColors(
                selectedContainerColor = AppleBlue,
                selectedLabelColor = AppleWhite,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                labelColor = extended.secondaryText,
              ),
            border = null,
          )
        }
      }

      when (testState) {
        is ElevenLabsTestUiState.Testing -> {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AppleBlue)
            Text(stringResource(R.string.voice_setup_previewing), color = extended.secondaryText)
          }
        }
        is ElevenLabsTestUiState.Success -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = extended.positiveContainer,
          ) {
            Text(
              text = testState.message,
              style = MaterialTheme.typography.bodyMedium,
              color = extended.positiveText,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        is ElevenLabsTestUiState.Error -> {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = extended.negativeContainer,
          ) {
            Text(
              text = testState.message,
              style = MaterialTheme.typography.bodyMedium,
              color = extended.negativeText,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        ElevenLabsTestUiState.Idle -> Unit
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onPreviewVoice,
          enabled = testState !is ElevenLabsTestUiState.Testing,
          shape = PillShape,
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("elevenlabs_preview_voice_button"),
          border = BorderStroke(0.5.dp, extended.subtleDivider),
        ) {
          Icon(
            imageVector = if (isPreviewPlaying) Icons.Filled.Stop else Icons.Filled.VolumeUp,
            contentDescription = null,
            tint = if (isPreviewPlaying) AppleRed else AppleBlue,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text =
              when {
                testState is ElevenLabsTestUiState.Testing -> stringResource(R.string.status_testing)
                isPreviewPlaying -> "Stop Preview"
                else -> stringResource(R.string.voice_setup_preview)
              },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Button(
          onClick = onSave,
          enabled = testState !is ElevenLabsTestUiState.Testing,
          shape = PillShape,
          modifier =
            Modifier.weight(1f)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("elevenlabs_save_button"),
          colors = ButtonDefaults.buttonColors(containerColor = AppleBlue, contentColor = AppleWhite),
        ) {
          Text(
            text = stringResource(R.string.voice_setup_save),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (config.hasKey || config.voiceId.isNotBlank()) {
        TextButton(
          onClick = onClear,
          modifier =
            Modifier.align(Alignment.End)
              .defaultMinSize(minHeight = 48.dp)
              .testTag("elevenlabs_clear_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.DeleteOutline,
            contentDescription = null,
            tint = extended.negativeText,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.voice_setup_clear), color = extended.negativeText)
        }
      }
    }
  }
}

@Composable
private fun VoiceTurnBubble(
  turn: VoiceTurnItem,
  isSynthesizingThisTurn: Boolean,
  isSpeakingThisTurn: Boolean,
  isPausedThisTurn: Boolean,
  onReplay: () -> Unit,
  onPausePlayback: () -> Unit,
  onResumePlayback: () -> Unit,
  onStopPlayback: () -> Unit,
) {
  val isUser = turn.role == "user"
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 520.dp),
      shape =
        RoundedCornerShape(
          topStart = 20.dp,
          topEnd = 20.dp,
          bottomStart = if (isUser) 20.dp else 6.dp,
          bottomEnd = if (isUser) 6.dp else 20.dp,
        ),
      color = if (isUser) AppleBlue else AppleWhite,
      shadowElevation = 2.dp,
      border =
        if (isUser) null
        else BorderStroke(0.5.dp, AppleMutedGray.copy(alpha = 0.28f)),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = turn.text,
          style = MaterialTheme.typography.bodyLarge,
          color = if (isUser) AppleWhite else AppleDarkSurface,
        )
        if (!isUser && turn.id > 0L) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
          ) {
            when {
              isSynthesizingThisTurn -> {
                CircularProgressIndicator(
                  modifier = Modifier.size(16.dp),
                  strokeWidth = 2.dp,
                  color = AppleBlue,
                )
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                  onClick = onStopPlayback,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Text("Cancel Audio", color = AppleRedTextLight)
                }
              }

              isSpeakingThisTurn -> {
                TextButton(
                  onClick = onPausePlayback,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Pause,
                    contentDescription = null,
                    tint = AppleOrangeTextLight,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(stringResource(R.string.voice_mode_pause_playback), color = AppleOrangeTextLight)
                }
                TextButton(
                  onClick = onStopPlayback,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = null,
                    tint = AppleRedTextLight,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Stop", color = AppleRedTextLight)
                }
              }

              isPausedThisTurn -> {
                TextButton(
                  onClick = onResumePlayback,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = AppleBlue,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(stringResource(R.string.voice_mode_resume_playback), color = AppleBlue)
                }
                TextButton(
                  onClick = onStopPlayback,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = null,
                    tint = AppleRedTextLight,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Stop", color = AppleRedTextLight)
                }
              }

              else -> {
                TextButton(
                  onClick = onReplay,
                  modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                  Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = AppleBlue,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Replay", color = AppleBlue)
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun VoiceTurnsList(
  listState: androidx.compose.foundation.lazy.LazyListState,
  voiceTurns: List<VoiceTurnItem>,
  streamingPartialText: String?,
  speakingTurnId: Long?,
  isSynthesizing: Boolean,
  isSpeaking: Boolean,
  isPaused: Boolean,
  onReplayTurn: (VoiceTurnItem) -> Unit,
  onPauseAudioPlayback: () -> Unit,
  onResumeAudioPlayback: () -> Unit,
  onStopAudioPlayback: () -> Unit,
) {
  val noop = remember { {} }
  LaunchedEffect(voiceTurns.size) {
    if (voiceTurns.isNotEmpty()) {
      runCatching { listState.animateScrollToItem(voiceTurns.size - 1) }
    }
  }
  LaunchedEffect(streamingPartialText != null, streamingPartialText?.length ?: 0) {
    if (streamingPartialText != null) {
      runCatching { listState.scrollToItem(voiceTurns.size) }
    }
  }

  LazyColumn(
    state = listState,
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    items(
      items = voiceTurns,
      key = { it.id },
      contentType = { it.role },
    ) { turn ->
      val isThisTurnActive = speakingTurnId == turn.id
      val onReplayCallback = remember(turn, onReplayTurn) { { onReplayTurn(turn) } }
      VoiceTurnBubble(
        turn = turn,
        isSynthesizingThisTurn = isThisTurnActive && isSynthesizing,
        isSpeakingThisTurn = isThisTurnActive && isSpeaking,
        isPausedThisTurn = isThisTurnActive && isPaused,
        onReplay = onReplayCallback,
        onPausePlayback = onPauseAudioPlayback,
        onResumePlayback = onResumeAudioPlayback,
        onStopPlayback = onStopAudioPlayback,
      )
    }

    if (streamingPartialText != null) {
      item(key = "voice_streaming", contentType = "voice_streaming") {
        VoiceTurnBubble(
          turn = VoiceTurnItem(id = -1L, role = "model", text = streamingPartialText),
          isSynthesizingThisTurn = false,
          isSpeakingThisTurn = false,
          isPausedThisTurn = false,
          onReplay = noop,
          onPausePlayback = noop,
          onResumePlayback = noop,
          onStopPlayback = noop,
        )
      }
    }
  }
}

@Composable
private fun VoiceControlDock(
  elevenLabsConfigured: Boolean,
  hasGeminiKey: Boolean,
  voiceTurnStatus: VoiceTurnStatus,
  voiceEngineState: VoiceSessionState,
  autoListenNextTurn: Boolean,
  onToggleAutoListen: () -> Unit,
  onMicTap: () -> Unit,
  onPauseAudioPlayback: () -> Unit,
  onResumeAudioPlayback: () -> Unit,
  onStopAudioPlayback: () -> Unit,
  onOpenSetup: () -> Unit,
) {
  val extended = MaterialTheme.appleColors
  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 6.dp,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(thickness = 0.5.dp, color = extended.subtleDivider)
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (voiceEngineState.partialTranscript.isNotBlank()) {
          Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = extended.accentSoftContainer,
          ) {
            Text(
              text = "\"${voiceEngineState.partialTranscript}\"",
              style = MaterialTheme.typography.bodyMedium,
              color = extended.accentText,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        val statusLabel =
          when {
            !elevenLabsConfigured -> "Configure ElevenLabs API key & Voice ID to start"
            !hasGeminiKey -> stringResource(R.string.voice_mode_need_gemini_key)
            voiceEngineState.isListening -> stringResource(R.string.voice_mode_listening)
            voiceEngineState.isProcessing -> stringResource(R.string.voice_mode_processing)
            voiceTurnStatus is VoiceTurnStatus.Thinking || voiceTurnStatus is VoiceTurnStatus.Streaming ->
              stringResource(R.string.voice_mode_thinking)
            voiceEngineState.isSynthesizing -> stringResource(R.string.voice_mode_synthesizing)
            voiceEngineState.isPaused -> stringResource(R.string.voice_mode_paused)
            voiceEngineState.isSpeaking -> stringResource(R.string.voice_mode_speaking)
            else -> stringResource(R.string.voice_mode_ready)
          }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = statusLabel,
            style = MaterialTheme.typography.bodyMedium,
            color =
              when {
                voiceEngineState.isListening -> AppleBlue
                voiceEngineState.isProcessing -> extended.streakText
                else -> extended.secondaryText
              },
            textAlign = TextAlign.Center,
          )
          if (elevenLabsConfigured && hasGeminiKey && voiceEngineState.isSpeechRecognitionAvailable) {
            Surface(
              shape = PillShape,
              color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
              Text(
                text =
                  if (voiceEngineState.useDirectMicCapture) stringResource(R.string.voice_mode_stt_direct)
                  else stringResource(R.string.voice_mode_stt_system),
                style = MaterialTheme.typography.labelSmall,
                color = extended.secondaryText,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Switch(
              checked = autoListenNextTurn,
              onCheckedChange = { onToggleAutoListen() },
              colors =
                SwitchDefaults.colors(
                  checkedThumbColor = AppleWhite,
                  checkedTrackColor = AppleBlue,
                  uncheckedThumbColor = AppleWhite,
                  uncheckedTrackColor = extended.mutedPlaceholder.copy(alpha = 0.45f),
                  uncheckedBorderColor = extended.subtleDivider,
                ),
              modifier = Modifier.testTag("voice_auto_listen_switch"),
            )
            Text(
              text =
                if (autoListenNextTurn) stringResource(R.string.voice_mode_auto_listen_on)
                else stringResource(R.string.voice_mode_auto_listen_off),
              style = MaterialTheme.typography.labelSmall,
              color = extended.secondaryText,
              textAlign = TextAlign.Center,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }

          val isListening = voiceEngineState.isListening
          val isBusy =
            voiceEngineState.isProcessing ||
              voiceTurnStatus is VoiceTurnStatus.Thinking ||
              voiceTurnStatus is VoiceTurnStatus.Streaming ||
              voiceEngineState.isSynthesizing
          VoiceMicOrbButton(
            elevenLabsConfigured = elevenLabsConfigured,
            isListening = isListening,
            isBusy = isBusy,
            onClick = { if (!elevenLabsConfigured) onOpenSetup() else onMicTap() },
          )

          Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = {
                if (voiceEngineState.isPaused) onResumeAudioPlayback() else onPauseAudioPlayback()
              },
              enabled = voiceEngineState.isSpeaking || voiceEngineState.isPaused,
              shape = PillShape,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
              modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("voice_pause_resume_button"),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Icon(
                imageVector = if (voiceEngineState.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                contentDescription =
                  if (voiceEngineState.isPaused) stringResource(R.string.voice_mode_resume_playback)
                  else stringResource(R.string.voice_mode_pause_playback),
                tint =
                  when {
                    voiceEngineState.isPaused -> AppleBlue
                    voiceEngineState.isSpeaking -> extended.streakAccent
                    else -> extended.mutedPlaceholder
                  },
                modifier = Modifier.size(18.dp),
              )
            }

            OutlinedButton(
              onClick = onStopAudioPlayback,
              enabled =
                voiceEngineState.isSpeaking ||
                  voiceEngineState.isPaused ||
                  voiceEngineState.isSynthesizing,
              shape = PillShape,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
              modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("voice_stop_playback_button"),
              border = BorderStroke(0.5.dp, extended.subtleDivider),
            ) {
              Icon(
                imageVector = Icons.Filled.Stop,
                contentDescription = stringResource(R.string.voice_mode_stop_playback),
                tint =
                  if (
                    voiceEngineState.isSpeaking ||
                      voiceEngineState.isPaused ||
                      voiceEngineState.isSynthesizing
                  ) {
                    extended.negativeAccent
                  } else {
                    extended.mutedPlaceholder
                  },
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun VoiceMicOrbButton(
  elevenLabsConfigured: Boolean,
  isListening: Boolean,
  isBusy: Boolean,
  onClick: () -> Unit,
) {
  val extended = MaterialTheme.appleColors
  val pulseScale =
    if (isListening) {
      val infiniteTransition = rememberInfiniteTransition(label = "mic_pulse")
      val animated by
        infiniteTransition.animateFloat(
          initialValue = 1f,
          targetValue = 1.12f,
          animationSpec =
            infiniteRepeatable(animation = tween(700), repeatMode = RepeatMode.Reverse),
          label = "mic_scale",
        )
      animated
    } else {
      1f
    }

  Surface(
    modifier =
      Modifier.size(76.dp)
        .graphicsLayer {
          scaleX = pulseScale
          scaleY = pulseScale
        }
        .clip(CircleShape)
        .clickable(enabled = !isBusy, onClick = onClick)
        .testTag("voice_mic_orb_button"),
    shape = CircleShape,
    color =
      when {
        isListening -> AppleRed
        !elevenLabsConfigured -> MaterialTheme.colorScheme.surfaceVariant
        else -> AppleBlue
      },
    shadowElevation = 8.dp,
    border =
      if (!elevenLabsConfigured && !isListening) {
        BorderStroke(0.5.dp, extended.subtleDivider)
      } else {
        null
      },
  ) {
    Box(contentAlignment = Alignment.Center) {
      if (isBusy) {
        CircularProgressIndicator(
          modifier = Modifier.size(28.dp),
          strokeWidth = 3.dp,
          color = AppleWhite,
        )
      } else {
        Icon(
          imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
          contentDescription = stringResource(R.string.voice_mode_tap_mic),
          tint =
            when {
              isListening -> AppleWhite
              elevenLabsConfigured -> AppleWhite
              else -> extended.secondaryText
            },
          modifier = Modifier.size(32.dp),
        )
      }
    }
  }
}
