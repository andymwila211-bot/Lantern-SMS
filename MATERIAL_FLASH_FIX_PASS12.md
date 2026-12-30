# Pass 12 — Active material consistency and bubble rendering

## Fixes

1. A procedural bubble is now alpha-gated until its selected material bitmap is ready. Reduced-motion mode no longer bypasses this readiness gate. This removes the visible placeholder/fallback bubble during first render, fast scroll, and material changes.
2. The active bubble material remains enabled when high-contrast mode is enabled. High-contrast mode uses palette text over the selected material rather than silently reverting to the frosted surface.
3. Reduced-motion mode skips the material entrance fade while still waiting for the selected bitmap, avoiding a flash of the fallback surface.
4. The procedural bitmap cache key now includes body text, typography sizes, and padding inputs. This prevents reuse of a bitmap baked with stale text metrics after font scale or layout changes.
5. Conversation avatars now inherit a clear material-specific palette for Frosted, Jelly, Stone, Wood, and Stamp. The avatar no longer dims toward near-invisibility based on the neglect flame calculation.
6. The horizontal quick-lamp strip and split-view vertical rail now receive the active bubble style so their contact orbs follow the selected mode too.

## Manual acceptance checks

- Open a conversation after a cold app start: only the selected bubble material should appear; no black/frosted placeholder should flash first.
- Rapidly fling a long conversation: each message should retain the selected material while bitmaps are generated or loaded from cache.
- Change material in settings, return to a conversation, and repeat: no old material or default frosted bubble should appear during transition.
- Repeat with reduced motion enabled: the bubble may appear without a fade, but only after the selected material is ready.
- Repeat with high contrast enabled: selected material remains visible and message text uses accessible palette contrast.
- Change system font size and reopen the thread: cached procedural text should match the new layout metrics.
- Check conversation-list avatars, horizontal lamp strip, and split-view rail in all five material modes.

## Verification limits

Source-level delimiter checks and ZIP integrity can be performed here. Android compilation and visual frame-timing checks require Gradle/Android SDK and an emulator or physical device. Do not treat this pass as device-verified until those checks are run.
