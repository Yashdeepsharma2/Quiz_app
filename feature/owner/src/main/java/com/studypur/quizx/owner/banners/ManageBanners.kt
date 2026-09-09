package com.studypur.quizx.owner.banners

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.google.firebase.storage.FirebaseStorage
import com.studypur.quizx.banner.HomepageBanner
import com.studypur.quizx.common.Logger
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Owner admin surface for "Homepage Banner Management" + "Promo Banner
 * Image Upload" (phrase 51 items 1 & 2). Each row is a [HomepageBanner]
 * stored in Firestore `homepage_banners`; the promo image bytes live in
 * Cloud Storage at `homepage_banners/{bannerId}.jpg` (public read so the
 * student home + public homepage can load it; write is OWNER-only via
 * `storage.rules`).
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
    val isLoading = state.isLoading
    // Non-null while the create/edit dialog is open. A freshly created row
    // carries a pre-generated bannerId so the storage object path is stable.
    var draft by remember { mutableStateOf<HomepageBanner?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manage Homepage Banners", fontWeight = FontWeight.Bold) },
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
                isLoading -> LoadingState()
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
                                onDelete = { viewModel.delete(banner.bannerId) }
                            )
                        }
                    }
                }
            }

            draft?.let { active ->
                BannerEditorDialog(
                    isNew = active.createdAt == 0L,
                    initial = active,
                    onDismiss = { draft = null },
                    onSaved = { saved ->
                        viewModel.save(saved) { draft = null }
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
            Text("Active", style = MaterialTheme.typography.labelMedium)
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
    val dest = when (banner.linkType) {
        HomepageBanner.LINK_BATCH -> "Batch"
        HomepageBanner.LINK_TEST -> "Test"
        HomepageBanner.LINK_URL -> "URL"
        else -> "No link"
    }
    val window = buildString {
        if (banner.startsAt > 0L || banner.endsAt > 0L) {
            append(" · scheduled")
        }
    }
    return "Opens: $dest$window"
}

/**
 * Create / edit dialog. Handles the promo image pick + Cloud Storage
 * upload (item 2 of the phrase) and the scheduling window.
 */
@Composable
private fun BannerEditorDialog(
    isNew: Boolean,
    initial: HomepageBanner,
    onDismiss: () -> Unit,
    onSaved: (HomepageBanner) -> Unit
) {
    val scope = rememberCoroutineScope()
    val showMessage = AppMessage.show()

    var title by remember { mutableStateOf(initial.title) }
    var subtitle by remember { mutableStateOf(initial.subtitle) }
    var imageUrl by remember { mutableStateOf(initial.imageUrl) }
    var linkType by remember { mutableStateOf(initial.linkType) }
    var linkValue by remember { mutableStateOf(initial.linkValue) }
    var isActive by remember { mutableStateOf(initial.isActive) }
    var startsDays by remember { mutableStateOf("0") }
    var endsDays by remember { mutableStateOf("0") }
    var uploading by remember { mutableStateOf(false) }

    // Re-seed schedule fields when editing an already-scheduled banner.
    LaunchedEffect(initial) {
        startsDays = if (initial.startsAt > 0L)
            ((initial.startsAt - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0L).toString()
        else "0"
        endsDays = if (initial.endsAt > 0L)
            ((initial.endsAt - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0L).toString()
        else "0"
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        uploading = true
        scope.launch {
            try {
                // Stable object path per banner id; re-uploading on edit
                // simply overwrites the old image.
                val ref = FirebaseStorage.getInstance().reference
                    .child("homepage_banners/${initial.bannerId}.jpg")
                ref.putFile(uri).await()
                imageUrl = ref.downloadUrl.await().toString()
            } catch (e: Exception) {
                Logger.e("ManageBanners", "image upload failed", e)
                showMessage("Image upload failed: ${e.message}")
            } finally {
                uploading = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New Banner" else "Edit Banner") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (optional overlay)") },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = subtitle,
                    onValueChange = { subtitle = it },
                    label = { Text("Subtitle (optional)") },
                    minLines = 2
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text("Link destination", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf(
                        HomepageBanner.LINK_NONE to "None",
                        HomepageBanner.LINK_BATCH to "Batch",
                        HomepageBanner.LINK_TEST to "Test",
                        HomepageBanner.LINK_URL to "URL"
                    ).forEach { (value, label) ->
                        RadioButton(selected = linkType == value, onClick = { linkType = value })
                        Text(label)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                }
                if (linkType != HomepageBanner.LINK_NONE) {
                    OutlinedTextField(
                        value = linkValue,
                        onValueChange = { linkValue = it },
                        label = {
                            Text(
                                when (linkType) {
                                    HomepageBanner.LINK_BATCH -> "Batch ID"
                                    HomepageBanner.LINK_TEST -> "Test ID"
                                    else -> "https:// URL"
                                }
                            )
                        },
                        singleLine = true
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Active", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(checked = isActive, onCheckedChange = { isActive = it })
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Scheduling (0 = now / never ends)", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startsDays,
                        onValueChange = { startsDays = it.filter { c -> c.isDigit() } },
                        label = { Text("Start in days") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endsDays,
                        onValueChange = { endsDays = it.filter { c -> c.isDigit() } },
                        label = { Text("End after days") },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Promo image", style = MaterialTheme.typography.labelLarge)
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
                enabled = imageUrl.isNotBlank() && !uploading &&
                    (linkType == HomepageBanner.LINK_NONE || linkValue.isNotBlank()),
                onClick = {
                    val startDays = startsDays.toLongOrNull() ?: 0L
                    val endDays = endsDays.toLongOrNull() ?: 0L
                    val now = System.currentTimeMillis()
                    val banner = initial.copy(
                        bannerId = initial.bannerId.ifBlank { UUID.randomUUID().toString() },
                        title = title.trim(),
                        subtitle = subtitle.trim(),
                        imageUrl = imageUrl,
                        linkType = linkType,
                        linkValue = linkValue.trim(),
                        isActive = isActive,
                        startsAt = if (startDays > 0L) now + startDays * 86_400_000L else 0L,
                        endsAt = if (endDays > 0L) now + endDays * 86_400_000L else 0L
                    )
                    onSaved(banner)
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
