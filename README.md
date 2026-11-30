# Java Real-Time Object Detection

![build](https://github.com/imnotstrad/realtime-object-detection-java/actions/workflows/build.yml/badge.svg)

A small desktop MVP that detects objects in a **live webcam feed** or an **image file** using a local ONNX model. No Python, no cloud, no API keys.

![Demo](docs/demo.jpg)

## What it does

- Opens the webcam (index `0`) and draws boxes with labels and confidence.
- Falls back to **Open image** when no camera is available.
- Runs fully offline after setup: the D-FINE nano model is bundled in `models/dfine-nano/`.
- Recognizes a known phone or backpack by matching local reference photos in `refs/`.
- Shows FPS, object count, and a clear error instead of crashing when the camera or model is missing.

## Run it

Requirements: **JDK 17 or newer**. Maven is not required; the project includes the Maven wrapper.

### One click (Windows)

Double-click **`Launch Object Detection.exe`**.

It finds a JDK 17+, builds `target/object-detection.jar` on first run (a small progress window is shown while dependencies download), then opens the app with no console window. If Java or the model is missing, it shows a short error dialog instead of failing silently.

The launcher lives in `launcher/` (`Launch.cs`, icon and manifest). Rebuild it after editing with:

```powershell
powershell -ExecutionPolicy Bypass -File launcher\build-launcher.ps1
```

Pass `--rebuild` from a terminal to force a fresh Maven build before launching.

**Windows (terminal)**

```bat
run.bat
```

**Linux / macOS**

```bash
chmod +x mvnw run.sh
./run.sh
```

The first run builds the shaded jar and downloads Maven dependencies (ONNX Runtime + OpenCV, roughly 150 MB). Later runs start immediately.

If you prefer to build manually:

```bash
./mvnw package
java --enable-native-access=ALL-UNNAMED -jar target/object-detection.jar
```

The `--enable-native-access=ALL-UNNAMED` flag is required by ONNX Runtime on Java 17+.

## Controls

| Button | Action |
|---|---|
| **Start camera** | Opens webcam `0` and starts detection. |
| **Stop camera** | Stops the capture loop and releases the camera. |
| **Open image** | Runs detection on a single image and displays the result. |

If the webcam is busy or missing, the app stays open and tells you to use **Open image**.

## Model

- **D-FINE nano**, COCO 80 classes, ~15 MB, Apache-2.0 weights.
- Input: 640×640, CPU inference.
- ONNX Runtime is pinned to 1.20.0 in `pom.xml`; 1.21+ native DLLs fail to initialize on some Windows/JDK 17 setups (`UnsatisfiedLinkError: DLL initialization routine failed`).
- Model file: `models/dfine-nano/model.onnx`
- Labels: `models/dfine-nano/labels.txt`

Change `CAMERA_INDEX` in `DetectorApp` if your camera is not index `0`.

## Product names from reference photos

The detector knows COCO classes such as `cell phone` and `backpack`. To show a real product name, put 2–4 clear photos in `refs/<product>/`. The app compares each detected phone/backpack crop with those photos and relabels it only when they match.

- Current products: `realme narzo 70x` (cell phone) and `Wesley Spartan 45L` (backpack).
- Photos are **not committed** because they are third-party product images. See `refs/README.md`.
- Matching uses ORB features plus a homography check. No training is involved.
- If nothing matches, the generic COCO label stays. A phone case, an unusual angle, or heavy wear can prevent a match.
- To add a product, create a folder and one line in `ProductMatcher.load(...)`.

## Project layout

```text
src/main/java/.../DetectorApp.java       Swing window, camera loop, image mode
src/main/java/.../Webcam.java            OpenCV capture + Mat to BufferedImage
src/main/java/.../DetectionOverlay.java  Boxes and labels
src/main/java/.../ProductMatcher.java    Matches phone/backpack crops to reference photos
src/test/java/.../DetectionOverlayTest.java
src/test/java/.../DetectorSmokeTest.java
src/test/java/.../ProductMatcherTest.java
src/test/java/.../WebcamTest.java
models/dfine-nano/                       Local ONNX model and COCO labels
launcher/                                Source, icon and build script for the one-click .exe
refs/                                    Local reference photos (gitignored)
samples/street.jpg                       Smoke-test image
docs/demo.jpg                            Annotated example output
```

## Tests

```bash
./mvnw test
```

The smoke test loads the local model, detects objects in `samples/street.jpg`, checks that at least one detection is returned, and writes `target/demo.jpg`.

## Limits

- COCO classes only: person, car, dog, laptop, etc. Custom classes need a custom-trained ONNX model.
- Product matching is feature-based, not trained: a phone case or a worn/angled backpack may stay generic.
- CPU-only MVP. A GPU is not required, but FPS depends on the machine.
- Webcam capture is fixed to 640×480 to keep inference fast.
- This is an MVP, not a production surveillance system.

## Credits

- [inference4j](https://github.com/inference4j/inference4j) — ONNX Runtime wrappers, preprocessing, and detection decoding.
- [D-FINE](https://github.com/Peterande/D-FINE) — Apache-2.0 detector weights.
- [OpenCV](https://opencv.org/) via [openpnp/opencv](https://github.com/openpnp/opencv) — webcam capture.
- Sample photo: [Recife Favela Detran street](https://commons.wikimedia.org/wiki/File:Recife_Favela_Detran_street.jpg) by Wilfredor, CC0.

## License

Apache-2.0. See [LICENSE](LICENSE).
