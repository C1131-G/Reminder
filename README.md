# Reminder

An Android reminder starter app written in Kotlin and Jetpack Compose.

## Install on your Android phone

Open the latest successful **Reminder Android checks** run under [GitHub Actions](https://github.com/C1131-G/Reminder/actions/workflows/android.yml). Download the `reminder-debug-apk` artifact, unzip it, and install `app-debug.apk` on your phone. Android may ask you to allow installs from the app you used to open the APK. This build is already configured for the same Supabase project as Task; sign in with your Task account.

## Build from source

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

## Private sync and history

Phase 3 stores reminders and completion or snooze history in Room on the phone, then syncs them to separate owner protected tables in the same Supabase project as Task. Edits and deletes made offline stay queued until a connection is available. A previously signed in account can reopen its local reminders while offline even if its Supabase session needs refreshing. Background sync runs after changes, on sign in, and periodically; Settings shows its state and offers **Sync now**. The most recent edit wins if two devices change the same reminder. Signing out cancels this phone's alarms and background sync while keeping its local records for the next sign in.

The existing Phase 2 JSON files are imported into Room once after sign in. The shared Routine project's canonical migration is in Task as `20261201094438_reminder_phase3.sql`; a copy is in `supabase/schema/reminder_phase3.sql` here for standalone setup. Apply that SQL before using this app with a different Supabase project. Its policies permit each signed in owner to access only their own records. Media and suggestion settings tables are prepared for Phase 4; the Watch screen remains an empty state in Phase 3.

### Two phone sync check

1. Install the APK on two Android phones and sign in with the same Task account.
2. On phone A, turn off its network, add a reminder for tomorrow, and confirm it appears in Upcoming.
3. Restore the network. In Settings, tap **Sync now** and wait for **Reminders synced**.
4. On phone B, tap **Sync now**. The reminder should appear in Upcoming. Edit its title, sync, then sync phone A and confirm the new title appears.
5. Delete the reminder on phone A, sync both phones, and confirm it disappears from phone B. A due reminder can also be completed to check that its occurrence is saved for later Dashboard history.

GitHub Actions builds the configured APK, runs unit tests that simulate two separate offline devices, and runs a Room persistence test on a CI Android emulator. No emulator installation is needed on your computer.

With one phone, you can still verify the live connection: sign in, turn off the network, add a reminder, close and reopen the app, and confirm it remains visible. Reconnect, tap **Sync now** in Settings, and wait for **Reminders synced**. The two-phone edit and delete check still needs a second signed-in device.

