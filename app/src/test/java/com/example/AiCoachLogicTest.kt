package com.example

import com.example.ai.DEFAULT_GEMINI_MODEL_ID
import com.example.ai.ELEVENLABS_STARTER_VOICES
import com.example.ai.ElevenLabsClient
import com.example.ai.GeminiChatClient
import com.example.ai.InvalidGeminiApiKeyException
import com.example.ai.MissingGeminiKeyException
import com.example.ai.NormalizedTurn
import com.example.ai.PreparedChatRequest
import com.example.ai.UserAiConfigStore
import com.example.ai.VoiceSessionController
import com.example.data.ActivityLogEntity
import com.example.data.ChatMessageEntity
import com.example.data.DayHistoryEntity
import com.example.data.DisciplineRepository
import com.example.data.HabitEntity
import com.example.ui.DisciplineDashboardData
import com.example.ui.HistoryDayWithLogs
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCoachLogicTest {
  private fun sampleDashboardData(): DisciplineDashboardData {
    val positive = HabitEntity(id = 1, title = "Deep Focus 45m", points = 20, isStarter = true)
    val negative = HabitEntity(id = 2, title = "Scrolled Reels", points = -15, isStarter = true)
    val log1 = ActivityLogEntity(id = 10, habitTitle = "Deep Focus 45m", points = 20)
    val day1 =
      DayHistoryEntity(
        id = 100,
        dayNumber = 1,
        score = 25,
        isWin = true,
        penaltyDaysAssigned = 0,
        dateKey = "2026-12-15",
      )
    return DisciplineDashboardData(
      todayScore = 20,
      positiveHabitRows = listOf(listOf(positive)),
      negativeHabitRows = listOf(listOf(negative)),
      allHabits = listOf(positive, negative),
      todayLogs = listOf(log1),
      historyEntries = listOf(HistoryDayWithLogs(day = day1, activities = emptyList())),
      currentStreak = 5,
      totalBonusXp = 250,
      nextMilestoneDays = 7,
      nextMilestoneXp = 250,
      remainingPenaltyDays = 1,
      projectedPenaltyDays = 0,
      latestFinishResult = null,
      levelInfo = com.example.data.LevelSystem.progressForXp(295),
      rewards = emptyList(),
      isTodayCompleted = false,
      hasCompletedOnboarding = true,
      totalDaysCompleted = 1,
    )
  }

  @Test
  fun `validateGeminiApiKey, validateElevenLabsApiKey, validateVoiceId, and maskSecret behave safely`() {
    assertNotNull(UserAiConfigStore.validateGeminiApiKey("   "))
    assertNotNull(UserAiConfigStore.validateGeminiApiKey("AIza invalid space 123456"))
    assertNotNull(UserAiConfigStore.validateGeminiApiKey("short"))
    assertNull(UserAiConfigStore.validateGeminiApiKey("AIzaSyDummyValidLookingKey1234567890"))

    assertNotNull(UserAiConfigStore.validateElevenLabsApiKey("  "))
    assertNotNull(UserAiConfigStore.validateElevenLabsApiKey("sk short"))
    assertNotNull(UserAiConfigStore.validateElevenLabsApiKey("shortkey"))
    assertNull(UserAiConfigStore.validateElevenLabsApiKey("sk_dummy_elevenlabs_key_12345678"))

    assertNotNull(UserAiConfigStore.validateVoiceId(""))
    assertNotNull(UserAiConfigStore.validateVoiceId("bad id!"))
    assertNotNull(UserAiConfigStore.validateVoiceId("abc"))
    assertNull(UserAiConfigStore.validateVoiceId("21m00Tcm4TlvDq8ikWAM"))

    val masked = UserAiConfigStore.maskSecret("AIzaSyDummyValidLookingKey1234567890")
    assertTrue(masked.startsWith("AIza"))
    assertTrue(masked.endsWith("7890"))
    assertFalse(masked.contains("DummyValidLooking"))
  }

  @Test
  fun `hex encode and decode roundtrips secret cipher bytes accurately`() {
    val sample = byteArrayOf(0x00, 0x1A, 0x7F, -0x80, -0x01, 0x42)
    val hex = UserAiConfigStore.encodeHex(sample)
    val decoded = UserAiConfigStore.decodeHex(hex)
    assertArrayEquals(sample, decoded)
  }

  @Test
  fun `prepareChatRequest embeds live IronWill context and strictly alternates turns`() {
    val prior =
      listOf(
        ChatMessageEntity(id = 1, sessionId = 1, role = "user", text = "I feel tired today"),
        ChatMessageEntity(id = 2, sessionId = 1, role = "model", text = "Start with one small win."),
      )

    val prepared =
      GeminiChatClient.prepareChatRequest(
        userMessage = "What should I do next?",
        priorMessages = prior,
        dashboardData = sampleDashboardData(),
      )

    assertEquals("What should I do next?", prepared.effectivePrompt)
    assertEquals(2, prepared.historyTurns.size)
    assertEquals("user", prepared.historyTurns[0].role)
    assertTrue(prepared.historyTurns[0].text.contains("+20 XP"))
    assertTrue(prepared.historyTurns[0].text.contains("5 consecutive day(s)"))
    assertEquals("model", prepared.historyTurns[1].role)
  }

  @Test
  fun `prepareChatRequest coalesces consecutive user messages cleanly`() {
    val prior =
      listOf(
        ChatMessageEntity(id = 1, sessionId = 1, role = "user", text = "First prompt"),
        ChatMessageEntity(id = 2, sessionId = 1, role = "user", text = "Second prompt"),
      )

    val prepared =
      GeminiChatClient.prepareChatRequest(
        userMessage = "Third prompt",
        priorMessages = prior,
        dashboardData = sampleDashboardData(),
      )

    assertTrue(prepared.historyTurns.isEmpty())
    assertTrue(prepared.effectivePrompt.contains("First prompt"))
    assertTrue(prepared.effectivePrompt.contains("Second prompt"))
    assertTrue(prepared.effectivePrompt.contains("Third prompt"))
  }

  @Test
  fun `parseAvailableChatModelOptions filters preview, experimental, specialized, and redundant revision models cleanly`() {
    val json =
      """
      {
        "models": [
          {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
          {"name": "models/gemini-2.5-flash", "displayName": "Gemini 2.5 Flash", "description": "Fast hybrid reasoning model.", "inputTokenLimit": 1048576, "outputTokenLimit": 65536, "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-2.5-flash-001", "displayName": "Gemini 2.5 Flash 001", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-2.5-flash-lite", "displayName": "Gemini 2.5 Flash-Lite", "description": "Cost efficient low latency model.", "inputTokenLimit": 1048576, "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-2.5-pro", "displayName": "Gemini 2.5 Pro", "description": "Complex reasoning model.", "inputTokenLimit": 1048576, "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-2.5-flash-preview-tts", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-2.5-flash-image-preview", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-2.0-flash-exp", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-live-2.5-flash-preview", "supportedGenerationMethods": ["bidiGenerateContent"]},
          {"name": "models/gemma-3-27b-it", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/learnlm-2.0-flash-experimental", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-flash-latest", "supportedGenerationMethods": ["generateContent"]},
          {"name": "models/gemini-1.5-pro", "displayName": "Gemini 1.5 Pro", "description": "Deprecated legacy model.", "supportedGenerationMethods": ["generateContent"]}
        ]
      }
      """.trimIndent()

    val options = GeminiChatClient.parseAvailableChatModelOptions(json)
    assertEquals(
      listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro"),
      options.map { it.id },
    )
    val flash = options.first()
    assertEquals("Gemini 2.5 Flash", flash.displayName)
    assertTrue(flash.capabilitySummary.contains("1M context"))
    assertFalse(options.any { it.capabilitySummary.contains("free", ignoreCase = true) })

    val roundtripped =
      GeminiChatClient.deserializeModelOptions(GeminiChatClient.serializeModelOptions(options))
    assertEquals(options, roundtripped)
  }

  @Test
  fun `buildModelCandidateQueue puts selected model first and voice mode prioritizes Flash models`() {
    assertEquals("gemini-2.5-flash", DEFAULT_GEMINI_MODEL_ID)

    val queue =
      GeminiChatClient.buildModelCandidateQueue(
        selectedModelId = "gemini-2.5-flash-lite",
        discoveredModels = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite"),
      )
    assertEquals("gemini-2.5-flash-lite", queue.first())
    assertTrue(DEFAULT_GEMINI_MODEL_ID in queue)
    assertEquals(queue.size, queue.distinct().size)

    val voiceQueue =
      GeminiChatClient.buildExecutionCandidateQueue(
        selectedModelId = "gemini-2.5-pro",
        discoveredModels = listOf("gemini-2.5-pro", "gemini-2.5-flash"),
        isVoiceConversation = true,
      )
    assertEquals("gemini-2.5-flash", voiceQueue.first())
    assertTrue(voiceQueue.indexOf("gemini-2.5-flash") < voiceQueue.indexOf("gemini-2.5-pro"))
  }

  @Test
  fun `trimToMaxSentences limits voice replies to two short sentences`() {
    val longReply = "First lock in now. Put your phone down. Start a 25 minute sprint. Win the day."
    assertEquals("First lock in now. Put your phone down.", GeminiChatClient.trimToMaxSentences(longReply, 2))
    assertEquals("Only one sentence!", GeminiChatClient.trimToMaxSentences("Only one sentence!", 2))
  }

  @Test
  fun `buildGenerateContentPayload and SSE parser handle thoughts and stream chunks`() {
    val payload =
      GeminiChatClient.buildGenerateContentPayload(
        systemInstructionText = "Coach instruction",
        prepared =
          PreparedChatRequest(
            historyTurns = listOf(NormalizedTurn("user", "Hello"), NormalizedTurn("model", "Hi")),
            effectivePrompt = "Plan my evening",
          ),
      )

    val parsed = Json.parseToJsonElement(payload).jsonObject
    assertEquals(3, parsed["contents"]!!.jsonArray.size)
    assertTrue(parsed.containsKey("system_instruction"))

    val sseChunk =
      """
      {
        "candidates": [
          {
            "content": {
              "parts": [
                {"text": "hidden thinking", "thought": true},
                {"text": "Focus for 25 minutes now."}
              ]
            }
          }
        ]
      }
      """.trimIndent()

    assertEquals(
      "Focus for 25 minutes now.",
      GeminiChatClient.extractDeltaTextFromSseJson(sseChunk),
    )
  }

  @Test
  fun `Gemini error mappers detect missing key, invalid key, offline, timeout, and safety block`() {
    val invalid =
      GeminiChatClient.mapHttpFailure(
        400,
        """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key."}}""",
      )
    assertTrue(invalid is InvalidGeminiApiKeyException)
    assertTrue(GeminiChatClient.isGeminiKeyIssue(invalid))
    assertTrue(GeminiChatClient.isGeminiKeyIssue(MissingGeminiKeyException()))

    assertTrue(
      GeminiChatClient.formatUserError(UnknownHostException("offline"))
        .contains("internet", ignoreCase = true)
    )
    assertTrue(
      GeminiChatClient.formatUserError(SocketTimeoutException("read timeout"))
        .contains("timed out", ignoreCase = true)
    )
    assertEquals(
      "SAFETY",
      GeminiChatClient.extractPromptBlockReason("""{"promptFeedback":{"blockReason":"SAFETY"}}"""),
    )
  }

  @Test
  fun `ElevenLabs client builds payload, parses account voices, prepares text, and maps errors`() {
    assertTrue(ELEVENLABS_STARTER_VOICES.isNotEmpty())

    val ttsJson = ElevenLabsClient.buildTtsPayload("Stay disciplined today.")
    val parsedPayload = Json.parseToJsonElement(ttsJson).jsonObject
    assertEquals("Stay disciplined today.", parsedPayload["text"]!!.jsonPrimitive.content)
    assertEquals("eleven_flash_v2_5", parsedPayload["model_id"]!!.jsonPrimitive.content)

    val voicesJson =
      """
      {
        "voices": [
          {"voice_id": "v12345678", "name": "Alex", "category": "premade", "labels": {"accent": "american"}}
        ]
      }
      """.trimIndent()
    val parsedVoices = ElevenLabsClient.parseVoicesJson(voicesJson)
    assertEquals(1, parsedVoices.size)
    assertEquals("v12345678", parsedVoices.first().voiceId)
    assertEquals("Alex", parsedVoices.first().name)
    assertEquals("premade · american", parsedVoices.first().subtitle)

    val err401 = ElevenLabsClient.mapElevenLabsFailure(401, "{}")
    assertTrue(err401.message.contains("401"))
    val err404 = ElevenLabsClient.mapElevenLabsFailure(404, "{}")
    assertTrue(err404.message.contains("404"))
    val err422 =
      ElevenLabsClient.mapElevenLabsFailure(
        422,
        """{"detail":{"message":"Voice not found"}}""",
      )
    assertTrue(err422.message.contains("Voice not found"))
  }

  @Test
  fun `sanitizeForSpeech strips markdown cleanly and generateChatTitle clips neatly`() {
    val clean = VoiceSessionController.sanitizeForSpeech("### Plan\n- **Focus:** `25m` sprint")
    assertFalse(clean.contains("#"))
    assertFalse(clean.contains("*"))
    assertFalse(clean.contains("`"))
    assertTrue(clean.contains("Focus: 25m sprint"))

    assertEquals("New Chat", DisciplineRepository.generateChatTitle("   "))
    val title =
      DisciplineRepository.generateChatTitle(
        "How do I stop scrolling social media before sleep?",
        maxChars = 32,
      )
    assertTrue(title.length <= 32)
    assertTrue(title.endsWith("…"))
  }
}
