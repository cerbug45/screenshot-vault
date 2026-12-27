package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.Link
import com.baris.screenshotvault.core.database.PriceEntryEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.database.RelationEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.insight.Trips
import com.baris.screenshotvault.domain.model.TagSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LifeDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .addCallback(BuiltInCategories)
        .build()
    private val dao = database.lifeDao()

    @After
    fun close() = database.close()

    private suspend fun document(name: String, type: String, day: Long, place: String? = null): Long {
        val id = database.screenshotDao().insert(imageRow(name))
        database.insightDao().saveDocument(DocumentEntity(id, 1, type, 1f, day = day, totalMinor = 100, currency = "TRY", place = place))
        return id
    }

    private suspend fun plan() {
        val documents = dao.observeDocuments(Trips.types.map { it.name }).first()
        Trips.plan(documents, dao.trips(), dao.tripItems(), "Seyahat").let { dao.saveTrips(it.changed, it.obsolete) }
    }

    @Test
    fun tripsFollowTheirDocumentsAndTheUser() = runBlocking {
        val out = document("a", "FLIGHT", 100, "IST → AYT")
        val back = document("b", "FLIGHT", 107, "AYT → IST")
        val stay = document("c", "HOTEL", 100)
        database.insightDao().saveDocument(DocumentEntity(stay, 1, "HOTEL", 1f, day = 100, endDay = 106))
        plan()
        val trip = dao.trips().single()
        assertEquals("Antalya", trip.name)
        assertEquals(setOf(out, back, stay), dao.observeTripItems().first().map { it.screenshotId }.toSet())

        dao.decideItem(trip.id, stay, isRemoved = true)
        dao.changeTrip(trip.id, "Tatil", 99, 108, isEdited = true)
        plan()
        assertEquals("Tatil", dao.trips().single().name)
        assertEquals(setOf(out, back), dao.observeTripItems().first().map { it.screenshotId }.toSet())

        // Without its documents an edited trip stays; an automatic one goes.
        val other = document("d", "FLIGHT", 300, "IST → ESB")
        plan()
        assertEquals(2, dao.trips().size)
        database.screenshotDao().deleteWithIndex(other)
        plan()
        assertEquals(listOf("Tatil"), dao.trips().map { it.name })
    }

    @Test
    fun productsKeepTheirPricesAndLoseTheirImageGently() = runBlocking {
        val receipt = document("r", "RECEIPT", 10)
        val id = dao.addProduct(ProductEntity(name = "Kulaklık", screenshotId = receipt, createdAt = 1))
        dao.addPrice(PriceEntryEntity(productId = id, day = 20, amountMinor = 900, currency = "TRY"))
        dao.addPrice(PriceEntryEntity(productId = id, day = 10, amountMinor = 1000, currency = "TRY", screenshotId = receipt))
        assertEquals(listOf(1000L, 900L), dao.observePrices(id).first().map { it.amountMinor })
        assertEquals(listOf(900L), dao.observeLatestPrices().first().map { it.amountMinor })

        database.screenshotDao().deleteWithIndex(receipt)
        assertNull(dao.observeProduct(id).first()!!.screenshotId)
        assertEquals(2, dao.observePrices(id).first().size)
        dao.deleteProduct(id)
        assertTrue(dao.observePrices(id).first().isEmpty())
    }

    @Test
    fun aBillKnowsItsPayment() = runBlocking {
        val bill = document("i", "INVOICE", 10)
        val payment = document("p", "PAYMENT", 12)
        val other = document("o", "INVOICE", 12)
        database.organizerDao().replaceFoundRelations(
            listOf(RelationEntity(bill, payment, "DOCUMENT", 0.9f, TagSource.AUTO), RelationEntity(bill, other, "DOCUMENT", 0.9f, TagSource.AUTO)),
        )
        assertEquals(listOf(Link(bill, payment)), dao.observePayments().first())
    }
}
