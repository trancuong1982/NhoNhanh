#!/usr/bin/env python3
"""Đúng việc người dùng sẽ làm: đang dùng bản đã phát hành với đủ loại dữ liệu, sao lưu có mật khẩu, cài đè bản mới, khởi động lại máy.
  thu-nang-cap.py da_phat_hanh.apk moi.apk"""
import hashlib, io, json, re, struct, sys, time, zipfile
from may import *
TAI, PW = "/sdcard/Download", "matkhau2027"; TEP = ("chu.png", "ghi_am.wav", "bon_trang.pdf")
bam = lambda d: hashlib.sha256(d).hexdigest()
goc = {f: bam(open(f"/tmp/{f}", "rb").read()) for f in TEP}
def ds(): return {x.strip() for x in sh(f"ls {TAI}").splitlines() if x.startswith("NhoNhanh-")}
def lay(ten): adb("pull", f"{TAI}/{ten}", "/tmp/x.nnbk"); return open("/tmp/x.nnbk", "rb").read()
def sao(khoa):
    truoc = ds(); backup_screen()
    if khoa: tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, PW); typ(1, PW); tap("Tiếp tục")
    else: tap("Sao lưu không mật khẩu"); wait("Sao lưu không mật khẩu?"); tap("Vẫn sao lưu")
    time.sleep(3); (tap("SAVE", sec=10) if find("SAVE") else tap("Save", sec=10)); wait("Đã sao lưu đủ", False, 90); sao.dem = next(x for x in texts() if re.match(r"\d+ ghi nhớ, ", x)); print("KQ", sao.dem, flush=True); tap("Đóng"); ten = (ds() - truoc).pop(); return ten, lay(ten)
def du():
    ten, d = sao(False); n = struct.unpack(">I", d[5:9])[0]; m = json.loads(d[9:9+n]); z = zipfile.ZipFile(io.BytesIO(d[9+n:])); sh(f"rm {TAI}/{ten}")
    s = {bam(z.read(x)) for x in z.namelist() if x.startswith("files/")}; assert all(h in s for h in goc.values()), (goc, s); return sao.dem
def tim(s): home(); tap("Tìm kiếm"); typ(0, s); sh("input keyevent 4"); time.sleep(1.5)
def trang4(): return find("trang 4", False) or find("Trang 4", False)
def kiem(ten):
    home(); shot(f"{ten}-0-tong-quan"); scroll_to("Có bản nháp chưa lưu"); time.sleep(1); tap("Có bản nháp chưa lưu"); wait("nhap_dang_viet_do", False); home()
    tim("778899"); tap("Chữ trong ảnh", False); wait("1 trên 1")
    tim("440044"); c = trang4(); assert c, texts(); sh(f"input tap {c[0]} {c[1]}"); wait("Trang 4 trên 4")
    tim("ghi_am"); tap("ghi_am.wav", False); wait("Phát"); time.sleep(1); tap("Phát"); time.sleep(3); assert "Dừng phát" in texts()
    home(); tap("Nhắc lại"); wait("Sắp tới"); wait("ghi_nho_co_nhac"); shot(f"{ten}-1-nhac")
def hen(): return [l.strip() for l in sh("dumpsys alarm").splitlines() if P in l and "RTC_WAKEUP" in l or f"*walarm*:{P}" in l]

chuan_bi(); sh(f"rm -f {TAI}/NhoNhanh-*"); adb("uninstall", P, ok=False)
for f in TEP: adb("push", f"/tmp/{f}", f"{TAI}/{f}")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2)
adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
note("ghi_nho_co_nhac"); home(); tap("ghi_nho_co_nhac"); wait("Chia sẻ"); tap("Nhắc lại"); tap("Sau 1 giờ"); tap("Lưu nhắc"); time.sleep(2)
for f in TEP: home(); them_tep(); tai_xuong(f); wait(f"Bỏ tệp {f}"); tap("Lưu"); time.sleep(10)
t = time.time()
if not find("Tìm kiếm"): home()
tap("Tìm kiếm"); typ(0, "440044"); sh("input keyevent 4")
while not trang4():
    if time.time() - t > 150: shot("loi"); raise SystemExit(f"LOI: chưa đọc được trang 4: {texts()}")
    time.sleep(3)
home(); soan(); typ(0, "nhap_dang_viet_do"); time.sleep(3)
kiem("cu"); m1 = du(); say("bản đã phát hành: đủ ảnh, PDF 4 trang, ghi âm, bản nháp, lời nhắc")
ten, d = sao(True); bk = bam(d); n = struct.unpack(">I", d[5:9])[0]; assert "kdf" in json.loads(d[9:9+n]); say("sao lưu có mật khẩu trước khi cài đè")

home(); bon_nut = [x for x in texts() if x in ("Chụp ảnh", "Chọn ảnh", "Ghi chú", "Ghi âm", "Ảnh/tệp")]; assert len(bon_nut) >= 4, bon_nut; print("KQ bốn nút trước khi cài đè:", bon_nut[:4], flush=True)
adb("install", "-r", sys.argv[2]); print("KQ", sh(f"dumpsys package {P} | grep -m2 version").split()); kiem("moi"); m2 = du()
assert m1 == m2 and "1 ảnh, 1 PDF, 1 âm thanh, 1 lời nhắc" in m2 and "1 nháp" in m2, f"LOI: số liệu khác nhau: {m1} | {m2}"; say("cài đè bản mới: mở, tìm, phát đủ; tệp khớp từng byte; nháp và lời nhắc còn")
home(); l = texts(); assert all(x in l for x in bon_nut) and not find("Lưu trong vài giây", False), l; shot("sau-cai-de"); say("cài đè: bốn nút quen tay giữ nguyên, không bắt xem lại hướng dẫn")

assert hen(), "không có báo thức nào trước khi khởi động lại"; khong_dung()
adb("reboot"); time.sleep(5); adb("wait-for-device")
for _ in range(90):
    if sh("getprop sys.boot_completed").strip() == "1": break
    time.sleep(2)
time.sleep(45); sh("input keyevent 82"); sh("svc power stayon true"); sh("settings put global hide_error_dialogs 1")
for _ in range(20):
    if hen(): break
    time.sleep(6)
assert hen(), "LOI: khởi động lại xong không còn hẹn lời nhắc"; say("khởi động lại máy: lời nhắc được hẹn lại mà chưa cần mở app")
sh("settings put global auto_time 0"); g = int(sh("date +%s")) + 62 * 60; print("KQ đổi giờ:", sh(f"su 0 date @{g}").strip())
tb = lambda: [l for l in sh("dumpsys notification --noredact").splitlines() if "ghi_nho_co_nhac" in l]
for _ in range(60):
    if tb(): break
    time.sleep(10)
shot("nhac-sau-khoi-dong"); assert tb(), "LOI: tới giờ mà không có thông báo nhắc"; say("tới giờ hẹn sau khi khởi động lại: thông báo nhắc hiện đúng ghi nhớ")
home(); scroll_to("đến hạn xem lại", False); shot("den-han")

adb("uninstall", P); adb("install", sys.argv[2]); backup_screen(); pick(); typ(0, PW); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); tap("Đóng")
tim("440044"); assert trang4(); assert du() == m1; assert bam(lay(ten)) == bk; khong_dung(); say("bản sao lưu làm từ bản cũ khôi phục được ở bản mới, tệp khớp từng byte")
print("NANG CAP: TAT CA DAT")
