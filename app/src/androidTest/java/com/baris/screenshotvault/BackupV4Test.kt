package com.baris.screenshotvault

import java.time.ZoneId
import java.time.Instant
import java.time.LocalDate
import org.json.JSONObject
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import android.content.Context
import android.net.Uri
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.PriceEntryEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.database.SmartAlbumEntity
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.data.backup.BackupError
import com.baris.screenshotvault.data.backup.BackupException
import com.baris.screenshotvault.data.backup.BackupState
import com.baris.screenshotvault.data.backup.ExportOptions
import com.baris.screenshotvault.data.backup.VaultChoice
import com.baris.screenshotvault.data.vault.UnlockResult
import com.baris.screenshotvault.data.vault.VaultState
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private const val PIN = "246810"
private const val OTHER_PIN = "135791"

/** Moves a whole archive from one device to another, with its own database and vault each. */
@RunWith(AndroidJUnit4::class)
class BackupV4Test {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val old = BackupBench(context, "backup-old.db")
    private val new = BackupBench(context, "backup-new.db")
    private val file = File(context.cacheDir, "backup-v4-test.svbackup")
    private val uri = Uri.fromFile(file)
    private val password = "correct horse"

    @After
    fun close() = runBlocking {
        old.close()
        new.close()
        file.delete()
        Unit
    }

    private suspend fun BackupBench.add(name: String): Long {
        repository.importImage(textImage(context, "$name.png", listOf("Image $name")))
        val id = ids().max()
        dao.claim(id)
        dao.saveText(id, "text of $name", "text of $name", 1)
        return id
    }

    private suspend fun BackupBench.idOf(name: String) = ids().first { dao.findById(it)!!.extractedText == "text of $name" }

    /** Three images, one of everything, and a vault with a text and an image. */
    private suspend fun fill() {
        val receipt = old.add("receipt")
        val ticket = old.add("ticket")
        val photo = old.add("photo")
        old.dao.addUserTag(receipt, "Vergi")
        old.dao.claimVisual(photo, 1)
        old.dao.setVisualLabels(photo, "12:0.9")
        old.dao.finishVisual(photo, 1, null, null)
        old.database.insightDao().saveDocument(
            DocumentEntity(receipt, 3, "RECEIPT", 1f, merchant = "Kitapçı", day = 20_000, totalMinor = 12_550, currency = "TRY", spending = "EDUCATION", isEdited = true),
        )
        val organizer = old.database.organizerDao()
        organizer.addAlbum(SmartAlbumEntity(name = "Fişler", rules = "document=RECEIPT", createdAt = 5))
        organizer.decideRelation(receipt, photo, "PRODUCT", isRemoved = false)
        organizer.decideRelation(ticket, photo, "TOPIC", isRemoved = true)
        val life = old.database.lifeDao()
        life.addProduct(ProductEntity(name = "Ekran", createdAt = 6))
        val product = life.addProduct(ProductEntity(name = "Kitap", screenshotId = receipt, day = 20_000, warrantyMonths = 24, createdAt = 7))
        life.addPrice(PriceEntryEntity(productId = product, day = 20_001, amountMinor = 9_900, currency = "TRY", screenshotId = photo))
        val trip = life.addTrip(TripEntity(name = "Kapadokya", startDay = 20_100, endDay = 20_103, isEdited = true))
        life.addFoundItem(trip, ticket)
        life.decideItem(trip, photo, isRemoved = true)
        old.database.reminderDao().add(
            ReminderEntity(title = "Garanti", dueAt = 4_000_000_000_000, repeatRule = "YEARLY", screenshotId = receipt, productId = product, createdAt = 8),
        )
        organizer.dismiss("album:EVENT")
        organizer.dismiss("similar:$receipt,$photo")
        organizer.dismiss("reminder:doc:$ticket:2027-01-02")
        organizer.dismiss("reminder:product:$product:2028-01-02")
        old.vault.create(PIN.toCharArray(), SecretKind.PIN)
        old.vault.add(VaultEntry(kind = SensitiveKind.IBAN, title = "Hesap", value = "TR33 0006", createdAt = 100))
        old.vault.takeIn(old.repository.observeById(ticket).first()!!)
        old.vault.close()
    }

    private suspend fun export() = old.manager().export(uri, ExportOptions(password.toCharArray(), old.vault.copyOut(PIN.toCharArray())))

    private suspend fun BackupBench.import(password: String? = this@BackupV4Test.password, choice: VaultChoice = VaultChoice.Ask) =
        manager().import(uri, password?.toCharArray(), choice)

    private suspend fun BackupBench.failure(password: String? = this@BackupV4Test.password, choice: VaultChoice = VaultChoice.Ask): BackupError? =
        (runCatching { import(password, choice) }.exceptionOrNull() as BackupException?)?.error

