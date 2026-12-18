package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.ConnectionStatus
import com.example.ai.ELEVENLABS_STARTER_VOICES
import com.example.ai.ElevenLabsClient
import com.example.ai.ElevenLabsErrorKind
import com.example.ai.ElevenLabsSynthesisResult
import com.example.ai.ElevenLabsVoicesResult
import com.example.ai.GeminiChatClient
import com.example.ai.GeminiKeyTestResult
import com.example.ai.GeminiPermissionException
import com.example.ai.GeminiRateLimitException
import com.example.ai.GeminiServerException
import android.media.AudioManager
import com.example.ai.InvalidGeminiApiKeyException
import com.example.ai.ProgressiveAudioMediaDataSource
import com.example.ai.UserAiConfigStore
import com.example.ai.VoiceSessionController
import com.example.ui.ChatTurnStatus
import com.example.ui.DisciplineViewModel
import com.example.ui.ElevenLabsTestUiState
import com.example.ui.GeminiKeyTestUiState
import java.io.File
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiIntegrationTest {

  private fun mockHttpClient(handler: (Request) -> Response): OkHttpClient {
    return OkHttpClient.Builder()
      .addInterceptor(Interceptor { chain -> handler(chain.request()) })
      .build()
  }

  private fun jsonResponse(request: Request, code: Int, json: String): Response {
    return Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(code)
      .message(if (code in 200..299) "OK" else "Error")
      .header("Content-Type", "application/json; charset=utf-8")
      .body(json.toResponseBody("application/json; charset=utf-8".toMediaType()))
      .build()
  }

  private fun sseResponse(request: Request, sseText: String): Response {
    return Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(200)
      .message("OK")
      .header("Content-Type", "text/event-stream; charset=utf-8")
      .body(sseText.toResponseBody("text/event-stream; charset=utf-8".toMediaType()))
      .build()
  }

  private fun binaryResponse(request: Request, code: Int, contentType: String, bytes: ByteArray): Response {
    return Response.Builder()
      .request(request)
      .protocol(Protocol.HTTP_1_1)
      .code(code)
      .message("OK")
      .header("Content-Type", contentType)
      .body(bytes.toResponseBody(contentType.toMediaType()))
      .build()
  }

  @Test
  fun `gemini testApiKey discovers models, handles 404 model fallback, returns notice, and sends x-goog-api-key header`() =
    runBlocking<Unit> {
      val seenUrls = mutableListOf<String>()
      val seenKeys = mutableListOf<String?>()

      val client =
        GeminiChatClient(
          httpClient =
            mockHttpClient { req ->
              val url = req.url.toString()
              seenUrls.add(url)
              seenKeys.add(req.header("x-goog-api-key"))
              when {
                url.endsWith("/models?pageSize=100") ->
                  jsonResponse(
                    req,
                    200,
                    """
                    {
                      "models": [
                        {"name": "models/gemini-2.0-flash-old", "displayName": "Gemini 2.0 Old", "supportedGenerationMethods": ["generateContent"]},
                        {"name": "models/gemini-2.5-flash", "displayName": "Gemini 2.5 Flash", "inputTokenLimit": 1048576, "supportedGenerationMethods": ["generateContent"]}
                      ]
                    }
                    """.trimIndent(),
                  )
                url.contains("gemini-2.0-flash-old:generateContent") ->
                  jsonResponse(
                    req,
                    404,
                    """{"error":{"code":404,"message":"models/gemini-2.0-flash-old is not found for API version v1beta"}}""",
                  )
                url.contains("gemini-2.5-flash:generateContent") ->
                  jsonResponse(
                    req,
                    200,
                    """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}""",
                  )
                else -> jsonResponse(req, 500, "{}")
              }
            }
        )

      val res = client.testApiKey("AIzaSyValidIntegrationKey1234567890", "gemini-2.0-flash-old")
      assertTrue(res is GeminiKeyTestResult.Success)
      val ok = res as GeminiKeyTestResult.Success
      assertEquals("gemini-2.5-flash", ok.verifiedModel)
      assertNotNull(ok.unavailableModelNotice)
      assertTrue(ok.availableModelOptions.any { it.id == "gemini-2.5-flash" })
      assertTrue(seenKeys.all { it == "AIzaSyValidIntegrationKey1234567890" })
      assertTrue(seenUrls.any { it.contains("gemini-2.5-flash:generateContent") })
    }

  @Test
  fun `gemini streamReply streams SSE chunks and recovers via non-streaming fallback when SSE times out`() =
    runBlocking<Unit> {
      val sseClient =
        GeminiChatClient(
          httpClient =
            mockHttpClient { req ->
              val url = req.url.toString()
              if (url.contains(":streamGenerateContent")) {
                val sse =
                  """
                  data: {"candidates":[{"content":{"parts":[{"text":"Keep ","thought":false}]}}]}

                  data: {"candidates":[{"content":{"parts":[{"text":"going!"}]}}]}

                  data: [DONE]
                  """.trimIndent()
                sseResponse(req, sse)
              } else {
                jsonResponse(req, 500, "{}")
              }
            }
        )

      val partials = mutableListOf<String>()
      val streamed =
        sseClient.streamReply(
          apiKey = "AIzaSyValidIntegrationKey1234567890",
          selectedModelId = "gemini-2.5-flash",
          discoveredModels = listOf("gemini-2.5-flash"),
          userMessage = "Motivate me",
          priorMessages = emptyList(),
          dashboardData = null,
          onStreamUpdate = { partials.add(it) },
        )
      assertEquals("Keep going!", streamed)
      assertEquals(listOf("Keep ", "Keep going!"), partials)

      // Now simulate SSE stalling with SocketTimeoutException, verifying automatic fallback to :generateContent
      var sawNonStreamFallback = false
      val fallbackClient =
        GeminiChatClient(
          httpClient =
            mockHttpClient { req ->
              val url = req.url.toString()
              if (url.contains(":streamGenerateContent")) {
                throw SocketTimeoutException("SSE read timed out")
              } else if (url.contains(":generateContent")) {
                sawNonStreamFallback = true
                jsonResponse(
                  req,
                  200,
                  """{"candidates":[{"content":{"parts":[{"text":"Recovered via non-streaming fallback."}]}}]}""",
                )
              } else {
                jsonResponse(
                  req,
                  200,
                  """{"models":[{"name":"models/gemini-2.5-flash","supportedGenerationMethods":["generateContent"]}]}""",
                )
              }
            }
        )

      val recovered =
        fallbackClient.streamReply(
          apiKey = "AIzaSyValidIntegrationKey1234567890",
          selectedModelId = "gemini-2.5-flash",
          discoveredModels = listOf("gemini-2.5-flash"),
          userMessage = "Check fallback",
          priorMessages = emptyList(),
          dashboardData = null,
          onStreamUpdate = {},
        )
      assertTrue(sawNonStreamFallback)
      assertEquals("Recovered via non-streaming fallback.", recovered)
    }

  @Test
  fun `gemini separates 401 invalid key, 403 permission denied, 429 rate limit, and 503 server errors`() =
    runBlocking<Unit> {
      suspend fun runWithCode(code: Int, body: String): Exception? {
        val client =
          GeminiChatClient(
            httpClient = mockHttpClient { req -> jsonResponse(req, code, body) }
          )
        return try {
          client.streamReply(
            apiKey = "AIzaSyTestErrorSeparationKey12345678",
            selectedModelId = "gemini-2.5-flash",
            discoveredModels = listOf("gemini-2.5-flash"),
            userMessage = "Hi",
            priorMessages = emptyList(),
            dashboardData = null,
            onStreamUpdate = {},
          )
          null
        } catch (e: Exception) {
          e
        }
      }

      val e401 = runWithCode(401, """{"error":{"code":401,"message":"API key not valid"}}""")
      assertTrue(e401 is InvalidGeminiApiKeyException)

      val e403 =
        runWithCode(403, """{"error":{"code":403,"message":"Generative Language API is disabled in project"}}""")
      assertTrue(e403 is GeminiPermissionException)
      assertTrue(GeminiChatClient.isGeminiPermissionIssue(e403!!))

      val e429 = runWithCode(429, """{"error":{"code":429,"message":"Resource exhausted"}}""")
      assertTrue(e429 is GeminiRateLimitException)

      val e503 = runWithCode(503, """{"error":{"code":503,"message":"Service unavailable"}}""")
      assertTrue(e503 is GeminiServerException)
    }

  @Test
  fun `elevenLabs distinguishes permissions, validates voices, falls back models, and synthesizes MP3`() =
    runBlocking<Unit> {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val cacheDir = context.cacheDir

      // 1) 403 missing_permissions -> isPermissionIssue = true
      val permClient =
        ElevenLabsClient(
          httpClient =
            mockHttpClient { req ->
              jsonResponse(
                req,
                403,
                """{"detail":{"status":"missing_permissions","message":"Key is missing permission text_to_speech"}}""",
              )
            }
        )
      val permSynth =
        permClient.synthesizeSpeechToFile(
          apiKey = "sk_valid_format_key_1234567890",
          voiceId = "voiceValid12345",
          text = "Discipline wins.",
          cacheDir = cacheDir,
          validateVoiceFirst = true,
        )
      assertTrue(permSynth is ElevenLabsSynthesisResult.Error)
      assertEquals(
        ElevenLabsErrorKind.PERMISSION_REQUIRED,
        (permSynth as ElevenLabsSynthesisResult.Error).errorKind,
      )
      assertTrue(permSynth.isPermissionIssue)

      // 2) 404 voice_not_found -> VOICE_NOT_FOUND fast fail before TTS
      var ttsWasCalled = false
      val missingVoiceClient =
        ElevenLabsClient(
          httpClient =
            mockHttpClient { req ->
              if (req.url.toString().contains("/text-to-speech/")) {
                ttsWasCalled = true
              }
              jsonResponse(
                req,
                404,
                """{"detail":{"status":"voice_not_found","message":"Voice was not found on this account."}}""",
              )
            }
        )
      val missingRes =
        missingVoiceClient.synthesizeSpeechToFile(
          apiKey = "sk_valid_format_key_1234567890",
          voiceId = "badVoice12345",
          text = "Test",
          cacheDir = cacheDir,
          validateVoiceFirst = true,
        )
      assertFalse(ttsWasCalled)
      assertTrue(missingRes is ElevenLabsSynthesisResult.Error)
      assertEquals(ElevenLabsErrorKind.VOICE_NOT_FOUND, (missingRes as ElevenLabsSynthesisResult.Error).errorKind)

      // 3) Valid voices_read-restricted key still allows TTS via /stream with eleven_flash_v2_5 first,
      //    and falls back to eleven_multilingual_v2 if flash returns model_not_supported
      val requestedModels = mutableListOf<String>()
      val requestedUrls = mutableListOf<String>()
      val fakeMp3 = ByteArray(10_240) { 0x49 }
      val workingClient =
        ElevenLabsClient(
          httpClient =
            mockHttpClient { req ->
              val url = req.url.toString()
              requestedUrls.add(url)
              assertEquals("sk_valid_format_key_1234567890", req.header("xi-api-key"))
              when {
                url.endsWith("/voices/voiceOk12345") ->
                  jsonResponse(
                    req,
                    401,
                    """{"detail":{"status":"missing_permissions","message":"Missing permission voices_read"}}""",
                  )
                url.contains("/text-to-speech/voiceOk12345/stream") -> {
                  assertTrue(url.contains("output_format=mp3_44100_128"))
                  val buf = Buffer()
                  req.body?.writeTo(buf)
                  val bodyStr = buf.readUtf8()
                  val isFlash = bodyStr.contains("eleven_flash_v2_5")
                  requestedModels.add(if (isFlash) "eleven_flash_v2_5" else "eleven_multilingual_v2")
                  if (isFlash) {
                    jsonResponse(
                      req,
                      422,
                      """{"detail":{"status":"model_not_supported","message":"Model eleven_flash_v2_5 unavailable on this tier"}}""",
                    )
                  } else {
                    binaryResponse(req, 200, "audio/mpeg", fakeMp3)
                  }
                }
                else -> jsonResponse(req, 404, "{}")
              }
            }
        )

      var streamReadyCount = 0
      val synthOk =
        workingClient.streamSpeechToFile(
          apiKey = "sk_valid_format_key_1234567890",
          voiceId = "voiceOk12345",
          text = "Stay focused and execute.",
          cacheDir = cacheDir,
          validateVoiceFirst = true,
          onStreamReady = { _, _ -> streamReadyCount++ },
        )
      assertTrue(synthOk is ElevenLabsSynthesisResult.Success)
      val outFile = (synthOk as ElevenLabsSynthesisResult.Success).audioFile
      assertTrue(outFile.exists() && outFile.length() >= fakeMp3.size.toLong())
      assertEquals(1, streamReadyCount)
      assertEquals(listOf("eleven_flash_v2_5", "eleven_multilingual_v2"), requestedModels)
      assertTrue(requestedUrls.any { it.contains("/stream") })
      outFile.delete()
    }

  @Test
  fun `userAiConfigStore encrypts, masks, invalidates verification on voice change, and removes keys safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = UserAiConfigStore(context)
    store.clearGeminiConfig()
    store.clearElevenLabsConfig()

    assertTrue(
      store.saveGeminiApiKey(
        rawKey = "AIzaSyStoreRoundtripSecretKey998877",
        selectedModelId = "gemini-2.5-flash",
        verifiedModel = "gemini-2.5-flash",
        discoveredModels = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
        isVerified = true,
      )
    )
    assertEquals("AIzaSyStoreRoundtripSecretKey998877", store.getGeminiApiKey())
    assertTrue(store.geminiConfig.value.isVerified)
    assertFalse(store.geminiConfig.value.maskedKey.contains("StoreRoundtrip"))

    // Replace with a new ElevenLabs key & Voice A verified -> then switch to Voice B unverified
    assertTrue(
      store.saveElevenLabsConfig(
        rawKey = "sk_first_eleven_secret_1234567890",
        voiceId = "voiceAlpha1234",
        voiceName = "Alpha",
        isVerified = true,
      )
    )
    assertTrue(store.elevenLabsConfig.value.isVerified)

    assertTrue(
      store.saveElevenLabsConfig(
        rawKey = null, // keep saved key
        voiceId = "voiceBeta5678",
        voiceName = "Beta",
        isVerified = false,
      )
    )
    assertEquals("sk_first_eleven_secret_1234567890", store.getElevenLabsApiKey())
    assertFalse(store.elevenLabsConfig.value.isVerified)

    store.clearGeminiConfig()
    store.clearElevenLabsConfig()
    assertNull(store.getGeminiApiKey())
    assertNull(store.getElevenLabsApiKey())
    assertFalse(store.geminiConfig.value.hasKey)
    assertFalse(store.elevenLabsConfig.value.isConfigured)
  }

  @Test
  fun `viewModel chat retry, connection statuses, and elevenLabs voice replacement work end to end`() =
    runBlocking<Unit> {
      val app = ApplicationProvider.getApplicationContext<Application>()
      val configCleanup = UserAiConfigStore(app)
      configCleanup.clearGeminiConfig()
      configCleanup.clearElevenLabsConfig()

      var failNextGenerate = true
      var generatedAudioFile: File? = null

      val geminiHttp =
        mockHttpClient { req ->
          val url = req.url.toString()
          when {
            url.endsWith("/models?pageSize=100") ->
              jsonResponse(
                req,
                200,
                """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","supportedGenerationMethods":["generateContent"]}]}""",
              )
            url.contains("testPermissionKey") ->
              jsonResponse(req, 403, """{"error":{"code":403,"message":"Permission denied"}}""")
            url.contains(":streamGenerateContent") -> {
              if (failNextGenerate) {
                throw SocketTimeoutException("Simulated transient timeout")
              } else {
                sseResponse(
                  req,
                  "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Stay sharp.\"}]}}]}\n\ndata: [DONE]\n",
                )
              }
            }
            url.contains(":generateContent") -> {
              val bodyBuf = Buffer().also { req.body?.writeTo(it) }.readUtf8()
              if (bodyBuf.contains("Reply OK.")) {
                jsonResponse(req, 200, """{"candidates":[{"content":{"parts":[{"text":"OK"}]}}]}""")
              } else if (failNextGenerate) {
                jsonResponse(req, 503, """{"error":{"code":503,"message":"Busy"}}""")
              } else {
                jsonResponse(
                  req,
                  200,
                  """{"candidates":[{"content":{"parts":[{"text":"Stay sharp."}]}}]}""",
                )
              }
            }
            else -> jsonResponse(req, 404, "{}")
          }
        }

      val elevenHttp =
        mockHttpClient { req ->
          val url = req.url.toString()
          when {
            url.endsWith("/voices") ->
              jsonResponse(
                req,
                200,
                """{"voices":[{"voice_id":"accVoice9999","name":"Iron Coach","category":"cloned","labels":{"accent":"british"}}]}""",
              )
            url.endsWith("/voices/accVoice9999") ->
              jsonResponse(req, 200, """{"voice_id":"accVoice9999","name":"Iron Coach"}""")
            url.contains("/text-to-speech/accVoice9999") ->
              binaryResponse(req, 200, "audio/mpeg", ByteArray(400) { 0x42 })
            else ->
              jsonResponse(
                req,
                403,
                """{"detail":{"status":"missing_permissions","message":"Missing TTS permission"}}""",
              )
          }
        }

      val vm =
        DisciplineViewModel(
          application = app,
          geminiClient = GeminiChatClient(httpClient = geminiHttp),
          elevenLabsClient = ElevenLabsClient(httpClient = elevenHttp),
        )

      fun pumpMain() {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      }

      try {
        assertEquals(ConnectionStatus.UNCONFIGURED, vm.computeGeminiConnectionStatus())
        assertEquals(ConnectionStatus.UNCONFIGURED, vm.computeElevenLabsConnectionStatus())
        assertEquals(ELEVENLABS_STARTER_VOICES, vm.voiceChoices.value)

        // Test Gemini Key -> Success -> Save -> Connected
        vm.testGeminiApiKey("AIzaSyValidViewModelKey1234567890", "gemini-2.5-flash")
        withTimeout(5_000L) {
          while (vm.geminiKeyTestState.value !is GeminiKeyTestUiState.Success) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }
        assertTrue(vm.saveGeminiApiKey("AIzaSyValidViewModelKey1234567890", "gemini-2.5-flash"))
        assertEquals(ConnectionStatus.CONNECTED, vm.computeGeminiConnectionStatus())

        // Send message during transient outage -> lands cleanly in Error (never stuck in Loading) -> Retry succeeds
        vm.sendChatMessage("Help me focus")
        withTimeout(8_000L) {
          while (vm.chatTurnStatus.value !is ChatTurnStatus.Error) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }
        failNextGenerate = false
        vm.retryLastChatMessage()
        withTimeout(8_000L) {
          while (vm.chatTurnStatus.value !is ChatTurnStatus.Idle) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }
        assertEquals(ConnectionStatus.CONNECTED, vm.computeGeminiConnectionStatus())

        // ElevenLabs: Load My Voices strictly replaces starter presets with account voices, without falsely marking CONNECTED yet
        vm.fetchElevenLabsVoices("sk_valid_viewmodel_key_12345678")
        withTimeout(5_000L) {
          while (!vm.hasLoadedAccountVoices.value) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }
        assertEquals(1, vm.voiceChoices.value.size)
        assertEquals("accVoice9999", vm.voiceChoices.value.single().voiceId)
        assertNotNull(vm.elevenLabsTestState.value as? ElevenLabsTestUiState.Success)
        assertEquals(ConnectionStatus.UNCONFIGURED, vm.computeElevenLabsConnectionStatus())

        // Preview / Test Voice synthesizes audio -> immediately marks CONNECTED before playback ends
        vm.testAndPreviewElevenLabsVoice(
          keyInput = "sk_valid_viewmodel_key_12345678",
          voiceIdInput = "accVoice9999",
          voiceNameInput = "Iron Coach",
          cacheDir = app.cacheDir,
          onAudioReadyToPlay = { generatedAudioFile = it },
        )
        withTimeout(5_000L) {
          while (generatedAudioFile == null) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }
        assertTrue(vm.saveElevenLabsConfig("sk_valid_viewmodel_key_12345678", "accVoice9999", "Iron Coach"))
        assertEquals(ConnectionStatus.CONNECTED, vm.computeElevenLabsConnectionStatus())

        // Permission error during runtime playback updates status to PERMISSION_REQUIRED
        vm.reportElevenLabsRuntimeError("Missing permission text_to_speech", ElevenLabsErrorKind.PERMISSION_REQUIRED)
        assertEquals(ConnectionStatus.PERMISSION_REQUIRED, vm.computeElevenLabsConnectionStatus())
      } finally {
        generatedAudioFile?.delete()
        vm.removeGeminiApiKey()
        vm.removeElevenLabsConfig()
        pumpMain()
      }
    }

  @Test
  fun `elevenLabs preserves INVALID_KEY and QUOTA_EXCEEDED errorKind during voice preflight`() =
    runBlocking<Unit> {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val cacheDir = context.cacheDir

      val invalidKeyClient =
        ElevenLabsClient(
          httpClient =
            mockHttpClient { req ->
              jsonResponse(
                req,
                401,
                """{"detail":{"status":"invalid_api_key","message":"Invalid API key"}}""",
              )
            }
        )
      val synth401 =
        invalidKeyClient.synthesizeSpeechToFile(
          apiKey = "sk_bad_key_1234567890",
          voiceId = "voiceValid12345",
          text = "Hello",
          cacheDir = cacheDir,
          validateVoiceFirst = true,
        )
      assertTrue(synth401 is ElevenLabsSynthesisResult.Error)
      assertEquals(
        ElevenLabsErrorKind.INVALID_KEY,
        (synth401 as ElevenLabsSynthesisResult.Error).errorKind,
      )

      val quotaClient =
        ElevenLabsClient(
          httpClient =
            mockHttpClient { req ->
              jsonResponse(
                req,
                429,
                """{"detail":{"status":"quota_exceeded","message":"Character quota exceeded"}}""",
              )
            }
        )
      val synth429 =
        quotaClient.synthesizeSpeechToFile(
          apiKey = "sk_quota_key_1234567890",
          voiceId = "voiceValid12345",
          text = "Hello",
          cacheDir = cacheDir,
          validateVoiceFirst = true,
        )
      assertTrue(synth429 is ElevenLabsSynthesisResult.Error)
      assertEquals(
        ElevenLabsErrorKind.QUOTA_EXCEEDED,
        (synth429 as ElevenLabsSynthesisResult.Error).errorKind,
      )
    }

  @Test
  fun `voiceSessionController requestAudioFocus supplies listener on API 26+ and abandons focus cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val shadowAudio = Shadows.shadowOf(audioManager)

    val controller =
      VoiceSessionController(
        context = context,
        onSpeechRecognized = {},
      )
    try {
      // Must NOT throw IllegalStateException("Can't use delayed focus or pause on duck without a listener")
      val result = controller.requestAudioFocus()
      assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, result)
      val latestRequest = shadowAudio.lastAudioFocusRequest
      assertNotNull(latestRequest)
      assertNotNull(latestRequest.audioFocusRequest)
      assertNotNull(latestRequest.listener)

      // Handle gain/loss/transient/duck without throwing
      controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
      controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
      controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)

      // Stopping / completion abandons audio focus
      controller.stopAudioPlayback()
      assertNotNull(shadowAudio.lastAbandonedAudioFocusRequest)

      controller.requestAudioFocus()
      controller.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
      assertNotNull(shadowAudio.lastAbandonedAudioFocusRequest)
    } finally {
      controller.release()
    }
  }

  @Test
  fun `progressiveAudioMediaDataSource streams initial bytes before full download completion`() {
    val dataSource = ProgressiveAudioMediaDataSource(initialCapacity = 1024)
    val firstChunk = ByteArray(8192) { 0x1A }
    val secondChunk = ByteArray(4096) { 0x2B }

    dataSource.append(firstChunk, firstChunk.size)
    // While stream is still downloading, size is unknown (-1) but initial bytes are immediately readable
    assertEquals(-1L, dataSource.size)

    val readBuf = ByteArray(4096)
    val readCount = dataSource.readAt(0L, readBuf, 0, readBuf.size)
    assertEquals(4096, readCount)
    assertArrayEquals(ByteArray(4096) { 0x1A }, readBuf)

    dataSource.append(secondChunk, secondChunk.size)
    dataSource.markCompleted()
    assertEquals((8192 + 4096).toLong(), dataSource.size)

    val tailBuf = ByteArray(4096)
    val tailRead = dataSource.readAt(8192L, tailBuf, 0, tailBuf.size)
    assertEquals(4096, tailRead)
    assertArrayEquals(secondChunk, tailBuf)
    dataSource.close()
  }

  @Test
  fun `gemini streamReply in Voice Mode prioritizes Flash, skips preflight models call, and caps to 2 sentences`() =
    runBlocking<Unit> {
      val seenUrls = mutableListOf<String>()
      var capturedMaxTokens = -1
      val client =
        GeminiChatClient(
          httpClient =
            mockHttpClient { req ->
              val url = req.url.toString()
              seenUrls.add(url)
              val reqBody = Buffer().also { req.body?.writeTo(it) }.readUtf8()
              if (url.contains(":streamGenerateContent") && url.contains("gemini-2.5-flash")) {
                if (reqBody.contains("\"maxOutputTokens\":120")) {
                  capturedMaxTokens = 120
                }
                val sse =
                  "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Lock in right now. Put the phone away. Extra third sentence should be trimmed.\"}]}}]}\n\ndata: [DONE]\n"
                sseResponse(req, sse)
              } else {
                jsonResponse(req, 500, "{}")
              }
            }
        )

      val reply =
        client.streamReply(
          apiKey = "AIzaSyValidVoiceFlashKey1234567890",
          selectedModelId = "gemini-2.5-pro",
          discoveredModels = listOf("gemini-2.5-pro", "gemini-2.5-flash"),
          userMessage = "Motivate me",
          priorMessages = emptyList(),
          dashboardData = null,
          isVoiceConversation = true,
          onStreamUpdate = {},
        )

      assertEquals(120, capturedMaxTokens)
      assertFalse(seenUrls.any { it.contains("/models?pageSize=100") })
      assertTrue(seenUrls.any { it.contains("gemini-2.5-flash:streamGenerateContent") })
      assertEquals("Lock in right now. Put the phone away.", reply)
    }

  @Test
  fun `userAiConfigStore warmup loads saved encrypted credentials cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val writer = UserAiConfigStore(context)
    writer.clearGeminiConfig()
    writer.saveGeminiApiKey(
      rawKey = "AIzaSyWarmupRoundtripKey1234567890",
      selectedModelId = "gemini-2.5-flash",
      isVerified = true,
    )

    val readerDefault = UserAiConfigStore(context)
    // Lazy until warmup
    assertFalse(readerDefault.geminiConfig.value.hasKey)
    readerDefault.warmup()
    assertTrue(readerDefault.geminiConfig.value.hasKey)
    assertEquals("AIzaSyWarmupRoundtripKey1234567890", readerDefault.getGeminiApiKey())
    assertFalse(readerDefault.aiServiceEnabled.value)

    writer.setAiServiceEnabled(true)
    val readerEnabled = UserAiConfigStore(context)
    readerEnabled.warmup()
    assertTrue(readerEnabled.aiServiceEnabled.value)

    writer.setAiServiceEnabled(false)
    val readerDisabled = UserAiConfigStore(context)
    readerDisabled.warmup()
    assertFalse(readerDisabled.aiServiceEnabled.value)

    writer.clearGeminiConfig()
  }

  @Test
  fun `gemini transcribeSpeechAudio encodes recorded audio cleanly and viewModel voice transcription + retry flow works`() =
    runBlocking<Unit> {
      val app = ApplicationProvider.getApplicationContext<Application>()
      val storeCleanup = UserAiConfigStore(app)
      storeCleanup.clearGeminiConfig()
      storeCleanup.clearElevenLabsConfig()

      val tempAudio = File.createTempFile("voice_test_", ".m4a", app.cacheDir).apply {
        writeBytes(ByteArray(2048) { 0x1F })
      }
      var failFirstVoiceReply = true
      val geminiHttp =
        mockHttpClient { req ->
          val url = req.url.toString()
          val reqBody = Buffer().also { req.body?.writeTo(it) }.readUtf8()
          when {
            url.endsWith("/models?pageSize=100") ->
              jsonResponse(
                req,
                200,
                """{"models":[{"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","supportedGenerationMethods":["generateContent"]}]}""",
              )
            url.contains(":generateContent") && reqBody.contains("inline_data") ->
              jsonResponse(
                req,
                200,
                """{"candidates":[{"content":{"parts":[{"text":"How is my streak looking today?"}]}}]}""",
              )
            url.contains(":streamGenerateContent") ->
              if (failFirstVoiceReply) {
                jsonResponse(req, 503, """{"error":{"code":503,"message":"Temporary overload"}}""")
              } else {
                sseResponse(
                  req,
                  "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Your streak is clean. Keep moving forward.\"}]}}]}\n\ndata: [DONE]\n",
                )
              }
            url.contains(":generateContent") && failFirstVoiceReply ->
              jsonResponse(req, 503, """{"error":{"code":503,"message":"Temporary overload"}}""")
            else -> jsonResponse(req, 404, "{}")
          }
        }

      val elevenHttp =
        mockHttpClient { req ->
          jsonResponse(req, 200, """{"voice_id":"voiceValid12345","name":"Coach"}""")
        }

      val vm =
        DisciplineViewModel(
          application = app,
          geminiClient = GeminiChatClient(httpClient = geminiHttp),
          elevenLabsClient = ElevenLabsClient(httpClient = elevenHttp),
        )

      fun pumpMain() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      }

      try {
        vm.saveGeminiApiKey("AIzaSyVoiceTranscriptionKey1234567", "gemini-2.5-flash")
        vm.saveElevenLabsConfig("sk_voice_test_key_1234567890", "voiceValid12345", "Coach")

        // Transcribe audio -> adds single user turn -> Gemini fails transiently -> Retry recovers without duplicating user turn
        var finishedFlag = false
        vm.transcribeAndSendVoiceAudio(
          audioFile = tempAudio,
          onTranscribingFinished = { finishedFlag = true },
          onTranscriptionFailed = {},
        )

        withTimeout(6_000L) {
          while (!finishedFlag || vm.voiceTurnStatus.value !is com.example.ui.VoiceTurnStatus.Error) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }

        assertFalse("Temp audio file must be deleted after transcription", tempAudio.exists())
        assertEquals(1, vm.voiceTurns.value.size)
        assertEquals("How is my streak looking today?", vm.voiceTurns.value.single().text)

        val retryAction = vm.lastVoiceRetryAction.value as? com.example.ui.VoiceRetryAction.RetryGeminiTurn
        assertNotNull(retryAction)
        failFirstVoiceReply = false
        vm.retryLastVoiceGeminiTurn(retryAction!!.transcript, retryAction.userTurnAlreadyAdded)

        withTimeout(6_000L) {
          while (vm.voiceTurns.value.size < 2 || vm.voiceTurnStatus.value !is com.example.ui.VoiceTurnStatus.Idle) {
            pumpMain()
            kotlinx.coroutines.delay(25L)
          }
        }

        assertEquals(2, vm.voiceTurns.value.size)
        assertEquals("user", vm.voiceTurns.value[0].role)
        assertEquals("model", vm.voiceTurns.value[1].role)
        assertEquals("Your streak is clean. Keep moving forward.", vm.voiceTurns.value[1].text)
      } finally {
        tempAudio.delete()
        vm.removeGeminiApiKey()
        vm.removeElevenLabsConfig()
        pumpMain()
      }
    }

  @Test
  fun `viewModel unavailable 404 model surfaces suggestedModelId and switchModelAndRetryChat succeeds`() =
    runBlocking<Unit> {
      val app = ApplicationProvider.getApplicationContext<Application>()
      UserAiConfigStore(app).clearGeminiConfig()

      val geminiHttp =
        mockHttpClient { req ->
          val url = req.url.toString()
          when {
            url.endsWith("/models?pageSize=100") ->
              jsonResponse(
                req,
                200,
                """
                {
                  "models": [
                    {"name": "models/gemini-2.5-flash", "displayName": "Gemini 2.5 Flash", "supportedGenerationMethods": ["generateContent"]}
                  ]
                }
                """.trimIndent(),
              )
            url.contains("gemini-retired-model") ->
              jsonResponse(
                req,
                404,
                """{"error":{"code":404,"message":"models/gemini-retired-model is not found"}}""",
              )
            url.contains("gemini-2.5-flash:streamGenerateContent") ->
              sseResponse(
                req,
                "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Switched cleanly.\"}]}}]}\n\ndata: [DONE]\n",
              )
            else -> jsonResponse(req, 404, "{}")
          }
        }

      val vm =
        DisciplineViewModel(
          application = app,
          geminiClient = GeminiChatClient(httpClient = geminiHttp),
          elevenLabsClient = ElevenLabsClient(httpClient = mockHttpClient { jsonResponse(it, 200, "{}") }),
        )

      fun pumpMain() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      }

      val chatCollectorJob = launch(Dispatchers.Main.immediate) { vm.chatMessages.collect {} }
      try {
        vm.saveGeminiApiKey("AIzaSyModelSwitchTestKey12345678", "gemini-retired-model")
        withTimeout(4_000L) {
          while (vm.geminiConfig.value.discoveredModels.isEmpty() || vm.isRefreshingModels.value) {
            pumpMain()
            kotlinx.coroutines.delay(20L)
          }
        }
        vm.selectGeminiModel("gemini-retired-model")

        vm.sendChatMessage("Test switch")
        withTimeout(5_000L) {
          while (vm.chatTurnStatus.value !is ChatTurnStatus.Error) {
            pumpMain()
            kotlinx.coroutines.delay(20L)
          }
        }
        val err = vm.chatTurnStatus.value as ChatTurnStatus.Error
        assertEquals("gemini-2.5-flash", err.suggestedModelId)

        vm.switchModelAndRetryChat(err.suggestedModelId!!)
        withTimeout(5_000L) {
          while (vm.chatTurnStatus.value !is ChatTurnStatus.Idle || vm.chatMessages.value.size < 2) {
            pumpMain()
            kotlinx.coroutines.delay(20L)
          }
        }
        assertEquals("gemini-2.5-flash", vm.geminiConfig.value.selectedModelId)
        assertEquals("Switched cleanly.", vm.chatMessages.value.last().text)
      } finally {
        chatCollectorJob.cancel()
        vm.removeGeminiApiKey()
        pumpMain()
      }
    }
}
