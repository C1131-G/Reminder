package com.c1131g.reminder

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.core.content.ContextCompat
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        requestExactAlarmAccessIfNeeded()
    }
    private val supabase: SupabaseClient? by lazy { (application as ReminderApplication).supabase }

    private var signedInUserId by mutableStateOf<String?>(null)
    private var signedInEmail by mutableStateOf<String?>(null)
    private var loading by mutableStateOf(true)
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var watchOpenRequests by mutableIntStateOf(0)
    private var pendingFriendCompletion by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(MediaSuggestionAlarms.extraOpenWatch, false)) watchOpenRequests++
        readFriendCompletion(intent)
        observeSession()
        setContent {
            ReminderTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    when {
                        supabase == null -> SetupNeededScreen()
                        loading -> LoadingScreen()
                        signedInUserId == null -> LoginScreen(busy, message, ::signIn)
                        else -> ReminderHome(signedInUserId.orEmpty(), signedInEmail, busy, message, watchOpenRequests,
                            pendingFriendCompletion?.takeIf { it.second == signedInUserId }?.first,
                            { pendingFriendCompletion = null }, ::signOut, ::ensureReminderPermissions)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(MediaSuggestionAlarms.extraOpenWatch, false)) watchOpenRequests++
        readFriendCompletion(intent)
    }

    private fun readFriendCompletion(intent: Intent) {
        val id = intent.getStringExtra(ReminderAlarms.extraFriendCompletion) ?: return
        val owner = intent.getStringExtra(ReminderAlarms.extraOwner) ?: return
        pendingFriendCompletion = id to owner
    }

    private fun observeSession() {
        val client = supabase
        if (client == null) {
            loading = false
            return
        }
        lifecycleScope.launch {
            client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        signedInUserId = status.session.user?.id ?: client.auth.currentUserOrNull()?.id
                        signedInEmail = status.session.user?.email ?: client.auth.currentUserOrNull()?.email
                        signedInUserId?.let { owner ->
                            getSharedPreferences("reminder-session", MODE_PRIVATE).edit().putString("owner-id", owner).apply()
                            ReminderData.showOwner(this@MainActivity, owner)
                            MediaData.showOwner(this@MainActivity, owner)
                            ReminderSync.schedulePeriodic(this@MainActivity)
                        }
                        loading = false
                        busy = false
                        message = null
                    }
                    is SessionStatus.NotAuthenticated -> {
                        getSharedPreferences("reminder-session", MODE_PRIVATE).edit().remove("owner-id").apply()
                        ReminderData.showOwner(this@MainActivity, null)
                        MediaData.showOwner(this@MainActivity, null)
                        ReminderSync.stop(this@MainActivity)
                        signedInUserId = null
                        signedInEmail = null
                        loading = false
                        busy = false
                    }
                    SessionStatus.Initializing -> loading = true
                    is SessionStatus.RefreshFailure -> {
                        if (signedInUserId == null) {
                            getSharedPreferences("reminder-session", MODE_PRIVATE)
                                .getString("owner-id", null)?.let { owner ->
                                    signedInUserId = owner
                                    ReminderData.showOwner(this@MainActivity, owner)
                                    MediaData.showOwner(this@MainActivity, owner)
                                    ReminderSync.schedulePeriodic(this@MainActivity)
                                }
                        }
                        loading = false
                        busy = false
                        message = if (signedInUserId == null) {
                            "Your saved session could not be restored. Please sign in again."
                        } else {
                            "Offline reminders are available. Sync will resume when your session reconnects."
                        }
                    }
                }
            }
        }
    }

    private fun signIn(email: String, password: String) {
        val client = supabase ?: return
        busy = true
        message = null
        lifecycleScope.launch {
            try {
                client.auth.signInWith(Email) {
                    this.email = email.trim()
                    this.password = password
                }
            } catch (_: Exception) {
                busy = false
                message = "Sign in failed. Check your email, password, and connection."
            }
        }
    }

    private fun signOut() {
        val client = supabase ?: return
        busy = true
        lifecycleScope.launch {
            try {
                client.auth.signOut()
            } catch (_: Exception) {
                message = "Could not sign out. Check your connection and try again."
            } finally {
                busy = false
            }
        }
    }

    private fun ensureReminderPermissions() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        requestExactAlarmAccessIfNeeded()
    }

    private fun requestExactAlarmAccessIfNeeded() {
        if (Build.VERSION.SDK_INT >= 31 && !getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
        }
    }

    override fun onResume() {
        super.onResume()
        signedInUserId?.let { ReminderSync.schedule(this) }
    }
}
@Composable
private fun ReminderTheme(content: @Composable () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val colors =
        if (dark) {
            darkColorScheme(primary = Color(0xFF7D7AFF), background = Color.Black, surface = Color(0xFF1C1C1E))
        } else {
            lightColorScheme(primary = Color(0xFF5856D6), background = Color(0xFFF2F2F7), surface = Color.White)
        }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun LoginScreen(busy: Boolean, message: String?, onSignIn: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Crem", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Welcome back", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Sign in to your private reminders.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        AppTextField(email, { email = it }, "Email", KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        AppTextField(password, { password = it }, "Password", KeyboardType.Password, PasswordVisualTransformation())
        if (message != null) {
            Spacer(Modifier.height(12.dp))
            Text(message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { onSignIn(email, password) },
            enabled = !busy && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
            Text(if (busy) "Signing in…" else "Sign in")
        }
    }
}

@Composable
private fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
private fun LoadingScreen() = CenteredMessage("Opening Crem", "Loading your saved session…")

@Composable
private fun SetupNeededScreen() = CenteredMessage("Crem needs Supabase", "Set the project URL and publishable key in the build environment.")

@Composable
private fun CenteredMessage(title: String, detail: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
