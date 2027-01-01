package com.example.engine.ai

import com.example.model.AgentAttachment
import com.example.model.AgentMentionRef
import com.example.model.AgentSkillId
import com.example.model.AgentToolTrace
import com.example.model.AiProviderProfile

data class AgentRunResult(
    val assistantMessage: String,
    val toolTraces: List<AgentToolTrace>,
    val error: String? = null
)

/**
 * Coordinates multi-step tool-calling loops between the user, the selected BYOK AI Director,
 * and internal specialty Sub-Agents (`script_cutter`, `motion_designer`, `sound_mixer`).
 */
class AiEditorOrchestrator(
    private val llmClient: ByokLlmClient,
    private val secretStore: ByokSecretStore,
    private val toolHost: AiToolHost
) {
    companion object {
        private const val MAX_DIRECTOR_ROUNDS = 12
        private const val MAX_SUBAGENT_ROUNDS = 6
    }

    suspend fun runDirectorTurn(
        profile: AiProviderProfile,
        skill: AgentSkillId?,
        userPrompt: String,
        attachments: List<AgentAttachment>,
        mentions: List<AgentMentionRef>,
        onProgress: (String) -> Unit = {}
    ): AgentRunResult {
        val traces = ArrayList<AgentToolTrace>()
        val apiKey = secretStore.getKey(profile.id)

        lateinit var executor: AiToolExecutor
        executor = AiToolExecutor(
            host = toolHost,
            spawnSubAgentHandler = { role, task, targetClipId ->
                onProgress("Running sub-agent: ${role.displayName}…")
                val subOut = runSubAgentLoop(
                    executor = executor,
                    profile = profile,
                    apiKey = apiKey,
                    role = role,
                    task = task,
                    targetClipId = targetClipId,
                    onProgress = onProgress
                )
                traces += subOut.traces
                subOut
            }
        )

        val systemPrompt = AgentSkillsRegistry.buildDirectorSystemPrompt(
            skill = skill,
            supportsVision = profile.supportsVision,
            supportsAudio = profile.supportsAudio
        )
        val enrichedPrompt = buildUserPromptWithContext(userPrompt, attachments, mentions)
        val userImages = attachments.mapNotNull { att ->
            val b64 = att.base64Data ?: return@mapNotNull null
            if (!att.mimeType.startsWith("image/", ignoreCase = true)) return@mapNotNull null
            LlmImageAttachment(label = att.label, mimeType = att.mimeType, base64Data = b64)
        }
        val userAudios = if (profile.supportsAudio) {
            attachments.mapNotNull { att ->
                val b64 = att.base64Data ?: return@mapNotNull null
                if (!att.mimeType.startsWith("audio/", ignoreCase = true)) return@mapNotNull null
                val fmt = when {
                    att.mimeType.contains("mpeg", ignoreCase = true) || att.mimeType.contains("mp3", ignoreCase = true) -> "mp3"
                    else -> "wav"
                }
                LlmAudioAttachment(label = att.label, format = fmt, base64Data = b64)
            }
        } else emptyList()

        val conversation = ArrayList<LlmTurnMessage>()
        conversation += LlmTurnMessage.User(text = enrichedPrompt, images = userImages, audios = userAudios)
        val tools = executor.allToolDefinitions(includeSubAgentSpawner = true)

        var finalReply = ""
        for (round in 1..MAX_DIRECTOR_ROUNDS) {
            onProgress(if (round == 1) "Thinking with ${profile.label}…" else "Applying edits (step $round)…")
            val resp = llmClient.chatTurn(
                profile = profile,
                apiKey = apiKey,
                systemPrompt = systemPrompt,
                messages = conversation,
                tools = tools
            ).getOrElse { err ->
                return AgentRunResult(
                    assistantMessage = err.message ?: "AI request failed.",
                    toolTraces = traces,
                    error = err.message ?: "AI request failed."
                )
            }

            if (resp.toolCalls.isEmpty()) {
                finalReply = resp.assistantText.ifBlank {
                    "Finished applying ${traces.size} editing action${if (traces.size == 1) "" else "s"}."
                }
                break
            }

            conversation += LlmTurnMessage.Assistant(resp.assistantText, resp.toolCalls)
            val toolResults = ArrayList<LlmToolResult>(resp.toolCalls.size)
            for (tc in resp.toolCalls) {
                onProgress("Tool: ${tc.name}…")
                val res = executor.execute(tc, subAgentDepth = 0)
                toolResults += res
                if (tc.name != "spawn_subagent") {
                    traces += AgentToolTrace(
                        toolName = tc.name,
                        argsSummary = tc.arguments.toString().take(120),
                        resultSummary = res.content.take(180),
                        success = !res.content.startsWith("Tool '") && !res.content.startsWith("Unknown tool")
                    )
                }
            }
            conversation += LlmTurnMessage.ToolResults(toolResults)
            if (round == MAX_DIRECTOR_ROUNDS) {
                finalReply = resp.assistantText.ifBlank {
                    "Completed ${traces.size} editing steps across the timeline."
                }
            }
        }

        return AgentRunResult(
            assistantMessage = finalReply,
            toolTraces = traces
        )
    }

    private suspend fun runSubAgentLoop(
        executor: AiToolExecutor,
        profile: AiProviderProfile,
        apiKey: String?,
        role: SubAgentRole,
        task: String,
        targetClipId: String?,
        onProgress: (String) -> Unit
    ): SubAgentExecutionOutput {
        val subTraces = ArrayList<AgentToolTrace>()
        val subTools = executor.allToolDefinitions(includeSubAgentSpawner = false)
        val initialText = buildString {
            append(task)
            if (!targetClipId.isNullOrBlank()) append("\nTarget clip ID: $targetClipId")
        }
        val messages = ArrayList<LlmTurnMessage>()
        messages += LlmTurnMessage.User(initialText)

        var summary = ""
        for (round in 1..MAX_SUBAGENT_ROUNDS) {
            val resp = llmClient.chatTurn(
                profile = profile,
                apiKey = apiKey,
                systemPrompt = role.focusPrompt,
                messages = messages,
                tools = subTools
            ).getOrElse { err ->
                return SubAgentExecutionOutput(
                    summary = "Sub-agent ${role.displayName} stopped: ${err.message}",
                    traces = subTraces
                )
            }
            if (resp.toolCalls.isEmpty()) {
                summary = resp.assistantText.ifBlank { "${role.displayName} completed ${subTraces.size} edits." }
                break
            }
            messages += LlmTurnMessage.Assistant(resp.assistantText, resp.toolCalls)
            val results = ArrayList<LlmToolResult>(resp.toolCalls.size)
            for (tc in resp.toolCalls) {
                onProgress("${role.displayName}: ${tc.name}…")
                val res = executor.execute(tc, subAgentDepth = 1)
                results += res
                subTraces += AgentToolTrace(
                    toolName = tc.name,
                    argsSummary = tc.arguments.toString().take(120),
                    resultSummary = res.content.take(180),
                    success = !res.content.startsWith("Tool '"),
                    subAgentRole = role.id
                )
            }
            messages += LlmTurnMessage.ToolResults(results)
            if (round == MAX_SUBAGENT_ROUNDS) {
                summary = resp.assistantText.ifBlank { "${role.displayName} executed ${subTraces.size} tools." }
            }
        }
        return SubAgentExecutionOutput(summary = summary, traces = subTraces)
    }

    private fun buildUserPromptWithContext(
        rawPrompt: String,
        attachments: List<AgentAttachment>,
        mentions: List<AgentMentionRef>
    ): String {
        if (attachments.isEmpty() && mentions.isEmpty()) return rawPrompt
        return buildString {
            appendLine(rawPrompt.trim())
            if (attachments.isNotEmpty()) {
                appendLine()
                appendLine("Attached files:")
                attachments.forEach { att ->
                    appendLine("- label='${att.label}', mimeType=${att.mimeType}, uri=${att.uriString ?: "inline-image"}")
                }
            }
            if (mentions.isNotEmpty()) {
                appendLine()
                appendLine("Referenced `@` items:")
                mentions.distinctBy { "${it.kind}:${it.targetId}" }.forEach { m ->
                    appendLine("- ${m.token} (${m.kind}): id=${m.targetId}, name='${m.displayName}', uri=${m.uriString ?: "none"}, info=${m.extraInfo}")
                }
            }
        }
    }
}
