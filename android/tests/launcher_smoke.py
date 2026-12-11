"""Exercise a pinned widget on a disposable English-language Android emulator."""
import pathlib
import re
import subprocess
import time
import xml.etree.ElementTree as ET

OUT = pathlib.Path("app/build/outputs/launcher")
OUT.mkdir(parents=True, exist_ok=True)
PKG = "org.pocketradio.widget"

def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True).strip()

def tree():
    for _ in range(3):
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/pocket-radio-test.xml")
            return ET.fromstring(adb("shell", "cat", "/sdcard/pocket-radio-test.xml"))
        except (ET.ParseError, subprocess.CalledProcessError):
            time.sleep(.3)
    raise AssertionError("Launcher accessibility tree unavailable")

def find(root, text):
    for e in root.iter("node"):
        if text in (e.get("text"), e.get("content-desc")):
            return e

def tap(e):
    assert e is not None, "Control missing"
    x1,y1,x2,y2 = map(int,re.findall(r"\d+",e.get("bounds")))
    adb("shell","input","tap",(x1+x2)//2,(y1+y2)//2)

def button(text):
    for _ in range(4):
        e=find(tree(),text)
        if e is not None:
            tap(e)
            return
    raise AssertionError("Widget control unavailable: "+text)

def state(title, playing):
    for _ in range(50):
        try:
            raw=adb("shell","run-as",PKG,"cat","shared_prefs/radio.xml")
            p={v.get("name"):v.get("value",v.text) for v in ET.fromstring(raw)}
            if p.get("title")==title and p.get("playing")==str(playing).lower():
                return
        except (ET.ParseError,subprocess.CalledProcessError):
            pass
        time.sleep(.15)
    raise AssertionError(f"Expected {title=} {playing=}, got {p}")

def screenshot(name):
    (OUT/name).write_bytes(subprocess.check_output(["adb","exec-out","screencap","-p"]))

def main():
    adb("shell","am","start","-W","-n",PKG+"/.SettingsActivity")
    w,h=map(int,re.findall(r"(\d+)x(\d+)",adb("shell","wm","size"))[-1])
    for _ in range(9):
        e=find(tree(),"添加到桌面")
        if e is not None:
            tap(e)
            break
        adb("shell","input","swipe",w//2,h*4//5,w//2,h//4,350)
    else: raise AssertionError("Settings did not offer widget pinning")
    pinned=False
    for attempt in range(6):
        ui=tree()
        (OUT/f"pin-{attempt}.xml").write_text(ET.tostring(ui,encoding="unicode"))
        # Pixel Launcher uses “Add to Home screen” on some Android releases.
        choices=[n for n in ui.iter("node") if n.get("clickable")=="true" and
                 (n.get("resource-id","").split("/")[-1] in ("add_button","add_item_button","button1") or
                  any(v.lower().strip() in ("add","add automatically","add to home screen","添加","自动添加")
                      for v in [n.get("text",""),n.get("content-desc","")]))]
        if not choices:
            choices=[n for n in ui.iter("node") if n.get("text","").strip().lower() in
                     ("add automatically","add to home screen","add") and n.get("class","").endswith("Button")]
        if choices:
            tap(choices[-1]);pinned=True;break
        if find(ui,"音乐") is not None:pinned=True;break
    assert pinned,"No launcher pin confirmation control found"
    time.sleep(1)
    (OUT/"binding.txt").write_text(adb("shell","dumpsys","appwidget"))
    # Pinning can leave the app in front or automatically select a new Home page.
    if not any("launcher" in n.get("package","") for n in tree().iter("node")):
        adb("shell","input","keyevent","KEYCODE_HOME")
    for attempt in range(6):
        ui=tree()
        (OUT/f"home-{attempt}.xml").write_text(ET.tostring(ui,encoding="unicode"))
        e=find(ui,"音乐")
        if e is not None:break
        adb("shell","input","swipe",w*4//5,h//2,w//5,h//2,400)
    else: raise AssertionError("Launcher did not display the placed Pocket Radio widget")
    tap(e);state("Chime",True)
    screenshot("playing.png")
    button("暂停");state("Chime",False)
    screenshot("paused.png")
    button("播放");state("Chime",True)
    button("下一首");state("Moon",True)
    button("上一首");state("Chime",True)
    # Speaker cloth occupies the left quarter, far from all transport controls.
    ui=tree()
    face=find(ui,"Chime")
    assert face is not None,"LCD title missing"
    x1,y1,x2,y2=map(int,re.findall(r"\d+",face.get("bounds")))
    adb("shell","input","tap",x1+(x2-x1)//5,(y1+y2)//2)
    for _ in range(4):
        if any(n.get("package")==PKG for n in tree().iter("node")):break
    else: raise AssertionError("Blank area did not open Pocket Radio settings")
    print("Launcher pin, cold selection, pause/resume, previous/next and speaker tap passed.")

if __name__=="__main__":
    try:main()
    except Exception:
        screenshot("failure.png")
        (OUT/"failure.xml").write_text(ET.tostring(tree(),encoding="unicode"))
        raise
