@file:Suppress("LongParameterList")
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package org.tasks.backup.shared

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import okio.IOException
import platform.posix.FILE
import platform.posix.fclose
import platform.posix.fflush
import platform.posix.fopen
import platform.posix.free
import platform.posix.fwrite
import platform.posix.malloc

actual interface Writer {
    actual fun write(text: String)

    actual fun flush()
}

class IosWriterAdapter(
    private val file: CPointer<FILE>,
) : Writer {
    override fun write(text: String) {
        memScoped {
            val cString = text.cstr()
            val cStringPtr = cString.ptr as CPointer<ByteVar>
            fwrite(cStringPtr, 1UL, text.length.toULong(), file)
            Unit
        }
    }

    override fun flush() {
        fflush(file)
        Unit
    }
}

actual fun createWriter(filePath: String): Writer {
    val cPath: CPointer<ByteVar> = filePath.cstr() as CPointer<ByteVar>
    val file: CPointer<FILE> = fopen(cPath, "w".cstr()) ?: throw IOException("Cannot open file: $filePath")
    return IosWriterAdapter(file)
}
