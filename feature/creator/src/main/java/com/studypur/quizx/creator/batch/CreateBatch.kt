package com.studypur.quizx.creator.batch

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.studypur.quizx.auth.session.GetSession
import com.studypur.quizx.ui.state.AppMessage

@Composable
fun CreateBatch(
    onBatchCreated: () -> Unit,
    viewModel: CreateBatchViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val vmState by viewModel.state.collectAsState()
    val isSaving = vmState.isSaving

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var state by remember { mutableStateOf("") }
    var examName by remember { mutableStateOf("") }
    var priceStr by remember { mutableStateOf("") }
    var discountedPriceStr by remember { mutableStateOf("") }
    var isDemo by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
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
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = state,
            onValueChange = { state = it },
            label = { Text("State") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = examName,
            onValueChange = { examName = it },
            label = { Text("Exam Name") },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = priceStr,
            onValueChange = { priceStr = it },
            label = { Text("Price") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = discountedPriceStr,
            onValueChange = { discountedPriceStr = it },
            label = { Text("Discounted Price") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = isDemo, onCheckedChange = { isDemo = it })
            Text("Is Demo Batch?")
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                val userId = GetSession.getUserId(context) ?: return@Button
                viewModel.submit(
                    creatorId = userId,
                    existingBatchId = null,
                    title = title,
                    description = description,
                    stateField = state,
                    examName = examName,
                    price = priceStr.toDoubleOrNull() ?: 0.0,
                    discountedPrice = discountedPriceStr.toDoubleOrNull() ?: 0.0,
                    isDemo = isDemo,
                    onSaved = onBatchCreated,
                    onError = { e -> showMessage("Save failed: ${e.message ?: "unknown error"}") }
                )
            },
            enabled = !isSaving && title.isNotBlank() && description.isNotBlank() &&
                state.isNotBlank() && examName.isNotBlank() && priceStr.isNotBlank()
        ) {
            Text(if (isSaving) "Saving..." else "Create Batch")
        }
    }
}