    private suspend fun BackupBench.assertUntouched() {
        assertTrue(ids().isEmpty())
        assertTrue(database.backupDao().products().isEmpty())
        assertTrue(database.vaultDao().all().isEmpty())
        assertNull(header.header)
        assertTrue(vaultFiles.list().orEmpty().isEmpty())
    }

    private suspend fun BackupBench.entries(pin: String): List<VaultEntry> {
        assertEquals(UnlockResult.Opened, vault.unlock(pin.toCharArray()))
        return vault.entries.first { it.isNotEmpty() }.sortedBy { it.createdAt }
    }

    @Test
    fun everythingArrivesOnAnotherDevice() = runBlocking {
        fill()
        assertEquals(BackupState.Exported(3, 0, 0, 2, encrypted = true), export())
        // Images that are here first make sure that no id is the same by chance.
        repeat(4) { new.add("before-$it") }
        assertEquals(BackupState.Imported(3, 0, 0, 0, others = 5, vault = 2), new.import())

        val receipt = new.idOf("receipt")
        val ticket = new.idOf("ticket")
        val photo = new.idOf("photo")
        assertEquals(listOf("Vergi"), new.dao.tagsOf(receipt).map { it.customName })
        val document = new.database.insightDao().observeDocument(receipt).first()!!
        assertEquals(listOf("Kitapçı", 12_550L, "EDUCATION", true), listOf(document.merchant, document.totalMinor, document.spending, document.isEdited))
        val visual = new.database.insightDao().observeVisual(photo).first()!!
        assertEquals(listOf("DONE", "12:0.9"), listOf(visual.state, visual.labels))
        assertNull(new.database.insightDao().observeVisual(ticket).first())
        assertEquals(listOf("Fişler"), new.database.backupDao().albums().map { it.name })
        assertEquals(listOf(receipt), new.database.organizerDao().observeRelated(photo).first().map { it.id })
        assertTrue(new.database.backupDao().decidedRelations().single { it.isRemoved }.let { setOf(it.firstId, it.secondId) == setOf(ticket, photo) })

        val products = new.database.backupDao().products()
        val book = products.single { it.name == "Kitap" }
        assertEquals(receipt, book.screenshotId)
        assertEquals(24, book.warrantyMonths)
        val price = new.database.backupDao().prices().single()
        assertEquals(listOf(book.id, 9_900L, photo), listOf(price.productId, price.amountMinor, price.screenshotId))
        val trip = new.database.backupDao().trips().single()
        assertTrue(trip.name == "Kapadokya" && trip.isEdited)
        assertEquals(
            setOf(Triple(ticket, TagSource.AUTO, false), Triple(photo, TagSource.USER, true)),
            new.database.backupDao().tripItems().map { Triple(it.screenshotId, it.source, it.isRemoved) }.toSet(),
        )
        val reminder = new.database.backupDao().reminders().single()
        assertEquals(listOf(receipt, book.id, "YEARLY"), listOf(reminder.screenshotId, reminder.productId, reminder.repeatRule))
        assertEquals(4_000_000_000_000, new.alarm)
        assertEquals(
            setOf(
                "album:EVENT", "similar:" + listOf(receipt, photo).sorted().joinToString(","), "reminder:doc:$ticket:2027-01-02",
                "reminder:product:${book.id}:2028-01-02",
            ),
            new.database.backupDao().dismissals().toSet(),
        )

        assertEquals(VaultState.LOCKED, new.vault.state.value)
        assertTrue(new.vault.unlock(OTHER_PIN.toCharArray()) is UnlockResult.Refused)
        val entries = new.entries(PIN)
        assertEquals("TR33 0006", entries.first().value)
        val original = File(Uri.parse(old.dao.findById(old.idOf("ticket"))!!.uri).path!!).readBytes()
        assertArrayEquals(original, new.vault.open(entries.last().image!!).use { it.readBytes() })
    }

    @Test
    fun aSecondRestoreAddsNothing() = runBlocking {
        fill()
        export()
        new.import()
        assertEquals(BackupState.Imported(0, 3, 0), new.import())
        assertEquals(2, new.database.backupDao().products().size)
        assertEquals(1, new.database.backupDao().prices().size)
        assertEquals(2, new.database.vaultDao().all().size)
        // The same goes for the device it was made on.
        assertEquals(BackupState.Imported(0, 3, 0), old.import())
    }

