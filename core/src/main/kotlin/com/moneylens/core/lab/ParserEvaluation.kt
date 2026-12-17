package com.moneylens.core.lab

import com.moneylens.core.Classifier
import com.moneylens.core.Direction
import com.moneylens.core.EventType
import com.moneylens.core.Institutions
import com.moneylens.core.MessageKind
import com.moneylens.core.ParserRegistry
import com.moneylens.core.PaymentMethod
import com.moneylens.core.RawSms
import java.io.File
import java.util.Locale

/**
 * Parser Lab engine: loads labelled SMS fixtures, runs them through the real parsing pipeline, and
 * measures detection precision/recall, exact amount extraction, field accuracy and classification
 * accuracy separately. Used by the unit tests (regression gate) and by the `parserLab` Gradle task.
 *
 * Fixture files are tab-separated (see test resources `parser-fixtures/`). Fixtures must be
 * synthetic or anonymised: never real people's messages.
 */
object ParserEvaluation {

    data class Fixture(
        val id: String, val institution: String, val segment: String, val sender: String,
        val kind: MessageKind, val amountMinor: Long?, val direction: Direction?, val mask: String?,
        val method: PaymentMethod?, val event: EventType?, val merchantContains: String?, val body: String,
        val file: String,
    ) {
        val expectsTransaction: Boolean get() = kind == MessageKind.TRANSACTION
    }

    data class Result(
        val fixture: Fixture,
        val actualKind: MessageKind,
        val detected: Boolean,
        val problems: List<String>,
        val amountOk: Boolean?, val directionOk: Boolean?, val maskOk: Boolean?, val methodOk: Boolean?,
        val merchantOk: Boolean?, val eventOk: Boolean?,
        val registryInstitution: String?,
    ) {
        val passed: Boolean get() = problems.isEmpty()
    }

    data class Ratio(val ok: Int, val total: Int) {
        fun pct(): String = if (total == 0) "n/a" else String.format(Locale.ROOT, "%.1f%%", 100.0 * ok / total)
        override fun toString() = "$ok / $total (${pct()})"
    }

    data class Report(val results: List<Result>) {
        private val txn = results.filter { it.fixture.expectsTransaction }
        private val neg = results.filter { !it.fixture.expectsTransaction }
        val truePositives = txn.count { it.detected }
        val falseNegatives = txn.count { !it.detected }
        val falsePositives = neg.count { it.detected }
        val trueNegatives = neg.count { !it.detected }
        val precision = Ratio(truePositives, truePositives + falsePositives)
        val recall = Ratio(truePositives, truePositives + falseNegatives)
        fun field(sel: (Result) -> Boolean?) = results.mapNotNull(sel).let { Ratio(it.count { b -> b }, it.size) }
        val amount = field { it.amountOk }
        val direction = field { it.directionOk }
        val mask = field { it.maskOk }
        val method = field { it.methodOk }
        val merchant = field { it.merchantOk }
        val event = field { it.eventOk }
        val nonTransactionKind = Ratio(neg.count { it.actualKind == it.fixture.kind }, neg.size)
        val passed = Ratio(results.count { it.passed }, results.size)
    }

    // ------------------------------------------------------------------ loading

    fun parse(text: String, file: String): List<Fixture> = text.lineSequence()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .mapIndexed { i, line ->
            val c = line.split('\t')
            require(c.size == 12) { "$file line ${i + 1}: expected 12 tab-separated columns, found ${c.size}" }
            fun opt(s: String): String? = s.trim().takeIf { it.isNotEmpty() && it != "-" }
            Fixture(
                id = c[0].trim(), institution = c[1].trim(), segment = c[2].trim(), sender = c[3].trim(),
                kind = MessageKind.valueOf(c[4].trim()),
                amountMinor = opt(c[5])?.toLong(),
                direction = opt(c[6])?.let { Direction.valueOf(it) },
                mask = opt(c[7]),
                method = opt(c[8])?.let { PaymentMethod.valueOf(it) },
                event = opt(c[9])?.let { EventType.valueOf(it) },
                merchantContains = opt(c[10]),
                body = c[11].replace("\\n", "\n"),
                file = file,
            )
        }.toList()

    fun loadDir(dir: File): List<Fixture> = (dir.listFiles { f -> f.name.endsWith(".tsv") } ?: emptyArray())
        .sortedBy { it.name }
        .flatMap { parse(it.readText(), it.name) }
        .also { all ->
            val dup = all.groupBy { it.id }.filter { it.value.size > 1 }.keys
            require(dup.isEmpty()) { "Duplicate fixture ids: $dup" }
        }

