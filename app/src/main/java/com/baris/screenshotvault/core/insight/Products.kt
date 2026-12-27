package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.text.SearchText
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class ProductName(val name: String, val brand: String?, val model: String?)

/** Reads brand and model out of a product's name, and prices of a product out of other texts. */
object Products {
    private val brands = (
        "Samsung,Apple,Xiaomi,Huawei,Oppo,Vivo,Realme,OnePlus,Google,Sony,LG,Philips,Bosch,Siemens,Arçelik,Beko,Vestel,Dyson,Tefal,Braun,Karaca,Fakir,Arzum," +
            "Lenovo,HP,Dell,Asus,Acer,MSI,Casper,Monster,Microsoft,Logitech,Razer,JBL,Bose,Sennheiser,Marshall,Anker,Canon,Nikon,Fujifilm,GoPro,DJI,Garmin,Fitbit," +
            "Nintendo,PlayStation,Xbox,TP-Link,SanDisk,Kingston,Seagate,Nike,Adidas,Puma,New Balance,Reebok,Skechers,Levi's,Zara,Mango,IKEA,Makita,DeWalt,Black+Decker," +
            "Electrolux,Miele,Whirlpool,Panasonic,Toshiba,Sharp,Hisense,TCL,Epson,Brother,Oral-B,Gillette,Remington,Rowenta,Delonghi,Nespresso,KitchenAid"
        ).split(',').associateBy { SearchText.tokenize(it) }

    /** Letters and digits together, as in "WH-1000XM5" or "SM-A546": sizes and amounts are no model. */
    private val model = Regex("""(?<![\p{L}\d-])(?=[A-Z\d-]*[A-Z])(?=[A-Z\d-]*\d)[A-Z\d]+(?:-[A-Z\d]+)*(?![\p{L}\d-])""")
    private val measure = Regex("""\d+(?:GB|TB|MB|ML|CM|MM|KG|GR|G|L|W|V|INC|HZ|MAH|MP|K|LT|X|LU|LI|ADET|CL)""")

    fun read(name: String): ProductName {
        val tokens = SearchText.tokenize(name)
        val brand = brands.entries.filter { (words, _) -> tokens.windowed(words.size).any { it == words } }.maxByOrNull { it.key.size }?.value
        val found = model.findAll(name.uppercase(java.util.Locale.ROOT)).map { it.value }.firstOrNull { it.length >= 3 && !measure.matches(it) }
        return ProductName(name.trim(), brand, found)
    }

    /** The price in [text] that stands with [name], or null. All telling words of the name have to be on that line. */
    fun priceIn(text: String, name: String, model: String?): Money? {
        val wanted = (model?.let { SearchText.tokenize(it) } ?: SearchText.tokenize(name).filter { it.length >= 3 }).distinct()
        if (wanted.isEmpty() || (model == null && wanted.size < 2)) return null
        val lines = text.lines()
        val at = lines.indexOfFirst { line -> SearchText.tokenize(line).let { tokens -> wanted.all { it in tokens } } }
        if (at < 0) return null
        // A shop writes the price behind the name or right below it.
        return (at..minOf(at + 2, lines.lastIndex)).firstNotNullOfOrNull { line -> MoneyReader.find(lines[line]).lastOrNull { it.currency != null } }
    }

    /** The last day of the warranty. */
    fun warrantyEnd(day: LocalDate?, months: Int?): LocalDate? = if (day == null || months == null || months <= 0) null else day.plusMonths(months.toLong()).minusDays(1)

    /** Negative once it has ended. */
    fun daysLeft(end: LocalDate, today: LocalDate): Long = ChronoUnit.DAYS.between(today, end)
}
