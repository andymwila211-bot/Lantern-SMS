# Lantern SMS — Reliability hardening and adversarial test plan

This document records the first source-level hardening pass and the device/CI test matrix required before calling the app production-ready.

## Changes made in this pass

1. **Composer survives configuration recreation.** The conversation draft now uses `rememberSaveable` keyed by conversation ID. A rotation, locale/configuration recreation, or activity recreation should restore the draft for the currently open conversation instead of silently emptying it.
2. **AI provider requests require HTTPS at the transport boundary.** HTTP endpoints are rejected by `LlmClient`, even if a profile is imported or altered outside the settings screen. This prevents API keys and message context being sent in clear text.
3. **Auto-reply permission is checked again immediately before sending.** The worker re-reads the master switch, allow-list, pause state, unanswered state and latest message after the model call. Revoking permission or replying manually during model generation now prevents the send.
4. **Stale AI context is discarded.** If a newer incoming message arrives while a reply is being generated, the stale response is not sent; a replacement worker is scheduled for the newer message.

These are source changes, not a claim that a release build or physical-device test has passed. The build environment used for this pass did not contain the Gradle wrapper JAR/Android SDK needed to certify a complete Android build.

## Second source pass

The following additional changes were made after the first pass:

5. **SQLCipher now fails closed.** Native-library initialization or encrypted-database open failure throws a clear startup exception. The app no longer silently creates/opens a plaintext fallback database. Destructive downgrade migration was also removed so a version downgrade does not silently wipe the encrypted database. This is a security safeguard; later passes add recovery guidance and fail-closed key handling, but a backup/restore workflow is still missing.
6. **Outgoing SMS provider rows start as OUTBOX.** The system-provider row is no longer inserted as already SENT before `SmsManager` dispatch. On send success/failure callbacks, the provider row is updated to SENT/FAILED; synchronous dispatch failures and auto-reply dispatch failures also update the provider row to FAILED. Provider writes remain best-effort because Android may deny access depending on default-SMS-app status and platform policy.
7. **Callback transitions are atomic.** DAO transitions now conditionally move SENDING→SENT, SENDING/SENT→DELIVERED, and non-DELIVERED→FAILED. This blocks several late callback races and prevents a late sent callback from overwriting a failure. Durable per-part tracking was added in the third source pass below; physical callback-order verification remains outstanding.
8. **Retry has an atomic claim.** A failed SMS must be atomically claimed before retry dispatch, preventing two rapid Retry taps from both dispatching the same stored message. The third source pass below adds a durable dispatch state and a watchdog; ambiguous carrier acceptance is still not automatically reconcilable.
9. **Incoming SMS receiver redelivery is idempotent for exact duplicates.** The local insert is now a Room transaction that checks sender, body, and SMS timestamp before inserting. A duplicate receiver delivery returns without incrementing unread count or scheduling another auto-reply. At the end of this pass, MMS and representation-variant SMS deduplication were still gaps; later MMS work is recorded below.

## Third source pass — outbox, multipart tracking and durable drafts

