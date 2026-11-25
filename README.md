# CHRONOS

A native Android personal assistant for reminders, scheduling, and focus timers.

## What it does

- **Reminders** use Android's alarm APIs and persist in Room. Future reminders are rescheduled after a reboot.
- **Smart schedules** can be reviewed before handoff to Android Clock. Date-specific schedules can use an in-app alarm or open a draft in Android Calendar.
- **Focus timers** open Android Clock with 15-, 25-, or 45-minute countdowns.
- **Optional messaging features** use Android notification access. Enable the integration only on a device and account you control.

## How it works

Event sources such as alarms and notifications wake the app's background components. Room stores reminders and schedules across process restarts. Android Clock and Calendar handle external actions through standard intents, with an explicit review step for Clock schedules.

## Development

The Android app lives in `app/` and uses Kotlin, Jetpack Compose, and Gradle. Open the project in Android Studio and sync Gradle. The app requires Android 8.0 (API 26) or newer. Use the build configuration and example environment file as references for local setup. Keep credentials and signing keys outside version control.

Build and install instructions depend on your local signing setup. See [CHANGELOG.md](CHANGELOG.md) for changes and known platform constraints.

## Copyright

Copyright © 2026 Naveen C M for original CHRONOS contributions. Third-party components retain their respective copyright and license terms.
