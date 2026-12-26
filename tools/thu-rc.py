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
        def g():
            # Android tự hủy màn hình khi máy rảnh, máy ảo chậm có lúc quá một giây. Vẫn bắt buộc phải bị hủy thì ca thử mới có giá trị.
            t = time.time()
            while not da_huy() and time.time() - t < 30: time.sleep(1)
            assert da_huy(), "màn hình chưa bị hủy sau 30 giây, ca thử không có giá trị"; f()
        return g
    ca("Don't keep activities", kt()); ca("Don't keep activities và xoay", kt(lambda: (xoay(), thang()))); bat_lai(0)
def ca_khoa():
    sh("locksettings set-pin 2580"); home(); tap("Cài đặt"); y = scroll_to("Khóa app"); w = int(re.search(r"(\d+)x", sh("wm size"))[1]); sh(f"input tap {w-90} {y[1]+60}"); time.sleep(2)
    sh("input text 2580"); sh("input keyevent 66"); time.sleep(2); scroll_to("Khóa ngay"); tap("Khóa ngay")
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
home(); thay_so("so_cua_ban_truoc"); say(f"cài đè từ APK đã phát hành: versionCode {v1} lên {v2}, cùng chữ ký")
def trong_so():
    """Xuất bản không mật khẩu rồi đối chiếu từng tệp với bản gốc theo mã băm. Kèm luôn việc bản này chỉ tạo khi đã xác nhận rõ."""
    don(); backup_screen(); tap("Sao lưu không mật khẩu"); wait("Sao lưu không mật khẩu?"); tap("Vẫn sao lưu"); time.sleep(3); luu(); mot_trong("Đã sao lưu đủ"); tap("Đóng")
    h, z = dau(tep_moi()); assert "kdf" not in h; z = zipfile.ZipFile(io.BytesIO(z)); return {n[6:]: hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith("files/")}
def du_tep(): t = trong_so(); assert all(goc[f] in t and t[goc[f]] == goc[f] for f in goc), (goc, t)
du_tep()
if os.environ.get("NHANH"): khong_dung(); adb("uninstall", P); print("CAI DE NHANH: DAT"); sys.exit()
say("sau cài đè: ảnh, PDF, âm thanh khớp từng byte với tệp gốc")
def mo_tung_tep():
    home(); tap("Tìm kiếm"); typ(0, "ho_so"); sh("input keyevent 4"); time.sleep(1); tap("ho_so.pdf", False); time.sleep(3); assert find("PDF ho_so.pdf", False) or find("trang", False), texts(); shot("pdf")
    home(); tap("Tìm kiếm"); typ(0, "ghi_am"); sh("input keyevent 4"); time.sleep(1); tap("ghi_am.wav", False); time.sleep(2); c = find("Phát") or find("Nghe", False); assert c, texts(); sh(f"input tap {c[0]} {c[1]}"); time.sleep(1); shot("am")
    home(); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False)
mo_tung_tep(); say("mở được PDF, phát được âm thanh, tìm được chữ trong ảnh")

if not (os.environ.get("LAP") or os.environ.get("TAIHIEN")): moi_ca(); ca_khoa()
# Bấm Đóng khi được hỏi lại: hủy an toàn, không để lại tệp rỗng, không tạo bản nào.
don(); backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục"); time.sleep(3); giet(); luu(); mot_trong("Nhập lại mật khẩu"); tap("Đóng"); mot_trong("Đã hủy sao lưu"); tap("Đóng"); time.sleep(1); assert tep_moi() is None, "còn sót tệp"; say("hủy khi mất mật khẩu: không tạo tệp nào")

