package com.studypur.quizx.student.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.studypur.quizx.core.ui.R
import com.studypur.quizx.common.AppLanguageMode
import com.studypur.quizx.common.AppSettings
import com.studypur.quizx.common.AppThemeMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settings by AppSettings.observe(context).collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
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
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            SettingsSection(title = stringResource(R.string.settings_theme)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeChip(
                        label = stringResource(R.string.settings_system),
                        selected = settings.themeMode == AppThemeMode.SYSTEM,
                        onClick = { AppSettings.setThemeMode(context, AppThemeMode.SYSTEM) }
                    )
                    ThemeChip(
                        label = stringResource(R.string.settings_light),
                        selected = settings.themeMode == AppThemeMode.LIGHT,
                        onClick = { AppSettings.setThemeMode(context, AppThemeMode.LIGHT) }
                    )
                    ThemeChip(
                        label = stringResource(R.string.settings_dark),
                        selected = settings.themeMode == AppThemeMode.DARK,
                        onClick = { AppSettings.setThemeMode(context, AppThemeMode.DARK) }
                    )
                }
            }

            SettingsSection(title = stringResource(R.string.settings_language)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanguageChip(
                        label = stringResource(R.string.settings_system),
                        selected = settings.languageMode == AppLanguageMode.SYSTEM,
                        onClick = { AppSettings.setLanguageMode(context, AppLanguageMode.SYSTEM) }
                    )
                    LanguageChip(
                        label = stringResource(R.string.settings_language_english),
                        selected = settings.languageMode == AppLanguageMode.ENGLISH,
                        onClick = { AppSettings.setLanguageMode(context, AppLanguageMode.ENGLISH) }
                    )
                    LanguageChip(
                        label = stringResource(R.string.settings_language_hindi),
                        selected = settings.languageMode == AppLanguageMode.HINDI,
                        onClick = { AppSettings.setLanguageMode(context, AppLanguageMode.HINDI) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}