10. **SMS pre-dispatch outbox and Undo window.** Manual and auto-reply SMS messages are first stored as local OUTBOX/SENDING records, then dispatched by a unique WorkManager request after a five-second delay. The worker atomically claims the row before calling `SmsManager`. Undo atomically changes only a still-queued row to CANCELLED and cancels its WorkRequest; if the worker has already claimed dispatch, Undo reports that it is too late. The system-provider OUTBOX mirror is removed best-effort when Undo wins. This is a real pre-dispatch window, not a carrier recall feature.
11. **Retry uses the same outbox path.** A failed message must win the existing atomic retry claim, then it is queued through the same delayed worker instead of being sent directly from the UI.
12. **Durable multipart callback records.** Before dispatch, the worker records the exact part count. Each sent/delivered callback updates its own `(messageId, partIndex)` row. Aggregate SENT/DELIVERED is reached only when all corresponding parts report success; any failed part marks the message failed. Duplicate and out-of-order callbacks update the same part row rather than incrementing a counter. Every retry increments a durable attempt number embedded in each PendingIntent; callbacks from older attempts are ignored so a late callback cannot mutate a later retry. Legacy broadcasts without part rows retain a compatibility path.
13. **Ambiguous process-death handling.** A worker atomically changes QUEUED to DISPATCHING before calling `SmsManager`. If the process dies in that interval, the app does not automatically resend. On app startup and through a periodic WorkManager watchdog, a DISPATCHING or accepted-but-callback-missing row older than ten minutes is marked delivery-unknown with an explanatory error. This avoids blind duplicate sends, but it is not carrier/provider reconciliation and needs physical testing.
14. **Persistent per-conversation drafts.** Drafts are stored in the encrypted Room database and restored by thread ID. Compose `rememberSaveable` still covers fast configuration changes; a short debounce writes ongoing edits to Room. Drafts are deleted when the user sends or attaches a message. The final few hundred milliseconds of typing may not survive an immediate process kill before the debounce commits.
15. **Auto-reply now queues through the same outbox.** The worker no longer bypasses the pre-dispatch queue. Its activity log and notification say “queued,” not “sent”; the sent timestamp is updated only after a successful SMS callback.
16. **SMS subscription is captured at queue time.** The selected system SMS subscription ID is stored with the local message. Dispatch and retry use that captured subscription instead of silently following a later default-SIM change. If the captured subscription has been removed, dispatch should fail rather than switching SIMs. If Android reports no selected default subscription (for example, multiple active SIMs with “ask every time”), dispatch fails with instructions to choose a default in Android settings rather than silently choosing slot 0. This policy still needs dual-SIM device testing.
17. **Incoming MMS deduplication is durable.** The receiver passes a stable content-location/transaction key, combined with sender, into an encrypted Room unique index. Message insertion and conversation unread/snippet update occur in one Room transaction. A duplicate downloaded MMS is ignored before creating another bubble or notification. Provider mirroring and actual WAP-Push redelivery behaviour still require carrier testing.
18. **Secure preferences now fail closed.** Keystore-backed encrypted preferences are required for API keys and the SQLCipher passphrase. The app no longer deletes encrypted preference metadata and no longer uses live plaintext preferences when Keystore fails. A legacy app-private fallback file is copied into encrypted storage only after encrypted storage successfully opens, then cleared. New database keys are synchronously committed and read back before database creation. A corrupt existing key is never silently replaced.
19. **Diagnostics redact common secret formats.** Crash reports and warning logs redact bearer tokens, common API-key fields, Google API key patterns, OpenAI-style `sk-` keys and `key=` query parameters before persistence or logcat output. Other arbitrary proprietary token formats still need a targeted scan; diagnostics are not a guarantee against every possible secret encoding.
20. **Seeded Gemini model IDs were checked against Google's published model lifecycle documentation on 2026-12-29.** `gemini-helium`, `gemini-3.5-flash-lite`, `gemini-4-carbon` and `gemini-4-neon` are listed by Google's current documentation. This does not prove a given account, region, billing plan or OpenAI-compatible endpoint can call each model; live provider tests are still required. Reference: https://docs.cloud.google.com/gemini/platform/models/model-versions and https://firebase.google.cn/docs/ai-logic/models.
21. **Retry callbacks are attempt-scoped.** Each dispatch increments a durable attempt number, and every sent/delivered PendingIntent carries it in both its identity and extras. A callback from an older attempt is ignored after a retry starts, preventing old part results from corrupting the new attempt.
22. **Incoming SMS local state is transactional.** The local message insert and conversation unread/snippet update now commit together. The system-provider mirror is idempotent by exact sender/body/timestamp lookup, and startup recovery fills provider IDs for local incoming SMS rows left without a mirror after process death.
23. **Unanswered auto-reply timers are restored after a scheduling crash.** App startup scans unanswered incoming conversations, re-evaluates the allow-list and pause/master rules, and enqueues any missing unique work. Existing WorkManager work is retained with KEEP, so startup does not reset an already-running timer.
24. **Unexpected dispatch exceptions are treated as ambiguous.** Only known pre-dispatch rejection classes are marked retryable. Unexpected exceptions after the durable dispatch claim become delivery-unknown instead of encouraging a potentially duplicate retry.
25. **Composer double-submit guard.** A per-conversation send lock prevents a rapid second tap or an IME-send/icon-send race from creating a second local outbox row before the composer state clears. Editing new text or opening the attachment picker unlocks the next send. Device UI tests are still required.
26. **Carrier rate-limit backoff.** A `RESULT_ERROR_LIMIT_EXCEEDED` callback sets a one-minute retry-not-before timestamp. Retry re-reads the latest database row and the DAO only claims it once the cooldown has elapsed, preventing rapid repeated retries. The cooldown is conservative and must be tuned against carrier behaviour.
27. **Auto-reply delay changes have an explicit policy.** Editing the delay resets currently unanswered, eligible conversations from the edit time using WorkManager REPLACE; the timer is not left running with a stale initial delay. The current delay is also used during process-start recovery.
28. **Master auto-reply switch cancels and restarts timers explicitly.** Turning it off cancels unique work for unanswered conversations and clears pending IDs; turning it back on starts fresh timers for currently eligible conversations. Startup recovery also cancels stale jobs when the persisted master switch is off.

