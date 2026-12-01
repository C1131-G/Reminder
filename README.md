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

## Reminders in this build

Sign in, then use **Add** on Today or Upcoming. Choose Custom, Watch, Friend, or Birthday, add optional notes and comma separated tags, and choose a date and time. Birthday defaults to a yearly reminder at 8 AM. Repeats can be once, daily, weekly, selected weekdays, monthly, or yearly. Today includes overdue reminders until you complete them. You can edit or delete a reminder, complete it, or snooze its alert for 15 minutes.

The app asks for notification permission on Android 13 and newer and opens the Android Alarms and reminders access page when exact scheduling is not allowed. Until exact access is granted, Android may deliver alarms later than the requested time. Alarms are restored after reboot, app update, timezone or clock changes, and sign in.

Phase 2 reminder records live privately on this phone, separated by signed in account. Supabase sync and multi device history are planned for Phase 3. Signing out stops this phone's reminder alarms, but keeps its local records for your next sign in.

