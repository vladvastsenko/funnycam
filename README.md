# FunnyCam

Offline-first Android body tracking and character camera. Stage 3 adds an original articulated GLB skeleton over the live camera. The real person is still visible; background reconstruction is not implemented.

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

## Stage 3 — 3D skeleton
Filament 1.56.0 renders a transparent TextureView over CameraX. The original procedural CC0 GLB is committed at `app/src/main/assets/characters/skeleton.glb`; regenerate using `node tools/generate-skeleton.mjs`. Each named rigid node is driven by projected MediaPipe landmarks, relative depth, and a time-based smoothing filter. This is articulated rigid geometry, not a skinned humanoid rig. The diagnostic toggle retains the old point overlay. Low-confidence limbs and stale poses are hidden. The projection is orthographic with approximate depth, not calibrated AR; no device validation yet.

## Next
Add background segmentation/reconstruction. Recording, localization and advertising are later stages.

## Third-party references
- CameraX: https://developer.android.com/media/camera/camerax
- MediaPipe: https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker
- Model: https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
- AndroidX and MediaPipe SDK are Apache-2.0; verify model-specific terms and record notices before distribution. The build logs the downloaded model SHA-256; a trusted expected digest still needs to be recorded.

- Filament: https://github.com/google/filament (Apache-2.0)
