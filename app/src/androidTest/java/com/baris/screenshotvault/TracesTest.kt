package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.Traces
import com.baris.screenshotvault.core.database.VaultDatabase
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Looks into the files of a database for a text that was deleted. */
@RunWith(AndroidJUnit4::class)
class TracesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "traces-test.db"

    /** As in DatabaseModule. */
    private val driver = object : SQLiteDriver by BundledSQLiteDriver() {
        private val real = BundledSQLiteDriver()
        override fun open(fileName: String): SQLiteConnection = real.open(fileName).also { it.execSQL("PRAGMA secure_delete = ON") }
    }
    private val database = Room.databaseBuilder<VaultDatabase>(context, name).setDriver(driver).build()

    @After
    fun clean() {
        database.close()
        context.deleteDatabase(name)
    }

    private fun filesSay(word: String): Boolean = listOf("", "-wal", "-journal").map { File(context.getDatabasePath(name).path + it) }
        .filter { it.exists() }.any { word in it.readBytes().toString(Charsets.ISO_8859_1) }

    @Test
    fun aDeletedTextIsGoneFromTheFiles() = runBlocking {
        val dao = database.screenshotDao()
        val ids = (1..40).map { number ->
            dao.insert(imageRow("image$number.png")).also { dao.saveText(it, "Zahlwort$number bleibt", "zahlwort$number bleibt", 1) }
        }
        val secret = dao.insert(imageRow("secret.png"))
        dao.saveText(secret, "Geheimnummer quizzical", "geheimnummer quizzical", 1)
        assertTrue("the test has to find what is there", filesSay("quizzical"))

        dao.deleteWithIndex(secret)
        Traces(database, CoroutineScope(Dispatchers.IO)).wipe()

        assertFalse(filesSay("quizzical"))
        assertFalse(filesSay("geheimnummer"))
        assertTrue(ids.all { dao.findById(it) != null })
    }
}
