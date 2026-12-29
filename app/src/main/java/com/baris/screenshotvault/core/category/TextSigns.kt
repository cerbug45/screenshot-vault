package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory

/**
 * What the form of a text says, whatever its language: lines that end in prices, a clock time behind every line,
 * a score between two names. [points] are of the same kind as those of the words in [CategoryRules].
 */
internal object TextSigns {
    class Sign(val category: CatalogCategory, val subcategory: Subcategory?, val points: Int) {
        constructor(subcategory: Subcategory, points: Int) : this(subcategory.category, subcategory, points)
    }

    private val clock = Regex("""(?<![\d:.])([01]?\d|2[0-3])[:.][0-5]\d(?:\s?[AaPp]\.?[Mm]\.?)?(?![\d:])""")
    private val clockAtEnd = Regex("""(?<![\d:.])([01]?\d|2[0-3])[:.][0-5]\d(?:\s?[AaPp]\.?[Mm]\.?)?\s*[✓✔]*\s*$""")
    private val priceAtEnd = Regex("""\p{L}.*?(?:^|[\s*%x₺€$£])\d{1,3}(?:[.,]\d{3})*[.,]\d{2,3}\s?(?:TL|TRY|EUR|USD|€|₺|\$|A|B)?\s*$""")
    private val totalLine = Regex("""(?i)^\W*(?:genel |ara |grand |sub|estimated |order )?(?:toplam|total|summe|gesamt\p{L}*|jumlah|balance|ödenecek|tutar|à payer|a pagar|zu zahlen|bayar)\b.*\d""")
    private val signedAmount = Regex("""(?<![\d\p{L}])(?:[-+−–]\s?[₺$€£]?|[₺$€£]\s?[-−–])\s?\d[\d.,]*[.,]\d{2}(?![\d%]|\s%)""")
    private val change = Regex("""[+-−]?\s?%\s?\d{1,3}[.,]\d{1,2}(?!\d)|[+−-]\s?\d{1,3}[.,]\d{1,2}\s?%""")
    private val quantity = Regex(
        """(?i)^\W*(?:\d+(?:[.,/]\d+)?|½|¼)\s*(?:g|gr|kg|ml|cl|dl|l|cups?|tbsp|tsp|oz|el|tl|sdm|sdt|siung|su bardağı|çay bardağı|yemek kaşığı|çay kaşığı|cloves?|pinch|œufs?|eier|eggs?|huevos?|ovos?|yumurta|adet|xícaras?|cucharadas?|c\. à (?:s|c)|piring|butir)\b(?!\s*[x*×]).*\p{L}""",
    )
    private val route = Regex("""(?<![\p{L}\d])([A-Z]{3})\s*(?:-|–|—|→|>|✈|to)\s*(?:\p{L}+\s)?([A-Z]{3})(?![\p{L}\d])""")
    private val flight = Regex("""\b(?:TK|PC|VF|XQ|LH|BA|AF|KL|UA|AA|DL|WN|IB|VY|LA|G3|AD|GA|JT|QZ|FR|U2|W6|EK|QR|SQ|OS|LX|AZ|TP)\s?\d{2,4}\b""")
    private val drive = Regex("""(?i)\d+\s?(?:min|dk|dak|mnt)\.?\s*\(\s*\d[\d.,]*\s?(?:km|mi|m)\s*\)""")
    private val score = Regex("""^\W*\p{L}[\p{L} .'&-]{2,24}\s\d{1,2}\s?[-:–]\s?\d{1,2}\s\p{L}[\p{L} .'&-]{2,24}\W*$""")
    private val episode = Regex("""(?i)\bS\d{1,2}\s?[:.]?\s?E\d{1,3}\b|\b\d{1,2}\. ?(?:sezon|staffel)\b|\bsaison \d+ épisode \d+""")
    private val likes = Regex("""(?i)\d[\d.,\s]*(?:k|m|b|mn|mil|rb|jt)?\s*(?:mal\b)?\s*(?:likes?\b|beğenme|beğeni|j[’']aime|me gusta|curtidas|suka\b|upvotes)|gefällt\s+[\d.,]+\s+mal|and [\d.,]+ others""")
    private val allComments = Regex("""(?i)(?:view all|alle|voir (?:les|tous les)|ver los|ver todos os|lihat semua)\s+[\d.,]+\s+\p{L}*(?:omment|oment)|[\d.,]+ yorumun tümünü""")
    private val followers = Regex("""(?i)\d[\d.,]*\s*(?:k|m|b|mn|mil|rb|jt)?\s*(?:takipçi|followers?\b|abonnés|seguidores|pengikut|abonnenten)""")
    private val views = Regex("""(?i)\d[\d.,]*\s*(?:k|m|b|mn|mio\.?|mil|rb|jt)?\s*(?:görüntülen?me|views\b|aufrufe|vues\b|visualiza|x ditonton)""")
    private val mark = Regex("""(?:^|\s)@[A-Za-z0-9_.]{3,30}\b""")
    private val exception = Regex("""\b[A-Z][A-Za-z]+(?:Exception|Error)\b""")
    private val errorNumber = Regex("""(?i)\b(?:error|hata|hatası|fehler|erreur|erro)\W{1,3}(?:0x[0-9a-f]+|\d{3,5})\b""")
    private val code = Regex("""[{};]\s*$|=>|\bfun \w+\(|\bfunction\b.*\(|\bdef \w+\(|^\s*(?:import|from|const|let|var|val|return|public|private|class|#include)\s+[\w{(].*[;({'"]|</?\w+[^>]*>|^\s*[$#>] (?:git|npm|cd|sudo|pip|docker|adb|\./)\b|println\(|console\.log""")
    private val unitOfBlood = Regex("""(?i)\b(?:mg|g|µg|ug|ng|mmol|miu|u|iu)/(?:dl|l|ml)\b""")
    private val dose = Regex("""(?i)\b\d{1,4}(?:[.,]\d+)?\s?mg\b(?!\s?/)""")
    private val effort = Regex("""(?i)\d[\d.,]*\s?(?:adım|steps|schritte|pasos|passos|langkah|kcal|kkal|bpm|atım)\b|\d[:'’]\d{2}\s?["”]?\s?/\s?(?:km|mi)\b""")
    private val readable = Regex("""P[<K][A-Z]{3}[A-Z<]{8,}""")
    private val percentOff = Regex("""(?i)%\s?\d{1,2}(?:['’]?\p{L}{0,3})?\s*(?:indirim|rabatt|de descuento|de desconto)|\d{1,2}\s?%\s*(?:off|rabatt|indirim|de réduction|de descuento|de desconto)|^\W*%\s?\d{1,2}\s+\d""")
    private val speaker = Regex("""^([\p{L}][\p{L} .~]{0,18}): \p{L}.{2,}""")
    private val presence = spelled("çevrimiçi, online, active now, şu an aktif, yazıyor, typing, en ligne, en línea, écrit, schreibt, sedang mengetik, digitando, escribiendo")
    private val writing = spelled("mesaj, message, nachricht, mensaje, mensagem, pesan, mesaj yaz, type a message, enter a message, imessage")