    // ------------------------------------------------------------------ running

    fun run(fixtures: List<Fixture>, receivedAt: Long, classifier: Classifier = Classifier(Classifier.Settings(ownerNames = listOf("Arun Test")))): Report =
        Report(fixtures.map { evaluate(it, receivedAt, classifier) })

    fun evaluate(f: Fixture, receivedAt: Long, classifier: Classifier): Result {
        val sms = RawSms(f.sender, f.body, receivedAt)
        val out = ParserRegistry.process(sms)
        val kind = when (out) {
            is ParserRegistry.Outcome.Transaction -> MessageKind.TRANSACTION
            is ParserRegistry.Outcome.Ignored -> out.kind
            is ParserRegistry.Outcome.Unparsed -> out.kind
            is ParserRegistry.Outcome.Info -> out.kind
        }
        val registry = Institutions.identify(f.sender, f.body).institution?.name
        val problems = ArrayList<String>()
        var amountOk: Boolean? = null; var directionOk: Boolean? = null; var maskOk: Boolean? = null
        var methodOk: Boolean? = null; var merchantOk: Boolean? = null; var eventOk: Boolean? = null
        val detected = out is ParserRegistry.Outcome.Transaction
        if (f.expectsTransaction) {
            if (out !is ParserRegistry.Outcome.Transaction) {
                problems += "not detected as a transaction (pipeline said $kind${if (out is ParserRegistry.Outcome.Unparsed) ": " + out.reason else ""})"
            } else {
                val p = out.parsed
                if (f.amountMinor != null) { amountOk = p.amountMinor == f.amountMinor; if (!amountOk) problems += "amount ${p.amountMinor} expected ${f.amountMinor}" }
                if (f.id.endsWith("-usd")) { amountOk = p.currency == "USD"; if (!amountOk) problems += "currency ${p.currency} expected USD (foreign amount must not be read as rupees)" }
                if (f.direction != null) { directionOk = p.direction == f.direction; if (!directionOk) problems += "direction ${p.direction} expected ${f.direction}" }
                if (f.mask != null) { maskOk = p.accountMask == f.mask; if (!maskOk) problems += "account ${p.accountMask} expected ${f.mask}" }
                if (f.method != null) { methodOk = p.method == f.method; if (!methodOk) problems += "method ${p.method} expected ${f.method}" }
                if (f.merchantContains != null) {
                    merchantOk = p.merchantRaw?.contains(f.merchantContains, ignoreCase = true) == true
                    if (!merchantOk) problems += "merchant '${p.merchantRaw}' lacks '${f.merchantContains}'"
                }
                if (f.event != null) {
                    val cl = classifier.classify(p)
                    eventOk = cl.eventType == f.event
                    if (!eventOk) problems += "classified ${cl.eventType} expected ${f.event}"
                }
            }
        } else {
            if (detected) problems += "FALSE POSITIVE: ${f.kind} message recorded as a transaction"
            else if (kind != f.kind) problems += "kind $kind expected ${f.kind}"
        }
        return Result(f, kind, detected, problems, amountOk, directionOk, maskOk, methodOk, merchantOk, eventOk, registry)
    }

    // ------------------------------------------------------------------ reporting

