package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory

/** What an app is for. Without a [subcategory] its screens can be of any kind within the category. */
data class AppHint(val category: CatalogCategory, val subcategory: Subcategory? = null) {
    constructor(subcategory: Subcategory) : this(subcategory.category, subcategory)
}

/**
 * Many phones write the app into the name of a screenshot: "Screenshot_20261203_101112_Instagram.jpg" or
 * "Screenshot_2026-12-03-10-11-12-123_com.whatsapp.jpg". Only names that belong to one thing are listed: a browser or a
 * gallery says nothing about what is in the picture.
 */
object AppHints {
    private val names: Map<String, AppHint> = buildMap {
        fun put(hint: AppHint, list: String) = list.split(',').forEach { put(it, hint) }
        put(AppHint(CatalogCategory.SOCIAL), "instagram,facebook,katana,twitter,xcorp,threads,barcelona,reddit,pinterest,snapchat,tumblr,bluesky,mastodon")
        put(AppHint(Subcategory.SOCIAL_CHAT), "whatsapp,telegram,messenger,orca,signal,securesms,viber,discord,bip,line,wechat,kakaotalk,messages,mesajlar")
        put(AppHint(Subcategory.SOCIAL_VIDEO), "youtube,tiktok,musically,twitch")
        put(AppHint(CatalogCategory.SHOPPING), "trendyol,hepsiburada,amazon,n11,ciceksepeti,aliexpress,temu,shein,zalando,shopee,tokopedia,lazada,ebay,etsy,dolap,letgo,sahibinden")
        put(AppHint(Subcategory.FOOD_DELIVERY_ORDER), "yemeksepeti,ubereats,doordash,ifood,gofood,lieferando,deliveroo")
        put(AppHint(Subcategory.TRAVEL_MAP_LOCATION), "maps,haritalar,waze,yandexmaps")
        put(AppHint(CatalogCategory.TRAVEL), "booking,airbnb,skyscanner,obilet,enuygun,turkishairlines,flypgs,pegasus,trivago,agoda,traveloka,tripadvisor")
        put(AppHint(Subcategory.ENTERTAINMENT_MUSIC), "spotify,shazam,deezer,fizy,soundcloud")
        put(AppHint(Subcategory.ENTERTAINMENT_MOVIE_SERIES), "netflix,disneyplus,primevideo,blutv,exxen,hbomax,mubi")
        put(AppHint(CatalogCategory.FINANCE), "akbank,garanti,garantibbva,yapikredi,isbank,iscep,ziraat,halkbank,vakifbank,qnb,enpara,papara,paypal,revolut,binance,btcturk,midas,n26,nubank")
        put(AppHint(CatalogCategory.TECHNOLOGY), "github,settings,ayarlar,termux,vending,playstore")
        put(AppHint(CatalogCategory.HEALTH), "enabiz,mhrs,fitbit,strava,shealth,samsunghealth,garmin")
        put(AppHint(CatalogCategory.WORK_EDUCATION), "linkedin,teams,zoom,classroom,slack")
    }

    /** Words in package names and file names that say nothing. */
    private val noise = setOf("com", "android", "google", "apps", "app", "mobile", "screenshot", "screenshots", "jpg", "jpeg", "png", "webp", "tr", "org", "net",
        "ekran", "goruntusu", "resmi", "alintisi", "bildschirmfoto", "captura", "de", "pantalla", "capture", "d", "ecran", "tela", "ecra", "tangkapan", "layar", "cuplikan")

    /** Null unless the name is that of a screenshot and names an app that is known. */
    fun of(fileName: String): AppHint? {
        val tokens = words(fileName) ?: return null
        // The app stands at the end, after the date.
        return tokens.asReversed().firstNotNullOfOrNull { names[it] } ?: names[tokens.joinToString("")]
    }

    /** The app a screenshot's name gives, known or not. */
    internal fun nameOf(fileName: String): String? = words(fileName)?.takeIf { it.isNotEmpty() }?.joinToString(" ")

    /** What is left of the name of a screenshot without the date and the word for it. */
    private fun words(fileName: String): List<String>? {
        if (!FormatDetector.isScreenshotName(fileName)) return null
        return SearchText.tokenize(fileName).filter { word -> word !in noise && word.none(Char::isDigit) }
    }
}
