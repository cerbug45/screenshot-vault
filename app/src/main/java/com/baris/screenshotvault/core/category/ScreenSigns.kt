package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory

/**
 * What the screens of apps look like: a list of settings, a table of departures, the names on a map, the rows of a feed.
 * Such screens hardly say in words what they are, but their rows repeat. As in [TextSigns], one row alone means nothing.
 *
 * Checked against screenshots that open-source apps publish of themselves (docs/PHASE18_REPORT.md).
 */
internal object ScreenSigns {
    private fun spelled(vararg lists: String): Set<String> =
        lists.flatMap { it.split(',') }.map { SearchText.tokenize(it).joinToString(" ") }.filter { it.isNotEmpty() }.toSet()

    // Settings. "Settings", "About" and "Help" stand in the menu of every app and are not among them.
    private val settingsTitle = spelled("settings, preferences, ayarlar, ayarları, einstellungen, paramètres, réglages, ajustes, configuración, configurações, definições, pengaturan, setelan")
    private val settingsLabels = spelled(
        "theme, appearance, display, notifications, language, app language, dark mode, dark theme, sort by, general, privacy, storage, battery, sound, sounds, " +
            "bluetooth, wi fi, wifi, location, backup, sync, synchronization, units, default view, security, reset, text size, font size, text scale, font, " +
            "primary color, accent color, dynamic colors, data usage, display options, vibration, accessibility, user interface, permissions, import export, " +
            "background updates, account, airplane mode, hotspot, app icon, week starts on, first day of week, time format, date format, autoplay, lock screen, wallpaper, developer options",
        "tema, görünüm, ekran, bildirimler, dil, uygulama dili, karanlık mod, koyu tema, sıralama, genel, gizlilik, depolama, pil, ses, konum, yedekleme, eşitleme, " +
            "senkronizasyon, birimler, güvenlik, sıfırla, yazı boyutu, yazı tipi boyutu, titreşim, erişilebilirlik, izinler, veri kullanımı, hesap, uçak modu, kilit ekranı, duvar kağıdı",
        "design, darstellung, erscheinungsbild, anzeige, benachrichtigungen, sprache, dunkelmodus, dunkles design, sortieren nach, allgemein, datenschutz, speicher, akku, ton, töne, " +
            "standort, sicherung, synchronisierung, synchronisation, einheiten, sicherheit, zurücksetzen, schriftgröße, bedienungshilfen, berechtigungen, datennutzung, konto, flugmodus, sperrbildschirm, hintergrundbild",
        "thème, apparence, affichage, notifications, langue, mode sombre, thème sombre, trier par, général, confidentialité, stockage, batterie, son, sons, localisation, " +
            "sauvegarde, synchronisation, unités, sécurité, réinitialiser, taille du texte, accessibilité, autorisations, compte, mode avion, écran de verrouillage, fond d'écran",
        "apariencia, pantalla, notificaciones, idioma, modo oscuro, tema oscuro, ordenar por, privacidad, almacenamiento, batería, sonido, ubicación, " +
            "copia de seguridad, sincronización, unidades, seguridad, restablecer, tamaño del texto, accesibilidad, permisos, cuenta, modo avión, pantalla de bloqueo, fondo de pantalla",
        "aparência, tela, notificações, modo escuro, tema escuro, privacidade, armazenamento, bateria, som, localização, geral, sincronização, segurança, redefinir, " +
            "tamanho do texto, acessibilidade, permissões, conta, modo avião, tela de bloqueio, papel de parede",
        "tampilan, notifikasi, bahasa, mode gelap, tema gelap, urutkan, umum, privasi, penyimpanan, baterai, suara, lokasi, cadangan, sinkronisasi, satuan, keamanan, " +
            "atur ulang, ukuran teks, aksesibilitas, izin, akun, mode pesawat, layar kunci",
    )

