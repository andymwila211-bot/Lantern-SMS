# Lantern SMS

**Lantern SMS** is a lightweight native Android SMS/MMS messaging app (Kotlin + Jetpack Compose + Room/SQLCipher + a **Rust native core** via JNI) built for a single-user SIM-enabled tablet (**Samsung Galaxy Tab A 8.0 2019, SM-T295, 2 GB RAM, Android 11**), with zero backend server of its own.

## What's Inside

1. **Core SMS & MMS (Default SMS App)**
   - Qualifies for `ROLE_SMS`: declares `SMS_DELIVER`, `WAP_PUSH_DELIVER`, `SENDTO` (`sms`/`smsto`/`mms`/`mmsto`), and `RESPOND_VIA_MESSAGE` headless service.
   - Writes incoming SMS to `Telephony.Sms` and keeps an encrypted local Room + SQLCipher copy.
   - Multipart SMS sending via `SmsManager` with `PendingIntent` SENT & DELIVERED tracking.
   - Real MMS PDU encoding/decoding (`MmsPduCodec`) via `SmsManager.sendMultimediaMessage` / `downloadMultimediaMessage` with memory-safe image downscaling (`MmsImageProcessor`) tuned for 2 GB RAM.
   - Inline reply and mark-read notification actions.
   - Imports existing SMS & recent MMS summaries on first launch.

2. **Fast Rust Native Core (`rust_core/` → `liblantern_core.so`)**
   - Built for `arm64-v8a`, `armeabi-v7a` (SM-T295 compatible), and `x86_64`.
   - Handles E.164 phone normalization/matching & short-code/alphanumeric sender detection (`phone.rs`).
   - Untrusted SMS sanitization, prompt-injection stripping, 300-char reply capping & mandatory disclosure appending (`sanitize.rs`).
   - Strict 8-tool JSON parser & owner-command provenance guard (`tool_parser.rs`).
   - **On-device ML / statistical analytics engine** (`analytics.rs`): TF-IDF search ranking, logistic urgency scorer, sentiment score, median reply time, 24-hour rhythm histogram, neglect-risk calculation, and personalized allow-list & delay recommendations — zero network calls.
   - Lantern cone falloff, neglect dimming curve, cobweb growth, and deterministic contact lamp color hashing (`lighting.rs`).

3. **Allow-list, Four-Hour Rule & Mandatory Disclosure**
   - Per-contact enable/disable toggle stored in Room, normalized E.164 matching.
   - One-time delayed `WorkManager` job per pending conversation (`ExistingWorkPolicy.KEEP` keeps the timer from the *first* unanswered message and survives reboots via `BootReceiver`).
   - Never replies more than once per configured window, never replies to short codes or alphanumeric senders, and cancels automatically if the owner replies.
   - Mandatory non-empty AI disclosure tag appended in Rust; auto-replies carry a distinct silver-blue glass look and `"AI reply"` label.

4. **Editable AI Settings & Personal Assistant (with Gemini presets & High Thinking)**
   - Supports any HTTPS OpenAI-compatible endpoint with multiple saved provider profiles, active + fallback profile switching, custom headers JSON, temperature, max tokens, timeout, context count, revealable encrypted API key (`EncryptedSharedPreferences`), Test Connection button, and JSON export/import (API keys excluded).
   - Pre-seeded Gemini OpenAI-compatible profiles: `gemini-helium` (general default), `gemini-3.5-flash-lite` (fast), `gemini-4-neon` (complex interactive), and `gemini-4-carbon` with **Deep Thinking (`HIGH`, omitting `max_tokens`)**.
   - In-app assistant opened from the lamp row with Room chat history, `SpeechRecognizer` voice input (hidden cleanly if unavailable), optional `TextToSpeech`, and confirmation dialogs for `send_sms` (unless contact is explicitly trusted), `add_to_allow_list`, and `remove_from_allow_list`.

5. **The Lantern Scene UI**
   - No flat top app bar: a draggable hanging glowing orb on a thin tether with mechanical latch (tap tether to lock/unlock, double-tap orb to detach and drag).
   - Live directional light cone, cached tileable paper & frosted-glass grain bitmaps (zero live blur by default), inner thickness rim, floor shadow, low-count dust motes (paused in background / battery saver), cobwebs for neglected unanswered threads, per-contact lamp colors, time-of-day shifts, high-contrast solid mode, reduced-motion support, and split-view tablet layout.
   - Tiny generated PCM WAV assets (`app/src/main/res/raw/`, 3.5 KB – 22 KB each) played via `SoundPool` with per-contact chime pitch, drag hum, latch click, and `VibrationEffect` haptics.

