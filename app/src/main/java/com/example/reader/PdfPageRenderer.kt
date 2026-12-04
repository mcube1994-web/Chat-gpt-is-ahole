package com.example.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class PdfOpenResult(
  val pageCount: Int,
  val errorMessage: String? = null,
)

class PdfPageRenderer(private val file: File) {
  private var descriptor: ParcelFileDescriptor? = null
  private var renderer: PdfRenderer? = null
  private val mutex = Mutex()

  suspend fun openAndGetPageCount(): Int = openDetailed().pageCount

  suspend fun openDetailed(): PdfOpenResult =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        closeInternal()
        if (!file.exists() || file.length() == 0L) {
          return@withContext PdfOpenResult(0, "PDF file is missing or empty.")
        }
        runCatching {
          val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
          val r = PdfRenderer(pfd)
          descriptor = pfd
          renderer = r
          if (r.pageCount <= 0) {
            PdfOpenResult(0, "This PDF contains zero renderable pages.")
          } else {
            PdfOpenResult(r.pageCount)
          }
        }.getOrElse { err ->
          closeInternal()
          PdfOpenResult(0, "Cannot open PDF (${err.localizedMessage ?: "corrupt or password-protected"}). Try downloading an EPUB/TXT edition or another file.")
        }
      }
    }

  suspend fun renderPage(pageIndex: Int, targetWidthPx: Int = 1080): Bitmap? =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        val r = renderer ?: return@withContext null
        if (pageIndex < 0 || pageIndex >= r.pageCount) return@withContext null
        runCatching {
          r.openPage(pageIndex).use { page ->
            val aspect = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
            val width = targetWidthPx.coerceIn(480, 1440)
            val height = (width * aspect).toInt().coerceAtLeast(100)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
          }
        }.getOrNull()
      }
    }

  private fun closeInternal() {
    runCatching { renderer?.close() }
    runCatching { descriptor?.close() }
    renderer = null
    descriptor = null
  }

  suspend fun close() =
    withContext(Dispatchers.IO) {
      mutex.withLock { closeInternal() }
    }
}
