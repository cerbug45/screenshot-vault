package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.core.text.StatusBar
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory
import java.time.LocalDate

/** What kind of document an image is. Stored by name: never rename. */
enum class DocumentType(val travel: Boolean = false, val spending: Boolean = false) {
    /** The text has been read and is no document this app knows. */
    NONE,
    RECEIPT(spending = true), INVOICE(spending = true), PAYMENT, ORDER, WARRANTY,
    FLIGHT(travel = true), HOTEL(travel = true), TRANSPORT(travel = true), EVENT(travel = true),
    APPOINTMENT, PRESCRIPTION, HEALTH, IDENTITY,
}

/** What money was spent on. Stored by name: never rename. */
enum class Spending { GROCERIES, DINING, TRANSPORT, BILLS, HEALTH, CLOTHING, ELECTRONICS, HOME, TRAVEL, LEISURE, EDUCATION, OTHER }

data class LineItem(val name: String, val minor: Long?)

/** Whatever is null was not clearly there. Nothing in here is guessed. */
data class DocumentFacts(
    val type: DocumentType = DocumentType.NONE,
    val confidence: Float = 0f,
    val merchant: String? = null,
    val day: LocalDate? = null,
    val minute: Int? = null,
    val endDay: LocalDate? = null,
    val totalMinor: Long? = null,
    val currency: String? = null,
    val taxMinor: Long? = null,
    val reference: String? = null,
    val place: String? = null,
    val items: List<LineItem> = emptyList(),
    val spending: Spending? = null,
)

/** Reads receipts, invoices, tickets, bookings and similar documents from recognised text, by rules and on the device. */
object DocumentReader {
    /** Also covers [SensitiveScanner], which reads in the same go. Raise this whenever results can change, so that stored texts are read again. What the user corrected stays. */
    const val VERSION = 4

    private class Rule(val type: DocumentType, strong: String, weak: String, vararg val fits: Subcategory) {
        val strong = Words(strong)
        val weak = Words(weak)
    }