# ---- Chen ngang đúng lúc xác nhận thay sổ ----
don(); backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục"); time.sleep(3); luu(); mot_trong("Đã sao lưu đủ"); tap("Đóng")
note("chi_co_o_so_sau")
SO_TRUOC = {"so_cua_ban_truoc", "Ảnh chưa đặt tên", "ho_so.pdf", "ghi_am.wav"}; SO_SAU = SO_TRUOC | {"chi_co_o_so_sau"}
def ca_so():
    """Đọc hết Thư viện, cuộn tới cuối. Không nhìn Tổng quan vì ở đó mục có thể nằm dưới mép màn hình."""
    home(); tap("Thư viện"); wait("Hồ sơ"); time.sleep(1); thay_duoc, truoc = set(), None
    w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    for _ in range(12):
        n = texts(); thay_duoc |= {"Ảnh chưa đặt tên" if x.startswith("Ảnh “") else x for x in n}   # từ 0.6-rc2 ảnh chưa đặt tên hiện nhãn gợi ý
        if n == truoc: break
        truoc = n; sh(f"input swipe {w//2} {h*7//10} {w//2} {h*4//10} 400"); time.sleep(1)
    return thay_duoc & (SO_SAU | {"chen_ngang"})
def dung_so(can):
    co = ca_so(); assert co == can, f"sổ có {sorted(co)}, cần {sorted(can)}"
dung_so(SO_SAU)
SH = f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT chen_ngang -n {P}/vn.tomtom.nhonhanh.ShareActivity"
W = f"am start -a android.intent.action.VIEW -d 'nhonhanh://lam/note?w=1' -n {P}/vn.tomtom.nhonhanh.MainActivity"
def nhat_ky(tu):
    """Thứ tự sự kiện thật do Android ghi: tiến trình lên, tắt; màn nào được tạo; và các mốc đổi sổ của app (từ RC2)."""
    out = []
    for l in sh("logcat -d -v epoch -b events,main").splitlines():
        m = re.match(r"\s*(\d+\.\d+)\s+\S+\s+\S+\s+\w\s+(\S+?)\s*:\s*(.*)", l)
        if not m or float(m[1]) < tu: continue
        g, x = m[2], m[3]
        if g == "NhoNhanh" and "DOI SO" in x: out.append((float(m[1]), "mốc " + x.split("DOI SO ")[1]))
        elif P in x and g in ("am_proc_start", "am_proc_died", "am_kill"): out.append((float(m[1]), {"am_proc_start": "tiến trình lên", "am_proc_died": "tiến trình tắt", "am_kill": "bị tắt"}[g] + (" (phụ)" if ":molai" in x else "")))
        elif P in x and g in ("wm_create_activity", "wm_restart_activity"): out.append((float(m[1]), "tạo màn " + re.search(r"nhonhanh\.(\w+)[,\]]", x.replace(P + "/vn.tomtom.nhonhanh.", "nhonhanh.").replace(P + "/.", "nhonhanh."))[1] if re.search(r"(ShareActivity|MainActivity|Reopen)", x) else "tạo màn khác"))
    return " | ".join(f"+{t-tu:.2f}s {s}" for t, s in sorted(out))
