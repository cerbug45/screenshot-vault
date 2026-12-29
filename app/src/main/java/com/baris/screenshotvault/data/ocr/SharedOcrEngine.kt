package com.baris.screenshotvault.data.ocr

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.util.Log
import com.baris.screenshotvault.core.insight.WordBox
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ImportError
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hands each image to a [ReaderService], as many at once as it is asked for up to [MOST]. Should none come up, or all have
 * died, the image is read in the app's own process.
 */
@Singleton
class SharedOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val local: MlKitOcrEngine,
    private val plan: ScriptPlan,
) : OcrEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val readers = mutableListOf<Reader>()

    /** Those that did not come up or died are left alone until everything is released. */
    private val broken = mutableSetOf<Class<*>>()
    private var idle: Job? = null

    override fun takeWorthRereading(): List<String> = plan.takePostponed()

    override suspend fun words(picture: Bitmap): List<List<WordBox>> = local.words(picture)

    override suspend fun recognize(uri: String, onRead: (String) -> Unit): String {
        synchronized(lock) { idle?.cancel() }
        repeat(TRIES) {
            val reader = take() ?: return local.recognize(uri, onRead)
            val order = plan.order()
            try {
                val reading = reader.read(uri, order) { onRead(it.text) }
                giveBack(reader)
                plan.learn(uri, order, reading)
                return reading.text
            } catch (_: RemoteException) {
                // Android took its memory back, or the image was too much for it. One more try tells.
                Log.w("VaultOcr", "A reader has died")
                drop(reader)
            } catch (e: Throwable) {
                giveBack(reader)
                throw e
            }
        }
        throw IllegalStateException("Readers die over this image")
    }

    /** A reader for the caller alone, started if necessary. Null if there is none to be had. */
    private suspend fun take(): Reader? {
        while (true) {
            val reader = synchronized(lock) {
                readers.firstOrNull { !it.isBusy } ?: KINDS.firstOrNull { kind -> kind !in broken && readers.none { it.kind == kind } }
                    ?.let { Reader(it) }?.also { readers += it }
            }?.also { it.isBusy = true } ?: return null
            if (reader.isUp()) return reader
            // What keeps one from starting, mostly a lack of memory, keeps the others from it too.
            synchronized(lock) { broken += KINDS }
            drop(reader)
        }
    }

    private fun giveBack(reader: Reader) = synchronized(lock) { reader.isBusy = false }

    private fun drop(reader: Reader) {
        synchronized(lock) {
            readers -= reader
            broken += reader.kind
        }
        reader.end()
    }

    override fun release() {
        local.release()
        val ended = synchronized(lock) {
            idle?.cancel()
            broken.clear()
            readers.filter { !it.isBusy }.also { readers -= it.toSet() }
        }
        ended.forEach { it.end() }
    }

    override fun rest() {
        local.rest()
        synchronized(lock) {
            idle?.cancel()
            idle = scope.launch {
                delay(IDLE_MS)
                release()
            }
        }
    }

    private inner class Reader(val kind: Class<out ReaderService>) : ServiceConnection {
        /** Guarded by [lock]. */
        var isBusy = false
        private val binder = CompletableDeferred<IBinder?>()
        private var isBound = false

        suspend fun isUp(): Boolean {
            if (!isBound) {
                isBound = true
                val flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
                val isComing = try {
                    context.bindService(Intent(context, kind), this, flags)
                } catch (_: SecurityException) {
                    false
                }
                if (!isComing) binder.complete(null)
            }
            return withTimeoutOrNull(START_MS) { binder.await() }?.isBinderAlive == true
        }

        suspend fun read(uri: String, order: ReadOrder, onRead: (Reading) -> Unit): Reading = withContext(Dispatchers.IO) {
            val remote = binder.await() ?: throw RemoteException()
            // The call itself cannot be cut short, so it goes on beside this and is told to stop.
            val answer = scope.async(Dispatchers.IO) { call(remote, uri, order).also(onRead) }
            try {
                answer.await()
            } catch (e: CancellationException) {
                if (!answer.isCompleted) {
                    stop(remote)
                    withContext(NonCancellable) { answer.join() }
                }
                throw e
            }
        }

        private fun stop(remote: IBinder) {
            val data = Parcel.obtain()
            try {
                remote.transact(ReaderCall.STOP, data, null, IBinder.FLAG_ONEWAY)
            } catch (_: RemoteException) {
                // Then there is nothing left to stop.
            } finally {
                data.recycle()
            }
        }

        private fun call(remote: IBinder, uri: String, order: ReadOrder): Reading {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeString(uri)
                data.writeInt(order.first.toBits())
                data.writeInt(order.likely.toBits())
                data.writeInt(order.rest.toBits())
                data.writeInt(if (order.tryUnread) 1 else 0)
                data.writeInt(if (order.tryEmpty) 1 else 0)
                if (!remote.transact(ReaderCall.READ, data, reply, 0)) throw RemoteException()
                when (reply.readInt()) {
                    ReaderCall.DONE -> Unit
                    ReaderCall.INACCESSIBLE -> throw ImageStoreException(ImportError.INACCESSIBLE)
                    ReaderCall.UNREADABLE -> throw ImageStoreException(ImportError.CORRUPT)
                    ReaderCall.STOPPED -> throw CancellationException("Stopped")
                    else -> throw IllegalStateException("Recognition failed")
                }
                val found = scriptsOf(reply.readInt())
                val doubt = Doubt.entries[reply.readInt()]
                val tried = reply.readInt() != 0
                val isPostponed = reply.readInt() != 0
                val length = reply.readInt()
                val text = StringBuilder(length).append(reply.readString().orEmpty())
                while (text.length < length) text.append(more(remote, text.length).ifEmpty { throw RemoteException() })
                return Reading(text.toString(), found, doubt, tried, isPostponed)
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

        private fun more(remote: IBinder, from: Int): String {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInt(from)
                if (!remote.transact(ReaderCall.MORE, data, reply, 0)) throw RemoteException()
                return reply.readString().orEmpty()
            } finally {
                data.recycle()
                reply.recycle()
            }
        }

        fun end() {
            binder.complete(null)
            // Never bound, or already gone.
            if (isBound) runCatching { context.unbindService(this) }
        }

        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            binder.complete(service)
        }

        override fun onServiceDisconnected(name: ComponentName) = Unit

        override fun onNullBinding(name: ComponentName) {
            binder.complete(null)
        }
    }

    companion object {
        private val KINDS = listOf(ReaderService1::class.java, ReaderService2::class.java, ReaderService3::class.java, ReaderService4::class.java)

        /** As many images as can be read at once. */
        val MOST = KINDS.size

        private const val TRIES = 2
        private const val START_MS = 15_000L

        /** Longer than it takes from one work to the next. */
        private const val IDLE_MS = 30_000L
    }
}