    private val rules = listOf(
        Rule(
            DocumentType.INVOICE,
            "fatura,e-fatura,e-arşiv fatura,invoice,rechnung,rechnungsnummer,facture,factura,fatura no,nota fiscal,faktur,faktur pajak,tax invoice",
            "vergi dairesi,vkn,ettn,due date,fällig,échéance,vencimiento,vencimento,jatuh tempo,son ödeme tarihi,vat,ust-id,cnpj,nif,npwp,abone no",
            Subcategory.RECEIPTS_BILL,
        ),
        Rule(
            DocumentType.RECEIPT,
            "fiş no,yazar kasa,ökc,bilgi fişi,z no,receipt,kassenbon,kassenzettel,bon-nr,ticket de caisse,ticket de compra,recibo,cupom fiscal,struk,struk belanja",
            "toplam,topkdv,kdv,kasiyer,kasa,nakit,para üstü,total,subtotal,cash,change,cashier,summe,mwst,bar,tva,espèces,iva,efectivo,cambio,troco,dinheiro,tunai,kembalian,ppn,teşekkür ederiz,thank you,vielen dank,merci,gracias,obrigado,terima kasih",
            Subcategory.RECEIPTS_MARKET_RECEIPT,
        ),
        Rule(
            DocumentType.PAYMENT,
            "dekont,dekontu,ödeme alındı,ödeme makbuzu,havale,para transferi,payment received,payment confirmation,transfer complete,transfer successful,überweisung,zahlungsbestätigung,virement,confirmation de paiement,transferencia realizada,comprobante de pago,comprovante,pix enviado,bukti transfer,transfer berhasil,bukti pembayaran",
            "eft,fast,pix,transferencia,iban,gönderen,alıcı,sender,recipient,empfänger,bénéficiaire,beneficiario,beneficiário,penerima,işlem tutarı,amount,betrag,montant,importe,valor,nominal",
            Subcategory.FINANCE_BANK_RECEIPT,
        ),
        Rule(
            DocumentType.WARRANTY,
            "garanti belgesi,garanti süresi,garanti bitiş,warranty,warranty card,guarantee certificate,garantieschein,garantiekarte,bon de garantie,certificado de garantía,certificado de garantia,termo de garantia,kartu garansi,garansi",
            "seri no,serial number,seriennummer,numéro de série,número de serie,número de série,nomor seri,garanti,garantie,garantía,garantia",
            Subcategory.RECEIPTS_WARRANTY,
        ),
        Rule(
            DocumentType.ORDER,
            "siparişiniz,sipariş no,sipariş numarası,sipariş özeti,order number,order summary,order confirmation,bestellnummer,bestellbestätigung,numéro de commande,confirmation de commande,número de pedido,resumen del pedido,número do pedido,resumo do pedido,nomor pesanan,rincian pesanan",
            "kargo,sepet,teslimat,shipping,delivery,lieferung,livraison,envío,entrega,pengiriman,toplam,total",
            Subcategory.SHOPPING_CART_ORDER,
        ),
        Rule(
            DocumentType.FLIGHT,
            "biniş kartı,uçuş no,uçuşunuz,boarding pass,boarding time,flight number,your flight,bordkarte,flugnummer,carte d'embarquement,numéro de vol,tarjeta de embarque,cartão de embarque,nomor penerbangan",
            "uçuş,flight,flug,vol,vuelo,voo,boarding,penerbangan,kapı,koltuk,yolcu,pnr,havalimanı,gate,seat,passenger,airport,terminal,sitz,flughafen,porte,siège,passager,aéroport,puerta,asiento,pasajero,aeropuerto,portão,assento,passageiro,aeroporto,gerbang,kursi,penumpang,bandara",
            Subcategory.TRAVEL_FLIGHT,
        ),
        Rule(
            DocumentType.HOTEL,
            "otel rezervasyonu,giriş tarihi,çıkış tarihi,hotelbuchung,anreise,abreise,réservation d'hôtel,reserva de hotel,hospedagem,reservasi hotel,menginap,booking confirmed,reserva confirmada,réservation confirmée,buchung bestätigt,rezervasyonunuz onaylandı",
            "otel,oteli,hotel,check-in,check-out,arrivée,départ,llegada,salida,entrada,gece,oda,misafir,konaklama,rezervasyon,night,nights,room,guest,guests,booking,nächte,zimmer,gäste,nuit,nuits,chambre,noche,noches,habitación,huéspedes,noite,noites,quarto,hóspedes,malam,kamar,tamu",
            Subcategory.TRAVEL_ACCOMMODATION,
        ),
        Rule(
            DocumentType.TRANSPORT,
            "otobüs bileti,tren bileti,sefer no,peron,feribot bileti,train ticket,bus ticket,fahrkarte,bahnticket,gleis,billet de train,billete de tren,billete de autobús,andén,passagem de ônibus,tiket kereta,tiket bus,kereta api",
            "yht,sefer,feribot,platform,quai,voiture,plataforma,kalkış,varış,koltuk,yolcu,departure,arrival,seat,passenger,abfahrt,ankunft,sitzplatz,départ,arrivée,salida,llegada,partida,chegada,poltrona,keberangkatan,kedatangan,bilet,ticket,billet,billete,bilhete,tiket",
            Subcategory.TRAVEL_TICKET_TRANSPORT,
        ),
        Rule(
            DocumentType.EVENT,
            "konser bileti,tiyatro bileti,etkinlik bileti,sinema bileti,concert ticket,event ticket,admit one,eintrittskarte,billet de concert,entrada general,ingresso,konser musik,tiket acara",
            "konser,tiyatro,sinema,festival,concert,theatre,konzert,theater,théâtre,spectacle,concierto,teatro,show,salon,sahne,sıra,kapı açılış,doors open,venue,row,section,einlass,reihe,salle,rang,ouverture des portes,sala,fila,puertas,setor,fileira,abertura dos portões,panggung,bilet,ticket,billet,entrada,tiket",
        ),
        Rule(
            DocumentType.APPOINTMENT,
            "randevunuz,randevu tarihi,randevu bilgileri,appointment confirmed,your appointment,terminbestätigung,ihr termin,rendez-vous confirmé,cita médica,agendamento,janji temu",
            "randevu,appointment,termin,rendez-vous,cita,consulta,doktor,dr,hastane,poliklinik,klinik,doctor,clinic,hospital,arzt,praxis,médecin,hôpital,médico,clínica,rumah sakit,saat,uhr",
            Subcategory.HEALTH_APPOINTMENT,
        ),
        Rule(
            DocumentType.PRESCRIPTION,
            "reçete,e-reçete,reçete no,prescription,ordonnance,receta médica,receita médica,resep dokter,resep obat",
            "rezept,receta,mg,tablet,kapsül,doz,günde,eczane,dose,pharmacy,tabletten,apotheke,comprimé,pharmacie,comprimidos,farmacia,cápsulas,farmácia,apotek,dosis,sehari",
            Subcategory.HEALTH_PRESCRIPTION_MEDICATION,
        ),
        Rule(
            DocumentType.HEALTH,
            "tahlil sonuçları,laboratuvar sonuçları,tahlil,epikriz,sağlık raporu,lab results,blood test,test results,laborbefund,blutbild,arztbrief,analyse de sang,résultats d'analyses,análisis de sangre,resultados de laboratorio,exame de sangue,resultado de exames,hasil laboratorium",
            "hemoglobin,glukoz,kolesterol,referans aralığı,glucose,cholesterol,reference range,referenzbereich,hémoglobine,valeurs de référence,hemoglobina,glucosa,valores de referencia,glicose,hasta,patient,paciente,pasien",
            Subcategory.HEALTH_LAB_RESULT,
        ),
        Rule(
            DocumentType.IDENTITY,
            "kimlik kartı,t.c. kimlik no,tc kimlik no,sürücü belgesi,pasaport,identity card,driving licence,driver license,passport,personalausweis,führerschein,reisepass,carte d'identité,permis de conduire,passeport,documento de identidad,permiso de conducir,pasaporte,carteira de identidade,carteira nacional de habilitação,passaporte,kartu tanda penduduk,surat izin mengemudi,paspor",
            "nik,doğum tarihi,uyruğu,seri no,son geçerlilik,date of birth,nationality,valid until,geburtsdatum,staatsangehörigkeit,gültig bis,date de naissance,nationalité,fecha de nacimiento,nacionalidad,válido hasta,data de nascimento,nacionalidade,validade,tanggal lahir,kewarganegaraan,berlaku hingga",
            Subcategory.DOCUMENTS_IDENTITY,
        ),
    )

