# TV Limit — Parental Schedule & Screen-Time Lock for Android TV

[![Platform](https://img.shields.io/badge/Android%20TV-8.0%2B%20(API%2026%2B)-38BDF8?logo=android&logoColor=white)](https://github.com/psyhlo/tv-time-limit)
[![Size](https://img.shields.io/badge/APK%20Size-~70%20KB-4ADE80)](https://github.com/psyhlo/tv-time-limit/releases)
[![Languages](https://img.shields.io/badge/Languages-English%20%7C%20Български-818CF8)](#features)
[![License](https://img.shields.io/badge/License-MIT-94A3B8)](LICENSE)

A lightweight, **100% free & ad-free** parental control app for Android TV / Google TV (tested on Philips Android TV). Set flexible daily schedules with multiple time windows, enforce daily screen-time limits, lock the TV with a masked PIN, protect TV Settings & uninstalls, and manage everything from your phone over Wi-Fi.

---

## Features

* **Flexible Multi-Interval Schedules** — Switch between **Weekdays / Weekend** or **Per-Day (Mon–Sun)** mode. Add as many allowed time windows per day as you need (e.g., `07:30–08:00` in the morning and `13:00–20:00` in the afternoon/evening), or block a whole day.
* **Daily Screen-Time Limit** — Optional daily cap (separate for weekdays and weekends), pauses automatically in Standby, resets at midnight.
* **5-Minute Warning Banner** — Non-intrusive top-right countdown banner 5 minutes before lock.
* **Full-Screen Lock + Media Stop** — Opaque fullscreen lock screen pauses Live TV, HDMI inputs, YouTube, and Netflix, and displays the next unlock time.
* **PIN-Protected Settings & Uninstall** — Requires PIN on every app open, protects TV Settings & app uninstallation, supports physical `0–9` remote keys (masked `●` dots so kids can't see your PIN), and requires old PIN + confirmation to change.
* **Dynamic Quick Control** — One-click `+15 min`, `+30 min`, `+1 hour`, `+2 hours`, `Until end of day`, or `Lock now`.
* **PIN-Protected Wi-Fi Web Panel** — Manage schedules and quick timers from your phone or PC at `http://<TV_IP>:8888` (locked behind your PIN).
* **Auto-Start on Boot** — Direct-Boot aware service restarts automatically after power loss or reboot.
* **Auto Localization** — Automatically switches between **English** and **Bulgarian** based on the TV / browser locale.

---

## Screenshots

| PIN Entry | Lock Screen |
| :---: | :---: |
| ![PIN Gate](docs/screenshots/01_pin_gate.png) | ![Lock Screen](docs/screenshots/02_lock_screen.png) |

| Quick Actions (after PIN) | Settings & Quick Control |
| :---: | :---: |
| ![Lock Actions](docs/screenshots/03_lock_actions.png) | ![Settings](docs/screenshots/04_settings.png) |

| Schedule Overview | Multi-Interval Editor |
| :---: | :---: |
| ![Schedule](docs/screenshots/05_schedule.png) | ![Intervals](docs/screenshots/06_intervals.png) |

---

## Quick Install (Recommended — via Wi-Fi ADB)

1. Download `TVLimit.apk` from the [Releases](https://github.com/psyhlo/tv-time-limit/releases) page (or clone this repo and run `./build.sh`).
2. On your Android TV, enable **USB Debugging**:
   * Go to **Settings → Device Preferences → About → Build** and press **OK 7 times** to unlock Developer Options.
   * Go back to **Developer Options** and enable **USB Debugging**.
   * Note your TV's IP address under **Settings → Network & Internet**.
3. Run the installer script from your computer (installs the APK and grants all required permissions automatically):
   ```bash
   ./install.sh <TV_IP>
   ```
4. Accept the debugging confirmation popup on your TV.
5. Open **TV Limit**, enter the default PIN **`1234`**, and **change it immediately** in Settings.
6. You can now disable **USB Debugging** on the TV.

---

## Manual Install (via USB Flash Drive)

1. Download `TVLimit.apk` from [Releases](https://github.com/psyhlo/tv-time-limit/releases) and copy it to a USB flash drive.
2. Plug the USB drive into your TV and open a file manager (e.g., *Cx File Explorer* or *FX File Explorer* from Google Play).
3. Select `TVLimit.apk` and install it (allow *"Install unknown apps"* for the file manager if prompted).
4. Open **TV Limit** from your TV Apps row (default PIN: **`1234`**) and grant the two permissions shown at the top:
   * **Display over other apps** (`Settings → Apps → Special app access → Display over other apps → TV Limit`)
   * **Usage access** (`Settings → Apps → Special app access → Usage access → TV Limit`) — enables PIN protection for TV Settings and app uninstallation.
5. Change your PIN and configure your schedule.

---

## Web Control Panel

While on the same Wi-Fi network as your TV, open:

```text
http://<TV_IP>:8888
```

The exact URL is also displayed inside **TV Limit** Settings on your TV. All endpoints are protected by your parental PIN (`HttpOnly` session cookie). Changing the PIN on the TV immediately invalidates all active web sessions.

---

## Build from Source

No Gradle required — builds directly with Android SDK tools (`aapt2`, `javac`, `d8`, `zipalign`, `apksigner`):

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./build.sh
```

The signed APK is output as `TVLimit.apk`. You can customize signing via `KEYSTORE_PATH`, `KEYSTORE_PASS`, and `KEYSTORE_ALIAS` environment variables.

## License

[MIT](LICENSE)
