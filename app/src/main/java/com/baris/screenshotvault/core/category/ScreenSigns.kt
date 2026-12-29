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
            "background updates, account, theme mode, app theme, theme color, night mode, interface, interface language, font family, backups, " +
            "cache, behavior, customization, color customization, airplane mode, hotspot, app icon, week starts on, first day of week, time format, date format, autoplay, lock screen, wallpaper, developer options",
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

    /** "Show ...", "Enable ...": switches, whatever they are for. The verb stands first in some languages and last in others. */
    private val switches = Regex(
        """(?i)^\W{0,3}(?:enable|disable|show|hide|allow|display|import|export|manage|customize|change|reset|autoplay|afficher|masquer|activer|désactiver|autoriser|exporter|importer|""" +
            """mostrar|ocultar|activar|desactivar|ativar|desativar|permitir|exportar|importar|tampilkan|sembunyikan|aktifkan|nonaktifkan|izinkan|ekspor|impor) \p{L}|""" +
            """ (?:göster|gizle|etkinleştir|izin ver|özelleştir|dışa aktar|içe aktar|sıfırla|anzeigen|ausblenden|aktivieren|deaktivieren|zulassen|exportieren|importieren|verwalten|anpassen)\W{0,3}$""",
    )

    // Files and the inner parts of a phone.
    private val folders = spelled(
        "alarms, android, audiobooks, dcim, documents, download, downloads, movies, music, notifications, pictures, podcasts, recordings, ringtones, screenshots, camera, " +
            "belgeler, indirilenler, filmler, müzik, resimler, dokumente, musik, bilder, téléchargements, musique, images, documentos, descargas, música, imágenes, imagens, dokumen, unduhan, gambar",
    )
    private val storagePath = Regex("""(?i)/storage/emulated|/sdcard|internal (?:shared )?storage|dahili (?:paylaşılan )?depolama|interner (?:gemeinsamer )?speicher|stockage interne|almacenamiento interno|armazenamento interno|penyimpanan internal|C:\\""")
    private val fileSize = Regex("""(?<![\p{L}\d])\d[\d.,]*\s?(?:[KMGT]i?B|kB)(?![\p{L}/])""")
    private val transferRate = Regex("""(?<![\p{L}\d])\d[\d.,]*\s?(?:[KMG]i?[Bb]|kB|kb|Mbit|Kbit)(?:/s|ps)(?!\p{L})""")
    private val fileName = Regex("""(?i)[\w-]\.(?:apk|zip|iso|deb|exe|msi|rar|7z|tar|gz|dmg|img|bin|dll|xml|json|ya?ml|log|csv|epub|mkv)\b""")
    private val packageName = Regex("""\b(?:com|org|net|io|android)\.[a-z][a-z0-9_]*\.[A-Za-z][\w.]*""")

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
    /** Whoever draws the map is named on it. */
    private val credit = Regex("""(?i)openstreetmap|\bmap data\b|\bleaflet\b|\bmapbox\b|kartendaten|harita verileri|données cartographiques|datos (?:del mapa|de mapas)|dados do mapa|data peta""")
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

    private val nutrients = spelled(
        "carbs, carbohydrates, fat, saturated fat, protein, fiber, fibre, sugar, sodium, calories, cholesterol, karbonhidrat, yağ, doymuş yağ, lif, şeker, sodyum, kalori, kohlenhydrate, " +
            "fett, eiweiß, ballaststoffe, zucker, kalorien, salz, glucides, lipides, protéines, fibres, sucres, carbohidratos, grasas, proteínas, fibra, azúcares, calorías, " +
            "carboidratos, gorduras, fibras, açúcares, calorias, karbohidrat, lemak, serat, gula, natrium",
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

    // Music and comics.
    private val shelves = spelled(
        "songs, albums, artists, playlists, genres, tracks, şarkılar, albümler, sanatçılar, çalma listeleri, titel, alben, künstler, interpreten, titres, chansons, artistes, canciones, " +
            "álbumes, artistas, listas de reproducción, músicas, álbuns, lagu, artis, daftar putar",
    )
    private val howMany = Regex("""(?i)(?<![\d.,])\d{1,5}\s?(?:songs?|tracks?|albums?|şarkı|parça|albüm|titel|alben|titres?|morceaux|canciones|pistas|álbumes?|músicas|faixas|álbuns|lagu)\b""")
    private val lasts = Regex("""\p{L}.*[•·»|-]\s?\d{1,2}:[0-5]\d$""")
    private val issue = Regex("""(?i)(?<!\p{L})(?:ch|vol|bd|cap|bl)\.\s?\d{1,4}\b""")

    // Conversations, one below the other: a name, what was said last, and when.
    private val moment = Regex("""(?i)^\W{0,2}(?:(?:[01]?\d|2[0-3])[:.][0-5]\d(?:\s?[ap]\.?m\.?)?|\d{1,2}\.? (?:de )?\p{L}{3,9}\.?|\p{L}{3,9} \d{1,2}|yesterday|dün|gestern|hier|ayer|ontem|kemarin)\W{0,3}$""")

    private val sentence = Regex("""\p{L}{2}.* .*\p{L}{2}[.!?…]\W{0,4}$""")

    // The command line.
    private val prompt = Regex("""^\W{0,4}[$#]\s?(?:sudo|apt|pkg|cd|ls|ssh|git|npm|pip|docker|curl|wget|nmap|ping|python\d?|node|make|gcc|clang|cat|echo|vim?|nano|adb|brew|\./)\b""")
    private val address = Regex("""(?<![\d.])(?:\d{1,3}\.){3}\d{1,3}(?![\d.])""")
    private val install = Regex("""(?i)\b(?:sudo|apt|apt-get|pkg|pip3?|npm|brew|dnf|pacman) (?:install|update|upgrade|-S\w*)\b|command not found|permission denied""")

    // Receipts whose prices stand in a column of their own.
    private val bare = Regex("""^\W*(?:RM|TL|TRY|USD|EUR|R\$|Rp|[₺$€£])?\s?\d{1,3}(?:[.,]\d{3})*[.,]\d{2}\s?(?:TL|€|₺|SR|ZRL|[A-Z])?\W*$""")
    private val total = Regex("""(?i)^\W*(?:grand |sub ?|net |genel |ara )?(?:total|toplam|summe|gesamt\p{L}*|jumlah|à payer|a pagar|cash|nakit|change)\b""")

    private val span = Regex("""^\W{0,3}\d{1,2}(?:[:.][0-5]\d)?(?:\s?[AaPp]\.?[Mm]\.?)?\s?[-–—]\s?\d{1,2}[:.][0-5]\d(?:\s?[AaPp]\.?[Mm]\.?)?\W{0,3}$""")

    /** A day in a calendar: the gym, the dentist and a flight stand below each other, and the picture is of none of them. */
    fun isAgenda(lines: List<String>): Boolean = lines.count { span.matches(it) } >= 3

    /** [all]: the lines as in [TextSigns.of]. */
    fun of(all: List<String>): List<TextSigns.Sign> = buildList {
        // No row of a screen is longer than this. A pattern that has to look at every place in a line gets slow on long ones.
        val lines = all.map { it.take(LONGEST_ROW) }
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
        val switched = short.count { switches.containsMatchIn(it) }
        if (switched >= 3) add(Subcategory.TECHNOLOGY_SETTINGS, if (isTitled || labels >= 1) 5 else 3)

        val stored = plain.filter { it in folders }.toSet().size
        if (stored >= 4) add(Subcategory.TECHNOLOGY_DEVICE, 5)
        if (storagePath.containsMatchIn(text)) add(Subcategory.TECHNOLOGY_DEVICE, 3)
        if (fileSize.findAll(text).count() >= 3) add(TextSigns.Sign(CatalogCategory.TECHNOLOGY, null, 2))
        if (transferRate.containsMatchIn(text)) add(TextSigns.Sign(CatalogCategory.TECHNOLOGY, null, 3))
        if (fileName.findAll(text).count() >= 2) add(TextSigns.Sign(CatalogCategory.TECHNOLOGY, null, 2))
        val packages = packageName.findAll(text).count()
        if (packages >= 1) add(TextSigns.Sign(CatalogCategory.TECHNOLOGY, null, if (packages >= 3) 5 else 2))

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
        if (credit.containsMatchIn(text)) add(Subcategory.TRAVEL_MAP_LOCATION, 5)

        val tracks = track.findAll(text).count()
        if (tracks >= 2) add(Subcategory.HEALTH_FITNESS, 4)
        val done = activities.count { name -> plain.any { line -> line.count { it == ' ' } < 5 && " $line ".contains(" $name ") } }
        if (done >= 2) add(Subcategory.HEALTH_FITNESS, if (done >= 3) 4 else 2)

        fun has(names: Set<String>) = plain.any { line -> line.count { it == ' ' } < 4 && line.split(' ').any { it in names } }
        if (has(income) && has(expense)) add(TextSigns.Sign(CatalogCategory.FINANCE, null, 4))

        // A list has a heading and short lines below it.
        if (lines.size >= 5 && plain.take(6).any { it in shoppingLists }) add(TextSigns.Sign(CatalogCategory.SHOPPING, null, 3))

        val eaten = plain.filter { it in nutrients }.toSet().size
        if (eaten >= 3) add(Subcategory.HEALTH_FITNESS, if (eaten >= 4) 5 else 3)

        val strengths = strength.findAll(text).count()
        if (strengths >= 2) add(Subcategory.HEALTH_PRESCRIPTION_MEDICATION, 2)
        if (pieces.containsMatchIn(text)) add(Subcategory.HEALTH_PRESCRIPTION_MEDICATION, 2)

        val handles = count(handle)
        val ages = count(age)
        if (federated.containsMatchIn(text) && handles >= 1) add(Subcategory.SOCIAL_POST, 3)
        if (handles >= 3) add(Subcategory.SOCIAL_POST, 3)
        // Without a name to go with it, "3h" may be the age of a piece of news.
        if (ages >= 2 && handles >= 1) add(Subcategory.SOCIAL_POST, 2)
        if (answers.containsMatchIn(text)) add(Subcategory.SOCIAL_POST, 3)

        if (count(watched) >= 2) add(Subcategory.SOCIAL_VIDEO, 3)
        if (subscribers.containsMatchIn(text)) add(Subcategory.SOCIAL_VIDEO, 3)

        val tabs = plain.filter { it in shelves }.toSet().size
        if (tabs >= 2) add(Subcategory.ENTERTAINMENT_MUSIC, if (tabs >= 3) 5 else 3)
        val counted = howMany.findAll(text).count()
        if (counted >= 1) add(Subcategory.ENTERTAINMENT_MUSIC, if (counted >= 2) 4 else 2)
        if (count(lasts) >= 2) add(Subcategory.ENTERTAINMENT_MUSIC, 2)
        if (count(issue) >= 3) add(Subcategory.ENTERTAINMENT_BOOK, 5)

        val moments = lines.count { moment.matches(it) }
        val said = lines.count { sentence.containsMatchIn(it) }
        if (moments >= 2 && said >= 2 && prices == 0) add(Subcategory.SOCIAL_CHAT, if (moments >= 4 && said >= 4) 5 else 2)

        if (prompt.containsMatchIn(text) || lines.any { prompt.containsMatchIn(it) }) add(Subcategory.TECHNOLOGY_CODE, 3)
        if (address.containsMatchIn(text)) add(Subcategory.TECHNOLOGY_CODE, 2)
        if (install.containsMatchIn(text)) add(Subcategory.TECHNOLOGY_CODE, 3)

        if (prices >= 3 && lines.any { total.containsMatchIn(it) }) add(Subcategory.RECEIPTS_MARKET_RECEIPT, 3)
    }

    private const val LONGEST_ROW = 160
    private const val MOST_WORDS = 7
    private const val MANY_NAMES = 10
}
