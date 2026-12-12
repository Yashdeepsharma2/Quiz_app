package com.studypur.quizx.owner.banners

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.studypur.quizx.banner.HomepageBanner
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val MAX_BANNER_IMAGE_BYTES = 10L * 1024L * 1024L
private const val MILLIS_PER_DAY = 86_400_000L
private const val MAX_SCHEDULE_DAYS = 3650L

/**
 * Owner-only admin surface for homepage banners. Metadata is stored in
 * Firestore `homepage_banners`; image bytes are uploaded to Cloud Storage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageBanners(
    onBackClick: () -> Unit,
    viewModel: ManageBannersViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) { viewModel.load() }
    val state by viewModel.state.collectAsState()
    val banners = state.banners
    val showMessage = AppMessage.show()
    val showError = AppMessage.showError()
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<HomepageBanner?>(null) }
    var pendingDelete by remember { mutableStateOf<HomepageBanner?>(null) }

    LaunchedEffect(state.error) {
        state.error?.let { error ->
            showError(error.message?.takeIf(String::isNotBlank) ?: "Homepage banner operation failed.")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ui_manage_homepage_banners), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                draft = HomepageBanner(bannerId = UUID.randomUUID().toString())
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Create banner")
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isLoading -> LoadingState()
                state.error != null && banners.isEmpty() -> ErrorState(
                    title = "Couldn't load banners",
                    description = state.error?.message,
                    onRetry = { viewModel.load() }
                )
                banners.isEmpty() -> EmptyState(
                    title = "No banners yet",
                    description = "Tap + to upload your first homepage promo banner."
                )
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(banners, key = { it.bannerId }) { banner ->
                            val index = banners.indexOfFirst { it.bannerId == banner.bannerId }
                            BannerCard(
                                banner = banner,
                                canMoveUp = index > 0,
                                canMoveDown = index < banners.size - 1,
                                onMove = { up -> viewModel.move(banner.bannerId, up) },
                                onToggle = { viewModel.toggleActive(banner.bannerId, banner.isActive) },
                                onEdit = { draft = banner },
                                onDelete = { pendingDelete = banner }
                            )
                        }
                    }
                }
            }

            draft?.let { active ->
                key(active.bannerId) {
                    BannerEditorDialog(
                        isNew = active.createdAt == 0L,
                        initial = active,
                        onDismiss = { draft = null },
                        onSaved = { saved, onError ->
                            viewModel.save(
                                banner = saved,
                                onDone = {
                                    draft = null
                                    if (active.imageUrl.isNotBlank() && active.imageUrl != saved.imageUrl) {
                                        scope.launch {
                                            runCatching { deleteBannerImage(active.imageUrl) }
                                                .onFailure { error ->
                                                    Logger.w("ManageBanners", "old image cleanup failed", error)
                                                    showError("Banner saved, but the previous image could not be removed.")
                                                }
                                        }
                                    }
                                },
                                onError = onError
                            )
                        }
                    )
                }
            }

            pendingDelete?.let { banner ->
                AlertDialog(
                    onDismissRequest = { pendingDelete = null },
                    title = { Text(stringResource(R.string.ui_delete_homepage_banner_confirm)) },
                    text = { Text("\"${banner.title.ifBlank { "Untitled banner" }}\" will be removed from the homepage.") },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.delete(
                                bannerId = banner.bannerId,
                                onDone = {
                                    pendingDelete = null
                                    scope.launch {
                                        if (banner.imageUrl.isNotBlank()) {
                                            try {
                                                deleteBannerImage(banner.imageUrl)
                                            } catch (e: Exception) {
                                                // The Firestore row has already been removed. Surface
                                                // cleanup failure so the owner can remove an orphaned
                                                // Storage object manually if necessary.
                                                Logger.w("ManageBanners", "image cleanup failed", e)
                                                showError("Banner deleted, but its image could not be removed.")
                                                return@launch
                                            }
                                        }
                                        showMessage("Banner deleted.")
                                    }
                                },
                                onError = { pendingDelete = null }
                            )
                        }) {
                            Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.quiz_cancel)) }
                    }
                )
            }
        }
    }
}

@Composable
private fun BannerCard(
    banner: HomepageBanner,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Boolean) -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (banner.isActive)
                MaterialTheme.colorScheme.surfaceVariant
            else
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = banner.imageUrl,
                contentDescription = banner.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 88.dp, height = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = banner.title.ifBlank { "(untitled)" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (banner.subtitle.isNotBlank()) {
                    Text(
                        text = banner.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = linkDescription(banner),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.subscriptions_active_label), style = MaterialTheme.typography.labelMedium)
            Switch(checked = banner.isActive, onCheckedChange = { onToggle() })
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = { onMove(true) }, enabled = canMoveUp) {
                Text("▲", style = MaterialTheme.typography.titleMedium)
            }
            IconButton(onClick = { onMove(false) }, enabled = canMoveDown) {
                Text("▼", style = MaterialTheme.typography.titleMedium)
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun linkDescription(banner: HomepageBanner): String {
    val destination = when (banner.linkType) {
        HomepageBanner.LINK_BATCH -> "Batch"
        HomepageBanner.LINK_TEST -> "Test"
        HomepageBanner.LINK_URL -> "Website"
        else -> "No link"
    }
    val window = if (banner.startsAt > 0L || banner.endsAt > 0L) " · scheduled" else ""
    return "Opens: $destination$window"
}

/** Create/edit dialog including validated image upload and scheduling. */
@Composable
private fun BannerEditorDialog(
    isNew: Boolean,
    initial: HomepageBanner,
    onDismiss: () -> Unit,
    onSaved: (HomepageBanner, onError: (Throwable) -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val showError = AppMessage.showError()

    var title by remember(initial.bannerId) { mutableStateOf(initial.title) }
    var subtitle by remember(initial.bannerId) { mutableStateOf(initial.subtitle) }
    var imageUrl by remember(initial.bannerId) { mutableStateOf(initial.imageUrl) }
    var linkType by remember(initial.bannerId) { mutableStateOf(initial.linkType) }
    var linkValue by remember(initial.bannerId) { mutableStateOf(initial.linkValue) }
    var isActive by remember(initial.bannerId) { mutableStateOf(initial.isActive) }
    var startsDays by remember(initial.bannerId) {
        mutableStateOf(daysFromNow(initial.startsAt, System.currentTimeMillis()))
    }
    var endsDays by remember(initial.bannerId) {
        mutableStateOf(daysFromNow(initial.endsAt, System.currentTimeMillis()))
    }
    var startsDaysChanged by remember(initial.bannerId) { mutableStateOf(false) }
    var endsDaysChanged by remember(initial.bannerId) { mutableStateOf(false) }
    var uploading by remember(initial.bannerId) { mutableStateOf(false) }
    var saving by remember(initial.bannerId) { mutableStateOf(false) }
    var cleaningUp by remember(initial.bannerId) { mutableStateOf(false) }
    var temporaryImageUrl by remember(initial.bannerId) { mutableStateOf<String?>(null) }

    fun dismissEditor() {
        if (uploading || saving || cleaningUp) return
        val uncommittedImage = temporaryImageUrl
        if (uncommittedImage.isNullOrBlank()) {
            onDismiss()
            return
        }
        cleaningUp = true
        scope.launch {
            runCatching { deleteBannerImage(uncommittedImage) }
                .onFailure { error -> Logger.w("ManageBanners", "discarded image cleanup failed", error) }
            // Keep the dialog in composition until the best-effort cleanup
            // completes; otherwise rememberCoroutineScope is cancelled.
            onDismiss()
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                val contentType = context.contentResolver.getType(uri)?.lowercase()
                if (contentType == null || !contentType.startsWith("image/")) {
                    showError("Choose a valid image file.")
                    return@launch
                }
                val fileSize = runCatching {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
                }.getOrNull() ?: -1L
                if (fileSize >= MAX_BANNER_IMAGE_BYTES) {
                    showError("Choose an image smaller than 10 MB.")
                    return@launch
                }

                // Setting metadata explicitly is important: Storage rules
                // reject uploads without an image/* content type.
                val metadata = StorageMetadata.Builder()
                    .setContentType(contentType)
                    .build()
                val extension = contentType.substringAfter('/').substringBefore(';')
                    .lowercase().filter(Char::isLetterOrDigit).take(10).ifBlank { "img" }
                val ref = FirebaseStorage.getInstance().reference
                    .child("homepage_banners/${initial.bannerId}_${UUID.randomUUID()}.$extension")
                ref.putFile(uri, metadata).await()
                val previousTemporaryImage = temporaryImageUrl
                imageUrl = ref.downloadUrl.await().toString()
                temporaryImageUrl = imageUrl
                if (!previousTemporaryImage.isNullOrBlank()) {
                    runCatching { deleteBannerImage(previousTemporaryImage) }
                        .onFailure { error -> Logger.w("ManageBanners", "replaced temporary image cleanup failed", error) }
                }
            } catch (e: Exception) {
                Logger.e("ManageBanners", "image upload failed", e)
                showError("Image upload failed: ${e.message ?: "please try again."}")
            } finally {
                uploading = false
            }
        }
    }

    val now = System.currentTimeMillis()
    val startDaysValue = startsDays.toLongOrNull()
    val endDaysValue = endsDays.toLongOrNull()
    val daysValid = startDaysValue != null && endDaysValue != null &&
        startDaysValue in 0..MAX_SCHEDULE_DAYS && endDaysValue in 0..MAX_SCHEDULE_DAYS
    val startsAt = if (startsDaysChanged && startDaysValue != null) scheduleTimestamp(now, startDaysValue) else initial.startsAt
    val endsAt = if (endsDaysChanged && endDaysValue != null) scheduleTimestamp(now, endDaysValue) else initial.endsAt
    val scheduleError = when {
        !daysValid -> "Enter a number of days from 0 to 3650."
        startsAt > 0L && endsAt > 0L && endsAt <= startsAt -> "The end must be after the start."
        else -> null
    }
    val destinationError = when (linkType) {
        HomepageBanner.LINK_BATCH, HomepageBanner.LINK_TEST ->
            if (!isValidResourceId(linkValue)) "Enter a valid ${if (linkType == HomepageBanner.LINK_BATCH) "batch" else "test"} ID." else null
        HomepageBanner.LINK_URL -> if (!isValidHttpsUrl(linkValue)) "Enter a complete HTTPS URL." else null
        HomepageBanner.LINK_NONE -> null
        else -> "Choose a valid destination."
    }

    AlertDialog(
        onDismissRequest = { dismissEditor() },
        title = { Text(if (isNew) "New Banner" else "Edit Banner") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text(stringResource(R.string.ui_title_optional_overlay)) },
                    supportingText = { Text("${title.length}/120") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it.take(240) },
                    label = { Text(stringResource(R.string.ui_subtitle_optional)) },
                    supportingText = { Text("${subtitle.length}/240") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.ui_link_destination), style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf(
                        HomepageBanner.LINK_NONE to "None",
                        HomepageBanner.LINK_BATCH to "Batch",
                        HomepageBanner.LINK_TEST to "Test",
                        HomepageBanner.LINK_URL to "Website"
                    ).forEach { (value, label) ->
                        RadioButton(selected = linkType == value, onClick = { linkType = value })
                        Text(label, style = MaterialTheme.typography.labelSmall)
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                }
                if (linkType != HomepageBanner.LINK_NONE) {
                    OutlinedTextField(
                        value = linkValue,
                        onValueChange = { linkValue = it.take(2048) },
                        label = {
                            Text(when (linkType) {
                                HomepageBanner.LINK_BATCH -> "Batch ID"
                                HomepageBanner.LINK_TEST -> "Test ID"
                                else -> "HTTPS URL"
                            })
                        },
                        singleLine = true,
                        isError = destinationError != null,
                        supportingText = { destinationError?.let { message -> Text(message) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.subscriptions_active_label), style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.ui_schedule_0_immediate_no_end), style = MaterialTheme.typography.labelLarge)
                Text(
                    "Changing a value counts from today; untouched values keep their original date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startsDays,
                        onValueChange = {
                            startsDays = it.filter(Char::isDigit).take(4)
                            startsDaysChanged = true
                        },
                        label = { Text(stringResource(R.string.ui_start_in_days)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endsDays,
                        onValueChange = {
                            endsDays = it.filter(Char::isDigit).take(4)
                            endsDaysChanged = true
                        },
                        label = { Text(stringResource(R.string.ui_end_in_days)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (scheduleError != null) {
                    Text(
                        scheduleError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (initial.endsAt > 0L && initial.endsAt < now && !endsDaysChanged) {
                    Text(
                        "This banner's existing end date has passed. Update the value to change it.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(stringResource(R.string.ui_promo_image), style = MaterialTheme.typography.labelLarge)
                if (uploading) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 8.dp))
                } else {
                    OutlinedButton(onClick = { picker.launch("image/*") }) {
                        Text(if (imageUrl.isBlank()) "Upload Image" else "Replace Image")
                    }
                    if (imageUrl.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = "Selected banner image",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = imageUrl.isNotBlank() && !uploading && !saving && !cleaningUp &&
                    destinationError == null && scheduleError == null,
                onClick = {
                    val banner = initial.copy(
                        bannerId = initial.bannerId.ifBlank { UUID.randomUUID().toString() },
                        title = title.trim(),
                        subtitle = subtitle.trim(),
                        imageUrl = imageUrl,
                        linkType = linkType,
                        linkValue = if (linkType == HomepageBanner.LINK_NONE) "" else linkValue.trim(),
                        isActive = isActive,
                        startsAt = startsAt,
                        endsAt = endsAt
                    )
                    saving = true
                    onSaved(banner) {
                        saving = false
                    }
                }
            ) {
                if (saving) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(if (saving) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = { dismissEditor() }, enabled = !uploading && !saving && !cleaningUp) {
                Text(if (cleaningUp) "Discarding…" else "Cancel")
            }
        }
    )
}

private fun daysFromNow(timestamp: Long, now: Long): String {
    if (timestamp <= now) return "0"
    val days = kotlin.math.ceil((timestamp - now).toDouble() / MILLIS_PER_DAY)
        .toLong()
        .coerceIn(1L, MAX_SCHEDULE_DAYS)
    return days.toString()
}

private fun scheduleTimestamp(now: Long, days: Long): Long =
    if (days <= 0L) 0L else now + days * MILLIS_PER_DAY

private fun isValidResourceId(value: String): Boolean =
    value.trim().matches(Regex("[A-Za-z0-9_.-]{1,128}"))

private fun isValidHttpsUrl(value: String): Boolean = runCatching {
    val uri = URI(value.trim())
    uri.scheme.equals("https", ignoreCase = true) &&
        !uri.host.isNullOrBlank() && uri.userInfo == null
}.getOrDefault(false)

private suspend fun deleteBannerImage(imageUrl: String) {
    if (imageUrl.isBlank()) return
    FirebaseStorage.getInstance().getReferenceFromUrl(imageUrl).delete().await()
}
