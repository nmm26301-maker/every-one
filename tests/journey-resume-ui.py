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

def tap(prefix, exact=False):
    for _ in range(12):
        for node in nodes():
            label = node.get("text", "")
            if (label == prefix if exact else label.startswith(prefix)):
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

# Wrong listening answer becomes a real mistake, then saves a course-backed word card.
tap("返回本单元")
tap("听懂这句话")
expect("第 1 句")
tap("播放英语")
expect("已听完，请选择意思")
tap("你叫什么名字？")
expect("已记入错题本")
tap("首页")
tap("错题本 · 1 句")
expect("你好，我是梅。", "听辨 1 次")
tap("存为词卡")
expect("保存词卡", "Hi, I'm Mei.", "你好，我是梅。")
tap("保存", exact=True)
tap("首页")
tap("我的词卡 · 1 张")
tap("开始词卡复习")
expect("Hi, I'm Mei.", "显示释义")
assert all("你好，我是梅。" not in n.get("text", "") for n in nodes()), "Answer leaked before reveal"
tap("显示释义")
expect("你好，我是梅。", "听课程原句")
tap("记住了")
expect("1 张词卡 · 0 张待复习")
adb("shell", f"am force-stop {PACKAGE}")
launch()
tap("我的词卡 · 1 张")
expect("1 张词卡 · 0 张待复习")
print("STUDY_NOTES_UI_OK: wrong answer, saved word card, hidden answer, rating and restart")
