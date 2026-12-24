# SolarSense

SolarSense is a native Android application (Jetpack Compose + Material 3) that turns a smartphone's ambient light sensor (`TYPE_LIGHT`), rotation vector sensor (`TYPE_ROTATION_VECTOR`), and GPS into a live solar irradiance meter, PV electrical output predictor, and 3D sun alignment guide.

## Features

- **Live Plane-of-Array (POA) Irradiance:** Converts calibrated ambient light (lux) to $\text{W/m}^2$ ($\text{lux} / 116.0$ under AM1.5) with a 3-tap median + adaptive EMA DSP filter and an optional **5.2× white paper diffuser** mode to prevent photodiode saturation in direct sunlight.
- **Reference Meter Calibration:** Enter a reference pyranometer / solar meter reading ($\text{W/m}^2$) in **Panel Setup** to compute $\text{gain} = \text{reference} \div \text{app}$, persist it across restarts, and inspect the pre-calibration percentage error.
- **Empirical PV Electrical Prediction:** Computes operating current ($I_{mp}$), voltage ($V_{mp}$), live power ($W$), and module efficiency using dynamic **NOCT cell temperature** estimation ($T_{\text{cell}} = T_{\text{amb}} + \frac{\text{NOCT}-20}{800} G_{\text{POA}}$) and irradiance-scaled logarithmic voltage derating.
- **Clear-Sky Daily Yield Integration:** Integrates clear-sky direct beam (Kasten-Young air mass + Meinel DNI) and isotropic sky diffuse irradiance over 15-minute intervals from sunrise to sunset for your latitude, date, and panel orientation.
- **3D Sun Alignment Tool:** Tracks the direction the **phone screen (+Z normal)** faces, computes the true 3D Angle of Incidence ($\text{AOI}$), locks with hysteresis ($\le 3.2^\circ$ activate, $> 4.2^\circ$ release) to prevent haptic chatter, warns on low compass accuracy, and handles nighttime (`Sun Below Horizon`) gracefully.
- **Session & Midnight Persistence:** Saves calibration gain, diffuser mode, selected panel, and daily peak/Wh stats in `SharedPreferences`, automatically resetting daily stats at midnight.

## Project Structure

- `app/src/main/java/com/example/MainActivity.kt` — Navigation bar (`rememberSaveable` across rotation), location permission & lifecycle sensor binding.
- `app/src/main/java/com/example/MainViewModel.kt` — State management, `SharedPreferences` persistence, reference calibration, NOCT & clear-sky yield, and AOI lock.
- `app/src/main/java/com/example/physics/SolarPhysicsEngine.kt` — Astronomical sun position (`atan2` compass azimuth), AOI geometry, NOCT temperature, empirical PV metrics, and sunrise-to-sunset clear-sky integration.
- `app/src/main/java/com/example/sensor/SolarSensorManager.kt` — `TYPE_LIGHT` + `TYPE_ROTATION_VECTOR` listener (+Z screen-normal azimuth, ~20 Hz throttling, compass accuracy monitoring).
- `app/src/main/java/com/example/dsp/SolarDspFilter.kt` — Thread-safe median spike rejector, adaptive EMA, circular azimuth filter, and `HysteresisTrigger`.
- `app/src/main/java/com/example/ui/screens/` — `DashboardScreen.kt`, `AlignmentScreen.kt`, and `PanelConfigScreen.kt`.

## Building & Signing a Debug APK

### Prerequisites
- Android Studio (Meerkat / Narwhal or newer) or JDK 17+ with Android SDK (Compile SDK 36, Min SDK 24).
- **Gradle Wrapper JAR:** If `gradle/wrapper/gradle-wrapper.jar` is not present in a fresh clone, run `gradle wrapper` once (with Gradle 9.x installed) or open the project in Android Studio to let it sync and generate the wrapper JAR.
- **Debug Keystore:** `app/build.gradle.kts` expects `debug.keystore` in the repository root for the `debugConfig` signing config. Generate one locally if missing:
  ```bash
  keytool -genkey -v -keystore debug.keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
  ```

### Build & Test Commands
```bash
# Run local unit tests
./gradlew testDebugUnitTest

# Assemble debug APK
./gradlew assembleDebug
```

## Reference Meter Validation Protocol

To verify and report measurement accuracy against a calibrated reference solar meter:
1. Place the phone and reference meter side-by-side at the same tilt and azimuth (use the 5.2× white copy-paper diffuser if direct sunlight exceeds ~35,000 lux).
2. Record readings at multiple times of day (e.g., morning, solar noon, afternoon).
3. In **Panel Setup → Reference Meter Calibration**, enter the reference meter's $\text{W/m}^2$ reading and tap **Calibrate & Save**.
4. Report the percentage error at each test point:
   $$\text{Error (\%)} = \frac{|\text{App}_{\text{W/m}^2} - \text{Reference}_{\text{W/m}^2}|}{\text{Reference}_{\text{W/m}^2}} \times 100\%$$
