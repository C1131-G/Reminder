# Reminder

An Android reminder starter app written in Kotlin and Jetpack Compose.

## Run it

1. Install Android Studio and use its SDK Manager to install Android SDK Platform 36.
2. Open this folder in Android Studio.
3. Let Android Studio create `local.properties` when it detects the SDK, then select an emulator or Android phone and run the `app` configuration.

The project needs JDK 17, which is already installed on this computer.

## Shared Supabase sign in

Reminder signs in through the same Supabase project as Task. It does not store your email or password in the app source.

Set these two user environment variables to the same values used by Task, then reopen Android Studio before building:

```powershell
[Environment]::SetEnvironmentVariable("REMINDER_SUPABASE_URL", "https://your-project.supabase.co", "User")
[Environment]::SetEnvironmentVariable("REMINDER_SUPABASE_PUBLISHABLE_KEY", "your-publishable-key", "User")
```

Use the publishable key only. Never put a Supabase service role key in an Android app.

