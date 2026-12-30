# Settings UX and contrast redesign

## Scope
This pass changes the existing Jetpack Compose settings screens in place. It does not replace the application architecture or change the settings persistence callbacks.

## Changes
- App settings now has its own local search field and filters matching controls/navigation rows.
- AI settings has a separate local search covering provider configuration, auto-reply disclosure/instructions, and JSON import/export.
- Allow-list has an independent search over contact display names and normalised phone numbers.
- Activity log has an independent search over contact, address, status, reason, incoming snippet and reply text.
- Analytics has an independent search that filters metric, activity-rhythm, recommendation and keyword sections.
- Diagnostics has an independent search that filters runtime health, startup warnings and crash-report sections.
- Search fields use explicit palette text, border, label and cursor colours.
- Settings toggle/navigation surfaces use an opaque elevated surface plus a visible hairline border rather than relying on a translucent glass treatment alone.
- Settings and AI settings headers now include a short explanatory subtitle.
- Empty search results are shown in the allow-list and activity log; AI settings and diagnostics provide no-match feedback.

## Navigation/search behaviour
Each settings destination owns its own `remember`-backed query. Queries do not leak between screens. The main settings page searches only its own controls and destinations; the AI settings page searches its own provider/behaviour/import-export options.

## Important limitations
- The main Settings search is a local screen filter, not a cross-app indexed search service. It searches the controls and destinations currently exposed by AppSettingsScreen.
- AI settings search filters the provider, behaviour and transfer groups. It does not individually hide every field inside the provider editor.
- Analytics search filters high-level sections rather than querying the underlying message database.
- Contrast has been improved through opaque surfaces and explicit search-field colours, but WCAG contrast ratios still need automated screenshot sampling across light, dark and high-contrast modes.
- No emulator or physical-device preview was captured. The project cannot be compiled in this environment because Gradle wrapper JAR/system Gradle and Android SDK are unavailable.

## Manual validation checklist
1. Search `bubble`, `web`, `contrast`, `sound`, `haptic`, `auto-reply` on Settings.
2. Search `API key`, `model`, `timeout`, `system prompt`, `export JSON` on AI settings.
3. Search a contact name and phone-number fragment in Allow-list.
4. Search `FAILED`, a contact, and a message phrase in Activity Log.
5. Search `recommendation`, `rhythm`, and `sentiment` in Analytics.
6. Search `database`, `Keystore`, `warning`, and `crash` in Diagnostics.
7. Verify the screens at system font scale 1.0, 1.3 and 1.5; verify light, dark and high-contrast modes.
8. Run TalkBack and confirm search fields, controls and result states are announced in a useful order.
9. Measure actual foreground/background contrast from rendered screenshots; target WCAG 2.2 AA.
