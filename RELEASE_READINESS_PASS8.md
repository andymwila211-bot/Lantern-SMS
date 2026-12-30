# Lantern SMS — Pass 8 engineering notes

This pass continues from pass 7. It is a source change set, not a claim of carrier/device certification.

## Implemented in this pass

- MMS outgoing messages are now persisted as queued local outbox rows and dispatched by a unique WorkManager request after the five-second Undo window.
- MMS dispatch claims are atomic. Once claimed, failures are marked uncertain rather than blindly re-sent; this avoids duplicate MMS after a process death or ambiguous system-service response.
- MMS Undo uses the same atomic pre-dispatch boundary as SMS. The bubble exposes Undo for queued MMS as well as SMS.
- MMS retry is enabled only for a definite carrier callback failure. Ambiguous post-claim failures remain non-retryable until the user reviews them.
- MMS callback success updates local send status. MMS records are not yet mirrored into Android's complete MMS Provider schema.
- Incoming WAP Push download uses the subscription ID carried by the broadcast when available, falling back to the current default SMS subscription.
- SMS Provider reconciliation is scheduled periodically. It repairs local incoming/outgoing SMS records whose provider mirror ID was not persisted, and outgoing provider insertion now checks for a matching row first to reduce duplicate mirrors after a crash. This is mirror repair, not full two-way Provider reconciliation.
- Conversation history now observes a bounded newest-300 window and loads older messages in keyset pages of 100 when the user scrolls to the top. It opens at the newest message.
- Composer text field now exposes a semantic description; attachment and send actions already have content descriptions.

## Important limitations still requiring device work

1. Android provider reconciliation is best-effort and cannot reconstruct MMS rows in the platform's complete `content://mms` schema. MMS provider mirroring remains incomplete.
2. MMS callback semantics differ by Android build and carrier. The `sendMultimediaMessage` callback is not a universal end-recipient delivery receipt.
3. A password-encrypted, user-exportable database backup and restore flow is not implemented. The app currently refuses plaintext fallback and preserves the database on key/Keystore failure. Do not clear app data or uninstall while recovering a locked database.
4. The app still needs automated instrumentation for actual WorkManager process death, SQLCipher migration, default-SMS role changes, notification permission denial, SIM hot-swap, multipart callback permutations and large-history scrolling.
5. Real SMS/MMS carrier tests, dual-SIM tests, airplane-mode tests and Android-version matrix tests cannot be completed in this source-only environment.
6. Performance profiling (Macrobenchmark, frame timing, memory and battery) and TalkBack/manual contrast audits remain release gates.

## Required device acceptance checks

- Send short and multipart SMS with successful, failed, missing and out-of-order callbacks.
- Undo SMS and MMS before the worker claim; then attempt Undo after claim and confirm it reports too late.
- Kill the process after outbox claim and before callback; confirm the row becomes uncertain and is never automatically resent.
- Test MMS with image and non-image attachments, revoked URI access, oversized files, no data, captive portal, no cellular service, and both SIM slots.
- Verify local message rows and Android SMS Provider rows remain consistent after restart and role changes.
- Scroll a conversation with more than 1,000 messages; verify older pages load without jumping the viewport or duplicating rows.
- Test 200% font scaling, TalkBack, landscape, split-screen and low-memory devices.

## Build status

The archive can be checked for ZIP integrity and source structure here. Android compilation is not certified: this environment does not have a Gradle executable, the project wrapper JAR is absent, and ANDROID_HOME is not configured. The user must run Gradle Sync/build on an Android Studio installation with the Android SDK.
