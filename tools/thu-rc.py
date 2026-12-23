#!/usr/bin/env python3
"""Thử trên APK đã ký, tải từ hai lần build độc lập.
  thu-rc.py cu.apk            chỉ tái hiện trên bản cũ, in kết quả từng ca
  thu-rc.py cu.apk moi.apk    cài đè từ bản cũ lên bản mới rồi thử hết, sai một ca là hỏng"""
import glob, hashlib, io, json, os, re, struct, sys, time, zipfile
from may import *
cu = sys.argv[1]; moi = sys.argv[2] if len(sys.argv) > 2 else None
TAI = "/sdcard/Download"; PW = "matkhau2027"
def vc(): return int(re.search(r"versionCode=(\d+)", sh(f"dumpsys package {P}"))[1])
def ky(): return re.search(r"signatures=\S+ *\[?.*", sh(f"dumpsys package {P}"))[0]
def pid(): return sh(f"pidof {P}").strip()
def don(): sh(f"rm -f {TAI}/NhoNhanh-*")
def tep_moi():
    l = [x.strip() for x in sh(f"ls -t {TAI}").splitlines() if x.startswith("NhoNhanh-")]
    if not l: return None
    adb("pull", f"{TAI}/{l[0]}", "/tmp/x.nnbk"); return open("/tmp/x.nnbk", "rb").read()
def dau(d): n = struct.unpack(">I", d[5:9])[0]; return json.loads(d[9:9+n]), d[9+n:]
def luu(): (tap("SAVE", sec=10) if find("SAVE") else tap("Save", sec=10))
def mot_trong(*s, sec=90):
    t = time.time()
    while time.time() - t < sec:
        n = texts()
        for x in s:
            if any(x in y for y in n): return x
        time.sleep(.6)
    shot("loi"); raise SystemExit(f"LOI: chờ {s}. Đang có: {n}")
def nut(s): c = [c for t, d, k, c, _ in nodes() if s in (t, d)][-1]; sh(f"input tap {c[0]} {c[1]}"); time.sleep(1)

# ---- Mật khẩu sao lưu không được tự biến thành bản không mã hóa ----
def ca(ten, pha):
    don(); backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục"); time.sleep(3)
    assert find("SAVE") or find("Save"), texts()
    truoc = pid(); pha(); time.sleep(2); mat = pid() != truoc
    luu(); r = mot_trong("Đã sao lưu", "Nhập lại mật khẩu", "Nhớ Nhanh đang khóa", "Xác nhận bằng khóa của máy")
    if r in ("Nhớ Nhanh đang khóa", "Xác nhận bằng khóa của máy"):
        if r == "Nhớ Nhanh đang khóa": tap("Mở khóa"); time.sleep(1.5)
        sh("input text 2580"); sh("input keyevent 66"); time.sleep(2); r = mot_trong("Đã sao lưu", "Nhập lại mật khẩu")
    hoi = r == "Nhập lại mật khẩu"
    if hoi:
        # Lúc còn đang hỏi thì tệp phải trống: chưa có gì được ghi ra ngoài.
        kt = sh(f"stat -c %s {TAI}/NhoNhanh-*").split(); assert all(x == "0" for x in kt), f"đã ghi {kt} byte khi chưa có mật khẩu"
        typ(0, PW); typ(1, PW); tap("Tiếp tục"); mot_trong("Đã sao lưu")
    tap("Đóng"); h, _ = dau(tep_moi()); khoa = "kdf" in h
    print(f"KQ {ten}: tiến trình {'bị giết' if mat else 'còn'}, {'có hỏi lại mật khẩu' if hoi else 'không hỏi lại'}, tệp {'CÓ mã hóa' if khoa else 'KHÔNG MÃ HÓA'}", flush=True)
    if moi:
        assert khoa, "tệp không mã hóa"
        tap("Khôi phục từ tệp"); tai_xuong("NhoNhanh-"); r = mot_trong("Nhập mật khẩu của tệp", "Xác nhận bằng khóa của máy", "Nhớ Nhanh đang khóa")
        if r != "Nhập mật khẩu của tệp":
            if r == "Nhớ Nhanh đang khóa": tap("Mở khóa"); time.sleep(1.5)
            sh("input text 2580"); sh("input keyevent 66"); time.sleep(2)
        wait("Nhập mật khẩu của tệp"); say(f"{ten}: mở tệp bắt buộc nhập mật khẩu"); tap("Đóng")
def giet():
    sh(f"su 0 kill -9 {pid()}"); time.sleep(1); assert not pid(), "chưa giết được tiến trình"
