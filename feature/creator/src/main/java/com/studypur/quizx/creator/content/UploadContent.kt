package com.studypur.quizx.creator.content

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.AppMessage
import java.util.UUID

private data class TypeOption(
    val type: ContentType,
    val label: String,
    val icon: ImageVector
)

private val UploadTypeOptions = listOf(
    TypeOption(ContentType.PDF, "PDF", Icons.Filled.PictureAsPdf),
    TypeOption(ContentType.VIDEO, "Video", Icons.Filled.PlayCircle),
    TypeOption(ContentType.TEXT, "Text", Icons.Filled.TextFields),
    TypeOption(ContentType.LIVE, "Live", Icons.Filled.LiveTv)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadContent(
    chapterId: String,
    onContentUploaded: () -> Unit,
    viewModel: UploadContentViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val vmState by viewModel.state.collectAsState()

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(ContentType.TEXT) }
    var fileUrl by remember { mutableStateOf("") }
    var videoUrl by remember { mutableStateOf("") }
    var drmLicenseUrl by remember { mutableStateOf("") }
    var textData by remember { mutableStateOf("") }
    var channelName by remember { mutableStateOf("") }
    var isFreePreview by remember { mutableStateOf(false) }
    val isSaving = vmState.isSaving

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Type",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.Start)
        )
        Spacer(modifier = Modifier.height(8.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            UploadTypeOptions.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = selectedType == option.type,
                    onClick = { selectedType = option.type },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = UploadTypeOptions.size),
                    icon = { Icon(option.icon, contentDescription = null) }
                ) {
                    Text(option.label)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        when (selectedType) {
            ContentType.PDF -> OutlinedTextField(
                value = fileUrl,
                onValueChange = { fileUrl = it },
                label = { Text("PDF URL") },
                supportingText = { Text("Direct link to the .pdf hosted in Storage or CDN") },
                modifier = Modifier.fillMaxWidth()
            )
            ContentType.VIDEO -> Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = videoUrl,
                    onValueChange = { videoUrl = it },
                    label = { Text("Video URL") },
                    supportingText = { Text(".m3u8 / .mpd / .mp4 link") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = drmLicenseUrl,
                    onValueChange = { drmLicenseUrl = it },
                    label = { Text("DRM License URL (optional)") },
                    supportingText = { Text("Required for Widevine-protected DASH streams") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            ContentType.TEXT -> OutlinedTextField(
                value = textData,
                onValueChange = { textData = it },
                label = { Text("Body text") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp)
            )
            ContentType.LIVE -> OutlinedTextField(
                value = channelName,
                onValueChange = { channelName = it },
                label = { Text("Agora channel name") },
                supportingText = { Text("e.g. maths-live-101 (alphanumeric)") },
                modifier = Modifier.fillMaxWidth()
            )
            ContentType.UNKNOWN -> Unit // Unreachable from segmented options.
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Checkbox(checked = isFreePreview, onCheckedChange = { isFreePreview = it })
            Text("Free preview")
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                val userId = GetSession.getUserId(context) ?: return@Button
                val validation = validatePayload(selectedType, fileUrl, videoUrl, textData, channelName)
                if (validation != null) {
                    showMessage(validation)
                    return@Button
                }
                val contentId = UUID.randomUUID().toString()
                val content = Content(
                    contentId = contentId,
                    chapterId = chapterId,
                    type = selectedType.name,
                    title = title.trim(),
                    description = description.trim(),
                    fileUrl = if (selectedType == ContentType.PDF) fileUrl.trim() else "",
                    videoUrl = when (selectedType) {
                        ContentType.VIDEO -> videoUrl.trim()
                        ContentType.LIVE -> channelName.trim()
                        else -> ""
                    },
                    drmLicenseUrl = if (selectedType == ContentType.VIDEO) drmLicenseUrl.trim() else "",
                    textData = if (selectedType == ContentType.TEXT) textData else "",
                    isFreePreview = isFreePreview,
                    createdBy = userId
                )

                viewModel.upload(
                    content = content,
                    onSaved = onContentUploaded,
                    onError = { e ->
                        showMessage("Upload failed: ${e.message}")
                    }
                )
            },
            enabled = !isSaving && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSaving) "Saving..." else "Upload Content")
        }
    }
}

private fun validatePayload(
    type: ContentType,
    fileUrl: String,
    videoUrl: String,
    textData: String,
    channelName: String
): String? = when (type) {
    ContentType.PDF -> if (fileUrl.isBlank()) "Add a PDF URL." else null
    ContentType.VIDEO -> if (videoUrl.isBlank()) "Add a Video URL." else null
    ContentType.TEXT -> if (textData.isBlank()) "Add some body text." else null
    ContentType.LIVE -> {
        val cleaned = channelName.trim()
        when {
            cleaned.isBlank() -> "Add an Agora channel name."
            !cleaned.matches(Regex("[A-Za-z0-9_-]+")) -> "Channel name must be alphanumeric (dashes/underscores allowed)."
            else -> null
        }
    }
    ContentType.UNKNOWN -> "Pick a content type."
}