    private const val ENOUGH = 3

    private val grandTotal = Words("genel toplam,ödenecek tutar,ödenecek,toplam tutar,grand total,amount due,total due,total to pay,gesamtbetrag,zu zahlen,rechnungsbetrag,total à payer,total ttc,montant total,total a pagar,importe total,valor total,total bayar,total pembayaran,grand total")
    private val total = Words("toplam,tutar,total,summe,gesamt,montant,importe,valor,jumlah,işlem tutarı,betrag,amount,nominal")
    private val notTotal = Words("ara toplam,toplam kdv,kdv toplam,topkdv,toplam indirim,indirim,subtotal,sub total,discount,zwischensumme,rabatt,sous-total,remise,descuento,desconto,diskon,puan,para üstü,change,rückgeld,cambio,troco,kembalian,taksit")
    private val tax = Words("kdv,topkdv,toplam kdv,vat,mwst,ust,tva,iva,igv,icms,ppn,sales tax,tax")
    private val money = Words("nakit,kredi kartı,banka kartı,cash,card,visa,mastercard,bar,karte,carte,espèces,tarjeta,efectivo,cartão,dinheiro,tunai,kartu,kasa,kasiyer,tarih,saat,date,time,datum,uhrzeit,fecha,hora,data,tanggal,adet,vkn,tckn,fiş no,tel,mersis")
    private val dateWord = Words("tarih,tarihi,date,datum,fecha,data,tanggal,düzenleme tarihi,işlem tarihi,issue date,rechnungsdatum")
    private val endWord = Words("son ödeme tarihi,son kullanma tarihi,skt,garanti bitiş,garanti bitiş tarihi,bitiş tarihi,çıkış tarihi,çıkış,son geçerlilik,geçerlilik,check-out,check out,valid until,expires,expiry date,expiration date,due date,warranty until,abreise,gültig bis,fällig am,ablaufdatum,départ,valable jusqu'au,date d'expiration,échéance,salida,válido hasta,fecha de vencimiento,vencimiento,caducidad,saída,válido até,validade,data de vencimento,vencimento,berlaku hingga,jatuh tempo,kedaluwarsa")
    private val birthWord = Words("doğum tarihi,date of birth,birth,geburtsdatum,date de naissance,fecha de nacimiento,data de nascimento,tanggal lahir")
    private val startWord = Words("giriş tarihi,giriş,check-in,check in,anreise,arrivée,llegada,entrada,kalkış,departure,abflug,abfahrt,partida,uçuş tarihi,flight date,keberangkatan")
    private val startsWord = Words("biniş,biniş saati,boarding,boarding time,kalkış,kalkış saati,departure,departs,einsteigen,abflug,abfahrt,embarquement,départ,embarque,salida,partida,keberangkatan,randevu saati,başlangıç,doors open,kapı açılış")
    private val company = Regex("""(?i)(\bA\.?\s?Ş\.?|\bLTD\b|\bŞTİ\b|\bGMBH\b|\bS\.?A\.?S?\b|\bLTDA\b|\bINC\b|\bLLC\b|\bPT\b|\bAG\b|\bCo\.)""")
    private val hotel = Words("otel,hotel,oteli,hôtel,resort,hostel,pansiyon,apart,suites")
    private val route = Regex("""(?<![\p{L}\d])([A-ZİŞÇÖÜĞ]{3})\s*(?:-|–|—|→|>|/|to|✈)\s*([A-ZİŞÇÖÜĞ]{3})(?![\p{L}\d])""")

