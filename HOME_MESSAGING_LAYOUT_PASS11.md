# Home and Messaging Layout Pass 11

## Layout principles applied

This pass applies the Android/Material layout principles of hierarchy, grouping, predictable alignment, adaptive panes, safe interaction zones, and keeping primary actions close to their task.

### Conversation home

- Brand and automation status stay at the top because they identify the screen and communicate app state without interrupting the conversation list.
- System/permission banners sit immediately below the identity row so required setup is visible before the user starts messaging.
- Search sits directly above the content it filters; it is not separated from the conversation list by unrelated controls.
- The optional lamp shortcut strip has an explicit heading, so it reads as a purposeful secondary navigation/quick-access area rather than an unexplained row of glowing objects.
- Allow-listed conversations and the general conversation list have explicit group headings. When there is no allow-listed group, the ordinary list still receives a heading.
- Conversation rows align avatar, identity, timestamp, preview, pause state and unread count into one scan path. The avatar is an identity anchor; the title/time row is the first reading line; preview and status are secondary.
- The new-message action is an extended FAB with a text label, not an unlabeled plus floating over the content. The list reserves bottom space for it.
- Split-view navigation remains in the existing side rail; the list does not duplicate those top-level actions in the narrower pane.

### Conversation screen

- The lamp/contact header remains the visual identity anchor, while back and pause actions occupy the upper corners where they are easy to reach and do not compete with the contact title.
- The message viewport occupies all remaining vertical space. Messages scroll beneath the fixed translucent header; the measured header height establishes the resting inset so the newest content is not initially obscured.
- Message bubbles use consistent horizontal gutters and vertical rhythm, improving scanability without changing their material treatment or status actions.
- The composer remains pinned below the message viewport because composing is the primary task. A subtle separator distinguishes the action area from history without adding a heavy card.
- The composer remains outside the scrolling message list, so keyboard appearance and long histories do not move the input into the message stream.

## Source files changed

- `ConversationListScreen.kt`
- `ConversationScreen.kt`

## Verification status

- ZIP integrity is checked after packaging.
- Source structure and targeted layout markers are checked.
- Android compilation is not verified in this environment: `gradle-wrapper.jar` is absent and no system Gradle is installed.
- Runtime placement must still be reviewed on compact phones, landscape, split-screen, tablets/foldables, and with large font/display scaling. Screenshots from the compiled application are required for final visual sign-off.
