#!/usr/bin/env python3
"""Đặt widget thật lên màn hình chính bằng bản cũ, cài đè bản mới: widget phải còn, đúng số, tự vẽ lại, chạm mở đúng ghi nhớ.
  thu-widget.py cu.apk moi.apk"""
import re, sys, time
from may import *
TEN = ("QuickWidget", "BarWidget", "RecentWidget", "PinWidget", "DueWidget")
def so():
    """Số của từng widget đang đặt, theo hệ thống."""
    d = sh("dumpsys appwidget"); d = d[d.index("Widgets:"):]; r = {}
    for k in re.split(r"\n\s*\[\d+\] id=", d)[1:]:
        m = re.search(r"ComponentInfo\{" + re.escape(P) + r"/[\w.]*\.(\w+Widget)\}", k)
        if m: r[m[1]] = int(re.match(r"\d+", k)[0])
    return r
def ve(): sh("input keyevent 3"); time.sleep(1); sh("input keyevent 3"); time.sleep(2.5)
def giu_keo(a, b, sang=False):
    """Nhấn giữ rồi kéo, như ngón tay. sang: ghé mép phải một lúc để màn hình chính lật sang trang sau."""
    sh(f"input motionevent DOWN {a[0]} {a[1]}"); time.sleep(1.3)
    if sang:
        for k in range(1, 9): sh(f"input motionevent MOVE {a[0]+(1072-a[0])*k//8} {a[1]+(1000-a[1])*k//8}")
        time.sleep(1.6); a = (1072, 1000)
    for k in range(1, 13): sh(f"input motionevent MOVE {a[0]+(b[0]-a[0])*k//12} {a[1]+(b[1]-a[1])*k//12}")
    time.sleep(1); sh(f"input motionevent UP {b[0]} {b[1]}"); time.sleep(3)
def dat(nhan, lop, toi, sang):
    for lan in range(7):
        if lan: toi = (toi[0], [1180, 700, 1420, 480, 1300, 1000][lan - 1]) if toi[0] < 300 else toi
        ve(); sh("input swipe 540 1560 540 1560 1200"); time.sleep(2)
        if not find("Widgets"): print("KQ thực đơn màn hình chính:", texts()[:20]); continue
        tap("Widgets"); time.sleep(3)
        for _ in range(12):
            if find("Nhớ Nhanh"): break
            sh("input swipe 540 1700 540 1000 300"); time.sleep(1)
        if not find(nhan) and not find("Nhớ Nhanh"): print("KQ bảng chọn chưa cuộn tới Nhớ Nhanh, mở lại", flush=True); continue
        if not find(nhan): tap("Nhớ Nhanh"); time.sleep(2)
        for _ in range(8):
            c = find(nhan)
            if c and 800 < c[1] < 1900: break   # hình xem trước nằm trên tên, phải thấy trọn mới kéo được
            sh("input swipe 540 1000 540 1450 400" if c and c[1] <= 800 else "input swipe 540 1700 540 1250 400"); time.sleep(1)
        c = find(nhan); shot(f"wd-chon-{lop}")
        if not c: print("KQ chưa thấy", nhan, texts()[:30]); continue
        print(f"KQ {lop}: tên ở {c}, kéo tới {toi}", flush=True); giu_keo((c[0], c[1] - 110), toi, sang); shot(f"wd-dat-{lop}-{lan}")
        if lop not in so(): print("KQ LUOI", [x.strip() for x in sh("dumpsys activity com.google.android.apps.nexuslauncher", ok=False).splitlines() if re.search(r"num(Columns|Rows|Shown)|cellWidthPx|cellHeightPx|workspacePadding|CellLayout|isLandscape|mOccupied", x)][:30], flush=True)
        if lop in so(): say(f"đặt {lop} lên màn hình chính"); return
        print("KQ chưa đặt được", lop, "lần", lan, so(), texts()[:12], flush=True)
    raise SystemExit(f"LOI: không đặt được {lop}")
chuan_bi(); sh("mkdir -p /sdcard/nnky"); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
note("ghi_nho_tren_widget"); home(); wait("ghi_nho_tren_widget"); print("KQ màn hình", sh("wm size").strip())
nhan = dict(RecentWidget="Gần đây 4×2", BarWidget="Thanh ghi nhớ 4×1", DueWidget="Cần xem lại 4×2", PinWidget="Đã ghim 4×2", QuickWidget="Ghi nhanh 1×1")
noi = dict(RecentWidget=((540, 700), False), BarWidget=((540, 1180), False), DueWidget=((540, 700), True), PinWidget=((540, 1300), True), QuickWidget=((135, 900), False))
for k in nhan: dat(nhan[k], k, *noi[k])
truoc = so(); assert set(truoc) == set(TEN), truoc; ve(); shot("wd-1-ban-cu"); sh("input swipe 900 1700 150 1700 250"); time.sleep(2); shot("wd-1-ban-cu-trang-2"); print("KQ số widget trước:", truoc, flush=True)
adb("install", "-r", sys.argv[2]); time.sleep(12); ve(); time.sleep(3); sau = so(); assert sau == truoc, (truoc, sau); shot("wd-2-sau-cai-de"); sh("input swipe 900 1700 150 1700 250"); time.sleep(2); shot("wd-2-sau-cai-de-trang-2"); say(f"cài đè xong đủ 5 widget, số giữ nguyên {sau}")
def trang(s):
    ve()
    for _ in range(4):
        c = find(s, False)
        if c: return c
        sh("input swipe 900 1200 150 1200 250"); time.sleep(1.5)
    shot("loi"); raise SystemExit(f"LOI: không thấy '{s}' trên màn hình chính: {texts()}")
c = trang("nội dung đang ẩn"); shot("wd-3-an"); assert not find("ghi_nho_tren_widget"), "lộ nội dung khi chưa cho hiện"; say("chưa cho hiện thì widget vẫn ẩn nội dung sau khi cài đè")
sh(f"input tap {c[0]} {c[1]}"); wait("Chia sẻ"); wait("ghi_nho_tren_widget", False); say("chạm dòng trên widget mở đúng ghi nhớ")
home(); note("ghi_nho_moi_hon"); time.sleep(4); c = trang("nội dung đang ẩn"); sh(f"input tap {c[0]} {c[1]}"); wait("ghi_nho_moi_hon", False); say("lưu ghi nhớ mới: widget tự vẽ lại, chạm mở đúng cái mới nhất")
khong_dung(); print("WIDGET: TAT CA DAT")
