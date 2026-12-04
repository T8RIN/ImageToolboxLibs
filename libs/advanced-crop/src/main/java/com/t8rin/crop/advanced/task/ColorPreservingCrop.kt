package com.t8rin.crop.advanced.task

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Gainmap
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.createBitmap
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal object ColorPreservingCrop {

    @JvmStatic
    fun preferredConfig(bitmap: Bitmap?): Bitmap.Config =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap?.config == Bitmap.Config.RGBA_F16) {
            Bitmap.Config.RGBA_F16
        } else Bitmap.Config.ARGB_8888

    @JvmStatic
    fun needsColorPreservingRender(bitmap: Bitmap): Boolean =
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                (bitmap.colorSpace?.isSrgb == false || bitmap.config == Bitmap.Config.RGBA_F16)) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && bitmap.hasGainmap())

    @JvmStatic
    fun preservesColorInfo(bitmap: Bitmap, preview: Bitmap): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            preview.colorSpace?.isSrgb == false && preview.colorSpace != bitmap.colorSpace
        ) return false

        return Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                !preview.hasGainmap() || bitmap.hasGainmap()
    }

    @JvmStatic
    fun write(
        source: Bitmap,
        cropToSource: FloatArray,
        width: Int,
        height: Int,
        outputPath: String,
        cancelled: AtomicBoolean
    ): Boolean {
        val matrix = Matrix()
        if (!Matrix().apply { setValues(cropToSource) }.invert(matrix)) return false
        if (cancelled.get()) return false
        if (matrix.isIdentity && source.width == width && source.height == height) {
            return source.writePng(outputPath)
        }

        val cropped = source.drawCrop(width, height, matrix)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                cropped.gainmap = source.cropGainmap(width, height, matrix)
            }
            if (cancelled.get()) return false
            cropped.writePng(outputPath)
        } finally {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                cropped.gainmap?.gainmapContents?.recycle()
            }
            cropped.recycle()
        }
    }

    private fun Bitmap.writePng(path: String): Boolean =
        FileOutputStream(path).use { compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun Bitmap.drawCrop(width: Int, height: Int, matrix: Matrix): Bitmap {
        val config = if (config == Bitmap.Config.ALPHA_8) Bitmap.Config.ALPHA_8 else preferredConfig(this)
        val output = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && config != Bitmap.Config.ALPHA_8) {
            colorSpace?.let { createBitmap(width, height, config, colorSpace = it) }
        } else null
        val result = output ?: createBitmap(width, height, config)
        Canvas(result).drawBitmap(this, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return result
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun Bitmap.cropGainmap(width: Int, height: Int, matrix: Matrix): Gainmap? {
        val original = gainmap ?: return null
        val contents = original.gainmapContents
        val mapWidth = (width * contents.width.toFloat() / this.width).roundToInt().coerceAtLeast(1)
        val mapHeight = (height * contents.height.toFloat() / this.height).roundToInt().coerceAtLeast(1)
        val mapMatrix = Matrix(matrix).apply {
            preScale(this@cropGainmap.width.toFloat() / contents.width, this@cropGainmap.height.toFloat() / contents.height)
            postScale(mapWidth.toFloat() / width, mapHeight.toFloat() / height)
        }
        val cropped = contents.drawCrop(mapWidth, mapHeight, mapMatrix)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            Gainmap(original, cropped)
        } else {
            Gainmap(cropped).apply {
                original.ratioMin.let { setRatioMin(it[0], it[1], it[2]) }
                original.ratioMax.let { setRatioMax(it[0], it[1], it[2]) }
                original.gamma.let { setGamma(it[0], it[1], it[2]) }
                original.epsilonSdr.let { setEpsilonSdr(it[0], it[1], it[2]) }
                original.epsilonHdr.let { setEpsilonHdr(it[0], it[1], it[2]) }
                minDisplayRatioForHdrTransition = original.minDisplayRatioForHdrTransition
                displayRatioForFullHdr = original.displayRatioForFullHdr
            }
        }
    }
}
