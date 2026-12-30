package com.baris.screenshotvault

import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.ocr.ScriptPlan
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.ocr.MlKitOcrEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Real ML Kit on rendered text. CI runs these with Wi-Fi and mobile data off. */
@RunWith(AndroidJUnit4::class)
class OcrEngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Without a choice of the user, on a device in English: every other script has to turn up by itself. */
    private val settings = FixedAnalysis()
    private val engine = engine(settings)

    private fun engine(settings: FixedAnalysis) = MlKitOcrEngine(AndroidImageStore(context), ScriptPlan(settings, { listOf("en-US") }, NothingPostponed))

    private fun read(uri: String, label: String): String = runBlocking {
        val start = System.currentTimeMillis()
        engine.recognize(uri).also {
            // CI prints these lines, so recognition quality can be judged, not just pass or fail.
            Log.i("OCRREPORT", "$label (${System.currentTimeMillis() - start} ms): ${it.replace("\n", " | ")}")
        }
    }

    /** Every [expected] string must be findable the way the app searches: in the normalised token stream. */
    private fun assertReads(label: String, lines: List<String>, vararg expected: String) {
        val text = read(textImage(context, "$label.png", lines), label)
        val body = " ${SearchText.indexBody(text)} "
        expected.forEach {
            assertTrue("$label: '$it' not found in: $text", body.contains(SearchText.indexBody(it)))
        }
    }

    /** Models that look at a picture side by side must not change what is read, also with several pictures open. */
    @Test
    fun readingSeveralAtOnceGivesTheSameTexts() = runBlocking {
        val images = listOf(
            listOf("Order number 48213", "Teşekkür ederiz"), listOf("今天北京天气很好"),
        ).mapIndexed { index, lines -> textImage(context, "several-$index.png", lines) }
        val alone = images.map { engine.recognize(it) }
        assertEquals(alone, images.map { async(Dispatchers.Default) { engine.recognize(it) } }.awaitAll())
        engine.release()
        // The recognizers come back by themselves.
        assertEquals(alone[0], engine.recognize(images[0]))
    }

    @Test
    fun onlyTheChosenScriptsAreLookedFor() = runBlocking {
        val latin = engine(FixedAnalysis(setOf(OcrScript.LATIN)))
        assertTrue("48213" in latin.recognize(textImage(context, "latin-only.png", listOf("Order number 48213"))))
        assertTrue(latin.recognize(textImage(context, "latin-only-ko.png", listOf("서울 날씨 정보"))).none { it in '가'..'힣' })
        latin.release()
    }

    @Test
    fun aScriptThatTurnsUpIsRemembered() = runBlocking {
        engine.recognize(textImage(context, "seen-latin.png", listOf("Order number 48213")))
        assertEquals(emptySet<OcrScript>(), settings.seenScripts)
        assertTrue("서울" in engine.recognize(textImage(context, "seen-ko.png", listOf("서울 날씨 정보", "감사합니다"))))
        assertEquals(setOf(OcrScript.KOREAN), settings.seenScripts)
    }

    /** Each script that is noted for no reason makes every later image slower. */
    @Test
    fun iconsAreNotTakenForAScript() = runBlocking {
        val text = engine.recognize(iconImage(context, "icons.png", listOf("Settings", "Order number 48213", "Home")))
        assertTrue(text, "48213" in text)
        assertEquals(emptySet<OcrScript>(), settings.seenScripts)
    }

    /** Printed for the report: how sure the Latin model is of its own letters and of others, which [ScriptPlan] goes by. */
    @Test
    fun howSureTheLatinModelIs() {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        listOf(
            listOf("Order number 48213", "Teşekkür ederiz"), listOf("今天北京天气很好", "请确认订单"), listOf("東京でコーヒーを飲みました"),
            listOf("서울 날씨 정보", "감사합니다"), listOf("नमस्ते दुनिया", "आज का मौसम"), listOf("Meeting tomorrow", "北京天气", "서울 날씨"),
            listOf("Привет мир", "Ваш заказ готов"),
        ).forEachIndexed { index, lines ->
            val bitmap = BitmapFactory.decodeFile(Uri.parse(textImage(context, "sure-$index.png", lines)).path)
            val read = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0))).textBlocks.flatMap { it.lines }
            Log.i("OCRREPORT", "SURE ${lines.first()}: ${read.joinToString(" | ") { "${it.text} ${it.confidence}" }}")
        }
        recognizer.close()
    }

    @Test
    fun english() = assertReads("english", listOf("Payment received", "Order number 48213"), "payment received", "48213")

    @Test
    fun turkish() = assertReads(
        "turkish", listOf("Teşekkür ederiz", "İstanbul Büyükşehir", "Işıklı çağrı öğün"),
        "tesekkur", "istanbul", "buyuksehir",
    )

    @Test
    fun german() = assertReads("german", listOf("Schöne Grüße aus München"), "grusse", "munchen")

    @Test
    fun french() = assertReads("french", listOf("Le reçu est prêt à côté"), "recu", "pret")

    @Test
    fun spanish() = assertReads("spanish", listOf("Mañana el niño pequeño"), "manana", "pequeno")

    @Test
    fun italian() = assertReads("italian", listOf("Perché la città è bella"), "perche", "citta")

    @Test
    fun portuguese() = assertReads("portuguese", listOf("Informação sobre o coração"), "informacao", "coracao")

    @Test
    fun simplifiedChinese() = assertReads("chinese-simplified", listOf("今天北京天气很好", "请确认订单"), "北京", "订单")

    @Test
    fun traditionalChinese() = assertReads("chinese-traditional", listOf("請確認您的訂單", "臺北車站"), "訂單", "車站")

    @Test
    fun japanese() = assertReads("japanese", listOf("東京でコーヒーを飲みました", "ありがとうございます"), "東京", "コーヒー", "ありがとう")

    @Test
    fun korean() = assertReads("korean", listOf("서울 날씨 정보", "감사합니다"), "서울", "감사합니다")

    @Test
    fun hindi() = assertReads("hindi", listOf("नमस्ते दुनिया", "आज का मौसम"), "नमस्ते", "मौसम")

    @Test
    fun mixedScriptsInOneImage() = assertReads(
        "mixed", listOf("Meeting tomorrow", "北京天气", "서울 날씨", "नमस्ते"), "meeting", "北京", "서울", "नमस्ते",
    )

    /** Not supported by any bundled model. The output is logged for the report; it must simply not fail. */
    @Test
    fun unsupportedScriptsDoNotFail() {
        read(textImage(context, "russian.png", listOf("Привет мир", "Ваш заказ готов")), "russian-unsupported")
        read(textImage(context, "arabic.png", listOf("مرحبا بالعالم", "طلبك جاهز")), "arabic-unsupported")
    }

    @Test
    fun imageWithoutText() {
        assertEquals("", read(testImage(context, "blank.png", android.graphics.Color.WHITE, 600, 800), "blank"))
        assertEquals("", read(testImage(context, "tiny.png", android.graphics.Color.WHITE, 10, 10), "tiny"))
    }

    @Test
    fun rotatedImagesAreTurnedUpright() {
        listOf(90, 180, 270).forEach { angle ->
            val uri = textImage(context, "rotated$angle.jpg", listOf("Rotated receipt"), rotate = angle)
            val text = read(uri, "rotated-$angle")
            assertTrue("$angle: $text", text.contains("receipt", ignoreCase = true))
        }
    }

    @Test
    fun textAtTheBottomOfAVeryTallScreenshotIsReadOnce() {
        val uri = textImage(context, "tall.png", listOf("Bottom marker"), height = 12_000, top = 11_900f)
        val text = read(uri, "tall")
        assertEquals("$text", 1, Regex("marker", RegexOption.IGNORE_CASE).findAll(text).count())
    }

    @Test
    fun inaccessibleImageThrows() {
        try {
            read("file://${context.cacheDir}/missing.png", "missing")
            fail("expected an exception")
        } catch (_: ImageStoreException) {
        }
    }
}
