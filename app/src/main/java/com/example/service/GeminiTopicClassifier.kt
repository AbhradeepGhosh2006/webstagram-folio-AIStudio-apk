package com.example.service

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiTopicClassifier"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class AiClassificationResult(
    val topics: List<String>,
    val summary: String
)

class GeminiTopicClassifier {

    private val classificationSchema = Schema.obj(
        properties = mapOf(
            "topics" to Schema.array(
                items = Schema.string(description = "A concise 1-2 word flat topic tag like VFX, Filmmaking, Cinematography, Cooking, Travel, Tech, Design"),
                description = "2 to 5 accurate flat topic tags describing what this webpage is mostly about. Reuse matching existing user topics when accurate."
            ),
            "summary" to Schema.string(
                description = "A crisp 2-3 sentence Facebook-style preview summary capturing the core point of the webpage."
            )
        )
    )

    private val systemPrompt = content {
        text(
            "You are Folio's webpage categorization engine. Given a website's URL, domain, title, and extracted text, " +
                "identify the 2 to 5 most accurate flat topics describing what the page is mostly about. " +
                "Example: an article about VFX breakdowns in movie scenes should be tagged ['Filmmaking', 'VFX'], " +
                "while a cinematography lighting guide without VFX should be tagged ['Filmmaking', 'Cinematography']. " +
                "Prefer reusing exact existing user topic names when they match the page content to keep tags unified. " +
                "Avoid generic words like 'Website', 'Article', 'Page', 'News', 'Blog', or 'Internet'."
        )
    }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = classificationSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun classify(
        metadata: ExtractedPageMetadata,
        existingTopics: List<String>
    ): Result<AiClassificationResult> {
        return try {
            val prompt = buildString {
                appendLine("Analyze this webpage and return its flat topics and a concise preview summary.")
                appendLine("URL: ${metadata.normalizedUrl}")
                appendLine("Domain: ${metadata.domain}")
                appendLine("Title: ${metadata.title}")
                if (existingTopics.isNotEmpty()) {
                    appendLine("Existing user topics (reuse exact spelling if relevant): ${existingTopics.joinToString(", ")}")
                }
                appendLine("Extracted Content:")
                appendLine(metadata.fullText.take(2800))
            }

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty categorization response."))
            }

            val json = JSONObject(jsonString)
            val topicsJson = json.optJSONArray("topics")
            val topics = buildList {
                if (topicsJson != null) {
                    for (i in 0 until topicsJson.length()) {
                        val tag = topicsJson.optString(i).trim()
                        if (tag.isNotBlank()) add(tag)
                    }
                }
            }.distinctBy { it.lowercase() }.take(5)

            val summary = json.optString("summary", metadata.excerpt).trim()
                .ifBlank { metadata.excerpt }

            Result.success(AiClassificationResult(topics = topics, summary = summary))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Topic classification timed out after fallback attempt", e)
            Result.failure(Exception("AI categorization timed out. You can retry or add tags manually."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to classify website topics via Firebase AI Logic", e)
            Result.failure(e)
        }
    }

    // ---------- Individual Article Batch Tagging (Content-Driven, Independent of Website Tags) ----------
    data class ArticleTaggingInput(
        val articleId: Long,
        val sourceDomain: String,
        val title: String,
        val text: String
    )

    private val batchArticleSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.integer(description = "Exact numeric article id provided in the input"),
                        "topics" to Schema.array(
                            items = Schema.string(description = "Concise 1-2 word flat topic tag specific to what is written in this article"),
                            description = "2 to 4 accurate flat topic tags based strictly on this article's own content"
                        )
                    )
                ),
                description = "Per-article content-based topic tags"
            )
        )
    )

    private val batchSystemPrompt = content {
        text(
            "You are Folio's article-level tagging engine. For EACH article provided, tag it strictly based on " +
                "what is actually written in THAT article's title and text. Do NOT copy the parent website's general " +
                "subject if the article covers something different (for example, a news site article about a cricket " +
                "match gets ['Cricket', 'Sports'], NOT ['Politics']; a filmmaking blog post reviewing a microphone " +
                "gets ['Audio', 'Gear'], NOT ['Cinematography']). Reuse exact existing user topic spellings when they " +
                "genuinely fit the article. Avoid generic words like 'News', 'Article', 'Post', 'Blog', 'Update', 'Video', or domain names."
        )
    }

    private fun buildBatchConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = batchArticleSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryBatchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildBatchConfig(ThinkingLevel.LOW),
            systemInstruction = batchSystemPrompt
        )
    }

    private val fallbackBatchModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildBatchConfig(ThinkingLevel.MINIMAL),
            systemInstruction = batchSystemPrompt
        )
    }

    suspend fun classifyArticlesBatch(
        articles: List<ArticleTaggingInput>,
        existingTopics: List<String>
    ): Result<Map<Long, List<String>>> {
        if (articles.isEmpty()) return Result.success(emptyMap())
        return try {
            val prompt = buildString {
                appendLine("Tag each article below strictly based on what is written inside that article.")
                if (existingTopics.isNotEmpty()) {
                    appendLine("Existing user tags (reuse exact spelling ONLY when genuinely accurate for that article): ${existingTopics.take(50).joinToString(", ")}")
                }
                appendLine()
                articles.forEach { art ->
                    appendLine("ARTICLE id=${art.articleId}")
                    appendLine("Title: ${art.title}")
                    appendLine("Source: ${art.sourceDomain}")
                    appendLine("Content: ${art.text.replace(Regex("\\s+"), " ").take(900)}")
                    appendLine("---")
                }
            }

            val jsonString = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    val buffer = StringBuilder()
                    primaryBatchModel.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { buffer.append(it) }
                    }
                    buffer.toString()
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary batch tagger timed out; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    val buffer = StringBuilder()
                    fallbackBatchModel.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { buffer.append(it) }
                    }
                    buffer.toString()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                Log.w(TAG, "Primary batch tagger hit transient failure; falling back", e)
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    val buffer = StringBuilder()
                    fallbackBatchModel.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { buffer.append(it) }
                    }
                    buffer.toString()
                }
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty batch tagging response."))
            }

            val root = JSONObject(jsonString)
            val items = root.optJSONArray("items")
            val resultMap = mutableMapOf<Long, List<String>>()
            if (items != null) {
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", -1L)
                    if (id <= 0L) continue
                    val topicsArr = obj.optJSONArray("topics") ?: continue
                    val tags = buildList {
                        for (j in 0 until topicsArr.length()) {
                            val tag = topicsArr.optString(j).trim()
                            if (tag.isNotBlank()) add(tag)
                        }
                    }.distinctBy { it.lowercase() }.take(4)
                    if (tags.isNotEmpty()) {
                        resultMap[id] = tags
                    }
                }
            }
            Result.success(resultMap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Batch article tagging failed via Firebase AI Logic", e)
            Result.failure(e)
        }
    }
}