## Current coverage classification

No checklist item is marked fully verified. The 70 scenarios are requirements; source-level mitigation is not the same as passing the scenario on a device. The changes above provide source-level mitigations for portions of scenarios 7, 16–23, 31–37, 52, 63, and 66–67; none are device-verified yet. They do not prove those scenarios pass. Scenarios requiring carrier, SIM, reboot, process-kill, network impairment, or real Android UI testing remain unverified. The following remain known implementation gaps:

- Carrier/provider reconciliation for ambiguous DISPATCHING records. A periodic watchdog now marks stale dispatches unknown even if the user does not reopen the app, but cannot determine whether the carrier accepted them.
- Physical-device verification of the five-second Undo race, WorkManager process-death behaviour, multipart callback ordering, retry-attempt isolation and callback delivery on different Android vendors.
- User-selectable SIM choice and physical dual-SIM/SIM-removal verification. Current policy snapshots the system-default SMS subscription at queue time; it does not yet offer an in-app SIM picker.
- Full MMS provider reconciliation and carrier-level verification. MMS dedupe and atomic local conversation/message insertion are now implemented; incoming SMS provider mirroring can still be interrupted by process death.
- Full in-app SQLCipher recovery and non-destructive backup/restore. Startup now fails closed with recovery guidance and never offers a destructive key/cache reset, but there is no verified key recovery/export flow if the Keystore key is permanently lost.
- A formal draft retention/expiry policy and a test for process death inside the 350 ms debounce interval.
- Instrumentation tests and physical-device/carrier test evidence for all 70 scenarios.
- Live provider/account/region tests for the seeded Gemini IDs and a targeted scan for proprietary token formats not covered by the diagnostics redactor.


## Required behaviour for the scenarios raised

- **Rotate while typing:** the draft must be restored exactly, including whitespace/cursor where supported. Switching to another conversation must not leak one contact's draft into another.
- **Auto-reply timer expires while internet is available:** WorkManager may start the worker once its delay and network constraint are satisfied. The worker must revalidate permission and conversation state, call the provider, then send only if the final checks still pass. A connected network is not proof that the AI endpoint is reachable or that cellular SMS service exists.
- **Timer expires while offline:** the network-constrained worker should remain pending and run when Android reports a connected network. The elapsed delay must not be silently reset. If the provider still fails, bounded retry/backoff and a visible failure record are required.
- **Cancel immediately after Send:** once `SmsManager` has accepted a send request, Android/carrier transmission cannot be reliably recalled. A true Cancel/Undo feature must therefore be a short pre-dispatch undo window, before calling `SmsManager`; after dispatch, UI must say cancellation is no longer guaranteed.
- **Airplane mode immediately after Send:** if airplane mode wins before modem dispatch, the send may fail with radio-off/no-service. If the modem/carrier already accepted it, turning on airplane mode cannot retract it. The UI must preserve a pending/unknown state until the send callback resolves and must not automatically duplicate an ambiguous send.
- **Wi-Fi available but cellular radio off:** AI generation may succeed while SMS transmission fails. These are separate network paths and must be shown separately.

