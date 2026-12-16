package com.moneylens.app

import com.moneylens.app.data.DemoData
import com.moneylens.app.ingest.Redactor
import com.moneylens.core.Classifier
import com.moneylens.core.EventType
import com.moneylens.core.Ledger
import com.moneylens.core.MessageKind
import com.moneylens.core.ParserRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogicTest {
    @Test fun redactorMasksPhonesAndOtpsButKeepsReferences() {
        val out = Redactor.redact("Call 9876543210. OTP 482913. Ref 434512345678 for Rs 500")
        assertFalse(out.contains("9876543210"))
        assertTrue(out.contains("3210"))
        assertFalse(out.contains("482913"))
        assertTrue(out.contains("434512345678"))
        assertTrue(out.contains("Rs 500"))
    }

    @Test fun allDemoMessagesParseAndCardSettlementIsNotSpending() {
        val msgs = DemoData.messages()
        val outcomes = msgs.map { ParserRegistry.process(it) }
        val failed = msgs.zip(outcomes).filter { it.second !is ParserRegistry.Outcome.Transaction }
        assertTrue("Unparsed demo: " + failed.joinToString { it.first.body.take(60) + " -> " + it.second }, failed.isEmpty())
        val classes = outcomes.map { Classifier().classify((it as ParserRegistry.Outcome.Transaction).parsed) }
        assertTrue(classes.any { it.eventType == EventType.CARD_SETTLEMENT })
        assertTrue(classes.any { it.eventType == EventType.INVESTMENT })
        assertTrue(classes.any { it.eventType == EventType.REFUND })
        assertEquals(MessageKind.TRANSACTION, com.moneylens.core.MessageClassifier.classify(msgs.first().body))
        assertEquals(0L, Ledger.trialBalance(emptyList()))
    }
}
