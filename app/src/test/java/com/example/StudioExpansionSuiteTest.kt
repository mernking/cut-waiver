package com.example

import com.example.engine.DeviceAssetLibraryEngine
import com.example.engine.TimelineEngine
import com.example.engine.TransformMath
import com.example.engine.ai.AgentSkillsRegistry
import com.example.engine.ai.AiEditorOrchestrator
import com.example.engine.ai.AiToolExecutor
import com.example.engine.ai.AiToolHost
import com.example.engine.ai.ByokKeyVault
import com.example.engine.ai.ByokLlmClient
import com.example.engine.ai.InMemoryByokSecretStore
import com.example.engine.ai.LlmHttpTransport
import com.example.engine.ai.LlmImageAttachment
import com.example.engine.ai.LlmTurnMessage
import com.example.model.AgentAttachment
import com.example.model.AgentMentionRef
import com.example.model.AgentSkillId
import com.example.model.AiProviderProfile
import com.example.model.AiProviderType
import com.example.model.CaptionStylePreset
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.DeviceLibraryEntry
import com.example.model.EffectType
import com.example.model.GradenProject
import com.example.model.KeyframeEase
import com.example.model.LinkedAssetFolder
import com.example.model.MediaAsset
import com.example.model.MediaFilter
import com.example.model.MediaType
import com.example.model.MotionBehaviorType
import com.example.model.ProceduralMotionSpec
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.render.RenderMath
import com.example.render.RenderProject
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioExpansionSuiteTest {

    @Test
    fun deviceAssetLibrary_classificationAndSearchFilter() {
        assertEquals(MediaType.VIDEO, DeviceAssetLibraryEngine.classifyMediaType("broll_city.MP4", null))
        assertEquals(MediaType.AUDIO, DeviceAssetLibraryEngine.classifyMediaType("whoosh_hit.wav", null))
        assertEquals(MediaType.IMAGE, DeviceAssetLibraryEngine.classifyMediaType("card_bg.webp", "image/webp"))
        assertNull(DeviceAssetLibraryEngine.classifyMediaType("readme.txt", "text/plain"))

        val entries = listOf(
            DeviceLibraryEntry(
                id = "d1",
                rootFolderId = "r1",
                folderPath = "SFX",
                displayName = "SFX",
                uriString = "content://tree/sfx",
                mediaType = MediaType.IMAGE,
                isDirectory = true,
                childDocId = "doc_sfx"
            ),
            DeviceLibraryEntry(
                id = "f1",
                rootFolderId = "r1",
                folderPath = "SFX/Whooshes",
                displayName = "riser_fast.wav",
                uriString = "content://tree/riser",
                mediaType = MediaType.AUDIO,
                isDirectory = false
            ),
            DeviceLibraryEntry(
                id = "f2",
                rootFolderId = "r1",
                folderPath = "B-Roll",
                displayName = "office_desk.mp4",
                uriString = "content://tree/office",
                mediaType = MediaType.VIDEO,
                isDirectory = false
            )
        )

        val audioOnly = DeviceAssetLibraryEngine.filterEntries(entries, MediaFilter.AUDIO, "")
        assertEquals(listOf("d1", "f1"), audioOnly.map { it.id })

        val whooshSearch = DeviceAssetLibraryEngine.filterEntries(entries, MediaFilter.ALL, "whooshes")
        assertEquals(listOf("f1"), whooshSearch.map { it.id })
    }

    @Test
    fun transformMath_absentMotionProceduralAndParentingCycleSafe() {
        val swingBase = ClipTransform(offsetX = 0.1f, offsetY = -0.1f, rotationDeg = 0f, scale = 1f)
        val swung = TransformMath.applyProceduralMotion(
            swingBase,
            ProceduralMotionSpec(type = MotionBehaviorType.SWING, frequencyHz = 1f, amplitude = 0.8f),
            localMs = 250L
        )
        assertTrue(swung.rotationDeg > 10f)

        val springEarly = TransformMath.applyProceduralMotion(
            swingBase,
            ProceduralMotionSpec(type = MotionBehaviorType.SPRING_POP, frequencyHz = 1.5f, amplitude = 1f),
            localMs = 20L
        )
        assertTrue(springEarly.opacity < 0.5f)
        assertTrue(springEarly.scale < 1f)

        val nullParent = TimelineClip(
            id = "null_rig",
            assetId = "null",
            name = "Camera Rig Null",
            uriString = "",
            type = MediaType.TEXT,
            trackId = "T1",
            startTimeMs = 0L,
            durationMs = 4000L,
            sourceDurationMs = 4000L,
            isNullController = true,
            transform = ClipTransform(offsetX = 0f, offsetY = 0f, scale = 1f, rotationDeg = 0f),
            keyframes = listOf(
                ClipKeyframe(0L, 0f, 0f, 1f, 0f, 1f),
                ClipKeyframe(2000L, 0.25f, -0.10f, 1.5f, 90f, 1f)
            )
        )
        val childCard = TimelineClip(
            id = "child_card",
            assetId = "card",
            name = "Iman Glass Card",
            uriString = "",
            type = MediaType.TEXT,
            trackId = "T1",
            startTimeMs = 0L,
            durationMs = 4000L,
            sourceDurationMs = 4000L,
            parentClipId = "null_rig",
            motionBlurAmount = 0.85f,
            transform = ClipTransform(offsetX = 0.1f, offsetY = 0f, scale = 1f, rotationDeg = 0f)
        )
        val allClips = listOf(nullParent, childCard)

        val evaluatedChild = TransformMath.resolveParentedTransform(childCard, allClips, 2000L)
        assertEquals(1.5f, evaluatedChild.scale, 0.02f)
        assertEquals(90f, evaluatedChild.rotationDeg, 0.1f)
        // Child offset (0.1, 0) rotated 90 deg becomes (0, 0.15) after scale 1.5, plus parent translation (0.25, -0.10)
        assertEquals(0.25f, evaluatedChild.offsetX, 0.03f)
        assertEquals(0.05f, evaluatedChild.offsetY, 0.03f)

        // Cycle protection: A -> B -> A must return cleanly without StackOverflowError
        val cycleA = childCard.copy(id = "cycA", parentClipId = "cycB")
        val cycleB = childCard.copy(id = "cycB", parentClipId = "cycA")
        val cycleRes = TransformMath.resolveParentedTransform(cycleA, listOf(cycleA, cycleB), 1000L)
        assertNotNull(cycleRes)

        // RenderMath skips Null controller from visual output while driving child MOTION_BLUR via velocity
        val proj = GradenProject(
            tracks = listOf(TimelineTrack("T1", "T1", TrackCategory.TEXT, isAudio = false)),
            clips = allClips
        )
        val layers = RenderMath.layers(RenderProject.freeze(proj), 1000L)
        assertEquals(1, layers.size)
        assertEquals("child_card", layers.first().clipId)
        assertTrue(layers.first().fx.any { it.type == EffectType.MOTION_BLUR })
    }

    @Test
    fun byokKeyMaskAndMultiProviderRestSerialization() = runBlocking {
        val store = InMemoryByokSecretStore()
        store.setKey("p_anth", "sk-ant-api03-1234567890abcdef")
        assertEquals("sk-a••••cdef", store.maskedPreview("p_anth"))

        val recordedRequests = mutableListOf<Triple<String, String, String>>()
        val fakeTransport = object : LlmHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?
            ): Pair<Int, String> {
                recordedRequests += Triple(url, headers.toString(), jsonBody.orEmpty())
                return if (url.contains("anthropic")) {
                    200 to """
                        {
                          "stop_reason": "tool_use",
                          "content": [
                            {"type": "text", "text": "Inspecting timeline first."},
                            {"type": "tool_use", "id": "toolu_1", "name": "inspect_timeline_state", "input": {}}
                          ]
                        }
                    """.trimIndent()
                } else {
                    200 to """
                        {
                          "choices": [{
                            "finish_reason": "tool_calls",
                            "message": {
                              "content": "Checking bin.",
                              "tool_calls": [{
                                "id": "call_1",
                                "type": "function",
                                "function": {"name": "inspect_asset_library", "arguments": "{\"query\":\"sfx\"}"}
                              }]
                            }
                          }]
                        }
                    """.trimIndent()
                }
            }
        }

        val client = ByokLlmClient(fakeTransport)
        val anthropicProfile = AiProviderProfile(
            id = "p_anth",
            label = "Claude",
            providerType = AiProviderType.ANTHROPIC,
            baseUrl = "https://api.anthropic.com",
            modelId = "claude-3-7-sonnet-20250219"
        )
        val msgWithImage = LlmTurnMessage.User(
            text = "Color check this frame",
            images = listOf(LlmImageAttachment("frame.jpg", "image/jpeg", "ZmFrZWJhc2U2NA=="))
        )
        val anthResp = client.chatTurn(anthropicProfile, store.getKey("p_anth"), "Sys", listOf(msgWithImage), emptyList()).getOrThrow()
        assertEquals("tool_use", anthResp.finishReason)
        assertEquals("inspect_timeline_state", anthResp.toolCalls.single().name)
        assertTrue(recordedRequests.last().first.endsWith("/v1/messages"))
        assertTrue(recordedRequests.last().third.contains("ZmFrZWJhc2U2NA=="))

        val localhostProfile = AiProviderProfile(
            id = "p_local",
            label = "Ollama Local",
            providerType = AiProviderType.CUSTOM_OPENAI,
            baseUrl = "http://127.0.0.1:11434/v1",
            modelId = "qwen2.5-vl"
        )
        // Localhost works without an API key
        val oaiResp = client.chatTurn(localhostProfile, null, "Sys", listOf(msgWithImage), emptyList()).getOrThrow()
        assertEquals("inspect_asset_library", oaiResp.toolCalls.single().name)
        assertEquals("http://127.0.0.1:11434/v1/chat/completions", recordedRequests.last().first)
        val oaiJson = Json.parseToJsonElement(recordedRequests.last().third).jsonObject
        val userContentArr = oaiJson["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertTrue(userContentArr.any { it.jsonObject["type"]?.jsonPrimitive?.content == "image_url" })
    }

    @Test
    fun aiOrchestrator_directorDelegatesToSubAgentsAndMentionsResolve() = runBlocking {
        var project = GradenProject(
            name = "Talking Video",
            tracks = listOf(
                TimelineTrack("V1", "V1", TrackCategory.VIDEO, isAudio = false),
                TimelineTrack("T1", "T1", TrackCategory.TEXT, isAudio = false)
            ),
            clips = listOf(
                TimelineClip(
                    id = "main_cam",
                    assetId = "a1",
                    name = "A-Roll Speech",
                    uriString = "file://aroll.mp4",
                    type = MediaType.VIDEO,
                    trackId = "V1",
                    startTimeMs = 0L,
                    durationMs = 6000L,
                    sourceDurationMs = 6000L
                )
            ),
            assets = listOf(
                MediaAsset(id = "a1", name = "A-Roll Speech", uriString = "file://aroll.mp4", type = MediaType.VIDEO, durationMs = 6000L)
            )
        )

        val libraryEntries = listOf(
            DeviceLibraryEntry(
                id = "lib_whoosh",
                rootFolderId = "r1",
                folderPath = "SFX",
                displayName = "Clean_Whoosh.wav",
                uriString = "file://sfx/whoosh.wav",
                mediaType = MediaType.AUDIO,
                isDirectory = false
            )
        )

        assertEquals("A", AgentSkillsRegistry.activeAtQuery("Animate @A"))
        assertNull(AgentSkillsRegistry.activeAtQuery("Animate clip done "))
        val cands = AgentSkillsRegistry.buildMentionCandidates(project, libraryEntries, "whoosh")
        assertEquals(1, cands.size)
        assertEquals("library", cands.single().kind)

        val host = object : AiToolHost {
            override fun currentProject(): GradenProject = project
            override fun updateProject(transform: (GradenProject) -> GradenProject) {
                project = transform(project)
            }
            override fun linkedAssetFolders(): List<LinkedAssetFolder> = emptyList()
            override fun listLibraryMedia(): List<DeviceLibraryEntry> = libraryEntries
            override suspend fun captureScreenshotBase64(timeMs: Long): LlmImageAttachment =
                LlmImageAttachment("frame.jpg", "image/jpeg", "YWJj")
            override suspend fun transcribeClip(clipId: String): String =
                "Welcome[0ms] back[300ms] creators[700ms]"
            override suspend fun analyzeSilence(clipId: String, thresholdDb: Float, minSilenceMs: Long): TimelineEngine.CutSilenceAnalysis? = null
            override suspend fun importUriToAsset(uriString: String, forcedType: MediaType?): MediaAsset =
                MediaAsset(id = "imp1", name = "Clean_Whoosh.wav", uriString = uriString, type = forcedType ?: MediaType.AUDIO, durationMs = 900L)
        }

        val secretStore = InMemoryByokSecretStore().apply { setKey("p1", "sk-test-key-12345") }
        var turnIndex = 0
        val scriptedTransport = object : LlmHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?
            ): Pair<Int, String> {
                turnIndex++
                val reply = when (turnIndex) {
                    // Director turn 1: spawn motion_designer sub-agent
                    1 -> """
                        {
                          "choices": [{
                            "finish_reason": "tool_calls",
                            "message": {
                              "content": "",
                              "tool_calls": [{
                                "id": "d1",
                                "type": "function",
                                "function": {
                                  "name": "spawn_subagent",
                                  "arguments": "{\"role\":\"motion_designer\",\"task\":\"Create a frosted Iman Card callout with SPRING_POP at 500ms\",\"target_clip_id\":\"main_cam\"}"
                                }
                              }]
                            }
                          }]
                        }
                    """.trimIndent()
                    // Sub-agent turn 1: create motion card + set motion blur
                    2 -> """
                        {
                          "choices": [{
                            "finish_reason": "tool_calls",
                            "message": {
                              "content": "",
                              "tool_calls": [{
                                "id": "m1",
                                "type": "function",
                                "function": {
                                  "name": "create_motion_card",
                                  "arguments": "{\"title\":\"$10K/mo Playbook\",\"preset\":\"IMAN_CARD\",\"start_ms\":500,\"duration_ms\":2500,\"motion_behavior\":\"SPRING_POP\"}"
                                }
                              }]
                            }
                          }]
                        }
                    """.trimIndent()
                    // Sub-agent turn 2: finish sub-agent
                    3 -> """
                        {"choices":[{"finish_reason":"stop","message":{"content":"Placed IMAN_CARD with SPRING_POP at 500ms."}}]}
                    """.trimIndent()
                    // Director turn 2: finish overall edit
                    else -> """
                        {"choices":[{"finish_reason":"stop","message":{"content":"Edited talking video with motion card."}}]}
                    """.trimIndent()
                }
                return 200 to reply
            }
        }

        val orchestrator = AiEditorOrchestrator(ByokLlmClient(scriptedTransport), secretStore, host)
        val profile = AiProviderProfile(
            id = "p1",
            label = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o"
        )
        val result = orchestrator.runDirectorTurn(
            profile = profile,
            skill = AgentSkillId.IMAN_GADZHI,
            userPrompt = "Add an Iman card on @A-Roll_Speech",
            attachments = listOf(AgentAttachment(label = "frame", base64Data = "YWJj")),
            mentions = listOf(AgentMentionRef("@A-Roll_Speech", "clip", "main_cam", "A-Roll Speech"))
        )

        assertNull(result.error)
        assertTrue(result.toolTraces.any { it.toolName == "create_motion_card" && it.subAgentRole == "motion_designer" })
        val addedCard = project.clips.firstOrNull { it.textContent.contains("10K/mo Playbook") }
        assertNotNull(addedCard)
        assertEquals(CaptionStylePreset.IMAN_CARD, addedCard!!.textStylePreset)
        assertEquals(MotionBehaviorType.SPRING_POP, addedCard.proceduralMotion?.type)
        assertTrue(addedCard.motionBlurAmount > 0.1f)
    }

    @Test
    fun aiAgent_extractsAudioFromAttachedFileAndTranscribesDirectUri() = runBlocking {
        var project = GradenProject(
            name = "Voiceover Studio",
            tracks = listOf(
                TimelineTrack("V1", "V1", TrackCategory.VIDEO, false),
                TimelineTrack("A1", "A1", TrackCategory.AUDIO, true)
            )
        )
        var capturedRequestJson = ""
        var capturedExtractCall = false
        var capturedTranscribeUri: String? = null
        var capturedCreateCaptions = false

        val host = object : AiToolHost {
            override fun currentProject(): GradenProject = project
            override fun updateProject(transform: (GradenProject) -> GradenProject) {
                project = transform(project)
            }
            override fun linkedAssetFolders(): List<LinkedAssetFolder> = emptyList()
            override fun listLibraryMedia(): List<DeviceLibraryEntry> = emptyList()
            override suspend fun captureScreenshotBase64(timeMs: Long): LlmImageAttachment? = null
            override suspend fun transcribeClip(clipId: String): String = "Hello[0ms] world[400ms]"
            override suspend fun extractAudioFromMedia(
                clipId: String?,
                assetId: String?,
                uriString: String?,
                libraryEntryId: String?,
                startMs: Long?
            ): String {
                capturedExtractCall = true
                return "Extracted audio from '$uriString' into clipId=aud_99, track=A1"
            }
            override suspend fun transcribeMedia(
                clipId: String?,
                assetId: String?,
                uriString: String?,
                libraryEntryId: String?,
                createCaptions: Boolean,
                engine: String?,
                profileId: String?,
                model: String?,
                language: String?
            ): String {
                capturedTranscribeUri = uriString
                capturedCreateCaptions = createCaptions
                return "Transcribed clipId=aud_99 (2 words, placed 1 synced caption clip(s)): Hey[0ms] team[350ms]"
            }
            override suspend fun analyzeSilence(clipId: String, thresholdDb: Float, minSilenceMs: Long): TimelineEngine.CutSilenceAnalysis? = null
            override suspend fun importUriToAsset(uriString: String, forcedType: MediaType?): MediaAsset? = null
        }

        val secretStore = InMemoryByokSecretStore().apply { setKey("p2", "sk-test-key-67890") }
        var turn = 0
        val transport = object : LlmHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?
            ): Pair<Int, String> {
                turn++
                if (turn == 1) capturedRequestJson = jsonBody.orEmpty()
                val reply = when (turn) {
                    1 -> """
                        {
                          "choices": [{
                            "finish_reason": "tool_calls",
                            "message": {
                              "content": "",
                              "tool_calls": [{
                                "id": "ex1",
                                "type": "function",
                                "function": {
                                  "name": "extract_audio_from_media",
                                  "arguments": "{\"uri_string\":\"content://media/external/video/42\"}"
                                }
                              },{
                                "id": "tr1",
                                "type": "function",
                                "function": {
                                  "name": "extract_audio_transcript",
                                  "arguments": "{\"uri_string\":\"content://media/external/video/42\",\"create_captions\":true}"
                                }
                              }]
                            }
                          }]
                        }
                    """.trimIndent()
                    else -> """{"choices":[{"finish_reason":"stop","message":{"content":"Extracted audio and transcribed attached video."}}]}"""
                }
                return 200 to reply
            }
        }

        val orchestrator = AiEditorOrchestrator(ByokLlmClient(transport), secretStore, host)
        val profile = AiProviderProfile(
            id = "p2",
            label = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o"
        )
        val result = orchestrator.runDirectorTurn(
            profile = profile,
            skill = AgentSkillId.KINETIC_CAPTIONS,
            userPrompt = "Extract audio and transcribe this video",
            attachments = listOf(
                AgentAttachment(
                    label = "interview.mp4",
                    mimeType = "video/mp4",
                    uriString = "content://media/external/video/42"
                )
            ),
            mentions = emptyList()
        )

        assertNull(result.error)
        assertTrue("Attached video URI must be forwarded in LLM prompt", capturedRequestJson.contains("content://media/external/video/42"))
        assertTrue("extract_audio_from_media must invoke host extraction", capturedExtractCall)
        assertEquals("content://media/external/video/42", capturedTranscribeUri)
        assertTrue("create_captions flag should propagate", capturedCreateCaptions)
    }

    @Test
    fun audioFileExporter_encodesValidMono16kWavAndEnforcesSizeCap() {
        val samples = FloatArray(1600) { i -> kotlin.math.sin(i * 0.1f).toFloat() }
        val wav = com.example.engine.ai.AudioFileExporter.encodePcm16ToWav(samples, sampleRate = 16000)
        assertEquals(44 + 1600 * 2, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        // Verify size cap truncates cleanly at sample boundary
        val capped = com.example.engine.ai.AudioFileExporter.encodePcm16ToWav(samples, sampleRate = 16000, maxBytes = 244)
        assertEquals(244, capped.size)
    }

    @Test
    fun byokTranscription_resolvesUrlsValidatesSchemesAndParsesVerboseJsonWithFallback() = runBlocking {
        val openAi = AiProviderProfile(
            id = "oa",
            label = "OpenAI",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o"
        )
        val localCustom = AiProviderProfile(
            id = "loc",
            label = "Local Whisper",
            providerType = AiProviderType.CUSTOM_OPENAI,
            baseUrl = "http://127.0.0.1:8000",
            modelId = "whisper-large-v3-turbo",
            requiresApiKey = false
        )
        val customFull = AiProviderProfile(
            id = "cf",
            label = "Custom Full",
            providerType = AiProviderType.ANTHROPIC,
            baseUrl = "https://api.anthropic.com",
            transcriptionEndpoint = "https://api.groq.com/openai/v1/audio/transcriptions",
            transcriptionModelId = "whisper-large-v3-turbo"
        )
        val badScheme = AiProviderProfile(
            id = "bad",
            label = "Bad Scheme",
            providerType = AiProviderType.CUSTOM_OPENAI,
            baseUrl = "file:///etc/passwd",
            requiresApiKey = false
        )

        val capturedUrls = mutableListOf<String>()
        val capturedFields = mutableListOf<List<Pair<String, String>>>()
        var callCount = 0
        val transport = object : LlmHttpTransport {
            override suspend fun execute(
                method: String,
                url: String,
                headers: Map<String, String>,
                jsonBody: String?
            ): Pair<Int, String> = 200 to "{}"

            override suspend fun executeMultipart(
                url: String,
                headers: Map<String, String>,
                formFields: List<Pair<String, String>>,
                fileFieldName: String,
                fileName: String,
                fileMimeType: String,
                fileBytes: ByteArray
            ): Pair<Int, String> {
                callCount++
                capturedUrls += url
                capturedFields += formFields
                return when (callCount) {
                    // 1. OpenAI verbose_json with word timestamps
                    1 -> 200 to """
                        {
                          "text": "Hello creative studio",
                          "words": [
                            {"word": "Hello", "start": 0.0, "end": 0.4},
                            {"word": "creative", "start": 0.45, "end": 0.9},
                            {"word": "studio", "start": 0.95, "end": 1.4}
                          ]
                        }
                    """.trimIndent()
                    // 2. Local server rejects verbose_json -> triggers automatic fallback to json
                    2 -> 400 to """{"error":{"message":"Unsupported response_format: verbose_json"}}"""
                    // 3. Fallback json succeeds
                    else -> 200 to """{"text":"Fallback transcription ok"}"""
                }
            }
        }

        val client = ByokLlmClient(transport)
        assertEquals("https://api.openai.com/v1/audio/transcriptions", client.resolveTranscriptionUrl(openAi))
        assertEquals("http://127.0.0.1:8000/v1/audio/transcriptions", client.resolveTranscriptionUrl(localCustom))
        assertEquals("https://api.groq.com/openai/v1/audio/transcriptions", client.resolveTranscriptionUrl(customFull))
        assertTrue(runCatching { client.resolveTranscriptionUrl(badScheme) }.isFailure)

        val fakeWav = ByteArray(128) { 1 }
        val res1 = client.transcribeAudio(openAi, "sk-123", fakeWav, modelOverride = "whisper-1", language = "en").getOrThrow()
        assertEquals("Hello creative studio", res1.text)
        assertEquals(3, res1.words.size)
        assertTrue(capturedFields[0].contains("response_format" to "verbose_json"))
        assertTrue(capturedFields[0].contains("language" to "en"))

        val captions = client.buildCaptionClipsFromApiTranscription(
            result = res1,
            baseTimelineStartMs = 2000L,
            fallbackDurationMs = 2000L,
            targetTrackId = "T1",
            wordsPerClip = 2
        )
        assertEquals(2, captions.size)
        assertEquals(2000L, captions[0].startTimeMs)
        assertEquals("Hello creative", captions[0].textContent)
        assertEquals(2, captions[0].wordTimings.size)
        assertEquals(2950L, captions[1].startTimeMs)

        // Verify fallback retry when verbose_json is rejected
        val res2 = client.transcribeAudio(localCustom, null, fakeWav).getOrThrow()
        assertEquals("Fallback transcription ok", res2.text)
        assertEquals(3, callCount)
        assertTrue(capturedFields[2].contains("response_format" to "json"))
    }

    @Test
    fun byokOpenAiPayload_includesInputAudioOnlyWhenSupportsAudioEnabled() {
        val client = ByokLlmClient(object : LlmHttpTransport {
            override suspend fun execute(method: String, url: String, headers: Map<String, String>, jsonBody: String?) = 200 to "{}"
        })
        val audioProfile = AiProviderProfile(
            id = "a1",
            label = "Audio GPT",
            providerType = AiProviderType.OPENAI,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-4o-audio-preview",
            supportsAudio = true
        )
        val textOnlyProfile = audioProfile.copy(id = "t1", supportsAudio = false)
        val msg = com.example.engine.ai.LlmTurnMessage.User(
            text = "Analyze this voiceover",
            audios = listOf(com.example.engine.ai.LlmAudioAttachment("vo.wav", "wav", "UklGRg=="))
        )

        val audioPayload = client.buildOpenAiPayload(audioProfile, "sys", listOf(msg), emptyList()).toString()
        val textPayload = client.buildOpenAiPayload(textOnlyProfile, "sys", listOf(msg), emptyList()).toString()

        assertTrue(audioPayload.contains("\"type\":\"input_audio\""))
        assertTrue(audioPayload.contains("\"format\":\"wav\""))
        assertTrue(audioPayload.contains("UklGRg=="))
        assertTrue(!textPayload.contains("input_audio"))
    }

    @Test
    fun aiToolExecutor_routesTranscribeEngineArgsAndAttachesReadAudioClip() = runBlocking {
        var capturedEngine: String? = null
        var capturedModel: String? = null
        var capturedLanguage: String? = null
        val host = object : AiToolHost {
            override fun currentProject() = GradenProject(name = "Audio Routing")
            override fun updateProject(transform: (GradenProject) -> GradenProject) {}
            override fun linkedAssetFolders() = emptyList<LinkedAssetFolder>()
            override fun listLibraryMedia() = emptyList<DeviceLibraryEntry>()
            override suspend fun captureScreenshotBase64(timeMs: Long): LlmImageAttachment? = null
            override suspend fun transcribeClip(clipId: String) = "legacy"
            override suspend fun transcribeMedia(
                clipId: String?,
                assetId: String?,
                uriString: String?,
                libraryEntryId: String?,
                createCaptions: Boolean,
                engine: String?,
                profileId: String?,
                model: String?,
                language: String?
            ): String {
                capturedEngine = engine
                capturedModel = model
                capturedLanguage = language
                return "ok:$engine:$model"
            }
            override suspend fun readAudioClipAttachment(
                clipId: String?,
                assetId: String?,
                uriString: String?,
                startOffsetMs: Long,
                durationMs: Long
            ) = com.example.engine.ai.LlmAudioAttachment("clip.wav", "wav", "UklGRg==")
            override suspend fun analyzeSilence(clipId: String, thresholdDb: Float, minSilenceMs: Long): TimelineEngine.CutSilenceAnalysis? = null
            override suspend fun importUriToAsset(uriString: String, forcedType: MediaType?): MediaAsset? = null
        }
        val executor = com.example.engine.ai.AiToolExecutor(host)
        val txArgs = kotlinx.serialization.json.buildJsonObject {
            put("clip_id", kotlinx.serialization.json.JsonPrimitive("c1"))
            put("engine", kotlinx.serialization.json.JsonPrimitive("api"))
            put("model", kotlinx.serialization.json.JsonPrimitive("gpt-4o-transcribe"))
            put("language", kotlinx.serialization.json.JsonPrimitive("en"))
        }
        val txRes = executor.execute(com.example.engine.ai.LlmToolCall("1", "extract_audio_transcript", txArgs), 0)
        assertEquals("api", capturedEngine)
        assertEquals("gpt-4o-transcribe", capturedModel)
        assertEquals("en", capturedLanguage)
        assertTrue(txRes.content.contains("ok:api:gpt-4o-transcribe"))

        val readArgs = kotlinx.serialization.json.buildJsonObject {
            put("clip_id", kotlinx.serialization.json.JsonPrimitive("c1"))
            put("duration_ms", kotlinx.serialization.json.JsonPrimitive(15000))
        }
        val readRes = executor.execute(com.example.engine.ai.LlmToolCall("2", "read_audio_clip", readArgs), 0)
        assertEquals(1, readRes.audios.size)
        assertEquals("wav", readRes.audios[0].format)
        assertEquals("UklGRg==", readRes.audios[0].base64Data)
    }

    @Test
    fun shapeGradientAndTransparency_serializationAndInterpolation() {
        val json = Json { ignoreUnknownKeys = true }
        // Legacy shape JSON without fillMode/fillGradientEndHex/fillGradientAngleDeg
        val legacyJson = """{"type":"ROUNDED_RECT","fillColorHex":4294938880,"strokeColorHex":4294967295}"""
        val legacy = json.decodeFromString(com.example.model.ClipShapeSpec.serializer(), legacyJson)
        assertEquals(com.example.model.ShapeFillMode.SOLID, legacy.fillMode)
        assertEquals(0xFFEC4899L, legacy.fillGradientEndHex)
        assertEquals(135f, legacy.fillGradientAngleDeg, 0.01f)

        // Transparent fill & linear gradient keyframe interpolation
        val animated = com.example.model.ClipShapeSpec(
            type = com.example.model.ShapeType.ROUNDED_RECT,
            fillColorHex = 0x00000000L,
            strokeColorHex = 0x00000000L,
            fillMode = com.example.model.ShapeFillMode.LINEAR_GRADIENT,
            fillGradientEndHex = 0xFF0000FFL,
            fillGradientAngleDeg = 0f,
            keyframes = listOf(
                com.example.model.ShapeKeyframe(
                    timeOffsetMs = 0L,
                    fillColorHex = 0xFFFF0000L,
                    fillGradientEndHex = 0xFF0000FFL,
                    fillGradientAngleDeg = 0f,
                    fillMode = com.example.model.ShapeFillMode.LINEAR_GRADIENT
                ),
                com.example.model.ShapeKeyframe(
                    timeOffsetMs = 1000L,
                    fillColorHex = 0x00FF0000L,
                    fillGradientEndHex = 0xFF00FF00L,
                    fillGradientAngleDeg = 180f,
                    fillMode = com.example.model.ShapeFillMode.RADIAL_GRADIENT
                )
            )
        )
        val roundTripped = json.decodeFromString(
            com.example.model.ClipShapeSpec.serializer(),
            json.encodeToString(com.example.model.ClipShapeSpec.serializer(), animated)
        )
        assertEquals(com.example.model.ShapeFillMode.LINEAR_GRADIENT, roundTripped.fillMode)
        assertEquals(0x00000000L, roundTripped.strokeColorHex)

        val mid = com.example.engine.ShapeAndMaskEngine.evaluateShapeAt(roundTripped, 500L)
        assertEquals(90f, mid.fillGradientAngleDeg, 0.5f)
        val midFillAlpha = ((mid.fillColorHex ushr 24) and 0xFF).toInt()
        assertTrue("Expected partial alpha near 128, got $midFillAlpha", midFillAlpha in 120..136)
        assertEquals(com.example.model.ShapeFillMode.RADIAL_GRADIENT, mid.fillMode)
    }

    @Test
    fun dropShadowEffect_shaderCodeAndRenderMathPassForwarding() {
        assertFalse(EffectType.DROP_SHADOW.isAudioEffect)
        assertEquals(23, com.example.render.gl.ShaderLib.fxCode(EffectType.DROP_SHADOW))
        assertTrue(com.example.render.gl.ShaderLib.VISUAL_FX_FRAGMENT.contains("uniform float uAngleRad;"))
        assertTrue(com.example.render.gl.ShaderLib.VISUAL_FX_FRAGMENT.contains("if (uFxType == 23)"))

        val json = Json { ignoreUnknownKeys = true }
        val legacyFx = json.decodeFromString(
            com.example.model.ClipEffect.serializer(),
            """{"type":"DROP_SHADOW","intensity":0.7}"""
        )
        assertEquals(0xFF000000L, legacyFx.colorHex)
        assertEquals(135f, legacyFx.angleDeg, 0.01f)

        val shadowFx = com.example.model.ClipEffect(
            type = EffectType.DROP_SHADOW,
            enabled = true,
            intensity = 0.8f,
            secondaryParam = 0.5f,
            tertiaryParam = 0.4f,
            colorHex = 0xAA3B82F6L,
            angleDeg = 225f,
            rangeStartMs = 0L,
            rangeEndMs = 3000L
        )
        val shapeClip = TimelineClip(
            id = "s1",
            assetId = "shape_asset",
            name = "Gradient Shape",
            type = MediaType.SHAPE,
            trackId = "V1",
            startTimeMs = 0L,
            durationMs = 3000L,
            sourceDurationMs = 3000L,
            uriString = "",
            shapeSpec = com.example.model.ClipShapeSpec(
                fillMode = com.example.model.ShapeFillMode.SWEEP_GRADIENT
            ),
            effects = listOf(shadowFx)
        )
        val passes = RenderMath.fxAt(shapeClip, 500L)
        assertEquals(1, passes.size)
        val pass = passes.first()
        assertEquals(EffectType.DROP_SHADOW, pass.type)
        assertEquals(0xAA3B82F6L, pass.colorHex)
        assertEquals(225f, pass.angleDeg, 0.01f)
    }
}

