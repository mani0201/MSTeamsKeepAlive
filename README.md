# Teams KeepAlive (Android)

Keeps your Microsoft Teams status "live" while the phone is locked, and vibrates 3–5 times when a
Teams message arrives — with a separate, stronger pattern when the message is for you.

Full specification, architecture and design:
https://claude.ai/artifact/JE7K41rr6HhEWVtvs2YEav

---

## Contents

1. [What the app does](#1-what-the-app-does)
2. [The dashboard](#2-the-dashboard)
3. [Configuration menu](#3-configuration-menu)
4. [Prerequisites](#4-prerequisites)
5. [Build the APK](#5-build-the-apk)
6. [Install and run on the phone](#6-install-and-run-on-the-phone)
7. [Package for distribution (signed release)](#7-package-for-distribution-signed-release)
8. [Azure app registration (presence and Graph alerts)](#8-azure-app-registration-presence-and-graph-alerts)
9. [Troubleshooting](#9-troubleshooting)
10. [Project layout](#10-project-layout)

---

## 1. What the app does

| Feature | How | Needs |
| --- | --- | --- |
| Keep-alive service | Foreground service + Doze-safe alarm every 1–30 min; restarts after reboot | nothing |
| Working-hours schedule | Start/end time and weekdays; overnight windows allowed | nothing |
| Vibrate on **any** Teams message | 1–5 pulses (default **3**) | Notification access, or Graph sign-in |
| Vibrate on a message **for me** | 1–5 pulses (default **5**) for 1:1 chats, @mentions and your keywords | Notification access, or Graph sign-in |
| Popup alert | For messages for me, for all, or never; optional repeating sound | Notifications |
| Keep Teams status green | Sets presence (Available, Busy, DND, BRB, Away) through Microsoft Graph | Azure app registration + sign-in |
| Metrics dashboard | Checks, presence updates, messages, messages for me, alerts, uptime, hourly chart, activity log | nothing |
| Bring Teams to front | Only when the screen is on and unlocked | Display over other apps |

Android does not let one app keep another app's process alive. Presence is therefore set on your
account through Microsoft Graph, and messages are detected from Teams' own notifications (on the
phone) and/or by polling your chats through Graph.

---

## 2. The dashboard

The app opens on a dashboard (top to bottom):

| Card | Shows |
| --- | --- |
| **Teams keep-alive** | Big **ON / OFF** with a switch, running state, last and next check, last result |
| **Teams presence** | Status being kept (e.g. Available), signed-in account, Sign in / Account button |
| **Today** (6 tiles) | Checks · Presence updates (+ errors) · Teams messages · Messages for me · Vibration alerts · Uptime |
| **Teams messages by hour** | 24-hour bar chart for today, current hour highlighted, last sender and time |
| **Quick controls** | ON/OFF switches: Keep presence, Message alerts, Any new message, Message for me, Vibrate on silent/DND, Working-hours schedule, Repeat sound, Bring Teams to front |
| **Permissions** | Each permission with **● Allowed** / **● Not allowed** and an **Allow** button that opens the right system page |
| **Test vibration** | Buttons to feel the "any message" and "message for me" patterns |
| **Recent activity** | Last 15 events: start/stop, presence changes, messages (sender only), errors |

Menu: **Settings** (full configuration) and **Reset metrics**. Daily counters reset at midnight.
Message text is never stored — only the sender name and time.

---

## 3. Configuration menu

Open **Settings** from the dashboard's top bar.

| Section | Setting | Options | Default |
| --- | --- | --- | --- |
| General | Keep-alive running | on / off | off |
| Timing | Check interval | 1, 2, 3, 5, 10, 15, 30 min | 3 min |
| | Working-hours schedule | on / off | off |
| | Start time / End time | HH:mm (24 h) | 09:00 / 18:00 |
| | Active days | Mon–Sun | Mon–Fri |
| | Hold CPU wake lock | on / off (more reliable, more battery) | off |
| Teams presence | Azure app client ID | text | empty |
| | Tenant | `organizations`, tenant ID or domain | organizations |
| | Sign in / Sign out | device-code sign-in | — |
| | Keep presence | on / off | on |
| | Status to show | Available, Busy, Do not disturb, Be right back, Away | Available |
| Message alerts | Message alerts (master) | on / off | on |
| | Alert source | Teams notifications · Microsoft Graph · Both | Teams notifications |
| | Any new message | on / off | on |
| | Vibrations for any message | 1–5 times | 3 |
| | Message for me | on / off | on |
| | Vibrations for a message for me | 1–5 times | 5 |
| | Keywords | comma-separated (e.g. your name) | empty |
| | Vibration length | 0.25 s / 0.45 s / 0.7 s per pulse | 0.45 s |
| | Vibrate on silent / DND | on / off | off |
| | Show popup notification | for me only · every alert · never | for me only |
| | Repeat sound until opened | on / off | off |
| | Alerts follow schedule | on / off | off |
| | Alert sound | system channel settings | default tone |
| | Test: any message / Test: message for me | buttons | — |
| Keep Teams app open | Bring Teams to front | on / off | off |
| Permissions & reliability | Notifications, Unrestricted battery, Alarms & reminders, Notification access, Display over other apps, Teams battery, Auto-start | Allowed / Not allowed | — |

**"Message for me"** means: any 1:1 chat message, a group/meeting message that @mentions you (or
says "mentioned you"), or any message containing one of your keywords. When a message is for you,
only the "for me" vibration plays (not both).

---

## 4. Prerequisites

Pick **one** way to build:

| Option | You need |
| --- | --- |
| **A. Docker (recommended on this PC)** | Docker Desktop running (Linux containers). Nothing else. |
| **B. Android Studio** | Android Studio Ladybug (2024.2) or newer. It installs JDK 17 and the SDK itself. |
| **C. Command line** | JDK 17+, Android SDK with platform 35 and build-tools, `ANDROID_HOME` set |

For the phone: Android 8.0 or newer, Microsoft Teams installed and signed in.

---

## 5. Build the APK

### A. Docker

From PowerShell in this folder:

```powershell
.\build-docker.ps1
```

- Uses the public image `cimg/android:2024.11` (JDK + Android SDK preinstalled). The first run
  downloads it (several GB); later builds take 2–4 minutes.
- Gradle downloads are cached in the Docker volume `teamskeepalive-gradle`.
- Output: `app\build\outputs\apk\debug\app-debug.apk` (about 6 MB).

Release build (see section 7 for signing):

```powershell
.\build-docker.ps1 release
```

### B. Android Studio

1. **File → Open** → this folder. Wait for "Gradle sync" to finish.
2. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
3. Click **locate** in the notification to find the APK.

### C. Command line

```powershell
.\gradlew.bat assembleDebug
```

---

## 6. Install and run on the phone

### Install

**USB (fastest):** enable *Developer options → USB debugging* on the phone, connect it, then:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

(`adb` comes with Android Studio's SDK, or the "platform-tools" download.)

**Without a cable:** copy the APK to the phone (Drive, email, USB storage), open it, and allow
*Install unknown apps* for the app you opened it with.

### First run checklist

1. Open **Teams KeepAlive**. On the dashboard, go through the **Permissions** card and tap
   **Allow** on every row until it shows **● Allowed**:
   - Notifications
   - Unrestricted battery
   - Alarms & reminders (Android 12+)
   - Notification access → enable *Teams KeepAlive message alerts*
2. Tap **Open** on *Teams app: unrestricted battery* → Battery → **Unrestricted**.
3. On Xiaomi / Oppo / Vivo / OnePlus / Samsung: tap **Open** on *This app: auto-start* and allow
   auto-start / background activity.
4. (Optional, for presence) **Settings → Teams presence**: paste the client ID and tenant from
   section 8, tap **Sign in to Microsoft 365**, enter the code at microsoft.com/devicelogin.
5. Set the vibration counts in **Settings → Message alerts** and try **Test vibration** on the
   dashboard.
6. Turn the big switch **ON**. The status shows **ON** in green and a "Teams KeepAlive running"
   notification appears.

### Verify it works

| Check | Expected |
| --- | --- |
| Lock the phone for 15 minutes, open the app | "Last check" is within one interval; *Checks* tile increased |
| Ask a colleague to send you a 1:1 message | Phone vibrates 5× (default); *Messages for me* +1; popup shown |
| A group message without mention | Vibrates 3× (if "Any new message" is ON); no popup by default |
| Colleague looks at your Teams status (presence enabled) | Shows the chosen status |
| Reboot the phone | Service notification comes back by itself |

---

## 7. Package for distribution (signed release)

The debug APK is signed with a debug key — fine for your own phone. To give the app to others, sign
it with your own key.

### 7.1 Create a keystore (once)

Keep this file and its passwords safe; every update must be signed with the same key.

```powershell
keytool -genkeypair -v -keystore teamskeepalive-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias teamskeepalive
```

(`keytool` ships with any JDK, including Android Studio's `jbr\bin`. With Docker only:
`docker run --rm -it -v "${PWD}:/w" -w /w cimg/android:2024.11 keytool -genkeypair ...`.)

### 7.2 Tell Gradle about the key

Create `keystore.properties` in this folder (it is git-ignored — never commit it):

```properties
storeFile=teamskeepalive-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=teamskeepalive
keyPassword=YOUR_KEY_PASSWORD
```

`app/build.gradle.kts` picks this file up automatically. Without it, the release build falls back
to the debug key so it still builds.

### 7.3 Build the release

```powershell
.\build-docker.ps1 release
```

Output: `app\build\outputs\apk\release\app-release.apk`.

For Google Play you would instead build an App Bundle (`gradlew bundleRelease` →
`app\build\outputs\bundle\release\app-release.aab`). Note that Play's policies restrict
`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, background vibration of this kind and notification
listeners, so side-loading or an internal company store (e.g. Intune / Managed Google Play
private app) is the realistic distribution route.

### 7.4 Versioning

Increase `versionCode` (integer) and `versionName` in `app/build.gradle.kts` before each release.
Phones only accept an update with a higher `versionCode` and the same signing key.

### 7.5 What to ship

| File | For |
| --- | --- |
| `app-release.apk` | Install on phones |
| `README.md` | Setup and first-run checklist |
| Azure client ID + tenant ID | Users who want presence / Graph alerts (not secret) |

Never ship `keystore.properties` or the `.jks` file.

---

## 8. Azure app registration (presence and Graph alerts)

Only needed for **Keep presence** and the **Microsoft Graph** alert source. On-device alerts work
without it.

1. portal.azure.com → **Microsoft Entra ID → App registrations → New registration**.
2. Name "Teams KeepAlive", "Accounts in this organizational directory only", no redirect URI.
3. **Authentication → Advanced settings → Allow public client flows = Yes** → Save.
4. **API permissions → Add → Microsoft Graph → Delegated**: `User.Read`, `Presence.ReadWrite`,
   `Chat.Read`, `offline_access`.
5. Copy **Application (client) ID** and **Directory (tenant) ID** into the app's Settings.

If your company blocks user consent, an admin has to grant it. Check that your company's policy
allows status overrides before using the presence feature.

---

## 9. Troubleshooting

| Symptom | Fix |
| --- | --- |
| Status stays **OFF** after switching on | Allow Notifications; on Android 14 also check the app isn't "Restricted" in battery settings |
| "Last check" is far in the past while locked | Allow Unrestricted battery + Alarms & reminders; enable auto-start on Chinese OEM phones; or turn on *Hold CPU wake lock* |
| No vibration on Teams messages | Notification access must be **Allowed**; Teams' own notifications must be on; Teams battery Unrestricted; try **Test vibration** |
| No vibration on silent mode | Turn on *Vibrate on silent / DND* |
| Vibrates twice for one message | Shouldn't happen (duplicates are merged for 10 min); if alert source is "Both", switch to one source |
| "Presence error: Graph 403" | Admin consent missing for `Presence.ReadWrite` |
| "Sign in again" | Refresh token expired or revoked; sign in again from Settings |
| Docker build: "Could not initialize native services" | Use `build-docker.ps1` (runs as root with a writable cache) |

Logs: `adb logcat -s TeamsKeepAlive`

---

## 10. Project layout

| Path | Role |
| --- | --- |
| `app/src/main/java/com/teamskeepalive/MainActivity.kt` | Dashboard |
| `…/SettingsActivity.kt`, `SettingsFragment.kt`, `res/xml/preferences.xml` | Configuration menu |
| `…/App.kt` | Applies setting changes (start/stop service, fresh check) |
| `…/KeepAliveService.kt` | Foreground service, status notification, optional wake lock |
| `…/TickScheduler.kt`, `Receivers.kt` | Doze-safe alarm, tick and boot receivers |
| `…/KeepAliveWorker.kt` | One check: schedule, presence, Graph poll, Teams nudge |
| `…/AlertManager.kt`, `Buzzer.kt` | De-duplication, "for me" decision, N-pulse vibration, popup |
| `…/TeamsNotificationListener.kt` | Reads Teams notifications |
| `…/GraphClient.kt`, `Http.kt`, `MessagePoller.kt` | Microsoft Graph sign-in, presence, chat polling |
| `…/Metrics.kt`, `HourlyBarsView.kt` | Dashboard counters, activity log, hourly chart |
| `…/Permissions.kt` | Permission checks and settings shortcuts |
| `build-docker.ps1` | One-command Docker build |
