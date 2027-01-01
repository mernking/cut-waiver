package com.example.engine.ai

import com.example.engine.SrtParserAndFontEngine
import com.example.model.AiProviderProfile
import com.example.model.AiProviderType
import com.example.model.CaptionStylePreset
import com.example.model.CaptionWordTiming
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit

data class LlmImageAttachment(
    val label: String,
    val mimeType: String = "image/jpeg",
    val base64Data: String
)

data class LlmAudioAttachment(
    val label: String,
    val format: String = "wav",
    val base64Data: String
)

data class ApiTranscribedWord(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

data class ApiTranscribedSegment(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

data class ApiTranscriptionResult(
    val text: String,
    val words: List<ApiTranscribedWord> = emptyList(),
    val segments: List<ApiTranscribedSegment> = emptyList(),
    val modelUsed: String = ""
)

data class LlmToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject
)

data class LlmToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject
)

data class LlmToolResult(
    val toolCallId: String,
    val toolName: String,
    val content: String,
    val images: List<LlmImageAttachment> = emptyList(),
    val audios: List<LlmAudioAttachment> = emptyList()
)

sealed interface LlmTurnMessage {
    data class User(
        val text: String,
        val images: List<LlmImageAttachment> = emptyList(),
        val audios: List<LlmAudioAttachment> = emptyList()
    ) : LlmTurnMessage

    data class Assistant(
        val text: String,
        val toolCalls: List<LlmToolCall> = emptyList()
    ) : LlmTurnMessage

    data class ToolResults(
        val results: List<LlmToolResult>
    ) : LlmTurnMessage
}

data class LlmTurnResponse(
    val assistantText: String,
    val toolCalls: List<LlmToolCall>,
    val finishReason: String? = null
)

interface LlmHttpTransport {
    suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        jsonBody: String?
    ): Pair<Int, String>

    suspend fun executeMultipart(
        url: String,
        headers: Map<String, String>,
        formFields: List<Pair<String, String>>,
        fileFieldName: String,
        fileName: String,
        fileMimeType: String,
        fileBytes: ByteArray
    ): Pair<Int, String> = 501 to """{"error":{"message":"Multipart upload not supported by this transport."}}"""
}

class OkHttpLlmTransport : LlmHttpTransport {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .build()

    override suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        jsonBody: String?
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (method.equals("POST", ignoreCase = true)) {
            val body = (jsonBody ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType())
            builder.post(body)
        } else {
            builder.get()
        }
        client.newCall(builder.build()).execute().use { resp ->
            resp.code to (resp.body?.string().orEmpty())
        }
    }

    override suspend fun executeMultipart(
        url: String,
        headers: Map<String, String>,
        formFields: List<Pair<String, String>>,
        fileFieldName: String,
        fileName: String,
        fileMimeType: String,
        fileBytes: ByteArray
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val multipartBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
        formFields.forEach { (name, value) ->
            multipartBuilder.addFormDataPart(name, value)
        }
        multipartBuilder.addFormDataPart(
            fileFieldName,
            fileName,
            fileBytes.toRequestBody(fileMimeType.toMediaType())
        )
        val reqBuilder = Request.Builder().url(url).post(multipartBuilder.build())
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            resp.code to (resp.body?.string().orEmpty())
        }
    }
}

/**
 * Multi-provider BYOK REST client supporting Anthropic Messages API, OpenAI Chat Completions,
 * and Custom / Localhost OpenAI-compatible connectors (Ollama, LM Studio, vLLM, OpenRouter).
 */