def thay(chen, lui=False, sau=False):
    """chen: lệnh chạy sát ngay sau cú chạm xác nhận, trong cùng một lần gọi shell."""
    backup_screen()
    if lui:
        nut("Quay lại"); wait("Quay lại dữ liệu", False); c = [c for t, d, k, c, _ in nodes() if t == "Quay lại"][-1]
    else:
        pick(); typ(0, PW); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); c = wait("Thay dữ liệu")
    truoc = pid(); moc = float(sh("date +%s.%N").strip()); ten = P + "$"
    # sau=True: chia sẻ đúng lúc tiến trình mới vừa lên, trước khi app kịp báo kết quả.
    if sau: sh(f"input tap {c[0]} {c[1]}; i=0; while [ $i -lt 400 ]; do x=$(pidof {P}); if [ -n \"$x\" ] && [ \"$x\" != \"{truoc}\" ]; then break; fi; i=$((i+1)); done; {chen}")
    else: sh(f"input tap {c[0]} {c[1]}; {chen}")
    t = time.time(); tu_choi = False
    while time.time() - t < 60:
        n = texts()
        tu_choi_cs = "Chưa nhận nội dung này" in n
        if ("Lưu nhanh" in n or tu_choi_cs) and time.time() - t > 12:
            # Ô chia sẻ hoặc ô ghi mở từ widget nằm trên cùng: đóng lại như người dùng, rồi về app. Không tắt app, vì kết quả phải còn đó.
            print("  ô", "từ chối chia sẻ" if tu_choi_cs else "chia sẻ" if "chen_ngang" in n else "ghi từ widget", "nằm trên, tiến trình", "mới" if pid() != truoc else "cũ", flush=True)
            tap("Đóng"); time.sleep(1.5)
            if find("Bỏ"): tap("Bỏ"); time.sleep(1.5)
            sh(f"monkey -p {P} -c android.intent.category.LAUNCHER 1"); time.sleep(3); continue
        if pid() not in ("", truoc) and "Dữ liệu của app" in n: break
        # Có việc chen vào đúng lúc chốt: app được phép không thay sổ, nhưng phải nói rõ lý do.
        if pid() == truoc and any(x in y for y in n for x in ("Đang chép tệp vào ghi nhớ", "App đang ghi dở một việc lớn")): tu_choi = True; break
        time.sleep(.5)
    else: shot("loi"); raise SystemExit(f"LOI: sau khi thay sổ không có kết quả nào, tiến trình {'cũ' if pid() == truoc else 'mới'}: {texts()}")
    print("  THU TU:", nhat_ky(moc), flush=True)
    # Kết quả phải còn hiện ở lần mở app kế tiếp nếu chưa bấm Đóng.
    sh(f"am force-stop {P}"); home()
    if not tu_choi: wait("Dữ liệu của app"); wait("Đã kiểm lại từng tệp", False)
    if find("Đóng"): tap("Đóng"); time.sleep(1)
    khong_dung(); return not tu_choi
def thay_dung(chen, lui, truoc, sau):
    """Hoặc thay trọn, hoặc không thay gì và báo lý do. Bị từ chối thì sổ phải y nguyên và làm lại phải được."""
    if thay(chen, lui): dung_so(sau); return "thay ngay"
    dung_so(truoc); assert thay("true", lui), "làm lại vẫn bị từ chối"; dung_so(sau); return "từ chối có báo lý do, sổ y nguyên, làm lại được"
if os.environ.get("TAIHIEN"):   # tái hiện trên bản cũ: chỉ in thứ tự, không đòi đạt
    for i in range(3): thay(SH, i % 2 == 1, True)
    sys.exit()
if os.environ.get("LAP"):
    for i in range(14):
        d = f"sleep {i % 7 * 0.08:.2f}; {SH}; {W}"
        print("LAPCS", i, thay_dung(d, False, SO_SAU, SO_TRUOC), "|", thay_dung(d, True, SO_TRUOC, SO_SAU), flush=True)
    sys.exit()
for i, chen in enumerate([SH, W, "input keyevent 4; input keyevent 4", f"sleep 0.1; {SH}; {W}", f"{W}; input keyevent 4; {SH}", f"input tap 300 1200; sleep 0.3; {SH}"]):
    x = thay_dung(chen, False, SO_SAU, SO_TRUOC); y = thay_dung(chen, True, SO_TRUOC, SO_SAU)
    say(f"chen ngang kiểu {i+1}: đúng sổ cả hai chiều, không dừng (khôi phục: {x}; quay lại: {y})")
for k in range(3):
    thay(SH, False, True); dung_so(SO_TRUOC); thay(SH, True, True); dung_so(SO_SAU)
say("chia sẻ đúng lúc tiến trình mới vừa lên, 6 lần: kết quả khôi phục luôn còn, sổ đúng")
backup_screen(); pick(); typ(0, PW); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); mot_trong("Đã kiểm lại từng tệp"); tap("Đóng"); du_tep(); say("sau khôi phục: ảnh, PDF, âm thanh khớp từng byte với tệp gốc")
khong_giu(); khong_dung(); say("app không dừng hay treo lần nào trong cả chuỗi"); print("BAN RC: TAT CA DAT")
