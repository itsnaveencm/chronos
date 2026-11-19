# Changelog

All notable changes to the CHRONOS project will be documented in this file.

## [4.0.0] - Chronos Major Update 04: Smart Scheduling, Android Clock Integration & Complete App Rebranding v1

### Added
- **Smart Scheduling System & Android Clock Integration**:
  - Direct integration with the Android Clock application using standard `AlarmClock.ACTION_SET_ALARM` with extras (`EXTRA_HOUR`, `EXTRA_MINUTES`, `EXTRA_MESSAGE`, `EXTRA_DAYS`, and `EXTRA_SKIP_UI = false`).
  - Discrete Room entity `ScheduleEntity` with comprehensive lifecycle states: `DRAFT`, `REVIEW_PENDING`, `HANDOFF_PENDING`, `HANDED_OFF`, `USER_CONFIRMED`, `FALLBACK_REQUIRED`, `CANCELLED`, `FAILED`, and `COMPLETED`.
  - Non-destructive Room migration `MIGRATION_3_4` bumping database to version 4 while strictly preserving all existing user records (`conversations`, `tasks`, `memories`, `approvals`, `chat_messages`, `reminders`, `contacts`).
  - Pre-handoff **Schedule Review Dialog** disclosing exact parameters (time, days, label, destination) with clear user disclosure before launching Clock.
  - Post-handoff **Clock Confirmation Dialog** prompting the user upon returning to Chronos ("Did you save this alarm in Clock?") with options to confirm saved, retry handoff, or keep as an in-app alarm.
  - **Date-Specific Fallback System**: Clarifies Android Clock limitation for arbitrary future dates, providing explicit user choices: Option A (Chronos internal exact alarm via `AlarmManager`), Option B (Android Calendar event via `Intent.ACTION_INSERT`), Option C (Cancel).
  - **Quick Countdown Timers**: One-tap triggers for 15-minute, 25-minute, and 45-minute focus timers dispatched via `AlarmClock.ACTION_SET_TIMER`.
  - **Honest Cancellation Workflow**: Truthful notice explaining Android security policies prevent 3rd-party apps from deleting system Clock alarms, offering a direct shortcut to open Clock.
  - Dedicated **Smart Schedule Hub** embedded into the Tasks screen with full creation, day selector chips (Mon–Sun), weekday/daily presets, and real-time status badges.

### Changed & Rebranded (THAKKU -> CHRONOS)
- **Personification of Time (Chronos)**:
  - Official rebranding across app metadata, launcher labels, build configurations, and user interfaces while strictly preserving `applicationId = "com.aistudio.thakku.qvmzkp"`, package namespaces, and signing configurations for zero-loss upgrades.
  - Updated `metadata.json` (`name: "Chronos"`) and `strings.xml` (`app_name = "Chronos"`).
  - Updated `settings.gradle.kts` (`rootProject.name = "Chronos"`).
  - Updated Top Bar title from `THAKKU` to `CHRONOS` with subtitle `"Smart Scheduling • Master of Time"`.
  - Renamed high-priority notification channel to `chronos_active_channel` ("Chronos Active Assistant").
  - Rebranded assistant dialogues, voice prompts, Gemini system prompts, WhatsApp simulator labels, and pet companion descriptions to Chronos.
  - Rebranded emergency kill-switch hibernation overlay to "Chronos is Hibernating".
- **Custom Adaptive Launcher Icon**:
  - Designed and generated a minimalist monochrome frosted glass and silver hourglass with Greek Chronos geometric time symbol on solid `#020304` background.
  - Formatted adaptive foreground in 66dp safe zone (`ic_launcher_foreground.xml`) and solid `#020304` background layer (`ic_launcher_background.xml`).
  - Generated PNG launcher and round launcher assets across all five density buckets (`mdpi`, `hdpi`, `xhdpi`, `xxhdpi`, `xxxhdpi`).

