# Lantern SMS hardening pass 7

## Implemented in this pass

1. Incoming SMS deduplication now relies on the Room unique index and `INSERT IGNORE`, rather than a check-then-insert sequence. The repository supplies a stable SHA-256 key derived from normalized sender, body, and provider timestamp. Conversation unread counters are only updated when insertion wins.
2. Incoming MMS always receives a non-null deduplication key when the WAP Push layer does not supply one, allowing the unique index to reject repeated downloads.
3. Multipart SMS send failures are not finalized until all expected sent callbacks have arrived. This avoids marking the whole message failed when a failure callback arrives before another segment's success callback. Mixed outcomes remain ambiguous and are not offered as an ordinary retry.
4. Multipart delivery failures are not finalized until all expected delivery callbacks have arrived.
5. SMS/MMS composer text is cleared only after the repository reports that the message was durably queued/accepted by the local send path. If local queueing fails, the draft is retained and the composer unlocks.
6. MMS attachments selected through temporary picker grants are copied into app-private files and exposed through the existing FileProvider, so the stored attachment reference does not depend on the picker grant remaining alive.
7. MMS dispatch captures the selected default SMS subscription ID and uses the subscription-specific SmsManager instead of silently using the device's generic default manager. Missing subscription selection is surfaced as a clear error.
8. MMS callback status changes use conditional DAO transitions so a late callback cannot overwrite a terminal state.
9. MMS dispatch records dispatch-in-progress and accepted states, allowing the existing outbox watchdog to mark old missing-callback cases as unknown instead of leaving them indefinitely as ordinary sending.

## Explicitly not certified

- Android compilation and unit/instrumentation tests were not run in this environment. The project does not contain `gradle-wrapper.jar`, and no system Gradle installation is available.
- Full durable MMS WorkManager outbox, MMS Undo, and safe MMS retry are not implemented. MMS dispatch remains immediate after the attachment is copied and the local message row is created.
- Message history pagination is not implemented; the current conversation observer still loads the complete thread.
- No real-device, carrier, dual-SIM, roaming, MMS APN, or delivery-report tests have been run.
- The dedupe key uses sender/body/timestamp. It prevents exact broadcast replays, but two genuinely separate identical messages with identical provider timestamps could collide (rare, but not impossible).
- Database backup/key recovery, complete system-provider reconciliation, and broad accessibility/performance instrumentation remain release work.

## Manual compile/test order

1. Gradle Sync and compile Kotlin sources.
2. Run `testDebugUnitTest`.
3. Run Room migration tests from every supported prior schema.
4. Test SMS single-part and multipart callbacks in both success/failure orders.
5. Test queue failure and ensure composer text remains.
6. Test MMS picker URI copied to private storage, send success/failure, app process death, and dual-SIM selection.
7. Test duplicate SMS/MMS broadcast delivery and verify unread counts increment once.
8. Test 10-minute missing-callback watchdog behaviour and verify no automatic resend occurs.
