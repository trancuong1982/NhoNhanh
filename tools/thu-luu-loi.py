#!/usr/bin/env python3
"""Hai ca biên của Lưu & nhắc trên APK đã ký: lưu lỗi rồi Android dựng lại màn hình hoặc tắt app, và nhận tệp không chép được.
Lỗi lưu là lỗi SQLite thật: quyền root của máy ảo đặt vào cơ sở dữ liệu một chốt từ chối đúng lệnh chuyển nháp thành ghi nhớ.
  thu-luu-loi.py app.apk"""
import sys, time
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky"); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
home(); adb("root"); time.sleep(4); adb("wait-for-device"); uid = sh(f"stat -c %u /data/data/{P}").strip(); DB = f"/data/data/{P}/databases/nhonhanh.db"
def sql(q):
    o = sh(f"""su {uid} sqlite3 {DB} "{q}" 2>&1""").strip(); assert "rror" not in o and "denied" not in o, o; return o
def hen(): return f"{P}.FIRE" in sh("dumpsys alarm") or "nhonhanh.FIRE" in sh("dumpsys alarm")
def chia(chu): sh(f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{chu}' -n {P}/vn.tomtom.nhonhanh.ShareActivity"); wait(chu); time.sleep(2)
def luu_nhac(): tap("Lưu & nhắc"); tap("Sáng mai 9:00"); tap("Lưu & nhắc")
def dem(b): return sql(f"SELECT state FROM note WHERE body='{b}'")
def gio(b): return sql(f"SELECT r.at FROM reminder r JOIN note n ON n.id=r.noteId WHERE n.body='{b}' AND n.state='saved'")
def chot(on): sql("CREATE TRIGGER thu_hong BEFORE UPDATE ON note WHEN NEW.state='saved' BEGIN SELECT RAISE(ABORT,'thu'); END" if on else "DROP TRIGGER IF EXISTS thu_hong")

# 1. Lưu lỗi, đổi sáng tối để Android dựng lại đúng màn này, rồi bấm Lưu lại.
chot(True); chia("phieu_hen_mot"); luu_nhac(); wait("Chưa lưu được", False); assert dem("phieu_hen_mot") == "draft" and not hen(), "chưa lưu mà đã hẹn"
sh("cmd uimode night yes"); time.sleep(4); wait("Chưa lưu được", False); wait("Nhắc: Ngày mai, 09:00", False); shot("ll-1-dung-lai"); chot(False); sh("cmd uimode night no"); time.sleep(3)
tap("Lưu"); time.sleep(3); assert dem("phieu_hen_mot") == "saved" and gio("phieu_hen_mot"), "mất giờ nhắc"; assert hen(); say("lưu lỗi, Android dựng lại màn hai lần, bấm Lưu: vẫn đủ giờ nhắc, đã hẹn")
# 2. Lưu lỗi rồi app bị tắt hẳn: mở nháp từ Tổng quan, bấm Lưu.
chot(True); chia("phieu_hen_hai"); luu_nhac(); wait("Chưa lưu được", False); sh(f"am force-stop {P}"); chot(False); home(); tap("Viết tiếp", False); wait("phieu_hen_hai"); wait("Nhắc: Ngày mai, 09:00", False); shot("ll-2-mo-nhap")
tap("Lưu"); wait("Đã lưu", False); time.sleep(2); assert dem("phieu_hen_hai") == "saved" and gio("phieu_hen_hai"), "mất giờ nhắc"; say("lưu lỗi, app bị tắt, mở lại nháp rồi lưu: vẫn đủ giờ nhắc")
# 3. App gửi đưa một tệp không đọc được.
n = sql("SELECT COUNT(*) FROM note WHERE state='saved'"); r = sql("SELECT COUNT(*) FROM reminder")
sh(f"am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://khong.ton.tai/1 -n {P}/vn.tomtom.nhonhanh.ShareActivity"); wait("chưa hoàn tất", False); time.sleep(1); tap("Lưu"); wait("Chưa lưu: tệp không chép được", False); shot("ll-3-tep-hong")
assert not find("Đã lưu", False), texts(); assert (n, r) == (sql("SELECT COUNT(*) FROM note WHERE state='saved'"), sql("SELECT COUNT(*) FROM reminder")), "tệp hỏng mà vẫn lưu hoặc hẹn"; say("tệp không chép được: báo chưa lưu, không tạo ghi nhớ, không hẹn nhắc")
home(); wait("Có bản nháp chưa lưu"); shot("ll-5-thay-nhap"); tap("Viết tiếp", False); wait("Lưu nhanh"); wait("chưa hoàn tất", False); say("tắt app mở lại: nháp có tệp hỏng vẫn thấy ở Tổng quan và mở lại được")
# 4. Có chữ kèm tệp hỏng: nói rõ chỉ lưu phần chữ.
sh(f"am force-stop {P}"); sh(f"am start -a android.intent.action.SEND -t image/png --es android.intent.extra.TEXT chu_kem_tep --eu android.intent.extra.STREAM content://khong.ton.tai/2 -n {P}/vn.tomtom.nhonhanh.ShareActivity"); wait("chưa hoàn tất", False); time.sleep(1); luu_nhac(); wait("Mới lưu được một phần"); shot("ll-4-mot-phan"); tap("Đóng"); time.sleep(1)
assert dem("chu_kem_tep") == "saved" and gio("chu_kem_tep"); say("có chữ kèm tệp hỏng: báo rõ chỉ lưu phần chữ, nhắc vẫn đúng")
khong_dung(); print("LUU LOI: TAT CA DAT")