    @Test
    fun whatWasDecidedHereStays() = runBlocking {
        fill()
        export()
        val receipt = new.add("receipt")
        val ticket = new.add("ticket")
        val photo = new.add("photo")
        new.database.insightDao().saveDocument(DocumentEntity(receipt, 3, "INVOICE", 1f, merchant = "Benim", isEdited = true))
        new.database.organizerDao().decideRelation(receipt, photo, "PRODUCT", isRemoved = true)
        val trip = new.database.lifeDao().addTrip(TripEntity(name = "Benim gezim", startDay = 1, endDay = 2, isEdited = true))
        new.database.lifeDao().decideItem(trip, ticket, isRemoved = false)
        assertEquals(BackupState.Imported(0, 3, 0, 0, others = 4, vault = 2), new.import())
        assertEquals("Benim", new.database.insightDao().observeDocument(receipt).first()!!.merchant)
        assertTrue(new.database.organizerDao().observeRelated(photo).first().isEmpty())
        assertEquals("Benim gezim", new.database.backupDao().trips().single().name)
        // The photo was in neither trip here, so what the backup says about it is new.
        assertTrue(new.database.backupDao().tripItems().single { it.screenshotId == photo }.isRemoved)
    }

    @Test
    fun theContentsCannotBeReadWithoutThePassword() = runBlocking {
        fill()
        export()
        val bytes = String(file.readBytes(), Charsets.ISO_8859_1)
        listOf("PK\u0003\u0004", "manifest.json", "images/0", "Kitapçı").forEach { assertFalse(it, it in bytes) }
        assertEquals(BackupError.PASSWORD, new.failure(password = null))
        assertEquals(BackupError.PASSWORD, new.failure(password = "correct horsf"))
        new.assertUntouched()
    }

    @Test
    fun aDamagedFileChangesNothing() = runBlocking {
        fill()
        export()
        val bytes = file.readBytes()
        val damaged = listOf(
            bytes.copyOf(bytes.size - 1), bytes.copyOf(bytes.size / 2), bytes.copyOf(40), bytes + 0,
            bytes.copyOf().also { it[bytes.size / 2] = (it[bytes.size / 2] + 1).toByte() },
        )
        damaged.forEach {
            file.writeBytes(it)
            assertEquals(BackupError.INVALID, new.failure())
        }
        new.assertUntouched()
        file.writeBytes(bytes)
        assertEquals(3, new.import().restored)
    }

    /** The very last write fails, when images, products and the vault's files are in place already. */
    @Test
    fun aFailureAtTheEndTakesEverythingBack() = runBlocking {
        fill()
        export()
        // Room only creates the file once it is asked for something.
        assertTrue(new.ids().isEmpty())
        BundledSQLiteDriver().open(context.getDatabasePath("backup-new.db").path).use {
            it.execSQL("CREATE TRIGGER stop BEFORE INSERT ON vault_item WHEN (SELECT COUNT(*) FROM vault_item) >= 1 BEGIN SELECT RAISE(ABORT, 'stop'); END")
        }
        assertEquals(BackupError.UNKNOWN, new.failure())
        new.assertUntouched()
        assertEquals(VaultState.NOT_SET, new.vault.state.value)
    }

    @Test
    fun anotherVaultIsJoinedOnlyWithBothSecrets() = runBlocking {
        fill()
        export()
        new.vault.create(OTHER_PIN.toCharArray(), SecretKind.PIN)
        new.vault.add(VaultEntry(kind = SensitiveKind.CARD, title = "Kart", value = "4111", createdAt = 50))
        new.vault.close()
        assertEquals(BackupError.VAULT, new.failure())
        assertEquals(BackupError.VAULT, new.failure(choice = VaultChoice.Join(PIN.toCharArray(), PIN.toCharArray())))
        assertEquals(BackupError.VAULT, new.failure(choice = VaultChoice.Join(OTHER_PIN.toCharArray(), OTHER_PIN.toCharArray())))
        assertTrue(new.ids().isEmpty())

        assertEquals(0, new.import(choice = VaultChoice.Skip).vault)
        assertEquals(1, new.database.vaultDao().all().size)

        val join = VaultChoice.Join(PIN.toCharArray(), OTHER_PIN.toCharArray())
        assertEquals(2, new.import(choice = join).vault)
        assertEquals(0, new.import(choice = join).vault)
        val entries = new.entries(OTHER_PIN)
        assertEquals(listOf("Kart", "Hesap"), entries.take(2).map { it.title })
        assertTrue(new.vault.open(entries.last().image!!).use { it.readBytes() }.isNotEmpty())
    }

    @Test
    fun aRefusedSecretGivesNoCopyOfTheVault() = runBlocking {
        fill()
        repeat(5) { assertNull(old.vault.copyOut(OTHER_PIN.toCharArray())) }
        // Now even the right one has to wait, as when opening the vault.
        assertNull(old.vault.copyOut(PIN.toCharArray()))
    }

