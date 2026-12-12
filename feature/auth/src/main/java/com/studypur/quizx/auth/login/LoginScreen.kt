package com.studypur.quizx.auth.login

import android.app.Activity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.studypur.quizx.core.ui.R

private data class Country(val name: String, val dialCode: String, val flag: String)

private val SupportedCountries = listOf(
    Country("India", "+91", "🇮🇳"),
    Country("United States", "+1", "🇺🇸"),
    Country("United Kingdom", "+44", "🇬🇧"),
    Country("United Arab Emirates", "+971", "🇦🇪"),
    Country("Saudi Arabia", "+966", "🇸🇦"),
    Country("Singapore", "+65", "🇸🇬"),
    Country("Australia", "+61", "🇦🇺"),
    Country("Canada", "+1", "🇨🇦"),
    Country("Nepal", "+977", "🇳🇵"),
    Country("Bangladesh", "+880", "🇧🇩")
)

@Composable
fun LoginScreen(vm: AuthViewModel, activity: Activity, onTroubleSigningIn: () -> Unit) {
    val state by vm.state.collectAsState()
    val isLoading = state.busy
    var isEmailLogin by remember { mutableStateOf(false) }
    var isPasswordLogin by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var rememberMe by remember { mutableStateOf(true) }
    var selectedCountry by remember { mutableStateOf(SupportedCountries.first()) }
    var countryMenuExpanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize().verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Login", style = MaterialTheme.typography.headlineMedium)

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = { vm.google(activity, rememberMe) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading
        ) {
            Text(stringResource(R.string.auth_login_google))
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            @OptIn(ExperimentalMaterial3Api::class)
            FilterChip(
                selected = !isEmailLogin,
                enabled = !isLoading,
                onClick = { isEmailLogin = false; input = "" },
                label = { Text(stringResource(R.string.ui_phone)) }
            )
            Spacer(modifier = Modifier.width(16.dp))
            @OptIn(ExperimentalMaterial3Api::class)
            FilterChip(
                selected = isEmailLogin,
                enabled = !isLoading,
                onClick = { isEmailLogin = true; input = "" },
                label = { Text(stringResource(R.string.ui_email)) }
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        if (isEmailLogin) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.ui_email_address)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !isLoading
            )

            if (isPasswordLogin) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.ui_password)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isLoading
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(enabled = !isLoading, onClick = { isPasswordLogin = !isPasswordLogin }) {
                    Text(if (isPasswordLogin) "Use Magic Link Instead" else "Use Password Instead")
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                @OptIn(ExperimentalMaterial3Api::class)
                ExposedDropdownMenuBox(
                    expanded = countryMenuExpanded,
                    onExpandedChange = { if (!isLoading) countryMenuExpanded = it },
                    modifier = Modifier.width(140.dp)
                ) {
                    OutlinedTextField(
                        value = "${selectedCountry.flag} ${selectedCountry.dialCode}",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.live_join_code_label)) },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = countryMenuExpanded)
                        },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                        enabled = !isLoading
                    )
                    ExposedDropdownMenu(
                        expanded = countryMenuExpanded,
                        onDismissRequest = { countryMenuExpanded = false }
                    ) {
                        SupportedCountries.forEach { country ->
                            DropdownMenuItem(
                                text = { Text("${country.flag} ${country.name} (${country.dialCode})") },
                                onClick = {
                                    selectedCountry = country
                                    countryMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                OutlinedTextField(
                    value = input,
                    onValueChange = { newValue ->
                        input = newValue.filter { it.isDigit() }.take(15)
                    },
                    label = { Text(stringResource(R.string.ui_phone_number)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    enabled = !isLoading
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = rememberMe,
                onCheckedChange = { rememberMe = it },
                enabled = !isLoading
            )
            Text(stringResource(R.string.auth_login_remember_me))
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                when {
                    !isEmailLogin -> vm.sendOtp(activity, selectedCountry.dialCode, input, rememberMe)
                    isPasswordLogin -> vm.password(input.trim(), password, rememberMe)
                    else -> vm.mail(input.trim(), rememberMe)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = input.isNotBlank() && !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    if (isEmailLogin) {
                        if (isPasswordLogin) "Login with Password" else "Send Magic Link"
                    } else {
                        "Send OTP"
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.auth_first_login), modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = onTroubleSigningIn,
                enabled = !isLoading
            ) {
                Text(stringResource(R.string.login_trouble_action))
            }
        }
    }
}
