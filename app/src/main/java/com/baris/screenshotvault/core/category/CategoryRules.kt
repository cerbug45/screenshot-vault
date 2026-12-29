package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory

/** Consecutive words as SearchText spells them. With [prefix] the last one may go on, which covers Turkish endings. */
internal class Term(val words: List<String>, val prefix: Boolean, val weight: Int, val isName: Boolean) {
    val key: String get() = words.joinToString(" ") + if (prefix) "*" else ""
}

/** What speaks for a category: its own terms and those of its subcategories. */
internal class CategoryRule(
    val category: CatalogCategory,
    general: List<Term>,
    val subcategories: Map<Subcategory, List<Term>>,
) {
    /** Each term once, at its highest weight. */
    val all: List<Term> = (general + subcategories.values.flatten()).sortedByDescending { it.weight }.distinctBy { it.key }
}

/**
 * The words and phrases the classifier goes by, in the app's seven languages (Turkish, English, German, French, Spanish,
 * Portuguese, Indonesian).
 *
 * - key: says what the picture is, all by itself. Only phrases that hardly occur in any other context belong here.
 * - strong, medium, weak: 3, 2 and 1 points. No single one of them is enough.
 * - names: brands and apps. However many are there, they count as one medium term: a bank statement lists shops and
 *   streaming services, and is neither.
 *
 * A word ending in `*` also matches longer ones. Keep such stems long: "maç*" would also be "MacBook".
 */
internal object CategoryRules {
    private const val KEY = 4

    private fun terms(key: String = "", strong: String = "", medium: String = "", weak: String = "", names: String = ""): List<Term> =
        listOf(key to KEY, strong to 3, medium to 2, weak to 1, names to 2).flatMapIndexed { index, (list, weight) ->
            list.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                .map { Term(SearchText.tokenize(it.removeSuffix("*")), it.endsWith("*"), weight, isName = index == 4) }
        }

    private fun rule(category: CatalogCategory, general: List<Term>, vararg subcategories: Pair<Subcategory, List<Term>>) =
        CategoryRule(category, general, subcategories.toMap())

