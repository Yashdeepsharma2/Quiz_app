package com.studypur.quizx.creator.series

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.AppMessage
import com.studypur.quizx.ui.state.LoadingState
import com.studypur.quizx.ui.state.ErrorState

@Composable
fun CreateSeries(
    onSeriesCreated: () -> Unit,
    viewModel: CreateSeriesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val vmState by viewModel.state.collectAsState()

    val userId = GetSession.getUserId(context)

    LaunchedEffect(userId) {
        if (userId != null) {
            viewModel.loadTests(userId)
        }
    }

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedTestIds by remember { mutableStateOf(setOf<String>()) }
    var isPaid by remember { mutableStateOf(false) }
    var priceStr by remember { mutableStateOf("") }
    var discountedPriceStr by remember { mutableStateOf("") }

    val isSaving = vmState.isSaving

    if (vmState.isLoadingTests) {
        LoadingState()
        return
    }

    if (vmState.loadError != null) {
        ErrorState(
            title = "Couldn't load your tests",
            description = vmState.loadError?.message,
            onRetry = { if (userId != null) viewModel.loadTests(userId) }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.ui_series_title)) },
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

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = isPaid, onCheckedChange = { isPaid = it })
            Text(stringResource(R.string.ui_is_paid_series_confirm))
        }

        if (isPaid) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = priceStr,
                    onValueChange = { priceStr = it },
                    label = { Text(stringResource(R.string.ui_price_inr)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = discountedPriceStr,
                    onValueChange = { discountedPriceStr = it },
                    label = { Text(stringResource(R.string.ui_discounted_price_inr)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(stringResource(R.string.ui_select_tests_for_series), style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Start))
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            items(vmState.availableTests) { test ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedTestIds = if (selectedTestIds.contains(test.testId)) {
                                selectedTestIds - test.testId
                            } else {
                                selectedTestIds + test.testId
                            }
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = selectedTestIds.contains(test.testId),
                        onCheckedChange = null // handled by row click
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(test.title, modifier = Modifier.weight(1f))
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (vmState.saveError != null) {
            Text(vmState.saveError?.message ?: "Unknown error", color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = {
                if (userId != null) {
                    viewModel.submit(
                        creatorId = userId,
                        title = title,
                        description = description,
                        selectedTestIds = selectedTestIds.toList(),
                        isPaid = isPaid,
                        price = priceStr.toDoubleOrNull() ?: 0.0,
                        discountedPrice = discountedPriceStr.toDoubleOrNull() ?: 0.0,
                        onSaved = onSeriesCreated
                    )
                }
            },
            enabled = !isSaving && title.isNotBlank() && description.isNotBlank() && selectedTestIds.isNotEmpty() && (!isPaid || priceStr.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSaving) "Saving..." else "Create Series")
        }
    }
}