    /** "Gate B42", "Koltuk 14A": a place to be, which only a real ticket names. */
    private val spot = Regex(
        """(?i)(?<!\p{L})(?:gate|kap[ıi]|flugsteig|porte|puerta|port[ãa]o|gerbang|seat|koltuk|sitz(?:platz)?|si[èe]ge|asiento|assento|kursi|peron|gleis|platform)""" +
            """[ :.]{1,3}[a-z]?\d{1,3}[a-z]?(?![\p{L}\d])""",
    )
    private val cities = Regex("""(\p{L}[\p{L} .]{2,24}?)\s*(?:-|–|—|→|>|✈)\s*(\p{L}[\p{L} .]{2,24})""")
    private val reference = Regex(
        """(?i)(?:pnr|rezervasyon(?: no| kodu| numarası)?|booking(?: reference| code| number| no)?|reservation(?: number| code)?|confirmation(?: number| code)?|buchungs(?:nummer|code)|buchungscode|référence|code de réservation|localizador|código de reserva|localizador|kode booking|fiş no|fatura no|sipariş (?:no|numarası)|invoice (?:no|number)|order (?:no|number)|rechnungs(?:nummer|-nr\.?)|bestellnummer|facture n[°o]|numéro de commande|número de pedido|número do pedido|nomor pesanan|receipt (?:no|number))\s*[.:#]*\s*([A-Z0-9][A-Z0-9-]{3,19})""",
    )

