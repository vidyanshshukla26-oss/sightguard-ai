# SightGuard AI — Architecture & Privacy Overview

## Processing Pipeline
```
CameraX (Preview + ImageAnalysis KEEP_ONLY_LATEST)
  └─► Adaptive Thermal & FPS Throttler (DeviceDiagnosticsMonitor)
        ├─► ObjectDetectionEngine (MlKitObjectDetectionEngine / YoloLiteRtEngine)
        └─► DepthEstimationEngine (ArCoreDepthEngine)
              └─► SensorFusionEngine (Normalized alignment + Left/Center/Right & Fine Zones)
                    └─► ObjectTracker (IoU matching + EMA smoothing + 3-frame Approach Trend)
                          └─► HazardPrioritizationEngine (Weighted Risk Score & DangerLevel)
                                ├─► SpeechAlertManager (Offline Android TTS + Critical Preemption)
                                └─► HapticFeedbackManager (Danger-tiered VibrationEffect)
```

## Privacy & Offline-First Guarantees
- Real-time camera frames remain strictly in volatile memory on-device and are discarded immediately after inference.
- No background video recording or automatic frame uploads occur.
- Opt-in Detection History in Room (`SightGuardDatabase`) is disabled by default and stores only obstacle category, directional zone, nullable distance, danger tier, and timestamp.
- The diagnostics history view summarizes saved events by danger tier and can filter the displayed rows; the summary covers all saved events, filtering does not affect export or clear actions, and clearing requires confirmation.
- Users can explicitly export the most recent locally stored detection metadata as CSV through Android's system document picker; no images are included or exported automatically.
- Cloud Gemini AI and Google Maps Grounding (`GeminiCompanionRepository`) execute exclusively on explicit user action inside the AI Companion sheet via Firebase AI Logic with App Check attestation.
