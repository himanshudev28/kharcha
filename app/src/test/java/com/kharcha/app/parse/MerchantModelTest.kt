package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MerchantModelTest {
    private val model by lazy { MerchantModel.load(File("src/main/assets/merchant_model.bin").inputStream()) }

    /** Values computed by tools/categorizer/features.py: the two implementations must agree exactly. */
    @Test fun featureHashingMatchesPython() {
        assertEquals(267222756, MerchantFeatures.fnv1a("w:kirana"))
        assertEquals(-916200860, MerchantFeatures.fnv1a("c:<ki"))
        assertEquals(1297619539, MerchantFeatures.fnv1a("b:sai_medicos"))
        assertEquals(513665217, MerchantFeatures.fnv1a("é"))
        assertEquals(listOf("shree", "balaji", "kirana", "stores", "#num"), MerchantFeatures.tokens("SHREE BALAJI KIRANA STORES", "balaji.kirana99@ybl"))
        assertEquals(listOf("#long"), MerchantFeatures.tokens("9876543210@ybl", null))
        val h = MerchantFeatures.hashed("Sai Medicos", null).sorted()
        assertEquals(27, h.size)
        assertEquals(13967843L, h.sumOf { it.toLong() })
    }

    @Test fun learnsFromCorrections() {
        val name = "Zqxv Wplk Junction"
        model.learn(name, null, Category.HEALTH, weight = 20)
        assertEquals(Category.HEALTH, model.predict(name, null)?.category)
    }

    private data class Row(val name: String, val cat: Category, val kind: String)

    private fun txnFor(name: String): ParsedTxn {
        val vpa = name.takeIf { '@' in it }?.lowercase()
        val clean = MerchantCleaner.clean(if (vpa != null) null else name)
        val merchant = clean.display ?: vpa?.let { MerchantCleaner.fromVpa(it) }
        return ParsedTxn(100_00, TxnType.DEBIT, merchant, vpa ?: clean.vpa, "HDFC", "1234", Channel.UPI, null, null)
    }

    /**
     * Honest evaluation on hand-written names the training data never saw. "Other" counts as
     * abstaining. The model must add coverage without making the app noticeably less precise.
     */
    /** Holdout 1 was used once for error analysis, so it is slightly optimistic now. */
    @Test fun holdoutEvaluation() = evaluate("merchant_holdout.tsv", minRows = 300)

    /** Holdout 2: written independently after the model was tuned; never used for tuning. */
    @Test fun freshHoldoutEvaluation() = evaluate("merchant_holdout2.tsv", minRows = 200)

    private fun evaluate(file: String, minRows: Int) {
        println("EVAL ==== $file")
        val rows = File("src/test/resources/$file").readLines().mapNotNull { l ->
            val p = l.split('\t')
            if (p.size < 3) null else Row(p[0], Category.of(p[1].trim()), p[2].trim())
        }
        assertTrue("holdout too small", rows.size > minRows)

        fun score(label: String, f: (ParsedTxn) -> Category): Triple<Double, Double, Double> {
            var correct = 0; var answered = 0; var answeredRight = 0; var answerable = 0; var answeredAnswerable = 0
            val byKind = HashMap<String, IntArray>()
            for (r in rows) {
                val c = f(txnFor(r.name))
                val ok = c == r.cat
                if (ok) correct++
                if (r.cat != Category.OTHER) { answerable++; if (c != Category.OTHER) answeredAnswerable++ }
                if (c != Category.OTHER) { answered++; if (ok) answeredRight++ }
                byKind.getOrPut(r.kind) { IntArray(2) }.let { it[0]++; if (ok) it[1]++ }
            }
            val acc = correct.toDouble() / rows.size
            val prec = answeredRight.toDouble() / maxOf(answered, 1)
            val cov = answeredAnswerable.toDouble() / maxOf(answerable, 1)
            println(
                "EVAL %-14s accuracy %.3f | precision %.3f | coverage %.3f | %s".format(
                    label, acc, prec, cov, byKind.entries.sortedBy { it.key }.joinToString { "${it.key} ${it.value[1]}/${it.value[0]}" },
                ),
            )
            return Triple(acc, prec, cov)
        }

        val rules = score("rules only") { Categorizer.categorize(it) }
        val both = score("rules + model") { Categorizer.categorize(it, model = model) }
        for (t in listOf(0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 0.95f)) {
            score("model@%.2f".format(t)) { p ->
                val c = Categorizer.categorize(p)
                if (c != Category.OTHER && c != Category.PEOPLE) c
                else model.predict(p.merchant, p.vpa)?.takeIf { it.confidence >= t }?.category ?: c
            }
        }
        // Ship only if it helps: more right answers overall, precision still high.
        assertTrue("model must improve accuracy", both.first > rules.first + 0.05)
        assertTrue("precision with model too low: ${both.second}", both.second >= 0.85)
    }
}