    private val spendings = listOf(
        Spending.GROCERIES to Words("market,süpermarket,migros,bim,a101,şok,carrefour,carrefoursa,file,macrocenter,supermarket,grocery,aldi,lidl,rewe,edeka,walmart,tesco,mercadona,indomaret,alfamart,supermercado,supermarkt,supermarché,manav,kasap,fırın"),
        Spending.DINING to Words("restoran,restaurant,lokanta,kafe,cafe,kahve,coffee,starbucks,burger,pizza,döner,kebap,pastane,yemeksepeti,getir yemek,bar,bistro,bakery,padaria,restaurante,rumah makan,warung"),
        Spending.HEALTH to Words("eczane,hastane,klinik,pharmacy,apotheke,pharmacie,farmacia,farmácia,apotek,hospital,dental,diş"),
        Spending.BILLS to Words("elektrik,doğalgaz,su faturası,internet,telekom,turkcell,vodafone,aidat,electricity,gas bill,water bill,strom,stadtwerke,électricité,electricidad,luz,energia,listrik,pln,abone no"),
        Spending.TRANSPORT to Words("akaryakıt,benzin,motorin,shell,opet,petrol ofisi,otopark,taksi,uber,fuel,gas station,parking,taxi,tankstelle,essence,gasolina,combustível,estacionamento,bensin,parkir"),
        Spending.CLOTHING to Words("giyim,ayakkabı,lc waikiki,defacto,koton,zara,mango,h&m,nike,adidas,flo,clothing,shoes,kleidung,schuhe,vêtements,chaussures,ropa,zapatos,roupas,sapatos,pakaian,sepatu"),
        Spending.ELECTRONICS to Words("elektronik,teknosa,mediamarkt,media markt,vatan bilgisayar,laptop,telefon,smartphone,electronics,best buy,apple store,saturn,fnac,electrónica,eletrônicos,elektronik"),
        Spending.HOME to Words("mobilya,ikea,koçtaş,bauhaus,yapı market,furniture,hardware,möbel,baumarkt,meubles,muebles,móveis,perabot"),
        Spending.EDUCATION to Words("kitap,kitabevi,kırtasiye,kurs,okul,book,bookstore,buchhandlung,librairie,librería,livraria,toko buku,gramedia"),
        Spending.LEISURE to Words("sinema,konser,tiyatro,müze,cinema,concert,kino,cinéma,cine,bioskop,spor salonu,gym"),
        Spending.TRAVEL to Words("otel,uçak,hotel,flight,airlines,havayolları,flug,vol,vuelo,voo,penerbangan"),
    )

    /** [subcategory] is what the image was filed under; it only tips the balance. [today] keeps out dates that cannot be. */
    fun read(text: String, category: CatalogCategory?, subcategory: Subcategory?, today: LocalDate): DocumentFacts {
        val lines = StatusBar.removed(text.lines().map { it.trim() }.filter { it.isNotEmpty() })
        if (lines.isEmpty()) return DocumentFacts()
        val lineTokens = lines.map { SearchText.tokenize(it) }
        val tokens = lineTokens.flatten()
        val amounts = lines.map { MoneyReader.find(it) }
        // A line that names a total and an amount to go with it say that this is a bill, not text about one.
        val hasTotal = totalOf(lineTokens, amounts) != null && (grandTotal.isIn(tokens) || total.isIn(tokens))
        val scored = rules.map { rule ->
            // A second strong phrase confirms the first; weak ones only support.
            val strong = rule.strong.count(tokens)
            val score = minOf(strong, 3) * 2 + minOf(rule.weak.count(tokens), 4) + (if (subcategory in rule.fits) 2 else 0) +
                (if (rule.type.spending && hasTotal) 1 else 0)
            Triple(rule.type, if (strong > 0 || subcategory in rule.fits) score else 0, strong)
        }.sortedByDescending { it.second }
        val best = scored.first()
        var type = if (best.second >= ENOUGH) best.first else DocumentType.NONE
        val paid = amounts.any { it.isNotEmpty() }
        // Anything about money needs an amount: an article on invoices is not an invoice.
        if ((type.spending || type == DocumentType.PAYMENT) && !paid) type = DocumentType.NONE
        val found = totalOf(lineTokens, amounts)
        val currency = found?.currency ?: amounts.flatten().firstNotNullOfOrNull { it.currency }
        val dates = DayReader.find(lines.joinToString("\n"), monthBeforeDay = currency == "USD")
            .filterNot { birthWord.isIn(lineTokens[it.line]) || (it.line > 0 && birthWord.isIn(lineTokens[it.line - 1]) && lineTokens[it.line].size <= 4) }
        val code = lines.firstNotNullOfOrNull { line ->
            reference.find(line)?.groupValues?.get(1)?.uppercase()?.takeIf { code -> code.any { it.isDigit() } || code.length in 5..8 }
        }
        // A ticket or a booking is for a day, a time, a route or a seat: a page about hotels has none of them.
        val isForSomething = dates.isNotEmpty() || code != null || lines.any {
            DayReader.time(it) != null || route.containsMatchIn(it) || spot.containsMatchIn(it)
        }
        if (type.travel && !isForSomething) type = DocumentType.NONE
        if (type == DocumentType.NONE) return DocumentFacts()
        val margin = best.second - scored[1].second
        val confidence = (0.5f + 0.06f * minOf(best.second, 6) + 0.03f * minOf(margin, 4)).coerceAtMost(0.98f)

        val taxed = if (type.spending) lineAmount(lineTokens, amounts) { tax.isIn(it) }?.takeIf { it.minor < (found?.minor ?: Long.MAX_VALUE) } else null
        fun dated(words: Words) = dates.firstOrNull { words.isIn(lineTokens[it.line]) }
            ?: dates.firstOrNull { it.line > 0 && words.isIn(lineTokens[it.line - 1]) }
        val end = dated(endWord)?.day
        val past = !(type.travel || type == DocumentType.APPOINTMENT)
        val start = (dated(startWord)?.takeIf { type.travel } ?: dated(dateWord))?.day?.takeIf { it != end }
            ?: dates.map { it.day }.firstOrNull { it != end && (!past || !it.isAfter(today.plusDays(1))) }
        val day = start?.takeUnless { past && it.isAfter(today.plusDays(1)) }
        val items = if (type == DocumentType.RECEIPT || type == DocumentType.ORDER) items(lines, lineTokens, amounts) else emptyList()
        val merchant = merchant(type, lines, lineTokens)
        return DocumentFacts(
            type = type,
            confidence = confidence,
            merchant = merchant,
            day = day,
            minute = if (day == null) null else timeNear(lines, dates.firstOrNull { it.day == day }?.line, type),
            endDay = end?.takeIf { day == null || !it.isBefore(day) },
            totalMinor = found?.minor,
            currency = currency.takeIf { found != null },
            taxMinor = taxed?.minor,
            reference = code,
            place = if (type == DocumentType.FLIGHT || type == DocumentType.TRANSPORT) placeOf(lines, lineTokens) else null,
            items = items,
            spending = if (type.spending) spendingOf(tokens, category) else null,
        )
    }

