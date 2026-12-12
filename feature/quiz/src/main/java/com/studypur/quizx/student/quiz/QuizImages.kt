package com.studypur.quizx.student.quiz

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.creator.questions.Question
import com.studypur.quizx.media.MediaApi
import com.studypur.quizx.ui.state.AppMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun Question.optionImage(label: String) = when (label) {
    "A" -> optionAImageUrl
    "B" -> optionBImageUrl
    "C" -> optionCImageUrl
    "D" -> optionDImageUrl
    else -> ""
}

@Composable
internal fun QuizImage(url: String, label: String) {
    if (url.isNotBlank()) AsyncImage(url, label, Modifier.fillMaxWidth().heightIn(max = 240.dp))
}

@Composable
internal fun PrivateImage(kind: String, scope: String, id: String) {
    val context = LocalContext.current
    val coroutine = rememberCoroutineScope()
    val notify = AppMessage.show()
    var loading by remember(kind, scope, id) { mutableStateOf(false) }
    var request by remember(kind, scope, id) { mutableStateOf<ImageRequest?>(null) }
    if (request != null) {
        AsyncImage(request, stringResource(R.string.media_view), Modifier.fillMaxWidth().heightIn(max = 260.dp),
            onError = { request = null; notify(context.getString(R.string.media_error)) })
    } else TextButton(enabled = !loading, onClick = {
        loading = true
        coroutine.launch {
            try {
                val url = MediaApi.privateUrl(kind, scope, id)
                request = ImageRequest.Builder(context).data(url).diskCachePolicy(CachePolicy.DISABLED)
                    .memoryCachePolicy(CachePolicy.DISABLED).build()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notify(context.getString(R.string.media_error))
            } finally {
                loading = false
            }
        }
    }) { Text(stringResource(R.string.media_view)) }
}

@Composable
internal fun AttachRoomImage(roomId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notify = AppMessage.show()
    var working by remember(roomId) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            working = true
            try {
                MediaApi.upload(context, uri, "chat", roomId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notify(context.getString(R.string.media_error))
            } finally {
                working = false
            }
        }
    }
    TextButton(enabled = !working, onClick = { picker.launch("image/*") }) {
        Text(stringResource(R.string.media_attach))
    }
}