def xoay(): sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); 
def thang(): sh("settings put system user_rotation 0"); time.sleep(2)
def giet_xoay(): giet(); xoay(); thang()
def moi_ca():
    ca("bình thường", lambda: None)
    ca("xoay màn hình", lambda: (xoay(), thang()))
    ca("đổi cỡ chữ của máy", lambda: sh("settings put system font_scale 1.15")); sh("settings put system font_scale 1.0"); time.sleep(2)
    ca("giết tiến trình", giet); ca("giết tiến trình rồi xoay", giet_xoay)
def bat_lai(v):
    """Công tắc Don't keep activities chỉ được hệ thống đọc lúc khởi động nên phải khởi động lại máy ảo thật."""
    khong_dung(); sh(f"settings put global always_finish_activities {v}"); adb("reboot"); time.sleep(5); adb("wait-for-device")
    for _ in range(90):
        if adb("shell", "getprop sys.boot_completed", ok=False).strip() == "1": break
        time.sleep(2)
    time.sleep(15); sh("input keyevent 82"); chuan_bi()
def da_huy():
    x = sh("dumpsys activity activities"); i = x.find(f"{P}/vn.tomtom.nhonhanh.MainActivity"); return bool(re.search(r"MainActivity.*?state=DESTROYED", x, re.S)) and i >= 0
def khong_giu():
    bat_lai(1)
    def kt(f=lambda: None):
        def g(): time.sleep(1); assert da_huy(), "màn hình chưa bị hủy, ca thử không có giá trị"; f()
        return g
    ca("Don't keep activities", kt()); ca("Don't keep activities và xoay", kt(lambda: (xoay(), thang()))); bat_lai(0)
def ca_khoa():
    sh("locksettings set-pin 2580"); home(); tap("Cài đặt"); y = scroll_to("Khóa app"); w = int(re.search(r"(\d+)x", sh("wm size"))[1]); sh(f"input tap {w-90} {y[1]+60}"); time.sleep(2)
    sh("input text 2580"); sh("input keyevent 66"); time.sleep(2); wait("Khóa ngay"); tap("Khóa ngay")
    def vao(): home(); time.sleep(1.5); sh("input text 2580"); sh("input keyevent 66"); time.sleep(2)
    global backup_screen; cu_bs = backup_screen
    def backup_screen(): vao(); tap("Cài đặt"); scroll_to("Sao lưu và khôi phục"); tap("Sao lưu và khôi phục"); wait("Sao lưu có mật khẩu")
    ten = "bật khóa app, khóa ngay"
    ca(ten, lambda: time.sleep(2)); backup_screen = cu_bs
    # Tắt khóa app trước khi gỡ PIN của máy, nếu không app sẽ giữ khóa (đúng thiết kế).
    vao(); tap("Cài đặt"); y = scroll_to("Khóa app"); sh(f"input tap {w-90} {y[1]+60}"); time.sleep(2); sh("input text 2580"); sh("input keyevent 66"); time.sleep(2); home(); wait("Cài đặt")
    sh("locksettings clear --old 2580")

chuan_bi(); sh("mkdir -p /sdcard/nnky")
adb("install", "-r", cu); v1, k1 = vc(), ky(); note("so_cua_ban_truoc")
if not moi:
    moi_ca(); khong_giu(); print("TAI HIEN: xong"); sys.exit()

# ---- Cài đè từ APK đã phát hành của lần build khác ----
for f in ("chu.png", "ho_so.pdf", "ghi_am.wav"): adb("push", f"/tmp/{f}", f"{TAI}/{f}")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2)
goc = {f: hashlib.sha256(open(f"/tmp/{f}", "rb").read()).hexdigest() for f in ("chu.png", "ho_so.pdf", "ghi_am.wav")}
def them(f): home(); them_tep(); tai_xuong(f); wait(f"Bỏ tệp {f}"); tap("Lưu"); time.sleep(2)
for f in goc: them(f)
adb("install", "-r", moi); v2, k2 = vc(), ky(); assert v2 > v1 and k1 == k2, (v1, v2, k1, k2)
home(); wait("so_cua_ban_truoc"); say(f"cài đè từ APK đã phát hành: versionCode {v1} lên {v2}, cùng chữ ký")
def trong_so():
    """Xuất bản không mật khẩu rồi đối chiếu từng tệp với bản gốc theo mã băm. Kèm luôn việc bản này chỉ tạo khi đã xác nhận rõ."""
    don(); backup_screen(); tap("Sao lưu không mật khẩu"); wait("Sao lưu không mật khẩu?"); tap("Vẫn sao lưu"); time.sleep(3); luu(); mot_trong("Đã sao lưu đủ"); tap("Đóng")
    h, z = dau(tep_moi()); assert "kdf" not in h; z = zipfile.ZipFile(io.BytesIO(z)); return {n[6:]: hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith("files/")}
