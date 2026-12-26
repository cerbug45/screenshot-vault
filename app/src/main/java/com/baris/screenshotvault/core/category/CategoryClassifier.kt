package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.Category

/**
 * Deterministic keyword scoring of recognised text, Turkish and English. Each term counts once, however often it
 * appears. A category needs [MIN_SCORE] points, so one ordinary word is never enough; ties go to the category listed
 * first in [rules]. Text and terms are normalised like the search index (case, Turkish i, accents).
 *
 * A term ending in `*` also matches longer words, which covers Turkish suffixes ("sipariş*" matches "siparişiniz").
 */
object CategoryClassifier {
    const val MIN_SCORE = 3
    private const val MAX_CHARS = 20_000

    private class Term(val words: List<String>, val prefix: Boolean, val weight: Int)

    private fun terms(strong: String, medium: String, weak: String): List<Term> =
        listOf(strong to 3, medium to 2, weak to 1).flatMap { (list, weight) ->
            list.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                .map { Term(SearchText.tokenize(it.removeSuffix("*")), it.endsWith("*"), weight) }
        }

    private val rules: List<Pair<Category, List<Term>>> = listOf(
        Category.RECEIPTS to terms(
            strong = "e-fatura, e-arşiv, fatura no, vergi dairesi, toplam kdv, kdv dahil, ödeme fişi, satış fişi, " +
                "fatura tutarı, son ödeme tarihi, invoice number, tax invoice, amount due, payment receipt",
            medium = "fatura*, kdv, dekont*, makbuz*, invoice*, receipt*, subtotal, vkn",
            weak = "toplam, tutar, total, vat, nakit, cash, ödeme*, payment",
        ),
        Category.SHOPPING to terms(
            strong = "sepete ekle, sepetim, sepetiniz, sipariş özeti, kargoya verildi, ücretsiz kargo, add to cart, " +
                "add to basket, buy now, your order, free shipping, order summary, trendyol, hepsiburada",
            medium = "sipariş*, sepet*, kargo*, indirim*, kupon*, checkout, discount*, coupon*, shipping, delivery",
            weak = "fiyat*, price, satıcı*, seller, ürün*, product*, stok, stock, sale, amazon",
        ),
        Category.TRAVEL to terms(
            strong = "boarding pass, biniş kartı, uçuş no, flight number, check-in, rezervasyon onayı, " +
                "booking confirmation, pnr, departure, arrivals",
            medium = "uçuş*, flight*, havalimanı*, airport, otel*, hotel*, rezervasyon*, reservation*, booking*, " +
                "bilet*, ticket*, gate, terminal, peron, sefer*",
            weak = "kalkış, varış, koltuk, seat, yolcu*, passenger*, tatil*, trip, tur",
        ),
        Category.FOOD to terms(
            strong = "malzemeler, yapılışı, yemek tarifi, pişirme süresi, ingredients, preheat the oven, recipe, " +
                "yemeksepeti",
            medium = "tarif, tarifi, tarifler, tarifleri, yemek kaşığı, çay kaşığı, su bardağı, tablespoon*, teaspoon*, fırın*, restoran*, " +
                "restaurant*, menü",
            weak = "yemek*, pişir*, tavuk, soğan, domates, flour, sugar, butter, bake, cook, cooked, cooking, kalori, pizza, burger",
        ),
        Category.SOCIAL to terms(
            strong = "retweet, takipçi*, followers, following, instagram, tiktok, whatsapp, gönderiyi beğen, " +
                "yorum ekle, add a comment, liked by",
            medium = "beğeni*, likes, takip et, follow, repost*, yorum*, comments, twitter, facebook, youtube, " +
                "abone*, subscribe*, hikaye*",
            weak = "paylaş*, share, reply, yanıtla, mesaj*, message*, story",
        ),
        Category.WORK_EDUCATION to terms(
            strong = "toplantı daveti, ders programı, sınav sonucu, meeting invite, join meeting, assignment due, " +
                "homework, ödev teslim",
            medium = "toplantı*, meeting*, sınav*, exam, exams, examination*, ödev*, assignment*, ders*, lecture*, üniversite*, " +
                "university, deadline, proje*, project*, syllabus",
            weak = "okul*, school, öğrenci*, student*, rapor*, report*, ajanda, agenda, ofis, office, course, kurs*",
        ),
        Category.DOCUMENTS to terms(
            strong = "kimlik kartı, sözleşme*, dilekçe*, resmi gazete, e-devlet, nüfus müdürlüğü, " +
                "terms and conditions, this agreement, certificate of, sertifika*",
            medium = "başvuru*, belge*, noter*, taahhütname, contract*, agreement*, certificate*, application form, " +
                "policy, poliçe*",
            weak = "imza*, signature, tarih, madde, section, müdürlüğü, başkanlığı",
        ),
        Category.TECHNOLOGY to terms(
            strong = "stack trace, nullpointerexception, pull request, build failed, software update, " +
                "yazılım güncellemesi, npm install, git commit, gradle",
            medium = "exception*, error code, hata kodu, github, android, linux, windows, python, kotlin, " +
                "javascript, api, server, sunucu*, wifi, bluetooth, firmware",
            weak = "error, hata*, update, güncelle*, ayarlar, settings, app, uygulama*, software, yazılım*, code",
        ),
    )

    fun classify(text: String): Category {
        val words = SearchText.tokenize(text.take(MAX_CHARS))
        if (words.isEmpty()) return Category.OTHER
        val positions = HashMap<String, MutableList<Int>>()
        words.forEachIndexed { index, word -> positions.getOrPut(word) { mutableListOf() }.add(index) }

        var best = Category.OTHER
        var bestScore = MIN_SCORE - 1
        for ((category, terms) in rules) {
            val score = terms.sumOf { if (matches(words, positions, it)) it.weight else 0 }
            if (score > bestScore) {
                best = category
                bestScore = score
            }
        }
        return best
    }

    private fun matches(words: List<String>, positions: Map<String, List<Int>>, term: Term): Boolean {
        if (term.words.size == 1) {
            val word = term.words[0]
            return if (term.prefix) positions.keys.any { it.startsWith(word) } else word in positions
        }
        return positions[term.words[0]].orEmpty().any { start ->
            term.words.indices.all { offset ->
                val actual = words.getOrNull(start + offset) ?: return@all false
                val expected = term.words[offset]
                if (term.prefix && offset == term.words.lastIndex) actual.startsWith(expected) else actual == expected
            }
        }
    }
}
