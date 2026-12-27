package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.text.SearchText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The real FTS5 table, tokenizer and ranking. */
@RunWith(AndroidJUnit4::class)
class FtsSearchTest {
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(
        InstrumentationRegistry.getInstrumentation().targetContext,
    ).setDriver(BundledSQLiteDriver()).build()
    private val dao = database.screenshotDao()

    @After
    fun close() = database.close()

    private var next = 0

    private suspend fun add(text: String): Long {
        val id = dao.insert(
            ScreenshotEntity(
                uri = "content://test/${next++}", sourceId = null, displayName = "a.png", mimeType = "image/png",
                fileSize = 1, width = 1, height = 1, dateAdded = next.toLong(), dateModified = 0, indexedAt = null,
                extractedText = "", categoryId = null, categoryIsManual = false, isFavorite = false,
                ocrStatus = "PENDING", ocrError = null, contentHash = null,
            ),
        )
        dao.saveText(id, text, SearchText.indexBody(text), 1)
        return id
    }

    private suspend fun search(query: String, limit: Int = 100): List<Long> =
        SearchText.matchQuery(query)?.let { match -> dao.search(match, limit).first().map { it.id } }.orEmpty()

    private fun assertFinds(id: Long, vararg queries: String) = runBlocking {
        queries.forEach { assertEquals("query: $it", listOf(id), search(it)) }
    }

    private fun assertMisses(vararg queries: String) = runBlocking {
        queries.forEach { assertEquals("query: $it", emptyList<Long>(), search(it)) }
    }

    @Test
    fun wordsPhrasesAndPrefixes(): Unit = runBlocking {
        val id = add("Your order number is 48213\nTotal amount: 99.90 EUR")
        add("Weather forecast for the week")
        assertFinds(id, "order", "ORDER", "amount order", "\"order number\"", "\"is 48213 total\"", "ord", "482", "99.90")
        assertMisses("\"number order\"", "rder", "order banana")
    }

    @Test
    fun turkish(): Unit = runBlocking {
        val id = add("İSTANBUL Büyükşehir IŞIKLARI çağrı öğün")
        assertFinds(id, "istanbul", "İstanbul", "ISTANBUL", "ıstanbul", "ışık", "IŞIK", "isik", "büyükşehir", "buyuksehir", "çağrı", "öğün")
    }

    @Test
    fun otherFormsOfATurkishWord(): Unit = runBlocking {
        val id = add("Elektrik faturası, kitabı iade")
        listOf("faturalar", "faturaları", "kitap", "kitaplar", "elektrik faturalar").forEach { query ->
            val match = SearchText.matchQuery(query, turkish = true)!!
            assertEquals("query: $query", listOf(id), dao.search(match, 10).first().map { it.id })
        }
    }

    @Test
    fun otherLatinLanguages(): Unit = runBlocking {
        val id = add("Die Straße ist schön. L'été à la plage. Mañana, coração, perché")
        assertFinds(id, "strasse", "Straße", "schön", "été", "ete", "manana", "coração", "perche")
    }

    @Test
    fun cyrillic(): Unit = runBlocking {
        val id = add("Счёт за МОСКВА йогурт")
        assertFinds(id, "счет", "Счёт", "москва", "моск", "йогурт")
        assertMisses("иогурт")
    }

    @Test
    fun arabic(): Unit = runBlocking {
        val id = add("مَرْحَبًا بِكُمْ في القاهرة أحمد")
        assertFinds(id, "مرحبا", "القاهرة", "احمد", "\"في القاهرة\"", "الق")
    }

    @Test
    fun chinese(): Unit = runBlocking {
        val id = add("今天北京天气很好\n請確認訂單")
        assertFinds(id, "北京", "天气", "京", "北京天气", "訂單", "很好請確認")
        assertMisses("京北", "上海")
    }

    @Test
    fun japanese(): Unit = runBlocking {
        val id = add("東京でコーヒーを飲みました")
        assertFinds(id, "東京", "コーヒー", "飲み", "ました")
        assertMisses("大阪", "ヒーコ")
    }

    @Test
    fun korean(): Unit = runBlocking {
        val id = add("서울에서 만나요 날씨")
        assertFinds(id, "서울", "만나요", "날씨")
    }

    @Test
    fun hindi(): Unit = runBlocking {
        val id = add("नमस्ते दुनिया, आज का मौसम")
        assertFinds(id, "नमस्ते", "दुनिया", "मौस", "\"आज का\"")
        // Vowel signs are part of the word, not separators.
        assertMisses("दन", "नय")
    }

    @Test
    fun strongerMatchesComeFirst(): Unit = runBlocking {
        val once = add("invoice " + "filler words ".repeat(40))
        val often = add("invoice invoice invoice")
        assertEquals(listOf(often, once), search("invoice"))
    }

    @Test
    fun unusualInputNeverCrashes(): Unit = runBlocking {
        add("abc")
        listOf(
            "", " ", "\"", "'", "*", "(", ")", "a\"b", "NEAR(a b)", "AND", "OR NOT", "body:abc", "^abc", "-abc",
            "a+b", "%_", "\\", ";DROP TABLE screenshot;--", "🙂", "\u0000", "x".repeat(5000), "a ".repeat(500),
        ).forEach { search(it) }
        assertEquals(1, search("abc").size)
    }

    @Test
    fun updatingTextReplacesTheIndexEntry(): Unit = runBlocking {
        val id = add("first version")
        dao.saveText(id, "second draft", SearchText.indexBody("second draft"), 2)
        assertMisses("first", "version")
        assertFinds(id, "second")
    }

    @Test
    fun deletingRemovesTheIndexEntry(): Unit = runBlocking {
        val id = add("temporary")
        dao.deleteWithIndex(id)
        assertMisses("temporary")
        // Would fail on a leftover index entry with the same id.
        dao.insertIndex(id, "reused")
    }

    @Test
    fun unfinishedScreenshotsAreNeverResults(): Unit = runBlocking {
        val done = add("stale text")
        // Index entries whose screenshot is not COMPLETED must be ignored.
        listOf("PENDING", "PROCESSING", "FAILED").forEach { status ->
            val other = dao.insert(dao.findById(done)!!.copy(id = 0, uri = "content://test/$status", ocrStatus = status))
            dao.insertIndex(other, "stale text")
        }
        assertFinds(done, "stale")
    }

    @Test
    fun resultsArePaged(): Unit = runBlocking {
        repeat(70) { add("receipt $it") }
        assertEquals(60, search("receipt", 60).size)
        assertEquals(70, search("receipt", 120).size)
    }
}
