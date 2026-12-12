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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation

@Composable
fun SecurePdfViewer(contentId: String, pdfUrl: String, localFile: File?, watermarkText: String) {
    com.studypur.quizx.ui.state.SecureScreen()
    val context = LocalContext.current
    var pdfRenderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pageCount by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    // Mutex to ensure thread-safe access to PdfRenderer (only one page can be open at a time)
    val pdfMutex = remember { Mutex() }

    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(contentId, pdfUrl, localFile, retry) {
        isLoading = true
        error = null
        pdfRenderer = null
        var renderer: PdfRenderer? = null
        var temporary: File? = null
        try {
            val opened = withContext(Dispatchers.IO) {
                val file = localFile ?: File.createTempFile("preview_", ".pdf", context.cacheDir).also {
                    temporary = it
                    fetchPdf(contentId, pdfUrl, it)
                }
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    PdfRenderer(descriptor).also { renderer = it }
                } catch (e: Exception) {
                    descriptor.close()
                    throw e
                }
            }
            pdfRenderer = opened
            pageCount = opened.pageCount
            isLoading = false
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = context.getString(R.string.drive_pdf_error)
            isLoading = false
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                pdfMutex.withLock { renderer?.close() }
                temporary?.delete()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (error != null) {
            Column(Modifier.align(Alignment.Center).padding(16.dp)) {
                Text(text = error.orEmpty(), color = Color.Red)
                androidx.compose.material3.TextButton(onClick = { retry++ }) {
                    Text(stringResource(R.string.content_retry))
                }
            }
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
                        renderer.openPage(pageIndex).use { page ->
                            val width = context.resources.displayMetrics.widthPixels.coerceIn(1, 2400)
                            val height = (width.toFloat() / page.width * page.height).toInt().coerceIn(1, 4096)
                            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            image.eraseColor(android.graphics.Color.WHITE)
                            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            image
                        }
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