## Adversarial test matrix (70 scenarios)

### Composer, navigation and lifecycle
1. Rotate portrait to landscape while typing a short draft; exact text survives.
2. Rotate while typing a long multi-line draft; no truncation.
3. Recreate the activity from a configuration change while the keyboard is open; draft and usable focus recover.
4. Switch from conversation A to B with an unsent draft; B must not display A's text.
5. Return to A; define and verify the intended per-conversation draft retention policy.
6. Background the app while typing, then return; draft remains.
7. Process death while typing; restore only if the chosen draft persistence policy promises it.
8. Force-stop and relaunch; no cross-contact draft leakage.
9. Open attachment picker, rotate, then return; selected draft is retained.
10. Cancel attachment picker; draft remains unchanged.
11. Select an attachment; text and attachment are associated with the intended recipient.
12. Tap Send twice rapidly; only one logical message is created/dispatched.
13. Press IME Send and tap the send icon rapidly; duplicate suppression holds.
14. Send a blank/whitespace-only draft; no message is created.
15. Paste text containing emoji, combining marks and RTL characters; text is preserved.

### Outgoing SMS, cancellation and carrier state
16. Tap Send then immediately navigate away; send state remains visible on return.
17. Tap Send then immediately tap Cancel before dispatch; message is not handed to SmsManager.
18. Tap Cancel after SmsManager accepts the request; UI explains that recall is not guaranteed.
19. Enable airplane mode before dispatch; message becomes a clear retryable failure.
20. Enable airplane mode immediately after dispatch; no false claim that the message was cancelled.
21. Disable airplane mode after a radio-off failure; user can retry once without creating a duplicate.
22. Lose cellular service between queueing and dispatch; failure is recorded.
23. Lose cellular service after dispatch; status remains pending/unknown until callback.
24. Wi-Fi works but cellular service is unavailable; AI and SMS outcomes are represented independently.
25. Mobile data works but carrier SMS is unavailable; AI generation must not be mistaken for SMS delivery.
26. SIM is removed before dispatch; clear failure and safe retry path.
27. SIM is swapped during pending send; do not silently send through an unintended subscription.
28. Dual-SIM device with preferred subscription changed; send uses an explicit, verified subscription policy.
29. Carrier returns generic failure; no automatic retry unless failure is known safe to retry.
30. Carrier returns rate-limit error; show backoff and prevent rapid repeated attempts.
31. Multipart SMS: all parts succeed; message reaches SENT only after all send callbacks succeed.
32. Multipart SMS: one middle part fails; message is FAILED and records the failing part.
33. Multipart callbacks arrive out of order; final status is monotonic and correct.
34. Delivery report arrives before a delayed sent callback; DELIVERED is never downgraded.
35. Delivery report never arrives; show SENT/unknown delivery, not falsely DELIVERED.
36. App process dies after SmsManager dispatch but before callback; reconcile from durable state without blind duplicate resend.
37. Repeated tap on Retry; only one retry is active.
38. Retry a failed message after changing SIM; verify chosen subscription and user confirmation.

