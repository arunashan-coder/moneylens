package com.moneylens.app.ui

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.moneylens.app.data.AccountEntity
import com.moneylens.app.data.CustomCategoryEntity
import com.moneylens.app.data.FinanceRepository
import com.moneylens.app.data.Settings
import com.moneylens.app.data.StatusCount
import com.moneylens.app.data.SyncLogEntity
import com.moneylens.app.data.TransactionEntity
import com.moneylens.app.data.displayName
import com.moneylens.app.data.event
import com.moneylens.app.data.toLedger
import com.moneylens.app.ingest.SmsInbox
import com.moneylens.app.ingest.Sync
import com.moneylens.core.Categories
import com.moneylens.core.DateParsing
import com.moneylens.core.DateRange
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.Ledger
import com.moneylens.core.FinancialHealth
import com.moneylens.core.Trend
import com.moneylens.core.Money
import com.moneylens.core.Period
import com.moneylens.core.QueryParser
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

private fun <T> kotlinx.coroutines.flow.Flow<T>.stateIn(vm: ViewModel, initial: T): StateFlow<T> =
    stateIn(vm.viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

@HiltViewModel
class MainViewModel @Inject constructor(private val repo: FinanceRepository) : ViewModel() {
    val settings: StateFlow<Settings?> = repo.settings.map<Settings, Settings?> { it }.stateIn(this, null)
    fun finishOnboarding() = viewModelScope.launch { repo.prefs.setOnboardingDone(true) }
    suspend fun settingsOnce(): Settings = repo.prefs.snapshot()
}

// ------------------------------------------------------------------ Home
data class HomeState(
    val period: Period = Period.THIS_MONTH,
    val summary: Ledger.Summary? = null,
    val previous: Ledger.Summary? = null,
    val previousLabel: String = "",
    val categories: List<Pair<String, Long>> = emptyList(),
    val recent: List<TransactionEntity> = emptyList(),
    val reviewCount: Int = 0,
    val duplicateCount: Int = 0,
    val duplicateAmount: Long = 0,
    val uncategorisedCount: Int = 0,
    val unusual: List<TransactionEntity> = emptyList(),
    val custom: List<CustomCategoryEntity> = emptyList(),
    val settings: Settings = Settings(),
    val foreignCount: Int = 0,
    /** Probable duplicates in this period excluded from totals until the user decides (high-confidence tier only). */
    val provisionalCount: Int = 0,
    val provisionalAmount: Long = 0,
    val health: FinancialHealth.Result? = null,
    val loaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(val repo: FinanceRepository) : ViewModel() {
    val period = MutableStateFlow(Period.THIS_MONTH)

    val state: StateFlow<HomeState> = period.flatMapLatest { p ->
        val r = p.range()
        val prev = if (p == Period.THIS_MONTH) Period.comparablePrevious(r) else previousOf(r)
        val history = DateRange(r.start.minusMonths(3), r.start, "history")
        combine(
            repo.observeRange(r), repo.observeRange(prev), repo.observeRange(history), repo.observeReview(),
            combine(repo.observeCustomCategories(), repo.settings) { a, b -> a to b },
        ) { cur, before, hist, review, (custom, settings) ->
            val s = Ledger.summarize(cur.map { it.toLedger() })
            val ps = Ledger.summarize(before.map { it.toLedger() })
            val cats = s.byCategory.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key to it.value }
            val dups = review.filter { it.reviewReason == "PROBABLE_DUPLICATE" && !it.isLinkedDuplicate }
            val provisional = cur.filter { it.reviewReason == "PROBABLE_DUPLICATE" && it.isLinkedDuplicate && !it.excluded }
            HomeState(
                provisionalCount = provisional.size, provisionalAmount = provisional.sumOf { it.amountMinor },
                period = p, summary = s, previous = ps, previousLabel = prev.label, categories = cats,
                recent = cur.take(8), reviewCount = review.size, duplicateCount = dups.size, duplicateAmount = dups.sumOf { it.amountMinor },
                uncategorisedCount = review.count { it.reviewReason == "UNCATEGORISED" },
                unusual = unusual(cur, hist), custom = custom, settings = settings,
                foreignCount = cur.count { it.currency != "INR" && !it.isLinkedDuplicate },
                health = FinancialHealth.evaluate(s, ps), loaded = true,
            )
        }
    }.stateIn(this, HomeState())

    private fun previousOf(r: DateRange): DateRange {
        val len = r.days
        return DateRange(r.start.minusDays(len), r.start, "Previous period")
    }

    /** Expenses at least 2.5x the usual for their category over the prior 3 months (and above ₹2,000). */
    private fun unusual(cur: List<TransactionEntity>, hist: List<TransactionEntity>): List<TransactionEntity> {
        val byCat = hist.filter { it.event() == EventType.EXPENSE && !it.isLinkedDuplicate }.groupBy { it.categoryId }
            .mapValues { (_, l) -> l.map { it.amountMinor }.sorted().let { v -> v[v.size / 2] } }
        return cur.filter { t ->
            t.event() == EventType.EXPENSE && !t.isLinkedDuplicate && !t.excluded && t.amountMinor >= 2_000_00 &&
                (byCat[t.categoryId]?.let { median -> t.amountMinor >= median * 5 / 2 } ?: (t.amountMinor >= 25_000_00))
        }.sortedByDescending { it.amountMinor }.take(3)
    }
}

// ------------------------------------------------------------------ Transactions
enum class TxnFilter(val label: String) { ALL("All"), SPEND("Spending"), INCOME("Income"), TRANSFERS("Transfers"), COMMITMENTS("EMIs & investments"), REVIEW("Needs review") }

data class TxnListState(
    val items: List<TransactionEntity> = emptyList(),
    val totalMinor: Long = 0,
    val custom: List<CustomCategoryEntity> = emptyList(),
    val interpretation: List<String> = emptyList(),
    val loading: Boolean = true,
    /** Same definitions as Home (Ledger.Summary) over the listed transactions. */
    val summary: Ledger.Summary? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionsViewModel @Inject constructor(val repo: FinanceRepository, handle: SavedStateHandle) : ViewModel() {
    val period = MutableStateFlow(
        handle.get<String>("period")?.let { runCatching { Period.valueOf(it) }.getOrNull() } ?: Period.LAST_6_MONTHS,
    )
    val filter = MutableStateFlow(if (handle.get<String>("review") == "1") TxnFilter.REVIEW else TxnFilter.ALL)
    val query = MutableStateFlow("")
    val category = MutableStateFlow(handle.get<String>("cat")?.takeIf { it.isNotBlank() })
    val accountId = MutableStateFlow(handle.get<String>("account")?.toLongOrNull())

    val state: StateFlow<TxnListState> = combine(period, filter, query, category, accountId) { p, f, q, c, a -> Params(p, f, q, c, a) }
        .flatMapLatest { prm ->
            val parsed = if (prm.q.trim().split(' ').size >= 3) QueryParser.parse(prm.q) else null
            val range = parsed?.range ?: prm.p.range()
            combine(repo.observeRange(range), repo.observeCustomCategories()) { list, custom ->
                val out = list.filter { t ->
                    (prm.account == null || t.accountId == prm.account) &&
                        (prm.cat == null || t.categoryId == prm.cat || t.categoryId.startsWith(prm.cat + ".")) &&
                        matchesFilter(t, prm.f) &&
                        (parsed?.let { matchesQuery(t, it, repo, custom) } ?: matchesText(t, prm.q, repo, custom))
                }
                val total = out.filter { !it.isLinkedDuplicate && !it.excluded && it.currency == "INR" }
                    .sumOf { if (it.direction == "DEBIT") it.amountMinor else -it.amountMinor }
                TxnListState(out, total, custom, parsed?.interpretation ?: emptyList(), loading = false, summary = Ledger.summarize(out.map { it.toLedger() }))
            }
        }.stateIn(this, TxnListState())

    private data class Params(val p: Period, val f: TxnFilter, val q: String, val cat: String?, val account: Long?)

    private fun matchesFilter(t: TransactionEntity, f: TxnFilter): Boolean = when (f) {
        TxnFilter.ALL -> true
        TxnFilter.SPEND -> t.event() in setOf(EventType.EXPENSE, EventType.INSURANCE) && t.direction == "DEBIT"
        TxnFilter.INCOME -> t.event() in setOf(EventType.INCOME, EventType.REFUND, EventType.PEOPLE_RECEIPT)
        TxnFilter.TRANSFERS -> t.event() in setOf(EventType.INTERNAL_TRANSFER, EventType.CARD_SETTLEMENT, EventType.CASH_WITHDRAWAL, EventType.PEOPLE_TRANSFER)
        TxnFilter.COMMITMENTS -> t.event() in setOf(EventType.DEBT_REPAYMENT, EventType.INVESTMENT, EventType.INSURANCE)
        TxnFilter.REVIEW -> t.reviewReason != null && !t.isLinkedDuplicate
    }

    private fun matchesText(t: TransactionEntity, q: String, repo: FinanceRepository, custom: List<CustomCategoryEntity>): Boolean {
        val s = q.trim().lowercase()
        if (s.isEmpty()) return true
        val amount = Money.parseMinor(s.replace("₹", "").replace("rs", "").trim())
        if (amount != null && t.amountMinor == amount) return true
        return listOfNotNull(t.displayName(), t.merchantRaw, t.notes, t.reference, t.upiId, t.institution, t.accountMask, t.tags,
            repo.categoryName(t.categoryId, custom)).any { it.lowercase().contains(s) }
    }

    private fun matchesQuery(t: TransactionEntity, q: QueryParser.Query, repo: FinanceRepository, custom: List<CustomCategoryEntity>): Boolean {
        if (q.categoryPrefixes.isNotEmpty() && q.categoryPrefixes.none { t.categoryId == it || t.categoryId.startsWith("$it.") }) return false
        if (q.eventTypes.isNotEmpty() && t.event() !in q.eventTypes) return false
        val dir = q.direction; val min = q.minMinor; val max = q.maxMinor; val mc = q.merchantContains
        if (dir != null && t.direction != dir.name) return false
        if (min != null && t.amountMinor < min) return false
        if (max != null && t.amountMinor > max) return false
        if (mc != null && listOfNotNull(t.displayName(), t.merchantRaw, t.upiId).none { it.contains(mc, true) }) return false
        if (q.weekendOnly) {
            val d = DateParsing.toLocalDate(t.txnTime).dayOfWeek
            if (d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY) return false
        }
        return true
    }
}

// ------------------------------------------------------------------ Detail
data class DetailState(
    val txn: TransactionEntity? = null,
    val linked: TransactionEntity? = null,
    val sources: List<com.moneylens.app.data.SourceMessageEntity> = emptyList(),
    val audit: List<com.moneylens.app.data.AuditEntity> = emptyList(),
    val custom: List<CustomCategoryEntity> = emptyList(),
    val sameMerchantCount: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DetailViewModel @Inject constructor(val repo: FinanceRepository, handle: SavedStateHandle) : ViewModel() {
    private val idFlow = MutableStateFlow(handle.get<String>("id")?.toLongOrNull() ?: 0L)
    val id: Long get() = idFlow.value
    fun select(newId: Long) { idFlow.value = newId }

    val state: StateFlow<DetailState> = idFlow.flatMapLatest { tid ->
        combine(
            repo.observeTxn(tid), repo.observeSources(tid), repo.observeAudit(tid), repo.observeCustomCategories(),
        ) { t, s, a, c -> DetailState(t, null, s, a, c) }
            .mapLatest { st ->
                val linked = st.txn?.linkedId?.let { repo.get(it) }
                val count = st.txn?.let { repo.countSameMerchant(it) } ?: 0
                st.copy(linked = linked, sameMerchantCount = count)
            }
    }.stateIn(this, DetailState())

    fun recategorise(categoryId: String?, event: EventType?, past: Boolean, future: Boolean) =
        viewModelScope.launch { repo.recategorise(id, categoryId, event, past, future) }
    fun rename(name: String, all: Boolean) = viewModelScope.launch { repo.renameMerchant(id, name, all) }
    fun notes(n: String) = viewModelScope.launch { repo.setNotes(id, n) }
    fun tags(t: String) = viewModelScope.launch { repo.setTags(id, t) }
    fun context(c: String?) = viewModelScope.launch { repo.setContext(id, c) }
    fun exclude(v: Boolean) = viewModelScope.launch { repo.setExcluded(id, v) }
    fun duplicate(isDup: Boolean) = viewModelScope.launch { repo.resolveDuplicate(id, isDup) }
    fun unmerge() = viewModelScope.launch { repo.unmerge(id) }
    fun transfer(accept: Boolean) = viewModelScope.launch { repo.resolveTransfer(id, accept) }
    fun markTransfer() = viewModelScope.launch { repo.markAsInternalTransfer(id) }
    fun reviewed() = viewModelScope.launch { repo.markReviewed(id) }
    fun delete(then: () -> Unit) = viewModelScope.launch { repo.deleteTransaction(id); then() }
    fun newCategory(parent: String, name: String, then: (String) -> Unit) = viewModelScope.launch { then(repo.addCustomCategory(parent, name)) }
    fun rule(contains: String, categoryId: String, event: EventType?) = viewModelScope.launch {
        repo.addMerchantRule("Merchant contains \"$contains\"", contains, categoryId, event)
    }
}

// ------------------------------------------------------------------ Review centre
data class ReviewItem(val txn: TransactionEntity, val partner: TransactionEntity?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(val repo: FinanceRepository) : ViewModel() {
    val items: StateFlow<List<ReviewItem>> = repo.observeReview().mapLatest { list ->
        list.map { ReviewItem(it, it.linkedId?.let { id -> repo.get(id) }) }
    }.stateIn(this, emptyList())
    val unparsed = repo.observeUnparsed().stateIn(this, emptyList())
    val custom = repo.observeCustomCategories().stateIn(this, emptyList())

    fun duplicate(id: Long, isDup: Boolean) = viewModelScope.launch { repo.resolveDuplicate(id, isDup) }
    fun transfer(id: Long, accept: Boolean) = viewModelScope.launch { repo.resolveTransfer(id, accept) }
    fun ok(id: Long) = viewModelScope.launch { repo.markReviewed(id) }
    fun delete(id: Long) = viewModelScope.launch { repo.deleteTransaction(id) }
    fun categorise(id: Long, cat: String, remember: Boolean) = viewModelScope.launch { repo.recategorise(id, cat, null, remember, remember) }

    // ---- grouped (bulk) review
    val groups: StateFlow<List<com.moneylens.core.BulkReview.Group>> = items.mapLatest { list ->
        val k = repo.reviewKnowledge()
        com.moneylens.core.BulkReview.group(list.map { r -> val t = r.txn
            com.moneylens.core.BulkReview.Item(t.id, t.displayName(), t.merchantKey, t.upiId, t.senderId, t.event(), t.categoryId,
                Direction.valueOf(t.direction), t.amountMinor, t.reviewReason ?: "", t.counterpartyType == "INDIVIDUAL")
        }, k)
    }.stateIn(this, emptyList())
    /** Last bulk action, for the Undo bar. */
    val lastBatch = MutableStateFlow<Pair<Long, String>?>(null)
    fun applyGroup(g: com.moneylens.core.BulkReview.Group, categoryId: String?, eventType: EventType?, remember: Boolean) = viewModelScope.launch {
        val b = repo.bulkApply(g.items.map { it.id }, categoryId, eventType, remember)
        lastBatch.value = b to "Updated ${g.count} transaction${if (g.count == 1) "" else "s"}" + if (remember) " · future ones too" else ""
    }
    fun confirmGroup(g: com.moneylens.core.BulkReview.Group) = viewModelScope.launch {
        val b = repo.bulkConfirm(g.items.map { it.id })
        lastBatch.value = b to "Confirmed ${g.count} transaction${if (g.count == 1) "" else "s"}"
    }
    fun undo() = viewModelScope.launch { lastBatch.value?.let { repo.undoBatch(it.first) }; lastBatch.value = null }
}

// ------------------------------------------------------------------ Accounts
data class AccountRow(val account: AccountEntity, val inflow: Long, val outflow: Long, val count: Int)

@HiltViewModel
class AccountsViewModel @Inject constructor(val repo: FinanceRepository) : ViewModel() {
    val rows: StateFlow<List<AccountRow>> = combine(repo.observeAccounts(), repo.observeRange(Period.THIS_MONTH.range())) { accts, txns ->
        accts.map { a ->
            val mine = txns.filter { it.accountId == a.id && !it.isLinkedDuplicate && !it.excluded }
            AccountRow(a, mine.filter { it.direction == "CREDIT" }.sumOf { it.amountMinor }, mine.filter { it.direction == "DEBIT" }.sumOf { it.amountMinor }, mine.size)
        }
    }.stateIn(this, emptyList())

    fun rename(a: AccountEntity, name: String) = viewModelScope.launch { repo.renameAccount(a, name) }
    fun setType(a: AccountEntity, type: String) = viewModelScope.launch { repo.setAccountType(a, type) }
}

// ------------------------------------------------------------------ Insights
data class InsightsState(
    val period: Period = Period.THIS_MONTH,
    val summary: Ledger.Summary? = null,
    val categories: List<Pair<String, Long>> = emptyList(),
    val parents: List<Pair<String, Long>> = emptyList(),
    val merchants: List<Triple<String, Long, Int>> = emptyList(),
    val months: List<String> = emptyList(),
    val monthIncome: List<Long> = emptyList(),
    val monthSpend: List<Long> = emptyList(),
    val custom: List<CustomCategoryEntity> = emptyList(),
    val trendCaption: String = "",
    val labelEvery: Int = 1,
    val previous: Ledger.Summary? = null,
    val previousLabel: String = "",
    /** Categories whose spending moved most vs the comparable previous period: (id, now, before). */
    val changes: List<Triple<String, Long, Long>> = emptyList(),
    val loaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InsightsViewModel @Inject constructor(val repo: FinanceRepository) : ViewModel() {
    val period = MutableStateFlow(Period.THIS_MONTH)
    val state: StateFlow<InsightsState> = period.flatMapLatest { p ->
        val range = p.range()
        val prevRange = if (p == Period.THIS_MONTH) Period.comparablePrevious(range) else DateRange(range.start.minusDays(range.days), range.start, "Previous period")
        combine(repo.observeRange(range), repo.observeRange(prevRange), repo.observeCustomCategories()) { cur, before, custom ->
            val s = Ledger.summarize(cur.map { it.toLedger() })
            val cats = s.byCategory.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { it.key to it.value }
            val parents = cats.groupBy { Categories.parentOf(it.first) }.map { (k, v) -> k to v.sumOf { it.second } }.sortedByDescending { it.second }
            val merchants = cur.filter { it.event() == EventType.EXPENSE && it.direction == "DEBIT" && !it.isLinkedDuplicate && !it.excluded && it.currency == "INR" }
                .groupBy { it.displayName() }.map { (k, v) -> Triple(k, v.sumOf { it.amountMinor }, v.size) }.sortedByDescending { it.second }.take(10)
            // Chart buckets follow the selected period: hours for a day, weekdays for a week, dates for a month, and so on.
            val axis = Trend.axis(range, cur.minOfOrNull { it.txnTime })
            val byBucket = cur.groupBy { axis.indexOf(it.txnTime) }
            val inc = ArrayList<Long>(); val sp = ArrayList<Long>()
            for (i in axis.buckets.indices) {
                val ms = Ledger.summarize(byBucket[i].orEmpty().map { it.toLedger() })
                inc += ms.incomeMinor.coerceAtLeast(0); sp += ms.netExpenseMinor.coerceAtLeast(0) // a refund-heavy hour must not draw a negative bar
            }
            val ps = if (p == Period.LIFETIME) null else Ledger.summarize(before.map { it.toLedger() })
            val changes = if (ps == null) emptyList() else (s.byCategory.keys + ps.byCategory.keys)
                .filter { Categories.parentOf(it) !in setOf("income", "transfers", "investments") }
                .map { k -> Triple(k, (s.byCategory[k] ?: 0L).coerceAtLeast(0L), (ps.byCategory[k] ?: 0L).coerceAtLeast(0L)) }
                .filter { (_, a, b) -> a != b && maxOf(a, b) >= 500_00 }
                .sortedByDescending { (_, a, b) -> kotlin.math.abs(a - b) }.take(5)
            InsightsState(p, s, cats, parents, merchants, axis.buckets.map { it.label }, inc, sp, custom, axis.granularity.caption, axis.labelEvery,
                ps, if (ps == null) "" else prevRange.label, changes, true)
        }
    }.stateIn(this, InsightsState())
}

// ------------------------------------------------------------------ Assistant (deterministic, on-device)
data class Answer(
    val question: String, val text: String, val interpretation: List<String>, val evidence: List<TransactionEntity>, val totalMinor: Long?,
    /** Category totals over ALL matching rows (not just the evidence shown), largest first. */
    val breakdown: List<Pair<String, Long>> = emptyList(),
    val matchCount: Int = 0,
)

@HiltViewModel
class AssistantViewModel @Inject constructor(val repo: FinanceRepository) : ViewModel() {
    val answers = MutableStateFlow<List<Answer>>(emptyList())
    val busy = MutableStateFlow(false)

    fun ask(question: String) {
        if (question.isBlank()) return
        viewModelScope.launch {
            busy.value = true
            val a = withContext(Dispatchers.Default) { answer(question) }
            answers.value = listOf(a) + answers.value
            busy.value = false
        }
    }

    private suspend fun answer(question: String): Answer {
        val q = QueryParser.parse(question)
        val range = q.range ?: Period.LIFETIME.range()
        val rows = repo.range(range).filter { matches(it, q) }
        val label = range.label
        val compare = q.compareRange
        if (compare != null) {
            val other = repo.range(compare).filter { matches(it, q) }
            val a = rows.sumOf { it.amountMinor }; val b = other.sumOf { it.amountMinor }
            val diff = b - a
            val text = "${compare.label}: ${Money.format(b)} (${other.size} transactions)\n$label: ${Money.format(a)} (${rows.size} transactions)\n" +
                "Change: ${if (diff >= 0) "+" else "−"}${Money.format(kotlin.math.abs(diff))}" + (if (a > 0) " (${diff * 100 / a}%)" else "")
            return Answer(question, text, q.interpretation, (other + rows).sortedByDescending { it.amountMinor }.take(20), null)
        }
        if (q.topMerchants) {
            val top = rows.groupBy { it.displayName() }.map { (k, v) -> k to v.sumOf { it.amountMinor } }.sortedByDescending { it.second }.take(10)
            val text = if (top.isEmpty()) "No matching spending found for $label." else
                "Top merchants by amount ($label):\n" + top.mapIndexed { i, (k, v) -> "${i + 1}. $k: ${Money.format(v)}" }.joinToString("\n")
            return Answer(question, text, q.interpretation, rows.sortedByDescending { it.amountMinor }.take(20), null)
        }
        // "Spend" questions use exactly Home's definition: purchases + insurance − refunds (Ledger.netExpenseMinor).
        val total = if (isSpendQuery(q)) Ledger.summarize(rows.map { it.toLedger() }).netExpenseMinor
            else rows.sumOf { if (it.direction == "DEBIT") it.amountMinor else -it.amountMinor }.let { if (q.direction == Direction.CREDIT || rows.all { r -> r.direction == "CREDIT" }) -it else it }
        val text = if (rows.isEmpty()) "I found no matching transactions for $label. If you expected some, check Sync health or the category used."
        else "${Money.format(kotlin.math.abs(total))} across ${rows.size} transaction${if (rows.size == 1) "" else "s"} ($label)." +
            "\nLargest: ${rows.maxByOrNull { it.amountMinor }?.let { "${it.displayName()} ${Money.format(it.amountMinor)}" }}" +
            "\nTotals exclude merged duplicates and excluded items. Figures come only from recorded transactions; anything not captured by SMS is not included."
        val breakdown = rows.filter { it.direction == "DEBIT" }.groupBy { it.categoryId }
            .map { (k, v) -> k to v.sumOf { it.amountMinor } }.sortedByDescending { it.second }
        return Answer(question, text, q.interpretation, rows.sortedByDescending { it.txnTime }.take(50), total, breakdown, rows.size)
    }

    private fun isSpendQuery(q: QueryParser.Query) = q.eventTypes.isEmpty() && q.direction == Direction.DEBIT

    /** For tests: the answer for a question, computed exactly as the Ask screen does. */
    suspend fun answerForTest(question: String): Answer = answer(question)

    private fun matches(t: TransactionEntity, q: QueryParser.Query): Boolean {
        if (t.isLinkedDuplicate || t.excluded || t.currency != "INR") return false
        if (q.categoryPrefixes.isNotEmpty() && q.categoryPrefixes.none { t.categoryId == it || t.categoryId.startsWith("$it.") }) return false
        if (q.eventTypes.isNotEmpty() && t.event() !in q.eventTypes) return false
        val spend = isSpendQuery(q)
        if (spend) {
            // Spending = purchases and insurance (money out) net of refunds (money back), as on Home.
            val ev = t.event()
            val ok = (t.direction == "DEBIT" && ev in setOf(EventType.EXPENSE, EventType.INSURANCE)) || ev == EventType.REFUND
            if (!ok) return false
        }
        val dir = q.direction; val min = q.minMinor; val max = q.maxMinor; val mc = q.merchantContains
        if (!spend && dir != null && t.direction != dir.name) return false
        if (min != null && t.amountMinor < min) return false
        if (max != null && t.amountMinor > max) return false
        if (mc != null && listOfNotNull(t.displayName(), t.merchantRaw, t.upiId).none { it.contains(mc, true) }) return false
        if (q.weekendOnly) {
            val d = DateParsing.toLocalDate(t.txnTime).dayOfWeek
            if (d != DayOfWeek.SATURDAY && d != DayOfWeek.SUNDAY) return false
        }
        return true
    }
}

// ------------------------------------------------------------------ Diagnostics
data class Health(
    val readSms: Boolean, val receiveSms: Boolean, val notifications: Boolean,
    val batteryUnrestricted: Boolean, val backgroundRestricted: Boolean,
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(val repo: FinanceRepository, @ApplicationContext private val ctx: Context) : ViewModel() {
    val settings = repo.settings.stateIn(this, Settings())
    val counts: StateFlow<List<StatusCount>> = repo.observeStatusCounts().stateIn(this, emptyList())
    val log: StateFlow<List<SyncLogEntity>> = repo.observeSyncLog().stateIn(this, emptyList())
    val txnCount = repo.observeTxnCount().stateIn(this, 0)
    val health = MutableStateFlow(check())
    val reconcile: StateFlow<List<WorkInfo>> = WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(Sync.RECONCILE).stateIn(this, emptyList())

    fun refresh() { health.value = check() }
    fun syncNow() { Sync.reconcileNow(ctx); com.moneylens.app.data.DataEvents.bump(); refresh() }
    val recheckWork: StateFlow<List<WorkInfo>> = WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(Sync.RECHECK).stateIn(this, emptyList())
    fun recheck() = Sync.recheck(ctx)

    private fun check(): Health {
        val inbox = SmsInbox(ctx)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val am = ctx.getSystemService(android.app.ActivityManager::class.java)
        val notif = if (android.os.Build.VERSION.SDK_INT >= 33)
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED else true
        return Health(
            readSms = inbox.hasReadPermission(), receiveSms = inbox.hasReceivePermission(), notifications = notif,
            batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false,
            backgroundRestricted = if (android.os.Build.VERSION.SDK_INT >= 28) am?.isBackgroundRestricted ?: false else false,
        )
    }
}

// ------------------------------------------------------------------ Settings & data
@HiltViewModel
class SettingsViewModel @Inject constructor(val repo: FinanceRepository, @ApplicationContext private val ctx: Context) : ViewModel() {
    val settings = repo.settings.stateIn(this, Settings())
    val rules = repo.observeRules().stateIn(this, emptyList())
    val overrides = repo.observeOverrides().stateIn(this, emptyList())
    val message = MutableStateFlow<String?>(null)
    private val p get() = repo.prefs
    fun themeMode(v: String) = viewModelScope.launch { p.setThemeMode(v) }
    fun compactDensity(v: Boolean) = viewModelScope.launch { p.setCompactDensity(v) }
    fun landingTab(v: String) = viewModelScope.launch { p.setLandingTab(v) }
    fun replayTour() = viewModelScope.launch { p.setTourDone(false) }

    fun owners(v: String) = viewModelScope.launch { p.setOwnerNames(v.split('\n', ',')) }
    fun family(v: String) = viewModelScope.launch { p.setFamilyNames(v.split('\n', ',')) }
    fun familyAsExpense(v: Boolean) = viewModelScope.launch { p.setCountFamilyAsExpense(v) }
    fun keepText(v: Boolean) = viewModelScope.launch { p.setKeepSmsText(v); if (!v) repo.forgetSmsText() }
    fun notify(v: Boolean) = viewModelScope.launch { p.setNotify(v) }
    fun privacy(v: Boolean) = viewModelScope.launch { p.setPrivacyMode(v) }
    fun secure(v: Boolean) = viewModelScope.launch { p.setScreenshotProtection(v) }
    fun loadDemo() = viewModelScope.launch { repo.loadDemo(); message.value = "Demo data added. Every demo row carries a DEMO badge." }
    fun removeDemo() = viewModelScope.launch { repo.removeDemo(); message.value = "Demo data removed." }
    fun deleteAll() = viewModelScope.launch { repo.deleteEverything(); message.value = "All RupeeThread data deleted." }
    fun deleteRule(id: Long) = viewModelScope.launch { repo.deleteRule(id) }
    fun deleteOverride(key: String) = viewModelScope.launch { repo.deleteOverride(key) }

    fun startImport(sinceMillis: Long) = Sync.startImport(ctx, sinceMillis)

    val exporting = MutableStateFlow<String?>(null)

    enum class ExportFormat(val label: String, val mime: String, val ext: String) {
        EXCEL("Excel (.xlsx)", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
        CSV("CSV", "text/csv", "csv"),
        JSON("JSON", "application/json", "json"),
    }

    /** Plaintext export. The screen only calls this after the user approved plaintext and re-authenticated. */
    fun export(uri: Uri, format: ExportFormat, o: FinanceRepository.ExportOptions) = viewModelScope.launch {
        exporting.value = "Preparing…"
        val n = try {
            withContext(Dispatchers.IO) {
                ctx.contentResolver.openOutputStream(uri)?.use { out ->
                    when (format) {
                        ExportFormat.EXCEL -> repo.exportXlsx(out, if (o.includeInboxAudit) SmsInbox(ctx) else null, o) { exporting.value = it }
                        ExportFormat.CSV -> repo.exportCsv(out, o)
                        ExportFormat.JSON -> repo.exportJson(out, o)
                    }
                } ?: -1
            }
        } catch (e: Exception) { -2 }
        exporting.value = null
        message.value = when {
            n >= 0 -> "Exported $n transactions (unencrypted file: it is no longer protected by the RupeeThread lock)."
            n == -1 -> "Export failed: could not open the file."
            else -> "Export failed. Please try again."
        }
    }

    fun setTimeout(ms: Long) = viewModelScope.launch { p.setLockTimeout(ms) }
    fun notificationAmounts(v: Boolean) = viewModelScope.launch { p.setNotificationAmounts(v) }
    fun widgetAmounts(v: Boolean) = viewModelScope.launch { p.setWidgetAmounts(v); com.moneylens.app.widget.SummaryWidgetUpdater.request(ctx) }
    fun removePin() = viewModelScope.launch { p.clearPin() }
}

@HiltViewModel
class ImportViewModel @Inject constructor(val repo: FinanceRepository, @ApplicationContext private val ctx: Context) : ViewModel() {
    val work: StateFlow<List<WorkInfo>> = WorkManager.getInstance(ctx).getWorkInfosForUniqueWorkFlow(Sync.IMPORT).stateIn(this, emptyList())
    val settings = repo.settings.stateIn(this, Settings())
    fun start(sinceMillis: Long) = Sync.startImport(ctx, sinceMillis)
    fun cancel() = Sync.cancelImport(ctx)
    fun addManual(amountMinor: Long, direction: Direction, merchant: String, categoryId: String, time: Long) = viewModelScope.launch {
        val ev = if (direction == Direction.CREDIT) EventType.INCOME else EventType.EXPENSE
        repo.addManual(amountMinor, direction, merchant, categoryId, ev, time, null)
    }
}

@HiltViewModel
class StatementViewModel @Inject constructor(val repo: FinanceRepository, @ApplicationContext private val ctx: Context) : ViewModel() {
    sealed interface UiState {
        data object Idle : UiState
        data object Reading : UiState
        data class Failed(val message: String) : UiState
        data class Ready(val preview: FinanceRepository.StatementPreview) : UiState
        data class Applied(val importId: Long, val verified: Int, val added: Int) : UiState
        data class Undone(val report: FinanceRepository.UndoReport) : UiState
    }
    val accounts = repo.observeAccounts().map { l -> l.filter { !it.isDemo } }.stateIn(this, emptyList())
    val imports = repo.statementImports().stateIn(this, emptyList())
    val state = MutableStateFlow<UiState>(UiState.Idle)
    private var lastUri: android.net.Uri? = null
    private var lastName = "statement"

    fun load(uri: android.net.Uri, accountId: Long?) = viewModelScope.launch {
        lastUri = uri
        state.value = UiState.Reading
        state.value = runCatching {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                lastName = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null } ?: "statement"
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { s ->
                    // Read at most the reader's limit + 1 byte, so an oversized file is rejected without loading all of it.
                    val buf = java.io.ByteArrayOutputStream(); val chunk = ByteArray(64 * 1024); var total = 0
                    while (true) { val n = s.read(chunk); if (n < 0) break; total += n
                        if (total > com.moneylens.core.statement.StatementReader.MAX_BYTES) throw com.moneylens.core.statement.StatementReader.Unsupported("The file is larger than 20 MB.")
                        buf.write(chunk, 0, n) }
                    buf.toByteArray()
                } ?: throw com.moneylens.core.statement.StatementReader.Unsupported("The file couldn't be opened.")
                repo.previewStatement(bytes, lastName, accountId)
            }
        }.fold({ UiState.Ready(it) }, { UiState.Failed(it.message ?: "The statement couldn't be read.") })
    }

    fun changeAccount(accountId: Long?) { lastUri?.let { load(it, accountId) } }

    fun apply(includeUncertain: Boolean, addLines: Set<Int>) = viewModelScope.launch {
        val p = (state.value as? UiState.Ready)?.preview ?: return@launch
        state.value = runCatching { repo.commitStatement(p, includeUncertain, addLines) }.fold(
            { id -> UiState.Applied(id, p.result.confident.size + if (includeUncertain) p.result.uncertain.count { it.txn.currency == "INR" } else 0, addLines.size) },
            { e -> UiState.Failed(e.message ?: "The statement couldn't be applied. Nothing was changed.") })
    }

    fun undo(importId: Long) = viewModelScope.launch { state.value = UiState.Undone(repo.undoStatement(importId)) }
    fun reset() { state.value = UiState.Idle }
}
