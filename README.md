# FunnyCam

Offline-first Android body tracking and character camera. Stage 2 is a diagnostic camera prototype, not a finished 3D effect.

## Prototype
- CameraX front/back cameras, runtime permission and lifecycle binding.
- MediaPipe Pose Landmarker Lite, one person, asynchronous LIVE_STREAM, CPU delegate.
- 33 normalized and world-space landmarks; visible 2D joints and connectors; latency from submission to callback.
- One frame in flight, latest-frame backpressure, rotation, viewport crop and mirrored front-camera overlay.
- No network permission, registration, recording or ads in this stage.
- Android 7+, ARM64, Kotlin, SDK 35. Fixed dependency versions.

## Manual APK build
Run **Actions → Build FunnyCam ARM64 APK → Run workflow** on GitHub. No push or pull request triggers. The workflow downloads the versioned model, runs geometry tests, builds the debug APK and verifies the model and ARM64 libraries are packaged.

Local: JDK 17, Android SDK 35 and Gradle 8.9; run `bash scripts/fetch-model.sh`, then `gradle :app:testDebugUnitTest :app:assembleDebug`. No Gradle wrapper is committed yet; CI installs the specified Gradle version. Internet is required at build time only.

## Device checks (pending)
On HONOR Magic V3, test permission denial and retry, rear/front switching, rotation, full-body alignment at different distances, walking and dancing, no-person state, background/foreground transitions, airplane mode and 5–10 minutes of sustained tracking. Measure FPS, latency, memory and temperature; compare CPU/GPU before choosing acceleration. Test folded and unfolded display.

## Next
Add a rigged GLB skeleton and 3D rendering, then background segmentation/reconstruction. Recording, localization and advertising are later stages.

## Third-party references
- CameraX: https://developer.android.com/media/camera/camerax
- MediaPipe: https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker
- Model: https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
- AndroidX and MediaPipe SDK are Apache-2.0; verify model-specific terms and record notices before distribution. The build logs the downloaded model SHA-256; a trusted expected digest still needs to be recorded.
