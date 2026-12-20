# ApexScan — Ultra-HD Android Document Scanner

A fast, zero-bloat, native Kotlin + Jetpack Compose document scanner engineered for speed and clarity.

## Key Features
- **Real-Time Auto-Edge Detection (`EdgeDetector.kt`)**: Pure-Kotlin Sobel gradient + adaptive threshold + convex quadrilateral detector with frame-to-frame smoothing. No native OpenCV bloat.
- **Ultra-HD Perspective Dewarp (`ImageProcessor.kt`)**: Hardware-accelerated `Matrix.setPolyToPoly` homography straightens skewed captures into crisp, rectangular scans up to 2800px.
- **Pro Enhancement Filters**:
  - **Magic Color** — boosts paper brightness and ink vividness
  - **Ultra HD (Original)** — untouched full-color scan
  - **Grayscale** — high-clarity document grayscale
  - **B&W Crisp** — O(N) integral-image Bradley-Roth adaptive thresholding for shadow removal
- **Consecutive Multi-Page Scanning (`ScannerScreen.kt`)**: CameraX `CAPTURE_MODE_MAXIMIZE_QUALITY` with live edge overlay, flash toggle, batch counter, and live thumbnail strip.
- **Interactive Rearrange & Edit (`DocumentEditorScreen.kt`)**: Reorder pages with one tap (`◀` / `▶`), rotate, fine-tune 4-corner edges (`CropScreen.kt`), delete, apply filters to all pages, or append more scans/gallery photos.
- **Native Multi-Page PDF Exporter (`PdfExporter.kt`)**: Zero-dependency `PdfDocument` builder with custom filenames, local library management, and `FileProvider` share/open intents.

## Project Structure
- `app/src/main/java/com/apexscan/app/MainActivity.kt` — App entry and navigation
- `app/src/main/java/com/apexscan/app/data/ScanModels.kt` — Models (`DocumentQuad`, `ScannedPage`, `SavedPdf`, `PageReorder`)
- `app/src/main/java/com/apexscan/app/data/ScanViewModel.kt` — Reactive state and background processing
- `app/src/main/java/com/apexscan/app/engine/EdgeDetector.kt` — Real-time edge detection engine
- `app/src/main/java/com/apexscan/app/engine/ImageProcessor.kt` — Dewarp, rotation, and enhancement filters
- `app/src/main/java/com/apexscan/app/engine/PdfExporter.kt` — Multi-page PDF export, listing, open, and share
- `app/src/main/java/com/apexscan/app/ui/screens/` — Compose screens (`HomeScreen`, `ScannerScreen`, `DocumentEditorScreen`, `CropScreen`)
- `app/src/test/java/com/apexscan/app/ApexScanUnitTest.kt` — Unit tests for edge detection, smoothing, and page reordering

## Build & Run
1. Open `C:\Users\user\.gemini\antigravity\scratch\ApexScan` in Android Studio (or run with Gradle 8.10.2 and JDK 17 / Android Studio JBR).
2. Run unit tests: `gradle test`
3. Build debug APK: `gradle assembleDebug`
4. Install on a connected device or emulator and grant Camera permission (or use **Import Photos** from the gallery).
