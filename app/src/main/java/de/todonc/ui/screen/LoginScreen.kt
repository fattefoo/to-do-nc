package de.todonc.ui.screen

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import de.todonc.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import de.todonc.SessionManager
import de.todonc.data.settings.AppLanguage
import de.todonc.ui.languageName
import de.todonc.data.caldav.auth.LoginPollResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

const val SERVER_URL_TAG = "server-url"

/**
 * Accepts `cloud.example.org`, `https://cloud.example.org` and paths such as
 * `https://cloud.example.org/nextcloud`. Plain HTTP is only allowed for loopback
 * development servers, matching [de.todonc.data.caldav.auth.LoginFlowClient].
 */
internal fun parseServerAddress(raw: String): HttpUrl? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.contains("://") &&
        !trimmed.startsWith("https://", ignoreCase = true) &&
        !trimmed.startsWith("http://", ignoreCase = true)
    ) {
        return null
    }
    val candidate = when {
        trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("http://", ignoreCase = true) -> trimmed
        else -> "https://$trimmed"
    }
    val url = candidate.toHttpUrlOrNull() ?: return null
    if (url.query != null || url.fragment != null) return null
    if (!url.isHttps && !isLoopbackHost(url.host)) return null
    if (url.host.isBlank()) return null
    return url
}

private fun isLoopbackHost(host: String): Boolean =
    host.equals("localhost", ignoreCase = true) || host == "127.0.0.1" || host == "::1"


data class LoginUiState(val isWorking: Boolean = false, val message: String? = null, val isError: Boolean = false)

class LoginViewModel(private val sessionManager: SessionManager) : ViewModel() {
    private val mutableState = MutableStateFlow(LoginUiState())
    val state = mutableState.asStateFlow()

