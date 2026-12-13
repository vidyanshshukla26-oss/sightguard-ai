# SightGuard AI — Architecture & Privacy Overview

## Processing Pipeline
```
Camera acquisition
  ├─► ARCore camera + matched DEPTH16 frames (supported rear camera only)
  └─► CameraX Preview + ImageAnalysis KEEP_ONLY_LATEST (fallback; no metric depth)
        └─► Adaptive Thermal & FPS Throttler (DeviceDiagnosticsMonitor)
              ├─► ObjectDetectionEngine (MlKitObjectDetectionEngine / YoloLiteRtEngine)
              └─► DepthEstimationEngine (ARCore frames only)
                    └─► SensorFusionEngine (Normalized alignment + Left/Center/Right & Fine Zones)
                          └─► ObjectTracker (IoU matching + EMA smoothing + 3-frame Approach Trend)
                                └─► HazardPrioritizationEngine (Weighted Risk Score & DangerLevel)
                                      ├─► SpeechAlertManager (Offline Android TTS + Critical Preemption)
                                      ├─► VoiceCommandManager (Explicit on-device listening for pause/resume/repeat/scene summary)
                                      └─► HapticFeedbackManager (Danger-tiered VibrationEffect)
```

## Privacy & Offline-First Guarantees
- Real-time camera frames remain strictly in volatile memory on-device and are discarded immediately after inference.
- On ARCore Depth API devices, per-detection metric distances come from the corresponding live DEPTH16 frame. CameraX fallback and the front camera report distance unavailable rather than deriving meters from apparent object size.
- ARCore uses the rear camera directly; its torch control is unavailable while that session is active. CameraX fallback retains the existing torch control.
- No background video recording or automatic frame uploads occur.
- Voice commands require an explicit microphone action, use Android on-device speech recognition only, and stop when the app leaves the foreground. Recognition is available on Android 12+ devices that provide an on-device service; English commands are pause, resume, repeat, and summarize scene. Scene summaries speak at most three prioritized detections and only include distance when it is reliable.
- Opt-in Detection History in Room (`SightGuardDatabase`) is disabled by default and stores only obstacle category, directional zone, nullable distance, danger tier, and timestamp.
- The diagnostics history view summarizes saved events by danger tier and can filter the displayed rows; the summary covers all saved events, filtering does not affect export or clear actions, and clearing requires confirmation.
- Users can explicitly export the most recent locally stored detection metadata as CSV through Android's system document picker; no images are included or exported automatically.
- Cloud Gemini AI and Google Maps Grounding (`GeminiCompanionRepository`) execute exclusively on explicit user action inside the AI Companion sheet via Firebase AI Logic with App Check attestation.
