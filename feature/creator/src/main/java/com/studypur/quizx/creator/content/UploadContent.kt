package com.studypur.quizx.creator.content

import com.studypur.quizx.creator.components.ThumbnailPicker
import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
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

    var thumbnailUrl by remember { mutableStateOf("") }
    var uploadingCover by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(ContentType.TEXT) }
    var fileUrl by remember { mutableStateOf("") }
    var videoUrl by remember { mutableStateOf("") }
    var drmLicenseUrl by remember { mutableStateOf("") }
    var textData by remember { mutableStateOf("") }
    var youtube by remember { mutableStateOf(true) }
    var liveUrl by remember { mutableStateOf("") }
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
        ThumbnailPicker("materialThumbnail", thumbnailUrl, { uploadingCover = it }) { thumbnailUrl = it }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.ui_title)) },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(stringResource(R.string.ui_description)) },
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
                singleLine = true,
                isError = fileUrl.isNotBlank() && DrivePdf.downloadUrl(fileUrl) == null,
                onValueChange = { fileUrl = it },
                label = { Text(stringResource(R.string.drive_pdf_label)) },
                supportingText = { Text(stringResource(R.string.drive_pdf_hint)) },
                modifier = Modifier.fillMaxWidth()
            )
            ContentType.VIDEO -> Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = videoUrl,
                    onValueChange = { videoUrl = it },
                    label = { Text(stringResource(R.string.ui_video_url)) },
                    supportingText = { Text(stringResource(R.string.ui_m3u8_mpd_mp4_link)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = drmLicenseUrl,
                    onValueChange = { drmLicenseUrl = it },
                    label = { Text(stringResource(R.string.ui_drm_license_url_optional)) },
                    supportingText = { Text(stringResource(R.string.ui_required_for_widevine_protected_dash_streams)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            ContentType.TEXT -> OutlinedTextField(
                value = textData,
                onValueChange = { textData = it },
                label = { Text(stringResource(R.string.ui_body_text)) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp)
            )
            ContentType.LIVE -> Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = youtube, onClick = { youtube = true }, label = { Text("YouTube Live") })
                    FilterChip(selected = !youtube, onClick = { youtube = false }, label = { Text("Agora") })
                }
                if (youtube) {
                    OutlinedTextField(
                        value = liveUrl,
                        onValueChange = { liveUrl = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.youtube_link)) },
                        supportingText = { Text(stringResource(R.string.youtube_hint)) },
                        isError = liveUrl.isNotBlank() && YouTubeLive.videoId(liveUrl) == null,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = channelName,
                        onValueChange = { channelName = it },
                        label = { Text(stringResource(R.string.ui_agora_channel_name)) },
                        supportingText = { Text(stringResource(R.string.ui_e_g_maths_live_101_alphanumeric)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            ContentType.UNKNOWN -> Unit // Unreachable from segmented options.
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Checkbox(checked = isFreePreview, onCheckedChange = { isFreePreview = it })
            Text(stringResource(R.string.ui_free_preview))
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                val userId = GetSession.getUserId(context) ?: return@Button
                if (selectedType == ContentType.PDF && DrivePdf.downloadUrl(fileUrl) == null) {
                    showMessage(context.getString(R.string.drive_pdf_invalid))
                    return@Button
                }
                val youtubeId = if (selectedType == ContentType.LIVE && youtube) {
                    YouTubeLive.videoId(liveUrl) ?: run {
                        showMessage(context.getString(R.string.youtube_invalid))
                        return@Button
                    }
                } else null
                val validation = if (youtubeId != null) null else validatePayload(selectedType, fileUrl, videoUrl, textData, channelName)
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
                    thumbnailUrl = thumbnailUrl,
                    description = description.trim(),
                    fileUrl = if (selectedType == ContentType.PDF) fileUrl.trim() else "",
                    videoUrl = when (selectedType) {
                        ContentType.VIDEO -> videoUrl.trim()
                        ContentType.LIVE -> youtubeId?.let { YouTubeLive.watchUrl(it) } ?: channelName.trim()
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
            enabled = !uploadingCover && !isSaving && title.isNotBlank(),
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