## [3.2.0] - Major Update 03: Bottom Navigation Dock Redesign & Physical Device Crash Fix

### Added & Improved
- **Bottom Navigation Dock Redesign (`ThakkuBottomBar.kt`)**:
  - Implemented a floating frosted glass navigation dock following the monochrome black-and-smoky-white glass design identity.
  - Layered deep vertical gradient (`#17191D` to `#08090B`) with specular white highlight border (`0x66FFFFFF` to `0x0DFFFFFF`).
  - Max-width responsive container (`widthIn(max = 520.dp)`) ensuring balanced, non-distorted layout across phones, foldables, and tablets.
  - Touch targets adhering strictly to 48dp+ Android accessibility standards with minimum height of 52dp.
  - Spring-animated selected item pill background (`Color(0x33FFFFFF)`), specular white border, and subtle active luminous dot indicator.
  - Approvals badge cleanly offset (`9+` formatting) without obscuring the Tasks icon.
  - Full system gesture navigation inset compliance (`WindowInsets.navigationBars`).
  - Zero green or flat Material components.

### Fixed (Physical Android Device Crash Investigation)
- **Android 14+ (API 34) Context-Registered BroadcastReceiver Crash**:
  - Resolved `SecurityException: One of RECEIVER_EXPORTED or RECEIVER_NOT_EXPORTED should be specified` in `DeviceManager.kt`.
  - On physical devices running Android 14+, unregistered context receivers without an explicit export flag throw a fatal crash on startup.
  - Specified `Context.RECEIVER_NOT_EXPORTED` on API 33+ with defensive try-catch fallback.
- **Room SQLite Migration Crash Protection**:
  - Added explicit `MIGRATION_1_2` and `MIGRATION_1_3` migrations in `ThakkuDatabase.kt` to prevent `IllegalStateException: Room cannot verify the data integrity / A migration from 1 to 3 was required but not found` on physical devices upgrading from v1 builds.
- **NotificationListenerService Rebind Safety**:
  - Verified defensive try-catch handling around `requestRebind` preventing `SecurityException` on OEM ROMs (MIUI, ColorOS, OneUI).

## [3.1.0] - Major Update 03: Visual Correction – Monochrome Frosted Glass System

### Changed & Corrected
- **Complete Green Theme Removal**:
  - Entirely eliminated green accents, emerald lights, sage tints, and colourful glowing halos from the entire application.
  - Converted all 19 application files to the approved monochrome black, charcoal, smoky grey, and frosted-white color identity:
    - Primary Canvas: `#020304` (Deep Black)
    - Secondary Background: `#08090B`
    - Dark Frosted Glass: `#17191D`
    - Medium Frosted Glass: `#292C31`
    - Frosted White Highlights: Translucent white (`Color(0x33FFFFFF)`, `Color(0x4DFFFFFF)`, `Color(0x66FFFFFF)`)
    - Primary Text: `#F5F5F5`
    - Secondary Text: `#B9BBC0`
    - Muted Text: `#858990`
    - Glass Borders: Specular white & silver gradient strokes.