    /** From where to where: two airport codes, or two names with a dash or arrow between them on a line of their own. */
    private fun placeOf(lines: List<String>, tokens: List<List<String>>): String? {
        val codes = lines.firstNotNullOfOrNull { route.find(it) }
        // "Kapı - Koltuk" is a heading.
        val names = lines.indices.firstOrNull { at -> cities.matches(lines[at]) && rules.none { it.weak.isIn(tokens[at]) || it.strong.isIn(tokens[at]) } }
            ?.let { cities.matchEntire(lines[it]) }
        return (names ?: codes)?.let { "${it.groupValues[1].trim()} → ${it.groupValues[2].trim()}" }
    }

    /** The amount on, or right below, the line that calls itself the total; the largest one if there are several. */
    private fun totalOf(tokens: List<List<String>>, amounts: List<List<Money>>): Money? {
        fun plain(line: List<String>) = notTotal.isIn(line)
        return lineAmount(tokens, amounts) { grandTotal.isIn(it) && !plain(it) }
            ?: lineAmount(tokens, amounts) { total.isIn(it) && !plain(it) && !tax.isIn(it) }
            // A payment slip may only show one amount and no word for it.
            ?: amounts.flatten().filter { it.currency != null }.distinct().singleOrNull()
    }

    private fun lineAmount(tokens: List<List<String>>, amounts: List<List<Money>>, wanted: (List<String>) -> Boolean): Money? =
        tokens.indices.filter { wanted(tokens[it]) }.mapNotNull { at ->
            amounts[at].lastOrNull() ?: amounts.getOrNull(at + 1)?.singleOrNull()?.takeIf { tokens[at + 1].none { word -> word.length > 3 && word.all { it.isLetter() } } }
        }.maxByOrNull { it.minor }

