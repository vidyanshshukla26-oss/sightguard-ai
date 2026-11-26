# SightGuard AI — Expo Go shell

This is a separate Expo SDK 58 / React Native app for trying the SightGuard AI interface in Expo Go. It provides a permission-gated camera preview, camera switching, and torch control.

## Run with Expo Go

1. Install Node.js and npm.
2. From this directory, install dependencies with `npm install`.
3. Start the development server with `npx expo start`.
4. Open the QR code using Expo Go on a physical device.

## Current limitations

This is a preview shell, not a port of the Android perception pipeline. Expo Go does not include SightGuard's custom native CameraX, ML Kit, and ARCore integration, so object detection, depth estimation, hazard scoring, voice/haptic alerts, history, and Gemini features are not implemented here. The app explicitly marks detection as unavailable; do not use this preview for navigation or obstacle avoidance.

The full Android implementation remains in the project root.
