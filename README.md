# FunnyCam

Offline-first Android body tracking and character camera. Stage 4 adds fixed-camera person removal with a captured clean background and the original articulated GLB skeleton.

## Prototype
- CameraX front/back cameras, runtime permission and lifecycle binding.
- MediaPipe Pose Landmarker Lite, one person, synchronous VIDEO on the analysis executor, CPU delegate.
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

## Stage 4 — fixed-camera clean plate
1. Place the phone on a stable surface or tripod.
2. Tap Capture background and leave the frame. An empty-pose interval of at least 400 ms and three frames is required. Check visually that the scene really is empty; missed detections are possible.
3. Step back into the frame. The mask, camera pixels and joints are from the same analyzed frame. Expanded, feathered masks blend the clean plate with live pixels; the entire composited analyzed frame is displayed beneath Filament.
4. Switch to mask and tracking points for diagnosis; Reset clears the RAM-only background. Camera rebinding and leaving the Activity also clear it. A coarse unmasked RGB mismatch check temporarily disables replacement and invalidates the plate after three mismatches.
5. The overlay expires after 350 ms when results stop. No reliable moving-camera reconstruction, lighting compensation, multi-person handling or recording yet. Moving objects or changing lighting behind the person can produce artifacts. The independently rendered 3D pose is smoothed and may still lag the composited image.

## Stage 5 — diagnostics and lifecycle
CPU default. Try GPU explicitly; the delegate is created, used and closed on the single analysis executor. A recoverable GPU initialization/inference RuntimeException triggers one CPU fallback per session; native process crashes cannot be caught. Switching delegate restarts the camera and clears the clean plate. Pause, camera switching and viewport resize invalidate old frames.
Metrics: UI-delivered analyzed FPS, successful Filament render submissions per second (not panel refresh), average analysis time including image conversion/mask read, average analyzer-start-to-UI-delivery time (not sensor-to-photon), Java/native allocated heap (not total PSS), battery temperature and Android thermal status (API 29+). Severe thermal status requests about 15 FPS processing/rendering; otherwise a 33 ms analysis interval. GPU speed and temperature are not yet measured.
The renderer skips redundant submissions and the analysis executor reuses its pixel array; BackgroundSession copies clean plate before reuse. No camera frames are persisted.
Pinned MediaPipe 0.10.21 and Filament 1.56.0 APIs inspected at version tags; CameraX documented crop/rotation and ResolutionSelector reviewed. No compilation or device tests executed yet.

## Next
Manually run ARM64 workflow; fix compiler and packaging errors if any. Test on HONOR Magic V3 folded/unfolded, both cameras, background capture/reset, CPU vs GPU, permission denial, pause/resume, rotation, 10-minute thermal behavior, offline operation. Measure before adding recording or moving-camera reconstruction. Recording, localization and advertising are later stages.

## Third-party references
- CameraX: https://developer.android.com/media/camera/camerax
- MediaPipe: https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker
- Model: https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task
- AndroidX and MediaPipe SDK are Apache-2.0; verify model-specific terms and record notices before distribution. The build logs the downloaded model SHA-256; a trusted expected digest still needs to be recorded.

- Filament: https://github.com/google/filament (Apache-2.0)

## Этап 6 — Live: мультяшная обработка реальной сцены

По умолчанию режим «На ходу». Интерфейс пока на русском. Режим «Студия» сохраняет прежний захват чистого фона. В Live видимые пиксели каждого кадра сохраняют композицию реальной улицы, леса, помещения и движущихся предметов; отдельные декорации не используются. Работа полностью локальная.

Алгоритм: рабочий кадр до 320 пикселей по длинной стороне; расширенная маска MediaPipe; оценка глобального сдвига по видимым пикселям; перенос наблюдавшихся фоновых пикселей с ограниченным сроком жизни; заполнение неизвестных областей цветами соседних пикселей; сглаживание, квантование цветов и контуры. История не содержит синтетических пикселей. При плохом совпадении история отбрасывается, при слишком малом видимом фоне используется исходная камера. Вращение, изменение масштаба, параллакс и быстрое движение пока не компенсируются. Фон дорисовывается приблизительно, возможны пятна, мерцание и артефакты. Стилизация не является генеративной нейросетью. Смена режима, камеры, размера кадра и остановка сбрасывают историю. 3D-слой Filament сохраняется.

Версия 0.5.0 не собрана и не проверена на устройстве. После сборки проверить медленное движение камеры, панорамирование, лес, улицу, помещение, маску, смену режима и показатели производительности. Основной workflow по-прежнему запускается вручную.
