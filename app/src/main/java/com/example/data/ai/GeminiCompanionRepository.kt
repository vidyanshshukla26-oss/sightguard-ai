package com.example.data.ai

import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.domain.model.CompanionMode
import com.google.firebase.Firebase
import com.google.firebase.ai.Chat
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LatLng
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.ToolConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.retrievalConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class MapsAttributionSource(
    val title: String,
    val uri: String?,
    val placeId: String?
)

data class CompanionStreamEvent(
    val partialText: String,
    val isComplete: Boolean,
    val mapsSources: List<MapsAttributionSource> = emptyList()
)

/**
 * Hybrid Gemini AI & Google Maps Grounding repository backed by Firebase AI Logic (`Firebase.ai`).
 * Strictly user-triggered; never uploads continuous camera video streams.
 */
@OptIn(PublicPreviewAPI::class)
class GeminiCompanionRepository {

    private val systemPrompt = content {
        text(
            """
            You are SightGuard AI's calm, concise assistive navigation companion for blind and low-vision users.
            Rules:
            - Prioritize immediate physical safety: hazards, stairs, curbs, vehicles, doors, and clear walking paths.
            - Use clock-face or left/center/right spatial directions.
            - Keep answers clear, direct, and easy to understand when read aloud.
            - Never guarantee a path is completely safe or tell the user to discard their white cane or guide dog.
            """.trimIndent()
        )
    }

