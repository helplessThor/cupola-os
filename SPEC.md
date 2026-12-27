# Cupola OS — Technical Specification

## 1. Identity & Target Hardware
- **App Name:** Cupola OS
- **Package ID:** `com.cupolaos.launcher`
- **Primary Target:** Pricol Xenos 9" Aftermarket Android Head Unit
  - Display: `1280x720` landscape IPS (responsive to `1024x600`, `1920x720`, and portrait `720x1280`)
  - Hardware: RK3326 / MT8163 quad-core, 2 GB RAM, Android 11 / 12
- **SDK Targets:** `minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`
- **Stack:** Pure Kotlin + Android Framework (`android.app.Activity`, `View`, `Canvas`, `SQLiteOpenHelper`, `HttpURLConnection`, `org.json`, `LocationManager`, `MediaSessionManager`, `NotificationListenerService`, `BluetoothSocket`, `AudioManager`, `BitmapFactory`, `ToneGenerator`).
- **Zero Bloat Policy:** No Jetpack Compose, no Material Components, no AndroidX/AppCompat, no Coroutines, no Retrofit/OkHttp/Gson/Room/Glide/Coil, no Google Play Services.

## 2. Hard Budget Gates
1. **Release APK Size:** Minified R8 full-mode release APK **< 1.5 MB** (< 1536 KB).
2. **Memory & Boot:** Idle RAM target < 22 MB PSS; cold boot < 300 ms. Zero raster PNG drawables, zero allocations inside `Canvas.onDraw()`, album art downsampled <= 160 px, custom car photo <= 480 px.
3. **Zero Mock Runtime Data:** Render honest `--`, `NO GPS`, `OFFLINE`, `NO MEDIA`, `NO FUEL LOG` states when real sensors/data are absent. Synthetic fixtures live strictly inside `./test.sh` and `./preview.sh`.
4. **Zero Crash Surface:** Safe guards on missing permissions, absent GPS/Bluetooth hardware, offline boot, missing Maps app, and OEM-restricted notification settings.
5. **Power & Background Discipline:** Zero wake-locks and zero background network polling when paused or screen-off (except optional foreground GPS trip-tracking service with persistent notification while driving).

## 3. Anti-Slop Design System ("Cupola Precision")
- **Aesthetic:** ISS Cupola observation bulkhead geometry meets Braun / Polestar / Porsche instrument cluster. Crisp `1dp` structural dividers, zero gradients, zero blur/glassmorphism, zero drop shadows, zero emojis, zero scrolling on primary dashboard.
- **Brand Mark:** `ic_cupola_mark.xml` — programmatic monochrome vector 7-segment octagonal observation aperture.
- **Color Tokens (`ThemeTokens.kt`):**
  - **NIGHT (Default):** `bg=#0B0C0E`, `surface=#14161A`, `divider=#252932`, `textPrimary=#F4F5F7`, `textMuted=#8B92A1`, `accentAmber=#F59E0B`, `alertRed=#EF4444`, `goodGreen=#22C55E`
  - **DAY (High-Glare):** `bg=#EFECE6`, `surface=#FFFFFF`, `divider=#D6D3CB`, `textPrimary=#111317`, `textMuted=#5A606B`, `accentAmber=#B45309`, `alertRed=#DC2626`, `goodGreen=#15803D`
  - **ECLIPSE (Highway Night Stealth):** `bg=#050505`, `surface=#050505`, `divider=#1F1205`, `textPrimary=#D97706`, `textMuted=#78350F`
- **Typography & Ergonomics:**
  - `fontFeatureSettings = "tnum"` enforced on all numeric readouts.
  - Minimum `64dp x 64dp` touch targets for all driving controls; `88dp+` for `MUTE` and `MAPS`.

## 4. 3-Zone Panoramic Layout
- **Left Rail (14%):** Brand mark, GPS/BT/NET status dots, 1-tap `ECLIPSE` toggle, 4 customizable `64dp+` dock slots (long-press to bind any app including hidden OEM packages: ZLink, TLink, CarLink, AutoKit, Radio, DSP EQ), oversized bottom-anchored `MUTE` toggle (`88dp+`).
- **Center Deck (48%):** Tabular Speedometer (auto-swaps to Clock + Trip after 15s stationary, configurable), overspeed alert ring + subtle chime, tap-accessible 0-60 / 0-100 sprint timer, optional OBD-II micro-strip, Car silhouette vector (Hatchback/Sedan/SUV + custom hex paint color or gallery photo), bottom Fuel Range bar (DTE km, rolling km/L, monthly spend; tap opens Fuel Log drawer).
- **Right Column (38%):**
  - **Top:** `MAPS` primary launch (`88dp+`) + saved `HOME` & `WORK` GPS pin routing (`64dp+`).
  - **Middle:** Universal Media controller (`NotificationListenerService` + `MediaSessionManager` with `KeyEvent` fallback).
  - **Bottom:** Live Weather & AQI strip via free Open-Meteo API (0.01° rounded coords, 30-min cache, zero API key) with high-visibility hazard banners (FOG, HEAVY RAIN, THUNDERSTORM, POOR AQI).
- **Eclipse Mode:** Collapses screen to pure `#050505` with dim amber Speedometer, Clock, `MUTE`, and `EXIT ECLIPSE`.

## 5. Package Layout (`com.cupolaos.launcher`)
- `theme/`: `ThemeTokens.kt`, `SolarCalc.kt`
- `telemetry/`: `KalmanSpeedFilter.kt`, `TripStateMachine.kt`, `SdvcController.kt`, `TelemetryEngine.kt`, `TripTrackingService.kt`
- `data/`: `CupolaDbHelper.kt`, `FuelCalculator.kt`, `FuelRepository.kt`, `TripRepository.kt`, `PrefsStore.kt`
- `media/`: `MediaAccessService.kt`, `MediaControllerBridge.kt`
- `weather/`: `WeatherModels.kt`, `OpenMeteoClient.kt`
- `obd/`: `Obd2Parser.kt`, `Obd2Client.kt`
- `system/`: `AppScanner.kt`, `ProjectionHandoverReceiver.kt`, `SystemDiagnostics.kt`, `UpdateChecker.kt`, `AudioChime.kt`
- `ui/`: `DashboardState.kt`, `HomeActivity.kt`, `SettingsActivity.kt`, `views/` (`SpeedometerView`, `CarSilhouetteView`, `FuelRangeBarView`, `DashboardView`), `dialogs/` (`AppPickerDialog`, `FuelLogDialog`, `TripHistoryDialog`, `PinEditorDialog`)

## 6. Pricol Xenos Android 11/12 ADB Helper Commands
```bash
adb shell cmd notification allow_listener com.cupolaos.launcher/com.cupolaos.launcher.media.MediaAccessService
adb shell cmd package set-home-activity com.cupolaos.launcher/com.cupolaos.launcher.ui.HomeActivity
```
