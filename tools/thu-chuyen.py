#!/usr/bin/env python3
"""Chuyển dữ liệu từ bản thử sang bản chính, trên đúng hai APK đã ký, cài song song.
  thu-chuyen.py thu.apk chinh.apk
Trên máy ảo tệp sao lưu nằm ở Downloads. Đường đi qua Google Drive phải thử trên điện thoại thật."""
import hashlib, io, json, struct, sys, time, zipfile
import may
from may import *
THU, CHINH = "vn.tomtom.nhonhanh.thu", "vn.tomtom.nhonhanh"
TAI, PW = "/sdcard/Download", "matkhau2027"
TEP = ("chu.png", "bon_trang.pdf", "ghi_am.wav")
bam = lambda d: hashlib.sha256(d).hexdigest()
goc = {f: bam(open(f"/tmp/{f}", "rb").read()) for f in TEP}
def dung(p):
    may.P = p; sh(f"am force-stop {THU}; am force-stop {CHINH}")
def cuoi(s): c = [c for t, d, k, c, _ in nodes() if s in (t, d)][-1]; sh(f"input tap {c[0]} {c[1]}"); time.sleep(1)
def luu(): (tap("SAVE", sec=10) if find("SAVE") else tap("Save", sec=10))
def ds(): return {x.strip() for x in sh(f"ls {TAI}").splitlines() if x.startswith("NhoNhanh-")}
def lay(ten): adb("pull", f"{TAI}/{ten}", "/tmp/x.nnbk"); return open("/tmp/x.nnbk", "rb").read()
def sao(khoa):
    truoc = ds(); backup_screen()
    if khoa: tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục")
    else: tap("Sao lưu không mật khẩu"); wait("Sao lưu không mật khẩu?"); tap("Vẫn sao lưu")
    time.sleep(3); luu(); wait("Đã sao lưu đủ", False, 90); tap("Đóng"); ten = (ds() - truoc).pop(); return ten, lay(ten)
def trong_so():
    """Xuất thử một bản không mật khẩu rồi so mã băm từng tệp với tệp gốc. Xong thì bỏ bản xuất thử, không đụng bản sao lưu chính."""
    ten, d = sao(False); n = struct.unpack(">I", d[5:9])[0]; assert "kdf" not in json.loads(d[9:9+n]); z = zipfile.ZipFile(io.BytesIO(d[9+n:]))
    sh(f"rm {TAI}/{ten}"); return {bam(z.read(x)) for x in z.namelist() if x.startswith("files/")}
def du(): s = trong_so(); assert all(h in s for h in goc.values()), (goc, s)
def tim(s): home(); tap("Tìm kiếm"); typ(0, s); sh("input keyevent 4"); time.sleep(1.5)
def mo_du(ten):
    tim("778899"); tap("Chữ trong ảnh", False); wait("1 trên 1"); shot(f"{ten}-1-anh")
    tim("440044"); tap("trang 4", False) if find("trang 4", False) else tap("Trang 4", False); wait("Trang 4 trên 4"); time.sleep(2); shot(f"{ten}-2-pdf-trang-4")
    tim("ghi_am"); tap("ghi_am.wav", False); wait("Phát"); time.sleep(1); truoc = texts(); tap("Phát"); time.sleep(3); sau = texts(); shot(f"{ten}-3-am")
    assert "00:00" in truoc and "Dừng phát" in sau and "00:00" not in sau, (truoc, sau)   # tệp dài 60 giây nên lúc đọc màn hình vẫn đang phát
def pick_(): tap("Khôi phục từ tệp"); tai_xuong("NhoNhanh-"); wait("Nhập mật khẩu của tệp")