### Auto-reply timer, connectivity and race conditions
39. Timer expires with working Wi-Fi and cellular SMS; exactly one reply is sent.
40. Timer expires while offline; worker waits and runs after connectivity returns.
41. Connectivity returns but DNS/provider endpoint is unavailable; bounded retry/backoff occurs.
42. Wi-Fi is connected but captive portal blocks internet; failure is visible and retry bounded.
43. Timer expires while mobile data is disabled but Wi-Fi works; provider call can proceed.
44. Timer expires while Wi-Fi is off but mobile data works; provider call can proceed if Android reports connected.
45. Timer expires with internet but airplane mode enabled; model may run, SMS send must fail safely.
46. Owner sends a manual reply while AI is generating; AI response is discarded.
47. Owner pauses the conversation while AI is generating; AI response is discarded.
48. Owner disables the global auto-reply switch during generation; AI response is discarded.
49. Owner disables/removes the contact from allow-list during generation; AI response is discarded.
50. New incoming message arrives during generation; stale response is discarded and a fresh job is scheduled.
51. Two incoming SMS messages arrive in the same burst; one consolidated reply, not two concurrent replies.
52. Duplicate SMS broadcast is received; deduplication prevents duplicate message and duplicate timer.
53. Reboot before timer expiry; remaining delay is restored.
54. Reboot after timer expiry while offline; job runs after network returns.
55. App update while timer pending; job is restored without duplicate work.
56. User changes configured delay while a job is pending; documented policy is applied consistently.
57. Contact is removed while worker is waiting for network; final eligibility blocks send.
58. Provider primary fails and fallback succeeds; exactly one SMS is sent and fallback is logged.
59. Both providers fail; no SMS is sent and a clear failure is logged.
60. Provider returns empty text; no empty or disclosure-only SMS is sent.
61. Provider response arrives after owner has answered; no AI SMS is sent.
62. Worker is invoked twice for the same thread; only one dispatch is possible.

### Storage, security and recovery
63. SQLCipher native library unavailable; app must not silently write private messages to plaintext SQLite.
64. SQLCipher opens an existing encrypted database; all records remain readable.
65. Database key unavailable/corrupt; app offers a safe recovery path without overwriting original data.
66. App process dies during message insert; database contains either a coherent pending record or no record, never a misleading sent record.
67. App process dies between provider insert and SmsManager dispatch; reconciliation repairs the orphaned state.
68. Imported provider profile uses HTTP; request is rejected before API key or message content leaves device.
69. Provider returns malformed JSON, empty choices or unexpected tool-call arguments; app fails safely without crashing.
70. API key appears in logs, crash reports, notifications or exported diagnostics; test must fail if any secret leaks.

## Additional engineering work still required

- Reconcile system-provider OUTBOX rows after carrier callbacks and Undo, including recovery if the provider insert succeeds but the local provider ID write is interrupted.
- Add provider reconciliation for interrupted incoming MMS mirror writes and validate the exact-timestamp SMS provider lookup across Android vendors; local SMS/MMS dedupe and transactional message/conversation persistence are now present.
- Build a non-destructive in-app encryption recovery and backup/restore workflow. The current UI warns users to preserve the installation, and secure preferences fail closed; it cannot recover a permanently lost Keystore key.
- Add an in-app SIM picker and explicit user confirmation when a queued message's captured subscription is no longer active. SMS dispatch now snapshots the system default subscription at queue time; MMS subscription selection remains system-default.
- Add instrumentation tests on physical devices/emulators and carrier matrix tests for MMS.
- Run live provider/account/region tests for every seeded AI model ID. The IDs have been checked against Google's published lifecycle documentation, but that is not proof of per-account API access.
- Add carrier/provider reconciliation for messages left in DISPATCHING/SENDING after process death or missing callbacks. The periodic watchdog marks them unknown but cannot infer carrier acceptance.
- Add migration tests and exported Room schemas; source migrations from schema versions 1→2→3→4→5→6→7→8 are present but not yet executed in this environment.

## Release gate

Do not label the app production-ready until the build pipeline is green, the unit and instrumentation suites pass, the 70 scenarios above have recorded results, SQLCipher failure is handled safely, and SMS/MMS behaviour has been tested on real SIMs and more than one Android vendor.