class ByokLlmClient(
    private val transport: LlmHttpTransport = OkHttpLlmTransport()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun chatTurn(
        profile: AiProviderProfile,
        apiKey: String?,
        systemPrompt: String,
        messages: List<LlmTurnMessage>,
        tools: List<LlmToolDefinition>
    ): Result<LlmTurnResponse> = runCatching {
        if (profile.requiresApiKey && apiKey.isNullOrBlank()) {
            error("Missing API key for profile '${profile.label}'. Configure your key in Settings -> AI Connectors.")
        }
        val cleanBase = validateHttpEndpoint(profile.baseUrl)

        when (profile.providerType) {
            AiProviderType.ANTHROPIC -> {
                val url = if (cleanBase.endsWith("/v1")) "$cleanBase/messages" else "$cleanBase/v1/messages"
                val payload = buildAnthropicPayload(profile, systemPrompt, messages, tools)
                val headers = buildMap {
                    put("Content-Type", "application/json")
                    put("anthropic-version", "2023-06-01")
                    if (!apiKey.isNullOrBlank()) put("x-api-key", apiKey.trim())
                }
                val (code, rawBody) = transport.execute("POST", url, headers, payload.toString())
                if (code !in 200..299) {
                    error("Anthropic HTTP $code: ${extractApiError(rawBody)}")
                }
                parseAnthropicResponse(rawBody)
            }

            AiProviderType.OPENAI,
            AiProviderType.CUSTOM_OPENAI -> {
                val url = when {
                    cleanBase.endsWith("/chat/completions") -> cleanBase
                    cleanBase.endsWith("/v1") -> "$cleanBase/chat/completions"
                    else -> "$cleanBase/v1/chat/completions"
                }
                val payload = buildOpenAiPayload(profile, systemPrompt, messages, tools)
                val headers = buildMap {
                    put("Content-Type", "application/json")
                    if (!apiKey.isNullOrBlank()) put("Authorization", "Bearer ${apiKey.trim()}")
                }
                val (code, rawBody) = transport.execute("POST", url, headers, payload.toString())
                if (code !in 200..299) {
                    error("${profile.providerType.displayName} HTTP $code: ${extractApiError(rawBody)}")
                }
                parseOpenAiResponse(rawBody)
            }
        }
    }

    /**
     * Uploads audio bytes to an OpenAI-compatible `POST /v1/audio/transcriptions` endpoint
     * (supports OpenAI `whisper-1` / `gpt-4o-transcribe`, Groq Whisper, localhost Faster-Whisper / whisper.cpp).
     * Requests `verbose_json` with word timestamps first, gracefully falling back to `json` if rejected.
     */
    suspend fun transcribeAudio(
        profile: AiProviderProfile,
        apiKey: String?,
        audioBytes: ByteArray,
        fileName: String = "audio.wav",
        mimeType: String = "audio/wav",
        modelOverride: String? = null,
        language: String? = null
    ): Result<ApiTranscriptionResult> = runCatching {
        if (audioBytes.isEmpty()) error("Audio buffer is empty.")
        if (audioBytes.size > AudioFileExporter.MAX_TRANSCRIPTION_UPLOAD_BYTES) {
            error("Audio exceeds the ${AudioFileExporter.MAX_TRANSCRIPTION_UPLOAD_BYTES / (1024 * 1024)} MB upload cap.")
        }
        if (profile.providerType == AiProviderType.ANTHROPIC && profile.transcriptionEndpoint.isBlank()) {
            error("Anthropic does not provide a Whisper /audio/transcriptions endpoint. Select an OpenAI/Custom profile or set a custom Transcription Endpoint URL in Settings -> AI Models.")
        }
        if (profile.requiresApiKey && apiKey.isNullOrBlank()) {
            error("Missing API key for transcription profile '${profile.label}'. Configure it in Settings -> AI Models.")
        }
        val url = resolveTranscriptionUrl(profile)
        val effectiveModel = modelOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: profile.transcriptionModelId.trim().takeIf { it.isNotEmpty() }
            ?: "whisper-1"
        val headers = buildMap {
            if (!apiKey.isNullOrBlank()) put("Authorization", "Bearer ${apiKey.trim()}")
        }
        val verboseFields = buildList {
            add("model" to effectiveModel)
            add("response_format" to "verbose_json")
            add("timestamp_granularities[]" to "word")
            add("timestamp_granularities[]" to "segment")
            if (!language.isNullOrBlank()) add("language" to language.trim())
        }
        val (code, rawBody) = transport.executeMultipart(
            url = url,
            headers = headers,
            formFields = verboseFields,
            fileFieldName = "file",
            fileName = fileName,
            fileMimeType = mimeType,
            fileBytes = audioBytes
        )
        if (code in 200..299) {
            return@runCatching parseTranscriptionResponse(rawBody, effectiveModel)
        }
        val errText = extractApiError(rawBody)
        val shouldRetryBasicJson = code == 400 && (
            errText.contains("verbose_json", ignoreCase = true) ||
                errText.contains("timestamp_granularities", ignoreCase = true) ||
                errText.contains("response_format", ignoreCase = true)
            )
        if (shouldRetryBasicJson) {
            val basicFields = buildList {
                add("model" to effectiveModel)
                add("response_format" to "json")
                if (!language.isNullOrBlank()) add("language" to language.trim())
            }
            val (retryCode, retryBody) = transport.executeMultipart(
                url = url,
                headers = headers,
                formFields = basicFields,
                fileFieldName = "file",
                fileName = fileName,
                fileMimeType = mimeType,
                fileBytes = audioBytes
            )
            if (retryCode !in 200..299) {
                error("Transcription HTTP $retryCode: ${extractApiError(retryBody)}")
            }
            return@runCatching parseTranscriptionResponse(retryBody, effectiveModel)
        }
        error("Transcription HTTP $code: $errText")
    }

    /** Validates that a user-configured endpoint URL uses `http` or `https` and has a valid host. */
    fun validateHttpEndpoint(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) error("Provider endpoint URL cannot be empty.")
        if (trimmed.any { it.isWhitespace() || it.code < 0x20 }) {
            error("Endpoint URL contains invalid whitespace or control characters.")
        }
        val parsed = trimmed.toHttpUrlOrNull()
            ?: error("Invalid endpoint URL '$trimmed'. Expected http:// or https:// host URL.")
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            error("Unsupported URL scheme '${parsed.scheme}'. Only http:// and https:// are allowed.")
        }
        if (parsed.host.isBlank()) {
            error("Endpoint URL is missing a hostname.")
        }
        return trimmed
    }

    /** Resolves the `/audio/transcriptions` endpoint URL from profile override or base URL. */
    fun resolveTranscriptionUrl(profile: AiProviderProfile): String {
        val override = profile.transcriptionEndpoint.trim()
        if (override.isNotEmpty()) {
            return if (override.startsWith("http://", ignoreCase = true) ||
                override.startsWith("https://", ignoreCase = true)
            ) {
                validateHttpEndpoint(override)
            } else {
                val base = validateHttpEndpoint(profile.baseUrl)
                val normalizedPath = if (override.startsWith("/")) override else "/$override"
                validateHttpEndpoint(base + normalizedPath)
            }
        }
        val cleanBase = validateHttpEndpoint(profile.baseUrl)
        return when {
            cleanBase.endsWith("/audio/transcriptions") -> cleanBase
            cleanBase.endsWith("/chat/completions") -> cleanBase.removeSuffix("/chat/completions") + "/audio/transcriptions"
            cleanBase.endsWith("/v1") -> "$cleanBase/audio/transcriptions"
            else -> "$cleanBase/v1/audio/transcriptions"
        }
    }

    /** Parses OpenAI `verbose_json`, `json`, or plain text responses from `/audio/transcriptions`. */
    fun parseTranscriptionResponse(rawBody: String, modelUsed: String = ""): ApiTranscriptionResult {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ApiTranscriptionResult(text = "", modelUsed = modelUsed)
        if (!trimmed.startsWith("{")) {
            return ApiTranscriptionResult(text = trimmed, modelUsed = modelUsed)
        }
        val root = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
            ?: return ApiTranscriptionResult(text = trimmed, modelUsed = modelUsed)
        val text = root["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val words = root["words"]?.let { el ->
            (el as? JsonArray)?.mapNotNull { wEl ->
                val obj = wEl as? JsonObject ?: return@mapNotNull null
                val token = (obj["word"] ?: obj["text"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (token.isEmpty()) return@mapNotNull null
                val startSec = obj["start"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val endSec = obj["end"]?.jsonPrimitive?.doubleOrNull ?: (startSec + 0.12)
                val sMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                val eMs = (endSec * 1000.0).toLong().coerceAtLeast(sMs + 40L)
                ApiTranscribedWord(word = token, startMs = sMs, endMs = eMs)
            }.orEmpty()
        }.orEmpty()
        val segments = root["segments"]?.let { el ->
            (el as? JsonArray)?.mapNotNull { sEl ->
                val obj = sEl as? JsonObject ?: return@mapNotNull null
                val segText = obj["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (segText.isEmpty()) return@mapNotNull null
                val startSec = obj["start"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val endSec = obj["end"]?.jsonPrimitive?.doubleOrNull ?: (startSec + 0.5)
                val sMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                val eMs = (endSec * 1000.0).toLong().coerceAtLeast(sMs + 120L)
                ApiTranscribedSegment(text = segText, startMs = sMs, endMs = eMs)
            }.orEmpty()
        }.orEmpty()
        val fallbackText = text.ifBlank {
            when {
                segments.isNotEmpty() -> segments.joinToString(" ") { it.text }.trim()
                words.isNotEmpty() -> words.joinToString(" ") { it.word }.trim()
                else -> ""
            }
        }
        return ApiTranscriptionResult(
            text = fallbackText,
            words = words,
            segments = segments,
            modelUsed = modelUsed
        )
    }

    /**
     * Converts an [ApiTranscriptionResult] into timeline-aligned [TimelineClip] caption clips,
     * preserving exact word timestamps (`verbose_json`) or segment timestamps whenever available.
     */
    fun buildCaptionClipsFromApiTranscription(
        result: ApiTranscriptionResult,
        baseTimelineStartMs: Long,
        fallbackDurationMs: Long,
        targetTrackId: String,
        wordsPerClip: Int,
        preset: CaptionStylePreset = CaptionStylePreset.KARAOKE_POP
    ): List<TimelineClip> {
        val chunkSize = wordsPerClip.coerceIn(1, 12)
        if (result.words.isNotEmpty()) {
            return result.words.chunked(chunkSize).mapIndexed { idx, chunk ->
                val firstStart = (baseTimelineStartMs + chunk.first().startMs).coerceAtLeast(0L)
                val lastEnd = (baseTimelineStartMs + chunk.last().endMs).coerceAtLeast(firstStart + 220L)
                val clipDur = (lastEnd - firstStart).coerceAtLeast(220L)
                val chunkText = chunk.joinToString(" ") { it.word }
                val wordTimings = chunk.map { w ->
                    val relS = (w.startMs - chunk.first().startMs).coerceIn(0L, clipDur - 20L)
                    val relE = (w.endMs - chunk.first().startMs).coerceIn(relS + 20L, clipDur)
                    CaptionWordTiming(word = w.word, startMs = relS, endMs = relE)
                }
                TimelineClip(
                    id = UUID.randomUUID().toString(),
                    assetId = "cap-api-${idx + 1}",
                    name = chunkText.take(28),
                    uriString = "",
                    type = MediaType.CAPTION,
                    trackId = targetTrackId,
                    startTimeMs = firstStart,
                    durationMs = clipDur,
                    sourceDurationMs = clipDur,
                    textContent = chunkText,
                    textStylePreset = preset,
                    wordTimings = wordTimings
                )
            }
        }
        if (result.segments.isNotEmpty()) {
            val out = ArrayList<TimelineClip>()
            result.segments.forEach { seg ->
                if (seg.text.isBlank()) return@forEach
                val segStart = baseTimelineStartMs + seg.startMs
                val segDur = (seg.endMs - seg.startMs).coerceAtLeast(450L)
                out += SrtParserAndFontEngine.splitTranscriptIntoCaptionClips(
                    text = seg.text,
                    baseStartMs = segStart,
                    segDurationMs = segDur,
                    targetTrackId = targetTrackId,
                    wordsPerClip = chunkSize,
                    preset = preset,
                    assetIdPrefix = "cap-api",
                    startingIndex = out.size + 1
                )
            }
            return out
        }
        if (result.text.isBlank()) return emptyList()
        return SrtParserAndFontEngine.splitTranscriptIntoCaptionClips(
            text = result.text,
            baseStartMs = baseTimelineStartMs,
            segDurationMs = fallbackDurationMs.coerceAtLeast(450L),
            targetTrackId = targetTrackId,
            wordsPerClip = chunkSize,
            preset = preset,
            assetIdPrefix = "cap-api"
        )
    }

    suspend fun testConnection(profile: AiProviderProfile, apiKey: String?): Result<String> = runCatching {
        if (profile.requiresApiKey && apiKey.isNullOrBlank()) {
            error("Please enter an API key first.")
        }
        val cleanBase = validateHttpEndpoint(profile.baseUrl)
        when (profile.providerType) {
            AiProviderType.ANTHROPIC -> {
                val url = if (cleanBase.endsWith("/v1")) "$cleanBase/messages" else "$cleanBase/v1/messages"
                val ping = buildJsonObject {
                    put("model", profile.modelId.trim())
                    put("max_tokens", 16)
                    put("messages", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", "Reply with OK.")
                        })
                    })
                }.toString()
                val headers = buildMap {
                    put("Content-Type", "application/json")
                    put("anthropic-version", "2023-06-01")
                    if (!apiKey.isNullOrBlank()) put("x-api-key", apiKey.trim())
                }
                val (code, body) = transport.execute("POST", url, headers, ping)
                if (code !in 200..299) error("HTTP $code: ${extractApiError(body)}")
                "Connected to Anthropic (${profile.modelId})"
            }

            AiProviderType.OPENAI,
            AiProviderType.CUSTOM_OPENAI -> {
                val modelsUrl = when {
                    cleanBase.endsWith("/v1") -> "$cleanBase/models"
                    cleanBase.endsWith("/chat/completions") -> cleanBase.removeSuffix("/chat/completions") + "/models"
                    else -> "$cleanBase/v1/models"
                }
                val headers = buildMap {
                    if (!apiKey.isNullOrBlank()) put("Authorization", "Bearer ${apiKey.trim()}")
                }
                val (code, body) = transport.execute("GET", modelsUrl, headers, null)
                if (code in 200..299) {
                    val modelCount = runCatching {
                        json.parseToJsonElement(body).jsonObject["data"]?.jsonArray?.size
                    }.getOrNull()
                    if (modelCount != null) {
                        "Connected (${profile.modelId} · $modelCount models available)"
                    } else {
                        "Connected (${profile.modelId})"
                    }
                } else {
                    // Some OpenAI-compatible proxies don't implement /models; fall back to minimal completion ping.
                    val resp = chatTurn(
                        profile = profile.copy(maxTokens = 16),
                        apiKey = apiKey,
                        systemPrompt = "You are a connectivity test.",
                        messages = listOf(LlmTurnMessage.User("Reply with OK")),
                        tools = emptyList()
                    ).getOrThrow()
                    "Connected (${profile.modelId}): ${resp.assistantText.take(28).ifBlank { "OK" }}"
                }
            }
        }
    }

    fun buildOpenAiPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<LlmTurnMessage>,
        tools: List<LlmToolDefinition>
    ): JsonObject = buildJsonObject {
        put("model", profile.modelId.trim())
        put("temperature", profile.temperature.toDouble())
        put("max_tokens", profile.maxTokens.coerceIn(256, 16384))
        put("messages", buildJsonArray {
            add(buildJsonObject {
                put("role", "system")
                put("content", systemPrompt)
            })
            messages.forEach { msg ->
                when (msg) {
                    is LlmTurnMessage.User -> {
                        val includeImages = profile.supportsVision && msg.images.isNotEmpty()
                        val includeAudios = profile.supportsAudio && msg.audios.isNotEmpty()
                        if (!includeImages && !includeAudios) {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", msg.text)
                            })
                        } else {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", buildJsonArray {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.text)
                                    })
                                    if (includeImages) {
                                        msg.images.forEach { img ->
                                            add(buildJsonObject {
                                                put("type", "image_url")
                                                put("image_url", buildJsonObject {
                                                    put("url", "data:${img.mimeType};base64,${img.base64Data}")
                                                })
                                            })
                                        }
                                    }
                                    if (includeAudios) {
                                        msg.audios.forEach { aud ->
                                            add(buildJsonObject {
                                                put("type", "input_audio")
                                                put("input_audio", buildJsonObject {
                                                    put("data", aud.base64Data)
                                                    put("format", aud.format.lowercase())
                                                })
                                            })
                                        }
                                    }
                                })
                            })
                        }
                    }

                    is LlmTurnMessage.Assistant -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            if (msg.text.isNotEmpty() || msg.toolCalls.isEmpty()) {
                                put("content", msg.text)
                            } else {
                                put("content", JsonPrimitive(""))
                            }
                            if (msg.toolCalls.isNotEmpty()) {
                                put("tool_calls", buildJsonArray {
                                    msg.toolCalls.forEach { tc ->
                                        add(buildJsonObject {
                                            put("id", tc.id)
                                            put("type", "function")
                                            put("function", buildJsonObject {
                                                put("name", tc.name)
                                                put("arguments", tc.arguments.toString())
                                            })
                                        })
                                    }
                                })
                            }
                        })
                    }

                    is LlmTurnMessage.ToolResults -> {
                        val attachedImages = ArrayList<LlmImageAttachment>()
                        val attachedAudios = ArrayList<LlmAudioAttachment>()
                        msg.results.forEach { res ->
                            add(buildJsonObject {
                                put("role", "tool")
                                put("tool_call_id", res.toolCallId)
                                put("content", res.content)
                            })
                            if (profile.supportsVision && res.images.isNotEmpty()) {
                                attachedImages.addAll(res.images)
                            }
                            if (profile.supportsAudio && res.audios.isNotEmpty()) {
                                attachedAudios.addAll(res.audios)
                            }
                        }
                        if (attachedImages.isNotEmpty() || attachedAudios.isNotEmpty()) {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", buildJsonArray {
                                    val labelParts = buildList {
                                        if (attachedImages.isNotEmpty()) add("frame screenshot(s)")
                                        if (attachedAudios.isNotEmpty()) add("audio clip(s)")
                                    }.joinToString(" and ")
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", "Captured $labelParts from the tool call above:")
                                    })
                                    attachedImages.forEach { img ->
                                        add(buildJsonObject {
                                            put("type", "image_url")
                                            put("image_url", buildJsonObject {
                                                put("url", "data:${img.mimeType};base64,${img.base64Data}")
                                            })
                                        })
                                    }
                                    attachedAudios.forEach { aud ->
                                        add(buildJsonObject {
                                            put("type", "input_audio")
                                            put("input_audio", buildJsonObject {
                                                put("data", aud.base64Data)
                                                put("format", aud.format.lowercase())
                                            })
                                        })
                                    }
                                })
                            })
                        }
                    }
                }
            }
        })
        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                tools.forEach { tool ->
                    add(buildJsonObject {
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parametersSchema)
                        })
                    })
                }
            })
            put("tool_choice", "auto")
        }
    }

    fun parseOpenAiResponse(rawJson: String): LlmTurnResponse {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: error("OpenAI response missing 'choices'")
        val msg = choice["message"]?.jsonObject ?: error("OpenAI response missing 'message'")
        val finishReason = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
        val text = msg["content"]?.let { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull.orEmpty()
                is JsonArray -> el.mapNotNull { part ->
                    part.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                }.joinToString("\n")
                else -> ""
            }
        }.orEmpty()

        val calls = msg["tool_calls"]?.jsonArray?.mapIndexed { idx, el ->
            val obj = el.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "call_$idx"
            val fn = obj["function"]?.jsonObject ?: JsonObject(emptyMap())
            val name = fn["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val argsStr = fn["arguments"]?.jsonPrimitive?.contentOrNull ?: "{}"
            val parsedArgs = runCatching { json.parseToJsonElement(argsStr).jsonObject }
                .getOrDefault(JsonObject(emptyMap()))
            LlmToolCall(id = id, name = name, arguments = parsedArgs)
        }.orEmpty()

        return LlmTurnResponse(assistantText = text, toolCalls = calls, finishReason = finishReason)
    }

    fun buildAnthropicPayload(
        profile: AiProviderProfile,
        systemPrompt: String,
        messages: List<LlmTurnMessage>,
        tools: List<LlmToolDefinition>
    ): JsonObject = buildJsonObject {
        put("model", profile.modelId.trim())
        put("max_tokens", profile.maxTokens.coerceIn(256, 16384))
        put("temperature", profile.temperature.toDouble())
        put("system", systemPrompt)
        put("messages", buildJsonArray {
            messages.forEach { msg ->
                when (msg) {
                    is LlmTurnMessage.User -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                msg.images.takeIf { profile.supportsVision }?.forEach { img ->
                                    add(buildJsonObject {
                                        put("type", "image")
                                        put("source", buildJsonObject {
                                            put("type", "base64")
                                            put("media_type", img.mimeType)
                                            put("data", img.base64Data)
                                        })
                                    })
                                }
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", msg.text)
                                })
                            })
                        })
                    }

                    is LlmTurnMessage.Assistant -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            put("content", buildJsonArray {
                                if (msg.text.isNotBlank()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", msg.text)
                                    })
                                }
                                msg.toolCalls.forEach { tc ->
                                    add(buildJsonObject {
                                        put("type", "tool_use")
                                        put("id", tc.id)
                                        put("name", tc.name)
                                        put("input", tc.arguments)
                                    })
                                }
                            })
                        })
                    }

                    is LlmTurnMessage.ToolResults -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                msg.results.forEach { res ->
                                    add(buildJsonObject {
                                        put("type", "tool_result")
                                        put("tool_use_id", res.toolCallId)
                                        if (res.images.isEmpty() || !profile.supportsVision) {
                                            put("content", res.content)
                                        } else {
                                            put("content", buildJsonArray {
                                                add(buildJsonObject {
                                                    put("type", "text")
                                                    put("text", res.content)
                                                })
                                                res.images.forEach { img ->
                                                    add(buildJsonObject {
                                                        put("type", "image")
                                                        put("source", buildJsonObject {
                                                            put("type", "base64")
                                                            put("media_type", img.mimeType)
                                                            put("data", img.base64Data)
                                                        })
                                                    })
                                                }
                                            })
                                        }
                                    })
                                }
                            })
                        })
                    }
                }
            }
        })
        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                tools.forEach { tool ->
                    add(buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("input_schema", tool.parametersSchema)
                    })
                }
            })
        }
    }

    fun parseAnthropicResponse(rawJson: String): LlmTurnResponse {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val stopReason = root["stop_reason"]?.jsonPrimitive?.contentOrNull
        val blocks = root["content"]?.jsonArray ?: JsonArray(emptyList())
        val texts = ArrayList<String>()
        val calls = ArrayList<LlmToolCall>()
        blocks.forEachIndexed { idx, blockEl ->
            val obj = blockEl.jsonObject
            when (obj["type"]?.jsonPrimitive?.contentOrNull) {
                "text" -> obj["text"]?.jsonPrimitive?.contentOrNull?.let { texts += it }
                "tool_use" -> {
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "toolu_$idx"
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val input = obj["input"] as? JsonObject ?: JsonObject(emptyMap())
                    calls += LlmToolCall(id = id, name = name, arguments = input)
                }
            }
        }
        return LlmTurnResponse(
            assistantText = texts.joinToString("\n").trim(),
            toolCalls = calls,
            finishReason = stopReason
        )
    }

    private fun extractApiError(rawBody: String): String {
        if (rawBody.isBlank()) return "Empty error body"
        return runCatching {
            val obj = json.parseToJsonElement(rawBody).jsonObject
            val errObj = obj["error"]
            when (errObj) {
                is JsonObject -> errObj["message"]?.jsonPrimitive?.contentOrNull ?: rawBody.take(240)
                is JsonPrimitive -> errObj.contentOrNull ?: rawBody.take(240)
                else -> obj["message"]?.jsonPrimitive?.contentOrNull ?: rawBody.take(240)
            }
        }.getOrDefault(rawBody.take(240))
    }
}
