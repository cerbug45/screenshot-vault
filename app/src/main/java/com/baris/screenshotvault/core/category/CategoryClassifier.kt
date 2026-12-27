package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind

/** A tag found by analysis. [key] is stored in the database and backups: never rename it. */
data class AutoTag(val key: String, val kind: TagKind, val confidence: Float)

/** A null [category] means the text does not say clearly enough. [CatalogCategory.OTHER] is never returned. */
data class TextClassification(
    val category: CatalogCategory?,
    val subcategory: Subcategory?,
    /** A score ratio from 0 to 1, not a calibrated probability. Null without a category. */
    val confidence: Float?,
    val tags: List<AutoTag>,
)

/**
 * Deterministic keyword scoring of recognised text, Turkish and English. Each term counts once, however often it
 * appears. A category needs [MIN_SCORE] points and a lead of [MIN_MARGIN] over the next one; anything closer is left
 * without a category. Text and terms are normalised like the search index (case, Turkish i, accents).
 *
 * A term ending in `*` also matches longer words, which covers Turkish suffixes ("sipariş*" matches "siparişiniz").
 */
object CategoryClassifier {
    /** Raise this whenever results can change, so that stored screenshots are analysed again. */
    const val VERSION = 1
    const val MIN_SCORE = 3
    const val MIN_MARGIN = 2
    private const val MAX_CHARS = 20_000

    private data class Term(val words: List<String>, val prefix: Boolean)
    private class Weighted(val term: Term, val weight: Int)
    private class Rule(
        val category: CatalogCategory,
        /** Every term of the category and its subcategories, once each. */
        val all: List<Weighted>,
        val subcategories: List<Pair<Subcategory, List<Weighted>>>,
    )

    private fun terms(strong: String = "", medium: String = "", weak: String = ""): List<Weighted> =
        listOf(strong to 3, medium to 2, weak to 1).flatMap { (list, weight) ->
            list.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                .map { Weighted(Term(SearchText.tokenize(it.removeSuffix("*")), it.endsWith("*")), weight) }
        }

    private fun rule(
        category: CatalogCategory,
        general: List<Weighted> = emptyList(),
        vararg subcategories: Pair<Subcategory, List<Weighted>>,
    ) = Rule(
        category,
        (general + subcategories.flatMap { it.second }).sortedByDescending { it.weight }.distinctBy { it.term },
        subcategories.toList(),
    )

