package app.ember.tv.player

import android.system.ErrnoException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class GrowingPcmFileTest {
    @Test fun positionedReadWaitsForItsSamplesAndAbortUnblocksWaiters() {
        val file = File.createTempFile("ember-proxy-test", ".wav")
        val waiting = CountDownLatch(1)
        val reader = GrowingPcmFile(RandomAccessFile(file, "r"), 12) { waiting.countDown() }
        val thread = Executors.newSingleThreadExecutor()
        try {
            val bytes = ByteArray(4)
            val started = CountDownLatch(1)
            val read = thread.submit<Int> {
                started.countDown()
                reader.onRead(4, bytes.size, bytes)
            }
            assertTrue(started.await(2, TimeUnit.SECONDS))
            assertEquals(12L, reader.onGetSize())
            assertTrue(waiting.await(2, TimeUnit.SECONDS))
            assertTrue(reader.waitingForData)
            assertFalse(read.isDone)
            file.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
            reader.advance(8)
            assertEquals(4, read.get(2, TimeUnit.SECONDS))
            assertFalse(reader.waitingForData)
            assertArrayEquals(byteArrayOf(5, 6, 7, 8), bytes)

            val pending = thread.submit<Int> { reader.onRead(8, 4, ByteArray(4)) }
            reader.abort()
            val failure = assertThrows(ExecutionException::class.java) { pending.get(2, TimeUnit.SECONDS) }
            assertTrue(failure.cause is ErrnoException)
        } finally {
            reader.onRelease()
            thread.shutdownNow()
            file.delete()
        }
    }
    @Test fun seekingInterruptsAReadAndLeavesDecodedAudioReadable() {
        val file = File.createTempFile("ember-proxy-seek", ".wav")
        file.writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        val waiting = CountDownLatch(1)
        val reader = GrowingPcmFile(RandomAccessFile(file, "r"), 16) { waiting.countDown() }
        val thread = Executors.newSingleThreadExecutor()
        try {
            reader.advance(8)
            val pending = thread.submit<Int> { reader.onRead(6, 4, ByteArray(4)) }
            assertTrue(waiting.await(2, TimeUnit.SECONDS))
            reader.interruptReadForSeek()
            assertEquals(2, pending.get(2, TimeUnit.SECONDS))
            assertFalse(reader.waitingForData)
            val decoded = ByteArray(4)
            assertEquals(4, reader.onRead(0, decoded.size, decoded))
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), decoded)
        } finally {
            reader.onRelease()
            thread.shutdownNow()
            file.delete()
        }
    }
}
