package com.moneylens.core

/** A user-defined classification rule: IF all conditions match THEN apply actions. */
data class Rule(
    val id: Long,
    val name: String,
    val priority: Int,                  // lower number runs first; first matching action per field wins
    val conditions: List<Condition>,
    val actions: Actions,
    val enabled: Boolean = true,
) {
    data class Condition(val field: Field, val op: Op, val value: String)

    enum class Field { MERCHANT, SENDER, INSTITUTION, ACCOUNT, AMOUNT, DIRECTION, REFERENCE, UPI_ID, METHOD }
    enum class Op { CONTAINS, EQUALS, STARTS_WITH, GREATER_THAN, LESS_THAN, BETWEEN }

    data class Actions(
        val categoryId: String? = null,
        val eventType: EventType? = null,
        val renameMerchant: String? = null,
        val context: String? = null,
        val tags: Set<String> = emptySet(),
        val flagForReview: Boolean = false,
    )

    /** Facts a rule can test. */
    data class Facts(
        val merchant: String?,
        val sender: String?,
        val institution: String?,
        val accountMask: String?,
        val amountMinor: Long,
        val direction: Direction,
        val reference: String?,
        val upiId: String?,
        val method: PaymentMethod,
    )

    fun matches(f: Facts): Boolean = enabled && conditions.isNotEmpty() && conditions.all { c -> test(c, f) }

    private fun test(c: Condition, f: Facts): Boolean {
        val v = c.value.trim()
        fun text(s: String?): Boolean {
            val t = s?.lowercase() ?: return false
            val x = v.lowercase()
            return when (c.op) {
                Op.CONTAINS -> t.contains(x)
                Op.EQUALS -> t == x
                Op.STARTS_WITH -> t.startsWith(x)
                else -> false
            }
        }
        return when (c.field) {
            Field.MERCHANT -> text(f.merchant)
            Field.SENDER -> text(f.sender)
            Field.INSTITUTION -> text(f.institution)
            Field.ACCOUNT -> text(f.accountMask)
            Field.REFERENCE -> text(f.reference)
            Field.UPI_ID -> text(f.upiId)
            Field.METHOD -> text(f.method.name)
            Field.DIRECTION -> f.direction.name.equals(v, true)
            Field.AMOUNT -> {
                fun m(s: String) = Money.parseMinor(s.replace("₹", "").trim())
                when (c.op) {
                    Op.GREATER_THAN -> m(v)?.let { f.amountMinor > it } ?: false
                    Op.LESS_THAN -> m(v)?.let { f.amountMinor < it } ?: false
                    Op.EQUALS -> m(v)?.let { f.amountMinor == it } ?: false
                    Op.BETWEEN -> {
                        val parts = v.split("-", "..", ",").mapNotNull { m(it) }
                        parts.size == 2 && f.amountMinor in minOf(parts[0], parts[1])..maxOf(parts[0], parts[1])
                    }
                    else -> false
                }
            }
        }
    }

    companion object {
        /** Serialises to a compact line format stored in the database (no JSON library needed). */
        fun encodeConditions(list: List<Condition>): String =
            list.joinToString("\u001E") { "${it.field}\u001F${it.op}\u001F${it.value}" }

        fun decodeConditions(s: String): List<Condition> =
            s.split("\u001E").filter { it.isNotBlank() }.mapNotNull { row ->
                val p = row.split("\u001F")
                if (p.size != 3) null else try {
                    Condition(Field.valueOf(p[0]), Op.valueOf(p[1]), p[2])
                } catch (e: IllegalArgumentException) { null }
            }
    }
}