    private val rules: List<Rule> = listOf(
        rule(
            CatalogCategory.SHOPPING,
            terms(medium = "indirim*, discount*", weak = "fiyat*, price, satıcı*, seller, stok, stock, sale, amazon"),
            Subcategory.SHOPPING_PRODUCT to terms(
                strong = "sepete ekle, add to cart, add to basket, buy now",
                weak = "ürün*, product*",
            ),
            Subcategory.SHOPPING_CART_ORDER to terms(
                strong = "sepetim, sepetiniz, sipariş özeti, your order, order summary, trendyol, hepsiburada",
                medium = "sipariş*, sepet*, checkout",
            ),
            Subcategory.SHOPPING_SHIPPING to terms(
                strong = "kargoya verildi, kargo takip, tracking number, out for delivery, ücretsiz kargo, free shipping",
                medium = "kargo*, shipping, delivery",
            ),
            Subcategory.SHOPPING_COUPON_DEAL to terms(
                strong = "indirim kodu, kupon kodu, promo code, coupon code",
                medium = "kupon*, coupon*",
            ),
            Subcategory.SHOPPING_WISHLIST to terms(strong = "favorilerim, istek listesi, wishlist, wish list"),
        ),
        rule(
            CatalogCategory.RECEIPTS,
            terms(
                medium = "kdv, makbuz*, receipt*, subtotal, vkn",
                weak = "toplam, tutar, total, vat, nakit, cash, ödeme*, payment",
            ),
            Subcategory.RECEIPTS_MARKET_RECEIPT to terms(
                strong = "satış fişi, ödeme fişi, toplam kdv, payment receipt",
            ),
            Subcategory.RECEIPTS_BILL to terms(
                strong = "e-fatura, e-arşiv, fatura no, fatura tutarı, son ödeme tarihi, invoice number, tax invoice, " +
                    "amount due, vergi dairesi, kdv dahil",
                medium = "fatura*, invoice*",
            ),
            Subcategory.RECEIPTS_SUBSCRIPTION to terms(
                strong = "abonelik ücreti, aboneliğiniz yenilen*, subscription renewal, your subscription",
                medium = "abonelik*, subscription*",
            ),
            Subcategory.RECEIPTS_WARRANTY to terms(strong = "garanti belgesi, warranty", medium = "garanti süresi"),
        ),
        rule(
            CatalogCategory.TRAVEL,
            terms(
                medium = "rezervasyon*, reservation*, booking*",
                weak = "yolcu*, passenger*, tatil*, trip, tur",
            ),
            Subcategory.TRAVEL_FLIGHT to terms(
                strong = "boarding pass, biniş kartı, uçuş no, flight number, pnr",
                medium = "uçuş*, flight*, havalimanı*, airport, gate",
            ),
            Subcategory.TRAVEL_ACCOMMODATION to terms(
                strong = "check-in, check-out, giriş tarihi",
                medium = "otel*, hotel*, konaklama*, hostel*",
            ),
            Subcategory.TRAVEL_TICKET_TRANSPORT to terms(
                strong = "otobüs bileti, tren bileti, train ticket, bus ticket",
                medium = "bilet*, ticket*, peron, sefer*, terminal",
                weak = "kalkış, varış, koltuk, seat, departure, arrivals",
            ),
            Subcategory.TRAVEL_MAP_LOCATION to terms(
                strong = "yol tarifi, get directions, google maps, haritalar",
                weak = "konum, location, km",
            ),
            Subcategory.TRAVEL_PLACE to terms(strong = "gezilecek yerler, places to visit, tourist attraction*"),
        ),
        rule(
            CatalogCategory.FOOD,
            terms(weak = "yemek*, kalori, pizza, burger, tavuk, soğan, domates"),
            Subcategory.FOOD_RECIPE to terms(
                strong = "malzemeler, yapılışı, yemek tarifi, pişirme süresi, ingredients, preheat the oven, recipe",
                medium = "tarifi, tarifler, tarifleri, yemek kaşığı, çay kaşığı, su bardağı, tablespoon*, teaspoon*, fırın*",
                weak = "tarif, pişir*, flour, sugar, butter, bake, cook, cooked, cooking",
            ),
            Subcategory.FOOD_RESTAURANT_MENU to terms(
                strong = "restoran menüsü, ana yemekler, main courses",
                medium = "restoran*, restaurant*, menü",
            ),
            Subcategory.FOOD_DELIVERY_ORDER to terms(
                strong = "yemeksepeti, getir yemek, yemek siparişi, food delivery",
            ),
        ),
        rule(
            CatalogCategory.SOCIAL,
            terms(medium = "beğeni*, likes, repost*, yorum*, comments", weak = "paylaş*, share, reply, yanıtla, story"),
            Subcategory.SOCIAL_POST to terms(
                strong = "retweet, gönderiyi beğen, yorum ekle, add a comment, liked by, instagram",
                medium = "twitter, facebook, hikaye*",
            ),
            Subcategory.SOCIAL_CHAT to terms(
                strong = "whatsapp, mesaj yaz, type a message, son görülme, last seen",
                weak = "mesaj*, message*",
            ),
            Subcategory.SOCIAL_PROFILE to terms(
                strong = "takipçi*, followers, following",
                medium = "takip et, follow",
            ),
            Subcategory.SOCIAL_VIDEO to terms(
                strong = "tiktok, abone ol, subscribers",
                medium = "youtube, abone, subscribe",
            ),
            Subcategory.SOCIAL_MEME to terms(strong = "me irl, nobody me, pov when"),
        ),
        rule(
            CatalogCategory.WORK_EDUCATION,
            terms(
                medium = "üniversite*, university, deadline, proje*, project*",
                weak = "okul*, school, öğrenci*, student*, rapor*, report*, ofis, office, course, kurs*",
            ),
            Subcategory.WORK_EDUCATION_MEETING to terms(
                strong = "toplantı daveti, meeting invite, join meeting",
                medium = "toplantı*, meeting*",
                weak = "ajanda, agenda",
            ),
            Subcategory.WORK_EDUCATION_LECTURE_NOTE to terms(
                strong = "ders notu, ders notları, ders programı, lecture notes, syllabus",
                medium = "ders*, lecture*",
            ),
            Subcategory.WORK_EDUCATION_EXAM_HOMEWORK to terms(
                strong = "sınav sonucu, ödev teslim, homework, assignment due",
                medium = "sınav*, exam, exams, examination*, ödev*, assignment*",
            ),
            Subcategory.WORK_EDUCATION_PRESENTATION to terms(medium = "sunum*, presentation*, slayt*"),
            Subcategory.WORK_EDUCATION_CAREER to terms(
                strong = "iş ilanı, özgeçmiş, job application, job description, curriculum vitae",
                medium = "mülakat*, interview*",
            ),
        ),
        rule(
            CatalogCategory.DOCUMENTS,
            terms(medium = "belge*, noter*", weak = "imza*, signature, tarih, madde, section, müdürlüğü, başkanlığı"),
            Subcategory.DOCUMENTS_IDENTITY to terms(
                strong = "kimlik kartı, nüfus cüzdanı, nüfus müdürlüğü, identity card, passport, pasaport*",
            ),
            Subcategory.DOCUMENTS_CONTRACT to terms(
                strong = "sözleşme*, terms and conditions, this agreement",
                medium = "taahhütname, contract*, agreement*, poliçe*, policy",
            ),
            Subcategory.DOCUMENTS_OFFICIAL_LETTER to terms(strong = "dilekçe*, resmi gazete, e-devlet"),
            Subcategory.DOCUMENTS_CERTIFICATE to terms(
                strong = "certificate of, sertifika*",
                medium = "certificate*",
            ),
            Subcategory.DOCUMENTS_FORM to terms(strong = "başvuru formu, application form", medium = "başvuru*"),
        ),
        rule(
            CatalogCategory.TECHNOLOGY,
            terms(
                medium = "github, android, linux, windows",
                weak = "update, güncelle*, app, uygulama*, software, yazılım*",
            ),
            Subcategory.TECHNOLOGY_ERROR_SCREEN to terms(
                strong = "stack trace, nullpointerexception, build failed",
                medium = "exception*, error code, hata kodu",
                weak = "error, hata*",
            ),
            Subcategory.TECHNOLOGY_CODE to terms(
                strong = "pull request, npm install, git commit, gradle",
                medium = "python, kotlin, javascript, api",
                weak = "code",
            ),
            Subcategory.TECHNOLOGY_SETTINGS to terms(
                strong = "software update, yazılım güncellemesi",
                medium = "wifi, bluetooth",
                weak = "ayarlar, settings",
            ),
            Subcategory.TECHNOLOGY_DEVICE to terms(medium = "firmware, server, sunucu*, işlemci, processor"),
            Subcategory.TECHNOLOGY_APP to terms(strong = "app store, google play"),
        ),
        rule(
            CatalogCategory.FINANCE,
            terms(medium = "banka*, bank account", weak = "bakiye, balance, faiz"),
            Subcategory.FINANCE_BANK_RECEIPT to terms(
                strong = "dekont*, iban, para transferi, money transfer",
                medium = "havale, eft, alıcı adı",
            ),
            Subcategory.FINANCE_CARD to terms(
                strong = "kredi kartı, banka kartı, credit card, debit card, kart limiti, hesap özeti",
            ),
            Subcategory.FINANCE_INVESTMENT to terms(
                strong = "borsa istanbul, portföy*, portfolio, hisse senedi, stock market",
                medium = "hisse*, yatırım*, investment*, dividend*",
            ),
            Subcategory.FINANCE_CRYPTO to terms(
                strong = "bitcoin, ethereum, cüzdan adresi, wallet address",
                medium = "btc, eth, usdt, kripto*, crypto*, binance",
            ),
            Subcategory.FINANCE_TAX to terms(
                strong = "vergi beyannamesi, gelir vergisi, tax return, income tax",
            ),
        ),
        rule(
            CatalogCategory.HEALTH,
            terms(medium = "hastane*, hospital, doktor*, doctor, hasta adı, patient"),
            Subcategory.HEALTH_PRESCRIPTION_MEDICATION to terms(
                strong = "e-reçete, reçete no, prescription, kullanma talimatı",
                medium = "reçete*, ilaç*, eczane*, pharmacy, dosage",
            ),
            Subcategory.HEALTH_LAB_RESULT to terms(
                strong = "tahlil sonucu, lab results, test results, referans aralığı, reference range",
                medium = "tahlil*, hemoglobin*, glukoz, glucose",
            ),
            Subcategory.HEALTH_APPOINTMENT to terms(
                strong = "mhrs, hastane randevusu, randevunuz, doctor appointment",
                medium = "randevu*, appointment*, poliklinik*",
            ),
            Subcategory.HEALTH_FITNESS to terms(
                strong = "adım sayısı, heart rate, workout",
                medium = "antrenman*, egzersiz*, exercise*, nabız, kalori yakıldı",
            ),
        ),
        rule(
            CatalogCategory.PEOPLE_PETS,
            subcategories = arrayOf(
                Subcategory.PEOPLE_PETS_EVENT to terms(
                    strong = "düğün davetiyesi, doğum günü partisi, wedding invitation, birthday party",
                ),
                Subcategory.PEOPLE_PETS_PET to terms(
                    strong = "evcil hayvan, veteriner*, veterinary, pet care",
                ),
            ),
        ),
        rule(
            CatalogCategory.NATURE,
            subcategories = arrayOf(
                Subcategory.NATURE_PLANT to terms(strong = "bitki bakımı, plant care, sulama sıklığı"),
                Subcategory.NATURE_ANIMAL to terms(strong = "yaban hayatı, wildlife"),
            ),
        ),
        rule(
            CatalogCategory.ENTERTAINMENT,
            subcategories = arrayOf(
                Subcategory.ENTERTAINMENT_MOVIE_SERIES to terms(
                    strong = "netflix, imdb, vizyondaki filmler",
                    medium = "fragman*, trailer*, sinema*, cinema, episode*, sezon*",
                ),
                Subcategory.ENTERTAINMENT_MUSIC to terms(
                    strong = "spotify, apple music, çalma listesi, playlist, now playing",
                    medium = "albüm*, album*, şarkı*, song*, konser*, concert*",
                ),
                Subcategory.ENTERTAINMENT_GAME to terms(
                    strong = "game over, high score, playstation, xbox, nintendo, steam community",
                    medium = "level up, achievement*",
                ),
                Subcategory.ENTERTAINMENT_SPORT to terms(
                    strong = "süper lig, champions league, premier league, puan durumu",
                    medium = "maç*, match day, lig, league",
                ),
                Subcategory.ENTERTAINMENT_BOOK to terms(
                    strong = "goodreads, kindle, isbn",
                    medium = "kitap*, yazar*, author*",
                ),
            ),
        ),
    )

