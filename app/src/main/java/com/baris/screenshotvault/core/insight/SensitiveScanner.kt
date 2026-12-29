package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.text.SearchText

/** Kinds of information that should not lie around openly. Stored by name: never rename. */
enum class SensitiveKind { IDENTITY, PASSPORT, LICENCE, CARD, IBAN, BANK_ACCOUNT, PHONE, EMAIL, ADDRESS, INVOICE, HEALTH, PRESCRIPTION, CHAT, OTHER }

/** [value] is only ever held in memory; the database learns the kind and how many there are. */
data class SensitiveFound(val kind: SensitiveKind, val value: String) {
    override fun toString() = "SensitiveFound($kind)"
}

/** Where something of [kind] stands in a text. */
data class SensitivePlace(val kind: SensitiveKind, val range: IntRange)

/**
 * Finds sensitive information in recognised text. Numbers with a check digit have to pass it, others need a word next to
 * them that says what they are, so that an order number is not taken for a card.
 */
object SensitiveScanner {
    private val iban = Regex("""(?<![A-Z\d])[A-Z]{2}\d{2}(?: ?[A-Z\d]{4}){2,7}(?: ?[A-Z\d]{1,4})?(?![A-Z\d])""")
    private val digits = Regex("""(?<![\d.,/-])\d(?:[ -]?\d){7,18}(?![\d/]|[.,-]\d)""")
    private val phone = Regex("""(?<![\d.,])(?:\+|00)?\(?\d[\d ()\-.]{7,17}\d(?![\d.,])""")
    private val email = Regex("""[\p{L}\d._%+-]+@[\p{L}\d-]+(?:\.[\p{L}\d-]+)*\.\p{L}{2,}""")
    private val dni = Regex("""(?<![\p{L}\d])(\d{8})-?([A-Z])(?![\p{L}\d])""")
    private val machineReadable = Regex("""P[<K][A-Z]{3}[A-Z<]{20,}""")
    private val documentNumber = Regex("""(?<![\p{L}\d])[A-Z]{0,3}\d{5,9}[A-Z]?\d?(?![\p{L}\d])""")

    private val passportWord = Words("pasaport no,pasaport numarası,pasaport,passport no,passport number,passport,reisepass,reisepassnummer,passeport,numéro de passeport,pasaporte,passaporte,paspor,nomor paspor")
    private val licenceWord = Words("sürücü belgesi,ehliyet,driving licence,driver license,driver's license,führerschein,permis de conduire,permiso de conducir,licencia de conducir,carteira de motorista,carteira nacional de habilitação,surat izin mengemudi")
    private val identityWord = Words("kimlik no,tc kimlik,t.c. kimlik no,identity number,id number,personalausweis,ausweisnummer,carte d'identité,documento de identidad,dni,nie,cpf,rg,nik,kartu tanda penduduk")
    private val accountWord = Words("hesap no,hesap numarası,account number,account no,kontonummer,numéro de compte,número de cuenta,número da conta,conta corrente,nomor rekening,no rekening")
    private val phoneWord = Words("tel,telefon,gsm,cep,phone,mobile,whatsapp,handy,téléphone,portable,teléfono,móvil,celular,telefone,telepon,hp")
    private val street = Words("mah,mahallesi,cad,caddesi,cd,sok,sokak,sokağı,sk,bulvarı,blv,apt,apartmanı,daire,street,avenue,ave,road,boulevard,lane,rue,allée,calle,avenida,plaza,rua,travessa,alameda,jalan,jl")
    private val streetEnd = listOf("strasse", "platz", "allee")

    /** Like [String.uppercase], but every letter stays in its place. */
    private fun String.raised() = String(CharArray(length) { this[it].uppercaseChar() })

    private val nearlyIban = Regex("""(?<![A-Z\d])([A-Z]{2}) ?[\dOILSB]{2}(?:[ .-]?[A-Z]{4})?(?:[ .-]?[\dOILSB][\dA-Z]{0,3}){3,9}(?![A-Z\d])""")
    private val afterIban = Regex("""IBAN[^\n\d]{0,12}([A-Z]{0,2}\d[\dA-Z .-]*[\dA-Z])""")
    private val nearlyCard = Regex("""(?<!\d)\d{4}[ .-]?\d{4}[ .-]?\d{4}[ .-]?\d{1,7}(?!\d)""")

