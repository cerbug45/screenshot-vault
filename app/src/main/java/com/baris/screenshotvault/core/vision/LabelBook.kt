package com.baris.screenshotvault.core.vision

import com.baris.screenshotvault.core.text.SearchText

/**
 * What the image model's labels are called in the app's seven languages. It lets a search for "deniz", "Meer" or
 * "playa" find pictures in which the model saw a beach, and lets the app say in words what it saw.
 *
 * Each line: the model's labels, more English words, then Turkish, German, French, Spanish, Portuguese, Indonesian.
 * The first word of a language is the one that is shown. The model's label list is at
 * https://developers.google.com/ml-kit/vision/image-labeling/label-map
 */
object LabelBook {
    class Entry internal constructor(val labels: Set<String>, private val words: Map<String, List<String>>) {
        /** What to show; English where a language is missing. */
        fun name(language: String): String = (words[language] ?: words.getValue("en")).first()

        /** All languages at once: people type "pizza" and "selfie" everywhere. */
        internal val spellings: Set<List<String>> =
            words.values.flatten().map { SearchText.tokenize(it) }.filter { it.isNotEmpty() }.toSet()
    }

    private val languages = listOf("en", "tr", "de", "fr", "es", "pt", "id")

    val entries: List<Entry> = """
        cat,himalayan,ragdoll,pixie_bob,sphynx|cat|kedi|Katze|chat|gato|gato|kucing
        dog,shetland_sheepdog,dalmatian,basset_hound,cairn_terrier,shikoku,cavalier,boxer|dog|köpek|Hund|chien|perro|cachorro,cão|anjing
        bird,duck,waterfowl,penguin|bird|kuş|Vogel|oiseau|pájaro,ave|pássaro,ave|burung
        horse,rein,bridle|horse|at|Pferd|cheval|caballo|cavalo|kuda
        cattle,bull,herd|cow,cattle|inek,sığır,boğa|Kuh,Rind|vache|vaca|vaca|sapi
        butterfly,insect,larva|insect,butterfly|böcek,kelebek|Insekt,Schmetterling|insecte,papillon|insecto,mariposa|inseto,borboleta|serangga,kupu-kupu
        bear|bear|ayı|Bär|ours|oso|urso|beruang
        turtle|turtle|kaplumbağa|Schildkröte|tortue|tortuga|tartaruga|kura-kura
        pomacentridae,aquarium,reef|fish,aquarium|balık,akvaryum|Fisch,Aquarium|poisson,aquarium|pez,acuario|peixe,aquário|ikan,akuarium
        flower,petal,wreath|flower|çiçek|Blume,Blüte|fleur|flor|flor|bunga
        plant,flora,twig,branch,flowerpot|plant|bitki,saksı|Pflanze|plante|planta|planta|tanaman
        garden,park|garden,park|bahçe,park|Garten,Park|jardin,parc|jardín,parque|jardim,parque|taman
        forest,jungle|forest|orman|Wald|forêt|bosque,selva|floresta|hutan
        field,farm,ranch,prairie,barn|field,farm|tarla,çiftlik|Feld,Bauernhof|champ,ferme|campo,granja|campo,fazenda|ladang,pertanian
        beach,sand,dune|beach,sand|plaj,kumsal,kum|Strand,Sand|plage,sable|playa,arena|praia,areia|pantai,pasir
        boat,sailboat,speedboat,kayak,canoe,skiff,clipper,frigate,brig,submarine|boat,ship|tekne,gemi,bot|Boot,Schiff|bateau|barco|barco,navio|perahu,kapal
        lake,river,waterfall,swamp,pier|lake,river,water|göl,nehir,şelale|See,Fluss,Wasserfall|lac,rivière,cascade|lago,río,cascada|lago,rio,cachoeira|danau,sungai,air terjun
        pool,swimming,bathing,swimwear|pool,swimming|havuz,yüzme|Schwimmbad,Schwimmen|piscine,natation|piscina,natación|piscina,natação|kolam renang,berenang
        underwater,scuba_diving,snorkeling,wetsuit|diving,underwater|dalış,su altı|Tauchen|plongée|buceo|mergulho|menyelam
        mountain,cliff,canyon,volcano,rock,cave,caving|mountain,rock|dağ,kaya,mağara|Berg,Felsen|montagne,rocher|montaña,roca|montanha,rocha|gunung,batu
        ice,iceberg,icicle,glacier,sled,sledding,skiing,snowboarding|snow,ice|kar,buz,kayak|Schnee,Eis,Ski|neige,glace,ski|nieve,hielo,esquí|neve,gelo,esqui|salju,es
        desert,soil|desert|çöl,toprak|Wüste|désert|desierto|deserto|gurun
        sunset|sunset,sunrise|gün batımı,gün doğumu|Sonnenuntergang|coucher de soleil|atardecer,puesta de sol|pôr do sol|matahari terbenam
        sky,rainbow,fog,storm,lightning|sky,weather|gökyüzü,gökkuşağı,sis,fırtına|Himmel,Regenbogen|ciel,arc-en-ciel|cielo,arcoíris|céu,arco-íris|langit,pelangi
        moon,star,nebula,comet,space,aurora,rocket|space,moon,star|uzay,ay,yıldız|Weltraum,Mond,Stern|espace,lune,étoile|espacio,luna,estrella|espaço,lua,estrela|angkasa,bulan,bintang
        skyline,skyscraper,tower|city,skyscraper|şehir,gökdelen,kule|Stadt,Hochhaus,Turm|ville,gratte-ciel,tour|ciudad,rascacielos,torre|cidade,arranha-céu,torre|kota,gedung pencakar langit,menara
        building,brick,roof,infrastructure,construction,factory,dam|building|bina,yapı,inşaat|Gebäude|bâtiment|edificio|prédio,edifício|bangunan,gedung
        mosque|mosque|cami|Moschee|mosquée|mezquita|mesquita|masjid
        church,cathedral|church|kilise|Kirche|église|iglesia|igreja|gereja
        castle,palace,ruins,monument,temple,statue,lighthouse|monument,castle|kale,anıt,saray,heykel,tapınak|Schloss,Denkmal|château,monument|castillo,monumento|castelo,monumento|kastil,monumen,patung
        bridge|bridge|köprü|Brücke|pont|puente|ponte|jembatan
        road,asphalt|road,street|yol,cadde|Straße|route,rue|carretera,calle|estrada,rua|jalan
        museum,watercolor_paint,quilting|art,museum|sanat,müze,resim sanatı|Kunst,Museum|art,musée|arte,museo|arte,museu|seni,museum
        car,windshield,bumper,van,odometer,tire,wheel|car|araba,otomobil|Auto|voiture|coche,carro,auto|carro|mobil
        vehicle,tractor,rickshaw,wheelbarrow|vehicle|araç,taşıt|Fahrzeug|véhicule|vehículo|veículo|kendaraan
        bus|bus|otobüs|Bus|bus|autobús|ônibus|bus
        train,track|train|tren|Zug|train|tren|trem|kereta
        airplane,airliner,aircraft,aviation,helicopter|plane,airplane|uçak,helikopter|Flugzeug|avion|avión|avião|pesawat
        bicycle,cycling,unicycle|bicycle,bike|bisiklet|Fahrrad|vélo|bicicleta|bicicleta|sepeda
        motorcycle|motorcycle|motosiklet,motor|Motorrad|moto|moto,motocicleta|moto,motocicleta|sepeda motor
        food,cuisine,meal,lunch,supper,fast_food,vegetable,couscous,bento,pasteles,eating|food,meal|yemek,yiyecek|Essen|nourriture,repas|comida|comida|makanan
        pizza|pizza|pizza|Pizza|pizza|pizza|pizza|pizza
        cheeseburger,hot_dog|burger|hamburger,burger|Burger|burger,hamburger|hamburguesa|hambúrguer|burger
        sushi|sushi|suşi|Sushi|sushi|sushi|sushi|sushi
        bread|bread|ekmek|Brot|pain|pan|pão|roti
        cake,pie,cookie,icing,gelato|cake,dessert|pasta,tatlı,kurabiye,dondurma|Kuchen,Dessert,Eis|gâteau,dessert|pastel,postre,tarta|bolo,sobremesa|kue,makanan penutup
        fruit|fruit|meyve|Obst,Frucht|fruit|fruta|fruta|buah
        coffee,cappuccino|coffee|kahve|Kaffee|café|café|café|kopi
        juice,cola,cup|drink|içecek,meyve suyu|Getränk,Saft|boisson,jus|bebida,zumo|bebida,suco|minuman,jus
        wine,alcohol,bar|wine,alcohol|şarap,içki|Wein|vin|vino|vinho|anggur minuman
        menu|menu|menü|Speisekarte|menu,carte|menú,carta|cardápio|menu
        kitchen,cookware_and_bakeware,cutlery,tableware,countertop,saucer,porcelain|kitchen|mutfak,tabak,tencere|Küche,Geschirr|cuisine,vaisselle|cocina,vajilla|cozinha,louça|dapur,peralatan makan
        person,dude,model,standing,sitting,flesh,skin|person,people|insan,kişi|Person,Menschen|personne|persona,gente|pessoa,gente|orang
        selfie|selfie|selfie,özçekim|Selfie|selfie|selfie|selfie|swafoto,selfie
        baby|baby|bebek|Baby|bébé|bebé|bebê|bayi
        grandparent|grandparent|dede,nine,büyükanne|Großeltern|grands-parents|abuelos|avós|kakek,nenek
        crowd,team,crew,community,class|group,crowd|grup,kalabalık,ekip|Gruppe,Menschenmenge|groupe,foule|grupo,multitud|grupo,multidão|kelompok,kerumunan
        bride,groom,marriage,veil,prom,gown|wedding|düğün,gelin,damat|Hochzeit|mariage|boda|casamento|pernikahan
        party,balloon,fireworks,sparkler,event,nightclub,christmas,santa_claus,hanukkah,thanksgiving|party,celebration|parti,kutlama,doğum günü|Party,Feier|fête|fiesta|festa|pesta,perayaan
        concert,singer,musician,deejay,pop_music,musical,song|concert,music|konser,müzik,şarkıcı|Konzert,Musik|concert,musique|concierto,música|show,música|konser,musik
        piano,musical_instrument,horn|instrument|piyano,müzik aleti|Klavier,Instrument|piano,instrument|piano,instrumento|piano,instrumento|piano,alat musik
        dance,ballroom|dance|dans|Tanz|danse|baile|dança|tarian
        graduation,mortarboard|graduation|mezuniyet,kep|Abschluss|diplôme,remise des diplômes|graduación|formatura|wisuda
        school,whiteboard,blackboard,desk|school,whiteboard|okul,tahta,sınıf|Schule,Tafel|école,tableau|escuela,pizarra|escola,quadro|sekolah,papan tulis
        soccer,stadium,sports,rugby,softball,badminton,competition,race,racing,running,marathon,archery,gymnastics,polo|sport,football|spor,futbol,maç,koşu|Sport,Fußball|sport,football|deporte,fútbol|esporte,futebol|olahraga,sepak bola
        surfing,surfboard,windsurfing,wakeboarding,waterskiing,rafting,rowing|surfing|sörf|Surfen|surf|surf|surfe|selancar
        camping,backpacking,bonfire,picnic,vacation,safari|camping,holiday|kamp,tatil,piknik|Camping,Urlaub|camping,vacances|camping,vacaciones|acampamento,férias|berkemah,liburan
        fishing|fishing|balık tutma|Angeln|pêche|pesca|pesca|memancing
        playground,swing,ferris_wheel,circus,carnival,clown|playground,fair|lunapark,oyun parkı,sirk|Spielplatz,Jahrmarkt|aire de jeux,fête foraine|parque infantil,feria|parquinho,circo|taman bermain,sirkus
        toy,stuffed_toy,lego,plush|toy|oyuncak|Spielzeug|jouet|juguete|brinquedo|mainan
        shoe,sneakers,foot|shoe,shoes|ayakkabı,spor ayakkabı|Schuh,Schuhe|chaussure,chaussures|zapato,zapatillas|sapato,tênis|sepatu
        bag,handbag|bag|çanta|Tasche|sac|bolso,bolsa|bolsa|tas
        dress,sari|dress|elbise|Kleid|robe|vestido|vestido|gaun
        jacket,outerwear,blazer,tuxedo,jersey,jeans,denim,shorts,leggings,tights,wool,textile,scarf,tie|clothes,jacket|giysi,ceket,pantolon,kot|Kleidung,Jacke|vêtement,veste|ropa,chaqueta|roupa,jaqueta|pakaian,jaket
        hat,cap,beanie,helmet|hat|şapka,kask|Hut,Mütze|chapeau|sombrero,gorra|chapéu,boné|topi
        glasses,sunglasses,goggles|glasses|gözlük|Brille|lunettes|gafas|óculos|kacamata
        jewellery,necklace,bracelet,ring,bangle|jewellery|takı,kolye,yüzük,bileklik|Schmuck|bijou|joya,collar,anillo|joia,colar,anel|perhiasan
        clock|clock,watch|saat|Uhr|horloge,montre|reloj|relógio|jam
        umbrella|umbrella|şemsiye|Regenschirm|parapluie|paraguas|guarda-chuva|payung
        lipstick,eyelash|makeup|makyaj,ruj|Make-up|maquillage|maquillaje|maquiagem|riasan
        mobile_phone|phone|telefon|Handy,Telefon|téléphone|teléfono,móvil|celular,telefone|ponsel,telepon
        computer|computer,laptop|bilgisayar|Computer|ordinateur|ordenador,computadora|computador|komputer
        television,subwoofer|television,tv|televizyon,hoparlör|Fernseher|télévision|televisión|televisão|televisi
        couch,loveseat,chair,cabinetry,shelf,drawer,bench,armrest,bunk_bed,pillow,cushion,curtain,lampshade|furniture,sofa|mobilya,koltuk,sandalye,dolap|Möbel,Sofa|meuble,canapé|mueble,sofá,silla|móvel,sofá,cadeira|perabot,sofa,kursi
        bedroom,room,bathroom,sink,stairs,wall,tile|room,bathroom|oda,banyo,yatak odası|Zimmer,Bad|chambre,salle de bain|habitación,baño|quarto,banheiro|kamar,kamar mandi
        product|product|ürün|Produkt|produit|producto|produto|produk
        receipt|receipt|fiş|Kassenbon,Beleg|ticket de caisse,reçu|recibo,ticket|recibo|struk
        paper|paper|kâğıt|Papier|papier|papel|papel|kertas
        passport|passport|pasaport|Reisepass|passeport|pasaporte|passaporte|paspor
        money|money|para,banknot|Geld|argent|dinero|dinheiro|uang
        news,newspaper|newspaper,news|gazete,haber|Zeitung,Nachrichten|journal,actualités|periódico,noticias|jornal,notícias|koran,berita
        poster|poster|afiş,poster|Plakat,Poster|affiche|cartel,póster|cartaz,pôster|poster
        presentation|presentation,slide|sunum,slayt|Präsentation|présentation|presentación|apresentação|presentasi
        web_page|web page,website|web sayfası,internet sitesi|Webseite|page web|página web|página web|halaman web
        comics,superhero,superman,supervillain,joker,fiction,dragon,dinosaur|cartoon,comics|çizgi roman,çizgi film|Comic|bande dessinée|cómic|quadrinhos|komik
        flag|flag|bayrak|Flagge|drapeau|bandera|bandeira|bendera
        fire|fire|ateş,yangın|Feuer|feu|fuego|fogo|api
        tattoo|tattoo|dövme|Tattoo|tatouage|tatuaje|tatuagem|tato
    """.trimIndent().lines().map { line ->
        val cells = line.split('|')
        check(cells.size == languages.size + 1) { line }
        Entry(cells[0].split(',').toSet(), languages.indices.associate { languages[it] to cells[it + 1].split(',') })
    }

