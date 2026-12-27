package com.baris.screenshotvault.core.insight

/** The city behind an airport code, for naming a trip. Codes that are not listed are shown as they are. */
object Airports {
    private val cities = (
        "IST,SAW İstanbul|ESB Ankara|ADB İzmir|AYT Antalya|DLM Dalaman|BJV Bodrum|TZX Trabzon|COV,ADA Adana|GZT Gaziantep|VAN Van|ERZ Erzurum|KYA Konya|" +
            "ASR Kayseri|NAV Nevşehir|SZF Samsun|DIY Diyarbakır|HTY Hatay|MLX Malatya|EZS Elazığ|OGU Ordu|RZV Rize|LHR,LGW,STN,LTN,LCY London|MAN Manchester|" +
            "EDI Edinburgh|DUB Dublin|CDG,ORY Paris|NCE Nice|LYS Lyon|MRS Marseille|FRA Frankfurt|MUC München|BER Berlin|DUS Düsseldorf|HAM Hamburg|CGN Köln|" +
            "STR Stuttgart|VIE Wien|ZRH Zürich|GVA Genève|AMS Amsterdam|BRU Bruxelles|MAD Madrid|BCN Barcelona|AGP Málaga|PMI Palma|LIS Lisboa|OPO Porto|" +
            "FCO,CIA Roma|MXP,LIN Milano|VCE Venezia|NAP Napoli|ATH Athens|SKG Thessaloniki|PRG Praha|BUD Budapest|WAW Warszawa|KRK Kraków|CPH København|OSL Oslo|" +
            "ARN Stockholm|HEL Helsinki|OTP București|SOF Sofia|BEG Beograd|SJJ Sarajevo|SKP Skopje|TIA Tirana|TBS Tbilisi|BUS Batumi|GYD Baku|JFK,EWR,LGA New York|" +
            "LAX Los Angeles|SFO San Francisco|ORD Chicago|MIA Miami|BOS Boston|IAD Washington|YYZ Toronto|MEX Ciudad de México|CUN Cancún|GRU,CGH São Paulo|" +
            "GIG,SDU Rio de Janeiro|BSB Brasília|SSA Salvador|EZE,AEP Buenos Aires|SCL Santiago|BOG Bogotá|LIM Lima|CGK Jakarta|DPS Bali|SUB Surabaya|YIA Yogyakarta|" +
            "SIN Singapore|KUL Kuala Lumpur|BKK Bangkok|HND,NRT Tokyo|KIX Osaka|ICN Seoul|HKG Hong Kong|DXB Dubai|AUH Abu Dhabi|DOH Doha|JED Jeddah|MED Medina|CAI Cairo"
        ).split('|').flatMap { entry -> entry.substringBefore(' ').split(',').map { it to entry.substringAfter(' ') } }.toMap()

    /** "IST → AYT" leads to Antalya, "İstanbul → Ankara" to Ankara. */
    fun destination(place: String): String = place.substringAfter('→').trim().let { cities[it] ?: it }

    fun origin(place: String): String? = if ('→' !in place) null else place.substringBefore('→').trim().let { cities[it] ?: it }
}