    /**
     * Everything in [text] that could be blacked out. A number that was read with a mistake or is cut off at the edge no
     * longer passes its check digits but can still give someone away, so here looking like one is enough: a mask too many
     * is taken off with a touch.
     */
    fun places(text: String): List<SensitivePlace> {
        val places = mutableListOf<SensitivePlace>()
        scan(text, places = places)
        fun add(kind: SensitiveKind, range: IntRange) {
            if (places.none { it.range.first <= range.last && range.first <= it.range.last }) places += SensitivePlace(kind, range)
        }
        val upper = text.raised()
        nearlyIban.findAll(upper).filter { match -> match.groupValues[1] in ibanLengths && match.value.count { it.isDigit() } >= 8 }
            .forEach { add(SensitiveKind.IBAN, it.range) }
        afterIban.findAll(upper).mapNotNull { it.groups[1] }.filter { group -> group.value.count { it.isDigit() } >= 4 }.forEach { add(SensitiveKind.IBAN, it.range) }
        nearlyCard.findAll(text).forEach { add(SensitiveKind.CARD, it.range) }
        return places
    }

    /** [type] and [isChat] are what analysis made of the image as a whole. */
    fun scan(text: String, type: DocumentType = DocumentType.NONE, isChat: Boolean = false): List<SensitiveFound> = scan(text, type, isChat, mutableListOf())

    private fun scan(text: String, type: DocumentType = DocumentType.NONE, isChat: Boolean = false, places: MutableList<SensitivePlace>): List<SensitiveFound> {
        val found = mutableListOf<SensitiveFound>()
        val taken = mutableListOf<IntRange>()
        fun free(range: IntRange) = taken.none { it.first <= range.last && range.first <= it.last }
        fun take(kind: SensitiveKind, range: IntRange, value: String) {
            taken += range
            places += SensitivePlace(kind, range)
            found += SensitiveFound(kind, value.trim())
        }

        val upper = text.raised()
        machineReadable.findAll(upper).forEach { take(SensitiveKind.PASSPORT, it.range, it.value) }
        iban.findAll(upper).forEach { match -> ibanIn(match.value)?.let { take(SensitiveKind.IBAN, match.range.first until match.range.first + it.length, it) } }
        digits.findAll(text).filter { free(it.range) }.forEach { match ->
            val number = match.value.filter { it.isDigit() }
            when {
                isCard(number) -> take(SensitiveKind.CARD, match.range, match.value)
                isTurkishIdentity(number) || isCpf(number) -> take(SensitiveKind.IDENTITY, match.range, match.value)
            }
        }
        dni.findAll(upper).filter { free(it.range) }.forEach { match ->
            if ("TRWAGMYFPDXBNJZSQVHLCKE"[match.groupValues[1].toInt() % 23] == match.groupValues[2][0]) take(SensitiveKind.IDENTITY, match.range, match.value)
        }
        email.findAll(text).forEach { take(SensitiveKind.EMAIL, it.range, it.value) }

        // The rest depends on the words around it.
        var start = 0
        val lines = text.lines()
        val tokens = lines.map { SearchText.tokenize(it) }
        lines.forEachIndexed { index, line ->
            val from = start
            start += line.length + 1
            val near = tokens[index] + tokens.getOrNull(index - 1).orEmpty()
            fun numberFor(kind: SensitiveKind, word: Words, pattern: Regex, least: Int) {
                if (!word.isIn(near)) return
                pattern.findAll(line.raised()).forEach { match ->
                    val range = from + match.range.first..from + match.range.last
                    if (free(range) && match.value.count { it.isDigit() } >= least) take(kind, range, match.value)
                }
            }
            numberFor(SensitiveKind.PASSPORT, passportWord, documentNumber, 6)
            numberFor(SensitiveKind.LICENCE, licenceWord, documentNumber, 5)
            numberFor(SensitiveKind.IDENTITY, identityWord, Regex("""(?<!\d)\d{9,16}(?!\d)|${documentNumber.pattern}"""), 7)
            numberFor(SensitiveKind.BANK_ACCOUNT, accountWord, Regex("""(?<!\d)\d(?:[ -]?\d){5,17}(?!\d)"""), 6)
            phone.findAll(line).forEach { match ->
                val range = from + match.range.first..from + match.range.last
                val count = match.value.count { it.isDigit() }
                val written = match.value.startsWith("+") || match.value.startsWith("00") || match.value.startsWith("0") || match.value.startsWith("(")
                if (free(range) && count in 9..14 && (written && match.value.any { !it.isDigit() } || phoneWord.isIn(near))) take(SensitiveKind.PHONE, range, match.value)
            }
            val names = tokens[index].count { street.isIn(listOf(it)) } + tokens[index].count { word -> streetEnd.any { word.length > it.length && word.endsWith(it) } }
            // A single such word is not enough: "Sokak lezzetleri" is no address.
            val number = tokens[index].any { token -> token.length <= 5 && token.first().isDigit() }
            val written = Regex("""(?i)(\bno\s*[:.]|\b\d{5}\b|,)""").containsMatchIn(line)
            if (names >= 2 && number || names == 1 && number && written) {
                places += SensitivePlace(SensitiveKind.ADDRESS, from until from + line.length)
                found += SensitiveFound(SensitiveKind.ADDRESS, line.trim())
            }
        }
        val whole = when (type) {
            DocumentType.INVOICE -> SensitiveKind.INVOICE
            DocumentType.HEALTH, DocumentType.APPOINTMENT -> SensitiveKind.HEALTH
            DocumentType.PRESCRIPTION -> SensitiveKind.PRESCRIPTION
            DocumentType.IDENTITY -> SensitiveKind.IDENTITY.takeIf { found.none { it.kind in identity } }
            else -> if (isChat) SensitiveKind.CHAT else null
        }
        if (whole != null) found += SensitiveFound(whole, "")
        return found.distinct()
    }

