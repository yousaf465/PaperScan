# PaperScan — Android document scanner

Native Java Android scanner using Google ML Kit document scanning and bundled Latin OCR. No account or server required.

Features: automatic edge selection and capture, perspective correction, manual corner adjustment, gallery import, up to 20 pages, JPEG/PNG for the selected page, PDF for all pages, English OCR with edit/copy/TXT export. Latest scan is kept locally until replaced or cleared.

Requirements: Android 6.0+, Google Play services and at least 1.7 GB total RAM. Initial scanner component download may require internet. PDFs are image-based; OCR text is exported separately.

## Build
Open Actions > Build Android APK. Select a successful run and download PaperScan-debug-apk, then extract app-debug.apk. Alternatively run gradle --no-daemon :app:assembleDebug with Gradle 8.9, JDK 17, and Android SDK 35.

The debug APK is for sideloading. Enable installation from the app used to open it only if you trust the source. Test scanning and OCR on a real device.