    private fun items(lines: List<String>, tokens: List<List<String>>, amounts: List<List<Money>>): List<LineItem> {
        val end = tokens.indexOfFirst { grandTotal.isIn(it) || total.isIn(it) || notTotal.isIn(it) }.let { if (it < 0) lines.size else it }
        return (0 until end).mapNotNull { at ->
            val price = amounts[at].lastOrNull() ?: return@mapNotNull null
            if (tax.isIn(tokens[at]) || money.isIn(tokens[at])) return@mapNotNull null
            // The price ends the line; what is before it, without a leading count or tax rate, is the name.
            val name = lines[at].replace(Regex("""\s*[*%]?\s*(?:%\s?\d{1,2}\s+)?[*₺€$£]?\s?\d[\d.,]*\s*(?:TL|TRY|EUR|USD|€|₺|\$)?\s*[A-Z*]?$"""), "")
                .replace(Regex("""^\d+\s*(?:x|X|\*|adet)\s+"""), "").trim(' ', '*', '-', '.', ':')
            if (name.count { it.isLetter() } < 3 || name.length > 60) null else LineItem(name, price.minor)
        }.take(MAX_ITEMS)
    }

    private fun merchant(type: DocumentType, lines: List<String>, tokens: List<List<String>>): String? {
        if (type == DocumentType.IDENTITY || type == DocumentType.HEALTH || type == DocumentType.PRESCRIPTION || type == DocumentType.PAYMENT) return null
        if (type == DocumentType.HOTEL) {
            lines.indices.firstOrNull { hotel.isIn(tokens[it]) && tokens[it].size in 2..7 && MoneyReader.find(lines[it]).isEmpty() && endWord.endIn(tokens[it]) < 0 }?.let { return clean(lines[it]) }
        }
        val head = lines.indices.take(8)
        val named = head.firstOrNull { company.containsMatchIn(lines[it]) && tokens[it].size >= 2 }
        val first = head.firstOrNull { at ->
            val letters = lines[at].count { it.isLetter() }
            letters >= 3 && letters * 2 >= lines[at].length && tokens[at].size <= 6 && !money.isIn(tokens[at]) &&
                !total.isIn(tokens[at]) && rules.none { it.strong.isIn(tokens[at]) } && DayReader.find(lines[at]).isEmpty() && MoneyReader.find(lines[at]).isEmpty()
        }
        return (named ?: first)?.let { clean(lines[it]) }
    }

    private fun clean(line: String): String? = line.trim(' ', '*', '-', '.', ':', '#', '=', '|').take(60).takeIf { name -> name.count { it.isLetter() } >= 2 }

    private fun timeNear(lines: List<String>, dayLine: Int?, type: DocumentType): Int? {
        val near = dayLine?.let { at -> listOf(at, at + 1, at - 1).filter { it in lines.indices } }.orEmpty()
        val said = lines.indices.filter { startsWord.isIn(SearchText.tokenize(lines[it])) }
        // Before any other time of day comes one that stands with a word for when it begins, or right below it.
        val order = if (type.travel || type == DocumentType.APPOINTMENT) said + said.map { it + 1 }.filter { it in lines.indices } + near + lines.indices else near
        return order.firstNotNullOfOrNull { DayReader.time(lines[it].replace(Regex("""\d{1,2}[./-]\d{1,2}[./-]\d{2,4}"""), " ")) }
    }

    private fun spendingOf(tokens: List<String>, category: CatalogCategory?): Spending =
        spendings.map { it.first to it.second.count(tokens) }.filter { it.second > 0 }.maxByOrNull { it.second }?.first
            ?: when (category) {
                CatalogCategory.FOOD -> Spending.DINING
                CatalogCategory.HEALTH -> Spending.HEALTH
                CatalogCategory.TRAVEL -> Spending.TRAVEL
                CatalogCategory.TECHNOLOGY -> Spending.ELECTRONICS
                else -> Spending.OTHER
            }

    private const val MAX_ITEMS = 60

    fun writeItems(items: List<LineItem>): String? = items.takeIf { it.isNotEmpty() }
        ?.joinToString("\n") { "${it.name.replace('\t', ' ').replace('\n', ' ')}\t${it.minor ?: ""}" }

    fun readItems(stored: String?): List<LineItem> = stored.orEmpty().lines().filter { it.isNotBlank() }
        .map { LineItem(it.substringBefore('\t'), it.substringAfter('\t', "").toLongOrNull()) }
}
