# Reel Limit

An Android app that gives you **one daily timer for Instagram Reels and TikTok videos**, and always leaves
your **messages** in those apps open.

## What happens where

| Where you are | Time left | Time used up |
|---|---|---|
| Instagram messages, TikTok Inbox and chats | Open, free | Open |
| Instagram home, stories, search, profiles | Open, free | Open |
| Reels (the tab, or opened from feed, Explore or a profile) | Counts down | Sends you to your messages, or back |
| TikTok videos (For You, Friends, profiles, search, LIVE) | Counts down | Sends you to your Inbox, or back |
| A video a friend sent you in a chat | Plays, free | Plays |
| Swiping on from that video | Counts down | Sends you back to the chat |

- The timer is **30 minutes a day, shared** by both apps. It resets at midnight.
- **Lowering** the limit works at once. **Raising** it, or pausing for a day, starts **tomorrow**.
- A small countdown shows while you watch, with warnings at 5 minutes and 1 minute.
- If pressing Messages doesn't work, a "Time's up" cover hides the video. The app's bottom buttons stay
  usable, and so does a strip at the top for pop-up notifications.

## What it can and can't see

- It needs **Accessibility**, the only way to tell Reels from messages.
- It looks inside **Instagram and TikTok only**. For other apps it only checks the app's name.
- It **never saves text** from the screen.
- It has **no internet permission**, so it can't send anything anywhere. Every build checks this.

## Getting the APK (the app file)

On your phone, open Chrome, make sure you're logged in to github.com, then tap this link. It always
downloads the newest version:

**<https://github.com/galibuddinahmed-create/reel-limit/releases/latest/download/Reel-Limit.apk>**

## Installing it on your Xiaomi / Redmi / POCO phone

1. Open the downloaded file: tap the download notification, or find it in **File Manager → Downloads**.
2. If your phone says it can't install apps from this source, tap **Settings**, switch on **Allow from this
   source**, and go back.
3. If Xiaomi warns about an unknown app, tap **Continue** or **Install anyway**.
4. Tap **Install**, then **Open**.

### If Play Protect blocks it

Google blocks downloaded apps that ask for Accessibility, even your own.

1. Open the **Play Store**, tap your profile picture, then **Play Protect**.
2. Tap the **⚙ gear** and switch off **Scan apps with Play Protect**. Confirm with **Turn off**.
3. Open the file again from **File Manager → Downloads** and install it.
4. Go back to Play Protect and switch scanning **on** again straight away.

You need to do this again for each update.

## First launch

The app opens a **Phone setup** checklist. Do each step from the top.

When you switch on Accessibility, Android will probably say **"Restricted setting"**. That's expected:

1. Tap OK.
2. In Reel Limit tap **Open App info**.
3. Tap **⋮** in the top-right corner and choose **Allow restricted settings**.
4. Switch on Accessibility again.

## Testing it

Before you tap **Finish setup**, switch on **1-minute test limit** and check:

- [ ] Reels show a countdown, and after a minute you land in your messages.
- [ ] TikTok then opens on your Inbox.
- [ ] Chats in both apps open normally, and you can type and send.
- [ ] A video a friend sent plays. Swiping on from it takes you back to the chat.
- [ ] After restarting the phone, the notification with your time left comes back.
- [ ] Your banking apps still open.

Then tap **Finish setup**. Test mode closes for good. It also closes by itself at midnight.

## If something gets through, or gets blocked by mistake

Instagram and TikTok change their screens in updates.

1. Open **Settings → Screen check** and tap **Start**.
2. Visit the screens that went wrong, staying 3 seconds on each.
3. Come back, tap **Save the file**, and send that file to Claude. It has no text from your screen.

If nothing at all is blocked, open Reel Limit and follow the top line. The usual fix is switching Reel Limit
off and on again in Accessibility.

## What it can't stop

- Switching it off in Android's settings, uninstalling it or clearing its data.
- Watching in a web browser, in Instagram Lite or TikTok Lite, or in a cloned copy of the apps.
- Videos that play inside Instagram's normal home feed. Tapping one into the Reels player is limited.
- Android 17's "Advanced Protection" mode doesn't allow apps like this at all.
- From 2027 Google may require a one-time "allow unverified apps" setup (with a 24-hour wait) to update
  downloaded apps like this one.