---

## Build & Install from GitHub Actions

### 1. Download the Debug APK (No Secrets Required)
1. Push this repository (including `.github/`, `rust_core/`, `gradlew`, `gradlew.bat`, and `gradle/`) to GitHub.
2. Open your repository on GitHub and tap the **Actions** tab.
3. Click the latest **Build Debug APK** workflow run (it runs automatically on every push to `main`/`master`, or trigger it via **Run workflow**).
4. Once finished, scroll down to **Artifacts** and tap **sms-auto-reply-debug** to download the zip file.
5. Extract `app-debug.apk` on your tablet/phone.
6. Tap `app-debug.apk` to install. If Android prompts you, open **Settings** and enable **Install unknown apps** for your file manager or browser, then finish installing.

### 2. Optional: Signed Release APK Secrets
To run `.github/workflows/release.yml` (on tag push `v*` or manual dispatch), create these four secrets under **Settings → Secrets and variables → Actions**:
- `RELEASE_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w0 release.jks`).
- `KEYSTORE_PASSWORD`: Password for the keystore.
- `KEY_ALIAS`: Key alias inside the keystore.
- `KEY_PASSWORD`: Password for that key alias.

---

## Setup on Your Tablet

### Set as Default SMS App
On first launch, Lantern SMS requests `ROLE_SMS` via Android's `RoleManager` (or `ACTION_CHANGE_DEFAULT` on Android 8–9). Accept the prompt, then grant SMS, Contacts, and Notifications permissions so history imports automatically.

### Enter Your API Key
1. Tap the **Settings** gear icon (bottom of the left lamp rail on tablet landscape, or top-right on compact screens).
2. Tap **AI settings**.
3. Pick an active profile (for example **Gemini Helium (General)** or any OpenAI-compatible provider), paste your API key into the masked **API key** field, tap **Save profile**, then tap **Test connection** to verify the live response.

### Test the 4-Hour Rule Quickly
1. Open **Settings → Allow-list** and add a test contact/phone number (make sure its toggle is **ON**).
2. Open **Settings** and enable **Master auto-reply switch**.
3. Change **Delay in minutes** from `240` to **`1`**.
4. Send an SMS from that allow-listed number to the tablet and leave it unanswered for ~1 minute.
5. Lantern will call your configured model, append the mandatory disclosure tag, send the reply, flicker that conversation's lamp silver-blue, post an `"AI replied to ..."` notification, and log the event in **Activity log**.
6. Remember to change the delay back to `240` afterward!

---

## Honest Engineering Notes & Real Limitations

- **`gradle-wrapper.jar` in CI**: Because this project was authored in an environment without Java/Gradle binaries, `gradle/wrapper/gradle-wrapper.jar` is not committed as a binary blob. Both GitHub Actions workflows install Gradle 8.7 and run `gradle wrapper --gradle-version 8.7` automatically if the jar is missing, and `./gradlew` also bootstraps automatically if system `gradle` is installed.
- **Carrier MMS nuances**: `MmsPduCodec` constructs real OMA/WAP `m-send-req` PDUs and parses `m-notification-ind`/`m-retrieve-conf` PDUs through `SmsManager`. Some MVNOs or regional carrier firmwares on SM-T295 enforce custom MMSC proxy APNs or restrict third-party apps from writing full binary `content://mms/part` blobs without carrier-specific overrides; group MMS fan-out is intentionally simplified to single-thread multi-recipient `To:` headers.
- **Gemini `reasoning_effort` vs native REST**: The client speaks standard OpenAI-compatible HTTPS endpoints so any provider works (including Gemini's `/v1beta/openai/chat/completions`). When Deep Thinking is enabled for `gemini-4-carbon`, it sends `"reasoning_effort": "high"` and omits `"max_tokens"`.
- **On-device ML analytics**: To keep RAM usage tiny on a 2 GB tablet (avoiding heavy TensorFlow/PyTorch runtimes), the ML scoring engine in `rust_core/src/analytics.rs` uses pure-Rust TF-IDF indexing, logistic urgency scoring, lexicon sentiment analysis, response-time statistics, and neglect-risk modeling.
- **No local build verification**: This container did not have `rustc`, `cargo`, `javac`, or the Android SDK installed, so the GitHub Actions CI workflow is the first environment where the Rust crate and Kotlin/Gradle project compile into an APK.
