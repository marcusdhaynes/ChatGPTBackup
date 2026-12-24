#!/usr/bin/env python3
"""Disposable API34/36 emulator only: synthetic archive, viewer and explicit SAF text export."""
import hashlib,json,pathlib,re,subprocess,sys,tempfile,time,xml.etree.ElementTree as ET
OFFICIAL="com.somniel.chatgptbackup.durable"
FIXTURE=OFFICIAL+".fixture"
ACTIVITY="com.somniel.chatgptbackup.preview.MainActivity"
TITLE="Local fixture conversation"
USER="Fixture local backup message alpha"
ASSISTANT="Fixture offline answer beta"
INPUT="conversations-fixture.json"
OUTPUT="ChatGPTBackup-conversation.txt"
def adb(*args,check=True):
 result=subprocess.run(["adb",*args],capture_output=True,text=True)
 if check and result.returncode:
  raise RuntimeError("adb "+str(args)+": "+result.stderr.strip()+" "+result.stdout.strip())
 return result.stdout
def nodes():
 adb("shell","uiautomator","dump","/sdcard/chatbackup-test-ui.xml")
 return list(ET.fromstring(adb("shell","cat","/sdcard/chatbackup-test-ui.xml")).iter("node"))
def center(n):
 x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds","")))
 if x2<=x1 or y2<=y1: raise ValueError("hidden node")
 return str((x1+x2)//2),str((y1+y2)//2)
def visible(n):
 try:center(n);return True
 except ValueError:return False
def click(labels,timeout=25,required=True):
 if isinstance(labels,str): labels=[labels]
 until=time.monotonic()+timeout
 while time.monotonic()<until:
  try:
   for n in nodes():
    if not visible(n):continue
    labels_text=(n.get("text") or "",n.get("content-desc") or "")
    if any(v in labels for v in labels_text) or (TITLE in labels and any(TITLE in v for v in labels_text)):
     adb("shell","input","tap",*center(n));return True
  except (subprocess.CalledProcessError,RuntimeError,ET.ParseError,ValueError): pass
  time.sleep(.5)
 if required:
  print("UI at control failure:",[(n.get('text'),n.get('content-desc'),n.get('bounds')) for n in nodes() if n.get('text') or n.get('content-desc')])
  raise AssertionError("UI control not found: "+str(labels))
 return False
def wait_text(label,timeout=60,scroll=False):
 until=time.monotonic()+timeout; attempts=0
 while time.monotonic()<until:
  try:
   if any(visible(n) and (label in (n.get("text") or "") or label in (n.get("content-desc") or "")) for n in nodes()):return
  except (subprocess.CalledProcessError,RuntimeError,ET.ParseError,ValueError):pass
  attempts+=1
  if scroll and attempts%3==0:
   adb("shell","input","swipe","550","1900","550","750","400",check=False)
  time.sleep(.5)
 print("UI at text failure:",[(n.get("text"),n.get("content-desc"),n.get("bounds")) for n in nodes() if n.get("text") or n.get("content-desc")])
 raise AssertionError("Missing UI text "+label)
def choose_file(pkg):
 # Walk only the observed local system picker. Do not assume tapping a file
 # immediately completes an ACTION_OPEN_DOCUMENT multi-select result.
 until=time.monotonic()+75; actions=0; seen_picker=False
 while time.monotonic()<until and actions<18:
  try:
   visible_nodes=[n for n in nodes() if visible(n)]
   docs=[n for n in visible_nodes if n.get("package","").endswith("documentsui")]
   if not docs:
    if seen_picker and any(n.get("package")==pkg for n in visible_nodes):return
    time.sleep(1);continue
   seen_picker=True
   chosen=None
   # After selection, the actual confirm button has priority.
   for label in ["Open","OPEN","Select","SELECT","Open selected files"]:
    chosen=next((n for n in docs if label in (n.get("text"),n.get("content-desc")) and n.get("clickable")=="true"),None)
    if chosen is not None:break
   if chosen is None:
    chosen=next((n for n in docs if n.get("text")==INPUT or n.get("content-desc")==INPUT),None)
   if chosen is None:
    for label in ["Downloads","Download","Show roots","Open navigation drawer","Navigate up","Browse"]:
     chosen=next((n for n in docs if label in (n.get("text"),n.get("content-desc"))),None)
     if chosen is not None:break
   if chosen is not None:
    print("picker action",chosen.get("text"),chosen.get("content-desc"),chosen.get("bounds"))
    adb("shell","input","tap",*center(chosen));actions+=1;time.sleep(1.5);continue
   time.sleep(1)
  except (subprocess.CalledProcessError,RuntimeError,ET.ParseError,ValueError):time.sleep(1)
 print("picker unresolved:",[(n.get("text"),n.get("content-desc"),n.get("bounds")) for n in nodes() if n.get("text") or n.get("content-desc")])
 raise AssertionError("System local file picker did not return to app")
def import_and_view(pkg):
 assert "Status: ok" in adb("shell","am","start","-W","-n",pkg+"/"+ACTIVITY)
 click(["Open ZIP / File","Open an archive","Choose an archive to import"])
 choose_file(pkg)
 wait_text(TITLE)
 # The title must open the actual chat, not merely a card/snippet.
 click(TITLE)
 wait_text("Copy conversation as text")
 wait_text(USER,timeout=45,scroll=False)
 wait_text(ASSISTANT,timeout=45,scroll=True)
def first(pkg):
 m=re.search(r"firstInstallTime=([^\n]+)",adb("shell","dumpsys","package",pkg))
 assert m,"missing install time";return m.group(1).strip()
def saved_file():
 until=time.monotonic()+25
 while time.monotonic()<until:
  if subprocess.run(["adb","shell","test","-s","/sdcard/Download/"+OUTPUT],capture_output=True).returncode==0:return
  time.sleep(.5)
 raise AssertionError("Native local output absent")
def sha(b):return hashlib.sha256(b).hexdigest()
assert len(sys.argv)==5 and sys.argv[4] in ["official","fixture"],"usage: device.py official.apk fixture-v1.apk fixture-v2.apk MODE"
mode=sys.argv[4]
assert adb("get-serialno").strip().startswith("emulator-") and adb("shell","getprop","ro.kernel.qemu").strip()=="1"
for p in [OFFICIAL,FIXTURE]:assert "package:" not in adb("shell","pm","path",p,check=False),"Need clean emulator"
adb("shell","cmd","connectivity","airplane-mode","enable");adb("shell","svc","wifi","disable");adb("shell","svc","data","disable")
assert adb("shell","settings","get","global","airplane_mode_on").strip()=="1"
assert adb("shell","settings","get","global","wifi_on").strip()=="0"
assert "Success" in adb("install",sys.argv[1] if mode=="official" else sys.argv[2])
adb("shell","input","keyevent","82",check=False)
fixture=json.dumps([{"id":"never-real-fixture","title":TITLE,"messages":[{"role":"user","content":{"parts":[USER]}},{"role":"assistant","content":{"parts":[ASSISTANT]}}]}]).encode()
with tempfile.TemporaryDirectory() as td:
 source=pathlib.Path(td)/INPUT;source.write_bytes(fixture)
 # The boot-complete broadcast precedes emulated external-storage mount on
 # some runner images. Install baseline first (offline, not launched), then
 # bounded wait for user storage. No permissions or app changes.
 pushed=False
 for i in range(20):
  result=subprocess.run(["adb","shell","ls","-ld","/sdcard/Download"],capture_output=True,text=True)
  if result.returncode!=0:adb("shell","mkdir","-p","/sdcard/Download",check=False)
  result=subprocess.run(["adb","push",str(source),"/sdcard/Download/"+INPUT],capture_output=True,text=True)
  if result.returncode==0:pushed=True;break
  print("synthetic transfer retry",i,result.stderr.strip(),result.stdout.strip())
  time.sleep(2)
 assert pushed,"emulator external storage not ready"
 adb("shell","am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file:///sdcard/Download/"+INPUT,check=False)
 if mode=="official":
  import_and_view(OFFICIAL)
  print("PASS exact official v23 synthetic archive import and conversation view offline")
  sys.exit(0)
 original=first(FIXTURE)
 adb("shell",f"run-as {FIXTURE} sh -c 'mkdir -p files; echo retained-synthetic > files/test-marker'")
 adb("shell","am","force-stop",FIXTURE)
 assert "Success" in adb("install","-r",sys.argv[3])
 assert first(FIXTURE)==original,"fixture firstInstallTime changed"
 assert adb("shell","run-as",FIXTURE,"cat","files/test-marker").strip()=="retained-synthetic"
 original_check=pathlib.Path(td)/"original-check.json";adb("pull","/sdcard/Download/"+INPUT,str(original_check))
 assert original_check.read_bytes()==fixture
 import_and_view(FIXTURE)
 adb("shell","input","swipe","550","700","550","1900","400",check=False)
 click("Save conversation as local text")
 click(["Save","SAVE"],timeout=25)
 saved_file()
 out=pathlib.Path(td)/OUTPUT;adb("pull","/sdcard/Download/"+OUTPUT,str(out))
 expected=(TITLE+"\n\n[user]\n"+USER+"\n\n[assistant]\n"+ASSISTANT+"\n\n").encode()
 assert out.read_bytes()==expected,"fixture export mismatch"
 assert "SAF text export complete" in adb("logcat","-d","-s","ArchiveLocalExport:I","*:S")
 assert adb("shell","settings","get","global","airplane_mode_on").strip()=="1"
 assert adb("shell","settings","get","global","wifi_on").strip()=="0"
 print("PASS disposable same-key v1→v2 preserved private synthetic marker, original archive, import/view and explicit local SAF text export; expected_sha256="+sha(expected)+" actual_sha256="+sha(out.read_bytes()))