    val all: List<CategoryRule> = listOf(
        rule(
            CatalogCategory.SHOPPING,
            terms(
                key = "shopping list, grocery list, groceries list, alışveriş listesi, market listesi, einkaufsliste, einkaufszettel, " +
                    "liste de courses, lista de la compra, lista del súper, lista de compras, daftar belanja",
                medium = "groceries, indirim*, discount*, rabatt*, réduction, descuento*, desconto*, diskon",
                weak = "fiyat, fiyatı, price, preis, prix, precio, preço, harga, satıcı, seller, verkäufer, vendeur, vendedor, penjual, " +
                    "stok, stokta, stokta var, in stock, auf lager, en stock, em estoque, stok tersedia, beden, größe, taille, talla, " +
                    "tamanho, ukuran, değerlendirme, ratings, terjual, taksit, sem juros, sale, soldes, rebajas, promoção, alışveriş*, " +
                    "qty, beden seçin, renk, colour, color, farbe, condition, shipping free, mağaza, store, satışta, alıcı koruması",
                names = "trendyol, hepsiburada, n11, çiçeksepeti, amazon, ebay, etsy, aliexpress, temu, shein, zalando, otto, shopee, " +
                    "tokopedia, lazada, bukalapak, mercado libre, mercado livre, magazine luiza, cdiscount, fnac, walmart, zara, ikea, " +
                    "letgo, sahibinden com, dolap, kleinanzeigen, vinted, leboncoin, wallapop, olx, marketplace, blibli, americanas, " +
                    "el corte inglés, asos, h m, mango, decathlon, mediamarkt, teknosa, vatan bilgisayar, best buy, costco",
            ),
            Subcategory.SHOPPING_PRODUCT to terms(
                key = "sepete ekle, add to cart, add to basket, add to bag, in den einkaufswagen, in den warenkorb, ajouter au panier, " +
                    "añadir al carrito, agregar al carrito, añadir a la cesta, adicionar ao carrinho, adicionar à sacola, " +
                    "masukkan keranjang, tambah ke keranjang, direkt kaufen, ajouter à mon panier, tambah keranjang, pilih varian, " +
                    "seçenekleri gör ve satın al, in den korb",
                strong = "hemen al, şimdi al, buy now, buy it now, jetzt kaufen, acheter maintenant, comprar ahora, comprar agora, " +
                    "beli sekarang, ilan tarihi, ikinci el, versand möglich, privater nutzer, kimden sahibinden, fazer oferta, " +
                    "teklif ver, make an offer, remise en main propre, add to list, ürün açıklaması, ürün özellikleri, product details, " +
                    "produktdetails, descripción del producto, descrição do produto, deskripsi produk, lengan panjang, chat penjual, " +
                    "hubungi penjual, beden tablosu, size guide, größentabelle, guide des tailles, guía de tallas",
                medium = "kargo bedava, ücretsiz kargo, free delivery, free shipping, kostenloser versand, livraison gratuite, " +
                    "envío gratis, frete grátis, gratis ongkir, benzer ürünler, similar items, kuponlu ürün, takaslı, satıcıya sor, " +
                    "mağazaya git, visit the store, in den warenkorb legen, zum shop, spesifikasi, garanti süresi, preis vb, vb, zustand, " +
                    "state neuf, estado nuevo, novo com etiqueta, sold by, ships from, verkauf durch, vendu par, vendido por, dijual oleh",
                weak = "ürün*, product, products, artikel, produit, producto, produto, produk, reviews",
            ),
            Subcategory.SHOPPING_CART_ORDER to terms(
                key = "sipariş özeti, siparişiniz alındı, siparişiniz onaylandı, siparişlerim, sipariş detayı, order summary, " +
                    "order total, order confirmation, thanks for your order, thank you for your order, place your order, " +
                    "bestellübersicht, bestellbestätigung, ihre bestellung, récapitulatif de la commande, votre commande, " +
                    "resumen del pedido, gracias por tu pedido, resumo do pedido, pedido confirmado, rincian pesanan, pesanan diproses, " +
                    "sepeti onayla, your bag, continue to payment, proceed to checkout, alışverişi tamamla, zur kasse, " +
                    "valider mon panier, passer la commande, finalizar compra, tramitar pedido, fechar pedido, buat pesanan, " +
                    "siparişi tamamla, siparişi onayla, sipariş durumu, order status, order placed, bestellung aufgegeben, " +
                    "commande confirmée, pedido realizado, compra aprovada, compra realizada, pesanan selesai, pesanan dikirim",
                strong = "sepetim, sepetiniz, sipariş no, sipariş numarası, order number, your cart, shopping cart, warenkorb, panier, " +
                    "carrito, carrinho, keranjang, bestellnummer, numéro de commande, número de pedido, número do pedido, nomor pesanan, " +
                    "no pesanan, tekrar satın al, buy again, beli lagi, estimated shipping, order details, siparişinizi aldık, " +
                    "siparişin hazırlanıyor, siparişiniz hazırlanıyor, iade talebi, iade oluştur, return requested, start a return, " +
                    "retoure, demande de retour, devolución, devolução, pengembalian",
                medium = "sipariş*, checkout, my orders, order details, bestellung*, commande, pedido*, pesanan, teslim edildi, " +
                    "total belanja, you may also like, bunları da beğenebilirsin, teslimat adresi, delivery address, lieferadresse, " +
                    "adresse de livraison, dirección de envío, endereço de entrega, alamat pengiriman, order again, ongkos kirim",
            ),
            Subcategory.SHOPPING_SHIPPING to terms(
                key = "kargoya verildi, kargo takip, gönderi takip, dağıtıma çıktı, tracking number, out for delivery, track package, " +
                    "track your package, your package, sendungsnummer, sendungsverfolgung, ihr paket, numéro de suivi, votre colis, " +
                    "suivre mon colis, número de seguimiento, código de rastreio, nomor resi, lacak paket, kargonuz, gönderiniz, " +
                    "paketiniz dağıtımda, teslim edildi kargo, your parcel, arriving today, arriving tomorrow, delivery attempt, " +
                    "ihre sendung, sendung verfolgen, sendungsstatus, suivi de colis, en cours de livraison, tu paquete, su envío, " +
                    "seguimiento de envío, sua encomenda, seu pacote, objeto postado, objeto saiu para entrega, status pengiriman, " +
                    "paket anda, paket sedang dikirim",
                strong = "takip numarası, takip no, aras kargo, yurtiçi kargo, mng kargo, sürat kargo, ptt kargo, en camino, en reparto, " +
                    "dağıtım şubesinde, dağıtım merkezi, transfer merkezinde, şubeden teslim, tahmini teslim, zustellung heute, " +
                    "in zustellung, paketshop, packstation, abholbereit, point relais, punto de recogida, código de rastreamento",
                medium = "kargo*, shipping, shipped, delivery, versand, lieferung, zustellung, livraison, envío, entrega, pengiriman, " +
                    "paketiniz, package, parcel, colis, paquete, encomenda, tahmini teslimat, teslimat kodu, kurir",
                names = "dhl, ups, fedex, usps, dpd, gls, colissimo, chronopost, correos, seur, correios, jne, sicepat",
            ),
            Subcategory.SHOPPING_COUPON_DEAL to terms(
                key = "indirim kodu, kupon kodu, promosyon kodu, promo code, coupon code, discount code, gutscheincode, rabattcode, " +
                    "code promo, código promocional, código de descuento, código de desconto, cupom de desconto, kode promo, kode voucher",
                strong = "black friday, efsane cuma, cyber monday, flash sale, vente flash, son saatler, bugüne özel, sana özel, " +
                    "sınırlı süre, limited time, ends tonight, nur heute, offre limitée, solo hoy, só hoje, hanya hari ini, clearance, " +
                    "outlet",
                medium = "kupon*, coupon*, voucher*, gutschein*, cupón, cupom, fırsat, fırsatı, fırsatlar*, kampanya*, deals, angebot*, " +
                    "oferta*, promo, promosyon, promotion, promotions, bon plan, ofertas, cashback, puan kazan",
            ),
            Subcategory.SHOPPING_WISHLIST to terms(
                key = "favorilerim, istek listesi, wishlist, wish list, wunschliste, merkzettel, liste d'envies, lista de deseos, " +
                    "lista de desejos",
                strong = "fiyat düştü, fiyatı düştü, price dropped, price drop",
            ),
        ),
        rule(
            CatalogCategory.RECEIPTS,
            terms(
                medium = "kdv, topkdv, makbuz*, receipt, receipts, subtotal, sub total, vkn, mwst, tva, iva, quittung, beleg, reçu, " +
                    "recibo, struk, kuitansi, ara toplam, zwischensumme, sous total, cnpj, satın aldınız, vergi dahil, inkl mwst, " +
                    "tax included, ttc, ht, amount paid, paid on, ödeme yöntemi, payment method, zahlungsart, mode de paiement, " +
                    "método de pago, forma de pagamento, metode pembayaran",
                weak = "toplam, tutar, tutarı, total, vat, tax, nakit, cash, espèces, efectivo, dinheiro, tunai, ödeme*, payment, summe, " +
                    "betrag, montant, importe, valor, jumlah, kredi kartı, banka kartı, visa, mastercard, carte bancaire, tarjeta, " +
                    "cartão, adet, debit, approved, amex, maestro, saldo dibayar, bayar, kasa, kasse, pos, tarih, saat",
            ),
            Subcategory.RECEIPTS_MARKET_RECEIPT to terms(
                key = "guest check, cash sale, cash sales, cash bill, official receipt, satış fişi, ödeme fişi, yazar kasa, yazarkasa, bilgi fişi, para üstü, payment receipt, kassenbon, kassenzettel, " +
                    "bon nr, rückgeld, ticket de caisse, factura simplificada, ticket de compra, cupom fiscal, struk belanja, change due, " +
                    "customer copy, sale transaction, balance to pay, müşteri nüshası, işyeri nüshası, kundenbeleg, exemplaire client, " +
                    "copia cliente, via cliente, nfc e, danfe, ekü no, mali değeri yoktur",
                strong = "slip no, gst reg no, gst id, vat reg no, inv no, rounding adj, rounding adjustment, fiş no, toplam kdv, kasiyer, cashier, troco, thank you for your purchase, vielen dank für ihren einkauf, " +
                    "merci de votre visite, gracias por su compra, obrigado pela preferência, bizi tercih ettiğiniz, amount tendered, " +
                    "items in transaction, kembalian, auth code, onay kodu, terminal id, işyeri no, z no, ekü, kassierer, caissier, " +
                    "cajero, kasir, ppn, items sold, number of items, anzahl artikel, artikelanzahl, bon no",
                medium = "gratuity, tip, total ttc, geg bar, loyalty points, money kart, paro puan, store hours, gst, hst, vat no, " +
                    "ust id, steuernummer, siret, change, operador",
                weak = "thank you, teşekkür ederiz, danke, merci, gracias, obrigado, terima kasih, approved",
                names = "migros, bim, a101, şok market, carrefoursa, carrefour, rewe, edeka, aldi, lidl, tesco, walmart, mercadona, " +
                    "indomaret, alfamart, trader joe's, shell, opet, petrol ofisi, starbucks, mcdonald, burger king, ikea, home depot, " +
                    "dm drogerie, rossmann, watsons, lc waikiki, monoprix, auchan, leclerc, pingo doce, pão de açúcar, transmart, " +
                    "hypermart, superindo, esso, aral, repsol, galp, pertamina",
            ),
            Subcategory.RECEIPTS_BILL to terms(
                key = "e fatura, e arşiv fatura, fatura no, fatura tutarı, elektrik faturası, su faturası, doğalgaz faturası, " +
                    "internet faturası, telefon faturası, faturanız, faturayı öde, vergiler dahil toplam, invoice number, tax invoice, " +
                    "amount due, bill to, electricity bill, water bill, gas bill, phone bill, your bill, rechnungsnummer, rechnungsdatum, " +
                    "stromrechnung, numéro de facture, facture n, net à payer, número de factura, factura de luz, factura de la luz, " +
                    "nota fiscal, boleto, conta de luz, faktur pajak, tagihan listrik, total tagihan, electricity statement, " +
                    "votre facture, télécharger la facture, facture internet, facture d'électricité, tu factura, su factura, " +
                    "factura telefónica, sua fatura, fatura disponível, sua conta, conta de água, conta de energia, segunda via, " +
                    "tagihan anda, bayar tagihan, tagihan air, ihre rechnung, telefonrechnung, handyrechnung, gasrechnung, " +
                    "nebenkostenabrechnung, ceza tutarı, trafik cezası, aidat ödemesi, aidat bildirimi, borç bilgisi",
                strong = "billing period, vergi dairesi, hesaplanan kdv, due date, date d'échéance, fecha de vencimiento, jatuh tempo, " +
                    "gesamtbetrag, zahlbar bis, abschlag, total à payer, zu zahlen, zu zahlender betrag, total a pagar, son ödeme, " +
                    "please pay, pay by, prélèvement, meter reading, ilk endeks, son endeks, kwh, zählerstand, código de barras, " +
                    "linha digitável, virtual account, faturalı hat, billing address, bill date, statement date",
                medium = "fatura, faturası, faturalar*, invoice*, bill, billing, rechnung, facture, factura, faktur, tagihan, " +
                    "son ödeme tarihi, tesisat no, abone no, ödenecek tutar, vencimento, stadtwerke, importe total, fatura dönemi, " +
                    "fatura tarihi, müşteri no, müşteri numarası, kundennummer, customer number, account number, numéro client, " +
                    "número de cliente, nº de cliente, id pelanggan, kullanım detayı, aidat, invoice date",
                weak = "dönem, periode",
            ),
            Subcategory.RECEIPTS_SUBSCRIPTION to terms(
                key = "abonelik ücreti, aboneliğiniz, aboneliği yönet, subscription renewal, your subscription, manage subscription, " +
                    "next billing date, membership will renew, ihr abonnement, votre abonnement, tu suscripción, sua assinatura, " +
                    "langganan anda, otomatik olarak yenilenir, otomatik yenilenir, automatically renews, renews automatically, " +
                    "auto renew, verlängert sich automatisch, se renouvelle automatiquement, se renueva automáticamente, " +
                    "renovação automática, diperpanjang otomatis, aboneliğin, üyeliğin yenilendi, plan renewed, abonnement verlängert, " +
                    "cancel anytime",
                strong = "subscription renews, sonraki ödeme, next payment, your plan, current plan, planın, mevcut planın, üyelik, " +
                    "membership, free trial, ücretsiz deneme, probeabo, essai gratuit, prueba gratuita, teste grátis, uji coba gratis, " +
                    "ay başına, per month, pro monat, par mois, al mes, por mês, per bulan",
                medium = "abonelik*, subscription*, abonnement*, suscripción, langganan, billed monthly, billed annually, aylık plan, " +
                    "yıllık plan",
                weak = "aylık, yıllık, monthly, yearly, premium, membership",
            ),
            Subcategory.RECEIPTS_WARRANTY to terms(
                key = "garanti belgesi, garanti kapsamı, warranty card, limited warranty, garantieschein, garantiekarte, bon de garantie, " +
                    "certificado de garantía, certificado de garantia, kartu garansi, garanti şartları, garanti sertifikası, " +
                    "garantiebedingungen, conditions de garantie, garantía limitada, termo de garantia",
                strong = "warranty, warranted, garansi",
                medium = "garanti süresi, seri no, serial number, seriennummer, yetkili servis, yetkili satıcı, servis fişi, " +
                    "purchase date, satın alma tarihi, date d'achat, kaufdatum",
            ),
        ),
        rule(
            CatalogCategory.TRAVEL,
            terms(
                medium = "rezervasyon*, reservation*, booking*, réservation*, buchung*, reserva, reservasi, seyahat, seyahatin, " +
                    "your trip, meine reisen, mes voyages, mis viajes, minhas viagens, perjalanan anda, itinerary, reiseplan",
                weak = "yolcu*, passenger*, tatil*, trip, travel, reise, voyage, viaje, viagem, perjalanan, yolculuk, localizador, " +
                    "reservation confirmed",
            ),
            Subcategory.TRAVEL_FLIGHT to terms(
                key = "boarding pass, biniş kartı, uçuş no, flight number, bordkarte, carte d'embarquement, tarjeta de embarque, " +
                    "cartão de embarque, pnr, uçağa biniş, son çağrı, flight status, flugstatus, statut du vol, estado del vuelo, " +
                    "status do voo, status penerbangan, e ticket itinerary, bagaj hakkı, baggage claim, bagaj alım",
                strong = "your flight, uçuşunuz, uçuşu, kabin bagajı, online check in, cabin baggage, check in kapandı, web check in, " +
                    "flight details, mobile boarding pass, seat map, hand baggage, checked baggage, handgepäck, bagage cabine, " +
                    "equipaje de mano, bagagem de mão, bagasi kabin, 1 stop, 1 aktarma, direct flight, direktflug, vol direct, " +
                    "vuelo directo, voo direto, penerbangan langsung",
                medium = "uçuş, uçuşlar*, flight, flights, havalimanı, havaalanı, airport, gate, boarding, flug, flughafen, aéroport, " +
                    "vuelo, aeropuerto, voo, penerbangan, bandara, aktarmasız, nonstop, embarquement, embarque, einsteigen, departures, " +
                    "arrivals, gidiş dönüş, round trip, one way, hin und rückflug, aller retour, ida y vuelta, ida e volta, pulang pergi, " +
                    "layover, havalandı, airlines, havayolları, hava yolları",
                weak = "vol, kapı, porte, puerta, portão, gerbang, terminal, delayed, rötarlı, indi, landed, seat",
                names = "turkish airlines, pegasus, ajet, sunexpress, lufthansa, ryanair, easyjet, air france, iberia, latam, garuda, " +
                    "emirates",
            ),
            Subcategory.TRAVEL_ACCOMMODATION to terms(
                key = "ücretsiz iptal, free cancellation, kostenlose stornierung, annulation gratuite, cancelación gratis, " +
                    "cancelamento grátis, hosted by, ev sahibi, entire home, entire place, entire apartment, yer sahibi, your stay, " +
                    "konaklamanız, ihr aufenthalt, votre séjour, tu estancia, sua estadia, menginap di, çift kişilik oda, double room, " +
                    "twin room, doppelzimmer, chambre double, habitación doble, quarto duplo, tatil köyü",
                strong = "giriş tarihi, rezervasyonunuz onaylandı, booking confirmed, buchung bestätigt, réservation confirmée, " +
                    "reserva confirmada, kahvaltı dahil, breakfast included, frühstück inklusive, petit déjeuner inclus, " +
                    "desayuno incluido, café da manhã incluído, gecelik, per night, pro nacht, rezervasyonunuz alınmıştır, " +
                    "reservation confirmed, her şey dahil, all inclusive, yarım pansiyon, half board, tam pansiyon, otelin kuralları, " +
                    "house rules, front desk, resepsiyon, late checkout, bed and breakfast, room service, wifi password, zimmernummer, " +
                    "pay at the property, otelde öde",
                medium = "otel, oteli, oteller*, hotel*, hôtel, konaklama*, hostel*, pousada, penginapan, pansiyon, resort, check in, " +
                    "check out, nights, nächte, nuits, noches, noites, anreise, abreise, guests, gäste, voyageurs, huéspedes, hóspedes, " +
                    "oda seç, loft, villa, apart, bungalov, suit, oda tipi, room type, kişi başı, erwachsene, adultes, adultos, dewasa",
                weak = "gece, misafir, yetişkin, room, zimmer, chambre, habitación, quarto, kamar, giriş, çıkış, host, stay, adults, " +
                    "malam, tamu",
                names = "booking com, airbnb, agoda, trivago, hotels com, traveloka",
            ),
            Subcategory.TRAVEL_TICKET_TRANSPORT to terms(
                key = "otobüs bileti, tren bileti, train ticket, bus ticket, fahrkarte, billet de train, billet électronique, " +
                    "billete de tren, billete de autobús, passagem de ônibus, tiket kereta, kereta api, e bilet, e tiket, uçak bileti, " +
                    "vapur saatleri, feribot bileti, ferry ticket, your train, ihre fahrt, reiseverbindung, fahrplan, votre trajet, " +
                    "horaires, tu billete, seu bilhete, sua passagem, bilhete eletrônico, stasiun, kereta, fahrschein, istanbulkart, " +
                    "akbil, metro hattı, tren saatleri, ihre fahrkarte, ticket anzeigen",
                strong = "peron, sefer no, gleis, sitzplatz, vagon, yolcu adı, passenger name, sefer, umstieg, umsteigen, correspondance, " +
                    "trasbordo, conexão, baldeação, wg platz, vagon no, hbf, bahnhof, estación, estação, terminal bus, sonraki tren, " +
                    "sonraki otobüs, next train, next bus, tarif kereta, sparpreis, 2 klasse, bus stop, haltestelle",
                medium = "bilet, bileti, ticket, tickets, billet, billete, bilhete, tiket, otogar*, aşti, yht, tcdd, abfahrt, departs, " +
                    "koltuk, gerbong, keberangkatan, gl, wg, gün içi, tek yön, jalur, metrobüs, tramvay, marmaray, tram, u bahn, s bahn, " +
                    "subway, vapur, feribot, ferry, penumpang, tgv, voiture, peron no, taksi, uber, bolt, bitaksi, martı, sürücü, gare, " +
                    "arrêt, parada, durak, naik, coche",
                weak = "kalkış, varış, seat, departure, arrival, départ, arrivée, salida, llegada, partida, chegada, kursi, asiento, " +
                    "assento, siège, wagen, coach, platform, hat, linie, ligne, linha, línea, bus, train, zug, ice, ave, plaza, platz, " +
                    "tren, otobüs, ride, metro",
                names = "kamil koç, pamukkale turizm, metro turizm, obilet, deutsche bahn, sncf, renfe, flixbus, amtrak, enuygun, " +
                    "blablacar, grab, gojek, uber, bolt, bitaksi, ouigo, eurostar, traveloka, tiket com, kai access",
            ),
            Subcategory.TRAVEL_MAP_LOCATION to terms(
                key = "route to, route from, search here, burada ara, hier suchen, rechercher ici, buscar aquí, busca aquí, busque aqui, " +
                    "pesquise aqui, telusuri di sini, nearby stations, yakındaki duraklar, saved places, kayıtlı yerler, " +
                    "yol tarifi, get directions, google maps, wegbeschreibung, route starten, cómo llegar, como chegar, petunjuk arah, " +
                    "rotayı başlat, start navigation, navigation starten, démarrer la navigation, iniciar ruta, iniciar rota, " +
                    "mulai navigasi, eta, varış saati tahmini, yakınımda",
                strong = "en hızlı rota, fastest route, schnellste route, itinéraire, ruta más rápida, haritalar, trafik yoğunluğu, " +
                    "light traffic, heavy traffic, trafik normal, trafik yoğun, sağa dönün, sola dönün, turn right, turn left, " +
                    "rechts abbiegen, links abbiegen, tournez à droite, tournez à gauche, gira a la derecha, vire à direita, belok kanan, " +
                    "belok kiri, satellite, street view, yürüyüş, toplu taşıma, avoid tolls",
                medium = "directions, navigasyon, rota, km kaldı, dakika kaldı, maps, harita, karte öffnen, mapa, peta, ruta, rute, " +
                    "trafik, traffic, verkehr, trafic",
                weak = "konum, location, standort, ubicación, open now, nearby, map, route",
            ),
            Subcategory.TRAVEL_PLACE to terms(
                key = "gezilecek yerler, places to visit, things to do in, tourist attraction*, top attractions, sehenswürdigkeiten, " +
                    "que faire à, qué ver en, o que fazer em, tempat wisata, görülecek yerler, gezi planı, gezi rotası, 3 günlük gezi, " +
                    "travel itinerary, day trip, points of interest, reisetipps, à voir à, lieux à visiter, lugares para visitar, " +
                    "pontos turísticos, itinerari, destinasi wisata",
                strong = "giriş ücreti, entrance fee, entry fee, eintrittspreis, prix d'entrée, precio de entrada, tiket masuk",
                medium = "gezi rehberi, travel guide, reiseführer, walking tour, müzeleri, müzesi, 1 gün, day 1, tag 1, jour 1, día 1, " +
                    "dia 1, hari 1",
            ),
        ),
        rule(
            CatalogCategory.FOOD,
            terms(
                medium = "kcal per serving, porsiyon, portion, servings, serves, personen, personnes, personas, porções, porsi",
                weak = "yemek, yemekler*, kalori, pizza, burger, tavuk, soğan, domates, döner, kebap, dürüm, ayran, çorba, çorbası, " +
                    "salata, coffee, kahve, soup, salad, chicken, pasta, sandwich, peynir, zeytin, et, köfte, pilav, makarna, tatlı, " +
                    "baklava, lahmacun, pide, simit, börek, cheese, bread, steak, beef, fries, fish, salmon, shrimp, rice, sauce, " +
                    "grilled, roasted, fried, käse, brot, hähnchen, rindfleisch, fisch, pommes, fromage, poulet, boeuf, poisson, frites, " +
                    "riz, queso, pollo, carne, pescado, arroz, patatas, ensalada, queijo, frango, peixe, batata, feijão, nasi, ayam, " +
                    "ikan, mie, sambal, goreng, es teh, sate, bakso, suco, jugo, tea, çay, latte, espresso, cappuccino, beer, bira, wine, " +
                    "şarap, dessert",
            ),
            Subcategory.FOOD_RECIPE to terms(
                key = "yapılışı, yemek tarifi, pişirme süresi, ingredients, preheat the oven, zutaten, ingrédients, temps de cuisson, " +
                    "ingredientes, modo de preparo, modo de preparación, bahan bahan, cara membuat, hazırlanışı, nasıl yapılır tarif, " +
                    "pişirme önerisi, für 4 personen, pour 4 personnes, para 4 personas, rende 4 porções, untuk 4 porsi, cara memasak, " +
                    "elaboración, étapes de préparation, preparation steps, method 1",
                strong = "malzemeler, hazırlanışı, recipe, prep time, cook time, zubereitung, backofen, recette, derece fırında, pişirme, " +
                    "hazırlama, hazırlık 10 dk, kochzeit, backzeit, tempo de preparo, tiempo de preparación, waktu memasak, bumbu halus, " +
                    "bumbu, bahan, önceden ısıtılmış, vorheizen, préchauffer, precalienta, preaqueça, unter rühren, köcheln, mijoter, " +
                    "tuz karabiber, salt and pepper, salz und pfeffer, sel et poivre, sal y pimienta, sal e pimenta",
                medium = "tarifi, tarifler, tarifleri, yemek kaşığı, çay kaşığı, su bardağı, çay bardağı, tablespoon*, teaspoon*, tbsp, " +
                    "tsp, cuillère*, cucharada*, xícara*, sdm, sdt, siung, fırında, fırına, kabartma tozu, kavurun, karıştırın, yoğurun, " +
                    "doğrayın, pişirin, minced, chopped, whisk, rezept, preparación, préparation, ekleyin, karıştırıp, haşlayın, " +
                    "kızartın, süzün, rendeleyin, dinlendirin, stir, boil, drain, season, knead, serve, rühren, kochen, schneiden, " +
                    "mélanger, ajouter, couper, mezclar, añade, cocinar, cortar, misture, adicione, cozinhe, corte, tumis, rebus, aduk, " +
                    "iris, haluskan, tuz, salt, salz, sel, sal, garam, zeytinyağı, olive oil, olivenöl, huile d'olive, aceite de oliva, " +
                    "azeite, minyak",
                weak = "tarif, pişir*, flour, mehl, farine, harina, farinha, sugar, butter, bake, cook, cooked, cooking, simmer, garlic, " +
                    "yumurta, eggs, eier, œufs, huevos, ovos, bawang, cup, cups",
            ),
            Subcategory.FOOD_RESTAURANT_MENU to terms(
                key = "ana yemekler, main courses, restoran menüsü, hauptgerichte, plats principaux, platos principales, menú del día, " +
                    "pratos principais, dinner menu, lunch menu, small plates, from the grill, catch of the day, ızgaralar, ara sıcaklar, " +
                    "soğuk mezeler, sıcak mezeler, tageskarte, mittagskarte, menu du jour, plat du jour, carta de vinos, menu makanan, " +
                    "menu minuman, daftar menu, makanan utama, prato do dia, chef's special, günün menüsü, set menu, kahvaltı tabağı, " +
                    "serpme kahvaltı",
                strong = "başlangıçlar, starters, appetizers, desserts, tatlılar, vorspeisen, nachspeisen, postres, sobremesas, " +
                    "masa ayırt, book a table, reserve a table, tisch reservieren, menüyü gör, sides, salads, sandwiches, burgers, " +
                    "cocktails, wine list, soups, breakfast, brunch, kahvaltı, mezeler, salatalar, çorbalar, pizzalar, sıcak içecekler, " +
                    "soğuk içecekler, getränke, salate, suppen, beilagen, boissons, salades, soupes, bebidas, ensaladas, saladas, " +
                    "acompanhamentos, porções, minuman, camilan, gluten free, glutensiz, vejetaryen, vegetarian, vegan, vegetarisch, " +
                    "végétarien, gratuity added, servis dahil",
                medium = "restoran, restoranı, restaurant, restaurants, lokanta, lokantası, bistro, menü, speisekarte, carte entrées, " +
                    "plats, mains, içecekler, beverages, primeros, segundos, postre, meze, tabağı, porsiyon, mekan, reservation, " +
                    "rezervasyon yap, cuisine, şef, chef, warung, rumah makan, brasserie, trattoria, cafetería, lanchonete",
                weak = "menu, menú, cardápio, cafe, kafe",
            ),
            Subcategory.FOOD_DELIVERY_ORDER to terms(
                key = "yemeksepeti, getir yemek, trendyol yemek, migros yemek, yemek siparişi, uber eats, doordash, grubhub, ifood, " +
                    "gofood, grabfood, shopeefood, lieferando, deliveroo, just eat, food delivery, kurye yolda, temassız teslimat, " +
                    "pedido em preparo, pedido saiu para entrega, taxa de entrega, pesanan sedang disiapkan, pesanan sedang diantar, " +
                    "driver sedang, restoran siparişi hazırlıyor, restaurant is preparing, preparing your order, your courier, " +
                    "your dasher, ihr essen, dein essen, votre livreur, tu repartidor, su repartidor, restoranı değerlendir",
                strong = "talheres, çatal bıçak, cutlery, kuryen, driver, rider, livreur, entregador, repartidor, minimum sepet, " +
                    "min sepet tutarı, delivery fee",
                medium = "kurye*, courier, pizzaria, pizzeria, glovo",
                names = "getir, zomato, rappi, talabat, wolt, foodora, menulog, swiggy, grab food, shopee food",
            ),
        ),
        rule(
            CatalogCategory.SOCIAL,
            terms(
                medium = "beğeni, beğenme, likes, liked, repost*, retweet*, yorum, yorumlar*, yorumun, comments, gefällt, kommentare, " +
                    "j'aime, commentaires, me gusta, comentarios, curtidas, comentários, suka, komentar",
                weak = "paylaş, share, shares, reply, yanıtla, yanıt, story, hikaye*, hours ago, day ago, days ago, saat önce, gün önce, " +
                    "il y a, vor stunden, partager, compartir, compartilhar, teilen, bagikan, jam yang lalu, following, trending, gündem, " +
                    "için öne çıkanlar, for you, sana özel, keşfet, explore, reels, live, canlı yayın, dm, highlights, öne çıkanlar, tag, " +
                    "etiketle, group, grup, gruppe, groupe, grupo, member, üye",
                names = "instagram, twitter, facebook, threads, reddit, pinterest, snapchat, tiktok, youtube, x com, linkedin, tumblr, " +
                    "mastodon, bluesky, quora, ekşi sözlük, 9gag, twitch, bereal, vk",
            ),
            Subcategory.SOCIAL_POST to terms(
                key = "gönderiyi beğen, yorum ekle, add a comment, liked by, yorumun tümünü gör, posted by, kommentar hinzufügen, " +
                    "ajouter un commentaire, añadir un comentario, adicione um comentário, tambahkan komentar, tüm yorumları gör, " +
                    "view replies, view more comments, yanıtları gör, write a comment, bir yorum yaz, kommentieren, commenter, comentar, " +
                    "adicionar comentário, tulis komentar, repostlayan, reposted, alıntıladı, quote tweet, most relevant comments, " +
                    "top comments, sponsorlu, sponsored, gesponsert, sponsorisé, patrocinado, bersponsor",
                strong = "boosted, what's happening, neler oluyor, was gibt's neues, quoi de neuf, qué está pasando, " +
                    "o que está acontecendo, apa yang sedang terjadi, retweet, upvotes, upvote, bookmarks, görüntüleme sayısı, impressions, crosspost, share your thoughts, " +
                    "ne düşünüyorsun, what's on your mind, was machst du gerade, beğenen, dilike, disukai, balasan",
                weak = "senin için, thread",
            ),
            Subcategory.SOCIAL_CHAT to terms(
                key = "son görülme, last seen, mesaj yaz, bir mesaj yazın, type a message, zuletzt online, vu pour la dernière fois, " +
                    "visto por último, digite uma mensagem, ketik pesan, terakhir dilihat, imessage, bu mesaj silindi, " +
                    "this message was deleted, diese nachricht wurde gelöscht, ce message a été supprimé, este mensaje fue eliminado, " +
                    "esta mensagem foi apagada, pesan ini telah dihapus, uçtan uca şifreli, end to end encrypted, " +
                    "ende zu ende verschlüsselt, de bout en bout, cifrados de extremo, criptografia de ponta, terenkripsi, okundu, " +
                    "sesli mesaj, voice message, sprachnachricht, message vocal, mensaje de voz, mensagem de voz, cevapsız arama, " +
                    "missed call, cevapsız sesli arama, verpasster anruf, appel manqué, llamada perdida, chamada perdida, " +
                    "panggilan tak terjawab, gruptan ayrıldı, gruba katıldı, joined the group, text message",
                medium = "all chats, chats, sohbetler, unterhaltungen, conversaciones, conversas, obrolan, enter a message, " +
                    "nachricht schreiben, écrire un message, escribe un mensaje, çevrimiçi, yazıyor, typing, en ligne, en línea, " +
                    "sms, new conversation, yeni sohbet, neue unterhaltung, nouvelle conversation, nueva conversación, nova conversa, conversation, " +
                    "messenger, mensajería, mensageiro, schreibt, dibaca, balas, haha, ahaha, lol, wkwk, kkk, hahaha, jaja, mdr",
                weak = "online, mesaj, mesajlar*, message, messages, nachricht, mensaje, mensagem, pesan, delivered, iletildi, bugün, " +
                    "dün, today, yesterday, heute, gestern, aujourd'hui, hier, hoy, ayer, hoje, ontem, hari ini, kemarin, audio, read, " +
                    "lu, visto, lido, sms, gelesen",
                names = "whatsapp, telegram, messenger, signal",
            ),
            Subcategory.SOCIAL_PROFILE to terms(
                strong = "takipçi, followers, follower, abonnés, seguidores, pengikut, profili düzenle, edit profile, profil bearbeiten, " +
                    "modifier le profil, editar perfil, edit profil",
                medium = "takip et, takip, gönderi, posts, publications, publicaciones, publicações, postingan, seguir, seguidos, " +
                    "seguindo, bio, joined, katıldı, beigetreten, a rejoint, se unió, entrou em, bergabung, mutual friends, " +
                    "ortak arkadaş, diikuti, connections",
                weak = "following, follow, folgen, suivre",
            ),
            Subcategory.SOCIAL_VIDEO to terms(
                key = "abone ol, inscrever se",
                strong = "subscribers, suscriptores, abonnenten, inscritos, görüntüleme, görüntülenme, aufrufe, visualizações, " +
                    "visualizaciones, jt x ditonton, x ditonton, shorts, up next, sıradaki, live chat, canlı sohbet, abonnieren, " +
                    "s'abonner, suscribirse, berlangganan, reaksi",
                medium = "subscribe, abone, views, vues, izlenme, izlenme sayısı, watch later, daha sonra izle, watching now, streaming, " +
                    "clip, original sound, orijinal ses, son original, suara asli, som original, sonido original",
            ),
            Subcategory.SOCIAL_MEME to terms(
                strong = "me irl, nobody me, pov when",
            ),
        ),
        rule(
            CatalogCategory.WORK_EDUCATION,
            terms(
                medium = "üniversite*, university, universität, université, universidad, universidade, universitas, deadline, proje, " +
                    "projesi, project, semester, sömestr, semestre, dönem, fakülte*, faculty, fakultät, faculté, facultad, faculdade, " +
                    "mahasiswa, akademik, academic, campus, kampüs, staj, internship, praktikum, stage, estágio, magang, görev, task, " +
                    "tasks, aufgabe, aufgaben, sprint, roadmap, kpi, müşteri toplantısı, okr",
                weak = "okul*, school, schule, école, escuela, escola, sekolah, öğrenci*, student, students, rapor, raporu, report, ofis, " +
                    "office, course, kurs, sınıf, class, kelas, professor, professeur, öğretim, öğretmen, hoca, hocam, teacher, lehrer, " +
                    "maestro, profesor, guru, dosen, siswa, schüler, élève, alumno, aluno, colleague, meslektaş, ekip, team, department, " +
                    "departman, abteilung, müdür, manager, stakeholder, puan, points, puntos, pontos, punkte, sayfa, page, konu, topic, " +
                    "thema",
                names = "moodle, canvas, blackboard, google classroom, trello, asana, jira, notion, slack, webex, eba, e okul",
            ),
            Subcategory.WORK_EDUCATION_MEETING to terms(
                key = "toplantı daveti, toplantıya katıl, meeting invite, join meeting, join the meeting, join with google meet, " +
                    "an besprechung teilnehmen, rejoindre la réunion, unirse a la reunión, entrar na reunião, gabung rapat, meeting id, " +
                    "toplantı kodu, toplantı bağlantısı, meeting code, meeting link, meeting notes, toplantı notları, meeting minutes, " +
                    "toplantı tutanağı, einladung zur teamrunde, besprechungsnotizen, compte rendu de réunion, ordre du jour, " +
                    "acta de reunión, orden del día, ata de reunião, pauta, notulen rapat, action items, aksiyonlar, calendar invite, " +
                    "invitation du calendrier, takvim daveti",
                strong = "google meet, zoom meeting, microsoft teams, zu oder absagen, teamrunde, sitzung, protokoll, accept decline, " +
                    "kabul et reddet, sind sie dabei, raum, conference room, toplantı odası, dial in, stand up, daily standup, " +
                    "retrospective, one on one, workshop, webinar, seminer, konferans, conference, all hands, off site, videokonferenz, " +
                    "visioconférence, videollamada, videochamada",
                medium = "toplantı*, meeting, meetings, besprechung*, réunion, reunión, reunião, rapat, agenda, gündem, tagesordnung, " +
                    "katılımcılar, attendees, teilnehmer, participants, participantes",
                weak = "ajanda",
            ),
            Subcategory.WORK_EDUCATION_LECTURE_NOTE to terms(
                key = "ders notu, ders notları, ders programı, lecture notes, course notes, syllabus, notes de cours, apuntes de clase, " +
                    "konu özeti, konu anlatımı, catatan kuliah, örnek soru, çözümlü örnek, teorem, theorem, beweis, " +
                    "zusammenfassung kapitel, résumé du cours, resumen del tema, resumo da aula, rangkuman materi, materi kuliah, unit 1, " +
                    "unit 2, unit 3, 1 ünite, 2 ünite, 3 ünite, ders kitabı, textbook, lehrbuch",
                strong = "flashcard*, flaş kart*, karteikarte*, class notes, sınıf notları, vorlesung, ünitesi, exercise 1, müfredat, curriculum, bölüm özeti, hipotez, hypothesis, newton, kuvvet, " +
                    "denklem, equation, gleichung, équation, ecuación, equação, persamaan, türev, derivative, osmanlı, savaşı, hücre, " +
                    "atom, molekül",
                medium = "biology, biyoloji, biologie, biología, biologia, geography, coğrafya, erdkunde, geografie, géographie, geografía, " +
                    "geografia, chemistry, kimya, chemie, chimie, química, kimia, physics, fizik, physik, física, fisika, mathematics, " +
                    "matematik, mathematik, mathématiques, matemáticas, matemática, matematika, ders, dersi, dersler*, lecture, lectures, kapitel, chapitre, chapter, ünite, cours, notlar, notlarım, notizen, " +
                    "anotações, catatan, módulo, modül, lesson, lektion, leçon, lección, lição, pelajaran, clase, vocabulary, vokabeln, " +
                    "vocabulaire, grammar, grammatik, tanım, definition, formula, formül, örnek",
                weak = "konu, example, beispiel, exemple, ejemplo, exemplo, contoh, integral, notes, notas, module, modul, tema, aula, bab",
            ),
            Subcategory.WORK_EDUCATION_EXAM_HOMEWORK to terms(
                key = "sınav sonucu, sınav sonuçları, sınavı sonuçları, ödev teslim, ödevi teslim, assignment due, not ortalaması, " +
                    "midterm exam, final exam, prüfungsamt, batas pengumpulan, deneme sınavı, öğrenci bilgi sistemi, portal do aluno, " +
                    "sınava giriş belgesi, sınav giriş belgesi, sınav yeri, ösym, exam schedule, sınav takvimi, prüfungsplan, " +
                    "calendrier des examens, calendario de exámenes, calendário de provas, jadwal ujian, trabajo de clase, " +
                    "trabalho de casa, tugas kuliah, transcript, transkript, notenspiegel, relevé de notes, boletín de notas, " +
                    "boletim escolar, rapor notları, report card, zeugnis, karnesi, turn in, mark as done, marcar como completado, " +
                    "teslim edildi olarak işaretle, abgabe bis, à rendre, fecha límite, prazo de entrega, study guide, quiz results, " +
                    "test results score",
                strong = "homework, hausaufgabe*, examen final, midterm, nilai ujian, klausur*, devoir maison, oturum, tyt, ayt, yks, " +
                    "kpss, lgs, ales, yds, toefl, ielts, abitur, baccalauréat, enem, vestibular, utbk, soru, question 1, frage 1, " +
                    "doğru cevap, correct answer, richtige antwort, bonne réponse, respuesta correcta, resposta correta, jawaban benar, " +
                    "puanınız, your score, asignado, zugewiesen, kartu ujian, fecha de entrega, gpa, gno, agno, ects, kredi sayısı, " +
                    "hausarbeit, dissertation, tez, thesis",
                medium = "sınav, sınavı, sınavlar*, exam, exams, examination*, ödev, ödevi, assignment, assignments, quiz, prüfung*, " +
                    "tarea, prova, tugas, ujian, nilai, asignatura, disciplina, son teslim, grade",
                weak = "net, assigned, essay",
            ),
            Subcategory.WORK_EDUCATION_PRESENTATION to terms(
                key = "powerpoint, google slides, keynote, thank you for listening, dinlediğiniz için teşekkürler, " +
                    "vielen dank für ihre aufmerksamkeit, merci de votre attention, gracias por su atención, obrigado pela atenção",
                strong = "slayt*, slide 1, folie, diapositive, diapositiva, speaker notes",
                medium = "sunum, sunumu, sunumlar*, presentation, präsentation, présentation, presentación, apresentação, presentasi, " +
                    "slide, slides",
            ),
            Subcategory.WORK_EDUCATION_CAREER to terms(
                key = "iş ilanı, özgeçmiş, job application, job description, about the job, curriculum vitae, stellenanzeige, lebenslauf, " +
                    "offre d'emploi, oferta de empleo, vaga de emprego, lowongan kerja, easy apply, aranan nitelikler, jetzt bewerben, " +
                    "başvurunuz alındı, application received, application submitted, ihre bewerbung, votre candidature, tu candidatura, " +
                    "sua candidatura, lamaran anda, apply now, başvuru yap, we are hiring, işe alım, personel aranıyor, " +
                    "ekip arkadaşı arıyoruz, wir suchen, nous recrutons, estamos contratando, cover letter, ön yazı, anschreiben, " +
                    "lettre de motivation, carta de presentación, carta de apresentação, surat lamaran, work experience, iş deneyimi, " +
                    "berufserfahrung, expérience professionnelle, experiencia laboral, experiência profissional, pengalaman kerja",
                strong = "years of experience, yıl deneyim, tam zamanlı, full time, postuler, lamar sekarang, profil recherché, " +
                    "hemen başvur, años de experiencia, anos de experiência, maaş, salary, gehaltsvorstellung, salaire, salario, salário, " +
                    "gaji, teilzeit, vollzeit, temps plein, jornada completa, tempo integral, hibrit, uzaktan çalışma, homeoffice, " +
                    "télétravail, recruiter, insan kaynakları, human resources, yetenekler, kenntnisse, compétences, habilidades, " +
                    "competências, keahlian, applicants, başvuran, bewerbungen, candidats, solicitudes, candidatos, pelamar",
                medium = "mülakat*, interview, interviews, responsibilities, qualifications, requisitos, kualifikasi, pengalaman, başvur, " +
                    "apply, bewerben, candidatar, inscribirme, lamar, skills, remote, hybrid, buscamos, dibutuhkan",
                names = "linkedin, kariyer net, indeed, stepstone",
            ),
        ),
        rule(
            CatalogCategory.DOCUMENTS,
            terms(
                medium = "belge, belgesi, noter*, kaymakamlığı, valiliği, müdürlüğü, başkanlığı, bakanlığı, t c, resmi, amtlich, " +
                    "officiel, oficial, resmi belge, mühür, stempel, cachet, sello, carimbo, cap, kaşe, evrak, belge tarihi, belge no, " +
                    "document no, sayfa 1, page 1 of, seite 1 von, noterlik",
                weak = "imza, imzası, signature, unterschrift, firma, assinatura, tanda tangan, tarih, madde, section, article, soyadı, " +
                    "surname, nachname, adres, taraflar*, tarihli, sayılı, kanun, law, gesetz, loi, ley, lei, undang undang, ad soyad, " +
                    "adı soyadı, vorname, prénom, apellidos, address, adresse, dirección, endereço, alamat, date, name, nom, nombre, " +
                    "nome, nama, official, stamp",
            ),
            Subcategory.DOCUMENTS_IDENTITY to terms(
                key = "kimlik kartı, nüfus cüzdanı, t c kimlik no, tc kimlik no, sürücü belgesi, identity card, passport no, " +
                    "driver license, driver's license, driving licence, personalausweis, führerschein, reisepass, " +
                    "carte nationale d'identité, permis de conduire, documento nacional de identidad, permiso de conducir, " +
                    "carteira de identidade, carteira nacional de habilitação, kartu tanda penduduk, berlaku hingga, nüfus kayıt örneği, " +
                    "doğum belgesi, birth certificate, geburtsurkunde, acte de naissance, certificado de nacimiento, acta de nacimiento, " +
                    "certidão de nascimento, akta kelahiran, marriage certificate, evlenme cüzdanı, heiratsurkunde, acte de mariage, " +
                    "certidão de casamento, kartu keluarga, residence permit, ikamet izni, aufenthaltstitel, titre de séjour, " +
                    "permiso de residencia, vize belgesi, visa type, öğrenci kimlik kartı, öğrenci belgesi, student id, studentenausweis, " +
                    "carte d'étudiant, surat izin mengemudi, tarjeta de identidad, licencia de conducir, passeport, pasaporte, " +
                    "passaporte, paspor, sicil no, registration document, araç tescil, fahrzeugschein, carte grise, stnk, cnh",
                strong = "kimlik no, doğum tarihi, date of birth, geburtsdatum, date de naissance, fecha de nacimiento, " +
                    "data de nascimento, tgl lahir, tanggal lahir, staatsangehörigkeit, doğum yeri, place of birth, geburtsort, " +
                    "lieu de naissance, lugar de nacimiento, naturalidade, tempat lahir, son geçerlilik, expiry date, date of expiry, " +
                    "ablaufdatum, date d'expiration, fecha de caducidad, validade, issuing authority, behörde, veren makam, " +
                    "ausstellende behörde, given names, anne adı, baba adı, cinsiyeti, sex m, sex f, geschlecht, kewarganegaraan, " +
                    "nacionalidad, nacionalidade, jenis kelamin, blood group, kan grubu",
                medium = "passport, pasaport, pasaportu, nationality, uyruğu, nationalité, nik, dob, gültig bis, valid until, " +
                    "registro geral, dni, cpf, ruhsat",
            ),
            Subcategory.DOCUMENTS_CONTRACT to terms(
                key = "kira sözleşmesi, hizmet sözleşmesi, kartı sözleşmesi, iş sözleşmesi, this agreement, mietvertrag, arbeitsvertrag, " +
                    "contrat de location, contrato de arrendamiento, contrato de prestação, surat perjanjian, in witness whereof, " +
                    "rental agreement, lease agreement, residential lease, landlord, security deposit, employment contract, " +
                    "non disclosure agreement, terms of service, power of attorney, vekaletname, vollmacht, procuration, poder notarial, " +
                    "procuração, surat kuasa, satış sözleşmesi, gizlilik sözleşmesi, kaufvertrag, contrat de travail, contrat de vente, " +
                    "contrato de trabajo, contrato de trabalho, contrato de compra, contrato de alquiler, contrato de locação, " +
                    "perjanjian kerja, sigorta poliçesi, insurance policy, versicherungsschein, police d'assurance, póliza de seguro, " +
                    "apólice, polis asuransi, taraflar arasında",
                strong = "sözleşmesi, taahhütname*, kiraya veren, kiracı, vermieter, arrendador, contratante, cláusula, " +
                    "terms and conditions, service agreement, tenant, lease, lessee, lessor, mieter, locataire, bailleur, arrendatario, " +
                    "locador, locatário, hereinafter, işbu, yükümlülük, yükümlülükleri, tarafların, parties, the parties, zwischen, " +
                    "entre les parties, entre las partes, entre as partes, para pihak, notwithstanding, fesih, kündigung, résiliation, " +
                    "rescisión, rescisão, depozito, fianza",
                medium = "sözleşme, contract, contracts, agreement, vertrag, contrat, contrato, poliçe*, clause, pasal, pihak pertama, " +
                    "initials, deposito, caution, kaution, termination",
                weak = "policy",
            ),
            Subcategory.DOCUMENTS_OFFICIAL_LETTER to terms(
                key = "resmi gazete, dilekçe*, e devlet, ikametgah belgesi, adli sicil, nüfus müdürlüğü, gereğini rica ederim, " +
                    "salutations distinguées, certificado de residencia, meldebescheinigung, attestation sur l'honneur, je soussigné, " +
                    "je soussignée, fait pour servir et valoir, to whom it may concern, sehr geehrte damen und herren, ilgili makama, " +
                    "yerleşim yeri belgesi, yerleşim yeri ve diğer adres, nüfus ve vatandaşlık, surat keterangan, dengan hormat, " +
                    "a quien corresponda, a quem possa interessar, certifico que, dou fé, cartório, sabıka kaydı, führungszeugnis, " +
                    "casier judiciaire, antecedentes penales, antecedentes criminais, skck, tebligat, juzgado, pengadilan, vergi levhası, " +
                    "resmi yazı, belge doğrulama, doğrulama kodu ile kontrol edilebilir, dilekçemin",
                strong = "makamına, gereği için, bilgi için, arz ederim, rica ederim, hochachtungsvoll, mit freundlichen grüßen amt, " +
                    "bescheid, aktenzeichen, finanzamt, bürgeramt, mairie, ayuntamiento, prefeitura, kelurahan, kecamatan, " +
                    "tarafından düzenlenmiştir, tarafından verilmiştir, court, icra, tribunal, gericht, declaração, mahkeme",
                medium = "attestation, bescheinigung, préfecture, behörde, ayuntamiento, prefeitura",
            ),
            Subcategory.DOCUMENTS_CERTIFICATE to terms(
                key = "katılım sertifikası, katılım belgesi, certificate of completion, certificate of achievement, certificate of, " +
                    "this is to certify, başarı belgesi, teilnahmebescheinigung, certificado de participación, " +
                    "certificado de participação, certificate of attendance, certificate of participation, certificate of excellence, " +
                    "bitirme belgesi, mezuniyet belgesi, diploma supplement, bachelor of, master of, abschlusszeugnis, " +
                    "attestation de réussite, certificat de réussite, certificado de finalización, certificado de conclusão, " +
                    "sertifikat kompetensi, ustalık belgesi, kurs bitirme, urkunde",
                strong = "sertifika, sertifikası, successfully completed, başarıyla tamamla*, diploma, sertifikat, awarded to, " +
                    "presented to, verilmiştir, layık görülmüştür, verliehen an, décerné à, otorgado a, conferido a, diberikan kepada, " +
                    "credential id, has completed, tamamlamıştır, teilgenommen",
                medium = "certificate, certificates, zertifikat, certificat, certificado",
            ),
            Subcategory.DOCUMENTS_FORM to terms(
                key = "başvuru formu, application form, antragsformular, formulaire de demande, formulario de solicitud, " +
                    "formulir pendaftaran, bilgi formu, kayıt formu, onam formu, registration form, consent form, anmeldeformular, " +
                    "formulaire d'inscription, formulario de inscripción, ficha de inscrição, formulir, please complete in block letters, " +
                    "lütfen doldurunuz",
                strong = "başvuru sahibi, applicant, antragsteller, demandeur, solicitante, requerente, pemohon, required fields, " +
                    "zorunlu alanlar, pflichtfelder, champs obligatoires, campos obligatorios, campos obrigatórios, wajib diisi",
                medium = "başvuru, başvurusu, başvurunuz, formu, formular, formulaire, formulario, formulir",
            ),
        ),
        rule(
            CatalogCategory.TECHNOLOGY,
            terms(
                medium = "url, dns, proxy, firewall, github, android, linux, windows, macos, ios, windows 11, windows 10, ubuntu, chrome, firefox, safari, iphone, " +
                    "ipad, samsung galaxy, router, modem, vpn, ip address, ip adresi, firmware, chatgpt, claude, gemini, yapay zeka, " +
                    "artificial intelligence",
                weak = "oled, gpu, cpu, processor, işlemci, monitor, update, güncelle*, app, apps, uygulama*, software, yazılım*, sürüm, sürümü, version, cihaz, device, devices, " +
                    "internet, network, ağ, netzwerk, réseau, red, rede, jaringan, pc, laptop, bilgisayar, computer, ordinateur, " +
                    "ordenador, computador, komputer, telefon, phone, smartphone, restart, yeniden başlat, neustart, redémarrer, " +
                    "reiniciar, mulai ulang, file, dosya, datei, fichier, archivo, arquivo, berkas, download, indir, upload, yükle",
            ),
            Subcategory.TECHNOLOGY_ERROR_SCREEN to terms(
                key = "stack trace, build failed, exception in thread, bir hata oluştu, hata kodu, error code, something went wrong, " +
                    "internal server error, service unavailable, page not found, fehler ist aufgetreten, fehlercode, " +
                    "seite nicht gefunden, une erreur est survenue, code d'erreur, ha ocurrido un error, código de error, " +
                    "ocorreu um erro, código do erro, terjadi kesalahan, bir sorunla karşılaştı, durdurma kodu, ran into a problem, " +
                    "stop code, blue screen, une erreur s'est produite, algo salió mal, algo deu errado, ada yang salah, " +
                    "etwas ist schiefgelaufen, quelque chose s'est mal passé, no internet connection, internet bağlantısı yok, " +
                    "keine internetverbindung, pas de connexion internet, sin conexión a internet, sem conexão com a internet, " +
                    "tidak ada koneksi, has stopped working, keeps stopping, durduruldu, yanıt vermiyor, not responding, reagiert nicht, " +
                    "ne répond pas, no responde, não está respondendo, tidak merespons, access denied, erişim reddedildi, " +
                    "zugriff verweigert, accès refusé, acceso denegado, acesso negado, akses ditolak, timed out, zaman aşımı, " +
                    "segmentation fault, kernel panic, uygulama durduruldu, beklenmeyen bir hata, unexpected error, bad gateway, " +
                    "bad request, forbidden, impossible de se connecter, unable to connect, could not connect, bağlanılamadı",
                strong = "caused by, sunucu hatası, bağlantı kurulamadı, connection failed, hata bilgileri, hata raporu, error report, " +
                    "fehlerbericht, rapport d'erreur, envoyer un rapport, send report, rapor gönder, fehlgeschlagen, échec, falló, " +
                    "falhou, ungültig, tidak valid, traceback, null pointer, nicht gefunden, introuvable, no encontrado, não encontrado, " +
                    "tidak ditemukan, troubleshoot, sorun gider",
                medium = "error, errors, hata, hatası, fehler, erreur, erro, crashed, exception, warning, uyarı, invalid, invalide, " +
                    "inválido, geçersiz, failed, başarısız, gagal, undefined, not found, bulunamadı",
                weak = "tekrar dene, try again, erneut versuchen, réessayer, reintentar, tentar novamente, coba lagi",
            ),
            Subcategory.TECHNOLOGY_CODE to terms(
                key = "pull request, npm install, git commit, git push, git clone, docker run, pip install, gradle build, " +
                    "visual studio code, android studio, stack overflow, npm run, yarn add, commits, merge branch, pull requests, " +
                    "readme md, repository, sudo apt, select from, console log, public static void, def init, tests passed, build failed, " +
                    "docker compose, kubectl",
                strong = "opened issue, commented on issue, closed issue, gradle, derleme başarılı, build successful, compile, compiler, syntax, terminal, bash, powershell, regex, " +
                    "algorithm, endpoint, localhost",
                medium = "python, kotlin, javascript, typescript, api, json, sql, html, terminal, localhost, java, php, css, golang, " +
                    "flutter, django, docker, aws, veritabanı",
                weak = "code, commit, java, function, return, import, const, class, void, string, boolean, array, debug, script, " +
                    "variable, query, server, database, swift, node, rust, react",
            ),
            Subcategory.TECHNOLOGY_SETTINGS to terms(
                key = "software update, yazılım güncellemesi, systemupdate, mise à jour logicielle, actualización de software, " +
                    "atualização de software, pembaruan perangkat lunak, app permissions, uygulama izinleri, network internet, " +
                    "connected devices, speed test, hız testi, teste de velocidade, test de velocidad, test de débit, " +
                    "geschwindigkeitstest, tes kecepatan, download mbps, upload mbps, iphone storage, storage used, depolama alanı, " +
                    "speicherplatz, espace de stockage, almacenamiento, armazenamento, penyimpanan, pil kullanımı, battery usage, " +
                    "akkunutzung, utilisation de la batterie, uso de la batería, uso da bateria, penggunaan baterai, güç tasarrufu, " +
                    "battery saver, power saving, energiesparmodus, économiseur de batterie, ahorro de batería, economia de bateria, " +
                    "hemat baterai, arka plan kullanım, geliştirici seçenekleri, developer options, sound and vibration, ses ve titreşim, " +
                    "ekran süresi, screen time, bildirim ayarları, notification settings, erişilebilirlik, accessibility, dil ve giriş, " +
                    "language and input, varsayılan uygulamalar, default apps, konum izni, location services, iki adımlı doğrulama, " +
                    "two factor authentication, sistem güncellemesi, up to date, güncel",
                strong = "mobil veri, mobile data, mobile daten, données mobiles, datos móviles, dados móveis, data seluler, uçak modu, " +
                    "airplane mode, ekran parlaklığı, mbps, hotspot, karanlık mod, dark mode, dunkelmodus, mode sombre, modo oscuro, " +
                    "modo escuro, mode gelap, parlaklık, brightness, helligkeit, luminosité, brillo, brilho, kecerahan, " +
                    "ekran zaman aşımı, imei, seri numarası, model numarası, model number, android version, build number, " +
                    "derleme numarası, nfc, sim kart, sim card, icloud, google hesabı, google account, önbellek, önbelleği temizle, " +
                    "clear cache, berechtigungen, autorisations, permissões, izin aplikasi",
                medium = "wifi, wi fi, wlan, bluetooth, ayarlar, settings, einstellungen, paramètres, ajustes, configurações, pengaturan, " +
                    "uygulamalar, applications, anwendungen, aplicaciones, aplicativos, aplikasi, hoparlör, network name, ssid, " +
                    "kullanılabilir alan, kalan süre, ping, backup, cache, izinler, permissions, permisos, sicherung, yedekleme",
                weak = "pil, battery, akku, batterie, batería, bateria, baterai, display, anzeige, affichage, pantalla, tela, layar, " +
                    "storage, depolama, bildirimler, notifications, privacy, gizlilik, sound, gb, mb, tb, kaldı",
            ),
            Subcategory.TECHNOLOGY_DEVICE to terms(
                key = "cihaz bilgisi, telefon hakkında, about phone, device info, device information, system information, sistem bilgisi, " +
                    "teknik özellikler, technical specifications, tech specs, technische daten, caractéristiques techniques, " +
                    "especificaciones técnicas, especificações técnicas, spesifikasi teknis, task manager, görev yöneticisi, benchmark, " +
                    "geekbench, antutu",
                strong = "ghz, megapiksel, megapixel, mah, inç ekran, inch display, amoled, 120 hz, usb c, hdmi, motherboard, anakart, " +
                    "ekran kartı, graphics card, grafikkarte",
                medium = "firmware, server, sunucu*, işlemci, işlemcisi, processor, ram, cpu, gpu, snapdragon, ssd, chipset",
            ),
            Subcategory.TECHNOLOGY_APP to terms(
                key = "app store, google play, play store, in app purchases, uygulama içi satın alma*, release notes, sürüm notları, " +
                    "version history, rate this app, uygulamayı puanla, install app, app info, uygulama bilgisi, data safety, " +
                    "veri güvenliği, new in this version, bu sürümdeki yenilikler, neuerungen, nouveautés",
                strong = "yüklendi, installiert, installé, instalado, terpasang, 4 rated for, reklam içerir, contains ads, uzantı, eklenti",
                medium = "uninstall, indirme, downloads, what's new, kaldır",
                weak = "developer, geliştirici, entwickler, développeur, desarrollador, desenvolvedor, installed, extension, plugin, beta",
            ),
        ),
        rule(
            CatalogCategory.FINANCE,
            terms(
                medium = "banka, bankası, bankacılık*, bank, bakiye, bakiyesi, balance, saldo, solde, rekening, banco, banque, şube, " +
                    "budget, bütçe, my wallet, cüzdanım, geldtasche, porte monnaie, minha carteira, mi cartera, dompet saya, payee, opening balance, " +
                    "current balance, add transaction, edit transaction, new transaction, scheduled transactions, accounts, hesaplar, konten, " +
                    "comptes, cuentas, contas, iban no, hesap adı, account name, müşteri limiti, para, geld, argent, dinero, dinheiro, uang, tl hesabı, usd hesabı, " +
                    "money",
                weak = "faiz, faizi, kredi, loan, zinsen, hesap, hesabı, account, konto, compte, cuenta, conta, alış, satış, transfer, " +
                    "işlem, transaction, transactions, transaktion, opération, operación, transação, transaksi, harcama, spending, " +
                    "expense, expenses, giderler, gelirler, einnahmen, dépense, receitas, despesas, pemasukan, " +
                    "ausgaben, dépenses, gastos, pengeluaran, gelir, income, einkommen, revenus, ingresos, renda, pendapatan, gider, " +
                    "tasarruf, savings, sparen, épargne, ahorro, poupança, tabungan, amount, usd, eur, gbp",
                names = "garanti bbva, akbank, yapı kredi, iş bankası, ziraat, papara, paypal, revolut, n26, nubank, mandiri, sparkasse, " +
                    "halkbank, vakıfbank, denizbank, qnb, enpara, teb, odeabank, kuveyt türk, bank of america, wells fargo, citi, " +
                    "barclays, hsbc, monzo, venmo, zelle, cash app, commerzbank, deutsche bank, dkb, comdirect, bnp paribas, " +
                    "crédit agricole, boursorama, société générale, santander, bbva, caixabank, bizum, itaú, bradesco, banco do brasil, " +
                    "picpay, bni, gopay, midas, binance, btcturk, coinbase",
            ),
            Subcategory.FINANCE_BANK_RECEIPT to terms(
                key = "dekont, dekontu, dekontunuz, para transferi, money transfer, transfer complete, transfer successful, " +
                    "hesap hareketleri, available balance, kullanılabilir bakiye, checking account, savings account, vadesiz tl, " +
                    "kontostand, virement effectué, transferencia realizada, comprovante de transferência, pix enviado, " +
                    "transfer berhasil, bukti transfer, überweisung ausgeführt, işlem başarılı, transferiniz gerçekleşti, " +
                    "para gönderildi, para geldi, money sent, money received, you sent, you received, geld gesendet, vous avez envoyé, " +
                    "has enviado, has recibido, bizum enviado, você enviou, você recebeu, pix recebido, transfer ke, transfer masuk, " +
                    "uang masuk, uang keluar, mutasi rekening, extrato, extracto bancario, relevé de compte, kontoauszug, " +
                    "account statement, hesap ekstresi, hesap dökümü, account activity, mouvements, movimientos de cuenta, " +
                    "son hareketler, transaction history, işlem geçmişi, transaktionen, historique des opérations, " +
                    "historial de transacciones, histórico de transações, riwayat transaksi, direct deposit, maaş ödemesi, hesabınıza, " +
                    "hesabınızdan",
                strong = "iban, hesap özeti, recent transactions, son işlemler, verwendungszweck, umsätze, lastschrift, no rekening, " +
                    "überweisung, virement, havale, bank statement, işlem tutarı, masraf, transfer fee, referans no, reference number, " +
                    "transaktionsnummer, işlem no, transaction id, id transaksi, bic, sort code, routing number, konto iban, hesap no, " +
                    "account no, kontonummer, número de cuenta, agência, nomor rekening, dauerauftrag, prélèvement sepa, sepa, " +
                    "domiciliación, débito automático, otomatik ödeme talimatı, para çekme, para yatırma, atm, auszahlung, retrait, " +
                    "retiro, saque, tarik tunai, setor tunai, saldo atual, saldo actual, solde actuel, saldo anda, aktueller kontostand",
                medium = "eft, alıcı, gönderen, sender, recipient, empfänger, bénéficiaire, beneficiario, beneficiário, penerima, maaş, " +
                    "payroll, gehalt, transferencia, transferência, pix, vadesiz, deposit, withdrawal, swift, sent to, received from",
                weak = "açıklama, pending, bekleyen",
            ),
            Subcategory.FINANCE_CARD to terms(
                key = "kart limiti, kullanılabilir limit, asgari ödeme, dönem borcu, güncel borç, credit card statement, " +
                    "statement balance, minimum payment, credit limit, kartenlimit, límite disponible, limite disponível, " +
                    "fatura do cartão, kart ekstresi, ekstre, ekstre tutarı, kartınızla, kartınızdan, kart harcaması, harcama itirazı, " +
                    "card ending, kreditkartenabrechnung, relevé de carte, extracto de tarjeta, estado de cuenta, tagihan kartu kredit, " +
                    "limit kartu, sanal kart, virtual card, card declined, kart şifresi, toplam borç, minimum due, pembayaran minimum, " +
                    "son ödeme tarihi kart",
                strong = "taksitli, taksitlendir, cvv, worldpuan, maxipuan, chip para, card number, kart numarası, cutoff date, " +
                    "hesap kesim, hesap kesim tarihi, statement closing",
                medium = "kredi kartı, banka kartı, credit card, debit card, kreditkarte, carte de crédit, tarjeta de crédito, " +
                    "cartão de crédito, kartu kredit, limit, limiti",
            ),
            Subcategory.FINANCE_INVESTMENT to terms(
                key = "borsa istanbul, portföyüm, hisse senedi, hisse senetleri, stock market, bist 100, s p 500, gram altın, döviz kuru, " +
                    "exchange rate, wechselkurs, döviz kurları, exchange rates, wechselkurse, taux de change, tipo de cambio, " +
                    "taxa de câmbio, kurs hari ini, çeyrek altın, gold price, goldpreis, harga emas, ons altın, altın fiyatları, " +
                    "stock price, share price, aktienkurs, cours de l'action, precio de la acción, harga saham, mutual fund, " +
                    "yatırım fonu, reksa dana, fundo de investimento, fondo de inversión, etf, vanguard, kar zarar, profit loss, " +
                    "gewinn verlust, unrealized, wertentwicklung, performance ytd, hisse adedi, halka arz, ipo, tahvil, bono, treasury, " +
                    "tesouro direto, faiz oranı, interest rate, mevduat faizi, vadeli mevduat, time deposit, festgeld, term deposit, " +
                    "deposito berjangka, kredi hesaplama, loan calculator, mortgage, konut kredisi",
                strong = "portföy, döviz, nasdaq, dow jones, wertpapier*, aktien, dividend*, temettü*, bist, dax, nasdaq 100, sterlin, " +
                    "kapanış, açılış, open high low, day range, 52 week, market open, market closed, cotação, cotización",
                medium = "hisse, hisseler, borsa, yatırım, yatırımlar*, investment, investments, acciones, ações, saham, usd, eur, " +
                    "yatırımcı, broker, aracı kurum, lot, adet hisse, rendite, rendement, rendimiento, rendimento, imbal hasil, gold, " +
                    "altın, silver, gümüş, emas, petrol, brent, piyasa, piyasalar, portfolio",
                weak = "markt, marché, mercado, pasar, markets, euro, dolar, volume, hacim, kur, investor, yield, getiri",
            ),
            Subcategory.FINANCE_CRYPTO to terms(
                key = "cüzdan adresi, wallet address, emir defteri, order book, seed phrase, blockchain, metamask, withdraw crypto, " +
                    "kripto cüzdan, crypto wallet, network fee, gas fee, tx hash, dompet kripto, aset kripto",
                strong = "bitcoin, ethereum, btc, usdt, solana, dogecoin, ripple, xrp, bnb, avax, cardano, tether, usdc, satoshi, " +
                    "altcoin, kaldıraç, limit emir, market emir",
                medium = "eth, kripto*, crypto*, binance, market cap, buy sell, al sat, your wallet, cüzdan, token, futures, stake, " +
                    "staking, leverage, wallet, wallets",
            ),
            Subcategory.FINANCE_TAX to terms(
                key = "vergi beyannamesi, gelir vergisi, tax return, income tax, steuererklärung, impôt sur le revenu, " +
                    "declaración de la renta, imposto de renda, pajak penghasilan, federal return, state return, tax year, tax refund, " +
                    "refund status, adjusted gross income, filing status, w 2, 1099, irs, vergi borcu, vergi iadesi, vergi ödemesi, " +
                    "gelir idaresi, beyanname, steuerbescheid, steuer id, elster, einkommensteuer, avis d'imposition, impôts gouv, " +
                    "agencia tributaria, renta 2025, renta 2026, receita federal, irpf, restituição, spt tahunan, npwp, " +
                    "motorlu taşıtlar vergisi, mtv, tax statement",
                strong = "refund amount, vergi, steuer, impôt, impuesto, imposto, pajak",
            ),
        ),
        rule(
            CatalogCategory.HEALTH,
            terms(
                medium = "hastane, hastanesi, hospital, krankenhaus, hôpital, rumah sakit, doktor, doktorunuz, doctor, arzt, médecin, " +
                    "médico, dokter, hasta adı, patient, patients, paciente, pasien, klinik, kliniği, clinic, clínica, medical center, " +
                    "doktorum, dr med, uzm dr, prof dr, md, physician, nurse, hemşire, krankenschwester, infirmière, enfermera, " +
                    "enfermeira, perawat, ärztin, praxis, médica, docteur, dra, semptom, symptoms, symptome, symptômes, síntomas, " +
                    "sintomas, gejala, teşhis, tanı, diagnosis, diagnose, diagnostic, diagnóstico, tedavi, treatment, behandlung, " +
                    "traitement, tratamiento, tratamento, pengobatan, muayene, aşı, vaccine, impfung, vaccin, vacuna, vacina, vaksin, " +
                    "ağrı, pain, schmerzen, sigorta, insurance, versichertenkarte, krankenkasse, mutuelle, bpjs",
                weak = "dr, sağlık, health, gesundheit, santé, salud, saúde, kesehatan, kan, blood, blut, sang, sangre, sangue, darah, " +
                    "kalp, heart, herz, vitamin, tansiyon, blood pressure, alerji, allergy, kilo, weight, gewicht, poids, berat badan, " +
                    "bmi, vki",
            ),
            Subcategory.HEALTH_PRESCRIPTION_MEDICATION to terms(
                key = "e reçete, reçete no, kullanma talimatı, receta médica, receita médica, resep dokter, ordonnance, etkin madde, " +
                    "by mouth, film kaplı tablet, günde 1 kez, günde 2 kez, günde 3 kez, once daily, twice daily, times daily, " +
                    "times a day, mal täglich, fois par jour, veces al día, vezes ao dia, kali sehari, aç karnına, tok karnına, " +
                    "after meals, before meals, vor dem essen, nach dem essen, avant le repas, après le repas, antes de comer, " +
                    "después de comer, sesudah makan, sebelum makan, take with food, prospektüs, package leaflet, packungsbeilage, " +
                    "gebrauchsinformation, notice patient, prospecto, aturan pakai, doz aşımı, overdose, ilaç hatırlatıcı, " +
                    "medication reminder, pill reminder, obat, eczane adı, nöbetçi eczane",
                strong = "prescription, reçete, reçetesi, refills, yan etkiler, side effects, nebenwirkungen, doz, dosis, posologie, " +
                    "posología, posologia, tropfen, gouttes, gotas, tetes, merhem, ointment, pomada, salep, şurup, sirop, jarabe, xarope, " +
                    "antibiyotik, antibiotic, antibiotikum, antibiotique, antibiótico, antibiotik, paracetamol, ibuprofen, aspirin, " +
                    "20 tablet, 30 tablet, 28 tablet, filmtabletten, eczacı, pharmacist",
                medium = "medicine, medicines, medikament*, médicament*, medicamento*, medicación, medicação, dosierung, dozaj, dosagem, " +
                    "ilacı, ilaçlarım, supplement*, takviye*, nahrungsergänzung, ilaç, ilaçlar*, eczane, eczanesi, pharmacy, apotheke, pharmacie, farmacia, farmácia, apotek, dosage, kapsül, " +
                    "capsule, capsules, comprimé, comprimés, comprimido, comprimidos, medication, rx, rezept, drops, damla, salbe, crème, " +
                    "syrup, sirup, dose, bula",
                weak = "tablet, tabletten",
            ),
            Subcategory.HEALTH_LAB_RESULT to terms(
                key = "tahlil sonucu, tahlil sonuçları, lab results, referans aralığı, reference range, laborbefund, referenzbereich, " +
                    "valeurs de référence, valores de referencia, análisis de sangre, exame de sangue, analyse de sang, " +
                    "hasil laboratorium, nilai rujukan, blood test, kan tahlili, idrar tahlili, laboratuvar sonuçları, laboratory report, " +
                    "laboratory results, laborwerte, blutbild, blutwerte, résultats d'analyses, bilan sanguin, prise de sang, " +
                    "resultados de laboratorio, analítica, resultado do exame, resultados de exames, hasil lab, hasil pemeriksaan, " +
                    "cek darah, röntgen, x ray, mri, mr sonucu, ultrason, ultrasound, radyoloji raporu, radiology report, befund, " +
                    "epikriz, normal range, normalbereich, pcr test, test sonucu negatif, test sonucu pozitif, covid 19 test",
                strong = "hemogram*, test results, trigliserit, triglycerides, ferritin, b12, vitamin d, d vitamini, kreatinin, " +
                    "creatinine, wbc, rbc, plt, crp, hba1c, leukozyten, lökosit, eritrosit, trombosit, açlık kan şekeri, fasting glucose, " +
                    "gula darah puasa, asam urat, sedimantasyon, out of range",
                medium = "tahlil, tahliller*, hemoglobin, hemoglobina, hämoglobin, hémoglobine, glukoz, glucose, glucosa, glicose, " +
                    "kolesterol, cholesterol, colesterol, cholesterin, tsh, hdl, ldl",
                weak = "laboratorio, laboratório, laboratuvar*, high, low, yüksek, düşük, iron, demir",
            ),
            Subcategory.HEALTH_APPOINTMENT to terms(
                key = "mhrs, hastane randevusu, randevunuz, doctor appointment, appointment confirmed, arzttermin, cita médica, " +
                    "consulta médica, janji temu dokter, randevu alındı, randevunuz oluşturulmuştur, randevu al, randevu iptal, " +
                    "termin bestätigt, termin verschieben, termin absagen, termin buchen, ihr arzttermin, prendre rendez vous, " +
                    "votre rendez vous, déplacer le rendez vous, tu cita, su cita, pedir cita, cambiar cita, consulta marcada, " +
                    "consulta confirmada, consulta agendada, agendar consulta, janji temu anda, jadwal dokter, antrian, nomor antrean, " +
                    "aile hekimi, aile hekimliği, diş hekimi, your visit, visit summary, telehealth, video visit, book appointment, " +
                    "reschedule appointment, cancel appointment, new patient",
                strong = "poliklinik, polikliniği, hausarzt*, zahnarzt*, dentiste, dentist, dentista, göz hastalıkları, " +
                    "kulak burun boğaz, kbb, dahiliye, ortopedi, kardiyoloji, dermatoloji, cildiye, kadın doğum, çocuk hastalıkları, " +
                    "nöroloji, psikiyatri, diş polikliniği, fizik tedavi, hautarzt, hautärztin, augenarzt, kinderarzt, frauenarzt, " +
                    "orthopäde, dermatologue, ophtalmologue, pédiatre, gynécologue, cardiologue, dermatólogo, oftalmólogo, pediatra, " +
                    "ginecólogo, cardiólogo, dermatologista, oftalmologista, ginecologista, spesialis, poli, pediatrics, orthopedics, " +
                    "psychologist, psikolog, therapist, terapi, physiotherapy, check up, muayene saati, kontrol muayenesi, praxis",
                medium = "randevu, randevusu, randevular*, appointment, appointments, termin, rendez vous, janji temu, dermatology, " +
                    "cardiology, reschedule, ertele, verschieben, reprogramar, reagendar, bring your insurance card, " +
                    "versichertenkarte mitbringen",
                weak = "cita, consulta",
                names = "doctolib, zocdoc, docplanner, doktortakvimi, e nabız",
            ),
            Subcategory.HEALTH_FITNESS to terms(
                key = "adım sayısı, heart rate, active calories, kalori yakıldı, yakılan kalori, herzfrequenz, fréquence cardiaque, " +
                    "frecuencia cardíaca, frequência cardíaca, detak jantung, avg pace, ortalama tempo, günlük hedef, daily goal, " +
                    "tagesziel, objectif quotidien, objetivo diario, meta diária, target harian, step count, adım hedefi, schritte heute, " +
                    "pas aujourd'hui, pasos hoy, passos hoje, langkah hari ini, sleep score, uyku skoru, uyku süresi, schlafdauer, " +
                    "durée du sommeil, horas de sueño, horas de sono, durasi tidur, resting heart rate, dinlenik nabız, ruhepuls, " +
                    "personal best, kişisel rekor, reps, sets, set tekrar, bench press, squat, deadlift, push ups, şınav, mekik, plank, " +
                    "kalori açığı, calories burned, kalorien verbrannt, calories brûlées, calorías quemadas, calorias queimadas, " +
                    "kalori terbakar, su takibi, water intake, macros, protein karbonhidrat, period tracker, regl takvimi, cycle day, " +
                    "kilo takibi, weight tracker",
                strong = "cardio, kardiyo, workout, workouts, antrenman, antrenmanı, pace, elevation, cadence, kadans, running, laufen, course à pied, " +
                    "corrida, lari, bisiklet, cycling, radfahren, yoga, pilates, fitness, gym, spor salonu, treino, entrenamiento, " +
                    "entraînement, latihan, meditasyon, meditation",
                medium = "body fat, vücut yağı, körperfett, masse grasse, grasa corporal, gordura corporal, lemak tubuh, bmi, vki, egzersiz*, exercise, exercises, nabız, adım, steps, schritte, pasos, passos, langkah, bpm, kcal, kkal, uyku, " +
                    "sleep, koşu",
                weak = "distance, mesafe, distanz, distancia, distância, jarak, duration, süre, dauer, durée, duración, duração, durasi, " +
                    "tempo, correr, training",
                names = "strava, fitbit, garmin, samsung health, apple health",
            ),
        ),
        rule(
            CatalogCategory.PEOPLE_PETS,
            terms(
                medium = "aile, family, familie, famille, familia, família, keluarga, bebek, baby, bébé, bebé, bebê, bayi",
                weak = "anne, baba, mom, dad, mama, papa, kardeş, sister, brother, eş, husband, wife, çocuk, child, kids, love, sevgi",
            ),
            Subcategory.PEOPLE_PETS_EVENT to terms(
                key = "düğün davetiyesi, doğum günü partisi, doğum günü partisine, wedding invitation, birthday party, you're invited, " +
                    "you are invited, davetlisin, davetlisiniz, rsvp, einladung zur hochzeit, invitation au mariage, invitación de boda, " +
                    "convite de casamento, undangan pernikahan, save the date, aramıza katıldı, dünyaya geldi, hoş geldin bebek, " +
                    "it's a boy, it's a girl, baby shower, welcome baby, new arrival, wir freuen uns über die geburt, geburtsanzeige, " +
                    "naissance de, vous annoncer la naissance, nacimiento de, ha nacido, nasceu, chá de bebê, telah lahir, " +
                    "kelahiran putra, kelahiran putri, engagement party, nişanımıza, kına gecesi, düğünümüze, evleniyoruz, " +
                    "we're getting married, wir heiraten, nous nous marions, vamos a casarnos, vamos nos casar, kami menikah, " +
                    "join us to celebrate, bizimle kutlayın, feiert mit uns, housewarming, ev partisi, mezuniyet töreni, " +
                    "graduation party, yıl dönümü, hochzeitstag, anniversaire de mariage, aniversario de bodas, vefat, taziye, cenaze, " +
                    "beerdigung, obsèques, mevlit, sünnet, iftar daveti, bar mitzvah, baptism, taufe, baptême, bautizo, batizado, aqiqah, " +
                    "ulang tahun, doğum günün kutlu olsun, iyi ki doğdun, alles gute zum geburtstag, joyeux anniversaire, " +
                    "feliz cumpleaños, feliz aniversário, selamat ulang tahun",
                strong = "wedding, düğün, düğünü, nikah*, hochzeit, boda, mariage, casamento, pernikahan, nişan töreni, sünnet düğünü, " +
                    "gelin, damat, bride, groom, parti, party, fête, fiesta, festa, pesta, feier, kutlama, celebration, dress code, " +
                    "naissance, geburt, nacimiento, nascimento, kelahiran, doğum, parents, eltern, kıyafet, konuk, plus one, parabéns, " +
                    "funeral, anniversary, happy birthday",
                medium = "davetiye, davetiyesi, invitation, einladung, invitación, convite, undangan, doğum günü, birthday, geburtstag, " +
                    "lcv",
            ),
            Subcategory.PEOPLE_PETS_PET to terms(
                key = "evcil hayvan*, veteriner kliniği, pet care, aşı karnesi, dokter hewan, tierarztpraxis, kayıp kedi, kayıp köpek, " +
                    "lost dog, lost cat, entlaufen, chien perdu, chat perdu, perro perdido, gato perdido, cachorro perdido, " +
                    "kucing hilang, sahiplendirme, yuva arıyor, adopt a pet, up for adoption, zuhause gesucht, à adopter, en adopción, " +
                    "para adoção, adopsi, pet passport, mikroçip, microchip, heimtierausweis, impfpass, carnet de vaccination, " +
                    "cartilla veterinaria, carteira de vacinação, buku vaksin, köpek maması, kedi maması, dog food, cat food, " +
                    "hundefutter, katzenfutter, parazit damlası, flea and tick",
                strong = "veteriner, veterinary, tierarzt, vétérinaire, veterinario, veterinário, puppy, kitten, vet approved, evcil, " +
                    "haustier, animal de compagnie, mascota, animal de estimação, hewan peliharaan, anjing, kucing, perro, gato, " +
                    "cachorro, chien, cinsi, kısırlaştırma, neutered, spayed, kastriert, stérilisé, esterilizado, castrado, patili, " +
                    "tasma, groomer",
                medium = "kedi, köpek, your dog, your cat, hund, katze, kuduz aşısı, karma aşı, breed, race, rasse, raza, raça, ras, pet, " +
                    "pets, leash",
            ),
        ),
        rule(
            CatalogCategory.NATURE,
            terms(
                weak = "doğa, nature, natur, naturaleza, natureza, alam, orman, forest, wald, forêt, bosque, floresta, hutan",
            ),
            Subcategory.NATURE_PLANT to terms(
                key = "bitki bakımı, bitki bakım, orkide bakımı, plant care, sulama sıklığı, pflanzenpflege, zimmerpflanze*, " +
                    "cuidado de las plantas, entretien des plantes, cuidados com plantas, perawatan tanaman, nasıl bakılır bitki, " +
                    "watering schedule, water weekly, plant identified, bitki tanımlandı, pflanze erkannt, identifier la plante, " +
                    "identificar planta, identificador de plantas, gießen einmal, arroser, arrosage, rega a cada, adubar, adubação, " +
                    "düngen, gübre, gübreleme, fertilizer, fertilize, engrais, pupuk, siram, penyiraman, toprak nemi, potting mix, " +
                    "well draining soil, budama, pruning, pruner, muda por, poda, pemangkasan, tohum ekimi, sowing, aussaat, semis, " +
                    "siembra, semeadura, penanaman, bahçe bakımı, gardening, gartenarbeit, jardinage, jardinería, jardinagem, berkebun, " +
                    "full sun, partial shade, tam güneş, yarı gölge, sonnig, halbschatten, mi ombre, plein soleil, media sombra, " +
                    "pleno sol, meia sombra, sinar matahari, hardiness zone",
                strong = "indirect light, luz indirecta, repot, saksı değişimi, toxic to cats, toxic to pets, kediler için zehirli, " +
                    "giftig für katzen, toxique pour les chats, tóxica para gatos, blätter, feuilles, hojas, folhas, daun, wurzeln, " +
                    "racines, raíces, raízes, akar, çiçeklenme, bloom, blüte, floraison, floración, floração, sukulentler, cactus, " +
                    "kaktüs, kaktus, monstera, pothos, orchid, orchidee, orchidée, orquídea, anggrek, saksıda, pot de, maceta, pot tanaman",
                medium = "sulama, water every, bitki, bitkiler*, saksı, sukulent, orkide, plants, houseplant, regar, gießen, sunlight, " +
                    "güneş, soleil, humidity, lumière, cahaya, soil, toprak, erde, terre, tanah, garten, jardin, jardín, jardim, kebun, " +
                    "bunga, fleur, blume, rose, gül, leaves, yaprak, topf, vaso, roots, rega, riego, kök",
                weak = "çiçek, plant, flower, luz, licht, terra, tierra, garden, bahçe, sonne",
            ),
            Subcategory.NATURE_ANIMAL to terms(
                key = "yaban hayatı, wildlife, nesli tehlike*, conservation status, endangered species, wildtiere, faune sauvage, " +
                    "vida silvestre, vida selvagem, satwa liar, range map, life list, heard just now, bird id, kuş gözlemi, " +
                    "bird watching, vogelbeobachtung, ornithologie, observación de aves, observação de aves, pengamatan burung, " +
                    "nesting season, göç yolları, migration route, zugvögel, oiseau migrateur, population trend, iucn, kırmızı liste, " +
                    "red list, rote liste, liste rouge, lista roja, lista vermelha, daftar merah, national geographic, milli park, " +
                    "national park, nationalpark, parc national, parque nacional, taman nasional, omnivore, herbivore, carnivore, otçul, " +
                    "etçil, scientific name, bilimsel adı, wissenschaftlicher name, nom scientifique, nombre científico, nome científico, " +
                    "nama ilmiah",
                strong = "kuş, kuşu, vogel, oiseau, ave, pássaro, burung, mammal, säugetier, mammifère, mamífero, mamalia, reptile, " +
                    "sürüngen, reptil, insect, böcek, insekt, insecte, insecto, inseto, serangga, fish species, balık türü, predator, " +
                    "avcı, raubtier, prédateur, depredador, wingspan, kanat açıklığı, flügelspannweite, envergure, envergadura, lifespan, " +
                    "yaşam süresi, lebensdauer, sarang, yuva, feeders, plumage, beslenme, yavru, cub, cubs",
                medium = "habitat, memeli*, species, yaşam alanı, best match, fun facts about",
                weak = "crest, nest, diet, bird, birds",
            ),
        ),
        rule(
            CatalogCategory.ENTERTAINMENT,
            terms(
                medium = "etkinlik, event, veranstaltung, événement, evento, acara, festival, festivali, tiyatro, theatre, theater, " +
                    "théâtre, teatro, sahne, stage",
                names = "biletix, biletinial, passo, ticketmaster, eventbrite, eventim, fnac spectacles, sympla, loket",
            ),
            Subcategory.ENTERTAINMENT_MOVIE_SERIES to terms(
                key = "izlemeye devam et, continue watching, vizyondaki filmler, reprendre la lecture, weiterschauen, continuar viendo, " +
                    "continuar assistindo, lanjutkan menonton, imdb, now showing, vizyonda, seans, seanslar, showtimes, im kino, " +
                    "à l'affiche, en cartelera, em cartaz, sedang tayang, jadwal tayang, pilih bioskop, directed by, yönetmen, regie, " +
                    "réalisé par, dirigida por, dirigido por, sutradara, watchlist, izleme listem, where to watch, nereden izlenir, " +
                    "wo läuft, où regarder, dónde ver, onde assistir, watched, izledim, gesehen, rotten tomatoes, letterboxd, imax, " +
                    "sinema bileti, movie ticket, kinoticket, ticket de cinéma, entrada de cine, ingresso de cinema, tiket bioskop, " +
                    "next episode, sonraki bölüm, nächste folge, épisode suivant, siguiente episodio, próximo episódio, " +
                    "episode berikutnya, skip intro, introyu atla, new episodes, yeni bölümler",
                strong = "bande annonce, trailers, película, bioskop, kino, cinéma, cine, reparto, elenco, oyuncular, besetzung, pemeran, " +
                    "starring, screenplay, senaryo, dublaj, altyazılı, subtitles, untertitel, sous titres, subtítulos, legendas, " +
                    "sulih suara, documentary, belgesel, dokumentation, anime",
                medium = "watch history, izleme geçmişi, live tv, canlı tv, play all, play queue, genres, director, fragman, fragmanı, trailer, sinema, sinemalar*, cinema, episode, episodes, sezon, sezonu, bölüm, bölümler, " +
                    "staffel, saison, épisode, temporada, season, cuplikan, musim, film, filmi, filmler, movie, movies, dizi, dizisi, " +
                    "series, serie, série, comedy, komedi, horror, thriller, cast",
                weak = "salon, studio, drama, credits, distribution",
                names = "netflix, disney, prime video, blutv, exxen, hbo, mubi",
            ),
            Subcategory.ENTERTAINMENT_MUSIC to terms(
                key = "şu an çalıyor, now playing, çalma listesi*, add to playlist, tocando agora, reproduciendo ahora, écoute en cours, " +
                    "aktuelle wiedergabe, sedang diputar, zur playlist hinzufügen, your top songs, top artists, top songs, wrapped, " +
                    "minutes listened, dinlenen dakika, artista más escuchado, minutos escuchados, tu canción número, minutos ouvidos, " +
                    "músicas mais ouvidas, meistgehört, titres les plus écoutés, lagu teratas, menit didengar, konser bileti, " +
                    "konser biletleri, konserleri, tour dates, tour 2026, tour 2027, world tour, doors open, kapı açılışı, einlass, " +
                    "ouverture des portes, apertura de puertas, abertura dos portões, sıradaki şarkı, up next in queue, liked songs, " +
                    "beğenilen şarkılar, lieblingssongs, titres likés, canciones que te gustan, músicas curtidas, lagu yang disukai, " +
                    "chords, akorlar, akkorde, tuning, karaoke, sheet music, line up",
                strong = "playlist, lyrics, songtext, canción, canciones, remix, live at, vinyl, podcast, bölümü dinle, grup konseri, " +
                    "orkestra, orchestra, reproducciones, reproduções, dinlenme, wiedergaben, écoutes",
                medium = "latest release, monthly audience, monthly listeners, aylık dinleyici, albums, albümler, artists, sanatçılar, playlists, shuffle, karışık çal, recently played, son çalınanlar, albüm, albümü, album, şarkı, şarkısı, song, songs, konser, konseri, concert, sözler, letra, paroles, music, " +
                    "müzik, musik, musique, música, músicas, lagu, parça",
                weak = "queue, up next, oynatma sırası, warteschlange, file d'attente, cola de reproducción, fila de reprodução, antrean putar, radio, radyo, artist, artista, künstler, track, tracks, titel, titre, single, band, ep, streams, plays, sıra no, blok, feat",
                names = "spotify, apple music, youtube music, deezer, fizy, soundcloud, shazam",
            ),
            Subcategory.ENTERTAINMENT_GAME to terms(
                key = "game over, high score, play again, tekrar oyna, yeni rekor, level up, new record, spiel vorbei, nouveau record, " +
                    "steam community, win rate, battle pass, claim rewards, ödülleri al, matchmaking, mağlubiyet, you win, you lose, " +
                    "kazandın, kaybettin, gewonnen, verloren, victoire, défaite, derrota, vitória, menang, kalah, new high score, " +
                    "daily reward, günlük ödül, tägliche belohnung, récompense quotidienne, recompensa diaria, recompensa diária, " +
                    "hadiah harian, main lagi, jogar novamente, jugar de nuevo, rejouer, nochmal spielen, tap to play, tap to start, " +
                    "oynamak için dokun, press start, insert coin, game center, play games, seviye atladın, leveled up, quest completed, " +
                    "görev tamamlandı, season recap, guild, lonca, headshot, xp kazandın, k d, checkmate, şah mat, chess com, wordle, " +
                    "sudoku, candy crush, pubg, valorant, fortnite, brawl stars, clash royale, clash of clans, league of legends, " +
                    "mobile legends, free fire, genshin",
                strong = "new game, continue game, yeni oyun, oyuna devam et, neues spiel, spiel fortsetzen, nouvelle partie, nueva partida, novo jogo, " +
                    "permainan baru, gamer, spieler, joueur, jugador, jogador, pemain, multiplayer, çok oyunculu, ranked, peringkat, altın paran, " +
                    "elmas, münzen, pièces, monedas, moedas, koin, canlar, moves left, kalan hamle, silah, waffe, senjata",
                medium = "level, seviye, achievement*, can kaldı, lives left, game, games, oyun, oyunu, oyunlar, spiel, spiele, jeu, " +
                    "juego, jogo, permainan, player, players, oyuncu, rank, rang, rango, sıralama, xp, gems, lives, weapon, inventory, " +
                    "envanter, skin, skins, loot, clan, klan, squad, kills, wins, matches, victoria, zafer, victory, defeat, boss",
                weak = "score, skor, puan, tur, stage, round, coins, arma, arme",
                names = "playstation, xbox, nintendo, epic games, roblox, minecraft",
            ),
            Subcategory.ENTERTAINMENT_SPORT to terms(
                key = "süper lig, champions league, şampiyonlar ligi, premier league, la liga, laliga, bundesliga, serie a, ligue 1, " +
                    "puan durumu, maç istatistikleri, matchday, spieltag, full time, half time, devre arası, ilk yarı, ikinci yarı, " +
                    "maç sonucu, maç özeti, halbzeit, mi temps, fin du match, medio tiempo, final del partido, fim de jogo, " +
                    "babak pertama, babak kedua, ilk 11, starting xi, aufstellung, composition, alineación, escalação, susunan pemain, " +
                    "possession, topla oynama, ballbesitz, posesión, posse de bola, penguasaan bola, shots on target, isabetli şut, " +
                    "corner kicks, kornerler, sarı kart, kırmızı kart, yellow card, red card, gelbe karte, carton jaune, " +
                    "tarjeta amarilla, cartão amarelo, kartu kuning, fixtures, fikstür, spielplan, calendrier des matchs, " +
                    "calendario de partidos, tabela, klasemen, classement, clasificación, world cup, dünya kupası, weltmeisterschaft, " +
                    "coupe du monde, copa del mundo, copa do mundo, piala dunia, euro 2028, uefa, fifa, formula 1, grand prix, wimbledon, " +
                    "us open, roland garros, euroleague, olympics, olimpiyat, transfer haberleri, maç bileti, match ticket, brasileirão, " +
                    "liga 1, eredivisie, copa libertadores, bahis, iddaa",
                strong = "line ups, goals, goles, kick off, partido, jogo de, pertandingan, spiel gegen, takım, mannschaft, équipe, " +
                    "equipo, equipe, football, futbol, fußball, fútbol, futebol, sepak bola, basketbol, basketball, voleybol, volleyball, " +
                    "tenis, tennis, badminton, points table, puan tablosu, teknik direktör, entraîneur, entrenador, pelatih, asist, " +
                    "assist, assists, penaltı, penalty, elfmeter, hat trick, stadyum, stadion, stade, estadio, estádio, halbfinale, " +
                    "demi finale, semifinal, yarı final, quarter final, çeyrek final",
                medium = "maç, maçı, maçlar*, match day, lig, ligi, gol, tore, tabelle, stadium, nba, match, matches, team stats, " +
                    "standings",
                weak = "pts, tim, coach, trainer, técnico",
                names = "galatasaray, fenerbahçe, beşiktaş, trabzonspor, real madrid, barcelona, arsenal, chelsea, liverpool, fc bayern, " +
                    "manchester united, manchester city, tottenham, juventus, psg, marseille, dortmund, atletico madrid, flamengo, " +
                    "palmeiras, corinthians, persija, persib, lakers, celtics, anadolu efes",
            ),
            Subcategory.ENTERTAINMENT_BOOK to terms(
                key = "goodreads, isbn, want to read, paperback, hardcover, taschenbuch, tapa blanda, currently reading, şu an okuyor, " +
                    "okuma listem, okumak istiyorum, okudum, reading challenge, okuma hedefi, reading goal, page of, sayfa okundu, " +
                    "1000kitap, kindle unlimited, audible, sesli kitap, audiobook, hörbuch, livre audio, audiolibro, audiolivro, " +
                    "buku audio, bestseller, çok satanlar, bestsellerliste, book club, kitap kulübü, first edition, birinci baskı, " +
                    "gebundene ausgabe, couverture rigide, tapa dura, capa dura, capa comum, sampul keras, epub, manga chapter, " +
                    "chapter summary novel",
                strong = "continue listening, dinlemeye devam et, weiterhören, kindle, yayınları, yayınevi, livre de poche, bücher, livres, novela, verlag, éditeur, penerbit, autora, auteur, " +
                    "penulis, autorin, okur puanı, sayfa sayısı, page count, seitenzahl, basım, baskı",
                medium = "kitap, kitabı, kitaplar*, roman, romanı, novel, libro, author, book, books, buch, livre, livro, libros, livros, " +
                    "buku, publisher",
                weak = "sayfa, pages, seiten, yazar, yazarı, edition, autor, editora, editorial",
            ),
        ),
    )