- **Screen & Component Visual Corrections**:
  - **Color Tokens & Theme (`Color.kt`, `Theme.kt`)**: Replaced `Sage`, `DeepGreen`, `WhatsAppGreen` and all emerald tokens with `FrostedWhite`, `SilverAccent`, `MediumGlass`, and pure translucent white layers.
  - **Thakku Mascot (`ThakkuMascot.kt`)**: Replaced green hood and antenna with smoky charcoal hood, digital white visor eyes, and sleek silver antenna.
  - **Navigation Bars (`ThakkuTopBar.kt`, `ThakkuBottomBar.kt`)**: Replaced green halos, online dots, active indicator lines, and tab badges with frosted white and specular silver.
  - **Assistant Screen (`AssistantScreen.kt`)**: All suggestion chips, thinking step badges, mood selectors, and chat bubbles converted to pure dark/medium frosted glass and white highlights. Preserved the 3-card visible carousel (`Chat`, `Tasks`, `Workspace`).
  - **Workspace Screen (`WorkspaceScreen.kt`)**: Replaced all WhatsApp simulator green buttons (`#25D366`), toggle switches, owner mode pills, contact cards, and reminders with monochrome frosted glass.
  - **Tasks & Weekly Chart (`TasksScreen.kt`, `TaskHistoryScreen.kt`, `TaskCompletionWeeklyChart.kt`)**: Chart bars, progress fills, and filter tabs updated from green to luminous frosted white and silver gradients.
  - **Pet Screen (`PetScreen.kt`)**: Replaced green breathing halo and bubble icons with soft white/silver diffused glow.
  - **Maps Screen (`MapsScreen.kt`)**: Black canvas with dark charcoal park geometries, white route paths, and specular silver search chips.
  - **Memory & Approvals Screens (`MemoryScreen.kt`, `ApprovalsScreen.kt`)**: Category pills, action buttons, and risk tags updated to monochrome frosted glass.
  - **Quick Settings & Dialogs (`QuickSettingsDrawer.kt`, `InstallModal.kt`, `MessageDetailModals.kt`)**: Sliders, toggles, and detail sheets restyled in frosted white/charcoal.
- **Architectural & Logic Preservation**:
  - Preserved 100% of Room SQLite schema, contact persistence, WhatsApp NotificationListenerService quick-reply interception, Gemini 3.8 Flash integrations, and personal handover mechanisms.

## [3.0.0] - Major Update 03: Full-App Premium Frosted Glass UI Redesign v1

## [2.0.0] - Major Update 02: Power, Persistence & Event-Driven Background Engine v1

### Added
- **Room Contact Persistence**: Added `ContactEntity` and `ContactDao` to `ThakkuDatabase` (v3) making SQLite the single authoritative source of truth.
- **Stable Contact Identification**: Normalized phone numbers (10 digits) and display names to ensure contact toggles remain persistent across restarts, re-syncs, and device reboots.
- **Safe Database Migration**: Added `MIGRATION_2_3` in `ThakkuDatabase` to safely create the `contacts` table and indexes without data loss. Replaced destructive database migration.
- **SharedPreferences Migration**: Implemented safe, recoverable one-time migration importing pre-existing contact toggles from SharedPreferences into Room SQLite.
- **Event-Driven Reminders**: Connected `ReminderManager` directly to `BackgroundTaskScheduler`, scheduling exact system alarms via `AlarmManager` for user-facing reminders.
- **Reboot Recovery (`ThakkuBootReceiver`)**: Registered broadcast receiver for `ACTION_BOOT_COMPLETED` and `ACTION_MY_PACKAGE_REPLACED` to automatically query active reminders from Room and re-register them with `AlarmManager`.
- **Power Optimization**: Added support for windowed inexact background tasks (`setWindow`) to enable Doze batching, using exact alarms strictly for time-critical user reminders.
- **Update 02 Unit Tests**: Added 8 automated tests in `WhatsAppBotListenerTest` verifying contact persistence, stable identification, device sync toggle preservation, reminder scheduling, cancellation, duplicate prevention, and boot recovery.

### Changed
- Refactored `ContactsManager` to query and persist to Room SQLite while maintaining SharedPreferences as a secondary fallback.
- Updated `ThakkuTaskAlarmReceiver` to handle `ACTION_TRIGGER_REMINDER` and safely handle `goAsync()`.
- Updated `ThakkuViewModel.syncOnAppOpen` to reschedule active reminders on app open.
- Declared `RECEIVE_BOOT_COMPLETED` permission in `AndroidManifest.xml`.

### Fixed
- Fixed critical bug where enabled contact toggles and custom contacts disappeared after process termination or 48 hours of inactivity.
- Fixed unscheduled reminders issue where reminder records were inserted in the database but never triggered system alerts.
- Fixed trailing `"at"` artifact in natural language reminder description parser.