    fun connect(serverAddress: String, openLogin: (String) -> Unit) {
        if (mutableState.value.isWorking) return
        viewModelScope.launch {
            val trimmed = serverAddress.trim()
            if (trimmed.isEmpty()) {
                mutableState.value = LoginUiState(
                    message = "Bitte gib die Adresse deines Nextcloud-Servers ein, z. B. https://cloud.example.com.",
                    isError = true,
                )
                return@launch
            }
            mutableState.value = LoginUiState(isWorking = true, message = "Verbindung wird vorbereitet …")
            try {
                val server = parseServerAddress(trimmed)
                    ?: throw InvalidServerAddress()
                val flow = sessionManager.loginFlowClient.start(server)
                openLogin(flow.loginUrl)
                mutableState.value = LoginUiState(isWorking = true, message = "Bitte melde dich im Browser an …")
                while (true) {
                    delay(POLL_INTERVAL_MILLIS)
                    val result = pollWithRetry(flow)
                    when (result) {
                        LoginPollResult.Pending -> Unit
                        LoginPollResult.Expired -> {
                            mutableState.value = LoginUiState(message = "Der Login ist abgelaufen. Bitte erneut versuchen.", isError = true)
                            return@launch
                        }
                        is LoginPollResult.Success -> {
                            sessionManager.saveCredentials(sessionManager.credentialsWithProfile(result.credentials))
                            mutableState.value = LoginUiState(message = "Anmeldung erfolgreich.")
                            return@launch
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: InvalidServerAddress) {
                mutableState.value = LoginUiState(
                    message = "Bitte gib eine gültige HTTPS-Adresse ein, z. B. https://cloud.example.com.",
                    isError = true,
                )
            } catch (e: Exception) {
                Log.e(TAG, "Login failed", e)
                val reason = when (e) {
                    is java.io.IOException -> "Netzwerkfehler. Prüfe die Verbindung und versuche es erneut."
                    is IllegalStateException -> e.message?.let { "Serverantwort: $it" } ?: "Prüfe Serveradresse und Verbindung."
                    else -> "Prüfe Serveradresse und Verbindung."
                }
                mutableState.value = LoginUiState(
                    message = "Anmeldung fehlgeschlagen. $reason",
                    isError = true,
                )
            }
        }
    }

    private suspend fun pollWithRetry(flow: de.todonc.data.caldav.auth.LoginFlow): LoginPollResult {
        var lastFailure: java.io.IOException? = null
        repeat(POLL_RETRIES) { attempt ->
            try {
                return sessionManager.loginFlowClient.poll(flow)
            } catch (failure: java.io.IOException) {
                lastFailure = failure
                if (attempt < POLL_RETRIES - 1) delay(POLL_RETRY_DELAY_MILLIS)
            }
        }
        throw lastFailure ?: java.io.IOException("Login poll failed")
    }

    private class InvalidServerAddress : IllegalArgumentException()

    private companion object {
        const val TAG = "ToDoNCLogin"
        const val POLL_INTERVAL_MILLIS = 2_000L
        const val POLL_RETRY_DELAY_MILLIS = 1_500L
        const val POLL_RETRIES = 3
    }
}

class LoginViewModelFactory(private val sessionManager: SessionManager) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = LoginViewModel(sessionManager) as T
}

@Composable
fun LoginScreen(
    state: LoginUiState = LoginUiState(),
    onConnect: (String) -> Unit,
    language: AppLanguage = AppLanguage.SYSTEM,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onLocalProfileConfirmed: () -> Unit = {},
    showSkip: Boolean = true,
    onBackToChoices: (() -> Unit)? = null,
) {
    var serverAddress by rememberSaveable { mutableStateOf("") }
    var showLocalNotice by rememberSaveable { mutableStateOf(false) }
    val surfaceDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val inputColor = if (surfaceDark) Color(0xFFF5F5F5) else Color(0xFF151515)
    val labelColor = if (surfaceDark) Color(0xFFF5F5F5) else Color(0xFF1D1B20)
    val hintColor = if (surfaceDark) Color(0xFFD0CCD4) else Color(0xFF49454F)
    val borderColor = if (surfaceDark) Color(0xFF938F99) else Color(0xFF79747E)
    val submit: () -> Unit = {
        val normalized = parseServerAddress(serverAddress)?.toString()?.trimEnd('/')
        if (normalized != null) serverAddress = normalized
        onConnect(normalized ?: serverAddress)
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("To Do NC", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        onBackToChoices?.let { onBack ->
            TextButton(onClick = onBack, modifier = Modifier.testTag("add-account-back")) {
                Text("Zurück zu Konto hinzufügen")
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Melde dich mit deinem Nextcloud-Konto an. Das App-Passwort wird sicher auf diesem Gerät gespeichert.")
        Spacer(Modifier.height(24.dp))
        Text(
            "Nextcloud-Server",
            modifier = Modifier.fillMaxWidth(),
            color = labelColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = serverAddress,
            onValueChange = { serverAddress = it },
            modifier = Modifier.fillMaxWidth().testTag(SERVER_URL_TAG),
            placeholder = { Text("cloud.example.com", color = hintColor) },
            supportingText = { Text("https:// wird automatisch ergänzt", color = hintColor) },
            isError = state.isError,
            singleLine = true,
            enabled = !state.isWorking,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = inputColor),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = inputColor,
                unfocusedTextColor = inputColor,
                disabledTextColor = inputColor.copy(alpha = 0.75f),
                cursorColor = MaterialTheme.colorScheme.primary,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = borderColor,
                disabledBorderColor = borderColor,
                errorBorderColor = MaterialTheme.colorScheme.error,
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { if (!state.isWorking) submit() },
            ),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { if (!state.isWorking) submit() },
            enabled = !state.isWorking,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Mit Nextcloud verbinden")
        }
        if (showSkip) {
            Text(
                "Überspringen",
                modifier = Modifier.padding(top = 12.dp).clickable { showLocalNotice = true }.testTag("local-mode-skip"),
                color = MaterialTheme.colorScheme.primary,
                textDecoration = TextDecoration.Underline,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (state.isWorking) {
            Spacer(Modifier.height(20.dp))
            CircularProgressIndicator()
        }
        state.message?.let { message ->
            Spacer(Modifier.height(16.dp))
            Text(message, color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AppLanguage.entries.forEach { option ->
                TextButton(onClick = { onLanguageChange(option) }, enabled = language != option) {
                    Text(languageName(option))
                }
            }
        }
    }
    if (showLocalNotice) {
        AlertDialog(
            onDismissRequest = { showLocalNotice = false },
            title = { Text("Lokal verwenden?") },
            text = { Text("Deine Daten werden nur auf diesem Gerät gespeichert. Du kannst sie später in ein Nextcloud-Konto übertragen.") },
            confirmButton = {
                TextButton(
                    onClick = { showLocalNotice = false; onLocalProfileConfirmed() },
                    modifier = Modifier.testTag("local-mode-confirm"),
                ) { Text("Lokal fortfahren") }
            },
            dismissButton = { TextButton(onClick = { showLocalNotice = false }) { Text("Abbrechen") } },
        )
    }
}

@Composable
fun AddAccountScreen(
    state: LoginUiState,
    language: AppLanguage,
    hasLocalProfile: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onLocalProfileSelected: () -> Unit,
    onConnect: (String) -> Unit,
    onBack: () -> Unit,
) {
    var showNextcloudLogin by rememberSaveable { mutableStateOf(false) }
    if (showNextcloudLogin) {
        LoginScreen(
            state = state,
            onConnect = onConnect,
            language = language,
            onLanguageChange = onLanguageChange,
            showSkip = false,
            onBackToChoices = { showNextcloudLogin = false },
        )
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Konto hinzufügen", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
            if (!hasLocalProfile) {
                Button(
                    onClick = onLocalProfileSelected,
                    modifier = Modifier.fillMaxWidth().testTag("add-account-local"),
                ) {
                    Text("Lokales Profil")
                }
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = { showNextcloudLogin = true },
                modifier = Modifier.fillMaxWidth().testTag("add-account-nextcloud"),
            ) {
                Text("Nextcloud-Profil")
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onBack, modifier = Modifier.testTag("add-account-cancel")) {
                Text("Abbrechen")
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AppLanguage.entries.forEach { option ->
                    TextButton(onClick = { onLanguageChange(option) }, enabled = language != option) {
                        Text(languageName(option))
                    }
                }
            }
        }
    }
}
