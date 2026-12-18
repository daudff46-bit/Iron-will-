package com.example.ai

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.compose.runtime.Immutable
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val VOICE_LOG_TAG = "VoiceSessionController"

@Immutable
data class VoiceSessionState(
  val isSpeechRecognitionAvailable: Boolean = false,
  val isListening: Boolean = false,
  val isProcessing: Boolean = false,
  val useDirectMicCapture: Boolean = false,
  val partialTranscript: String = "",
  val rmsDb: Float = 0f,
  val isSynthesizing: Boolean = false,
  val isSpeaking: Boolean = false,
  val isPaused: Boolean = false,
  val isPreviewPlaying: Boolean = false,
  val speakingTurnId: Long? = null,
  val errorMessage: String? = null,
)

class VoiceSessionController(
  context: Context,
  private val elevenLabsClient: ElevenLabsClient = ElevenLabsClient(),
  private val onSpeechRecognized: (String) -> Unit,
  private val onAudioCapturedForTranscription: ((File) -> Unit)? = null,
  private val onTurnPlaybackFinished: () -> Unit = {},
) {
  private val appContext = context.applicationContext
  private val audioManager =
    appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val ioCleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val mainHandler = Handler(Looper.getMainLooper())

  private var speechRecognizer: SpeechRecognizer? = null
  private var mediaPlayer: MediaPlayer? = null
  private var mediaRecorder: MediaRecorder? = null
  private var activeRecordingFile: File? = null
  private var activeMediaDataSource: ProgressiveAudioMediaDataSource? = null
  private var activeTempPreviewFile: File? = null
  private var activeSpeechJob: Job? = null
  private var directMicMonitorJob: Job? = null
  private var autoListenJob: Job? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var pausedByTransientFocusLoss: Boolean = false
  private var activePlaybackId: Long = 0L
  private var activeListenSessionId: Long = 0L
  private val cachedTurnAudio = mutableMapOf<Long, Pair<String, File>>()

  // Speech recognition timing markers
  private var listenStartNs: Long = 0L
  private var speechStartNs: Long = 0L
  private var directMicStartMs: Long = 0L
  private var directMicHadSpeech: Boolean = false

  internal val audioFocusChangeListener =
    AudioManager.OnAudioFocusChangeListener { focusChange ->
      handleAudioFocusChange(focusChange)
    }

  private val _state = MutableStateFlow(VoiceSessionState())
  val state: StateFlow<VoiceSessionState> = _state.asStateFlow()

  init {
    scope.launch {
      val available =
        withContext(Dispatchers.IO) {
          runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
        }
      _state.value =
        _state.value.copy(
          isSpeechRecognitionAvailable = available,
          useDirectMicCapture = !available && onAudioCapturedForTranscription != null,
        )
    }
  }

  internal fun handleAudioFocusChange(focusChange: Int) {
    when (focusChange) {
      AudioManager.AUDIOFOCUS_GAIN -> {
        runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
        if (pausedByTransientFocusLoss) {
          pausedByTransientFocusLoss = false
          resumeAfterFocusGain()
        }
      }
      AudioManager.AUDIOFOCUS_LOSS -> {
        pausedByTransientFocusLoss = false
        pauseForAudioFocusLoss(abandonFocus = true)
      }
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
        val player = mediaPlayer
        if (player != null) {
          val playing = runCatching { player.isPlaying }.getOrDefault(false)
          if (playing) {
            pausedByTransientFocusLoss = true
            runCatching { player.pause() }
            _state.value =
              _state.value.copy(
                isSpeaking = false,
                isPaused = true,
              )
          }
        }
      }
    }
  }

  private fun pauseForAudioFocusLoss(abandonFocus: Boolean) {
    val player = mediaPlayer
    if (player != null) {
      runCatching {
        if (player.isPlaying) {
          player.pause()
        }
      }
      if (_state.value.isSpeaking || _state.value.isPaused) {
        _state.value =
          _state.value.copy(
            isSpeaking = false,
            isPaused = true,
          )
      }
    }
    if (abandonFocus) {
      abandonAudioFocus()
    }
  }

  private fun resumeAfterFocusGain() {
    val player = mediaPlayer ?: return
    if (!_state.value.isPaused) return
    try {
      player.start()
      _state.value =
        _state.value.copy(
          isSpeaking = !_state.value.isPreviewPlaying,
          isPaused = false,
        )
    } catch (e: Exception) {
      cleanupPlaybackState()
      _state.value =
        _state.value.copy(errorMessage = e.message ?: "Could not resume audio playback.")
    }
  }

  fun clearError() {
    _state.value = _state.value.copy(errorMessage = null)
  }

  fun setDirectMicMode(enabled: Boolean) {
    if (_state.value.isListening) {
      cancelListening()
    }
    _state.value =
      _state.value.copy(
        useDirectMicCapture = enabled,
        errorMessage = null,
      )
  }

  fun setProcessing(processing: Boolean) {
    _state.value =
      _state.value.copy(
        isProcessing = processing,
        errorMessage = if (processing) null else _state.value.errorMessage,
      )
  }

  fun reportProcessingError(message: String) {
    _state.value =
      _state.value.copy(
        isListening = false,
        isProcessing = false,
        rmsDb = 0f,
        partialTranscript = "",
        errorMessage = message,
      )
  }

  fun scheduleAutoListenAfterPlayback(
    delayMs: Long = 350L,
    shouldResume: () -> Boolean,
  ) {
    autoListenJob?.cancel()
    autoListenJob =
      scope.launch {
        delay(delayMs)
        if (!isActive) return@launch
        val st = _state.value
        if (!st.isListening &&
          !st.isProcessing &&
          !st.isSynthesizing &&
          !st.isSpeaking &&
          !st.isPaused &&
          shouldResume()
        ) {
          startListening()
        }
      }
  }

  fun startListening() {
    autoListenJob?.cancel()
    autoListenJob = null
    stopAudioPlayback()
    clearError()

    if (_state.value.useDirectMicCapture && onAudioCapturedForTranscription != null) {
      startDirectMicRecording()
      return
    }

    if (!_state.value.isSpeechRecognitionAvailable) {
      scope.launch {
        val available =
          withContext(Dispatchers.IO) {
            runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
          }
        if (available) {
          _state.value = _state.value.copy(isSpeechRecognitionAvailable = true)
          startSystemSpeechRecognizer()
        } else if (onAudioCapturedForTranscription != null) {
          _state.value =
            _state.value.copy(
              isSpeechRecognitionAvailable = false,
              useDirectMicCapture = true,
            )
          startDirectMicRecording()
        } else {
          _state.value =
            _state.value.copy(
              isSpeechRecognitionAvailable = false,
              errorMessage = "Speech recognition service is not available on this device.",
            )
        }
      }
      return
    }

    startSystemSpeechRecognizer()
  }

  private fun startSystemSpeechRecognizer() {
    destroySpeechRecognizer()
    stopDirectMicRecorderOnly(deleteFile = true)

    val sessionId = ++activeListenSessionId
    try {
      val recognizer = createRecognizerForSession(sessionId)
      speechRecognizer = recognizer
      val languageTag = Locale.getDefault().toLanguageTag()
      val intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
          putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
          )
          putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
          putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
          putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
          putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
          putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2500L)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
          putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
        }
      listenStartNs = System.nanoTime()
      speechStartNs = 0L
      _state.value =
        _state.value.copy(
          isListening = true,
          isProcessing = false,
          partialTranscript = "",
          rmsDb = 0f,
          errorMessage = null,
        )
      recognizer.startListening(intent)
    } catch (e: Exception) {
      destroySpeechRecognizer()
      if (onAudioCapturedForTranscription != null) {
        safeLogD("SpeechRecognizer failed on start (${e.message}), switching to Direct Mic capture.")
        _state.value = _state.value.copy(useDirectMicCapture = true)
        startDirectMicRecording()
      } else {
        _state.value =
          _state.value.copy(
            isListening = false,
            isProcessing = false,
            errorMessage = e.message ?: "Unable to start microphone input.",
          )
      }
    }
  }

  private fun startDirectMicRecording() {
    destroySpeechRecognizer()
    stopDirectMicRecorderOnly(deleteFile = true)

    val sessionId = ++activeListenSessionId
    try {
      val outputFile =
        File.createTempFile("voice_input_", ".m4a", appContext.cacheDir)
      val recorder = buildConfiguredRecorder(outputFile)
      recorder.start()
      mediaRecorder = recorder
      activeRecordingFile = outputFile
      directMicStartMs = System.currentTimeMillis()
      directMicHadSpeech = false
      listenStartNs = System.nanoTime()
      speechStartNs = 0L

      _state.value =
        _state.value.copy(
          isListening = true,
          isProcessing = false,
          partialTranscript = "",
          rmsDb = 0f,
          errorMessage = null,
        )

      directMicMonitorJob?.cancel()
      directMicMonitorJob =
        scope.launch {
          var firstSpeechMs = 0L
          var lastSpeechMs = 0L
          while (isActive && activeListenSessionId == sessionId && mediaRecorder != null) {
            delay(80L)
            val amp = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            val nowMs = System.currentTimeMillis()
            val normalizedDb =
              if (amp > 0) (log10(amp.toDouble()).toFloat() * 2.2f).coerceIn(0f, 10f) else 0f
            _state.value = _state.value.copy(rmsDb = normalizedDb)

            if (amp >= 850) {
              if (!directMicHadSpeech) {
                directMicHadSpeech = true
                firstSpeechMs = nowMs
                speechStartNs = System.nanoTime()
              }
              lastSpeechMs = nowMs
            }

            if (directMicHadSpeech &&
              nowMs - firstSpeechMs >= 450L &&
              nowMs - lastSpeechMs >= 1550L
            ) {
              safeLogD("DirectMic VAD detected end of speech after ${nowMs - directMicStartMs}ms")
              finishDirectMicCapture(submitAudio = true)
              break
            }

            if (nowMs - directMicStartMs >= 25_000L) {
              safeLogD("DirectMic reached max duration (25s), finishing capture")
              finishDirectMicCapture(submitAudio = directMicHadSpeech)
              break
            }
          }
        }
    } catch (e: Exception) {
      stopDirectMicRecorderOnly(deleteFile = true)
      _state.value =
        _state.value.copy(
          isListening = false,
          isProcessing = false,
          rmsDb = 0f,
          errorMessage =
            e.message ?: "Unable to access microphone. Check audio permissions and try again.",
        )
    }
  }

  private fun buildConfiguredRecorder(outputFile: File): MediaRecorder {
    val sources =
      listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
    var lastError: Exception? = null
    for (source in sources) {
      val candidate =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          MediaRecorder(appContext)
        } else {
          @Suppress("DEPRECATION")
          MediaRecorder()
        }
      try {
        candidate.setAudioSource(source)
        candidate.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        candidate.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        candidate.setAudioSamplingRate(16_000)
        candidate.setAudioEncodingBitRate(32_000)
        candidate.setAudioChannels(1)
        candidate.setOutputFile(outputFile.absolutePath)
        candidate.prepare()
        return candidate
      } catch (e: Exception) {
        lastError = e
        runCatching { candidate.release() }
      }
    }
    throw (lastError ?: IllegalStateException("Could not initialize MediaRecorder."))
  }

  private fun finishDirectMicCapture(submitAudio: Boolean) {
    directMicMonitorJob?.cancel()
    directMicMonitorJob = null
    val recordedFile = activeRecordingFile
    val elapsedMs = System.currentTimeMillis() - directMicStartMs
    val hadSpeech = directMicHadSpeech

    stopDirectMicRecorderOnly(deleteFile = !submitAudio)

    if (!submitAudio) {
      _state.value =
        _state.value.copy(
          isListening = false,
          isProcessing = false,
          partialTranscript = "",
          rmsDb = 0f,
        )
      return
    }

    val validAudio =
      recordedFile != null &&
        recordedFile.exists() &&
        recordedFile.length() >= 1024L &&
        (hadSpeech || elapsedMs >= 650L)

    if (!validAudio) {
      if (recordedFile != null) {
        ioCleanupScope.launch { runCatching { recordedFile.delete() } }
      }
      _state.value =
        _state.value.copy(
          isListening = false,
          isProcessing = false,
          partialTranscript = "",
          rmsDb = 0f,
          errorMessage = "No speech detected. Hold near the mic, speak clearly, and tap Retry.",
        )
      return
    }

    val callback = onAudioCapturedForTranscription
    if (callback != null && recordedFile != null) {
      _state.value =
        _state.value.copy(
          isListening = false,
          isProcessing = true,
          partialTranscript = "",
          rmsDb = 0f,
          errorMessage = null,
        )
      callback(recordedFile)
    } else {
      if (recordedFile != null) {
        ioCleanupScope.launch { runCatching { recordedFile.delete() } }
      }
      _state.value =
        _state.value.copy(
          isListening = false,
          isProcessing = false,
          rmsDb = 0f,
          errorMessage = "Speech transcription is unavailable right now.",
        )
    }
  }

  fun stopListening() {
    if (!_state.value.isListening) return
    if (mediaRecorder != null) {
      finishDirectMicCapture(submitAudio = true)
      return
    }
    try {
      _state.value = _state.value.copy(isListening = false, isProcessing = true, rmsDb = 0f)
      speechRecognizer?.stopListening()
    } catch (_: Exception) {
      _state.value = _state.value.copy(isListening = false, isProcessing = false, rmsDb = 0f)
    }
  }

  fun cancelListening() {
    autoListenJob?.cancel()
    autoListenJob = null
    activeListenSessionId++
    if (mediaRecorder != null) {
      finishDirectMicCapture(submitAudio = false)
    } else {
      destroySpeechRecognizer()
      _state.value =
        _state.value.copy(
          isListening = false,
          isProcessing = false,
          partialTranscript = "",
          rmsDb = 0f,
        )
    }
  }

  private fun stopDirectMicRecorderOnly(deleteFile: Boolean) {
    directMicMonitorJob?.cancel()
    directMicMonitorJob = null
    val recorder = mediaRecorder
    mediaRecorder = null
    val file = activeRecordingFile
    activeRecordingFile = null
    directMicHadSpeech = false

    if (recorder != null) {
      runCatching { recorder.stop() }
      runCatching { recorder.reset() }
      runCatching { recorder.release() }
    }
    if (deleteFile && file != null) {
      ioCleanupScope.launch { runCatching { file.delete() } }
    }
  }

  private fun destroySpeechRecognizer() {
    val existing = speechRecognizer ?: return
    speechRecognizer = null
    runCatching { existing.cancel() }
    runCatching { existing.destroy() }
  }

  fun playPreviewFile(
    file: File,
    onPlaybackComplete: (Boolean, String?) -> Unit = { _, _ -> },
  ) {
    cancelListening()
    activeSpeechJob?.cancel()
    activeSpeechJob = null
    playMp3File(
      file = file,
      turnId = null,
      isPreview = true,
      requestStartNs = System.nanoTime(),
      onComplete = onPlaybackComplete,
    )
  }

  fun speakReply(
    apiKey: String,
    voiceId: String,
    text: String,
    turnId: Long,
    onError: (String, ElevenLabsErrorKind) -> Unit = { _, _ -> },
  ) {
    cancelListening()
    val cleanVoiceId = voiceId.trim()
    val cached = cachedTurnAudio[turnId]
    if (cached != null && cached.first == cleanVoiceId) {
      activeSpeechJob?.cancel()
      stopMediaPlayerOnly(preserveFile = cached.second)
      _state.value =
        _state.value.copy(
          isSynthesizing = true,
          isProcessing = false,
          isSpeaking = false,
          isPaused = false,
          isPreviewPlaying = false,
          speakingTurnId = turnId,
          errorMessage = null,
        )
      activeSpeechJob =
        scope.launch {
          val fileExists = withContext(Dispatchers.IO) { cached.second.exists() }
          if (fileExists) {
            playMp3File(
              file = cached.second,
              turnId = turnId,
              isPreview = false,
              requestStartNs = System.nanoTime(),
              onComplete = { ok, err ->
                if (!ok && err != null) {
                  onError(err, ElevenLabsErrorKind.SERVER)
                } else if (ok) {
                  onTurnPlaybackFinished()
                }
              },
            )
          } else {
            cachedTurnAudio.remove(turnId)
            launchStreamedReply(
              apiKey = apiKey,
              voiceId = cleanVoiceId,
              text = text,
              turnId = turnId,
              isPreview = false,
              onComplete = { ok, err, kind ->
                if (!ok && err != null) {
                  onError(err, kind)
                } else if (ok) {
                  onTurnPlaybackFinished()
                }
              },
            )
          }
        }
      return
    }

    speakInternal(
      apiKey = apiKey,
      voiceId = cleanVoiceId,
      text = text,
      turnId = turnId,
      isPreview = false,
      onComplete = { ok, err, kind ->
        if (!ok && err != null) {
          onError(err, kind)
        } else if (ok) {
          onTurnPlaybackFinished()
        }
      },
    )
  }

  private fun speakInternal(
    apiKey: String,
    voiceId: String,
    text: String,
    turnId: Long?,
    isPreview: Boolean,
    onComplete: (Boolean, String?, ElevenLabsErrorKind) -> Unit,
  ) {
    cancelListening()
    activeSpeechJob?.cancel()
    stopMediaPlayerOnly()

    _state.value =
      _state.value.copy(
        isSynthesizing = true,
        isProcessing = false,
        isSpeaking = false,
        isPaused = false,
        isPreviewPlaying = false,
        speakingTurnId = turnId,
        errorMessage = null,
      )

    activeSpeechJob =
      scope.launch {
        launchStreamedReply(
          apiKey = apiKey,
          voiceId = voiceId,
          text = text,
          turnId = turnId,
          isPreview = isPreview,
          onComplete = onComplete,
        )
      }
  }

  private suspend fun launchStreamedReply(
    apiKey: String,
    voiceId: String,
    text: String,
    turnId: Long?,
    isPreview: Boolean,
    onComplete: (Boolean, String?, ElevenLabsErrorKind) -> Unit,
  ) {
    val requestStartNs = System.nanoTime()
    var playbackStartedForTurn = false
    val job = kotlin.coroutines.coroutineContext[Job]

    try {
      val result =
        elevenLabsClient.streamSpeechToFile(
          apiKey = apiKey,
          voiceId = voiceId,
          text = text,
          cacheDir = appContext.cacheDir,
          filePrefix = if (isPreview) "eleven_preview" else "eleven_reply",
          onStreamReady = { dataSource, streamingFile ->
            scope.launch(Dispatchers.Main.immediate) {
              if (job?.isActive != true || playbackStartedForTurn) return@launch
              playbackStartedForTurn = true
              if (turnId != null && !isPreview) {
                val previous = cachedTurnAudio.put(turnId, voiceId.trim() to streamingFile)
                if (previous != null && previous.second != streamingFile) {
                  ioCleanupScope.launch { runCatching { previous.second.delete() } }
                }
              }
              playMediaSource(
                dataSource = dataSource,
                backingFile = streamingFile,
                turnId = turnId,
                isPreview = isPreview,
                requestStartNs = requestStartNs,
                onComplete = { ok, err ->
                  onComplete(ok, err, ElevenLabsErrorKind.SERVER)
                },
              )
            }
          },
        )

      when (result) {
        is ElevenLabsSynthesisResult.Error -> {
          if (playbackStartedForTurn) {
            stopMediaPlayerOnly()
          }
          _state.value =
            _state.value.copy(
              isSynthesizing = false,
              isSpeaking = false,
              isPaused = false,
              isPreviewPlaying = false,
              speakingTurnId = null,
              errorMessage = result.message,
            )
          onComplete(false, result.message, result.errorKind)
        }
        is ElevenLabsSynthesisResult.Success -> {
          if (turnId != null && !isPreview) {
            val previous = cachedTurnAudio.put(turnId, voiceId.trim() to result.audioFile)
            if (previous != null && previous.second != result.audioFile) {
              ioCleanupScope.launch { runCatching { previous.second.delete() } }
            }
          }
          if (!playbackStartedForTurn) {
            playbackStartedForTurn = true
            playMp3File(
              file = result.audioFile,
              turnId = turnId,
              isPreview = isPreview,
              requestStartNs = requestStartNs,
              onComplete = { ok, err ->
                onComplete(ok, err, ElevenLabsErrorKind.SERVER)
              },
            )
          }
        }
      }
    } catch (e: CancellationException) {
      if (playbackStartedForTurn) {
        stopMediaPlayerOnly()
      }
      _state.value =
        _state.value.copy(
          isSynthesizing = false,
          isSpeaking = false,
          isPaused = false,
          isPreviewPlaying = false,
          speakingTurnId = null,
        )
      throw e
    }
  }

  private fun playMediaSource(
    dataSource: ProgressiveAudioMediaDataSource,
    backingFile: File,
    turnId: Long?,
    isPreview: Boolean,
    requestStartNs: Long,
    onComplete: (Boolean, String?) -> Unit,
  ) {
    stopMediaPlayerOnly(preserveFile = backingFile)
    val playbackId = ++activePlaybackId
    activeMediaDataSource = dataSource
    if (isPreview) {
      activeTempPreviewFile = backingFile
    }
    try {
      requestAudioFocus()
      val player =
        MediaPlayer().apply {
          setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANT)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          setDataSource(dataSource)
          setOnPreparedListener { mp ->
            if (playbackId != activePlaybackId) return@setOnPreparedListener
            val startMs = (System.nanoTime() - requestStartNs) / 1_000_000L
            safeLogD("Timing[ElevenLabs] playbackStarted=${startMs}ms streaming=true")
            _state.value =
              _state.value.copy(
                isSynthesizing = false,
                isSpeaking = !isPreview,
                isPaused = false,
                isPreviewPlaying = isPreview,
                speakingTurnId = turnId,
              )
            mp.start()
          }
          setOnCompletionListener {
            if (playbackId != activePlaybackId) return@setOnCompletionListener
            cleanupPlaybackState()
            onComplete(true, null)
          }
          setOnErrorListener { _, _, _ ->
            if (playbackId != activePlaybackId) return@setOnErrorListener true
            cleanupPlaybackState()
            val msg = "Audio playback failed on this device."
            _state.value = _state.value.copy(errorMessage = msg)
            onComplete(false, msg)
            true
          }
          prepareAsync()
        }
      mediaPlayer = player
    } catch (e: Exception) {
      cleanupPlaybackState()
      val msg = e.message ?: "Unable to play ElevenLabs audio."
      _state.value = _state.value.copy(errorMessage = msg)
      onComplete(false, msg)
    }
  }

  private fun playMp3File(
    file: File,
    turnId: Long?,
    isPreview: Boolean,
    requestStartNs: Long,
    onComplete: (Boolean, String?) -> Unit,
  ) {
    stopMediaPlayerOnly(preserveFile = file)
    val playbackId = ++activePlaybackId
    if (isPreview) {
      activeTempPreviewFile = file
    }
    try {
      requestAudioFocus()
      val player =
        MediaPlayer().apply {
          setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANT)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          setDataSource(file.absolutePath)
          setOnPreparedListener { mp ->
            if (playbackId != activePlaybackId) return@setOnPreparedListener
            val startMs = (System.nanoTime() - requestStartNs) / 1_000_000L
            safeLogD("Timing[ElevenLabs] playbackStarted=${startMs}ms streaming=false")
            _state.value =
              _state.value.copy(
                isSynthesizing = false,
                isSpeaking = !isPreview,
                isPaused = false,
                isPreviewPlaying = isPreview,
                speakingTurnId = turnId,
              )
            mp.start()
          }
          setOnCompletionListener {
            if (playbackId != activePlaybackId) return@setOnCompletionListener
            cleanupPlaybackState()
            onComplete(true, null)
          }
          setOnErrorListener { _, _, _ ->
            if (playbackId != activePlaybackId) return@setOnErrorListener true
            cleanupPlaybackState()
            val msg = "Audio playback failed on this device."
            _state.value = _state.value.copy(errorMessage = msg)
            onComplete(false, msg)
            true
          }
          prepareAsync()
        }
      mediaPlayer = player
    } catch (e: Exception) {
      cleanupPlaybackState()
      val msg = e.message ?: "Unable to play ElevenLabs audio."
      _state.value = _state.value.copy(errorMessage = msg)
      onComplete(false, msg)
    }
  }

  fun pauseAudioPlayback() {
    pausedByTransientFocusLoss = false
    val player = mediaPlayer ?: return
    try {
      if (player.isPlaying) {
        player.pause()
        _state.value =
          _state.value.copy(
            isSpeaking = false,
            isPaused = true,
          )
      }
    } catch (_: Exception) {
    }
  }

  fun resumeAudioPlayback() {
    pausedByTransientFocusLoss = false
    val player = mediaPlayer ?: return
    if (!_state.value.isPaused) return
    try {
      requestAudioFocus()
      player.start()
      _state.value =
        _state.value.copy(
          isSpeaking = !_state.value.isPreviewPlaying,
          isPaused = false,
        )
    } catch (e: Exception) {
      cleanupPlaybackState()
      _state.value =
        _state.value.copy(errorMessage = e.message ?: "Could not resume audio playback.")
    }
  }

  fun stopAudioPlayback() {
    autoListenJob?.cancel()
    autoListenJob = null
    activeSpeechJob?.cancel()
    activeSpeechJob = null
    stopMediaPlayerOnly()
    _state.value =
      _state.value.copy(
        isSynthesizing = false,
        isSpeaking = false,
        isPaused = false,
        isPreviewPlaying = false,
        speakingTurnId = null,
      )
  }

  fun clearCachedTurnAudio() {
    val filesToDelete = cachedTurnAudio.values.map { it.second }
    cachedTurnAudio.clear()
    if (filesToDelete.isNotEmpty()) {
      ioCleanupScope.launch {
        filesToDelete.forEach { file -> runCatching { file.delete() } }
      }
    }
  }

  private fun cleanupPlaybackState() {
    stopMediaPlayerOnly()
    _state.value =
      _state.value.copy(
        isSynthesizing = false,
        isSpeaking = false,
        isPaused = false,
        isPreviewPlaying = false,
        speakingTurnId = null,
      )
  }

  private fun stopMediaPlayerOnly(preserveFile: File? = null) {
    activePlaybackId++
    pausedByTransientFocusLoss = false
    val oldPlayer = mediaPlayer
    mediaPlayer = null
    val oldDataSource = activeMediaDataSource
    activeMediaDataSource = null
    val oldPreview = activeTempPreviewFile
    if (oldPreview != preserveFile) {
      activeTempPreviewFile = null
    }

    abandonAudioFocus()

    if (oldPlayer != null || oldDataSource != null || (oldPreview != null && oldPreview != preserveFile)) {
      ioCleanupScope.launch {
        runCatching { oldDataSource?.close() }
        runCatching {
          oldPlayer?.apply {
            if (isPlaying) stop()
            release()
          }
        }
        if (oldPreview != null && oldPreview != preserveFile) {
          runCatching { oldPreview.delete() }
        }
      }
    }
  }

  @Suppress("DEPRECATION")
  internal fun requestAudioFocus(): Int {
    val manager = audioManager ?: return AudioManager.AUDIOFOCUS_REQUEST_FAILED
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANT)
              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
              .build()
          )
          .setWillPauseWhenDucked(true)
          .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
          .build()
      audioFocusRequest = req
      manager.requestAudioFocus(req)
    } else {
      manager.requestAudioFocus(
        audioFocusChangeListener,
        AudioManager.STREAM_MUSIC,
        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
      )
    }
  }

  @Suppress("DEPRECATION")
  internal fun abandonAudioFocus() {
    val manager = audioManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      audioFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
      audioFocusRequest = null
    } else {
      manager.abandonAudioFocus(audioFocusChangeListener)
    }
  }

  fun release() {
    autoListenJob?.cancel()
    autoListenJob = null
    cancelListening()
    stopAudioPlayback()
    clearCachedTurnAudio()
    destroySpeechRecognizer()
    scope.cancel()
  }

  private fun createRecognizerForSession(sessionId: Long): SpeechRecognizer {
    var sessionPartial = ""
    var speechBegun = false

    return SpeechRecognizer.createSpeechRecognizer(appContext).apply {
      setRecognitionListener(
        object : RecognitionListener {
          override fun onReadyForSpeech(params: Bundle?) {
            if (activeListenSessionId != sessionId) return
            _state.value = _state.value.copy(isListening = true, isProcessing = false, errorMessage = null)
          }

          override fun onBeginningOfSpeech() {
            if (activeListenSessionId != sessionId) return
            speechBegun = true
            speechStartNs = System.nanoTime()
          }

          override fun onRmsChanged(rmsdB: Float) {
            if (activeListenSessionId != sessionId) return
            _state.value = _state.value.copy(rmsDb = rmsdB.coerceAtLeast(0f))
          }

          override fun onBufferReceived(buffer: ByteArray?) = Unit

          override fun onEndOfSpeech() {
            if (activeListenSessionId != sessionId) return
            _state.value =
              _state.value.copy(
                isListening = false,
                isProcessing = true,
                rmsDb = 0f,
              )
          }

          override fun onError(error: Int) {
            if (activeListenSessionId != sessionId) return
            val elapsedMs =
              if (listenStartNs > 0L) (System.nanoTime() - listenStartNs) / 1_000_000L else -1L
            safeLogD(
              "Timing[SpeechRecognition] error=$error elapsed=${elapsedMs}ms speechBegun=$speechBegun partialLen=${sessionPartial.length}"
            )

            // Recover valid partial transcript if STT ended with NO_MATCH / SPEECH_TIMEOUT after recognizing words
            if (sessionPartial.isNotBlank() &&
              (error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
              val recovered = sessionPartial
              sessionPartial = ""
              _state.value =
                _state.value.copy(
                  isListening = false,
                  isProcessing = false,
                  rmsDb = 0f,
                  partialTranscript = "",
                  errorMessage = null,
                )
              destroySpeechRecognizer()
              onSpeechRecognized(recovered)
              return
            }

            // Automatic seamless fallback to Direct Mic recording on devices/ROMs where RecognitionService fails fast
            val canFallbackToDirectMic =
              onAudioCapturedForTranscription != null &&
                error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
                !speechBegun &&
                elapsedMs in 0L..1400L
            if (canFallbackToDirectMic) {
              safeLogD("SpeechRecognizer failed fast (code=$error, ${elapsedMs}ms); activating Direct Mic fallback.")
              destroySpeechRecognizer()
              _state.value = _state.value.copy(useDirectMicCapture = true)
              startDirectMicRecording()
              return
            }

            val msg = mapRecognizerError(error)
            destroySpeechRecognizer()
            _state.value =
              _state.value.copy(
                isListening = false,
                isProcessing = false,
                rmsDb = 0f,
                partialTranscript = "",
                errorMessage = msg,
              )
          }

          override fun onResults(results: Bundle?) {
            if (activeListenSessionId != sessionId) return
            val nowNs = System.nanoTime()
            val totalMs = if (listenStartNs > 0L) (nowNs - listenStartNs) / 1_000_000L else -1L
            val speechToResultMs =
              if (speechStartNs > 0L) (nowNs - speechStartNs) / 1_000_000L else totalMs
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best =
              matches?.firstOrNull { it.isNotBlank() }?.trim()
                ?: sessionPartial.trim()
            safeLogD(
              "Timing[SpeechRecognition] total=${totalMs}ms speechToResult=${speechToResultMs}ms chars=${best.length}"
            )
            destroySpeechRecognizer()
            _state.value =
              _state.value.copy(
                isListening = false,
                isProcessing = false,
                rmsDb = 0f,
                partialTranscript = "",
              )
            if (best.isNotEmpty()) {
              onSpeechRecognized(best)
            } else {
              _state.value =
                _state.value.copy(
                  errorMessage = "No speech recognized. Speak clearly and tap Retry, or try Direct Mic."
                )
            }
          }

          override fun onPartialResults(partialResults: Bundle?) {
            if (activeListenSessionId != sessionId) return
            val matches =
              partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
              sessionPartial = partial
              _state.value = _state.value.copy(partialTranscript = partial)
            }
          }

          override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
      )
    }
  }

  private fun mapRecognizerError(errorCode: Int): String? {
    return when (errorCode) {
      SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Check mic hardware or try Direct Mic."
      SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
        "Microphone permission is required for voice chat."
      SpeechRecognizer.ERROR_NETWORK,
      SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
        "Speech recognition network error. Check your internet connection or try Direct Mic."
      SpeechRecognizer.ERROR_NO_MATCH ->
        "No speech recognized. Tap Retry to speak again, or try Direct Mic."
      SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Wait a moment and tap Retry."
      SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap Retry to speak."
      SpeechRecognizer.ERROR_CLIENT -> null
      else -> "Voice input error ($errorCode). Tap Retry or try Direct Mic."
    }
  }

  companion object {
    private fun safeLogD(message: String) {
      runCatching { Log.d(VOICE_LOG_TAG, message) }
    }

    fun sanitizeForSpeech(rawText: String): String {
      return rawText
        .replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("`([^`]*)`"), "$1")
        .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("\\*([^*]+)\\*"), "$1")
        .replace(Regex("__([^_]+)__"), "$1")
        .replace(Regex("^[•\\-*]\\s+", RegexOption.MULTILINE), "")
        .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
        .replace(Regex("\\s+"), " ")
        .trim()
    }

    fun chunkForSpeech(text: String, maxChars: Int = 360): List<String> {
      val clean = sanitizeForSpeech(text)
      if (clean.isEmpty()) return emptyList()
      if (clean.length <= maxChars) return listOf(clean)

      val chunks = mutableListOf<String>()
      var remaining = clean
      while (remaining.length > maxChars) {
        val window = remaining.take(maxChars)
        val splitIndex =
          window.lastIndexOfAny(charArrayOf('.', '!', '?')).takeIf { it >= maxChars / 3 }
            ?: window.lastIndexOf(',').takeIf { it >= maxChars / 3 }
            ?: window.lastIndexOf(' ').takeIf { it >= 20 }
            ?: (maxChars - 1)
        chunks.add(remaining.substring(0, splitIndex + 1).trim())
        remaining = remaining.substring(splitIndex + 1).trim()
      }
      if (remaining.isNotEmpty()) chunks.add(remaining)
      return chunks
    }

    fun cleanupOrphanedAudioCache(
      cacheDir: File,
      maxAgeMillis: Long = 5_000L,
      nowMillis: Long = System.currentTimeMillis(),
    ) {
      val files = cacheDir.listFiles() ?: return
      for (file in files) {
        val name = file.name
        val isTempVoice =
          ((name.startsWith("eleven_preview") || name.startsWith("eleven_reply")) &&
            name.endsWith(".mp3")) ||
            (name.startsWith("voice_input_") && name.endsWith(".m4a"))
        if (isTempVoice) {
          val age = nowMillis - file.lastModified()
          if (age >= maxAgeMillis) {
            runCatching { file.delete() }
          }
        }
      }
    }
  }
}
