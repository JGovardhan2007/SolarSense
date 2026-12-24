# SolarSense

SolarSense is a native Android application (Jetpack Compose + Material 3) that turns a smartphone's ambient light sensor (`TYPE_LIGHT`), rotation vector sensor (`TYPE_ROTATION_VECTOR`), and GPS into a live solar irradiance meter, PV electrical output predictor, and 3D sun alignment guide.

## Features

- **Live Plane-of-Array (POA) Irradiance:** Converts calibrated ambient light (lux) to W/m² (`lux / 116.0` under AM1.5) with always-on 3-tap median + adaptive EMA DSP smoothing and an optional **5.2× white paper diffuser** mode to prevent photodiode saturation in direct sunlight. Diffuser mode intentionally starts **OFF** after every app restart so readings are never inflated by 5.2× if the paper has been removed.
- **Independent Reference Meter Calibration:** Enter a reference pyranometer / solar meter reading (W/m²) in **Panel Setup** to compute and persist `gain = reference ÷ app` **separately for Bare Sensor and Paper Diffuser modes**. Screen protector loss is covered automatically when calibrated against a reference meter. Calibration rejects saturated readings, very low light (`< 1 W/m²`), non-positive inputs, and out-of-range gains (`< 0.20×` or `> 5.00×`).
- **Custom Panel Nameplate Specs & Presets:** Choose a preset or enter real module datasheet values (`Pmax W`, `Vmp V`, `Imp A`, `Temp Coeff %/°C`, and `NOCT °C`) that persist across restarts. Electrical output uses the active panel's own `NOCT` and temperature coefficient.
- **Live-Scaled Daily Yield Estimate (kWh):** Integrates clear-sky direct beam (Kasten-Young air mass + Meinel DNI) and isotropic sky diffuse irradiance over 15-minute intervals from sunrise to sunset for your latitude, date, and **locked panel position**, then scales the estimate by the live sky ratio (`measured POA ÷ clear-sky POA now`) during daylight. Use **Lock Panel Position** on the Alignment screen so moving the phone does not swing the daily yield estimate.
- **3D Sun Alignment Tool:** Tracks the direction the **phone screen (+Z normal)** faces, computes the true 3D Angle of Incidence (`AOI`), locks with hysteresis (`≤ 3.2°` activate, `> 4.2°` release), hides turn advice once locked, hides the directional bubble below the horizon at night, warns on low compass accuracy, and persists manual latitude (with `N`/`S` hemisphere labels) when GPS is unavailable.
- **Session & Midnight Persistence:** Saves calibration gains, custom panel nameplate specs, locked panel position, manual latitude, and daily peak/Wh stats in `SharedPreferences`, automatically resetting daily stats at midnight.

## Project Structure

- `app/src/main/java/com/example/MainActivity.kt` — Navigation bar (`rememberSaveable` across rotation), location permission & lifecycle sensor binding.
- `app/src/main/java/com/example/MainViewModel.kt` — State management, `SharedPreferences` persistence, separate bare/diffuser calibration, panel position lock, and AOI alignment lock.
- `app/src/main/java/com/example/physics/CalibrationLogic.kt` — Pure validation logic for reference meter calibration (saturation, low-light, and gain-range rejection).
- `app/src/main/java/com/example/physics/SolarPhysicsEngine.kt` — Astronomical sun position (`atan2` compass azimuth), AOI geometry, NOCT thermal model, empirical PV metrics, clear-sky POA, and live-scaled daily yield integration.
- `app/src/main/java/com/example/sensor/SolarSensorManager.kt` — `TYPE_LIGHT` + `TYPE_ROTATION_VECTOR` listener (always-on DSP, `+Z` screen-normal azimuth helper, ~20 Hz throttling, compass accuracy monitoring).
- `app/src/main/java/com/example/dsp/SolarDspFilter.kt` — Thread-safe median spike rejector, adaptive EMA, circular azimuth filter, and `HysteresisTrigger`.
- `app/src/main/java/com/example/ui/screens/` — `DashboardScreen.kt`, `AlignmentScreen.kt`, and `PanelConfigScreen.kt`.

## Building & Signing a Debug APK

### Prerequisites
- Android Studio (Meerkat / Narwhal or newer) or JDK 17+ with Android SDK (Compile SDK 36, Min SDK 24).
- `gradle/wrapper/gradle-wrapper.jar` is included in the repository so `./gradlew` runs directly from a fresh clone.
- **Debug Keystore:** `app/build.gradle.kts` expects `debug.keystore` in the repository root for the `debugConfig` signing config. Generate one locally if missing:
  ```bash
  keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
  ```

### Build & Test Commands
```bash
# Run local JVM and Robolectric unit tests
./gradlew testDebugUnitTest

# Assemble debug APK
./gradlew assembleDebug
```

## Reference Meter Validation Protocol

Never report accuracy using the same reading you used to calibrate. Calibrate **once**, then validate on **separate readings**:

1. Place the phone and calibrated reference solar meter side-by-side at the same tilt and azimuth (use the 5.2× white copy-paper diffuser if direct sunlight exceeds ~35,000 lux).
2. **Calibration Step (once per mode):** Under steady sunlight (without saturation), open **Panel Setup → Reference Meter Calibration**, enter the reference meter reading (W/m²), and tap **Calibrate & Save**. Repeat once separately with the diffuser on if you plan to use diffuser mode.
3. **Validation Step (independent readings):** Record **different** readings at other times of day or sky conditions (e.g., morning, solar noon, afternoon, or partly cloudy) without recalibrating.
4. Report the percentage error at each independent validation point:
   `Error (%) = |App (W/m²) - Reference (W/m²)| ÷ Reference (W/m²) × 100%`
