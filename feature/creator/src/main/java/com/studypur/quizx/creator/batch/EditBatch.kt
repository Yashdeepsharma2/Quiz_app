package com.studypur.quizx.creator.batch

import com.studypur.quizx.creator.components.ThumbnailPicker
import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.EmptyState
import com.studypur.quizx.ui.state.ErrorState
import com.studypur.quizx.ui.state.LoadingState

/**
 * Mirror of [CreateBatch] but pre-loads the existing doc and writes back
 * via [BatchRepository.upsertBatch] (the rules already gate the update to
 * `resource.data.createdBy == request.auth.uid` so the client doesn't
 * have to re-check).
 *
 * Search-related denormalised fields (`title_lowercase`, `examName_lowercase`,
 * `state_lowercase`, `keywords`) are recomputed by [CreateBatchViewModel.submit]
 * so search results stay accurate after edits.
 */
@Composable
fun EditBatch(
    batchId: String,
    onBatchUpdated: () -> Unit,
    loadVm: EditBatchViewModel = hiltViewModel(),
    saveVm: CreateBatchViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    LaunchedEffect(batchId) { loadVm.load(batchId) }
    val loadState by loadVm.state.collectAsState()
    val saveState by saveVm.state.collectAsState()

    when {
        loadState.isLoading -> LoadingState()
        loadState.loadError != null -> ErrorState(
            title = "Couldn't load batch",
            description = loadState.loadError?.message,
            onRetry = { loadVm.load(batchId) }
        )
        loadState.batch == null -> EmptyState(
            title = "Batch not found",
            description = "This batch may have been removed."
        )
        else -> EditBatchForm(
            // The `loadState.batch == null` branch above means we
            // know it's non-null here at runtime, but the compiler
            // can't smart-cast across two property accesses on
            // `loadState`. requireNotNull surfaces as a clear
            // IllegalStateException if our invariant is ever broken.
            batch = requireNotNull(loadState.batch),
            isSaving = saveState.isSaving,
            saveError = saveState.error?.message,
            onSave = { title, thumbnailUrl, desc, st, exam, price, disc, isDemo ->
                val userId = GetSession.getUserId(context) ?: return@EditBatchForm
                saveVm.submit(
                    creatorId = userId,
                    existingBatchId = batchId,
                    title = title,
                    thumbnailUrl = thumbnailUrl,
                    description = desc,
                    stateField = st,
                    examName = exam,
                    price = price,
                    discountedPrice = disc,
                    isDemo = isDemo,
                    onSaved = onBatchUpdated,
                    onError = { /* state.error already populated */ }
                )
            }
        )
    }
}

@Composable
private fun EditBatchForm(
    batch: Batch,
    isSaving: Boolean,
    saveError: String?,
    onSave: (
        title: String,
        thumbnailUrl: String,
        description: String,
        state: String,
        examName: String,
        price: Double,
        discountedPrice: Double,
        isDemo: Boolean
    ) -> Unit
) {
    var thumbnailUrl by remember { mutableStateOf(batch.thumbnailUrl) }
    var uploadingCover by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(batch.title) }
    var description by remember { mutableStateOf(batch.description) }
    var state by remember { mutableStateOf(batch.state) }
    var examName by remember { mutableStateOf(batch.examName) }
    var priceStr by remember {
        mutableStateOf(if (batch.price == 0.0) "" else batch.price.toString())
    }
    var discountedPriceStr by remember {
        mutableStateOf(if (batch.discountedPrice == 0.0) "" else batch.discountedPrice.toString())
    }
    var isDemo by remember { mutableStateOf(batch.isDemo) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ThumbnailPicker("batchThumbnail", thumbnailUrl, { uploadingCover = it }) { thumbnailUrl = it }
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(stringResource(R.string.ui_title)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(stringResource(R.string.ui_description)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text(stringResource(R.string.ui_state)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = examName, onValueChange = { examName = it }, label = { Text(stringResource(R.string.ui_exam_name)) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = priceStr,
            onValueChange = { priceStr = it },
            label = { Text(stringResource(R.string.ui_price)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = discountedPriceStr,
            onValueChange = { discountedPriceStr = it },
            label = { Text(stringResource(R.string.ui_discounted_price)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = isDemo, onCheckedChange = { isDemo = it })
            Text(stringResource(R.string.ui_is_demo_batch_confirm))
        }
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = {
                onSave(
                    title,
                    thumbnailUrl,
                    description,
                    state,
                    examName,
                    priceStr.toDoubleOrNull() ?: 0.0,
                    discountedPriceStr.toDoubleOrNull() ?: 0.0,
                    isDemo
                )
            },
            enabled = !uploadingCover && !isSaving && title.isNotBlank() && description.isNotBlank() &&
                state.isNotBlank() && examName.isNotBlank() && priceStr.isNotBlank()
        ) {
            Text(if (isSaving) "Saving..." else "Save changes")
        }

        if (saveError != null) {
            Spacer(Modifier.height(8.dp))
            Text(text = saveError, color = MaterialTheme.colorScheme.error)
        }
    }
}
