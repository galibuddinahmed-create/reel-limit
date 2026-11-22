"""End-to-end test: the real blocker on an emulator, against stand-in Instagram and TikTok apps.

uiautomator is deliberately not used: it suspends accessibility services while it runs. Results are
read from logcat, `dumpsys` and screenshots instead.
"""
import re
import subprocess
import sys
import time
from pathlib import Path

APP = "com.gahmed.reellimit"
IG = "com.instagram.android"
TT = "com.zhiliaoapp.musically"
SERVICE = f"{APP}/{APP}.GuardService"
COVER = "ReelLimitCover"
NOTE = "ReelLimitNote"

out = Path("e2e-out")
out.mkdir(exist_ok=True)
results = []


def adb(*args, check=True, binary=False):
    done = subprocess.run(["adb", *args], capture_output=True, timeout=180)
    if check and done.returncode != 0:
        raise RuntimeError(f"adb {args} failed: {done.stdout!r} {done.stderr!r}")
    return done.stdout if binary else done.stdout.decode("utf-8", "replace")


step = 0


def full_log():
    return adb("logcat", "-d", "-v", "brief", "-s", "ReelLimit:V", "FakeSocial:V", "AndroidRuntime:E", check=False)


def log():
    """What happened since the current step started."""
    return full_log().rsplit(f"step-marker-{step}-", 1)[-1]


def new_step():
    global step
    step += 1
    adb("shell", "log", "-t", "FakeSocial", f"step-marker-{step}-")


def check(name, ok, detail=""):
    results.append((name, bool(ok)))
    print(f"{'PASS' if ok else 'FAIL'}  {name}  {detail}", flush=True)
    if not ok:
        safe = re.sub(r"[^a-z0-9]+", "-", name.lower())
        (out / f"fail-{safe}.log").write_text(log(), encoding="utf-8")
        screenshot(f"fail-{safe}")


