package com.t8rin.tiff_coder

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempFile

class TiffCoderTest {

    @Test
    fun recognizesLittleAndBigEndianClassicTiff() {
        assertTrue(TiffCoder.isTiff(tiff(ByteOrder.LITTLE_ENDIAN, big = false)))
        assertTrue(TiffCoder.isTiff(tiff(ByteOrder.BIG_ENDIAN, big = false)))
    }

    @Test
    fun recognizesLittleAndBigEndianBigTiff() {
        assertTrue(TiffCoder.isTiff(tiff(ByteOrder.LITTLE_ENDIAN, big = true)))
        assertTrue(TiffCoder.isTiff(tiff(ByteOrder.BIG_ENDIAN, big = true)))
    }

    @Test
    fun rejectsTruncatedAndOutOfRangeHeaders() {
        val truncated = createTempFile(suffix = ".tiff").toFile().apply {
            writeBytes(byteArrayOf(0x49, 0x49, 0x2a, 0x00))
            deleteOnExit()
        }
        assertFalse(TiffCoder.isTiff(truncated))

        val invalid = tiff(ByteOrder.LITTLE_ENDIAN, big = false).apply {
            val bytes = readBytes()
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(4, Int.MAX_VALUE)
            writeBytes(bytes)
        }
        assertFalse(TiffCoder.isTiff(invalid))
    }

    @Test
    fun reducedImageBetweenPagesKeepsOriginalDirectoryIndices() {
        for (order in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            val file = tiff(order, big = false)
            val source = ByteBuffer.wrap(file.readBytes().copyOf(38)).order(order)
            source.position(10)
            source.putInt(14)
            // Middle directory has a single NewSubfileType entry with the reduced image bit.
            source.putShort(1).putShort(254).putShort(4).putInt(1).putInt(1).putInt(32)
            file.writeBytes(source.array())

            assertEquals(3, TiffCoder.pageCount(file))
            assertEquals(listOf(0, 2), TiffCoder.pageIndices(file))
        }
    }

    @Test
    fun writingMiddlePageProfilePreservesBothNeighbors() {
        for (order in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            val file = tiff(order, big = false)
            // Three empty directories, each holding a count and a next-directory offset.
            val source = ByteBuffer.wrap(file.readBytes()).order(order)
            source.putInt(10, 14)
            source.putInt(16, 20)
            file.writeBytes(source.array())

            val profile = ByteArray(128) { it.toByte() }
            TiffCoder.writeIccProfile(file, profile, page = 1)
            assertEquals(3, TiffCoder.pageCount(file))
            val result = ByteBuffer.wrap(file.readBytes()).order(order)
            assertEquals(8, result.getInt(4))
            val middle = result.getInt(10)
            assertEquals(34675, result.getShort(middle + 2).toInt() and 0xffff)
            assertEquals(20, result.getInt(middle + 14))
            val offset = result.getInt(middle + 10)
            assertArrayEquals(profile, result.array().copyOfRange(offset, offset + profile.size))
        }
    }

    private fun tiff(order: ByteOrder, big: Boolean) =
        createTempFile(suffix = ".tiff").toFile().apply {
            val bytes = ByteArray(32)
            val buffer = ByteBuffer.wrap(bytes).order(order)
            if (order == ByteOrder.LITTLE_ENDIAN) {
                bytes[0] = 0x49
                bytes[1] = 0x49
            } else {
                bytes[0] = 0x4d
                bytes[1] = 0x4d
            }
            if (big) {
                buffer.putShort(2, 43.toShort())
                buffer.putShort(4, 8.toShort())
                buffer.putShort(6, 0.toShort())
                buffer.putLong(8, 16L)
            } else {
                buffer.putShort(2, 42.toShort())
                buffer.putInt(4, 8)
            }
            writeBytes(bytes)
            deleteOnExit()
        }
}
