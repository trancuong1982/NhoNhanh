#!/usr/bin/env python3
"""Thử chính APK đã thu gọn và ký, bằng thao tác thật trên màn hình: cài, dùng, cài đè, sao lưu, gỡ, cài lại, khôi phục, quay lại, khóa.
Dùng: thu-ban-ky.py ban1.apk ban2.apk   (cùng khóa, ban2 có versionCode lớn hơn)"""
import subprocess, sys, time, re, html
P = "vn.tomtom.nhonhanh.thu"; a1, a2 = sys.argv[1:3]
def adb(*x, ok=True):
    r = subprocess.run(["adb", *x], capture_output=True, text=True, timeout=180)
    if ok and r.returncode: raise SystemExit(f"LOI adb {x}: {r.stdout}{r.stderr}")
    return r.stdout + r.stderr
def sh(c, ok=False): return adb("shell", c, ok=ok)
def nodes():
    for _ in range(5):
        sh("uiautomator dump /sdcard/ui.xml"); x = adb("exec-out", "cat", "/sdcard/ui.xml", ok=False)
        if "<hierarchy" in x: break
        time.sleep(1)
    out = []
    for m in re.finditer(r'<node [^>]*>', x):
        g = lambda k: html.unescape((re.search(rf'\b{k}="([^"]*)"', m[0]) or [0, ""])[1])
        b = list(map(int, re.findall(r"\d+", g("bounds"))))
        if len(b) == 4: out.append((g("text"), g("content-desc"), g("class"), ((b[0]+b[2])//2, (b[1]+b[3])//2), g("checked")))
    return out
_nodes = nodes
def nodes():
    """Máy ảo CI hay treo trình khởi chạy: bấm Chờ rồi đọc lại. Nếu chính Nhớ Nhanh bị treo hoặc dừng thì là lỗi, không bỏ qua."""
    for _ in range(8):
        l = _nodes(); b = [t for t, *_ in l if "isn't responding" in t or "keeps stopping" in t or "has stopped" in t]
        if not b: return l
        if any("Nhớ Nhanh" in t for t in b): shot("loi"); raise SystemExit(f"LOI: app bị treo hoặc dừng: {b}")
        print("MAY AO:", b[0], flush=True); c = [c for t, d, k, c, _ in l if t in ("Wait", "Close app")]
        if c: sh(f"input tap {c[-1][0]} {c[-1][1]}")
        time.sleep(3)
    return l
def texts(): return [t or d for t, d, *_ in nodes() if t or d]
def find(s, exact=True, n=0):
    l = [c for t, d, k, c, _ in nodes() if (s in (t, d) if exact else s in t or s in d)]
    return l[n] if len(l) > n else None
def shot(n): sh(f"mkdir -p /sdcard/nnky; screencap -p /sdcard/nnky/{n}.png")
def wait(s, exact=True, sec=40):
    t = time.time()
    while time.time() - t < sec:
        c = find(s, exact)
        if c: return c
        time.sleep(.7)
    shot("loi"); print(sh("logcat -d -v brief -s NhoNhanh:* AndroidRuntime:E | tail -60")); raise SystemExit(f"LOI: chờ '{s}' không thấy. Đang có: {texts()}")
def tap(s, exact=True, sec=40): c = wait(s, exact, sec); sh(f"input tap {c[0]} {c[1]}"); time.sleep(.8)
def scroll_to(s, exact=True):
    for _ in range(10):
        c = find(s, exact)
        if c: return c
        sh("input swipe 500 1500 500 700 300"); time.sleep(.6)
    raise SystemExit(f"LOI: cuộn không thấy '{s}': {texts()}")
def field(i): return [c for t, d, k, c, _ in nodes() if k.endswith("EditText")][i]
def typ(i, s): c = field(i); sh(f"input tap {c[0]} {c[1]}"); time.sleep(.5); sh(f"input text {s}"); time.sleep(.5)
def home(): sh(f"am force-stop {P}"); sh(f"monkey -p {P} -c android.intent.category.LAUNCHER 1"); time.sleep(3)
def say(s): print("DAT:", s, flush=True)
def note(s): sh(f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{s}' -n {P}/vn.tomtom.nhonhanh.ShareActivity"); tap("Lưu"); time.sleep(2)

sh("settings put system screen_off_timeout 1800000"); sh("svc power stayon true"); sh("settings put global hide_error_dialogs 1"); sh("logcat -b all -c"); sh("logcat -G 8M"); time.sleep(20); nodes()
adb("install", "-r", a1); note("ghi_nho_truoc_khi_cai_de")
# Ảnh thật có chữ: thử thư viện đọc chữ trong bản thu gọn
adb("push", "/tmp/chu.png", "/sdcard/Download/chu.png"); sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2)
def tai_xuong(ten):
    """Tìm tệp trong trình chọn tệp của Android. Chỉ khớp tên tệp, không khớp nút xem trước ("Preview the file ...")."""
    tep = lambda: next((c for t, d, k, c, _ in nodes() if ten in t and "Preview" not in t), None)
    time.sleep(3)
    if not tep():
        c = find("Show roots")
        if c: sh(f"input tap {c[0]} {c[1]}"); time.sleep(1.5); l = [c for t, d, k, c, _ in nodes() if t == "Downloads"]; sh(f"input tap {l[-1][0]} {l[-1][1]}")
    for _ in range(20):
        c = tep()
        if c: sh(f"input tap {c[0]} {c[1]}"); time.sleep(1); return
        time.sleep(1)
    shot("loi"); raise SystemExit(f"LOI: trình chọn tệp không có {ten}: {texts()}")
home(); tap("Thêm tệp"); tap("PDF, âm thanh, tệp khác"); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); tap("Lưu"); time.sleep(3)
home(); wait("Nhớ Nhanh"); tap("Tìm kiếm"); time.sleep(8); typ(0, "778899"); wait("Chữ trong ảnh", False); say("đọc chữ trong ảnh, tìm ra (bản thu gọn)")
adb("install", "-r", a2); home(); wait("ghi_nho_truoc_khi_cai_de"); say("cài đè giữa hai APK đã ký, dữ liệu còn nguyên")

def backup_screen(): home(); tap("Cài đặt"); scroll_to("Sao lưu và khôi phục"); tap("Sao lưu và khôi phục"); wait("Sao lưu có mật khẩu")
backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, "matkhau2027"); typ(1, "matkhau2027"); tap("Tiếp tục")
time.sleep(3); shot("1-chon-noi-luu"); (tap("SAVE", sec=8) if find("SAVE") else tap("Save")); wait("Đã sao lưu đủ và kiểm lại", sec=90); shot("2-da-sao-luu"); say("sao lưu có mật khẩu qua trình chọn tệp của Android"); tap("Đóng")

adb("uninstall", P); adb("install", a2); note("chi_co_sau_khi_cai_lai")
def pick(): tap("Khôi phục từ tệp"); tai_xuong("NhoNhanh-"); wait("Nhập mật khẩu của tệp")
backup_screen(); pick(); typ(0, "saibet123"); tap("Tiếp tục"); wait("Sai mật khẩu", False, 60); tap("Đóng"); say("sai mật khẩu bị từ chối")
pick(); typ(0, "matkhau2027"); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); shot("3-xem-truoc"); tap("Không"); wait("Sao lưu có mật khẩu"); home(); wait("chi_co_sau_khi_cai_lai"); say("bấm Không thì không đổi gì")
backup_screen(); pick(); typ(0, "matkhau2027"); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); shot("4-sau-khoi-phuc"); tap("Đóng")
home(); wait("ghi_nho_truoc_khi_cai_de"); assert not find("chi_co_sau_khi_cai_lai"); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False); say("gỡ app, cài lại, khôi phục: đủ ghi nhớ, ảnh và chữ đã đọc")
backup_screen(); time.sleep(1)
c = [c for t, d, k, c, _ in nodes() if t == "Quay lại"]; sh(f"input tap {c[-1][0]} {c[-1][1]}"); time.sleep(1); wait("Quay lại dữ liệu", False); c = [c for t, d, k, c, _ in nodes() if t == "Quay lại"]; sh(f"input tap {c[-1][0]} {c[-1][1]}")
wait("Đã quay lại sổ trước", False, 60); tap("Đóng"); home(); wait("chi_co_sau_khi_cai_lai"); say("quay lại sổ trước khi khôi phục")