    private val fastModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.1-flash-lite",
            systemInstruction = systemPrompt
        )
    }

    private val standardModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = systemPrompt
        )
    }

    private val visionModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-4-argon",
            systemInstruction = systemPrompt
        )
    }

    private val deepThinkModel by lazy {
        val config = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = ThinkingLevel.HIGH
            }
            // Do not set maxOutputTokens when ThinkingLevel.HIGH is enabled
        }
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = config,
            systemInstruction = systemPrompt
        )
    }

    private val ttsModel by lazy {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.AUDIO)
            speechConfig = SpeechConfig(
                voice = Voice("Kore"),
                languageCode = "en-US"
            )
        }
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = "gemini-3.1-flash-tts-preview",
            generationConfig = config
        )
    }

    private var activeStandardChat: Chat? = null
    private var activeFastChat: Chat? = null

    fun resetConversations() {
        activeStandardChat = null
        activeFastChat = null
    }

    fun sendChatStream(
        userMessage: String,
        mode: CompanionMode,
        attachedImage: Bitmap?,
        coordinates: Coordinates?,
        localObstacleContext: String
    ): Flow<CompanionStreamEvent> = flow {
        val enrichedPrompt = buildString {
            if (localObstacleContext.isNotBlank()) {
                append("[On-device sensor context: ").append(localObstacleContext).append("]\n")
            }
            append(userMessage)
        }

        try {
            withTimeout(60_000L) {
                when {
                    attachedImage != null -> {
                        val safeBitmap = downscaleUnderLimit(attachedImage)
                        val inputContent = content {
                            image(safeBitmap)
                            text(enrichedPrompt)
                        }
                        val accumulated = StringBuilder()
                        visionModel.generateContentStream(inputContent).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                emit(CompanionStreamEvent(accumulated.toString(), isComplete = false))
                            }
                        }
                        val finalStr = accumulated.toString().ifBlank {
                            throw IllegalStateException("Gemini returned an empty scene analysis.")
                        }
                        emit(CompanionStreamEvent(finalStr, isComplete = true))
                    }

                    mode == CompanionMode.MAPS_GROUNDING -> {
                        val rConfig = coordinates?.let {
                            retrievalConfig {
                                latLng = LatLng(latitude = it.latitude, longitude = it.longitude)
                                languageCode = "en-US"
                            }
                        }
                        val toolConfig = rConfig?.let { ToolConfig(retrievalConfig = it) }
                        val mapsModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                            modelName = "gemini-3.8-flash",
                            toolConfig = toolConfig,
                            tools = listOf(Tool.googleMaps()),
                            systemInstruction = systemPrompt
                        )
                        val response = mapsModel.generateContent(enrichedPrompt)
                        val text = response.text?.takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException("Maps-grounded response was empty.")
                        val sources = response.candidates.firstOrNull()
                            ?.groundingMetadata
                            ?.groundingChunks
                            .orEmpty()
                            .mapNotNull { chunk ->
                                chunk.maps?.let { maps ->
                                    MapsAttributionSource(
                                        title = maps.title ?: "Google Maps Place",
                                        uri = maps.uri,
                                        placeId = maps.placeId
                                    )
                                }
                            }
                        emit(
                            CompanionStreamEvent(
                                partialText = text,
                                isComplete = true,
                                mapsSources = sources
                            )
                        )
                    }

                    mode == CompanionMode.DEEP_THINK -> {
                        val accumulated = StringBuilder()
                        deepThinkModel.generateContentStream(enrichedPrompt).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                emit(CompanionStreamEvent(accumulated.toString(), isComplete = false))
                            }
                        }
                        val finalStr = accumulated.toString().ifBlank {
                            throw IllegalStateException("Deep reasoning returned an empty response.")
                        }
                        emit(CompanionStreamEvent(finalStr, isComplete = true))
                    }

                    mode == CompanionMode.FAST -> {
                        val chat = activeFastChat ?: fastModel.startChat().also { activeFastChat = it }
                        val accumulated = StringBuilder()
                        chat.sendMessageStream(enrichedPrompt).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                emit(CompanionStreamEvent(accumulated.toString(), isComplete = false))
                            }
                        }
                        val finalStr = accumulated.toString().ifBlank {
                            throw IllegalStateException("Fast chat returned an empty response.")
                        }
                        emit(CompanionStreamEvent(finalStr, isComplete = true))
                    }

                    else -> {
                        val chat = activeStandardChat ?: standardModel.startChat().also { activeStandardChat = it }
                        val accumulated = StringBuilder()
                        chat.sendMessageStream(enrichedPrompt).collect { chunk ->
                            val delta = chunk.text.orEmpty()
                            if (delta.isNotEmpty()) {
                                accumulated.append(delta)
                                emit(CompanionStreamEvent(accumulated.toString(), isComplete = false))
                            }
                        }
                        val finalStr = accumulated.toString().ifBlank {
                            throw IllegalStateException("Assistant returned an empty response.")
                        }
                        emit(CompanionStreamEvent(finalStr, isComplete = true))
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini request timed out", e)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini companion request failed", e)
            throw e
        }
    }

    /**
     * Generates natural speech via Gemini TTS (`gemini-3.1-flash-tts-preview`)
     * and plays the 24kHz 16-bit mono PCM bytes through [AudioTrack].
     */
    suspend fun speakWithGeminiTts(text: String): Boolean = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext false
        return@withContext try {
            val response = withTimeout(45_000L) {
                ttsModel.generateContent("Read clearly for navigation assistance: $text")
            }
            val part = response.candidates.firstOrNull()?.content?.parts?.firstOrNull()
            if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                playPcm24kMono(part.inlineData)
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini TTS failed, caller may fallback to local Android TTS", e)
            false
        }
    }

    private fun playPcm24kMono(pcmBytes: ByteArray) {
        val sampleRate = 24000
        val minBufSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcmBytes.size)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBufSize)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        try {
            track.write(pcmBytes, 0, pcmBytes.size)
            track.play()
            val durationMs = (pcmBytes.size.toLong() * 1000L) / (sampleRate * 2L)
            Thread.sleep((durationMs + 150L).coerceAtMost(20_000L))
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun downscaleUnderLimit(bitmap: Bitmap): Bitmap {
        val maxDim = maxOf(bitmap.width, bitmap.height)
        if (maxDim <= 1024) return bitmap
        val scale = 1024f / maxDim.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    companion object {
        private const val TAG = "GeminiCompanionRepo"
    }
}
