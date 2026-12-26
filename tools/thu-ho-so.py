#!/usr/bin/env python3
"""Sửa ghi nhớ cũ và đổi hồ sơ, trên APK thật. Bản cũ để lại một nháp sửa dở, cài đè bản mới, lưu nháp đó: không được rời hồ sơ.
  thu-ho-so.py cu.apk moi.apk"""
import sys, time
from may import *
chuan_bi(); sh("rm -f /sdcard/Download/NhoNhanh-*"); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); note("ghi_nho_a"); note("ghi_nho_b")
def mo(s): home(); tap("Thư viện"); wait("Hồ sơ"); scroll_to(s); tap(s); wait("Chia sẻ")
def tao(s, ten): mo(s); scroll_to("Thêm vào hồ sơ"); time.sleep(1); tap("Thêm vào hồ sơ"); tap("Tạo hồ sơ mới"); wait("Tên hồ sơ", False); typ(0, ten); tap("Lưu"); time.sleep(1.5); tap("Xong"); time.sleep(1); assert find(ten), texts()
def trong(ten, co, khong=()):
    home(); tap("Thư viện"); tap("Hồ sơ"); tap(ten); time.sleep(2); l = texts(); shot(f"hs-{ten}-{len(co)}"); assert all(x in l for x in co) and not any(x in l for x in khong), (ten, l)
tao("ghi_nho_a", "Xe"); tao("ghi_nho_b", "Bao_duong"); trong("Xe", ["ghi_nho_a"]); trong("Bao_duong", ["ghi_nho_b"])
mo("ghi_nho_a"); tap("Sửa"); wait("Sửa ghi nhớ"); time.sleep(1.5); typ(0, "_da_sua"); time.sleep(1); tap("Đóng"); tap("Lưu nháp"); time.sleep(1.5); say("bản cũ: ghi nhớ A nằm trong hồ sơ Xe, có một nháp sửa dở")
backup_screen(); tap("Sao lưu không mật khẩu"); wait("Sao lưu không mật khẩu?"); tap("Vẫn sao lưu"); time.sleep(3); tap("SAVE" if find("SAVE") else "Save", sec=10); wait("Đã sao lưu đủ", False, 90); tap("Đóng"); say("bản cũ: sao lưu lúc đang có nháp sửa dở")
adb("install", "-r", sys.argv[2]); trong("Xe", ["ghi_nho_a"]); home(); scroll_to("Có bản nháp chưa lưu"); time.sleep(1); tap("Có bản nháp chưa lưu"); wait("Sửa ghi nhớ"); wait("Lưu vào hồ sơ Xe"); shot("hs-nhap-cu"); tap("Lưu"); time.sleep(2)
home(); tap("Thư viện"); tap("Hồ sơ"); tap("Xe"); time.sleep(2); ten = next((t for t in texts() if "_da_sua" in t), None); assert ten, texts(); say("cài đè rồi lưu nháp cũ: chữ mới vào, ghi nhớ vẫn trong hồ sơ Xe")
def sua(*chon):
    """Mở Sửa, vào Thêm thông tin, Hồ sơ, chạm từng hồ sơ. Không đổi chữ nào."""
    mo(ten); tap("Sửa"); wait("Sửa ghi nhớ"); time.sleep(1); 
    if not find("Thu gọn thông tin"): scroll_to("Thêm thông tin"); tap("Thêm thông tin")
    time.sleep(1); c = next((t for t in texts() if t.startswith("Hồ sơ")), None) or (scroll_to("Hồ sơ", False) and next(t for t in texts() if t.startswith("Hồ sơ"))); tap(c); wait("Thêm vào hồ sơ")
    for x in chon: tap(x)
    time.sleep(1); shot("hs-chon"); tap("Xong"); time.sleep(1)
sua("Bao_duong"); tap("Lưu"); time.sleep(2); trong("Xe", [ten]); trong("Bao_duong", [ten, "ghi_nho_b"]); say("sửa chỉ hồ sơ, không đổi chữ: thêm được Bao_duong, vẫn còn Xe")
sua("Xe"); tap("Đóng"); wait("Giữ lại phần đang sửa?"); tap("Bỏ"); time.sleep(1.5); trong("Xe", [ten]); say("bỏ nháp: hồ sơ giữ nguyên")
sua("Xe"); tap("Đóng"); tap("Lưu nháp"); time.sleep(1); trong("Xe", [ten]); home(); scroll_to("Có bản nháp chưa lưu"); time.sleep(1); tap("Có bản nháp chưa lưu"); wait("Lưu vào hồ sơ Bao_duong"); tap("Lưu"); time.sleep(2); trong("Xe", [], [ten]); trong("Bao_duong", [ten]); say("giữ nháp, tắt app, mở lại rồi lưu: bớt đúng hồ sơ Xe")
# Khôi phục đúng tệp sao lưu của bản cũ vào bản mới, rồi lưu nháp sửa dở nằm trong đó.
backup_screen(); tap("Khôi phục từ tệp"); tai_xuong("NhoNhanh-"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); tap("Đóng"); trong("Xe", ["ghi_nho_a"])
home(); scroll_to("Có bản nháp chưa lưu"); time.sleep(1); tap("Có bản nháp chưa lưu"); wait("Lưu vào hồ sơ Xe"); tap("Lưu"); time.sleep(2); home(); tap("Thư viện"); tap("Hồ sơ"); tap("Xe"); time.sleep(2); assert any("_da_sua" in x for x in texts()), texts(); say("khôi phục bản sao lưu cũ có nháp sửa dở, lưu nháp: vẫn trong hồ sơ Xe")
khong_dung(); adb("uninstall", P); print("HO SO: TAT CA DAT")
