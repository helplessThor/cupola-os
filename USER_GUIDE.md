# Cupola OS — Complete User Manual & Car Head Unit Installation Guide

**Cupola OS** (`com.cupolaos.launcher`) is an ultra-lightweight (~100 KB), zero-bloat Android Car Launcher engineered specifically for 9" aftermarket Android head units such as the **Pricol Xenos** (1280×720 IPS, 2 GB RAM, Android 11/12) and compatible with any Android 8.0+ (`minSdk = 26`) device.

---

## 1. Dashboard Overview & Touch Controls

Cupola OS uses a zero-scroll **3-Zone Panoramic Instrument Layout** (`14% Left Rail / 48% Center Deck / 38% Right Column`) in landscape and automatically stacks into a zero-scroll vertical layout in portrait.

### Left Rail (Controls & App Dock)
| Control | Action | Description |
|---|---|---|
| **Cupola Mark** (top-left) | Tap | Opens **Settings & Diagnostics (`CFG`)**. |
| **Status Badges** (`GPS`, `BT`, `NET`) | Indicator | Green = active lock/connection; Amber = searching/no GPS fix; Muted = off/offline. |
| **ECLIPSE** | Tap | Instant 1-tap highway night stealth mode: drops screen to pure `#050505` with dim amber Speedometer, Clock, `MUTE`, and `EXIT ECLIPSE`. |
| **CFG** | Tap | Opens **Settings & Diagnostics**. |
| **4 Dock Slots** (`+` or App Name) | **Tap** / **Long-Press** | Tap launches bound app (or opens picker if empty). **Long-press** opens the App Picker (includes hidden OEM head-unit packages like ZLink, TLink, CarLink, AutoKit, FM Radio, DSP EQ). |
| **APPS** (below dock slots / next to Mute in portrait) | Tap | Opens the full-grid **All Apps Drawer** with real app icons, instant search, and `ALL APPS` / `OEM / HEAD UNIT` tabs. Tap any tile to launch, or **long-press** any tile to pin it directly to Dock Slots 1–4 or open App Info. |
| **MUTE** (bottom, oversized 88dp+) | Tap | Toggles media audio mute (`AudioManager.ADJUST_MUTE`). Turns solid red (`MUTED`) when active. |

### Center Deck (Telemetry, Vehicle & Fuel)
| Element | Action | Description |
|---|---|---|
| **Top Telemetry Bar** (`HDG`, `ALT`, `TRIP`) | Indicator | **HDG**: Live magnetic compass heading while parked; switches automatically to GPS course-over-ground above 5 km/h. **ALT / Incline**: Mean Sea Level (MSL) altitude (EGM96 geoid-corrected for India & global regions); road incline `%` appears only while driving `>= 15 km/h` to avoid indoor drift. **TRIP**: Live auto-recorded trip distance & elapsed time. |
| **Speedometer Octagon** | **Tap** / **Long-Press** | Kalman-filtered GPS speed (snaps `< 3 km/h` drift cleanly to `0`). Auto-swaps to Clock + Date after 15s stationary (configurable). Flashes red octagonal ring + `OVERSPEED` badge + subtle chime above speed limit. **Tap** opens **Trips, Last-Parked Pin & 0–60 / 0–100 Sprint Timer**. **Long-press** toggles Eclipse mode. |
| **OBD-II Micro-Strip** (optional) | Indicator | Hidden (0 RAM) unless enabled in `CFG`. Displays live Battery Voltage (`V`), Coolant Temp (`°C`), Engine `RPM`, and `DTC` count via ELM327 Bluetooth SPP. |
| **Vehicle Studio View** | Tap | Photorealistic 3D studio render (5 models + custom paint tint + custom gallery photo) with live **Dynamic Cockpit Effects**: auto Night headlight beams, GPS-deceleration red brake-light flare (`BRAKE`), speed-synced animated road ticks (0% CPU when parked), and OBD-II engine-bay fault callouts (overheat/battery/DTC). Tap opens Vehicle Garage. |
| **Fuel Range Bar** (`DTE`, `AVG`, `MONTH`) | Tap | Live GPS-decremented Distance-To-Empty (`DTE`), rolling `KM/L`, and current month fuel spend. Turns **Amber < 60 km** and **Red < 30 km**. Tap opens the built-in **Fuel Log** drawer to log fill-ups or delete entries. |

