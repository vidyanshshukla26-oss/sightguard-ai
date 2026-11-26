# SightGuard AI — Model and Distance Status

## What is in this repository today

- The default detector is the general pretrained ML Kit Object Detection stream model. It is not a SightGuard-specific trained model and does not promise reliable recognition of stairs, curbs, doors, or every obstacle. Image labeling can enrich labels for detected boxes, but it is not a localization model.
- `YoloLiteRtEngine` is currently a placeholder. It checks for `model.tflite` and `labels.txt` under `files/models/object_detection/`, but no LiteRT interpreter is bound and `detect()` returns an empty list. Copying weights into that directory does not activate the model.
- `ArCoreDepthEngine` checks device support and contains DEPTH16 decoding and box measurement helpers. The live CameraX pipeline does not currently create/update an ARCore session or pass depth frames to those helpers. A device reporting ARCore support therefore does not mean the app has live distance measurements. The UI should report distance unavailable until this is integrated.
- Repeating audio beeps are connected to the nearest detected obstacle. They use a reliable depth measurement when supplied; otherwise cadence is a rough box-size/risk cue, not a distance reading. The beep cannot alert to objects the detector misses.

## Adding a trained detector

To make the custom model functional, integrate a LiteRT runtime, bind and validate the interpreter, preprocess camera frames to the model's exact input format, decode its exact output tensor layout, apply class mapping/NMS, and close native resources with the engine. Export weights using the matching training/export pipeline and provide a labels file. The current NMS and box conversion helpers alone are not a model implementation.

## Adding real distance

Wire ARCore session lifecycle to camera frames (or use a supported hardware depth stream), align depth pixels with the analyzed image and detections, reject stale/invalid measurements, and verify metric accuracy on each supported device class. Capability checks and depth-buffer decoding by themselves do not produce live measurements.

Until both integrations and real-world validation are complete, this app is a prototype awareness aid. It must not be relied upon as a substitute for a cane, guide dog, or mobility training.
