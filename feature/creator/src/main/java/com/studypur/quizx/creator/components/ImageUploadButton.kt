package com.studypur.quizx.creator.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.studypur.quizx.media.MediaApi
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@Composable
fun ImageUploadButton(
    testId: String,
    kind: String = "question",
    onBusy: (Boolean) -> Unit = {},
    onImageUploaded: (String) -> Unit
) {
    var isUploading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val showMessage = AppMessage.show()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isUploading = true
            onBusy(true)
            scope.launch {
                try {
                    onImageUploaded(MediaApi.upload(context, uri, kind, testId))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.e("ImageUploadButton", "Image upload failed", e)
                    showMessage(context.getString(com.studypur.quizx.core.ui.R.string.media_error))
                } finally {
                    isUploading = false
                    onBusy(false)
                }
            }
        }
    }

    if (isUploading) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.dp
        )
    } else {
        IconButton(onClick = { launcher.launch("image/*") }) {
            Icon(Icons.Default.Image, contentDescription = "Upload Image")
        }
    }
}

@Composable
fun ThumbnailPicker(kind: String, url: String, onBusy: (Boolean) -> Unit, onChange: (String) -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(com.studypur.quizx.core.ui.R.string.media_thumbnail))
        ImageUploadButton("", kind, onBusy, onChange)
        if (url.isNotBlank()) {
            coil.compose.AsyncImage(url, null, Modifier.size(64.dp))
            androidx.compose.material3.TextButton(onClick = { onChange("") }) { androidx.compose.material3.Text("×") }
        }
    }
}
