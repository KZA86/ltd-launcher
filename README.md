# ⏱️ To!Do — a productivity launcher for Android

<div align="center">

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Views-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![APK](https://img.shields.io/badge/APK-~100_KB-6340DA?style=for-the-badge)
![Dependencies](https://img.shields.io/badge/dependencies-zero-F87C45?style=for-the-badge)
![Version](https://img.shields.io/badge/version-0.9.1-444365?style=for-the-badge)

**A home screen that is a to-do list.**
*Daily goals with streaks, monthly goals, a focus timer, spaced-repetition reviews and a calendar — in a tiny launcher you can drive with the volume keys.*

</div>

---

## 🌟 Overview

**To!Do** replaces Android's icon grid with a home screen built around what you need to do today. It is designed for modest phones (developed and tested on a Motorola One Fusion, Android 11): no external libraries, nothing running in the background, and a final APK of about 100 KB.

The interface follows the system language — English by default, Portuguese on phones set to Portuguese.

---

## 📸 Screenshots

| Home (dark) | Home (light) | Volume navigation |
| :---: | :---: | :---: |
| ![Home, dark theme](screenshots/01-home-dark.png) | ![Home, light theme](screenshots/02-home-light.png) | ![Volume-key cursor](screenshots/03-volume-navigation.png) |

| Focus timer | New task + review reminder | Habit heatmap |
| :---: | :---: | :---: |
| ![Focus timer](screenshots/04-focus-timer.png) | ![Task dialog](screenshots/05-task-dialog.png) | ![Heatmap](screenshots/06-heatmap.png) |

| App drawer + folders | Commands | Calendar |
| :---: | :---: | :---: |
| ![App drawer](screenshots/07-app-drawer.png) | ![Command bar](screenshots/08-commands.png) | ![Calendar](screenshots/09-calendar.png) |

---

## 🏗️ Screen layout

```
┌─────────────────────────────────────────────────┐
│ ROM 26.7/64G  RAM 2.1/3.6G             ⚡BAT 82% │  ← each item can move to any corner
│ 14:38  Wed, Dec 23                           ⚙  │  ← tap the date for the calendar
│        good afternoon                           │
│ Day 61% ───  Month 72% ───  Year 97% ───        │  ← optional
│                                                 │
│ Focus          Calculus ch. 3    24:52   ■ stop │  ← focus timer (optional)
│ Priorities   ┌ ☐ Finish the report            ┐ │
│              └ ☐ Call the dentist             ┘ │
│ Reviews        ☐ ↻ Biology · review · 7 days    │
│ Today          ☐ Buy coffee                     │
│ Daily goals    ☑ Read 30 min              🔥 12 │
│ Monthly goals  ☑ Workouts                  7/10 │
│                                                 │
│ [ > search… ]  [♫] [🐉] [📖] [＋]                │  ← search/commands + 4 shortcuts
└─────────────────────────────────────────────────┘
 swipe ↑ : app drawer (alphabetical, with folders)
```

---

## ✨ Features

- **📋 Tasks and goals on the home screen**
  - *Today's task* — disappears the day after it's done.
  - *Daily goal* — 🔥 streak and personal best; **the day rolls over at 3 a.m.**, not at midnight.
  - *Monthly goal* — N times a month with a progress bar; each check frees up again after 6 hours.
  - *3 daily priorities* pinned at the top.
  - *Heatmap* (16 weeks) for every daily goal.
- **↻ Spaced-repetition reviews** — when you finish a task, reviews are scheduled at 1 day, 3 days, 7 days, 15 days, 1 month, 1½ months and 2 months (pick which). Reminder at 9 a.m. on the day.
- **⏱️ Focus timer (Pomodoro)** — 25/5 min, optional for every session, for study tasks. Countdown on the home screen and in the notification; minutes are tracked per task and per day.
- **🔊 Volume keys navigate** — Vol↓/Vol↑ move the cursor on the home screen, in the app drawer and in the calendar; **hold Vol↓ to select**, hold Vol↑ to exit.
- **📅 Calendar** — month and week views with the phone's Google Calendar events (no login, no internet). Tap to open the event in Google Calendar; "+ event" creates one on the selected day.
- **🔎 App search** by name (accent-insensitive, matches inside names, most-used first).
- **📁 App drawer** — alphabetical with a letter index, **folders** you create and hidden apps.
- **🎵 4 shortcuts** showing each app's logo or an emoji you pick (long-press Spotify for ⏮ ⏯ ⏭).
- **💾 Storage, RAM and battery** on the screen edges — each in any corner; when together, always in the order ROM · RAM · BAT.
- **🌗 Light/dark theme** that follows the system, in the logo's colors (purple, orange for actions, cream in light mode). Prefer the big clock with a date tile? Turn on the classic layout in Settings.
- **🏠 Asks to become the default launcher** when opened, if it isn't yet.
- **🎨 Custom colors** — Settings lists every part of the palette (background, cards, text, accent…) with its HEX code; change any of them, separately for light and dark mode.
- **🙈 Hidden apps with a password** — hidden apps never appear in the list; hold Vol↑ in the app drawer to reveal them. Optional password with a recovery question (stored only as a salted SHA-256 hash).
- **💾 Export / import** — all tasks, goals, history and settings in one `.zip` (Settings → Data), for backups or moving to a new phone.
- **📌 One app menu everywhere** — long-press any app (list or shortcut) for its own shortcuts (e.g. "New tab", "Search"), To!Do options, app info and uninstall.
- **🖼️ App logos** — shortcut buttons can show the app's logo or an emoji; the drawer can show app icons.
- **⏰ Tap the clock** to open the phone's clock app.

---

## ⌨️ Commands (in the search bar)

Without a prefix, the bar **searches apps**. With a prefix, it becomes a command:

| Command | Example | What it does |
| :--- | :--- | :--- |
| **`t`** | `t Buy coffee` | Today's task |
| **`p`** | `p Finish the report` | Daily priority (max. 3) |
| **`s`** / **`e`** | `s Calculus ch. 3` | Study task (with ▶ timer) |
| **`r`** | `r Calculus ch. 3` | Study task with reviews from 1 day to 2 months |
| **`d`** | `d Read 30 min` | Daily goal (🔥 streak) |
| **`m`** | `m Workouts 12` | Monthly goal (12 times) |
| **`focus`** | `focus 50` | Free focus timer (minutes) |
| **`calendar`** | `calendar` | Opens the calendar |
| **`?`** / **`help`** | `?` | Lists the commands |

Portuguese words work too (`foco`, `agenda`, `ajuda`).

---

## 🛠️ Tech

- **Language:** Kotlin with **plain Android Views** (no AndroidX, no Compose)
- **Data:** SQLite directly (`SQLiteOpenHelper`), no Room
- **Calendar:** `CalendarContract` (reads the calendars already synced on the phone)
- **Reminders:** `AlarmManager` + notifications — nothing keeps running in the background
- **Minimum:** Android 8.0 (API 26) · **Target:** Android 16 (API 36) · no native code (runs on any CPU)
- **Languages:** English (default) and Portuguese, following the system
- **Tests:** JUnit for the date rules (3 a.m. day, streaks, 6-hour rule, reviews, commands)

```
app/src/main/java/com/focolauncher/app/
├── MainActivity.kt        home screen, keys, drawer and calendar
├── apps/                  app list, search, folders
├── calendar/              calendar (CalendarContract)
├── commands/              search-bar commands
├── data/                  database, tasks, streaks, reviews
├── focus/                 focus timer (Pomodoro)
├── home/                  header, list, shortcuts, indicators, dialogs
├── review/                review reminders
└── ui/                    palette (light/dark) and components
```

---

## 🚀 Building

### Requirements
- JDK 17
- Android SDK (platform 36, build-tools 36) — or Android Studio

### Steps
```bash
git clone https://github.com/KZA86/ltd-launcher.git
cd ltd-launcher
./gradlew testDebugUnitTest   # rule tests
./gradlew assembleDebug       # debug APK
```

**Signed APK (to install on other phones):** create your key with `keytool`, copy `keystore.properties.example` to `keystore.properties`, fill it in and run `./gradlew assembleRelease`. The key and passwords are **never** committed.

### Using it as your home screen
Install the APK and open **To!Do** — it asks to become the default launcher. (Or press Home and pick **To!Do** → **Always**.)

---

## 🔐 Permissions

| Permission | Why |
| :--- | :--- |
| Read calendar | Show your events in the calendar |
| Notifications | Focus timer and review reminders (Android 13+) |
| Exact alarm | End the focus timer on time (Android 12 only) |
| Run at startup | Reschedule review reminders after a reboot |

No internet access. No data leaves the phone.

---

## 📄 License

Distributed under the MIT License. See `LICENSE`.