### Right Column (Navigation, Media & Weather)
| Element | Action | Description |
|---|---|---|
| **MAPS** (oversized 88dp+) | Tap | Launches your configured Maps app (auto-detects Google Maps or lets you pick any nav app). |
| **HOME / WORK** | **Tap** / **Long-Press** | **Tap** starts turn-by-turn navigation directly to your saved GPS pin (if unset, opens pin editor). **Long-press** saves your current GPS fix or lets you enter coordinates manually. |
| **Universal Media Controller** | Tap `PREV` / `PLAY-PAUSE` / `NEXT` | Reads live album art, title, artist, and source from Spotify, YouTube Music, Radio, etc. via `NotificationListenerService`. If your OEM head unit blocks Notification Access, transport buttons automatically fall back to system media `KeyEvent`s. |
| **Weather & AQI Strip** | Tap | Free **Open-Meteo** weather & US AQI (0.01° rounded coordinates for privacy, 30-min offline cache, zero API key). Displays dynamic weather icons (Clear, Cloudy, Fog, Rain, Thunderstorm, Snow, Offline) and high-visibility **Hazard Banners** (`THUNDERSTORM`, `HEAVY RAIN`, `DENSE FOG`, `POOR AQI`). Tap forces a manual refresh when online. |

---

## 2. All Settings (`CFG`) Reference

### 1. Permissions Checklist
- **Location (GPS Speed & Solar):** Required for speed, trips, MSL altitude, offline sunrise/sunset theme, and local weather.
- **Notification Access (Media):** Allows reading song title, artist, and album art from active music apps.
- **Default Home Launcher:** Sets Cupola OS as the car's boot Home screen.
- **Bluetooth (OBD-II & Handover):** Required on Android 12+ to list paired phones and ELM327 dongles.
- **Install Unknown Apps (Updates):** Allows installing future Cupola OS APK updates directly on the head unit.

### 2. Head-Unit Diagnostics
- **RAM & SoC Temp:** Shows live available/total RAM and SoC thermal sensor readout (`/sys/class/thermal`).
- **TRIM RAM:** Runs a safe garbage collection pass and reports Cupola OS heap usage.

### 3. Xenos Android 11/12 ADB Commands
- One-tap copyable ADB commands for head units whose OEM firmware hides Android's Notification Access or Default Home menus.

### 4. Display & Solar Theme
- **Theme Mode:** Cycles `NIGHT` (dark instrument cluster), `DAY` (high-glare warm alabaster), and `ECLIPSE` (pure `#050505` dim amber stealth).
- **Offline NOAA Solar Auto Day/Night:** Uses pure astronomical math from your last GPS fix (no internet needed) to switch between Day and Night at sunrise/sunset.
- **Auto-Swap Speed to Clock (>15s Stationary):** Shows large tabular clock + date when parked for >15 seconds; switches back to speed as soon as you move.
- **Cold-Boot Welcome Chime & Banner:** Plays a subtle tone and shows a 1.6s `CUPOLA OS` banner on cold boot.

### 5. Vehicle & Fuel
- **Car Silhouette:** Cycles `EON MAGNA+` (3D-ish Red Passion), `HATCHBACK`, `SEDAN`, and `SUV`.
- **Paint Hex Color:** Enter any hex color (default `#C41E2A` Hyundai Red Passion) — automatically recalculates 3D highlight/shadow planes.
- **Custom Car Gallery Photo:** Pick a photo of your actual car (automatically downsampled to ≤480×270 for minimal RAM).
- **Fuel Tank Capacity & Currency:** Set tank size in liters (e.g., `32` L for Hyundai Eon) and currency prefix (`Rs`, `$`, `EUR`).
- **Default Maps Package:** Override which navigation app `MAPS`, `HOME`, and `WORK` launch.

### 6. Driving Telemetry & SDVC
- **Overspeed Alert Limit:** Cycles `OFF`, `60`, `80`, `100`, `120` km/h.
- **Overspeed Subtle Chime:** Toggles the debounced audible alert when exceeding the limit.
- **Speed-Dependent Volume (SDVC):** Off by default. Smoothly steps media volume `+1` at 60 km/h and `+2` at 90 km/h with 5 km/h hysteresis so traffic fluctuations never cause volume hunting.
- **Background Foreground Trip Service:** Optional persistent-notification GPS service that keeps logging trip distance even while Maps/Spotify is in the foreground (zero wake-locks).