    // Public transport.
    private val departures = spelled("departures, arrivals, live departures, kalkışlar, varışlar, sefer saatleri, abfahrten, abfahrt, ankünfte, départs, arrivées, prochains départs, salidas, llegadas, próximas salidas, partidas, chegadas, próximas partidas, keberangkatan, kedatangan")
    private val station = Regex("""(?i)(?<!\p{L})(?:(?:rail|bus|train|metro|underground|tube|central) station|station|hbf|hauptbahnhof|bahnhof|bhf|gare|estación|estação|istasyonu?|durağı|garı|otogarı|stasiun|halte|haltestelle|iskelesi)(?!\p{L})""")
    private val timed = Regex("""^\W{0,3}(?:[01]?\d|2[0-3])[:.][0-5]\d(?![\d:.])""")
    private val soon = Regex("""(?i)^\W{0,3}(?:now|şimdi|jetzt|sofort|maintenant|ahora|agora|sekarang|(?:in|dans|en|em|dalam|vor)?\s?\d{1,2}\s?(?:min|mins|dk|mnt|menit)\b\.?(?: (?:ago|sonra|kaldı|lagi))?)\W{0,3}$""")

    // Maps. Streets and places of many kinds, each on a line of its own.
    private val street = Regex(
        """(?i)\p{L}{2,}(?:stra(?:ß|ss|b)e|str\.|gasse|allee|platz|ufer|brücke|weg)(?!\p{L})|(?<!\p{L})(?:street|road|avenue|ave|blvd|boulevard|square|bridge|lane|highway|caddesi|cad\.|sokak|sokağı|sk\.|bulvarı|meydanı|köprüsü|mahallesi|mah\.|calle|avenida|av\.|plaza|paseo|praça|rodovia|jalan|jln|gang)(?!\p{L})|^\W{0,2}(?:rue|quai|place|pont|rua|ponte|jl\.?) \p{L}""",
    )
    private val places: List<Regex> = listOf(
        "hotel|hôtel|otel|oteli|hostel", "restaurant|restoran|restaurante|ristorante|lokanta|lokantası", "caf[eé]|kafe|kahvesi|coffee|kedai|warung",
        "museum|müze|müzesi|musée|museo|museu", "apotheke|pharmac\\w+|eczane|eczanesi|farmacia|farmácia|apotek", "bank|bankası|sparkasse|banque|banco|atm",
        "church|kirche|église|iglesia|igreja|cathedral|cami|camii|mosque|masjid|synagogue|temple", "school|schule|école|okulu|lisesi|escuela|escola|sekolah|university|üniversitesi",
        "park|parkı|parc|parque|garden|taman", "theat\\w+|tiyatrosu|teatro|théâtre", "hospital|hastanesi|krankenhaus|hôpital|rumah sakit", "parking|otopark|parkplatz|parkir",
        "market|markt|marché|mercado|pasar|supermarket|supermarkt", "library|kütüphanesi|bibliothek|bibliothèque|biblioteca", "university|campus|kampüsü", "bakery|bäckerei|boulangerie|fırını|panadería|padaria",
    ).map { Regex("""(?i)(?<!\p{L})(?:$it)(?!\p{L})""") }
    private val way = Regex("""(?i)(?:\d{1,2}\s?(?:h|hr|hrs|std|sa|jam)\.?\s?)?(?<![\d:.,])\d{1,3}\s?(?:min|dk|dak|mnt|menit)\.?\W{1,4}\d{1,4}(?:[.,]\d+)?\s?(?:km|mi)\b|\b\d{1,2}\s?(?:sa|h|std)\.?\s?\d{1,2}\s?(?:min|dk)\W{1,4}\d""")

    // Sport.
    private val track = Regex("""(?i)(?<![\d:])\d{1,2}:\d{2}(?::\d{2})?\s?\W{1,3}\s?\d{1,3}[.,]\d{1,2}\s?(?:km|mi)\b|\b\d{1,3}[.,]\d{1,2}\s?(?:km|mi)\s?\W{1,3}\s?\d{1,2}:\d{2}""")
    private val activities = spelled(
        "walk, walking, run, running, ride, cycling, hike, hiking, swim, swimming, rowing, koşu, yürüyüş, bisiklet, yüzme, lauf, laufen, spaziergang, radfahren, radfahrt, wandern, wanderung, schwimmen, " +
            "course à pied, marche, vélo, randonnée, natation, carrera, correr, caminata, caminar, ciclismo, senderismo, natación, corrida, caminhada, trilha, natação, lari, bersepeda, berenang",
    )

