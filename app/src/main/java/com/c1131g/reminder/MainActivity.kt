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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
            CremTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Crem.colors.groupedBackground) {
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
private fun LoginScreen(busy: Boolean, message: String?, onSignIn: (String, String) -> Unit) {
    val colors = Crem.colors
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp).widthIn(max = 480.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(80.dp).clip(RoundedCornerShape(18.dp))) {
            Image(painterResource(R.drawable.ic_crem_background), contentDescription = null, modifier = Modifier.fillMaxSize())
            Image(painterResource(R.drawable.ic_crem_mark), contentDescription = "Crem", modifier = Modifier.fillMaxSize().padding(10.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("Crem", style = CremType.headline, color = colors.accent)
        Spacer(Modifier.height(16.dp))
        Text("Welcome back", style = CremType.largeTitle, color = colors.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Sign in to your private space.", style = CremType.body, color = colors.secondaryLabel, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        InsetGroup {
            TextFieldCell(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
            CellDivider()
            TextFieldCell(password, { password = it }, "Password", keyboardType = KeyboardType.Password,
                visualTransformation = PasswordVisualTransformation())
        }
        if (message != null) SectionFooter(message, colors.red)
        Spacer(Modifier.height(24.dp))
        PrimaryButton(if (busy) "Signing in…" else "Sign in", enabled = !busy && email.isNotBlank() && password.isNotBlank()) {
            onSignIn(email, password)
        }
    }
}

@Composable
private fun LoadingScreen() = CenteredMessage("Opening Crem", "Loading your saved session…")

@Composable
private fun SetupNeededScreen() = CenteredMessage("Crem needs Supabase", "Set the project URL and publishable key in the build environment, then rebuild.")

@Composable
private fun CenteredMessage(title: String, detail: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = CremType.title3, color = Crem.colors.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(detail, style = CremType.body, color = Crem.colors.secondaryLabel, textAlign = TextAlign.Center)
    }
}
