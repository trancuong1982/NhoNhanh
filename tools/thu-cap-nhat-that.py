#!/usr/bin/env python3
"""Cập nhật thật từ đầu tới cuối: app cũ hỏi GitHub thật, bấm Cập nhật, trình duyệt tải đúng APK đang công khai, cài đè, ghi nhớ còn nguyên.
  thu-cap-nhat-that.py ban_cu.apk stable.apk the.txt [chi-tai]"""
import hashlib, re, sys, time
from may import *
cu, stable, the = sys.argv[1], open(sys.argv[2], "rb").read(), open(sys.argv[3]).read().strip(); so = the[1:]; ten = f"NhoNhanh-{so}.apk"; TAI = "/sdcard/Download"
chuan_bi(); sh(f"rm -f {TAI}/NhoNhanh-*"); adb("uninstall", P, ok=False); adb("install", cu); note("ghi_nho_truoc_cap_nhat")
# Bỏ các màn chào của Chrome trên máy ảo mới; không đổi đường tải.
sh("am set-debug-app --persistent com.android.chrome"); sh("echo 'chrome --disable-fre --no-first-run --no-default-browser-check' > /data/local/tmp/chrome-command-line"); sh("pm grant com.android.chrome android.permission.POST_NOTIFICATIONS")
cho_mang(); home(); ban = re.search(r"versionName=(\S+)", sh(f"dumpsys package {P}"))[1]; co_nut = ban != "0.4.0"   # 0.4.0 chưa có quyền mạng nên chưa có nút này
def mo_tep():
    """Bấm Cập nhật trong app. Bản chưa có nút thì mở thẳng tệp trên trang phát hành, như người dùng tự làm."""
    if not co_nut: sh(f"am start -a android.intent.action.VIEW -d https://github.com/trancuong1982/NhoNhanh/releases/download/{the}/{ten}"); return
    home(); cai_dat(); scroll_to(f"Có bản mới {so}"); sh("input swipe 500 1300 500 1000 400"); time.sleep(1); c = [c for t_, d, k, c, _ in nodes() if t_ == "Cập nhật"][-1]; sh(f"input tap {c[0]} {c[1]}")
def hoi():
    cai_dat(); y = scroll_to("Kiểm tra bản mới")[1]
    if y > 1300: sh("input swipe 500 1300 500 900 400"); time.sleep(1)
    wait("Kiểm tra bản mới")
    for _ in range(5):
        tap("Kiểm tra bản mới"); time.sleep(8)
        if find(f"Có bản mới {so}"): break
        print("KQ chưa thấy:", [x for x in texts() if "nối" in x or "GitHub" in x or "phiên bản" in x], flush=True); time.sleep(8)
    wait(f"Có bản mới {so}"); shot("that-1-co-ban-moi"); say(f"hỏi GitHub thật, thấy đúng bản đang công khai: {so}")
    nut = [c for t, d, k, c, _ in nodes() if t == "Cập nhật"][-1]   # mục Cài đặt cũng tên "Cập nhật"; nút nằm trong thẻ, bên dưới
    sh(f"input tap {nut[0]} {nut[1]}"); time.sleep(6)
if co_nut: hoi()
else: print("KQ bản 0.4.0 chưa có nút Kiểm tra bản mới: mở thẳng tệp trên trang phát hành", flush=True); mo_tep(); time.sleep(6)
mo = sh("dumpsys activity activities | grep -m3 'dat=http'"); print("KQ trình duyệt:", mo.strip()[:300], flush=True)
def tep():
    """Trình duyệt tự thêm " (1)" nếu từng tải cùng tên. Nội dung vẫn được so bằng SHA-256 bên dưới."""
    return next((x.strip() for x in sh(f"ls {TAI}").splitlines() if x.strip().startswith(ten[:-4]) and x.strip().endswith(".apk")), None)
t = time.time(); lai = 0
while time.time() - t < 300:
    l = [x.strip() for x in sh(f"ls {TAI}").splitlines()]
    if tep() and not any(x.endswith(".crdownload") for x in l): break
    if lai < 2 and time.time() - t > 80 * (lai + 1) and not any(x.endswith(".crdownload") or x.startswith(".pending") for x in sh(f"ls -a {TAI}").split()):
        lai += 1; shot(f"that-cho-{lai}"); print(f"KQ trình duyệt chưa bắt đầu tải, bấm Cập nhật lại lần {lai}. Đang có:", texts()[:12], flush=True); mo_tep(); time.sleep(6); continue
    c = next((find(x) for x in ("Use without an account", "No thanks", "Got it", "Download anyway", "Keep", "Download", "Continue", "Allow") if find(x)), None)
    if c: print("KQ bấm trong Chrome:", c, flush=True); sh(f"input tap {c[0]} {c[1]}")
    time.sleep(3)
shot("that-2-da-tai"); l = [x.strip() for x in sh(f"ls {TAI}").splitlines()]; assert tep(), f"LOI: không thấy {ten}: {l} | {texts()}"
time.sleep(3); adb("pull", f"{TAI}/{tep()}", "/tmp/tai.apk"); tai = open("/tmp/tai.apk", "rb").read(); h = hashlib.sha256(tai).hexdigest()
assert h == hashlib.sha256(stable).hexdigest(), h; say(f"trình duyệt tải đúng APK production, SHA-256 {h}")

# Bản giả cũ dựng từ mã mới có sổ dữ liệu đời mới hơn bản đang công khai, nên không cài lùi được. Lúc đó chỉ thử tới bước tải đúng tệp.
if len(sys.argv) > 4: khong_dung(); print("CAP NHAT THAT (toi buoc tai): DAT"); sys.exit(0)
adb("install", "-r", "/tmp/tai.apk"); v = next(l.strip() for l in sh(f"dumpsys package {P}").splitlines() if "versionName=" in l); assert v == f"versionName={so}", v
home(); wait("ghi_nho_truoc_cap_nhat"); shot("that-3-sau-cap-nhat"); assert not find("Có bản mới", False); khong_dung(); say(f"cài đè tệp vừa tải, {v}, ghi nhớ còn nguyên, hết mời cập nhật")
print("CAP NHAT THAT: TAT CA DAT")
