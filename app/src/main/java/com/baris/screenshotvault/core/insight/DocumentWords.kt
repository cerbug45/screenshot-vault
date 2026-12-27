package com.baris.screenshotvault.core.insight

/** What people call the kinds of documents, in the app's languages, so that they can be searched for. */
object DocumentWords {
    val names: Map<Set<DocumentType>, List<String>> = mapOf(
        setOf(DocumentType.INVOICE, DocumentType.RECEIPT) to
            "fatura,fiş,makbuz,receipt,invoice,bill,rechnung,beleg,quittung,kassenbon,facture,reçu,ticket de caisse,factura,recibo,nota fiscal,faktur,struk",
        (DocumentType.entries - DocumentType.NONE).toSet() to
            "belge,evrak,doküman,document,dokument,unterlagen,documento,papier,dokumen",
        setOf(DocumentType.PAYMENT) to
            "dekont,ödeme,havale,payment,transfer,zahlung,überweisung,paiement,virement,pago,transferencia,pagamento,transferência,comprovante,pembayaran",
        setOf(DocumentType.ORDER) to "sipariş,order,bestellung,commande,pedido,pesanan",
        setOf(DocumentType.WARRANTY) to "garanti,garanti belgesi,warranty,guarantee,garantie,garantía,garantia,garansi",
        setOf(DocumentType.FLIGHT) to
            "uçuş,uçak bileti,biniş kartı,flight,boarding pass,flug,bordkarte,vol,carte d'embarquement,vuelo,tarjeta de embarque,voo,cartão de embarque,penerbangan",
        setOf(DocumentType.HOTEL) to "otel,konaklama,hotel,accommodation,unterkunft,hôtel,hébergement,alojamiento,hospedagem,penginapan",
        setOf(DocumentType.TRANSPORT) to "otobüs bileti,tren bileti,bus ticket,train ticket,fahrkarte,billet de train,billete de tren,passagem,tiket kereta",
        setOf(DocumentType.EVENT) to "etkinlik,konser bileti,event,concert ticket,veranstaltung,événement,evento,acara",
        setOf(DocumentType.FLIGHT, DocumentType.TRANSPORT, DocumentType.EVENT) to "bilet,ticket,fahrschein,billet,billete,entrada,bilhete,ingresso,tiket",
        setOf(DocumentType.FLIGHT, DocumentType.HOTEL, DocumentType.TRANSPORT) to "seyahat,rezervasyon,travel,trip,booking,reservation,reise,buchung,voyage,réservation,viaje,reserva,viagem,perjalanan,reservasi",
        setOf(DocumentType.APPOINTMENT) to "randevu,appointment,termin,rendez-vous,cita,consulta,janji temu",
        setOf(DocumentType.PRESCRIPTION) to "reçete,prescription,rezept,ordonnance,receta médica,receita médica,resep dokter",
        setOf(DocumentType.HEALTH) to "tahlil,sağlık raporu,lab results,laborbefund,analyses,análisis,exame,hasil lab",
        setOf(DocumentType.IDENTITY) to "kimlik,pasaport,ehliyet,passport,identity card,driving licence,ausweis,reisepass,führerschein,passeport,pièce d'identité,pasaporte,documento de identidad,passaporte,identidade,paspor,ktp",
    ).mapValues { it.value.split(',') }

    /** Words people put around what they look for. They are only skipped when something else is understood. */
    internal val fillers: Set<String> = (
        "bul,goster,getir,ara,hangi,hangisi,hangisiydi,nerede,neredeydi,nerde,aldigim,aldigimiz,yaptigim,gittigim,cektigim,olan,ile,icin,ve,bir,benim,bana,var,mi,mu,neydi,nedir,ne,en,son,cekilen,eklenen,icinde,iceren,ait,ilgili,tum,butun," +
            "find,show,me,my,the,a,an,of,from,with,for,in,on,which,where,was,is,are,i,bought,took,that,all,and,did,do,about,containing," +
            "zeig,zeige,finde,mir,meine,mein,meinen,meiner,meines,meinem,ein,eine,einen,der,die,das,den,dem,von,mit,fur,im,aus,welche,welcher,wo,war,ist,alle,ich,habe,gekauft," +
            "montre,trouve,moi,mes,mon,ma,le,la,les,de,du,des,un,une,avec,pour,dans,quel,quelle,ou,etait,est,j,ai,achete,tous,toutes," +
            "muestra,busca,encuentra,mis,mi,el,los,las,del,con,para,en,cual,donde,estaba,era,que,compre,todas,todos,una," +
            "mostre,encontre,minhas,meus,minha,meu,o,os,as,do,da,dos,das,com,no,na,qual,onde,estava,comprei,todas,todos,uma,em," +
            "cari,tampilkan,saya,yang,dari,dengan,untuk,di,mana,semua,beli"
        ).split(',').toSet()
}
