package com.t8rin.djvu_coder

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Size
import java.io.File


class DJVUDecoder(private val file: File) {

    /**
     * @return the decoded image; `null` in case of an error
     */
    fun decode(
        page: Int,
        dpi: Int = 300
    ): Bitmap? = decodeDJVUFile(
        path = file.absolutePath,
        page = page,
        dpi = dpi
    )

    fun pageSize(page: Int): Size? {
        val size = IntArray(2)
        decodeDJVUFile(file.absolutePath, page, 100, size)
        return if (size[0] > 0 && size[1] > 0) Size(size[0], size[1]) else null
    }

    fun decodeRegion(page: Int, region: Rect, sampleSize: Int): Bitmap? {
        require(sampleSize in 1..Int.MAX_VALUE / 100)
        require(!region.isEmpty && region.left >= 0 && region.top >= 0)
        return decodeDJVUFile(
            path = file.absolutePath,
            page = page,
            dpi = 100 * sampleSize,
            left = region.left / sampleSize,
            top = region.top / sampleSize,
            right = region.right / sampleSize,
            bottom = region.bottom / sampleSize
        )
    }

    private external fun decodeDJVUFile(
        path: String,
        page: Int,
        dpi: Int,
        size: IntArray? = null,
        left: Int = 0,
        top: Int = 0,
        right: Int = -1,
        bottom: Int = -1
    ): Bitmap?

    companion object {
        init {
            System.loadLibrary("djvu-coder")
        }
    }
}