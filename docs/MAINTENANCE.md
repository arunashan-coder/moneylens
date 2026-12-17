# Maintenance guide: adding banks and SMS formats

> **RupeeThread** is the product formerly called MoneyLens. Internal identifiers (package `com.moneylens.app`, database `moneylens.db`, Keystore aliases, `.mlbackup` files) keep their original names so existing installs upgrade in place. See docs/brand/BRANDING_CHANGE_REPORT.md.

All parsing logic lives in `core/` and can be changed and tested without a phone.

## Add a new institution
Edit `core/src/main/kotlin/com/moneylens/core/Institutions.kt` and add one line:

```kotlin
Institution("RBL Bank", listOf("RBLBNK"), listOf("rbl bank"), Institution.Kind.BANK),
```
- `headers`: the 6-character DLT code in the sender ID (`VM-RBLBNK` → `RBLBNK`).
- `bodyNames`: lowercase names that appear in the text.

## Teach a new message format
1. Add an anonymised example to `core/src/test/kotlin/com/moneylens/core/Corpus.kt` with the expected amount, direction, account digits, merchant and reference. Replace real names, account digits and references with invented ones.
2. Push. The CI run shows whether the generic parser already handles it.
3. If not, either extend a pattern in `GenericIndianParser` (counterparty, reference, amount) or write an institution-specific parser:

```kotlin
object RblParser : SmsParser {
    override val id = "rbl"; override val version = 1
    override fun canHandle(sender: Institutions.SenderInfo, body: String) = sender.institution?.name == "RBL Bank"
    override fun parse(sms: RawSms, sender: Institutions.SenderInfo): ParsedTransaction? { /* ... */ }
}
// register once at startup: ParserRegistry.register(RblParser)
```
Specific parsers run before the generic one; return `null` to fall back.

4. Bump `version` when behaviour changes; each stored transaction records the parser version that produced it.

## Teach a merchant
Add to `Merchants.known` with patterns, category, counterparty type and, where relevant, an event type (e.g. a lender → `DEBT_REPAYMENT`). Prefer under-claiming: "Google Play" stays "Digital services" unless the text names the service.

## Rules for safe changes
- Never use floating point for money.
- Never turn an uncertain duplicate into an automatic merge.
- Add a test for every bug fixed.
- Database schema changes need a Room `Migration` and a version bump; never enable destructive migration.
