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
import com.google.firebase.storage.FirebaseStorage
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

@Composable
fun ImageUploadButton(
    testId: String,
    onImageUploaded: (String) -> Unit
) {
    var isUploading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val showMessage = AppMessage.show()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isUploading = true
            scope.launch {
                try {
                    val storageRef = FirebaseStorage.getInstance().reference
                        .child("question_images/$testId/${UUID.randomUUID()}")
                    storageRef.putFile(uri).await()
                    val downloadUrl = storageRef.downloadUrl.await().toString()
                    onImageUploaded(downloadUrl)
                } catch (e: Exception) {
                    Logger.e("ImageUploadButton", "Image upload failed", e)
                    showMessage("Image upload failed: ${e.message}")
                } finally {
                    isUploading = false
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
