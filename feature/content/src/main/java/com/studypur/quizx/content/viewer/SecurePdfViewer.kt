package com.studypur.quizx.content.viewer

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.studypur.quizx.common.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.net.URL

@Composable
fun SecurePdfViewer(pdfUrl: String, localFile: File?, watermarkText: String) {
    com.studypur.quizx.ui.state.SecureScreen()
    val context = LocalContext.current
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    // Mutex to ensure thread-safe access to PdfRenderer (only one page can be open at a time)
    val pdfMutex = remember { Mutex() }

    LaunchedEffect(pdfUrl, localFile) {
        withContext(Dispatchers.IO) {
            try {
                val file = localFile ?: run {
                    // Download to temp file if not local
                    val tempFile = File.createTempFile("temp_pdf", ".pdf", context.cacheDir)
                    URL(pdfUrl).openStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    tempFile
                }

                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(descriptor)
                pdfRenderer = renderer
                pageCount = renderer.pageCount
            } catch (e: Exception) {
                Logger.e("SecurePdfViewer", "PDF render failed", e)
                error = e.localizedMessage ?: "Failed to load PDF"
            } finally {
                isLoading = false
            }
        }
    }

    DisposableEffect(pdfRenderer) {
        onDispose {
            pdfRenderer?.close()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (error != null) {
            Text(text = "Error: $error", color = Color.Red, modifier = Modifier.align(Alignment.Center))
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(pageCount) { index ->
                    PdfPage(pdfRenderer = pdfRenderer, pageIndex = index, mutex = pdfMutex)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            // Add piracy protection watermark
            DynamicWatermark(watermarkText = watermarkText)
        }
    }
}

@Composable
fun PdfPage(pdfRenderer: PdfRenderer?, pageIndex: Int, mutex: Mutex) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(pdfRenderer, pageIndex) {
        withContext(Dispatchers.IO) {
            pdfRenderer?.let { renderer ->
                try {
                    val b = mutex.withLock {
                        val page = renderer.openPage(pageIndex)
                        // Render at high resolution
                        val w = context.resources.displayMetrics.widthPixels
                        val h = (w.toFloat() / page.width * page.height).toInt()
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        // Fill white background before rendering
                        val canvas = android.graphics.Canvas(bmp)
                        canvas.drawColor(android.graphics.Color.WHITE)
                        canvas.drawBitmap(bmp, 0f, 0f, null)

                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bmp
                    }
                    bitmap = b
                } catch (e: Exception) {
                    com.studypur.quizx.common.Logger.e("SecurePdfViewer", "render failed", e)
                }
            }
        }
    }

    // Capture the snapshot once so the smart-cast survives the
    // multiple uses below; reading `bitmap` directly inside the
    // composable would force `!!` because Compose's State<Bitmap?>
    // delegate doesn't allow smart-casting through its property.
    val frame = bitmap
    val ratio = if (frame != null) frame.width.toFloat() / frame.height else 0.7f
    Box(modifier = Modifier.fillMaxWidth().aspectRatio(ratio)) {
        if (frame != null) {
            Image(
                bitmap = frame.asImageBitmap(),
                contentDescription = "PDF Page $pageIndex",
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }
    }
}
