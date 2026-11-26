# SightGuard AI

Offline-first, camera-first assistive vision and voice navigation Android application for blind and low-vision users, featuring an anime-inspired high-contrast cyberpunk HUD and an optional user-triggered Gemini AI & Google Maps Grounding companion.

## Safety Notice

SightGuard AI is a supplemental situational awareness tool. It must never be treated as a replacement for a white cane, guide dog, or orientation and mobility training. When metric depth is unavailable on a device, SightGuard AI explicitly reports distance as unavailable rather than estimating or fabricating measurements.

## Expo Go Preview

A separate Expo Go-compatible camera preview shell is available in [`expo/`](expo/). Run `npm install` and then `npx expo start` from that directory to open it in Expo Go. This shell does not include the Android app's object detection, depth estimation, hazard alerts, or AI companion; use the Android app for those capabilities. See [`expo/README.md`](expo/README.md) for details.

## Core Architecture

1. **Camera-First Pipeline**: Opens directly into a live CameraX `PreviewView` with `ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST`, background inference throttling, torch control, and front/rear camera switching.
2. **Offline Object Detection (`ObjectDetectionEngine`)**:
   - ML Kit Object Detection (`STREAM_MODE`) provides generic localized detections; ROI image labels may enrich broad labels. It is a general pretrained model, not a custom SightGuard-trained model, and cannot reliably recognize every obstacle class (such as stairs or curbs).
   - `YoloLiteRtEngine` is an integration placeholder. No YOLO weights or LiteRT interpreter are included, and the adapter returns no detections. See [`docs/model_setup.md`](docs/model_setup.md).
3. **Depth Estimation (`DepthEstimationEngine`)**:
   - `ArCoreDepthEngine` checks device capability and can decode DEPTH16 buffers, but the current CameraX pipeline does not create an ARCore session or supply live depth frames. Consequently live distance measurements are currently unavailable; device capability alone does not provide a distance.
4. **Sensor Fusion, Tracking & Hazard Scoring**:
   - Fusion, tracking, and hazard scoring code is present, but reliable metric distance and resulting approach estimates require live depth frames, which are not yet wired into the camera pipeline.
5. **Priority Voice & Haptic Alerts**:
   - Offline Android `TextToSpeech` with debounce and duplicate suppression. Detections receive spoken alerts at all danger tiers; lower-tier alerts are still rate limited. A repeating proximity beep speeds up with measured depth where available, otherwise with a clearly approximate visual-size/risk heuristic. It does not claim a meter distance.
6. **Hybrid Gemini AI & Google Maps Companion**:
   - User-triggered only (zero automatic video uploads) via Firebase AI Logic + App Check:
     - **Fast** (`gemini-3.1-flash-lite`)
     - **Standard** (`gemini-3.8-flash` multi-turn chat)
     - **Deep Think** (`gemini-3.8-flash` with `ThinkingLevel.HIGH`)
     - **Multimodal Scene & Photo Picker Analysis** (`gemini-4-argon` on live snapshot or Android Photo Picker image)
     - **Maps Grounding** (`Tool.googleMaps()` with foreground location context and Google Maps source links)
     - **Gemini TTS Option** (`gemini-3.1-flash-tts-preview`)