    fun markdown(r: Report, title: String = "Parser precision and recall"): String = buildString {
        appendLine("# $title")
        appendLine()
        appendLine("Fixtures: ${r.results.size} (${r.results.count { it.fixture.expectsTransaction }} transactions, ${r.results.count { !it.fixture.expectsTransaction }} non-transactions). Synthetic messages only.")
        appendLine()
        appendLine("| Metric | Result |")
        appendLine("|---|---|")
        appendLine("| Detection precision (recorded transactions that really are transactions) | ${r.precision} |")
        appendLine("| Detection recall (transactions that were recorded) | ${r.recall} |")
        appendLine("| False positives (non-transactions recorded) | ${r.falsePositives} |")
        appendLine("| Exact amount extraction | ${r.amount} |")
        appendLine("| Direction (debit/credit) | ${r.direction} |")
        appendLine("| Account / card digits | ${r.mask} |")
        appendLine("| Payment method | ${r.method} |")
        appendLine("| Merchant / counterparty | ${r.merchant} |")
        appendLine("| Classification (event type) | ${r.event} |")
        appendLine("| Non-transaction type (OTP, promo, reminder…) | ${r.nonTransactionKind} |")
        appendLine("| Fixtures fully passing | ${r.passed} |")
        appendLine()
        appendLine("Field accuracies are measured only on transactions that were detected and whose fixture labels that field.")
        appendLine()
        appendLine("## Institution compatibility matrix")
        appendLine()
        appendLine("Support is claimed only from fixture results. Being named in the registry is not support.")
        appendLine()
        appendLine("| Institution | Segment | In registry | Fixtures | Passing | Status |")
        appendLine("|---|---|---|---|---|---|")
        r.results.groupBy { it.fixture.institution }.toSortedMap().forEach { (inst, rs) ->
            val pass = rs.count { it.passed }
            val inRegistry = rs.any { it.registryInstitution?.equals(inst, ignoreCase = true) == true }
            val status = when {
                pass == rs.size && rs.size >= 3 -> "Passing on synthetic fixtures"
                pass == rs.size -> "Passing (too few fixtures to claim support)"
                pass > 0 -> "Partial"
                else -> "Failing"
            }
            appendLine("| $inst | ${rs.map { it.fixture.segment }.distinct().joinToString("/")} | ${if (inRegistry) "yes" else "no"} | ${rs.size} | $pass | $status |")
        }
        val failing = r.results.filter { !it.passed }
        appendLine()
        appendLine("## Failed fixtures (${failing.size})")
        appendLine()
        if (failing.isEmpty()) appendLine("None.")
        failing.forEach { appendLine("- `${it.fixture.id}` (${it.fixture.file}): ${it.problems.joinToString("; ")}") }
    }

    fun json(r: Report): String {
        fun ratio(x: Ratio) = mapOf("ok" to x.ok, "total" to x.total)
        return Json.value(mapOf(
            "fixtures" to r.results.size,
            "precision" to ratio(r.precision), "recall" to ratio(r.recall), "falsePositives" to r.falsePositives,
            "amountExact" to ratio(r.amount), "direction" to ratio(r.direction), "mask" to ratio(r.mask), "method" to ratio(r.method),
            "merchant" to ratio(r.merchant), "eventType" to ratio(r.event), "nonTransactionKind" to ratio(r.nonTransactionKind),
            "fullyPassing" to ratio(r.passed),
            "byInstitution" to r.results.groupBy { it.fixture.institution }.mapValues { (_, rs) -> mapOf("fixtures" to rs.size, "passing" to rs.count { it.passed }) },
            "failures" to r.results.filter { !it.passed }.map { mapOf("id" to it.fixture.id, "problems" to it.problems) },
        ))
    }

    /** Ids that passed in the baseline but fail now. */
    fun regressions(r: Report, baselinePassing: Set<String>): List<Result> =
        r.results.filter { it.fixture.id in baselinePassing && !it.passed }

    fun baselineOf(r: Report): String = r.results.filter { it.passed }.map { it.fixture.id }.sorted().joinToString("\n", postfix = "\n")
}

/** Command-line entry for the Parser Lab: `./gradlew :core:parserLab` (optional args: fixtures dir, report file, baseline file). */
object ParserLabCli {
    @JvmStatic fun main(args: Array<String>) {
        val dir = File(args.getOrElse(0) { "core/src/test/resources/parser-fixtures" })
        val out = File(args.getOrElse(1) { "core/build/reports/parser/parser-lab.md" })
        val baseline = File(args.getOrElse(2) { File(dir, "baseline.txt").path })
        val fixtures = ParserEvaluation.loadDir(dir)
        val received = java.time.LocalDateTime.of(2026, 12, 1, 10, 0).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()
        val report = ParserEvaluation.run(fixtures, received)
        val md = StringBuilder(ParserEvaluation.markdown(report))
        if (baseline.exists()) {
            val base = baseline.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
            val reg = ParserEvaluation.regressions(report, base)
            val newly = report.results.filter { it.passed && it.fixture.id !in base }
            md.appendLine().appendLine("## Compared with baseline").appendLine()
            md.appendLine("Regressions (passed before, fail now): ${if (reg.isEmpty()) "none" else reg.joinToString { it.fixture.id }}")
            md.appendLine().appendLine("Newly passing: ${if (newly.isEmpty()) "none" else newly.joinToString { it.fixture.id }}")
        }
        out.parentFile?.mkdirs()
        out.writeText(md.toString())
        println(md)
    }
}
