#!/usr/bin/env python3
"""Bật khóa app ở bản cũ rồi cài đè bản mới: phải còn khóa, không lộ nội dung, đúng PIN mới mở.   thu-khoa.py cu.apk moi.apk"""
import re, sys, time
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky"); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); note("noi_dung_can_giu_kin")
sh("locksettings set-pin 2580"); home(); tap("Cài đặt"); y = scroll_to("Khóa app"); w = int(re.search(r"(\d+)x", sh("wm size"))[1]); sh(f"input tap {w-90} {y[1]+60}"); time.sleep(2)
def pin(): sh("input text 2580"); sh("input keyevent 66"); time.sleep(2)
pin(); scroll_to("Khóa ngay"); say("bản cũ: đã bật khóa app")
adb("install", "-r", sys.argv[2]); time.sleep(3); home(); time.sleep(2); assert not find("noi_dung_can_giu_kin", False), "lộ nội dung"
for _ in range(4):
    if find("Nhớ Nhanh đang khóa"): break
    sh("input keyevent 4"); time.sleep(1.5)
wait("Nhớ Nhanh đang khóa"); assert not find("noi_dung_can_giu_kin", False); shot("khoa-1"); say("cài đè xong app vẫn khóa, không lộ nội dung")
for duong in ("nhonhanh://lam/pin?w=1", "nhonhanh://lam/find?w=1"):
    sh(f"am start -a android.intent.action.VIEW -d '{duong}' -n {P}/vn.tomtom.nhonhanh.MainActivity"); time.sleep(3); assert not find("noi_dung_can_giu_kin", False), duong
for _ in range(4):
    if find("Mở khóa"): break
    sh("input keyevent 4"); time.sleep(1.5)
say("mở bằng đường của widget: không vượt được khóa"); tap("Mở khóa"); time.sleep(1.5); pin(); home(); time.sleep(1.5)
if not find("noi_dung_can_giu_kin"): pin()
wait("noi_dung_can_giu_kin"); say("đúng PIN thì mở, ghi nhớ còn nguyên"); sh("locksettings clear --old 2580"); khong_dung(); print("KHOA: TAT CA DAT")