    @Test
    fun anOpenBackupNeverHoldsTheVault() = runBlocking {
        fill()
        assertTrue(runCatching { ExportOptions(null, old.vault.copyOut(PIN.toCharArray())) }.isFailure)
        assertEquals(BackupState.Exported(3, 0), old.manager().export(uri))
        ZipFile(file).use { zip ->
            assertTrue(zip.entries().asSequence().none { it.name.startsWith("vault/") })
            assertFalse("\"vault\"" in zip.getInputStream(zip.getEntry("manifest.json")).readBytes().decodeToString())
        }
        assertEquals(BackupState.Imported(3, 0, 0, 0, others = 5), new.import(password = null))
        assertNull(new.header.header)
    }

    @Test
    fun anInterruptedRestoreIsReportedAndClearedUp() = runBlocking {
        val marks = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
        val left = File(context.cacheDir, "backup-work/backup.zip").apply { parentFile!!.mkdirs(); writeText("left behind") }
        marks.edit().putString("running", "IMPORT").commit()
        val manager = new.manager()
        assertEquals(BackupState.Interrupted(restoring = true), withTimeout(5_000) { manager.state.first { it != BackupState.Idle } })
        assertFalse(left.exists())
        assertNull(marks.getString("running", null))
        manager.dismiss()
        assertEquals(BackupState.Idle, manager.state.value)
        assertEquals(BackupState.Idle, new.manager().also { delay(200) }.state.value)
    }

    @Test
    fun theQuestionsOfAnImportCanBeAnswered() = runBlocking {
        fill()
        export()
        new.vault.create(OTHER_PIN.toCharArray(), SecretKind.PIN)
        val manager = new.manager()
        suspend fun answer() = withTimeout(60_000) { manager.state.first { it !is BackupState.Working && it != BackupState.Idle } }
        manager.startImport(uri)
        assertEquals(BackupState.NeedsPassword(wrong = false), answer())
        manager.answer("not this one".toCharArray())
        assertEquals(BackupState.NeedsPassword(wrong = true), answer())
        manager.answer(password.toCharArray())
        assertEquals(BackupState.OtherVault(SecretKind.PIN, SecretKind.PIN, wrong = false), answer())
        manager.answer(VaultChoice.Join(PIN.toCharArray(), PIN.toCharArray()))
        assertEquals(BackupState.OtherVault(SecretKind.PIN, SecretKind.PIN, wrong = true), answer())
        manager.answer(VaultChoice.Skip)
        assertEquals(BackupState.Imported(3, 0, 0, 0, others = 5), answer())
    }

    @Test
    fun aTagOfTheUsersOnNoImageComesAlong() = runBlocking {
        val id = old.add("receipt")
        old.repository.addTag(id, "Boş")
        old.dao.setTagState(id, old.dao.imageTags(id).single().tagId, true)
        old.repository.delete(id)
        old.manager().export(uri)
        new.import(password = null)
        assertEquals(listOf("Boş" to TagKind.TOPIC), new.database.backupDao().ownTags().map { it.name to it.kind })
    }

    /** Writes the open backup again with another manifest, as anyone could. */
    private fun forge(change: (JSONObject) -> Unit) {
        val entries = ZipFile(file).use { zip -> zip.entries().asSequence().map { it.name to zip.getInputStream(it).readBytes() }.toList() }
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(if (name != "manifest.json") bytes else JSONObject(bytes.decodeToString()).also(change).toString().toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test
    fun daysNoCalendarHasAreNotTakenFromAFile() = runBlocking {
        fill()
        old.manager().export(uri)
        forge { manifest ->
            val extras = manifest.getJSONObject("extras")
            extras.getJSONArray("products").getJSONObject(0).put("day", Long.MAX_VALUE).put("warranty", Int.MAX_VALUE)
            extras.getJSONArray("trips").getJSONObject(0).put("end", Long.MAX_VALUE)
            extras.getJSONArray("reminders").getJSONObject(0).put("due", Long.MAX_VALUE)
        }
        assertEquals(3, new.import(password = null).restored)
        val product = new.database.backupDao().products().first()
        assertNull(product.day)
        assertNull(product.warrantyMonths)
        new.database.backupDao().trips().forEach { LocalDate.ofEpochDay(it.endDay) }
        new.database.backupDao().reminders().forEach { assertTrue(Instant.ofEpochMilli(it.dueAt).atZone(ZoneId.systemDefault()).year < 2201) }
    }

    @Test
    fun aVaultInAnOpenFileIsRefused() = runBlocking {
        fill()
        old.manager().export(uri)
        forge { it.put("vault", JSONObject()) }
        assertEquals(BackupError.INVALID, new.failure(password = null))
        new.assertUntouched()
    }
}
