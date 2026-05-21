package com.studypur.quizx.auth.login

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.studypur.quizx.R
import com.studypur.quizx.api.user.GetUserApi
import com.studypur.quizx.auth.email.SendEmailLink
import com.studypur.quizx.auth.otp.SendOtp
import com.studypur.quizx.auth.otp.VerifyOtp
import com.studypur.quizx.auth.session.SaveSession
import com.studypur.quizx.auth.email.EmailPasswordAuth
import com.studypur.quizx.ui.state.AppMessage
import kotlinx.coroutines.launch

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

fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun LoginScreen(
    onNavigateToOtp: (verificationId: String, phoneNumber: String, rememberMe: Boolean) -> Unit,
    onEmailLinkSent: () -> Unit,
    onAutoLoginSuccess: () -> Unit = {},
    onTroubleSigningIn: () -> Unit = {},
    onNavigateToRegister: () -> Unit = {}
) {
    val context = LocalContext.current
    val showMessage = AppMessage.show()
    val coroutineScope = rememberCoroutineScope()
    var isEmailLogin by remember { mutableStateOf(false) }
    var isPasswordLogin by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(true) }
    var selectedCountry by remember { mutableStateOf(SupportedCountries.first()) }
    var countryMenuExpanded by remember { mutableStateOf(false) }
    val googleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        GoogleAuth.handleResult(
            data = result.data,
            onSuccess = { userId ->
                coroutineScope.launch {
                    val role = GetUserApi.getUser(userId)?.roleEnum
                        ?: com.studypur.quizx.auth.session.UserRole.STUDENT
                    SaveSession.execute(context, userId, role, rememberMe)
                    com.studypur.quizx.common.Analytics.loginSuccess("google")
                    isLoading = false
                    onAutoLoginSuccess()
                }
            },
            onError = { exception ->
                isLoading = false
                com.studypur.quizx.common.Analytics.loginFailure("google", exception.message)
                showMessage(exception.message ?: "Google sign-in failed")
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Login", style = MaterialTheme.typography.headlineMedium)

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = {
                isLoading = true
                com.studypur.quizx.common.Analytics.loginStart("google")
                try {
                    googleLauncher.launch(GoogleAuth.signInIntent(context))
                } catch (e: Exception) {
                    isLoading = false
                    com.studypur.quizx.common.Analytics.loginFailure("google", e.message)
                    showMessage(e.message ?: "Google sign-in failed")
                }
            },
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
                onClick = { isEmailLogin = false; input = "" },
                label = { Text("Phone") }
            )
            Spacer(modifier = Modifier.width(16.dp))
            @OptIn(ExperimentalMaterial3Api::class)
            FilterChip(
                selected = isEmailLogin,
                onClick = { isEmailLogin = true; input = "" },
                label = { Text("Email") }
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        if (isEmailLogin) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Email Address") },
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
                    label = { Text("Password") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isLoading
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { isPasswordLogin = !isPasswordLogin }) {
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
                        label = { Text("Code") },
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
                    label = { Text("Phone Number") },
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
                if (input.isNotBlank()) {
                    val activity = context.findActivity()
                    if (activity == null) {
                        showMessage("Activity context not found")
                        return@Button
                    }
                    isLoading = true

                    if (isEmailLogin) {
                        if (isPasswordLogin) {
                            if (password.isBlank()) {
                                isLoading = false
                                showMessage("Please enter a password.")
                                return@Button
                            }
                            com.studypur.quizx.common.Analytics.loginStart("email_password")
                            EmailPasswordAuth.signInWithEmailAndPassword(
                                email = input.trim(),
                                password = password,
                                onSuccess = { userId ->
                                    coroutineScope.launch {
                                        val role = GetUserApi.getUser(userId)?.roleEnum
                                            ?: com.studypur.quizx.auth.session.UserRole.STUDENT
                                        SaveSession.execute(context, userId, role, rememberMe)
                                        com.studypur.quizx.common.Analytics.loginSuccess("email_password")
                                        isLoading = false
                                        onAutoLoginSuccess()
                                    }
                                },
                                onError = { exception ->
                                    isLoading = false
                                    com.studypur.quizx.common.Analytics.loginFailure("email_password", exception.message)
                                    showMessage(exception.message ?: "Login failed")
                                }
                            )
                        } else {
                            com.studypur.quizx.common.Analytics.loginStart("email")
                            SendEmailLink.execute(
                                context = context,
                                email = input.trim(),
                                rememberMe = rememberMe,
                                onSuccess = {
                                    isLoading = false
                                    showMessage("Link sent! Check your email.")
                                    onEmailLinkSent()
                                },
                                onError = { exception ->
                                    isLoading = false
                                    com.studypur.quizx.common.Analytics.loginFailure("email", exception.message)
                                    showMessage(exception.message ?: "Login failed")
                                }
                            )
                        }
                    } else {
                        if (input.length < 6) {
                            isLoading = false
                            showMessage("Enter a valid phone number.")
                            return@Button
                        }
                        val fullNumber = "${selectedCountry.dialCode}$input"
                        com.studypur.quizx.common.Analytics.loginStart("phone")
                        SendOtp.execute(
                            activity = activity,
                            phoneNumber = fullNumber,
                            onCodeSent = { verificationId ->
                                isLoading = false
                                onNavigateToOtp(verificationId, fullNumber, rememberMe)
                            },
                            onVerificationCompleted = { credential ->
                                // Google Play Services auto-retrieved the OTP from SMS.
                                // Sign in immediately so the user never sees the OTP screen.
                                VerifyOtp.signInWithCredential(
                                    credential = credential,
                                    phoneNumber = fullNumber,
                                    onSuccess = { userId ->
                                        coroutineScope.launch {
                                            val role = GetUserApi.getUser(userId)?.roleEnum
                                                ?: com.studypur.quizx.auth.session.UserRole.STUDENT
                                            SaveSession.execute(context, userId, role, rememberMe)
                                            com.studypur.quizx.common.Analytics.loginSuccess("phone_auto")
                                            isLoading = false
                                            onAutoLoginSuccess()
                                        }
                                    },
                                    onError = { ex ->
                                        isLoading = false
                                        com.studypur.quizx.common.Analytics.loginFailure("phone_auto", ex.message)
                                        showMessage(ex.message ?: "Auto sign-in failed")
                                    }
                                )
                            },
                            onVerificationFailed = { exception ->
                                isLoading = false
                                com.studypur.quizx.common.Analytics.loginFailure("phone", exception.message)
                                showMessage(exception.message ?: "Login failed")
                            }
                        )
                    }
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
            TextButton(
                onClick = onNavigateToRegister,
                enabled = !isLoading
            ) {
                Text("Sign Up")
            }
            TextButton(
                onClick = onTroubleSigningIn,
                enabled = !isLoading
            ) {
                Text(stringResource(R.string.login_trouble_action))
            }
        }
    }
}