    // Money that is kept account of: what comes in stands beside what goes out.
    private val income = spelled("income, incomes, gelir, gelirler, einnahmen, revenus, recettes, ingresos, receitas, receita, pemasukan, salary, maaş")
    private val expense = spelled("expense, expenses, gider, giderler, harcamalar, ausgaben, dépenses, gastos, despesas, gastos do mês, pengeluaran, spending")

    private val shoppingLists = spelled(
        "shopping list, grocery list, groceries, to buy, alışveriş listesi, market listesi, alınacaklar, einkaufsliste, einkaufszettel, liste de courses, " +
            "lista de la compra, lista del súper, lista de compras, daftar belanja",
    )

    // Medicine.
    private val strength = Regex("""(?i)(?<![\d.,])\d{1,4}(?:[.,]\d+)?\s?(?:mg|mcg|µg|μg|ug)\b(?!\s?/)""")
    private val pieces = Regex("""(?i)\b\d{1,3}\s?(?:pills?|tablets?|tabletten?|comprim\p{L}+|kapsül|capsul\p{L}*|kapseln?|gélules?|hap|pastillas?|cápsulas?|pil|kaplet)\b""")

    // Feeds.
    private val handle = Regex("""(?:^|\s)@[A-Za-z0-9_.]{3,30}\b""")
    private val federated = Regex("""@[\w.-]{2,30}@[\w-]+\.[a-z]{2,}""")
    private val age = Regex("""(?i)(?:^|\p{L}{2}.*[\s·•*-])\d{1,2}\s?(?:s|m|h|d|w|min|dk|sa|g|std|j|jam)$""")
    private val answers = Regex("""(?i)(?<![\d.,(])\d[\d.,]*k?\s*(?:comments?|yorum|kommentare?|commentaires?|comentarios?|comentários?|komentar|repl(?:y|ies)|yanıt|antworten|réponses?|respuestas?|respostas?|balasan|boosts?|reposts?|retweets?)\b""")

    // Video.
    private val watched = Regex("""(?i)\d[\d.,]*\s*(?:k|m|b|mn|mio\.?|mil|rb|jt)?\s*(?:views|görüntülen?me|aufrufe|vues|visualiza\p{L}+|x ditonton)\b.*(?:ago|önce|vor|il y a|hace|há|lalu)\b|(?:vor|il y a|hace|há) \d+.*(?:aufrufe|vues|visualiza)""")
    private val subscribers = Regex("""(?i)\d[\d.,]*\s*(?:k|m|b|mn|mio\.?|mil|rb|jt)?\s*(?:subscribers?|abone|abonnenten|abonnés|suscriptores|inscritos)\b""")

    // The command line.
    private val prompt = Regex("""^\W{0,4}[$#]\s?(?:sudo|apt|pkg|cd|ls|ssh|git|npm|pip|docker|curl|wget|nmap|ping|python\d?|node|make|gcc|clang|cat|echo|vim?|nano|adb|brew|\./)\b""")
    private val address = Regex("""(?<![\d.])(?:\d{1,3}\.){3}\d{1,3}(?![\d.])""")
    private val install = Regex("""(?i)\b(?:sudo|apt|apt-get|pkg|pip3?|npm|brew|dnf|pacman) (?:install|update|upgrade|-S\w*)\b|command not found|permission denied""")

    // Receipts whose prices stand in a column of their own.
    private val bare = Regex("""^\W*(?:RM|TL|TRY|USD|EUR|R\$|Rp|[₺$€£])?\s?\d{1,3}(?:[.,]\d{3})*[.,]\d{2}\s?(?:TL|€|₺|SR|ZRL|[A-Z])?\W*$""")
    private val total = Regex("""(?i)^\W*(?:grand |sub ?|net |genel |ara )?(?:total|toplam|summe|gesamt\p{L}*|jumlah|à payer|a pagar|cash|nakit|change)\b""")

