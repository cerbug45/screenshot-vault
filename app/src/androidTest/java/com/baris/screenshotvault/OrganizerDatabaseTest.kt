package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.RelationEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.insight.InsightRunner
import com.baris.screenshotvault.data.insight.InsightStamps
import com.baris.screenshotvault.data.insight.RelationRunner
import com.baris.screenshotvault.domain.model.TagSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrganizerDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .addCallback(BuiltInCategories)
        .build()
    private val dao = database.screenshotDao()
    private val organizer = database.organizerDao()

    @After
    fun close() = database.close()

    private suspend fun add(name: String, text: String = "metin"): Long {
        val id = dao.insert(imageRow(name))
        assertTrue(dao.saveText(id, text, SearchText.indexBody(text), 1))
        return id
    }

    @Test
    fun renamingATagToAnotherOnesNameJoinsThem() = runBlocking {
        val (a, b, c) = listOf(add("a"), add("b"), add("c"))
        dao.addUserTag(a, "Bütçe")
        dao.addUserTag(b, "Bütçe")
        dao.addUserTag(b, "Para")
        dao.addUserTag(c, "Para")
        dao.addUserTag(a, "Para")
        val tags = organizer.ownTags().associate { it.customName to it.id }
        dao.setTagState(a, tags.getValue("Para"), isRemoved = true)

        organizer.renameTag(tags.getValue("Bütçe"), "para")
        assertEquals(listOf("para" to 3), organizer.observeTags().first().map { it.customName to it.images })
        assertEquals(setOf(a, b, c), organizer.observeTagged(tags.getValue("Para")).first().toSet())

        organizer.renameTag(tags.getValue("Para"), "Harcama")
        assertEquals(listOf("Harcama"), organizer.ownTags().map { it.customName })
        organizer.deleteTag(tags.getValue("Para"))
        assertTrue(organizer.observeTags().first().isEmpty())
        assertEquals(3, dao.allUris().size)
    }

    @Test
    fun whatTheUserDecidedAboutRelationsStays() = runBlocking {
        val (a, b, c) = listOf(add("a"), add("b"), add("c"))
        organizer.replaceFoundRelations(listOf(RelationEntity(a, b, "TOPIC", 0.5f, TagSource.AUTO), RelationEntity(a, 99, "TOPIC", 0.5f, TagSource.AUTO)))
        assertEquals(listOf(b), organizer.observeRelated(a).first().map { it.id })
        assertEquals(listOf(a), organizer.observeRelated(b).first().map { it.id })

        organizer.decideRelation(a, b, "TOPIC", isRemoved = true)
        organizer.decideRelation(b, c, "PRODUCT", isRemoved = false)
        organizer.replaceFoundRelations(listOf(RelationEntity(a, b, "TOPIC", 0.5f, TagSource.AUTO)))
        assertTrue(organizer.observeRelated(a).first().isEmpty())
        assertEquals("PRODUCT", organizer.observeRelated(c).first().single().kind)
    }

    @Test
    fun imagesAreRelatedByWhatTheySay() = runBlocking {
        val invoice = add("fatura", "FATURA\nElektro Dünya A.Ş.\nFatura No: ED2026-4471\nTarih 02.11.2026\nKablosuz kulaklık X200 1.899,00 TL\nToplam 1.899,00 TL")
        val payment = add("dekont", "Dekont\nHavale\nİşlem tutarı 1.899,00 TL\nTarih 03.11.2026\nGönderen Deniz")
        val other = add("sohbet", "Merhaba nasılsın")
        InsightRunner(database.insightDao()).readAll()
        RelationRunner(organizer, InsightStamps(context)).relateAll()
        assertEquals(listOf(payment to "DOCUMENT"), organizer.observeRelated(invoice).first().map { it.id to it.kind })
        assertTrue(organizer.observeRelated(other).first().isEmpty())
        dao.deleteWithIndex(payment)
        assertTrue(organizer.observeRelated(invoice).first().isEmpty())
    }
}