def screenshot(name):
    (out / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", binary=True, check=False))


def control(cmd="state", **extras):
    command = ["shell", "am", "broadcast", "-n", f"{APP}/{APP}.TestControl", "--es", "cmd", cmd]
    for key, value in extras.items():
        command += ["--es", key, str(value)]
    adb(*command)
    time.sleep(0.8)
    found = re.findall(r"state used=(\d+) left=(\d+) connected=(\w+)", log())
    if not found:
        raise RuntimeError("the test control didn't answer")
    used, left, connected = found[-1]
    return {"used": int(used), "left": int(left), "connected": connected == "true"}


def used():
    return control()["used"]


def show(pkg, screen):
    new_step()
    adb("shell", "am", "start", "-n", f"{pkg}/com.fake.social.FakeActivity", "--es", "screen", screen)


def screen_now():
    found = re.findall(r"screen=(\w+) app=", log())
    return found[-1] if found else None


def reaches(screen, seconds=8):
    end = time.time() + seconds
    while time.time() < end:
        if screen_now() == screen:
            return True
        time.sleep(0.4)
    return False


def window_shown(title):
    return title in adb("shell", "dumpsys", "window", "windows")


def window_becomes(title, shown, seconds=7):
    end = time.time() + seconds
    while time.time() < end:
        if window_shown(title) == shown:
            return True
        time.sleep(0.4)
    return False


def go_home():
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    time.sleep(2.5)


def counts(name, pkg, screen, should_count, seconds=7):
    go_home()
    before = used()
    show(pkg, screen)
    time.sleep(seconds)
    if should_count:
        screenshot(f"counting-{pkg.split('.')[-1]}-{screen}")
    go_home()
    delta = used() - before
    ok = 3000 <= delta <= (seconds + 6) * 1000 if should_count else delta == 0
    check(name, ok, f"(+{delta} ms)")


def stays(name, pkg, screen):
    go_home()
    show(pkg, screen)
    time.sleep(5)
    text = log()
    check(name, screen_now() == screen and "action " not in text and not window_shown(COVER), f"(now {screen_now()})")


def redirected(name, pkg, screen, to):
    go_home()
    show(pkg, screen)
    ok = reaches(to)
    check(name, ok, f"(now {screen_now()})")


def wait_connected(seconds=90):
    end = time.time() + seconds
    while time.time() < end:
        try:
            if control()["connected"]:
                return True
        except RuntimeError:
            pass
        time.sleep(2)
    return False


def wait_booted():
    adb("wait-for-device")
    for _ in range(150):
        if adb("shell", "getprop", "sys.boot_completed", check=False).strip() == "1":
            time.sleep(8)
            adb("shell", "wm", "dismiss-keyguard", check=False)
            return
        time.sleep(2)
    raise RuntimeError("the emulator didn't finish booting")


def main():
    wait_booted()
    sdk = int(adb("shell", "getprop", "ro.build.version.sdk").strip())
    for setting in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        adb("shell", "settings", "put", "global", setting, "0")
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    adb("shell", "svc", "power", "stayon", "true")
    adb("logcat", "-G", "8M", check=False)

    adb("install", "-r", "fakeapps/build/outputs/apk/instagram/debug/fakeapps-instagram-debug.apk")
    adb("install", "-r", "fakeapps/build/outputs/apk/tiktok/debug/fakeapps-tiktok-debug.apk")
    adb("install", "-r", "app/build/outputs/apk/debug/app-debug.apk")
    if sdk >= 33:
        adb("shell", "pm", "grant", APP, "android.permission.POST_NOTIFICATIONS")

    adb("shell", "am", "start", "-n", f"{APP}/.MainActivity")
    time.sleep(6)
    screenshot("setup")
    adb("shell", "settings", "put", "secure", "enabled_accessibility_services", SERVICE)
    adb("shell", "settings", "put", "secure", "accessibility_enabled", "1")
    check("blocker connects", wait_connected())

    # --- Time left
    control("long_limit")
    control("reset")
    control("record")
    counts("Reels count", IG, "reels", True)
    counts("Reels after a cold start count", IG, "cold_reels", True)
    counts("Reel opened from elsewhere counts", IG, "viewer", True)
    counts("TikTok For You counts on the same timer", TT, "home", True)
    counts("TikTok video opened from elsewhere counts", TT, "viewer", True)
    counts("Instagram feed is free", IG, "feed", False)
    counts("old Reels player behind the feed is free", IG, "feed_stale", False)
    counts("Instagram inbox is free", IG, "inbox", False)
    counts("Instagram chat over old Reels is free", IG, "chat", False)
    counts("sent Reel is free", IG, "sent", False)
    counts("TikTok inbox is free", TT, "inbox", False)
    counts("TikTok chat is free", TT, "chat", False)
    counts("TikTok profile is free", TT, "profile", False)
    counts("sent TikTok is free", TT, "sent", False)

    show(IG, "reels")
    check("countdown shows on Reels", window_becomes(NOTE, True))
    screenshot("countdown")
    show(IG, "chat")
    check("countdown goes away in a chat", window_becomes(NOTE, False))
    show(IG, "reels")
    window_becomes(NOTE, True)
    go_home()
    check("countdown goes away on leaving", window_becomes(NOTE, False, 4))
    first = used()
    time.sleep(5)
    check("timer stops on leaving", used() == first)

    go_home()
    show(IG, "sent")
    time.sleep(3)
    before = used()
    show(IG, "sent_next")
    time.sleep(6)
    check("swiping on from a sent Reel counts", used() - before >= 2000)

    saved = adb("shell", "run-as", APP, "cat", "files/screen-check.txt", check=False)
    (out / "screen-check.txt").write_text(saved, encoding="utf-8")
    check("Screen check records layouts", "clips_viewer_view_pager" in saved and "player_view" in saved)
    check("Screen check has no on-screen text", "PRIVATE" not in saved and "see you at eight" not in saved)

    # --- Time runs out while watching
    go_home()
    control("reset")
    control("short_test")
    control("use", ms=56000)
    show(IG, "reels")
    check("time running out lands in Instagram messages", reaches("inbox", 16), f"(now {screen_now()})")
    screenshot("expired-instagram")

    # --- Time used up
    control("use", ms=5000)
    redirected("Reels go to messages", IG, "reels", "inbox")
    redirected("Reels after a cold start go to messages", IG, "cold_reels", "inbox")
    redirected("Reel opened from elsewhere goes back", IG, "viewer", "feed")
    redirected("TikTok goes to Inbox", TT, "home", "inbox")
    screenshot("expired-tiktok")
    redirected("TikTok video opened from elsewhere goes back", TT, "viewer", "profile")
    stays("Instagram chat never blocked", IG, "chat")
    stays("Instagram inbox never blocked", IG, "inbox")
    stays("Instagram feed not blocked", IG, "feed")
    stays("old Reels behind the feed not blocked", IG, "feed_stale")
    stays("sent Reel still plays", IG, "sent")
    stays("TikTok chat never blocked", TT, "chat")
    stays("TikTok inbox never blocked", TT, "inbox")
    stays("TikTok profile not blocked", TT, "profile")
    stays("sent TikTok still plays", TT, "sent")

    for pkg, name in ((IG, "Reel"), (TT, "TikTok")):
        go_home()
        show(pkg, "sent")
        time.sleep(3)
        show(pkg, "sent_next")
        check(f"swiping on from a sent {name} returns to the chat", reaches("chat"), f"(now {screen_now()})")
        time.sleep(3)
        check(f"and the {name} chat stays open", screen_now() == "chat")

    # --- The cover, when pressing messages doesn't work
    for pkg, name in ((IG, "Instagram"), (TT, "TikTok")):
        go_home()
        show(pkg, "stuck")
        check(f"cover when stuck in {name}", window_becomes(COVER, True, 10))
        time.sleep(3)
        check(f"cover is steady in {name}", window_shown(COVER))
        screenshot(f"cover-{name}")
        width, height = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm", "size"))[-1])
        new_step()
        adb("shell", "input", "tap", str(int(width * 0.9)), str(int(height * 0.923)))
        time.sleep(1.5)
        tab = "profile" if name == "TikTok" else "feed"
        check(f"{name}'s buttons work under the cover", f"pressed={tab}" in log())
        show(pkg, "chat")
        check(f"cover leaves a {name} chat", window_becomes(COVER, False, 5))
        show(pkg, "stuck")
        window_becomes(COVER, True, 10)
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        check(f"cover leaves with {name}", window_becomes(COVER, False, 4))
        show(pkg, "stuck")
        window_becomes(COVER, True, 10)
        adb("shell", "am", "start", "-n", f"{APP}/.MainActivity")
        check(f"cover never over another app ({name})", window_becomes(COVER, False, 4))
        show(pkg, "chat")

    go_home()
    adb("shell", "cmd", "statusbar", "expand-notifications")
    time.sleep(3)
    screenshot("notification")
    adb("shell", "cmd", "statusbar", "collapse")

    # --- After setup, and after a restart
    state = control("finish")
    check("finishing setup starts a fresh 30 minutes", state["used"] == 0 and state["left"] == 30 * 60_000, str(state))
    control("use", ms=700_000)
    # CLEAR_TOP, so the setup screen isn't left on top.
    adb("shell", "am", "start", "-f", "0x14000000", "-n", f"{APP}/.MainActivity")
    time.sleep(4)
    screenshot("main")
    adb("shell", "cmd", "uimode", "night", "yes")
    time.sleep(4)
    screenshot("main-dark")
    adb("shell", "cmd", "uimode", "night", "no")
    time.sleep(2)
    adb("shell", "am", "start", "-n", f"{APP}/.SettingsActivity")
    time.sleep(3)
    screenshot("settings")
    # Really watched time, so it's saved the way it is on a phone.
    counts("counting before the restart", IG, "reels", True)
    before = used()

    adb("reboot")
    time.sleep(20)
    wait_booted()
    adb("shell", "am", "start", "-W", "-n", f"{IG}/com.fake.social.FakeActivity", "--es", "screen", "feed")
    check("blocker is back after a restart", wait_connected())
    time.sleep(15)  # Android is still settling, and redraws apps, just after a restart
    after = used()
    check("time used survives a restart", abs(after - before) < 2000, f"({before} -> {after})")
    counts("still counting after a restart", IG, "reels", True)

    crashes = full_log()
    check("no crash", "FATAL EXCEPTION" not in crashes or APP not in crashes)


try:
    main()
except Exception as error:
    check("test run completes", False, repr(error))

failed = [name for name, ok in results if not ok]
print(f"\n{len(results) - len(failed)} of {len(results)} checks passed")
(out / "results.txt").write_text(
    "\n".join(f"{'PASS' if ok else 'FAIL'}  {name}" for name, ok in results), encoding="utf-8"
)
sys.exit(1 if failed else 0)