    private val byLabel: Map<String, Entry> = entries.asReversed().flatMap { entry -> entry.labels.map { it to entry } }.toMap()

    fun entryFor(label: String): Entry? = byLabel[label]
}

/** The model's labels for one image as they are stored: "cat:92 couch:61", surest first. */
object StoredLabels {
    /** The model's own default threshold is 0.5; what is less sure than this is not kept. */
    private const val KEEP = 50
    private const val MOST = 12

    /** Marks what was seen in a picture that is part of a screen, not in the image as a whole. */
    private const val INSIDE = "@"

    /** How much of a screen its largest picture takes up, in percent. It is there for every screen that was looked at. */
    private const val SHARE = "@share:"
    private const val FILLS = 50

    /** [inside] is what the pictures in a screen show, the largest of which takes up [share] percent of it. */
    fun writeScreen(inside: List<Pair<String, Float>>, share: Int): String =
        (write(inside).split(' ').filter { it.isNotEmpty() }.map { INSIDE + it } + (SHARE + share)).joinToString(" ")

    fun fills(stored: String?): Boolean =
        stored.orEmpty().substringAfter(SHARE, "").substringBefore(' ').toIntOrNull()?.let { it >= FILLS } == true

    /** What the pictures in a screen show. */
    fun inside(stored: String?): List<Pair<String, Int>> = all(stored)
        .filter { it.first.startsWith(INSIDE) && it.first + ":" != SHARE }.map { it.first.removePrefix(INSIDE) to it.second }

    fun write(labels: List<Pair<String, Float>>): String = labels.groupBy({ it.first }, { it.second })
        .map { (label, sure) -> label to (sure.max() * 100).toInt().coerceAtMost(100) }
        .filter { it.first.isNotEmpty() && it.second >= KEEP }
        .sortedByDescending { it.second }
        .take(MOST)
        .joinToString(" ") { "${it.first}:${it.second}" }

    /** What there is to see: the pictures in a screen, or the image as a whole if it is not one. */
    fun seen(stored: String?): List<Pair<String, Int>> = if (SHARE in stored.orEmpty()) inside(stored) else read(stored)

    /** What the image as a whole shows. */
    fun read(stored: String?): List<Pair<String, Int>> = all(stored).filterNot { it.first.startsWith(INSIDE) }

    private fun all(stored: String?): List<Pair<String, Int>> = stored.orEmpty().split(' ').mapNotNull { item ->
        val percent = item.substringAfterLast(':', "").toIntOrNull() ?: return@mapNotNull null
        item.substringBeforeLast(':') to percent
    }

    /** What is sure enough to be searched for, as a whole or as a picture in a screen. */
    fun sure(stored: String?, percent: Int): List<String> = seen(stored).filter { it.second >= percent }.map { it.first }
}