chuan_bi(); sh("mkdir -p /sdcard/nnky"); sh(f"rm -f {TAI}/NhoNhanh-*")
for f in TEP: adb("push", f"/tmp/{f}", f"{TAI}/{f}")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2)
adb("install", sys.argv[1]); dung(THU); note("so_ban_thu")
def them(f): home(); them_tep(); tai_xuong(f); wait(f"Bỏ tệp {f}"); tap("Lưu"); time.sleep(2)
for f in ("chu.png", "ghi_am.wav", "bon_trang.pdf"): them(f); time.sleep(10)
def doi_trang_4():
    t = time.time()
    if not find("Tìm kiếm"): home()
    tap("Tìm kiếm"); typ(0, "440044"); sh("input keyevent 4")
    while not (find("trang 4", False) or find("Trang 4", False)):
        if time.time() - t > 120:
            shot("loi"); n = texts(); tap("Xem tệp chưa đọc xong"); time.sleep(2); shot("loi-2"); raise SystemExit(f"LOI: chưa đọc được trang 4: {n} | {texts()}")
        time.sleep(3)
# Bản thử thu.101 còn lỗi: tắt hẳn app giữa lúc đọc PDF thì lần mở sau không đọc tiếp. Ở đây để nó mở tới khi đọc xong.
doi_trang_4()
mo_du("thu"); du(); say("bản thử: tìm và mở được ảnh, PDF trang 4, phát được ghi âm; tệp khớp từng byte")
ten, d = sao(True); bk = bam(d); n = struct.unpack(">I", d[5:9])[0]; assert "kdf" in json.loads(d[9:9+n]); say("bản thử: sao lưu có mật khẩu, tệp đã mã hóa")

adb("install", sys.argv[2]); l = sh("pm list packages"); assert f"package:{THU}\n" in l and f"package:{CHINH}\n" in l; dung(CHINH)
note("so_rieng_ban_chinh"); say("bản chính cài song song với bản thử")
home(); trong_so("so_rieng_ban_chinh"); assert not find("so_ban_thu")
for giay in (0, 1, 2):   # tắt hẳn app ở ba thời điểm trong lúc đọc PDF, mở lại phải tự đọc tiếp
    home(); them_tep(); tai_xuong("bon_trang.pdf"); wait("Bỏ tệp bon_trang.pdf"); tap("Lưu"); time.sleep(giay); home(); doi_trang_4()
    n = [x for x in texts() if "chưa đọc" in x or "đọc lỗi" in x]; assert not n, n
    say(f"bản chính: tắt app khoảng {giay} giây sau khi lưu PDF, mở lại tự đọc tiếp đủ 4 trang")
    home(); tap("Tìm kiếm"); typ(0, "440044"); sh("input keyevent 4"); time.sleep(1); shot(f"doc-tiep-{giay}")
    if giay < 2: adb("uninstall", CHINH); adb("install", sys.argv[2]); note("so_rieng_ban_chinh")
backup_screen(); pick_(); typ(0, "saibet123"); tap("Tiếp tục"); wait("Sai mật khẩu", False, 60); shot("chinh-0-sai-mat-khau"); tap("Đóng"); home(); trong_so("so_rieng_ban_chinh"); assert not find("so_ban_thu"); say("bản chính: sai mật khẩu bị từ chối, sổ không đổi")
backup_screen(); pick_(); typ(0, PW); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); tap("Đóng")
home(); tap("Thư viện"); wait("so_ban_thu"); assert not find("so_rieng_ban_chinh"); mo_du("chinh"); du(); say("bản chính: đúng mật khẩu, mở và phát đủ ảnh, PDF trang 4, ghi âm; tệp khớp từng byte")
backup_screen(); time.sleep(1); cuoi("Quay lại"); wait("Quay lại dữ liệu", False); cuoi("Quay lại"); wait("Đã quay lại sổ trước", False, 60); tap("Đóng")
home(); tap("Thư viện"); wait("so_rieng_ban_chinh"); assert not find("so_ban_thu"); say("bản chính: hoàn tác, trở lại đúng sổ trước khi khôi phục")
khong_dung(); dung(THU); home(); tap("Thư viện"); wait("so_ban_thu"); assert not find("so_rieng_ban_chinh"); du(); khong_dung()
assert bam(lay(ten)) == bk; say("bản thử và tệp sao lưu còn nguyên sau cả chuỗi")
print("CHUYEN BAN: TAT CA DAT")
