import sys, time, re
import may
from may import *
chuan_bi(); adb("push", "/tmp/bon_trang.pdf", "/sdcard/Download/bon_trang.pdf"); adb("push", "/tmp/chu.png", "/sdcard/Download/chu.png")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2)
def dang(): sh("true"); return [x for x in texts() if "trang" in x.lower() or "chưa đọc" in x]
for i in range(int(sys.argv[2])):
    giet = i % 2 == 0
    adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh("logcat -c")
    home(); them_tep(); tai_xuong("bon_trang.pdf"); wait("Bỏ tệp bon_trang.pdf"); tap("Lưu"); t = time.time(); time.sleep(2)
    if giet: home()
    if not find("Tìm kiếm"): home()
    tap("Tìm kiếm"); typ(0, "440044"); sh("input keyevent 4"); ok = False
    while time.time() - t < 100:
        if find("trang 4", False): ok = True; break
        time.sleep(3)
    print(f"KQ lượt {i} {'có tắt app' if giet else 'không tắt app'}: {'đọc xong' if ok else 'KẸT'} {time.time()-t:.0f}s", flush=True)
    if not ok:
        if find("Xem tệp chưa đọc xong"): tap("Xem tệp chưa đọc xong"); time.sleep(2)
        print("KQ màn:", texts()); p = sh(f"pidof {P}").strip(); print("KQ pid", p)
        d = sh(f"su 0 debuggerd -j {p}")
        for k in d.split("\n\n"):
            if re.search(r"tomtom|mlkit|PdfRenderer|Tasks\.await|room|DefaultDispatcher", k): print("LUONG", "\nLUONG ".join(k.splitlines()[:28]), flush=True)
        print("KQ dài", len(d)); print(sh(f"dumpsys jobscheduler {P} | head -60")); print("\n".join("LOG " + l for l in sh(f"logcat -d --pid={p}").splitlines()[-60:]))
