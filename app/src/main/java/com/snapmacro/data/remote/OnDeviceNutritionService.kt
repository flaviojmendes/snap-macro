package com.snapmacro.data.remote

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.snapmacro.domain.model.MealSlot
import com.snapmacro.domain.model.NutritionAnalysis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

enum class OnDeviceAvailability {
    AVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    UNAVAILABLE,
}

data class OnDeviceDownloadState(
    val availability: OnDeviceAvailability,
    val progressFraction: Float? = null,
    val message: String,
    val isError: Boolean = false,
)

interface OnDeviceNanoBackend {
    suspend fun checkStatus(): OnDeviceAvailability
    fun download(): Flow<OnDeviceDownloadState>
    suspend fun generateMealJson(
        jpegBytes: ByteArray?,
        systemPrompt: String,
        userPrompt: String,
    ): String
}

class MlKitGeminiNanoBackend : OnDeviceNanoBackend {

    private fun getModel(): GenerativeModel = Generation.getClient()

    override suspend fun checkStatus(): OnDeviceAvailability = withContext(Dispatchers.IO) {
        runCatching {
            when (getModel().checkStatus()) {
                FeatureStatus.AVAILABLE -> OnDeviceAvailability.AVAILABLE
                FeatureStatus.DOWNLOADABLE -> OnDeviceAvailability.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> OnDeviceAvailability.DOWNLOADING
                else -> OnDeviceAvailability.UNAVAILABLE
            }
        }.getOrDefault(OnDeviceAvailability.UNAVAILABLE)
    }

    override fun download(): Flow<OnDeviceDownloadState> = flow {
        val model = runCatching { getModel() }.getOrElse { ex ->
            emit(
                OnDeviceDownloadState(
                    availability = OnDeviceAvailability.UNAVAILABLE,
                    message = ex.message ?: "Android AICore is unavailable on this device.",
                    isError = true,
                )
            )
            return@flow
        }

        var totalBytes = 0L
        try {
            model.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        totalBytes = status.bytesToDownload
                        val mb = if (totalBytes > 0L) " (${totalBytes / (1024 * 1024)} MB)" else ""
                        emit(
                            OnDeviceDownloadState(
                                availability = OnDeviceAvailability.DOWNLOADING,
                                progressFraction = 0f,
                                message = "Downloading Gemini Nano via AICore$mb...",
                            )
                        )
                    }
                    is DownloadStatus.DownloadProgress -> {
                        val downloaded = status.totalBytesDownloaded
                        val fraction = if (totalBytes > 0L) {
                            (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            null
                        }
                        val pctText = fraction?.let { " ${(it * 100).toInt()}%" }.orEmpty()
                        emit(
                            OnDeviceDownloadState(
                                availability = OnDeviceAvailability.DOWNLOADING,
                                progressFraction = fraction,
                                message = "Downloading Gemini Nano$pctText...",
                            )
                        )
                    }
                    DownloadStatus.DownloadCompleted -> {
                        emit(
                            OnDeviceDownloadState(
                                availability = OnDeviceAvailability.AVAILABLE,
                                progressFraction = 1f,
                                message = "Gemini Nano downloaded and ready on this phone!",
                            )
                        )
                    }
                    is DownloadStatus.DownloadFailed -> {
                        emit(
                            OnDeviceDownloadState(
                                availability = OnDeviceAvailability.DOWNLOADABLE,
                                message = status.e.message ?: "Gemini Nano download failed.",
                                isError = true,
                            )
                        )
                    }
                }
            }
        } catch (ex: Exception) {
            emit(
                OnDeviceDownloadState(
                    availability = OnDeviceAvailability.UNAVAILABLE,
                    message = ex.message ?: "Failed to download Gemini Nano.",
                    isError = true,
                )
            )
        }
    }

    override suspend fun generateMealJson(
        jpegBytes: ByteArray?,
        systemPrompt: String,
        userPrompt: String,
    ): String = withContext(Dispatchers.IO) {
        val model = getModel()
        val combinedText = TextPart("$systemPrompt\n\n$userPrompt")
        val builder = if (jpegBytes != null && jpegBytes.isNotEmpty()) {
            GenerateContentRequest.Builder(ImagePart(jpegBytes), combinedText)
        } else {
            GenerateContentRequest.Builder(combinedText)
        }
        val request = builder.apply {
            temperature = 0.2f
            maxOutputTokens = MAX_OUTPUT_TOKENS
            candidateCount = 1
        }.build()

        val response = model.generateContent(request)
        response.candidates.firstOrNull()?.text.orEmpty()
    }

    companion object {
        internal const val MAX_OUTPUT_TOKENS = 256
    }
}

