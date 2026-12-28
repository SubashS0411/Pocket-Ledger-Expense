package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.domain.DashboardSummary
import com.example.domain.MoneyUtils
import com.example.domain.ReportsSummary
import com.example.domain.YearMonthKey
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AiAssistantVM"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"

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
    "deadline exceeded"
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

data class SpendingHealthScore(
    val score: Int,
    val statusLabel: String,
    val withinBudget: Boolean,
    val balancedFoodSpend: Boolean,
    val commuteEfficient: Boolean,
    val topPriorityCategory: String,
    val verdict: String,
    val actionTip: String
)

sealed interface HealthScoreUiState {
    data object Idle : HealthScoreUiState
    data class Loading(val scoredMonth: YearMonthKey? = null) : HealthScoreUiState
    data class Success(val result: SpendingHealthScore, val scoredMonth: YearMonthKey? = null) : HealthScoreUiState
    data class Error(val message: String, val scoredMonth: YearMonthKey? = null) : HealthScoreUiState
}

data class ExpenseClassification(
    val mainCategoryId: String,
    val subCategoryId: String?,
    val isEssential: Boolean,
    val confidenceLabel: String,
    val reason: String
)

sealed interface CategorizeUiState {
    data object Idle : CategorizeUiState
    data object Loading : CategorizeUiState
    data class Success(val result: ExpenseClassification) : CategorizeUiState
    data class Error(val message: String) : CategorizeUiState
}

class AiAssistantViewModel : ViewModel() {

