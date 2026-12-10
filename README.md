# Crem

An Android reminder app written in Kotlin and Jetpack Compose. The source repository remains `Reminder`.

## Project shape and design principles

Crem is a native Kotlin and Jetpack Compose app. Room stores reminders, completions, and watch history locally; WorkManager handles background sync with owner-protected Supabase tables. Android screens and data code live under `app/src/main/java/com/c1131g/reminder`; SQL used by the shared project is documented alongside the app and in Task's migration history.

Keep the interface focused on the next reminder and its outcome. Use familiar Android controls, compact grouped information, accessible touch targets, and restrained motion. Preserve offline edits, dependable alarm restoration, clear permission and sync states, and user control over personal notes. Avoid adding friction to creating or completing a reminder.

## Install on your Android phone

Open the latest successful **Reminder Android checks** run under [GitHub Actions](https://github.com/C1131-G/Reminder/actions/workflows/android.yml). Download the `reminder-debug-apk` artifact, unzip it, and install `app-debug.apk` on your phone. Android may ask you to allow installs from the app you used to open the APK. This build is already configured for the same Supabase project as Task; sign in with your Task account.

## Build from source

1. Install Android Studio and use its SDK Manager to install Android SDK Platform 36.
2. Open this folder in Android Studio.
3. Let Android Studio create `local.properties` when it detects the SDK, then select an emulator or Android phone and run the `app` configuration.

The project requires JDK 17.

## Shared Supabase sign in

Reminder signs in through the same Supabase project as Task. It does not store your email or password in the app source.

Set these two user environment variables to the same values used by Task, then reopen Android Studio before building:

```powershell
[Environment]::SetEnvironmentVariable("REMINDER_SUPABASE_URL", "https://your-project.supabase.co", "User")
[Environment]::SetEnvironmentVariable("REMINDER_SUPABASE_PUBLISHABLE_KEY", "your-publishable-key", "User")
```

Use the publishable key only. Never put a Supabase service role key in an Android app.

## Reminders in this build

Sign in, then tap **+** on Today or Upcoming. Choose Custom, Watch, Friend, or Birthday, add optional notes and comma separated tags, and choose a date and time. Birthday defaults to a yearly reminder at 8 AM. Repeats can be once, daily, weekly, selected weekdays, monthly, or yearly. Today includes overdue reminders until you complete them. You can edit or delete a reminder, complete it, or snooze its alert for 15 minutes.

The app asks for notification permission on Android 13 and newer and opens the Android Alarms and reminders access page when exact scheduling is not allowed. Until exact access is granted, Android may deliver alarms later than the requested time. Alarms are restored after reboot, app update, timezone or clock changes, and sign in.

## Friends, birthdays, and Dashboard

Choose **Friend** when adding a reminder, enter the friend's name and a call schedule, and optionally add what you want to discuss. Friend reminders default to weekly. When the call is due, tap its circle or the notification's **Called · add note** action. Save a discussion note after the call, or leave it blank and edit it later from Dashboard. The note is saved with that completed call, so later calls can have their own notes.

Choose **Birthday**, enter the person's name and birth date, and keep the default 8 AM time or change it. It repeats yearly, including birthdays from years ago. A 29 February birthday falls on 28 February in non-leap years. Dashboard shows the next five birthdays, recent reminder completions, watched titles with ratings and reviews, and recent friend discussions. History remains visible after a reminder is deleted.

In **Settings**, tap **Export all data** to save a JSON file through Android's file picker. It holds every reminder, completion and discussion entry, watch title with its rating and review, and your suggestion times for the signed-in account, including offline changes waiting to sync. Keep the file private because it contains personal notes.

Tap **Import data** and choose an export to bring it into the signed-in account. Import never deletes anything: a record already on the phone that is as new or newer stays as it is, and everything imported uploads on the next sync. Records from a different account, as after switching to a new Supabase project, get new ids derived from the old ones, so importing the same file twice updates rather than duplicates. Crem refuses files that aren't Crem exports, exports made by an older Crem before import existed (export again from the current app), and exports from a newer Crem. The **Cloud** row shows the Supabase project ref this build is connected to.

To move to a new Supabase project: export on the old build, apply the Reminder SQL to the new project, install a build pointed at it, sign in, then import the file.

## Private sync and history

Phase 3 stores reminders and completion or snooze history in Room on the phone, then syncs them to separate owner protected tables in the same Supabase project as Task. Edits and deletes made offline stay queued until a connection is available. A previously signed in account can reopen its local reminders while offline even if its Supabase session needs refreshing. Background sync runs after changes, on sign in, and periodically; Settings shows its state and offers **Sync now**. The most recent edit wins if two devices change the same reminder. Crem asks for your fingerprint or screen lock once every 72 hours and opens without a lock in between. Signing out cancels this phone's alarms and background sync while keeping its local records for the next sign in.

The existing Phase 2 JSON files are imported into Room once after sign in. The shared Routine project's canonical migration is in Task as `20261201094438_reminder_phase3.sql`; a copy is in `supabase/schema/reminder_phase3.sql` here for standalone setup. Apply that SQL before using this app with a different Supabase project. Its policies permit each signed in owner to access only their own records.

## Watch Library and daily picks

On **Watch**, tap **+** to add a movie or a whole series. **Import CSV** accepts a UTF-8 file with `type,title` and optional `tags` headers. Types are `MOVIE` or `SERIES`; quote any title or tag field that contains a comma. Example:

```csv
type,title,tags
MOVIE,"The Grand, Adventure","family, comedy"
SERIES,Example Show,drama
```

The importer skips duplicate type and title pairs, reports invalid rows, and accepts files up to 2 MB. The library and 1 to 5 ratings and review notes are saved offline and sync through the same owner-protected Supabase project as Task. **Watched** shows your private history.

Settings starts with a 7 PM local-time suggestion for weekday movies and weekend series. Change either time there. The app randomly chooses an unwatched title that has been suggested the fewest times, so it goes through the current unwatched cycle before repeating. Open Watch for today's pick, or tap **Suggest now**. The daily Android notification uses the same notification and exact alarm permissions as reminders; Android can deliver it later if exact alarm access is denied. Suggestions and their rotation count are saved on this phone and the media rotation count syncs with the library.

### Two phone sync check

1. Install the APK on two Android phones and sign in with the same Task account.
2. On phone A, turn off its network, add a reminder for tomorrow, and confirm it appears in Upcoming.
3. Restore the network. In Settings, tap **Sync now** and wait for **Reminders synced**.
4. On phone B, tap **Sync now**. The reminder should appear in Upcoming. Edit its title, sync, then sync phone A and confirm the new title appears.
5. Delete the reminder on phone A, sync both phones, and confirm it disappears from phone B. A due reminder can also be completed to check that its occurrence is saved for later Dashboard history.

GitHub Actions builds the configured APK, runs unit tests that simulate two separate offline devices, and runs a Room persistence test on a CI Android emulator. No emulator installation is needed on your computer.

With one phone, you can still verify the live connection: sign in, turn off the network, add a reminder, close and reopen the app, and confirm it remains visible. Reconnect, tap **Sync now** in Settings, and wait for **Reminders synced**. The two-phone edit and delete check still needs a second signed-in device.