    private val identity = setOf(SensitiveKind.IDENTITY, SensitiveKind.PASSPORT, SensitiveKind.LICENCE)

    /** Every country has one length. Without it a wrong number would pass by chance once it is cut short often enough. */
    private val ibanLengths = (
        "AD24 AE23 AL28 AT20 AZ28 BA20 BE16 BG22 BH22 BR29 CH21 CR22 CY28 CZ24 DE22 DK18 DO28 EE20 ES24 FI18 FO18 FR27 GB22 GE22 GI23 GL18 GR27 " +
            "HR21 HU28 IE22 IL23 IS26 IT27 KW30 KZ20 LB28 LI21 LT20 LU20 LV21 MC27 MD24 ME22 MK19 MT31 NL18 NO15 PK24 PL28 PS29 PT25 QA29 RO24 RS22 " +
            "SA24 SE24 SI19 SK24 SM27 TN24 TR26 UA29 XK20"
        ).split(' ').associate { it.take(2) to it.drop(2).toInt() }

    /** The pattern may take in the word behind it, which is cut off here. */
    private fun ibanIn(text: String): String? {
        val length = ibanLengths[text.take(2)] ?: return null
        var count = 0
        val end = text.indexOfFirst { it != ' ' && ++count == length }
        val candidate = if (end < 0) return null else text.take(end + 1)
        return candidate.takeIf { isIban(it.filter { char -> char != ' ' }) }
    }

    internal fun isIban(plain: String): Boolean {
        var rest = 0
        (plain.drop(4) + plain.take(4)).forEach { char ->
            val value = Character.digit(char, 36)
            if (value < 0) return false
            rest = if (value > 9) (rest * 100 + value) % 97 else (rest * 10 + value) % 97
        }
        return rest == 1
    }

    internal fun isCard(number: String): Boolean {
        if (number.length !in 13..19 || number.all { it == number[0] }) return false
        val known = number[0] == '4' && number.length in setOf(13, 16, 19) || number.length == 15 && number.take(2) in setOf("34", "37") ||
            number.length == 16 && (number.take(2).toInt() in 51..55 || number.take(4).toInt() in 2221..2720 || number.startsWith("9792") || number.startsWith("65") || number.startsWith("6011"))
        val sum = number.reversed().mapIndexed { index, char -> (char - '0').let { if (index % 2 == 0) it else (it * 2).let { twice -> if (twice > 9) twice - 9 else twice } } }.sum()
        return known && sum % 10 == 0
    }

    internal fun isTurkishIdentity(number: String): Boolean {
        if (number.length != 11 || number[0] == '0') return false
        val n = number.map { it - '0' }
        val odd = n[0] + n[2] + n[4] + n[6] + n[8]
        val even = n[1] + n[3] + n[5] + n[7]
        return Math.floorMod(odd * 7 - even, 10) == n[9] && n.take(10).sum() % 10 == n[10]
    }

    private fun isCpf(number: String): Boolean {
        if (number.length != 11 || number.all { it == number[0] }) return false
        fun check(count: Int) = ((0 until count).sumOf { (number[it] - '0') * (count + 1 - it) } * 10 % 11 % 10) == number[count] - '0'
        return check(9) && check(10)
    }

    /** What may be shown on a screen that anyone can look at: the end of the value, as banks do. */
    fun masked(value: String): String {
        val shown = value.filter { it.isLetterOrDigit() }.takeLast(if (value.length > 8) 4 else 2)
        return if ('@' in value) "${value.take(1)}•••@${value.substringAfter('@')}" else "•••• $shown"
    }
}
