package org.bookduet.source.phone

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import okio.FileHandle
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.openZip
import org.bookduet.store.Refused.Why

/** A file that isn't a book BookDuet can open. [title] and [author] when it still told. */
internal class Unreadable(val why: Why, val title: String? = null, val author: String? = null) : Exception(why.name)

internal fun damaged(): Nothing = throw Unreadable(Why.Damaged)

/** A file in one of the reader's folders, read in pieces from anywhere in it. */
internal class Bytes(val file: ParcelFileDescriptor, private val copy: File? = null) : Closeable {
    private val channel = AutoCloseInputStream(file).channel
    val size: Long = channel.size()

    /** [count] bytes from [at]. A file that ends before that is damaged. */
    fun read(at: Long, count: Int): ByteArray {
        if (at < 0 || count < 0 || at + count > size) damaged()
        return ByteArray(count).also { readInto(at, it, 0, count) }
    }

    /** As many of [count] bytes as there are; -1 at the end. */
    fun readInto(at: Long, into: ByteArray, offset: Int, count: Int): Int {
        val buffer = ByteBuffer.wrap(into, offset, count)
        while (buffer.hasRemaining() && channel.read(buffer, at + buffer.position() - offset) > 0) Unit
        return (buffer.position() - offset).takeIf { it > 0 || count == 0 } ?: -1
    }

    fun stream(): InputStream = Channels.newInputStream(channel.position(0))

    /** What is in it when it is a zip. */
    fun unzipped(): FileSystem = OneFile(this).openZip("/book".toPath())

    override fun close() {
        channel.close()
        copy?.delete()
    }
}

/** Null when it isn't there any more, or isn't ours to read. */
internal fun ContentResolver.bytesOf(address: String, temporary: File): Bytes? {
    val uri = Uri.parse(address)
    val file = try {
        openFileDescriptor(uri, "r")
    } catch (_: FileNotFoundException) {
        null
    } catch (_: SecurityException) {
        null
    } ?: return null
    if (file.statSize >= 0) return Bytes(file)
    // A cloud sends it in one stream, in which nothing can be looked up.
    val copy = File.createTempFile("book", null, temporary)
    AutoCloseInputStream(file).use { from -> copy.outputStream().use(from::copyTo) }
    return Bytes(ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY), copy)
}

/** Lets okio look into a zip it has no path to. */
private class OneFile(private val bytes: Bytes) : ForwardingFileSystem(SYSTEM) {
    override fun openReadOnly(file: Path): FileHandle = object : FileHandle(readWrite = false) {
        override fun protectedRead(fileOffset: Long, array: ByteArray, arrayOffset: Int, byteCount: Int) =
            bytes.readInto(fileOffset, array, arrayOffset, byteCount)

        override fun protectedSize() = bytes.size
        override fun protectedClose() = Unit
        override fun protectedFlush() = Unit
        override fun protectedResize(size: Long) = error("Read only")
        override fun protectedWrite(fileOffset: Long, array: ByteArray, arrayOffset: Int, byteCount: Int) =
            error("Read only")
    }
}
