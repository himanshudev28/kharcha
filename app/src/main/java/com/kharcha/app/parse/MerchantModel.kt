package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln

/**
 * Feature extraction shared with tools/categorizer/features.py. Any change here must be made
 * there too (MerchantModelTest checks known hashes).
 */
object MerchantFeatures {
    const val BITS = 20
    private const val MASK = (1 shl BITS) - 1
    private val splitAlnum = Regex("(?<=[a-z])(?=[0-9])|(?<=[0-9])(?=[a-z])")
    private val nonAlnum = Regex("[^a-z0-9]+")

    fun fnv1a(s: String): Int {
        var h = 0x811C9DC5.toInt()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toInt() and 0xFF)
            h *= 0x01000193
        }
        return h
    }

    fun tokens(name: String?, vpa: String?): List<String> {
        val out = LinkedHashSet<String>()
        for (raw in arrayOf(name.orEmpty(), vpa.orEmpty())) {
            var s = raw.lowercase()
            if ('@' in s) s = s.substringBefore('@')
            s = splitAlnum.replace(s, " ")
            s = nonAlnum.replace(s, " ")
            for (t0 in s.split(' ')) {
                if (t0.isEmpty()) continue
                val t = if (t0.all { it.isDigit() }) (if (t0.length >= 8) "#long" else "#num") else t0
                out += t
            }
        }
        return out.toList()
    }

    fun features(name: String?, vpa: String?): List<String> {
        val toks = tokens(name, vpa)
        val f = ArrayList<String>(toks.size * 24)
        toks.forEachIndexed { i, t ->
            f += "w:$t"
            if (!t.startsWith("#")) {
                val w = "<$t>"
                for (n in 3..5) for (j in 0..w.length - n) f += "c:" + w.substring(j, j + n)
            }
            if (i + 1 < toks.size) f += "b:${t}_${toks[i + 1]}"
        }
        if (toks.isEmpty()) f += "empty"
        return f
    }

    fun hashed(name: String?, vpa: String?): IntArray =
        features(name, vpa).map { fnv1a(it) and MASK }.distinct().toIntArray()
}

/**
 * Tiny offline merchant → category classifier (binary Naive Bayes over hashed word and
 * character n-gram features), trained by tools/categorizer/train.py. ~0.1 ms per name,
 * no native code, no network. [learn] folds the user's own corrections in, in memory.
 */
class MerchantModel private constructor(
    private val classes: Array<Category?>,
    private val doc: IntArray,
    private val tot: IntArray,
    private val alpha: Float,
    val threshold: Float,
    private val temperature: Float,
    private val vocab: Int,
    private val hashes: IntArray,
    private val offsets: IntArray,
    private val entryClass: ByteArray,
    private val entryCount: ShortArray,
) {
    data class Prediction(val category: Category, val confidence: Float)

    private val k = classes.size
    private val extra = HashMap<Int, IntArray>()
    private val extraDoc = IntArray(k)
    private val extraTot = IntArray(k)

    @Synchronized
    fun learn(name: String?, vpa: String?, category: Category, weight: Int = 3) {
        val c = classes.indexOf(category)
        if (c < 0) return
        extraDoc[c] += weight
        for (h in MerchantFeatures.hashed(name, vpa)) {
            extra.getOrPut(h) { IntArray(k) }[c] += weight
            extraTot[c] += weight
        }
    }

    @Synchronized
    fun predict(name: String?, vpa: String?): Prediction? {
        if (name.isNullOrBlank() && vpa.isNullOrBlank()) return null
        val n = doc.sum() + extraDoc.sum()
        val den = DoubleArray(k) { ln(tot[it] + extraTot[it] + alpha.toDouble() * (vocab + extra.size)) }
        val s = DoubleArray(k) { ln((doc[it] + extraDoc[it] + 1.0) / (n + k)) }
        val counts = IntArray(k)
        var known = 0
        for (h in MerchantFeatures.hashed(name, vpa)) {
            counts.fill(0)
            val i = hashes.binarySearch(h)
            var seen = false
            if (i >= 0) {
                for (e in offsets[i] until offsets[i + 1]) counts[entryClass[e].toInt() and 0xFF] += entryCount[e].toInt() and 0xFFFF
                seen = true
            }
            extra[h]?.let { x -> for (c in 0 until k) counts[c] += x[c]; seen = true }
            if (!seen) continue
            known++
            for (c in 0 until k) s[c] += ln(counts[c] + alpha.toDouble()) - den[c]
        }
        if (known == 0) return null
        var best = 0
        for (c in 1 until k) if (s[c] > s[best]) best = c
        // Temperature-scaled softmax (fitted on validation data): raw Naive Bayes is overconfident.
        var z = 0.0
        for (c in 0 until k) z += exp((s[c] - s[best]) / temperature)
        val cat = classes[best] ?: return null
        return Prediction(cat, (1.0 / z).toFloat())
    }

    /**
     * Confident prediction, or null when unsure. May return [Category.OTHER]: the model was
     * trained on generic names ("X Enterprises", payment gateways, QR ids) and can say "can't tell".
     */
    fun confident(name: String?, vpa: String?): Category? =
        predict(name, vpa)?.takeIf { it.confidence >= threshold }?.category

    companion object {
        fun load(input: InputStream): MerchantModel {
            val buf = ByteBuffer.wrap(input.use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { buf.get(it) }
            require(String(magic) == "KCM2") { "Not a merchant model" }
            val k = buf.int
            val classes = arrayOfNulls<Category>(k)
            val doc = IntArray(k)
            val tot = IntArray(k)
            for (c in 0 until k) {
                val name = ByteArray(buf.get().toInt() and 0xFF).also { buf.get(it) }.toString(Charsets.UTF_8)
                classes[c] = Category.entries.firstOrNull { it.name == name }
                doc[c] = buf.int
                tot[c] = buf.int
            }
            val alpha = buf.float
            val threshold = buf.float
            val temperature = buf.float
            val vocab = buf.int
            val nf = buf.int
            val hashes = IntArray(nf) { buf.int }
            val offsets = IntArray(nf + 1)
            for (i in 0 until nf) offsets[i + 1] = offsets[i] + (buf.get().toInt() and 0xFF)
            val ne = offsets[nf]
            val cls = ByteArray(ne).also { buf.get(it) }
            val cnt = ShortArray(ne) { buf.short }
            return MerchantModel(classes, doc, tot, alpha, threshold, temperature, vocab, hashes, offsets, cls, cnt)
        }
    }
}