    /** Screens that name other things without being about them: codes to sign in with, lists of calls or notifications. */
    val nothing: List<Term> = terms(
        key = "doğrulama kodunuz, doğrulama kodun, doğrulama kodu girin, onay kodunuz, verification code, your code is, login code, sign in code, " +
            "tek kullanımlık şifre, tek kullanımlık şifreniz, tek seferlik şifre, tek seferlik şifreniz, giriş kodunuz, one time password, " +
            "one time code, bestätigungscode, anmeldecode, dein code, ihr code, code de vérification, code de connexion, votre code, " +
            "código de verificación, código de acceso, tu código, código de verificação, código de acesso, seu código, kode verifikasi, kode otp, " +
            "otp, son aramalar, tuş takımı, recent calls, call log, keypad, anrufliste, wähltastatur, journal d'appels, clavier, llamadas recientes, " +
            "registro de llamadas, chamadas recentes, registro de chamadas, panggilan terakhir, log panggilan, swipe up to open, swipe to unlock, " +
            "notification center, bildirim merkezi, tüm bildirimler, tümünü temizle, clear all, zum entsperren, glisser pour déverrouiller, " +
            "desliza para desbloquear, deslize para desbloquear, geser untuk membuka, hissedilen, feels like, gefühlt, ressenti, sensación térmica, " +
            "sensação térmica, terasa seperti, imsak, prayer times, namaz vakitleri, jadwal sholat, kronometre, stopwatch, alarm kur, world clock, " +
            "dünya saati, hesap makinesi, calculator",
    )
}