class OnDeviceNutritionService(
    private val backend: OnDeviceNanoBackend = MlKitGeminiNanoBackend(),
    private val json: Json = OpenAiNutritionService.defaultJson,
) {

    suspend fun checkAvailability(): OnDeviceDownloadState {
        val availability = backend.checkStatus()
        val message = when (availability) {
            OnDeviceAvailability.AVAILABLE ->
                "Gemini Nano is ready on this device — zero API key or internet required for analysis."
            OnDeviceAvailability.DOWNLOADABLE ->
                "Supported on this phone! Tap Download to fetch Gemini Nano via Android AICore."
            OnDeviceAvailability.DOWNLOADING ->
                "Gemini Nano is currently downloading in the background via Android AICore."
            OnDeviceAvailability.UNAVAILABLE ->
                "On-device Gemini Nano is not available on this phone. Use Google Gemini (free tier), OpenAI, Claude, or OpenRouter instead."
        }
        return OnDeviceDownloadState(
            availability = availability,
            progressFraction = if (availability == OnDeviceAvailability.AVAILABLE) 1f else null,
            message = message,
        )
    }

    fun downloadModel(): Flow<OnDeviceDownloadState> = backend.download()

    suspend fun testConnection(): String {
        return when (backend.checkStatus()) {
            OnDeviceAvailability.AVAILABLE ->
                "On-Device Gemini Nano is ready on this phone!"
            OnDeviceAvailability.DOWNLOADABLE ->
                throw AiApiException(
                    428,
                    "Gemini Nano is supported but not downloaded yet. Tap 'Download Gemini Nano' first.",
                )
            OnDeviceAvailability.DOWNLOADING ->
                throw AiApiException(
                    202,
                    "Gemini Nano is still downloading via Android AICore. Please wait a moment.",
                )
            OnDeviceAvailability.UNAVAILABLE ->
                throw AiApiException(
                    400,
                    "This phone does not support On-Device Gemini Nano (requires Pixel 8+ or compatible AICore device).",
                )
        }
    }

    suspend fun analyzeMeal(
        jpegBytes: ByteArray?,
        voiceTranscript: String,
        localDateTimeIso: String = OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        preferredMealSlot: MealSlot? = null,
    ): NutritionAnalysis = withContext(Dispatchers.IO) {
        NutritionPromptSpec.requireImageOrTranscript(jpegBytes, voiceTranscript)
        val hasImage = jpegBytes != null && jpegBytes.isNotEmpty()

        val status = backend.checkStatus()
        when (status) {
            OnDeviceAvailability.UNAVAILABLE -> {
                throw AiApiException(
                    400,
                    "On-Device Gemini Nano is not supported on this phone. Switch to Google Gemini (free tier) or another provider in Settings.",
                )
            }
            OnDeviceAvailability.DOWNLOADABLE,
            OnDeviceAvailability.DOWNLOADING -> {
                var finished = false
                var failureMessage: String? = null
                backend.download().collect { dl ->
                    if (dl.availability == OnDeviceAvailability.AVAILABLE) {
                        finished = true
                    } else if (dl.isError) {
                        failureMessage = dl.message
                    }
                }
                if (!finished) {
                    throw AiApiException(
                        503,
                        failureMessage ?: "Gemini Nano is still downloading via Android AICore. Open Settings to finish download.",
                    )
                }
            }
            OnDeviceAvailability.AVAILABLE -> Unit
        }

        val userPrompt = NutritionPromptSpec.buildUserPromptText(
            voiceTranscript = voiceTranscript,
            localDateTimeIso = localDateTimeIso,
            preferredMealSlot = preferredMealSlot,
            includeJsonFormatHint = true,
            hasImage = hasImage,
        )

        val rawOutput = try {
            backend.generateMealJson(
                jpegBytes = jpegBytes?.takeIf { it.isNotEmpty() },
                systemPrompt = if (hasImage) COMPACT_NANO_SYSTEM_PROMPT else COMPACT_NANO_TEXT_ONLY_SYSTEM_PROMPT,
                userPrompt = userPrompt,
            )
        } catch (ex: Exception) {
            throw AiApiException(500, "On-device Gemini Nano failed: ${ex.message ?: "unknown error"}")
        }

        val extractedJson = NutritionPromptSpec.extractJsonObject(rawOutput)
        if (extractedJson.isEmpty()) {
            throw AiApiException(
                500,
                "On-device Gemini Nano returned empty output. Try again or switch to a cloud model.",
            )
        }

        val analysis = runCatching {
            json.decodeFromString(NutritionAnalysis.serializer(), extractedJson)
        }.getOrElse { ex ->
            throw AiApiException(
                500,
                "On-device Gemini Nano did not return valid JSON (${ex.message}). Try again or use a cloud provider in Settings.",
            )
        }

        NutritionPromptSpec.normalizeAnalysis(analysis, preferredMealSlot)
    }

    companion object {
        private val COMPACT_NANO_SYSTEM_PROMPT = """
            You are a nutritionist estimating calories and macros from a food photo and optional spoken note.
            Trust spoken quantities/brands, estimate portions from the photo, and respond ONLY with a single raw JSON object (no markdown, no extra text) with keys:
            meal_name (short string), meal_slot ("Breakfast"|"Lunch"|"Dinner"|"Snacks"), calories (integer), protein_g (number), carbs_g (number), fat_g (number), notes (very brief, under 12 words).
        """.trimIndent()

        private val COMPACT_NANO_TEXT_ONLY_SYSTEM_PROMPT = """
            You are a nutritionist estimating calories and macros from a meal description (no photo).
            Use stated quantities/brands or standard realistic portions, and respond ONLY with a single raw JSON object (no markdown, no extra text) with keys:
            meal_name (short string), meal_slot ("Breakfast"|"Lunch"|"Dinner"|"Snacks"), calories (integer), protein_g (number), carbs_g (number), fat_g (number), notes (very brief, under 12 words).
        """.trimIndent()
    }
}
