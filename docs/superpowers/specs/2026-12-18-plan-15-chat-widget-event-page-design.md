# Plan 15: chat, widget, event page and release versions — design

Date: 2026-12-18. Decided by the user in chat (2026-12-17/18).

## Chat (team)
- Top bar on the Chat tab with an overflow menu (three dots, like WhatsApp). The menu holds **Search**.
- **Search** works like WhatsApp's: a search field replaces the title, matches are highlighted in the messages, up/down arrows jump between matches (newest first), a count shows "n of m", Back/close ends the search.
- **Tap** on a message highlights all messages of the same sender (same member); tapping a message of that sender again removes the highlighting. Tapping another sender's message moves the highlighting to that sender.
- **Swipe** a message to the side (towards the centre, like WhatsApp) to reply: the input shows a quote bar (sender + start of the text, close button). Sent replies render the quoted message above their own text, like WhatsApp; tapping the quote scrolls to and briefly highlights the original.
- **Long press** opens actions: Reply (always), Copy, and for the user's **own** messages within **5 minutes** of sending: **Edit** and **Delete**. Edited messages show a small "edited" mark. Deleted messages stay as a grey "This message was deleted" line for everyone, so replies to them still make sense (their quote shows "Message deleted").
- Replies, edits and deletes travel as team messages to every team phone (sealed like other team messages). Only the original sender's phone (same member id) may edit or delete, and only within 5 minutes of the original's time; other phones ignore anything else. This rule guards against mistakes, not against team members: every team phone holds the team key and sees the member ids, so a team member could forge an edit or delete, just as they can send any team message under another name. The app is not live, so no compatibility with earlier builds is needed; fixtures are updated.
- **Message popup** (replaces the long-press sheet): a long press opens one row directly over the held message (below it when there is no room above), the held message set apart: action icons first (Reply, Copy, and for own messages within 5 minutes Edit and Delete), then the phone's 3 last-used reaction emojis and a **+** that opens the full emoji picker (Jetpack `androidx.emoji2:emoji2-emojipicker`). The buttons are 40 dp (a compact row; well above the 24 dp minimum of WCAG 2.2). On a phone too narrow for one row the emojis wrap into a second row. Tapping outside or Back closes it.
- **Reactions**: every team member can react to any chat message that is not deleted, with one emoji each; the same emoji again takes it back, another one replaces it. No time limit and no notification. Reactions show as one small pill under the bubble (each emoji with its count); tapping it lists who reacted with what. Reactions travel as team messages to every team phone; per member and message the newest wins (same time: the greater emoji). Reactions to a deleted message are no longer shown.
- **Last-used emojis**: each phone remembers its 3 most recently used reactions, newest first; before any use they are 👌 ❤️ 🦄.
- Everything is accessible: actions also via TalkBack custom actions (reply, highlight sender, edit, delete); reactions through the long-press action and its labelled buttons, who reacted through the reactions pill, a button of its own, search usable by keyboard, announcements for search results count.

## Widget
- Clearly different looks for "no event" and "in an event".
- No event: "Join an event" with a scan icon; tap opens the code scanner directly.
- In an event (guest): the firefly and "Call the team"; tap arms the call (hold screen, hold 2 s, starting within 3 s).

## Guest event page
- "Welcome to / <event name>" becomes a left-aligned page title at the top.
- The firefly stays centred at a fixed position that never moves, whatever status or warnings appear.
- Status and warnings below it, left-aligned.
- Never two warnings or errors at the same time: they are combined into one message (e.g. not reachable + no answer yet).

## Release versions
- main always carries the next version as X.Y.Z-SNAPSHOT, in one line of gradle.properties.
- The release job takes patch / minor / major and computes the release version from the last released tag (v0.1.0 + minor = 0.2.0). It builds, signs, tags, publishes and then commits the next patch snapshot to main.
- The version code is derived from the version (major*10000 + minor*100 + patch).

## Screenshots
- Website screenshots are retaken on the user's phone after these changes (organizer, team call, guest steps), EN and DE.
