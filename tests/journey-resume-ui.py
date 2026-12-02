"""Smoke the restart path on a disposable x86 emulator with release Java code."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "org.openenglish.reader"

def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=30).decode()

def nodes():
    adb("shell", "uiautomator dump /sdcard/journey-resume.xml >/dev/null")
    return list(ET.fromstring(adb("exec-out", "cat", "/sdcard/journey-resume.xml")).iter("node"))

def tap(prefix):
    for _ in range(12):
        for node in nodes():
            if node.get("text", "").startswith(prefix):
                left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
                if bottom - top >= 20:
                    adb("shell", f"input tap {(left+right)//2} {(top+bottom)//2}")
                    return
        width, height = map(int, re.findall(r"(\d+)x(\d+)", adb("shell", "wm size"))[-1])
        adb("shell", f"input swipe {width//2} {int(height*.81)} {width//2} {int(height*.30)} 280")
    raise AssertionError("Button missing: " + prefix)

def expect(*fragments):
    for _ in range(6):
        text = "\n".join(n.get("text", "") for n in nodes())
        if all(word in text for word in fragments):
            return
        time.sleep(.5)
    raise AssertionError(f"Expected {fragments!r} in {text!r}")

def launch():
    adb("shell", f"am start -W -n {PACKAGE}/.JourneyActivity")

launch()
tap("我的学习路线")
tap("01  ")
tap("第 3 句 · 精听")
expect("1 / 5 · 精听", "第 3 / 3 句")
adb("shell", f"am force-stop {PACKAGE}")
launch()
expect("英语 · 继续训练", "第 3 句")
tap("英语 · 继续训练")
expect("1 / 5 · 精听", "第 3 / 3 句")
print("GUIDED_RESUME_UI_OK: a manually selected sentence survives a process restart")