# Khóa bằng mã PIN thật của hệ thống
sh("locksettings set-pin 2580"); home(); tap("Cài đặt"); scroll_to("Khóa app"); c = [c for t, d, k, c, ck in nodes() if k.endswith("Switch") or ck == "false" and "Khóa app" in (t + d)]
y = scroll_to("Khóa app"); w = int(re.search(r"(\d+)x", sh("wm size"))[1]); sh(f"input tap {w-90} {y[1]+60}"); time.sleep(2)
def pin(): sh("input text 2580"); sh("input keyevent 66"); time.sleep(2)
pin(); wait("Khóa ngay"); tap("Khóa ngay"); shot("5-da-bat-khoa") ; say("bật khóa app bằng mã PIN của máy")
home(); time.sleep(2); assert not find("chi_co_sau_khi_cai_lai"), "lộ nội dung khi khóa"
for _ in range(4):  # Back đầu tiên có thể chỉ đóng bàn phím số
    if find("Nhớ Nhanh đang khóa"): break
    sh("input keyevent 4"); time.sleep(1.5)
wait("Nhớ Nhanh đang khóa"); assert not find("chi_co_sau_khi_cai_lai"); say("hủy xác thực vẫn khóa")
tap("Mở khóa"); time.sleep(1.5); pin(); wait("chi_co_sau_khi_cai_lai"); say("đúng PIN thì mở")
sh("locksettings clear --old 2580"); home(); wait("Mở cài đặt bảo mật"); assert not find("chi_co_sau_khi_cai_lai"); say("máy mất khóa màn hình: app không tự mở")
# Tệp sao lưu do chính bản 0.3.0 tạo phải khôi phục được vào bản này
if len(sys.argv) > 3:
    sh("rm -f /sdcard/Download/NhoNhanh-*"); adb("uninstall", P); adb("install", sys.argv[3]); note("ghi_nho_tu_ban_030")
    home(); tap("Thêm tệp"); tap("PDF, âm thanh, tệp khác"); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); tap("Lưu"); time.sleep(3)
    home(); tap("Tìm kiếm"); time.sleep(8); typ(0, "778899"); wait("Chữ trong ảnh", False)
    backup_screen(); tap("Sao lưu có mật khẩu"); wait("Mật khẩu"); typ(0, "matkhau2027"); typ(1, "matkhau2027"); tap("Tiếp tục"); time.sleep(3)
    (tap("SAVE", sec=8) if find("SAVE") else tap("Save")); wait("Đã sao lưu và kiểm lại", sec=90)
    adb("uninstall", P); adb("install", a2); backup_screen(); pick(); typ(0, "matkhau2027"); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); tap("Đóng")
    home(); wait("ghi_nho_tu_ban_030"); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False); say("khôi phục tệp sao lưu của 0.3.0: đủ ghi nhớ, ảnh và chữ đã đọc")

# Hộp báo lỗi của máy ảo đã ẩn, nên kiểm nhật ký hệ thống: Nhớ Nhanh không được dừng hay treo lần nào.
xau = [l for l in sh("logcat -d -b events,crash -v brief").splitlines() if P in l and ("am_crash" in l or "am_anr" in l or "Process: " in l)]
if xau: raise SystemExit(f"LOI: app từng dừng hoặc treo: {xau[:5]}")
say("app không dừng hay treo lần nào trong cả chuỗi")
print("BAN KY: TAT CA DAT")