### 7. CarPlay / Android Auto Handover
- **Receiver App:** Scans and lists installed projection receivers (`ZLink`, `TLink`, `CarLink`, `AutoKit`, `OpenHeadUnit`).
- **Trigger Paired Phone MAC:** Pick your paired phone from Bluetooth bonded devices.
- **Auto-Launch Projection on Phone BT Connect:** Automatically launches your projection app when that specific phone connects via Bluetooth.

### 8. OBD-II (ELM327 Bluetooth SPP)
- **Enable OBD-II Telemetry Strip:** Off by default (zero RAM & zero Bluetooth overhead when off).
- **ELM327 Dongle MAC:** Pick your paired Bluetooth ELM327 adapter (`OBDII` / `V-LINK` / etc.).
- **Read DTC (Mode 03) / Clear DTC (Mode 04):** Reads and clears standard engine diagnostic trouble codes (`P`/`C`/`B`/`U` codes).

### 9. Updates (Manual Only)
- **Check Now:** Manually checks GitHub Releases once when tapped. Cupola OS never auto-polls in the background.

---

## 3. How to Install on Your Car Android Head Unit (Pricol Xenos)

### Option A: USB Flash Drive (Easiest — No Laptop Needed in Car)
1. Format a USB pendrive as **FAT32** (most pendrives already are).
2. Copy `app/build/outputs/apk/release/app-release.apk` onto the USB drive (you can rename it `CupolaOS.apk`).
3. Plug the USB drive into your car's head-unit USB port (usually inside the glovebox or center console).
4. On the head unit, open **File Manager** (or **APK Installer**), select the USB drive, and tap `CupolaOS.apk`.
5. If prompted, enable **Install from unknown sources** and tap **Install**.
6. Open **Cupola OS** from the app drawer.

### Option B: ADB over USB or Wi-Fi (From PC)
1. Enable **Developer Options → USB Debugging** on the head unit (or connect both PC and head unit to the same mobile hotspot and enable Wireless ADB / TCP 5555).
2. Run from your PC terminal:
   ```powershell
   adb install -r "app\build\outputs\apk\release\app-release.apk"
   ```

### First-Time Setup Inside the Car
1. Tap **CFG** (top-left of Cupola OS).
2. Under **Permissions Checklist**, tap **Location → Allow all the time / While using** and **Bluetooth → Allow**.
3. Tap **Notification Access → Open** and enable **Cupola OS Media Access**.
4. Tap **Default Home Launcher → Set** and select **Cupola OS**.
5. **If your Pricol Xenos OEM firmware hides Notification Access or Default Home settings**, run these two commands once via ADB from your PC:
   ```bash
   adb shell cmd notification allow_listener com.cupolaos.launcher/com.cupolaos.launcher.media.MediaAccessService
   adb shell cmd package set-home-activity com.cupolaos.launcher/com.cupolaos.launcher.ui.HomeActivity
   ```
6. **Bind your 4 Left-Rail Dock Slots:**
   - Long-press each `+` button on the left rail.
   - Switch to the **OEM / HEAD UNIT** tab to easily find hidden head-unit apps like **ZLink / TLink / CarLink**, **FM Radio**, **DSP Equalizer**, or **BT Music**.
7. **Set Hyundai Eon Fuel Tank Capacity:**
   - In `CFG → Vehicle & Fuel`, set **Fuel Tank Capacity** to `32` L (Hyundai Eon tank size).
   - Tap the bottom **Fuel Range Bar** after your next full-tank fill-up to start live DTE & km/L tracking.
8. **Save Home & Work Pins:**
   - When parked at home (with green `GPS` indicator), long-press **HOME** → tap **USE CURRENT GPS FIX**. Repeat at work for **WORK**.

---

## 4. Troubleshooting
- **Indoor GPS Altitude / `HDG` behavior:** Indoors, GPS signals bounce off walls and ceilings; Cupola OS filters weak indoor altitude fixes (`> 35 m` accuracy) and uses the device's live magnetic compass sensor for `HDG` while stationary. Once outdoors on the road, GPS altitude (MSL-corrected) and GPS course-over-ground heading lock smoothly.
- **No album art showing:** Verify **Notification Access** is enabled for Cupola OS (or run the `allow_listener` ADB command above). Even without it, `PREV` / `PLAY-PAUSE` / `NEXT` still control your music via system media keys.
- **Reverting to Stock Launcher:** Open `CFG → Default Home Launcher` and choose your original stock launcher, or run `adb shell cmd package set-home-activity <stock.launcher.package>`.