    /** [lines] as in [TextSigns.of]. */
    fun of(lines: List<String>): List<TextSigns.Sign> = buildList {
        val text = lines.joinToString("\n")
        val plain = lines.map { SearchText.tokenize(it).joinToString(" ") }
        // What has more words than this is a sentence, in which a street or a walk is only talked about.
        val short = lines.filterIndexed { index, _ -> plain[index].count { it == ' ' } < MOST_WORDS }
        fun count(pattern: Regex) = lines.count { pattern.containsMatchIn(it) }
        fun add(subcategory: Subcategory, points: Int) = add(TextSigns.Sign(subcategory, points))

        val labels = plain.filter { it in settingsLabels }.toSet().size
        val isTitled = plain.take(5).any { line -> line.count { it == ' ' } < 3 && line.split(' ').any { it in settingsTitle } }
        if (labels >= 5) add(Subcategory.TECHNOLOGY_SETTINGS, 6)
        else if (labels >= 3) add(Subcategory.TECHNOLOGY_SETTINGS, if (isTitled) 6 else 4)
        else if (labels == 2 && isTitled) add(Subcategory.TECHNOLOGY_SETTINGS, 5)

        val times = count(timed)
        val stations = short.count { station.containsMatchIn(it) }
        if (times >= 2) {
            val isTable = plain.take(6).any { it in departures }
            val points = (if (isTable) 3 else 0) + (if (stations >= 3) 4 else if (stations == 2) 2 else 0) + (if (count(soon) >= 2) 2 else 0)
            // Only "now" and two times: anything that has just happened.
            if (points >= 3) add(Subcategory.TRAVEL_TICKET_TRANSPORT, points)
        }

        val prices = lines.count { bare.matches(it) }
        val streets = short.count { street.containsMatchIn(it) }
        val kinds = places.count { kind -> short.any { kind.containsMatchIn(it) } }
        if (prices < 2) {
            val named = (if (streets >= 6) 4 else if (streets >= 3) 2 else 0) + (if (kinds >= 6) 4 else if (kinds >= 4) 3 else 0)
            if (named >= 3 && lines.size >= MANY_NAMES) add(Subcategory.TRAVEL_MAP_LOCATION, named)
        }
        if (way.containsMatchIn(text)) add(Subcategory.TRAVEL_MAP_LOCATION, 4)

        val tracks = track.findAll(text).count()
        if (tracks >= 2) add(Subcategory.HEALTH_FITNESS, 4)
        val done = activities.count { name -> plain.any { line -> line.count { it == ' ' } < 5 && " $line ".contains(" $name ") } }
        if (done >= 2) add(Subcategory.HEALTH_FITNESS, if (done >= 3) 4 else 2)

        fun has(names: Set<String>) = plain.any { line -> line.count { it == ' ' } < 4 && line.split(' ').any { it in names } }
        if (has(income) && has(expense)) add(TextSigns.Sign(CatalogCategory.FINANCE, null, 4))

        // A list has a heading and short lines below it.
        if (lines.size >= 5 && plain.take(6).any { it in shoppingLists }) add(TextSigns.Sign(CatalogCategory.SHOPPING, null, 3))

        val strengths = strength.findAll(text).count()
        if (strengths >= 2) add(Subcategory.HEALTH_PRESCRIPTION_MEDICATION, 2)
        if (pieces.containsMatchIn(text)) add(Subcategory.HEALTH_PRESCRIPTION_MEDICATION, 2)

        val handles = count(handle)
        val ages = count(age)
        if (federated.containsMatchIn(text) && handles >= 1) add(Subcategory.SOCIAL_POST, 3)
        if (handles >= 3) add(Subcategory.SOCIAL_POST, 3)
        if (ages >= 2 && (handles >= 1 || ages >= 3)) add(Subcategory.SOCIAL_POST, 2)
        if (answers.containsMatchIn(text)) add(Subcategory.SOCIAL_POST, 3)

        if (count(watched) >= 2) add(Subcategory.SOCIAL_VIDEO, 3)
        if (subscribers.containsMatchIn(text)) add(Subcategory.SOCIAL_VIDEO, 3)

        if (prompt.containsMatchIn(text) || lines.any { prompt.containsMatchIn(it) }) add(Subcategory.TECHNOLOGY_CODE, 3)
        if (address.containsMatchIn(text)) add(Subcategory.TECHNOLOGY_CODE, 2)
        if (install.containsMatchIn(text)) add(Subcategory.TECHNOLOGY_CODE, 3)

        if (prices >= 3 && lines.any { total.containsMatchIn(it) }) add(Subcategory.RECEIPTS_MARKET_RECEIPT, 3)
    }

    private const val MOST_WORDS = 7
    private const val MANY_NAMES = 10
}
