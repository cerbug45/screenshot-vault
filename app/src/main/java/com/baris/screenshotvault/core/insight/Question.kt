package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.text.SearchText
import java.time.LocalDate

/** What is wanted of the images a question is about. */
enum class Intent { FIND, SUM, COUNT, WHEN, SUMMARY }

/**
 * A question taken apart. [about] is what is left to search for, [latest] asks for the last one only and [upcoming] for
 * what still lies ahead.
 */
data class Question(val intent: Intent, val about: String, val latest: Boolean, val upcoming: Boolean, val spending: Spending?)

/** Finds out what a question asks for, in the app's languages. It only looks at fixed phrases and never guesses. */
object QuestionReader {
    private enum class Sign { SUM, COUNT, WHEN, SUMMARY, LATEST, UPCOMING, NOTHING }

    // Spelled as SearchText.normalize leaves them.
    private val phrases: List<Pair<List<String>, Sign>> = listOf(
        Sign.SUM to "ne kadar,kac lira,kac tl,kac para,kac euro,kac dolar,toplam,toplami,toplamim,toplami ne kadar,harcama,harcamam,harcamalarim,harcadim,harcamisim,harcamisiz,odedim,tuttu," +
            "how much,total,spend,spent,spending,did i pay,wie viel,wieviel,gesamt,insgesamt,summe,ausgegeben,ausgaben,bezahlt," +
            "cuanto,cuanto dinero,he gastado,gaste,gastado,gastos,pague,combien ai je depense,ai je depense,depense,depenses,paye,quanto,gastei,gastos,paguei," +
            "berapa total,habis berapa,pengeluaran,total pengeluaran,saya habiskan",
        Sign.COUNT to "kac tane,kac adet,kac,how many,wie viele,cuantos,cuantas,combien de,combien d,combien,quantos,quantas,berapa banyak,berapa",
        Sign.WHEN to "ne zaman,hangi tarihte,hangi gun,tarihi ne,when,what date,wann,cuando,quand,quando,kapan,tanggal berapa",
        Sign.SUMMARY to "ozetle,ozet,ozeti,ozetler misin,summarize,summarise,summary,fasse zusammen,zusammenfassen,zusammenfassung,ubersicht," +
            "resume,resumen,resumir,resumeme,resumer,resuma,resumo,ringkas,ringkaskan,ringkasan",
        Sign.LATEST to "en son,en sonuncu,sonuncu,son,latest,last,newest,most recent,letzte,letzter,letztes,letzten,neueste,neuester," +
            "ultimo,ultima,mas reciente,dernier,derniere,plus recent,mais recente,terakhir,terbaru",
        Sign.UPCOMING to "yaklasan,yaklasiyor,bitmek uzere,bitecek,bitiyor,sona erecek,sona eriyor,gelecek,siradaki,upcoming,expire,expires,expiring,about to end,next," +
            "bald,ablaufen,lauft ab,laufen ab,nachste,nachster,anstehende,proximo,proxima,proximos,proximas,vence,vencen,caduca,a venir,prochain,prochaine,expire bientot,expirent," +
            "que vem,vencer,akan datang,berikutnya,segera berakhir",
        // Words that only make it a question about the archive.
        Sign.NOTHING to "arsivimde,arsivde,arsivim,archive,archiv,archivo,arquivo,arsip,in my archive,im archiv,en mi archivo,dans mon archive,no meu arquivo,di arsip," +
            "peki,acaba,ya,bunun,bunlarin,onun,onlarin,bunlar,onlar,bunlari,bu,o,and,so,it,its,that,them,those,these,they,were,und,es,sie,das,davon,et,ca,ceux,celles,cela,y,eso,esos,esas,e,isso,esses,essas,itu,lalu,semuanya," +
            "hangi,hangisi,hangisiydi,hangileri,misin,musun,lutfen,please,bitte,por favor,s il vous plait,tolong,ada,habe ich,hatte ich,gibt es,are there,there are,do i have,have i,hay,tengo,ai je,y a t il,il y a,tenho,existem",
    ).flatMap { (sign, words) -> words.split(',').map { it.split(' ') to sign } }.sortedByDescending { it.first.size }

    private val spendings: Map<String, Spending> = listOf(
        Spending.GROCERIES to "market,groceries,grocery,supermarket,lebensmittel,supermarkt,supermercado,courses,mercado,belanja",
        Spending.DINING to "yemek,restoran,kafe,restaurant,restaurants,dining,essen,comida,restaurante,restaurantes,repas,refeicoes,makan",
        Spending.TRANSPORT to "ulasim,yakit,benzin,taksi,transport,fuel,taxi,verkehr,transporte,gasolina,transportasi,bensin",
        Spending.HEALTH to "saglik,eczane,ilac,health,pharmacy,gesundheit,apotheke,salud,farmacia,sante,pharmacie,saude,farmacia,kesehatan,apotek",
        Spending.CLOTHING to "giyim,kiyafet,clothes,clothing,kleidung,ropa,vetements,roupas,pakaian",
        Spending.ELECTRONICS to "elektronik,electronics,electronica,electronique,eletronicos",
        Spending.TRAVEL to "seyahat,travel,reisen,viajes,voyages,viagens,perjalanan",
        Spending.EDUCATION to "egitim,education,bildung,educacion,educacao,pendidikan",
        Spending.LEISURE to "eglence,leisure,entertainment,freizeit,ocio,loisirs,lazer,hiburan",
    ).flatMap { (spending, words) -> words.split(',').map { it to spending } }.toMap()

    /** "markette" and "restoranda" as well. */
    private fun spendingOf(word: String): Spending? = spendings[word] ?: spendings.entries.firstOrNull { (name, _) ->
        name.length >= 4 && word.startsWith(name) && word.substring(name.length) in SearchText.TURKISH_ENDINGS
    }?.value

    fun read(text: String, today: LocalDate): Question {
        val tokens = SearchText.tokenize(text)
        val signs = mutableSetOf<Sign>()
        val rest = mutableListOf<String>()
        var index = 0
        while (index < tokens.size) {
            // "son 30 gün" is a time and not the last one.
            val time = PeriodReader.at(tokens, index, today)
            if (time != null) {
                rest += tokens.subList(index, index + time.size)
                index += time.size
                continue
            }
            val phrase = phrases.firstOrNull { (words, _) -> words.indices.all { tokens.getOrNull(index + it) == words[it] } }
            if (phrase == null) rest += tokens[index++] else {
                signs += phrase.second
                index += phrase.first.size
            }
        }
        val intent = when {
            Sign.SUMMARY in signs -> Intent.SUMMARY
            Sign.WHEN in signs -> Intent.WHEN
            Sign.SUM in signs -> Intent.SUM
            Sign.COUNT in signs -> Intent.COUNT
            else -> Intent.FIND
        }
        val spending = if (intent != Intent.SUM) null else rest.firstNotNullOfOrNull { spendingOf(it) }
        return Question(
            intent, rest.filter { spending == null || spendingOf(it) != spending }.joinToString(" "),
            latest = Sign.LATEST in signs, upcoming = Sign.UPCOMING in signs, spending = spending,
        )
    }
}