    private val chatSystemInstruction = content {
        text(
            "You are Pocket Ledger's concise, friendly student budget coach for a college student in India. " +
                "Always format currency in Indian Rupees (₹). Keep replies practical, brief (2-4 short sentences or bullets), " +
                "and strictly grounded in the user's provided local spending summary. Never fabricate transactions. " +
                "Never refer to Budget Remaining as a bank account balance."
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = chatSystemInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryChatModel by lazy { createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackChatModel by lazy { createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    // Structured JSON schema for Spending Health Rubric Check (Sort, score & decide)
    private val healthSchema = Schema.obj(
        properties = mapOf(
            "score" to Schema.integer(description = "Overall spending health score from 1 to 100"),
            "statusLabel" to Schema.enumeration(
                values = listOf("On Track", "Watch Spending", "Over Limit"),
                description = "Overall budget status label"
            ),
            "withinBudget" to Schema.boolean(description = "True if spending is within the monthly budget limit (or balanced when unset)"),
            "balancedFoodSpend" to Schema.boolean(description = "True if food share is reasonable for a college student"),
            "commuteEfficient" to Schema.boolean(description = "True if transport/bus share is controlled"),
            "topPriorityCategory" to Schema.string(description = "Category needing attention first"),
            "verdict" to Schema.string(description = "One crisp summary sentence explaining the score"),
            "actionTip" to Schema.string(description = "One concrete money-saving step in INR")
        )
    )

    private fun createHealthModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = healthSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryHealthModel by lazy { createHealthModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackHealthModel by lazy { createHealthModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    // Structured JSON schema for Smart Expense Auto-Categorize & Essentiality Check
    private val categorizeSchema = Schema.obj(
        properties = mapOf(
            "mainCategoryId" to Schema.string(description = "Exact ID of the matching main category from the provided list"),
            "subCategoryId" to Schema.string(description = "Exact ID of the matching subcategory if applicable", nullable = true),
            "isEssential" to Schema.boolean(description = "True if essential student need (bus, basic meals, Xerox/study), false if discretionary"),
            "confidenceLabel" to Schema.enumeration(
                values = listOf("High", "Medium", "Low"),
                description = "Confidence level"
            ),
            "reason" to Schema.string(description = "Short 1-sentence reason for this category and essentiality decision")
        ),
        optionalProperties = listOf("subCategoryId")
    )

    private fun createCategorizeModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = categorizeSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryCategorizeModel by lazy { createCategorizeModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackCategorizeModel by lazy { createCategorizeModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private val conversationHistory = mutableListOf<Content>()
    private var chatJob: Job? = null
    private var chatGeneration: Int = 0

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isChatBusy = MutableStateFlow(false)
    val isChatBusy: StateFlow<Boolean> = _isChatBusy.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _healthState = MutableStateFlow<HealthScoreUiState>(HealthScoreUiState.Idle)
    val healthState: StateFlow<HealthScoreUiState> = _healthState.asStateFlow()

    private val _categorizeState = MutableStateFlow<CategorizeUiState>(CategorizeUiState.Idle)
    val categorizeState: StateFlow<CategorizeUiState> = _categorizeState.asStateFlow()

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
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildContextSnapshot(dashboard: DashboardSummary): String {
        val cats = dashboard.categoryTotalsMonth.joinToString("; ") {
            "${it.categoryName}: ${MoneyUtils.formatInr(it.totalPaise, includeDecimals = false)} (${it.percentage.toInt()}%)"
        }.ifEmpty { "none yet" }
        val budgetText = dashboard.overallBudgetStatus?.let {
            "Monthly budget limit ${MoneyUtils.formatInr(it.budget.budgetAmountPaise, includeDecimals = false)}, " +
                "Budget Remaining ${MoneyUtils.formatInr(it.remainingPaise, includeDecimals = false)} (${it.utilizationPercent.toInt()}% used)"
        } ?: "No monthly budget set yet."

        return "Current local spending summary (read-only): Today=${MoneyUtils.formatInr(dashboard.todayPaise)}, " +
            "ThisWeek=${MoneyUtils.formatInr(dashboard.weekPaise)}, " +
            "ThisMonth=${MoneyUtils.formatInr(dashboard.monthPaise)}. $budgetText Categories: $cats."
    }

    fun sendChatMessage(userText: String, dashboard: DashboardSummary) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || _isChatBusy.value) return

        val generation = chatGeneration
        val assistantMsgId = UUID.randomUUID().toString()
        _messages.update {
            it + ChatMessage(isUser = true, text = trimmed) +
                ChatMessage(id = assistantMsgId, isUser = false, text = "", isStreaming = true)
        }
        _isChatBusy.value = true
        _chatError.value = null

        val promptWithContext = if (conversationHistory.isEmpty()) {
            "${buildContextSnapshot(dashboard)}\n\nStudent question: $trimmed"
        } else {
            "[Updated snapshot: ${buildContextSnapshot(dashboard)}]\n$trimmed"
        }

        chatJob = viewModelScope.launch {
            try {
                val replyText = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
                    val chat = model.startChat(history = conversationHistory.toList())
                    val buffer = StringBuilder()
                    chat.sendMessageStream(promptWithContext).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty() && generation == chatGeneration) {
                            buffer.append(delta)
                            val snapshot = buffer.toString()
                            _messages.update { list ->
                                list.map { msg ->
                                    if (msg.id == assistantMsgId) {
                                        msg.copy(text = snapshot, isStreaming = true)
                                    } else msg
                                }
                            }
                        }
                    }
                    buffer.toString()
                }

                if (generation != chatGeneration) return@launch

                if (replyText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(promptWithContext) })
                    conversationHistory.add(content("model") { text(replyText) })
                    _messages.update { list ->
                        list.map { msg ->
                            if (msg.id == assistantMsgId) msg.copy(text = replyText, isStreaming = false) else msg
                        }
                    }
                } else {
                    val err = "Gemini returned an empty response. Please try again."
                    _chatError.value = err
                    _messages.update { list ->
                        list.map { msg ->
                            if (msg.id == assistantMsgId) msg.copy(text = err, isStreaming = false, isError = true) else msg
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                if (generation != chatGeneration) return@launch
                Log.e(TAG, "Chat timed out after fallback", e)
                val err = "Request timed out. Check your connection and try again."
                _chatError.value = err
                _messages.update { list ->
                    list.map { msg ->
                        if (msg.id == assistantMsgId) msg.copy(text = err, isStreaming = false, isError = true) else msg
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != chatGeneration) return@launch
                Log.e(TAG, "Chat failed", e)
                val err = e.localizedMessage ?: "Failed to reach Gemini assistant."
                _chatError.value = err
                _messages.update { list ->
                    list.map { msg ->
                        if (msg.id == assistantMsgId) msg.copy(text = err, isStreaming = false, isError = true) else msg
                    }
                }
            } finally {
                if (generation == chatGeneration) {
                    _isChatBusy.value = false
                }
            }
        }
    }

    fun clearChat() {
        chatGeneration++
        chatJob?.cancel()
        chatJob = null
        conversationHistory.clear()
        _messages.value = emptyList()
        _chatError.value = null
        _isChatBusy.value = false
    }

    fun evaluateSpendingHealth(reports: ReportsSummary) {
        val targetMonth = reports.selectedMonth
        if (reports.monthTotalPaise <= 0L) {
            _healthState.value = HealthScoreUiState.Error(
                "Add at least one expense in ${targetMonth.shortLabel()} to score your spending.",
                scoredMonth = targetMonth
            )
            return
        }
        viewModelScope.launch {
            _healthState.value = HealthScoreUiState.Loading(scoredMonth = targetMonth)
            try {
                val catsSummary = reports.categoryTotals.joinToString("; ") {
                    "${it.categoryName}: ${MoneyUtils.formatInr(it.totalPaise, includeDecimals = false)} (${it.percentage.toInt()}%, ${it.transactionCount} txns)"
                }
                val budgetInfo = reports.budgetStatuses.firstOrNull { it.budget.categoryId == null }?.let {
                    "Overall budget limit: ${MoneyUtils.formatInr(it.budget.budgetAmountPaise, includeDecimals = false)}, " +
                        "Utilization: ${it.utilizationPercent.toInt()}%, Budget Remaining: ${MoneyUtils.formatInr(it.remainingPaise, includeDecimals = false)}"
                } ?: "No monthly budget limit set yet."

                val prompt = "Score this college student's monthly spending in India (${targetMonth.displayLabel()}).\n" +
                    "Month total: ${MoneyUtils.formatInr(reports.monthTotalPaise)}\n" +
                    "Previous month total: ${MoneyUtils.formatInr(reports.previousMonthTotalPaise)}\n" +
                    "Average daily spend: ${MoneyUtils.formatInr(reports.averageDailyPaise)}\n" +
                    "$budgetInfo\n" +
                    "Category breakdown: $catsSummary\n" +
                    "Evaluate strictly with the JSON rubric schema."

                val jsonString = runWithFallback(primaryHealthModel, fallbackHealthModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }

                if (jsonString.isBlank()) {
                    _healthState.value = HealthScoreUiState.Error("Model returned an empty score.", scoredMonth = targetMonth)
                    return@launch
                }

                val json = JSONObject(jsonString)
                val scoreResult = SpendingHealthScore(
                    score = json.optInt("score", 70).coerceIn(1, 100),
                    statusLabel = json.optString("statusLabel", "On Track"),
                    withinBudget = json.optBoolean("withinBudget", true),
                    balancedFoodSpend = json.optBoolean("balancedFoodSpend", true),
                    commuteEfficient = json.optBoolean("commuteEfficient", true),
                    topPriorityCategory = json.optString("topPriorityCategory", "Food"),
                    verdict = json.optString("verdict", ""),
                    actionTip = json.optString("actionTip", "")
                )
                _healthState.value = HealthScoreUiState.Success(scoreResult, scoredMonth = targetMonth)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Health scoring timed out", e)
                _healthState.value = HealthScoreUiState.Error("Scoring timed out. Please try again.", scoredMonth = targetMonth)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Health scoring failed", e)
                _healthState.value = HealthScoreUiState.Error(e.localizedMessage ?: "Failed to score spending.", scoredMonth = targetMonth)
            }
        }
    }

    fun resetCategorizeState() {
        _categorizeState.value = CategorizeUiState.Idle
    }

    fun suggestCategoryForExpense(noteText: String, categories: List<CategoryEntity>) {
        val trimmed = noteText.trim()
        if (trimmed.isEmpty()) {
            _categorizeState.value = CategorizeUiState.Error("Enter a short note first (e.g., \"lab manual xerox\").")
            return
        }
        viewModelScope.launch {
            _categorizeState.value = CategorizeUiState.Loading
            try {
                val activeCats = categories.filter { !it.isArchived }
                val mainList = activeCats.filter { it.categoryType == CategoryType.MAIN }
                    .joinToString("\n") { "- id=${it.id}, name=${it.name}" }
                val subList = activeCats.filter { it.categoryType == CategoryType.SUBCATEGORY }
                    .joinToString("\n") { "- id=${it.id}, name=${it.name}, parentId=${it.parentCategoryId}" }

                val prompt = "Categorize this student expense note in India: \"$trimmed\".\n" +
                    "Pick exact IDs from:\nMain categories:\n$mainList\nSubcategories:\n$subList\n" +
                    "Also decide isEssential (true for bus/commute, basic meals, Xerox/study, recharge; false for optional treats/shopping)."

                val jsonString = runWithFallback(primaryCategorizeModel, fallbackCategorizeModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
                if (jsonString.isBlank()) {
                    _categorizeState.value = CategorizeUiState.Error("Could not categorize right now.")
                    return@launch
                }

                val json = JSONObject(jsonString)
                val activeMainIds = activeCats.filter { it.categoryType == CategoryType.MAIN }.map { it.id }.toSet()
                val activeSubsById = activeCats.filter { it.categoryType == CategoryType.SUBCATEGORY }.associateBy { it.id }
                val mainId = json.optString("mainCategoryId").takeIf { it in activeMainIds }
                    ?: run {
                        _categorizeState.value = CategorizeUiState.Error("Suggested category was not found.")
                        return@launch
                    }
                val rawSubId = if (json.has("subCategoryId") && !json.isNull("subCategoryId")) {
                    json.optString("subCategoryId").takeIf { id ->
                        val sub = activeSubsById[id]
                        sub != null && sub.parentCategoryId == mainId
                    }
                } else null

                _categorizeState.value = CategorizeUiState.Success(
                    ExpenseClassification(
                        mainCategoryId = mainId,
                        subCategoryId = rawSubId,
                        isEssential = json.optBoolean("isEssential", true),
                        confidenceLabel = json.optString("confidenceLabel", "Medium"),
                        reason = json.optString("reason", "")
                    )
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Auto-categorize timed out", e)
                _categorizeState.value = CategorizeUiState.Error("Categorization timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Auto-categorize failed", e)
                _categorizeState.value = CategorizeUiState.Error(e.localizedMessage ?: "Failed to categorize expense.")
            }
        }
    }
}
