# Mileager for Android

An Android port of Mileager: a local-first mileage log that records drives
automatically, lets you review and classify them, and exports the same CSV
formats as the iOS app. There is no account, analytics, or app server.

Status: **early port (0.1.0)**. It covers automatic capture, review, manual
trips, reports, and CSV/QuickBooks exports. See [Parity with iOS](#parity-with-ios)
for what is not ported yet.

## Build and test

Requirements: Android SDK (platform 37.2 is downloaded automatically when its
license is accepted) and any JDK 17+ to launch Gradle. Gradle provisions JDK 21
itself (see `gradle/gradle-daemon-jvm.properties`), so you don't need a local
21 install.

```sh
cd android
./gradlew test testDebugUnitTest   # every automated test, on the JVM; no emulator needed
./gradlew lintDebug                # Android Lint; fails on errors
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
```

The [Android workflow](../.github/workflows/android.yml) runs the same commands
on every pull request that touches `android/`. It also checks that the replay
fixtures still match the iOS originals.

The debug build installs as `com.daviddegner.mileager.debug` alongside a
release build. Change `applicationId` in `app/build.gradle.kts` before
publishing your own build.

## Architecture

Recommended Android app architecture: a unidirectional data flow from Room and
DataStore, through repositories and view models, to stateless Compose screens.

| Module | Kind | Contents | iOS counterpart |
| --- | --- | --- | --- |
| `:core:model` | Kotlin/JVM | Trip model, review policy, IRS rate schedule, distance math, polyline codec, CSV and QuickBooks exports | `AppCoreModels`, `AppCoreReporting` |
| `:core:detection` | Kotlin/JVM | `TripDetector`: a pure, serializable, replayable drive state machine | `DriveCaptureEngine` |
| `:core:data` | Android library | Room database, `TripRepository`, DataStore preferences, drive checkpoint store, Hilt bindings | `AppCorePersistence` |
| `:app` | Android app | Compose UI (Material 3, adaptive navigation), view models, foreground tracking service, activity-recognition receiver, address-lookup worker | `MileageTracker` |

Choices:

- **Jetpack Compose + Material 3** with dynamic color. `NavigationSuiteScaffold`
  shows a bottom bar on phones and a rail on tablets and foldables. Navigation
  uses type-safe `@Serializable` routes.
- **Hilt** for dependency injection, **Room** for trips (schema exported to
  `core/data/schemas`), **Preferences DataStore** for settings, and
  **WorkManager** for address lookup with network constraints and backoff.
- **Version catalog** (`gradle/libs.versions.toml`) and a JDK 21 toolchain for
  every module.
- **Testability seams.** The detector and export logic are plain Kotlin.
  `DriveSession` holds all drive-processing logic outside the Android
  `Service`. View models depend on interfaces (`TripRepository`,
  `TrackingScheduler`, `DriveCheckpointStore`), so tests use in-memory fakes.

## How capture works

1. Once onboarding grants location (all the time), physical activity, and
   notifications, `TrackingController` subscribes to activity-recognition
   **transitions**: in vehicle, walking, cycling, and still. GPS stays off
   while you are not driving.
2. Entering a vehicle wakes `ActivityTransitionReceiver`, which starts
   `TrackingService`. Android exempts activity-transition events from its
   background-start limits on foreground services. The service is a
   `location`-type foreground service with an ongoing notification and an
   **End drive** action.
3. The service feeds high-accuracy fused-location fixes and a 15-second clock
   tick into `TripDetector`. The detector moves Idle → Candidate → Recording →
   Idle using the iOS thresholds: 2 m/s for 25 s to confirm a drive,
   assisted starts, a 3-minute stop timeout, a 90-second walk-away exit,
   10 minutes of silence, a 65 m accuracy limit, impossible-jump rejection,
   and parked-start anchoring.
4. Detector state is checkpointed to no-backup storage after every event, so a
   drive survives process death. A finished drive becomes a Room row, and a
   worker fills in start and end addresses with the platform geocoder.
5. After 5 idle minutes the service stops itself.

"Start a drive now" on the Trips screen starts the same service by hand.

## Privacy

- Trips and settings are stored on the device. The included backup rules let
  them follow the user's own encrypted Android backup. The in-progress GPS
  checkpoint and export files are excluded.
- No map SDK or API key is used. The route preview is drawn locally from the
  stored polyline.
- Only trip endpoints go to the system `Geocoder`. Exports are written to
  private cache and shared through a `FileProvider`; no storage permission is
  needed.
- Google Play services location (`play-services-location`) is used for fused
  location and activity recognition. A future de-Googled flavor could
  implement the same `TripDetector` inputs with `LocationManager`.

## Parity with iOS

Ported faithfully, and covered by tests:

- Review policy: Needs Review / Ready to Export, and when a business purpose is
  required.
- Exact canonical CSV columns and QuickBooks CSV format, including formula
  protection, POSIX number formatting, rounding, and filenames.
- IRS business rate ($0.76/mi from July 1, 2026), custom rates, mi/km
  conversion.
- Detection thresholds, validated against the three iOS replay fixtures.

Not ported yet (good follow-up contributions):

- Merged trips: legs, connectors, merge/unmerge.
- Vehicles, and trusted Bluetooth or Android Auto vehicle triggers
  (`DetectorEvent.VehicleConnection` already exists in the engine).
- PDF reports, odometer checkpoints, fee presets, and search.
- Post-trip classifiers (transit, aircraft, cycling, water), calendar and
  contact suggestions, App Lock, home-screen widgets.
- Sync between devices. iOS uses the user's private iCloud; Android
  equivalents need a design that keeps the no-server promise.

## Manual verification

Real capture still needs a field test on a physical phone, because emulators
cannot produce activity-recognition transitions. An emulator can still exercise
the recording pipeline:

1. Finish onboarding, then tap **Start a drive now** on Trips.
2. Send moving fixes, for example
   `adb emu geo fix -71.0589 42.3601`, stepping latitude by `0.0004` every
   3 seconds.
3. The status card shows the live distance. Tap **End drive**. A "Trip saved"
   notification appears, and the trip shows up in Needs Review with geocoded
   addresses.
