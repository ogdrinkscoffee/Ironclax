package com.kiosk.launcher.update

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.GZIPOutputStream

/**
 * Verifies Kotlin `DeltaPatcher` applies `ICXD` v1 patches identically to Node's
 * `scripts/apk-delta.mjs` and strictly rejects corrupted, truncated, or out-of-bounds input.
 */
class DeltaPatcherTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun writeGzip(name: String, writer: (DataOutputStream) -> Unit): File {
        val raw = ByteArrayOutputStream()
        DataOutputStream(raw).use(writer)
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { gz -> gz.write(raw.toByteArray()) }
        return temp.newFile(name).apply { writeBytes(compressed.toByteArray()) }
    }

    private fun expectPatchFailure(expectedReasonPart: String, block: () -> Unit) {
        try {
            block()
            fail("Expected PatchException containing '$expectedReasonPart'")
        } catch (e: DeltaPatcher.PatchException) {
            val msg = e.message.orEmpty()
            if (!msg.contains(expectedReasonPart)) {
                fail("Expected PatchException containing '$expectedReasonPart', got '$msg'")
            }
        }
    }

    @Test
    fun appliesPatchGeneratedByNodeApkDeltaScript() {
        val baseBytes = (
            "A".repeat(120) +
                "MIDDLE_BLOCK_TO_KEEP_0123456789".repeat(6) +
                "Z".repeat(80)
            ).toByteArray(Charsets.UTF_8)
        val expectedBytes = (
            "PREFIX!" +
                "MIDDLE_BLOCK_TO_KEEP_0123456789".repeat(6) +
                "NEW_TAIL_END"
            ).toByteArray(Charsets.UTF_8)
        val nodePatchBase64 =
            "H4sIAAAAAAACA/N0jnBhZICAs0wMDAzsAUGubp4RijDBCgYGhl0gCR4/1/D4EEdPn3hXPxcGAPHCOiM4AAAA"

        val baseFile = temp.newFile("base.apk").apply { writeBytes(baseBytes) }
        val patchFile = temp.newFile("update.patch").apply {
            writeBytes(Base64.getDecoder().decode(nodePatchBase64))
        }
        val outputFile = File(temp.root, "rebuilt.apk")

        DeltaPatcher.apply(baseFile, patchFile, outputFile, expectedBytes.size.toLong())

        assertArrayEquals(expectedBytes, outputFile.readBytes())
    }

    @Test
    fun appliesHandcraftedCopyAndLiteralAcrossBufferBoundary() {
        val chunkSize = 70_000
        val baseBytes = ByteArray(chunkSize) { idx -> (idx % 251).toByte() }
        val insert = "DELTA_INSERT".toByteArray(Charsets.UTF_8)
        val expected = insert + baseBytes.copyOfRange(500, baseBytes.size)

        val baseFile = temp.newFile("large-base.apk").apply { writeBytes(baseBytes) }
        val patchFile = writeGzip("large.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(1)
            out.writeLong(expected.size.toLong())
            out.writeByte(2) // LITERAL
            out.writeInt(insert.size)
            out.write(insert)
            out.writeByte(1) // COPY
            out.writeLong(500L)
            out.writeInt(baseBytes.size - 500)
            out.writeByte(0) // EOF
        }
        val outputFile = File(temp.root, "large-out.apk")

        DeltaPatcher.apply(baseFile, patchFile, outputFile, expected.size.toLong())

        assertArrayEquals(expected, outputFile.readBytes())
    }

    @Test
    fun rejectsBadMagicUnsupportedVersionAndOutputSizeMismatch() {
        val baseFile = temp.newFile("base-hdr.apk").apply { writeBytes("0123456789".toByteArray()) }
        val outputFile = File(temp.root, "out-hdr.apk")

        val badMagic = writeGzip("bad-magic.patch") { out ->
            out.writeBytes("NOPE")
            out.writeByte(1)
            out.writeLong(4L)
            out.writeByte(0)
        }
        expectPatchFailure("patch_bad_magic") {
            DeltaPatcher.apply(baseFile, badMagic, outputFile, 4L)
        }

        val badVersion = writeGzip("bad-ver.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(2)
            out.writeLong(4L)
            out.writeByte(0)
        }
        expectPatchFailure("patch_unsupported_version_2") {
            DeltaPatcher.apply(baseFile, badVersion, outputFile, 4L)
        }

        val wrongSize = writeGzip("wrong-size.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(1)
            out.writeLong(10L)
            out.writeByte(0)
        }
        expectPatchFailure("patch_output_size_mismatch") {
            DeltaPatcher.apply(baseFile, wrongSize, outputFile, 4L)
        }

        assertFalse("Output file must not be created after rejection", outputFile.exists())
    }

    @Test
    fun rejectsOutOfBoundsCopyInvalidLiteralMissingEofAndTrailingBytes() {
        val baseFile = temp.newFile("base-err.apk").apply { writeBytes("0123456789".toByteArray()) }
        val outputFile = File(temp.root, "out-err.apk")

        val oobCopy = writeGzip("oob-copy.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(1)
            out.writeLong(5L)
            out.writeByte(1)
            out.writeLong(8L)
            out.writeInt(5)
            out.writeByte(0)
        }
        expectPatchFailure("patch_copy_out_of_bounds") {
            DeltaPatcher.apply(baseFile, oobCopy, outputFile, 5L)
        }

        val badLiteral = writeGzip("bad-lit.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(1)
            out.writeLong(4L)
            out.writeByte(2)
            out.writeInt(0)
            out.writeByte(0)
        }
        expectPatchFailure("patch_invalid_literal_length") {
            DeltaPatcher.apply(baseFile, badLiteral, outputFile, 4L)
        }

        val missingEof = writeGzip("missing-eof.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(1)
            out.writeLong(3L)
            out.writeByte(2)
            out.writeInt(3)
            out.writeBytes("abc")
        }
        expectPatchFailure("patch_missing_eof") {
            DeltaPatcher.apply(baseFile, missingEof, outputFile, 3L)
        }

        val trailing = writeGzip("trailing.patch") { out ->
            out.writeBytes("ICXD")
            out.writeByte(1)
            out.writeLong(3L)
            out.writeByte(2)
            out.writeInt(3)
            out.writeBytes("abc")
            out.writeByte(0)
            out.writeByte(99)
        }
        expectPatchFailure("patch_trailing_bytes") {
            DeltaPatcher.apply(baseFile, trailing, outputFile, 3L)
        }

        val leftOverTmp = temp.root.listFiles().orEmpty().filter { it.name.endsWith(".patchtmp") }
        assertEquals("Temp patch files must be cleaned up on failure", 0, leftOverTmp.size)
        assertFalse(outputFile.exists())
    }
}