    private fun spelled(list: String): Set<String> = list.split(',').map { SearchText.tokenize(it).joinToString(" ") }.toSet()

    private val numbered = Regex("""^\s*\d{1,2}[.)]\s+\p{L}""")

    private fun words(text: String) = text.split(' ').count { word -> word.any(Char::isLetter) }

    /** [all]: the lines without the clock and the battery at the top of a screenshot. */
    fun of(all: List<String>): List<Sign> = buildList {
        // Many of the patterns look for what a line ends with from every place in it, which takes seconds on an endless one.
        val lines = all.map { it.take(LONGEST_LINE) }
        val text = lines.joinToString("\n")
        fun count(pattern: Regex) = lines.count { pattern.containsMatchIn(it) }
        fun add(subcategory: Subcategory, points: Int) = add(Sign(subcategory, points))

        // A few words and the time, again and again: a conversation. Tables of departures have the time in front.
        val said = lines.count { line -> clockAtEnd.find(line)?.let { it.range.first > 1 && line.take(it.range.first).count(Char::isLetter) >= 2 } == true }
        val bareTimes = lines.count { clock.matches(it.trim()) }
        val priced = count(priceAtEnd)
        if (priced == 0) {
            // Prayer times and time tables have a time behind every line too, but nobody says anything in them.
            val isTalk = lines.any { line -> clockAtEnd.find(line)?.let { words(line.take(it.range.first)) >= 3 } == true }
            if (said >= 2 && isTalk) add(Subcategory.SOCIAL_CHAT, if (said >= 3) 4 else 3) else if (bareTimes >= 3) add(Subcategory.SOCIAL_CHAT, 2)
        }

        // The top of a conversation says whether the other one is there, and its end is the field to write in.
        if (lines.take(4).drop(1).any { SearchText.tokenize(it).joinToString(" ") in presence }) add(Subcategory.SOCIAL_CHAT, 3)
        if (lines.size > 2 && lines.takeLast(2).any { SearchText.tokenize(it).joinToString(" ") in writing }) add(Subcategory.SOCIAL_CHAT, 1)

        // A group: "Can: ..." and "Ali: ..." by turns.
        val speakers = lines.mapNotNull { speaker.find(it)?.groupValues?.get(1)?.lowercase() }
        val names = speakers.toSet()
        // The fields of a form look the same, but none of them comes twice and nobody lists them at the top.
        val isGroup = names.size < speakers.size || lines.take(3).any { line -> line.lowercase().split(", ").count { it in names } >= 2 }
        if (speakers.size >= 3 && names.size >= 2 && isGroup) add(Subcategory.SOCIAL_CHAT, 4)

        val signed = signedAmount.findAll(text).count()
        if (signed >= 2) add(Subcategory.FINANCE_BANK_RECEIPT, if (signed >= 4) 5 else 4)
        else if (priced >= 3 && count(totalLine) >= 1) add(Subcategory.RECEIPTS_MARKET_RECEIPT, 4)
        else if (priced >= 2 && count(totalLine) >= 1) add(Subcategory.RECEIPTS_MARKET_RECEIPT, 2)
        if (change.findAll(text).count() >= 2 && signed < 2) add(Subcategory.FINANCE_INVESTMENT, 3)

        val amounts = count(quantity)
        if (amounts >= 2 && priced < 2) add(Subcategory.FOOD_RECIPE, if (amounts >= 3) 4 else 3)

        val flights = flight.containsMatchIn(text)
        if (route.containsMatchIn(text)) add(Subcategory.TRAVEL_FLIGHT, if (flights) 4 else 2) else if (flights) add(Subcategory.TRAVEL_FLIGHT, 2)
        if (drive.containsMatchIn(text)) add(Subcategory.TRAVEL_MAP_LOCATION, 4)

        if (lines.any { score.matches(it) && !it.contains("  ") }) add(Subcategory.ENTERTAINMENT_SPORT, 3)
        if (episode.containsMatchIn(text)) add(Subcategory.ENTERTAINMENT_MOVIE_SERIES, 3)

        if (allComments.containsMatchIn(text)) add(Subcategory.SOCIAL_POST, 4)
        if (likes.containsMatchIn(text)) add(Subcategory.SOCIAL_POST, 3)
        if (followers.containsMatchIn(text)) add(Subcategory.SOCIAL_PROFILE, 3)
        if (views.containsMatchIn(text)) add(Subcategory.SOCIAL_VIDEO, 3)
        if (mark.containsMatchIn(text)) add(Subcategory.SOCIAL_POST, 1)

        if (exception.containsMatchIn(text) || errorNumber.containsMatchIn(text)) add(Subcategory.TECHNOLOGY_ERROR_SCREEN, 4)
        // Drawings and icons are read as brackets and arrows, so those on their own only count beside a real line of code.
        val (programmedLines, brackets) = lines.filter { code.containsMatchIn(it) }.partition { line -> line.count(Char::isLetter) >= 3 }
        val programmed = if (programmedLines.isEmpty()) 0 else programmedLines.size + brackets.size
        if (programmed >= 2) add(Subcategory.TECHNOLOGY_CODE, if (programmed >= 3) 5 else 4) else if (programmed == 1) add(Subcategory.TECHNOLOGY_CODE, 1)

        if (unitOfBlood.containsMatchIn(text)) add(Subcategory.HEALTH_LAB_RESULT, 3)
        if (dose.containsMatchIn(text)) add(Subcategory.HEALTH_PRESCRIPTION_MEDICATION, 2)
        val efforts = effort.findAll(text).count()
        if (efforts >= 2) add(Subcategory.HEALTH_FITNESS, 4) else if (efforts == 1) add(Subcategory.HEALTH_FITNESS, 1)

        if (readable.containsMatchIn(text)) add(Subcategory.DOCUMENTS_IDENTITY, 5)
        if (percentOff.containsMatchIn(text)) add(Subcategory.SHOPPING_COUPON_DEAL, 2)
        addAll(ScreenSigns.of(lines))
    }

    /** Whether this is something written to be read, in which words stand for themselves and not for what the picture is. */
    fun isProse(lines: List<String>): Boolean {
        val words = lines.map { line -> line.split(' ').count { word -> word.count(Char::isLetter) >= 2 || word in oneLetterWords } }
        val sentences = words.filter { it >= SENTENCE }.sum()
        return sentences > 0 && sentences * 100 >= words.sum() * 60 && lines.count { numbered.containsMatchIn(it) } < 3
    }

    private val oneLetterWords = setOf("o", "O", "a", "A", "I", "y", "e", "à", "é")

    private const val LONGEST_LINE = 300

    /** Buttons, headings and rows of a table are shorter than this. */
    private const val SENTENCE = 7
}
