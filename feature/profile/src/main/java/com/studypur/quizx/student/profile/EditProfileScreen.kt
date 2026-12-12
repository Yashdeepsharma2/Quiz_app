package com.studypur.quizx.student.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.data.user.UserRepository
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.LoadingState

/**
 * Edit profile picture + display name. Both writes go through
 * [UserRepository] which the rules already permit (anything except
 * `role` and `activeSessions` is owner-writable).
 *
 * Photo picker uses [ActivityResultContracts.GetContent] with the
 * standard image wildcard MIME so the user gets the system gallery without
 * any extra permission. The Storage upload happens entirely in the
 * VM; this screen only renders state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(
    onBack: () -> Unit,
    viewModel: EditProfileViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val userId = GetSession.getUserId(context).orEmpty()
    LaunchedEffect(userId) { viewModel.load(userId) }
    val state by viewModel.state.collectAsState()
    val showMessage = AppMessage.show()

    LaunchedEffect(state.savedTick) {
        if (state.savedTick > 0) {
            showMessage(context.getString(R.string.edit_profile_saved))
        }
    }
    LaunchedEffect(state.error) {
        state.error?.let {
            showMessage(it)
            viewModel.clearError()
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) viewModel.uploadAvatar(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.edit_profile_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(modifier = Modifier.padding(padding).fillMaxSize()) { LoadingState() }
        } else {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                AvatarSection(
                    avatarUrl = state.user?.avatarUrl.orEmpty(),
                    isUploading = state.isUploadingAvatar,
                    onPickPhoto = { photoLauncher.launch("image/*") }
                )
                DisplayNameSection(
                    draft = state.displayNameDraft,
                    isSaving = state.isSavingName,
                    onChange = viewModel::onDisplayNameChange,
                    onSave = viewModel::saveDisplayName
                )
            }
        }
    }
}

@Composable
private fun AvatarSection(
    avatarUrl: String,
    isUploading: Boolean,
    onPickPhoto: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.edit_profile_avatar_heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .clickable(enabled = !isUploading) { onPickPhoto() },
            contentAlignment = Alignment.Center
        ) {
            if (avatarUrl.isNotBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(112.dp).clip(CircleShape)
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(112.dp).clip(CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            modifier = Modifier.size(72.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (isUploading) {
                CircularProgressIndicator()
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onPickPhoto, enabled = !isUploading) {
            Text(stringResource(
                if (isUploading) R.string.edit_profile_uploading
                else R.string.edit_profile_change_photo
            ))
        }
    }
}

@Composable
private fun DisplayNameSection(
    draft: String,
    isSaving: Boolean,
    onChange: (String) -> Unit,
    onSave: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.edit_profile_display_name_heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = onChange,
            label = { Text(stringResource(R.string.edit_profile_display_name_label)) },
            singleLine = true,
            enabled = !isSaving,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.edit_profile_display_name_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(
                R.string.edit_profile_display_name_count_format,
                draft.length, UserRepository.MAX_DISPLAY_NAME_LEN
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onSave,
            enabled = !isSaving && draft.trim().isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(
                if (isSaving) R.string.edit_profile_saving
                else R.string.edit_profile_save
            ))
        }
    }
}
