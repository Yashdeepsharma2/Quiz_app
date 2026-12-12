package com.studypur.quizx.creator.components

import androidx.compose.ui.res.stringResource
import com.studypur.quizx.core.ui.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.collectAsState
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TargetExamTagPicker(
    selectedExams: List<String>,
    onExamsChanged: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TargetExamPoolViewModel = hiltViewModel()
) {
    var newTag by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val pool by viewModel.exams.collectAsState()
    val availableTags = pool.filter { it.isEnabled }.map { it.name }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(stringResource(R.string.ui_target_exams), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            selectedExams.forEach { exam ->
                InputChip(
                    selected = false,
                    onClick = { },
                    label = { Text(exam) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val updated = selectedExams.toMutableList().apply { remove(exam) }
                                onExamsChanged(updated)
                            }
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Remove Exam")
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            OutlinedTextField(
                value = newTag,
                onValueChange = {
                    newTag = it
                    expanded = true
                },
                label = { Text(stringResource(R.string.ui_add_exam_tag)) },
                modifier = Modifier.fillMaxWidth().menuAnchor(),
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors()
            )

            val filteredTags = availableTags.filter { it.contains(newTag, ignoreCase = true) && !selectedExams.contains(it) }

            ExposedDropdownMenu(
                expanded = expanded && (filteredTags.isNotEmpty() || newTag.isNotBlank()),
                onDismissRequest = { expanded = false }
            ) {
                if (filteredTags.isNotEmpty()) {
                    filteredTags.forEach { tag ->
                        DropdownMenuItem(
                            text = { Text(tag) },
                            onClick = {
                                val updated = selectedExams.toMutableList().apply { add(tag) }
                                onExamsChanged(updated)
                                newTag = ""
                                expanded = false
                            }
                        )
                    }
                } else if (newTag.isNotBlank() && !selectedExams.contains(newTag.trim())) {
                    DropdownMenuItem(
                        text = { Text("Add custom: \"${newTag.trim()}\"") },
                        onClick = {
                            val updated = selectedExams.toMutableList().apply { add(newTag.trim()) }
                            onExamsChanged(updated)
                            newTag = ""
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
