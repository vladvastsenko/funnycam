# First ARM64 device test — FunnyCam 0.4.0
No results recorded yet.
| Test | Expected |
|---|---|
| Fresh install / permission denied / retry | No crash; permission prompt available |
| Rear and front cameras | Correct alignment and mirroring |
| Fold/unfold and rotate | Viewport rebind, background invalidated |
| CPU mode, standing and dancing | Track pose, limbs and mask |
| GPU requested | Actual GPU label or CPU fallback |
| Capture empty background / walk in | Stationary camera person replacement |
| Move camera | Scene mismatch warning; recapture |
| Mask diagnostic / 3D toggle | Correct overlay and no stale mask |
| Home / resume | Camera and tracker recreated, background cleared |
| Airplane mode | All current functionality remains available |
| 10 min CPU, 10 min GPU | Record delivered FPS, render FPS, analysis/UI ms, heap, battery temperature and thermal status |
| Severe thermal status | Processing and render interval increased |
| No person / lost frames | Stale overlays disappear |

Report device OS, orientation, camera, selected/actual delegate, lighting and metrics. Do not equate battery temperature with CPU temperature or delivered FPS with sensor FPS.
