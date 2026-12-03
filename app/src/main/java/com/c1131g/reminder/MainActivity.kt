package com.c1131g.reminder

import android.Manifest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import android.app.Activity
import android.app.KeyguardManager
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
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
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
    private var locked by mutableStateOf(false)
    private var unlockRetryAvailable by mutableStateOf(false)
    private var lockMessage by mutableStateOf<String?>(null)
    private var autoUnlockRequested = false
    private var signingIn = false
    private val lockPrefs by lazy { getSharedPreferences("crem-lock", MODE_PRIVATE) }
    private val credentialResult = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) unlockSucceeded() else unlockRetryAvailable = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(MediaSuggestionAlarms.extraOpenWatch, false)) watchOpenRequests++
        readFriendCompletion(intent)
        // A saved session opens locked, like Crou: data stays hidden until the fingerprint or screen lock passes.
        locked = getSharedPreferences("reminder-session", MODE_PRIVATE).getString("owner-id", null) != null
        observeSession()
        setContent {
            CremTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Crem.colors.groupedBackground) {
                    when {
                        supabase == null -> SetupNeededScreen()
                        loading -> LoadingScreen()
                        signedInUserId == null -> LoginScreen(busy, message, ::signIn)
                        locked -> CenteredMessage(
                            "Welcome back", lockMessage ?: "Unlock to continue with your reminders.",
                            action = if (unlockRetryAvailable) "Try again" else null, onAction = ::unlock,
                        )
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
                        val restoring = signedInUserId == null
                        signedInUserId = status.session.user?.id ?: client.auth.currentUserOrNull()?.id
                        signedInEmail = status.session.user?.email ?: client.auth.currentUserOrNull()?.email
                        if (restoring) locked = !signingIn && lockPrefs.getBoolean("has-session", false)
                        signingIn = false
                        lockPrefs.edit().putBoolean("has-session", true).apply()
                        signedInUserId?.let { owner ->
                            getSharedPreferences("reminder-session", MODE_PRIVATE).edit().putString("owner-id", owner).apply()
                            ReminderData.showOwner(this@MainActivity, owner)
                            MediaData.showOwner(this@MainActivity, owner)
                            ReminderSync.schedulePeriodic(this@MainActivity)
                        }
                        loading = false
                        busy = false
                        message = null
                        maybeAutoUnlock()
                    }
                    is SessionStatus.NotAuthenticated -> {
                        getSharedPreferences("reminder-session", MODE_PRIVATE).edit().remove("owner-id").apply()
                        ReminderData.showOwner(this@MainActivity, null)
                        MediaData.showOwner(this@MainActivity, null)
                        ReminderSync.stop(this@MainActivity)
                        locked = false
                        autoUnlockRequested = false
                        unlockRetryAvailable = false
                        lockPrefs.edit().remove("has-session").apply()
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
        signingIn = true
        lifecycleScope.launch {
            try {
                client.auth.signInWith(Email) {
                    this.email = email.trim()
                    this.password = password
                }
            } catch (_: Exception) {
                busy = false
                signingIn = false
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

    override fun onStart() {
        super.onStart()
        val backgroundAt = lockPrefs.getLong("background-at", 0L)
        if (signedInUserId != null && !locked && backgroundAt > 0 && System.currentTimeMillis() - backgroundAt >= 5 * 60_000) {
            locked = true
            autoUnlockRequested = false
        }
    }

    override fun onResume() {
        super.onResume()
        signedInUserId?.let { ReminderSync.schedule(this) }
        maybeAutoUnlock()
    }

    override fun onStop() {
        lockPrefs.edit().putLong("background-at", System.currentTimeMillis()).apply()
        super.onStop()
    }

    private fun maybeAutoUnlock() {
        if (loading || signedInUserId == null || !locked || autoUnlockRequested ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        autoUnlockRequested = true
        unlockRetryAvailable = false
        unlock()
    }

    private fun unlock() {
        unlockRetryAvailable = false
        val allowed = if (Build.VERSION.SDK_INT >= 30) {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            useDeviceCredential()
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = unlockSucceeded()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) useDeviceCredential() else unlockRetryAvailable = true
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock Crem").setAllowedAuthenticators(allowed)
        if (Build.VERSION.SDK_INT < 30) info.setNegativeButtonText("Use screen lock")
        prompt.authenticate(info.build())
    }

    private fun useDeviceCredential() {
        val intent = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager)
            .createConfirmDeviceCredentialIntent("Unlock Crem", "Confirm your phone screen lock")
        if (intent == null) {
            lockMessage = "Set a screen lock on your phone to unlock Crem."
            unlockRetryAvailable = true
        } else credentialResult.launch(intent)
    }

    private fun unlockSucceeded() {
        locked = false
        autoUnlockRequested = false
        unlockRetryAvailable = false
        lockMessage = null
        lockPrefs.edit().putLong("background-at", 0L).apply()
    }
}
/** The launcher tile as an in-app mark: same size ratios and indigo shadow as Crou. */
@Composable
private fun AppMark(size: Dp) {
    val shape = RoundedCornerShape(size * 0.225f)
    Box(
        Modifier.size(size).shadow(8.dp, shape, ambientColor = Crem.colors.accent).clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF5E5CE6), Color(0xFF8E44D9)))),
        contentAlignment = Alignment.Center,
    ) { Image(painterResource(R.drawable.ic_crem_mark), contentDescription = null, modifier = Modifier.size(size * 0.6f)) }
}

/** Filled rounded field with a floating label and no underline. */
@Composable
private fun LoginField(value: String, onValueChange: (String) -> Unit, label: String, keyboardType: KeyboardType) {
    val fill = Crem.colors.fill
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (keyboardType == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        shape = RoundedCornerShape(14.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = fill,
            unfocusedContainerColor = fill,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            unfocusedLabelColor = Crem.colors.secondaryLabel,
        ),
    )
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
        AppMark(80.dp)
        Spacer(Modifier.height(12.dp))
        Text("Crem", style = CremType.headline, color = colors.accent)
        Spacer(Modifier.height(16.dp))
        Text("Welcome back", style = CremType.largeTitle, color = colors.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Sign in to your private space.", style = CremType.body, color = colors.secondaryLabel, textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        LoginField(email, { email = it }, "Email", KeyboardType.Email)
        Spacer(Modifier.height(12.dp))
        LoginField(password, { password = it }, "Password", KeyboardType.Password)
        if (message != null) {
            Spacer(Modifier.height(12.dp))
            Text(message, style = CremType.subhead, color = colors.red, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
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
private fun CenteredMessage(title: String, detail: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppMark(72.dp)
        Spacer(Modifier.height(24.dp))
        Text(title, style = CremType.title2, color = Crem.colors.label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(detail, style = CremType.body, color = Crem.colors.secondaryLabel, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(28.dp))
            PrimaryButton(action, Modifier.widthIn(min = 200.dp), onClick = onAction)
        }
    }
}
