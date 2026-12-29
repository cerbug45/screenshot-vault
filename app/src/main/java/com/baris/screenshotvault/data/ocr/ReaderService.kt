package com.baris.screenshotvault.data.ocr

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.util.Log
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ImportError
import com.google.mlkit.common.MlKit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

/** What is said between the app and its readers. Both are the same version of the same app, so nothing has to stay readable. */
internal object ReaderCall {
    /** An address and a [ReadOrder] in, an outcome and a [Reading] out, with the first part of the text. */
    const val READ = Binder.FIRST_CALL_TRANSACTION

    /** The text from a position on, for one too long for a single answer. */
    const val MORE = Binder.FIRST_CALL_TRANSACTION + 1

    /** Stops reading at the next part of the image. */
    const val STOP = Binder.FIRST_CALL_TRANSACTION + 2

    /** All answers under way share 1 MB, and a letter takes two bytes. */
    const val PART = 40_000

    const val DONE = 0
    const val INACCESSIBLE = 1
    const val UNREADABLE = 2
    const val FAILED = 3
    const val STOPPED = 4
}

internal fun Set<OcrScript>.toBits(): Int = fold(0) { bits, script -> bits or (1 shl script.ordinal) }

internal fun scriptsOf(bits: Int): Set<OcrScript> = OcrScript.entries.filter { bits and (1 shl it.ordinal) != 0 }.toSet()

/**
 * A process of its own that reads one image at a time. ML Kit never works on two pictures at once within a process, so
 * several of these are what makes use of a phone's cores. If one dies over a broken image, the app does not.
 *
 * It only opens the image it is told to and gives back the text: no database, no network, nothing kept.
 */
abstract class ReaderService : Service() {
    private lateinit var reader: ImageReader
    private val current = AtomicReference<Deferred<Reading>?>()

    @Volatile
    private var text = ""

    override fun onCreate() {
        super.onCreate()
        // Elsewhere a content provider does this, but those only run in the app's main process.
        runCatching { MlKit.initialize(applicationContext) }
        reader = ImageReader(AndroidImageStore(applicationContext))
    }

    override fun onBind(intent: Intent): IBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                ReaderCall.READ -> answer(data, reply ?: return false)
                ReaderCall.MORE -> reply?.writeString(part(data.readInt()))
                ReaderCall.STOP -> current.get()?.cancel()
                else -> return super.onTransact(code, data, reply, flags)
            }
            return true
        }
    }

    private fun part(from: Int): String = text.substring(from.coerceAtMost(text.length), (from + ReaderCall.PART).coerceAtMost(text.length))

    private fun answer(data: Parcel, reply: Parcel) {
        val uri = data.readString().orEmpty()
        val order = ReadOrder(scriptsOf(data.readInt()), scriptsOf(data.readInt()), scriptsOf(data.readInt()), data.readInt() != 0, data.readInt() != 0)
        var reading: Reading? = null
        val outcome = try {
            runBlocking(Dispatchers.Default) {
                val work = async(start = CoroutineStart.LAZY) { reader.read(uri, order) { reading = it } }
                current.set(work)
                reading = work.await()
            }
            ReaderCall.DONE
        } catch (_: CancellationException) {
            // Stopped just after the last part: the text is complete all the same.
            if (reading != null) ReaderCall.DONE else ReaderCall.STOPPED
        } catch (e: ImageStoreException) {
            if (e.error == ImportError.INACCESSIBLE) ReaderCall.INACCESSIBLE else ReaderCall.UNREADABLE
        } catch (_: OutOfMemoryError) {
            ReaderCall.UNREADABLE
        } catch (e: Throwable) {
            // The cause is only visible here. No recognised text is logged.
            Log.w("VaultOcr", "Recognition failed", e)
            ReaderCall.FAILED
        } finally {
            current.set(null)
        }
        reply.writeInt(outcome)
        val result = reading?.takeIf { outcome == ReaderCall.DONE } ?: return
        text = result.text
        reply.writeInt(result.found.toBits())
        reply.writeInt(result.doubt.ordinal)
        reply.writeInt(if (result.tried) 1 else 0)
        reply.writeInt(if (result.isPostponed) 1 else 0)
        reply.writeInt(text.length)
        reply.writeString(part(0))
    }

    /** Models and pictures leave a good deal of memory behind that only goes with the process. */
    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }
}

class ReaderService1 : ReaderService()
class ReaderService2 : ReaderService()
class ReaderService3 : ReaderService()
class ReaderService4 : ReaderService()
