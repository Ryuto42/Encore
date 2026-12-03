package com.ryuto.encore.ui.history

import com.ryuto.encore.i18n.tr
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.widget.Toast
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

private const val SHARE_DIR = "shared_cards"
private const val MAX_SIDE_PX = 2160

private val shareLock = Mutex()

/** 連打しても 1 回だけ。前回の共有画像は消してから書く。 */
internal suspend fun shareLayerAsImage(context: Context, layer: GraphicsLayer, title: String, chooserTitle: String) {
    if (!shareLock.tryLock()) return
    try {
        val bitmap = layer.toImageBitmap().asAndroidBitmap()
        val file = withContext(Dispatchers.IO) { writePng(context, bitmap) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, title)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("ShareImage", "share failed", e)
        Toast.makeText(context, tr("画像を作成できませんでした", "Couldn't create the image"), Toast.LENGTH_SHORT).show()
    } finally {
        shareLock.unlock()
    }
}

private fun writePng(context: Context, source: Bitmap): File {
    val bitmaps = mutableListOf(source)
    try {
        var bitmap = source
        if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap = checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false)).also(bitmaps::add)
        }
        val side = max(bitmap.width, bitmap.height)
        if (side > MAX_SIDE_PX) {
            val ratio = MAX_SIDE_PX.toFloat() / side
            bitmap = bitmap.scale((bitmap.width * ratio).roundToInt(), (bitmap.height * ratio).roundToInt()).also(bitmaps::add)
        }
        val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.deleteRecursively() }
        return File(dir, "encore-${System.currentTimeMillis()}.png").also { out ->
            out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    } finally {
        bitmaps.forEach(Bitmap::recycle)
    }
}
