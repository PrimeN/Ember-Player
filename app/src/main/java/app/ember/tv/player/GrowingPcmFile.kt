package app.ember.tv.player

import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Exposes the advertised WAV length to mpv while making reads wait for the decoded bytes. */
internal class GrowingPcmFile(
    private val file: RandomAccessFile,
    private val size: Long,
    private val onWaitChanged: () -> Unit = {},
) : ProxyFileDescriptorCallback() {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val callbacks = HandlerThread("ember-pcm-file")
    private var available = 0L
    private var complete = false
    private var failed = false
    @Volatile var waitingForData = false
        private set
    @Volatile var aborted = false
        private set

    fun open(storage: StorageManager): ParcelFileDescriptor {
        callbacks.start()
        return try {
            storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, this, Handler(callbacks.looper))
        } catch (failure: Exception) {
            callbacks.quitSafely()
            throw failure
        }
    }

    fun advance(bytes: Long) = lock.withLock {
        available = bytes
        changed.signalAll()
    }

    fun complete() = lock.withLock {
        available = size
        complete = true
        changed.signalAll()
    }

    fun failUnlessComplete() = lock.withLock {
        if (!complete) failed = true
        changed.signalAll()
    }

    fun abort() = lock.withLock {
        aborted = true
        changed.signalAll()
    }

    override fun onGetSize() = size

    override fun onRead(offset: Long, size: Int, data: ByteArray): Int = lock.withLock {
        val wanted = minOf(size.toLong(), (this.size - offset).coerceAtLeast(0L)).toInt()
        if (wanted <= 0) return@withLock 0
        val end = offset + wanted
        if (available < end && !failed && !aborted) {
            waitingForData = true
            try {
                onWaitChanged()
                while (available < end && !failed && !aborted) changed.await()
            } finally {
                waitingForData = false
                onWaitChanged()
            }
        }
        if (aborted || available < end) throw ErrnoException("read PCM", OsConstants.EIO)
        try {
            file.seek(offset)
            file.readFully(data, 0, wanted)
        } catch (failure: IOException) {
            throw ErrnoException("read PCM", OsConstants.EIO, failure)
        }
        wanted
    }

    override fun onRelease() {
        abort()
        try {
            file.close()
        } finally {
            callbacks.quitSafely()
        }
    }
}
