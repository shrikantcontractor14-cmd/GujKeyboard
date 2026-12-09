# Gujarati Voice Keyboard — updated source

## Included changes
- Added `RomanGuj.kt` for offline English-letter to Gujarati transliteration in EN.GU mode.
  - Example: `kirti` → `કીર્તિ`
  - Common Gujarati words have direct spellings; punctuation and spaces are retained.
- Basic voice typing's Auto mode now requests language detection/switching for Gujarati, English and Hindi from speech services that support those Android extras.
- Landscape keyboard rows are split into left and right halves for two-thumb typing.
- Existing source files and settings have been retained.

## Build with GitHub Actions
1. Upload the contents of this folder to the root of your GitHub repository.
2. Make sure `.github/workflows/build.yml` is included.
3. Open the repository's **Actions** tab.
4. Select **Build APK** → **Run workflow**.
5. When the workflow finishes, open the run and download the **GujKeyboard-APK** artifact.

The workflow copies all `*.kt` files, `AndroidManifest.xml`, and `method.xml` into the Android project. `method.xml` must remain in the repository root.

## Important notes
- Android's basic speech recognition language detection depends on the phone's installed speech-recognition provider. Some providers may ignore automatic language-switching extras. The existing Gemini smart-mic route already uses the app's language-detection prompt and can identify Gujarati, English, Hindi and mixed speech.
- The Kotlin transliteration file was compiled independently. A full Android APK build was not run in this environment because the Android SDK/Gradle build environment is not available here. Run the GitHub Actions workflow to perform the full Android build.
