# Reel Limit – notes for Claude

Android app (Kotlin, no AndroidX, no dependencies) that gives Instagram Reels + TikTok videos one shared
daily timer and leaves messages open. The owner is a non-coder on a Xiaomi phone: explain manual steps
plainly, Xiaomi-specific.

## Build

No local Java/Android SDK. Edit → commit → push to `main` → GitHub Actions:
1. `build`: unit tests, signed APK, checks it has no INTERNET permission and no test-only control.
2. `emulator-test` (API 30 and 36): the real service against `fakeapps` (same package and view names as
   Instagram/TikTok). Screenshots, results and failure logs are in the `e2e-api*` artifacts.
3. `publish` only if both pass → `.../releases/latest/download/Reel-Limit.apk`.

Same signing key and secrets as the owner's other apps; never regenerate the key.

## How it fits together

- `GuardService` → `Engine` (own HandlerThread, 500 ms tick while a target app shows) → `detect/*Rules`
  (pure: Screen → Reading) → `SentVideoTracker` → `Decision` → timer (`Store`/`Budget`) or `Enforcer`
  (press Messages/Inbox, else Back, else `Overlays` cover).
- All screen markers live in `detect/InstagramRules.kt` and `detect/TikTokRules.kt`. When the owner sends a
  Screen check file: find the failing screen, add a unit test shaped like it, then fix the rules.

## Gotchas

- The service's `packageNames` filter means TYPE_WINDOWS_CHANGED (no package) never arrives, so Android's
  window/node cache goes stale. `Engine.freshenCache` clears it every scan; don't remove it.
- Instagram keeps the Reels pager "visible" behind chats, stories and feed: use `Screen.covered` and the
  selected tab, never the pager alone. The selected flag is on the tab's child icon. After a cold start no
  tab is selected.
- TikTok view names are scrambled and change per version; `udm` (sent-video composer) was 47.6.3's.
- Never press Back on TikTok's main screen (it closes TikTok).
- The cover leaves the top 120 dp free for the owner's trading-alarm pop-ups, and is removed whenever
  another app's window is above.
- `scrollDeltaX` is -1 when not given.
- uiautomator suspends accessibility services: don't use it in the e2e test.
- Public blockers used for marker names are GPL: take facts (names), never code.

## Rules that must hold

- No INTERNET permission. No on-screen text stored or logged. Never declare `isAccessibilityTool`.
- Unknown screens are allowed, so messages can never be blocked by mistake.

## Decisions (owner's choices, 2026-11-22)

- One shared timer, 30 min default, resets at midnight.
- When used up, block short videos only (Instagram feed, stories, search, profiles stay open).
- A video sent in a chat: play that one only, free.
- Tightening is instant; raising or pausing starts the next day. Setup test mode is one-time.
