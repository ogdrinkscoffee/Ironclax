package com.kiosk.launcher.update

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream

/**
 * Applies gzip-compressed `ICXD` v1 binary delta patches against the installed base APK.
 *
 * Uses [RandomAccessFile] for `COPY` spans and a fixed 64 KB buffer so peak memory stays tiny
 * even when reconstructing a 60+ MB APK on low-RAM Android devices. Enforces strict header,
 * offset, length, output-size, and EOF checks so malformed or oversized patches are rejected
 * immediately before touching the package installer.
 */
object DeltaPatcher {

    private val MAGIC = byteArrayOf('I'.code.toByte(), 'C'.code.toByte(), 'X'.code.toByte(), 'D'.code.toByte())
    private const val FORMAT_VERSION = 1
    private const val OP_EOF = 0
    private const val OP_COPY = 1
    private const val OP_LITERAL = 2
    private const val MAX_LITERAL_CHUNK = 8 * 1024 * 1024 // 8 MB hard cap per LITERAL record
    private const val IO_BUFFER_SIZE = 64 * 1024

    class PatchException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * Reconstructs [outputFile] from [baseFile] and [patchFile].
     * Always writes to a temp sibling file first, fsyncs, and atomically renames on success.
     * Deletes any partial temp file on failure.
     */
    fun apply(
        baseFile: File,
        patchFile: File,
        outputFile: File,
        expectedOutputSize: Long
    ) {
        if (!baseFile.isFile || !baseFile.canRead()) {
            throw PatchException("base_unreadable")
        }
        if (!patchFile.isFile || !patchFile.canRead()) {
            throw PatchException("patch_unreadable")
        }
        if (expectedOutputSize < 0L) {
            throw PatchException("invalid_expected_size")
        }
        val parent = outputFile.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw PatchException("output_mkdir_failed")
        }

        val tmp = File(outputFile.parentFile, "${outputFile.name}.${System.nanoTime()}.patchtmp")
        try {
            RandomAccessFile(baseFile, "r").use { base ->
                val baseLen = base.length()
                DataInputStream(
                    BufferedInputStream(
                        GZIPInputStream(FileInputStream(patchFile), IO_BUFFER_SIZE),
                        IO_BUFFER_SIZE
                    )
                ).use { input ->
                    val magic = ByteArray(4)
                    input.readFully(magic)
                    if (!magic.contentEquals(MAGIC)) {
                        throw PatchException("patch_bad_magic")
                    }
                    val version = input.readUnsignedByte()
                    if (version != FORMAT_VERSION) {
                        throw PatchException("patch_unsupported_version_$version")
                    }
                    val outputSize = input.readLong()
                    if (outputSize < 0L || outputSize != expectedOutputSize) {
                        throw PatchException("patch_output_size_mismatch")
                    }

                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    var written = 0L
                    var sawEof = false

                    FileOutputStream(tmp).use { output ->
                        while (true) {
                            val op = input.read()
                            if (op == -1) break
                            when (op) {
                                OP_EOF -> {
                                    sawEof = true
                                    break
                                }
                                OP_COPY -> {
                                    val offset = input.readLong()
                                    val length = input.readInt().toLong() and 0xFFFF_FFFFL
                                    if (offset < 0L || length <= 0L) {
                                        throw PatchException("patch_invalid_copy")
                                    }
                                    if (offset > baseLen || length > baseLen - offset) {
                                        throw PatchException("patch_copy_out_of_bounds")
                                    }
                                    if (length > outputSize - written) {
                                        throw PatchException("patch_output_exceeded")
                                    }
                                    base.seek(offset)
                                    var remaining = length
                                    while (remaining > 0L) {
                                        val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                                        base.readFully(buffer, 0, toRead)
                                        output.write(buffer, 0, toRead)
                                        remaining -= toRead
                                    }
                                    written += length
                                }
                                OP_LITERAL -> {
                                    val length = input.readInt().toLong() and 0xFFFF_FFFFL
                                    if (length <= 0L || length > MAX_LITERAL_CHUNK.toLong()) {
                                        throw PatchException("patch_invalid_literal_length")
                                    }
                                    if (length > outputSize - written) {
                                        throw PatchException("patch_output_exceeded")
                                    }
                                    var remaining = length
                                    while (remaining > 0L) {
                                        val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                                        input.readFully(buffer, 0, toRead)
                                        output.write(buffer, 0, toRead)
                                        remaining -= toRead
                                    }
                                    written += length
                                }
                                else -> throw PatchException("patch_unknown_opcode_$op")
                            }
                        }
                        output.flush()
                        output.fd.sync()
                    }

                    if (!sawEof) throw PatchException("patch_missing_eof")
                    if (input.read() != -1) throw PatchException("patch_trailing_bytes")
                    if (written != outputSize) throw PatchException("patch_incomplete_output")
                }
            }

            if (outputFile.exists() && !outputFile.delete()) {
                throw PatchException("output_replace_failed")
            }
            if (!tmp.renameTo(outputFile)) {
                throw PatchException("output_rename_failed")
            }
        } catch (e: PatchException) {
            throw e
        } catch (e: EOFException) {
            throw PatchException("patch_truncated", e)
        } catch (e: Exception) {
            throw PatchException("patch_apply_error", e)
        } finally {
            if (tmp.exists()) {
                tmp.delete()
            }
        }
    }
}