    private val attributes = listOf(
        "has_link" to Regex("""https?://|\bwww\.""", RegexOption.IGNORE_CASE),
        "has_email" to Regex("""[\w.+-]+@[\w-]+\.[A-Za-z]{2,}"""),
        "has_iban" to Regex("""\b[A-Z]{2}\d{2}(?: ?\d{4}){3,7}(?: ?\d{1,3})?\b"""),
        "has_phone" to Regex("""(?<!\d)(?:\+90[ -]?|0)5\d{2}[ -]?\d{3}[ -]?\d{2}[ -]?\d{2}(?!\d)"""),
        "has_amount" to Regex("""[₺$€£] ?\d|\d ?(?:[₺€£]|(?:TL|TRY|USD|EUR)\b)"""),
        "has_date" to Regex("""\b(?:(?:0?[1-9]|[12]\d|3[01])[./-](?:0?[1-9]|1[0-2])[./-](?:19|20)\d\d|(?:19|20)\d\d-\d\d-\d\d)\b"""),
    )

    /** Keys of the tags for what a text contains, whatever it is about. */
    val ATTRIBUTE_TAGS: List<String> get() = attributes.map { it.first }

    fun classify(text: String): TextClassification {
        val limited = text.take(MAX_CHARS)
        val found = attributes.filter { it.second.containsMatchIn(limited) }
            .map { AutoTag(it.first, TagKind.ATTRIBUTE, 1f) }
        val words = SearchText.tokenize(limited)
        if (words.isEmpty()) return TextClassification(null, null, null, found)

        val index = Index(words)
        val scores = rules.map { it to index.score(it.all) }.sortedByDescending { it.second }
        val (rule, best) = scores[0]
        val second = scores[1].second
        val topics = scores.filter { it.second >= MIN_SCORE }
            .map { AutoTag("topic_${it.first.category.key}", TagKind.TOPIC, ratio(it.second, 0)) }
        val tags = found + topics
        if (best < MIN_SCORE || best - second < MIN_MARGIN) return TextClassification(null, null, null, tags)

        val subScores = rule.subcategories.map { it.first to index.score(it.second) }
        val bestSub = subScores.maxOfOrNull { it.second } ?: 0
        val subcategory = subScores.filter { it.second == bestSub }.singleOrNull()
            ?.first?.takeIf { bestSub >= MIN_SCORE }
        return TextClassification(rule.category, subcategory, ratio(best, second), tags)
    }

    private fun ratio(best: Int, second: Int): Float = best.toFloat() / (best + second + 2)

    private class Index(private val words: List<String>) {
        private val positions = HashMap<String, MutableList<Int>>().also { map ->
            words.forEachIndexed { index, word -> map.getOrPut(word) { mutableListOf() }.add(index) }
        }
        private val sorted = positions.keys.sorted()

        fun score(terms: List<Weighted>): Int = terms.sumOf { if (matches(it.term)) it.weight else 0 }

        private fun matches(term: Term): Boolean {
            if (term.words.size == 1) {
                val word = term.words[0]
                if (!term.prefix) return word in positions
                val at = sorted.binarySearch(word)
                return at >= 0 || sorted.getOrNull(-at - 1)?.startsWith(word) == true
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
}