def du_tep(): t = trong_so(); assert all(goc[f] in t and t[goc[f]] == goc[f] for f in goc), (goc, t)
du_tep(); say("sau cài đè: ảnh, PDF, âm thanh khớp từng byte với tệp gốc")
def mo_tung_tep():
    home(); tap("Tìm kiếm"); typ(0, "ho_so"); sh("input keyevent 4"); time.sleep(1); tap("ho_so.pdf", False); time.sleep(3); assert find("PDF ho_so.pdf", False) or find("trang", False), texts(); shot("pdf")
    home(); tap("Tìm kiếm"); typ(0, "ghi_am"); sh("input keyevent 4"); time.sleep(1); tap("ghi_am.wav", False); time.sleep(2); c = find("Phát") or find("Nghe", False); assert c, texts(); sh(f"input tap {c[0]} {c[1]}"); time.sleep(1); shot("am")
    home(); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False)
mo_tung_tep(); say("mở được PDF, phát được âm thanh, tìm được chữ trong ảnh")

moi_ca(); ca_khoa()
# Bấm Đóng khi được hỏi lại: hủy an toàn, không để lại tệp rỗng, không tạo bản nào.
don(); backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục"); time.sleep(3); giet(); luu(); mot_trong("Nhập lại mật khẩu"); tap("Đóng"); mot_trong("Đã hủy sao lưu"); tap("Đóng"); time.sleep(1); assert tep_moi() is None, "còn sót tệp"; say("hủy khi mất mật khẩu: không tạo tệp nào")

# ---- Chen ngang đúng lúc xác nhận thay sổ ----
don(); backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục"); time.sleep(3); luu(); mot_trong("Đã sao lưu đủ"); tap("Đóng")
note("chi_co_o_so_sau")
SO_TRUOC = {"so_cua_ban_truoc", "Ảnh chưa đặt tên", "ho_so.pdf", "ghi_am.wav"}; SO_SAU = SO_TRUOC | {"chi_co_o_so_sau"}
def ca_so():
    """Đọc hết Thư viện, cuộn tới cuối. Không nhìn Tổng quan vì ở đó mục có thể nằm dưới mép màn hình."""
    home(); tap("Thư viện"); wait("Tất cả"); time.sleep(1); thay_duoc, truoc = set(), None
    w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    for _ in range(12):
        n = texts(); thay_duoc |= set(n)
        if n == truoc: break
        truoc = n; sh(f"input swipe {w//2} {h*7//10} {w//2} {h*4//10} 400"); time.sleep(1)
    return thay_duoc & (SO_SAU | {"chen_ngang"})
def dung_so(can):
    co = ca_so(); assert co == can, f"sổ có {sorted(co)}, cần {sorted(can)}"
dung_so(SO_SAU)
SH = f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT chen_ngang -n {P}/vn.tomtom.nhonhanh.ShareActivity"
W = f"am start -a android.intent.action.VIEW -d 'nhonhanh://lam/note?w=1' -n {P}/vn.tomtom.nhonhanh.MainActivity"
def thay(chen, lui=False):
    """chen: lệnh chạy sát ngay sau cú chạm xác nhận, trong cùng một lần gọi shell."""
    backup_screen()
    if lui:
        nut("Quay lại"); wait("Quay lại dữ liệu", False); c = [c for t, d, k, c, _ in nodes() if t == "Quay lại"][-1]
    else:
        pick(); typ(0, PW); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); c = wait("Thay dữ liệu")
    truoc = pid(); sh(f"input tap {c[0]} {c[1]}; {chen}")
    t = time.time()
    while time.time() - t < 40 and (pid() in ("", truoc) or not find("Dữ liệu của app")): time.sleep(.5)
    assert pid() not in ("", truoc) and find("Dữ liệu của app"), f"app không tự mở lại sau khi thay sổ: {texts()}"
    sh(f"am force-stop {P}"); home()
    if find("Đóng"): tap("Đóng")
    khong_dung()
for i, chen in enumerate([SH, W, "input keyevent 4; input keyevent 4", f"sleep 0.1; {SH}; {W}", f"{W}; input keyevent 4; {SH}", f"input tap 300 1200; sleep 0.3; {SH}"]):
    thay(chen); dung_so(SO_TRUOC)
    thay(chen, True); dung_so(SO_SAU); say(f"chen ngang kiểu {i+1}: thay sổ rồi quay lại đều đúng sổ, không dừng")
backup_screen(); pick(); typ(0, PW); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); mot_trong("Đã kiểm lại từng tệp"); tap("Đóng"); du_tep(); say("sau khôi phục: ảnh, PDF, âm thanh khớp từng byte với tệp gốc")
khong_giu(); khong_dung(); say("app không dừng hay treo lần nào trong cả chuỗi"); print("BAN RC: TAT CA DAT")
