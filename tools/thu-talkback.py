#!/usr/bin/env python3
"""Bật TalkBack thật cùng cỡ chữ 200% rồi dùng app bằng đúng cử chỉ của TalkBack: chạm một lần để nghe, chạm hai lần để bấm.
  thu-talkback.py app.apk
Lệnh đọc màn hình (uiautomator) tạm ngắt TalkBack, nên lấy tọa độ trước, đợi TalkBack lên lại rồi mới chạm."""
import sys, time
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky"); adb("uninstall", P, ok=False); adb("install", sys.argv[1])
if len(sys.argv) > 2: print(sys.argv[2])
sv = [l.strip() for l in sh("cmd package query-services --components -a android.accessibilityservice.AccessibilityService").splitlines() if "talkback" in l.lower()]
print("KQ TalkBack:", sv, flush=True)
if not sv: print("KQ khong co TalkBack tren may ao nay"); sys.exit(3)
sh("settings put system font_scale 2.0"); sh(f"pm grant {sv[0].split('/')[0]} android.permission.POST_NOTIFICATIONS"); home()
sh(f"settings put secure enabled_accessibility_services {sv[0]}"); sh("settings put secure accessibility_enabled 1"); time.sleep(8)
def bat():
    for _ in range(20):
        d = sh("dumpsys accessibility")
        if "touchExplorationEnabled=true" in d.replace(" ", ""): return True
        time.sleep(1)
    return False
print("KQ dò bằng ngón tay đang bật:", bat(), flush=True); shot("tb-0")
for _ in range(3):   # màn hướng dẫn của TalkBack ở lần bật đầu
    if find("Nhớ Nhanh"): break
    sh("input keyevent 4"); time.sleep(2); home()
def bam(s, dung=True):
    c = wait(s, dung); assert bat(), "TalkBack không lên lại"; time.sleep(2)
    truoc = texts_nhanh(); sh(f"input tap {c[0]} {c[1]}"); time.sleep(1.5); shot("tb-" + str(bam.n)); bam.n += 1
    sh(f"input tap {c[0]} {c[1]}; input tap {c[0]} {c[1]}"); time.sleep(2.5)
bam.n = 1
def texts_nhanh(): return sh("dumpsys activity top | grep -c View")
# Một chạm chỉ đọc, không mở: chứng tỏ TalkBack thật đang chạy.
c = wait("Thư viện"); assert bat(); time.sleep(3); sh(f"input tap {c[0]} {c[1]}"); time.sleep(2); shot("tb-mot-cham"); assert find("Bạn muốn tìm lại điều gì?"), "một chạm đã chuyển màn, TalkBack không chạy"; say("một chạm chỉ đọc, chưa mở")
for m, dau in (("Thư viện", "Mọi loại ▾"), ("Tìm kiếm", "Bộ lọc"), ("Nhắc lại", "Nhắc lại"), ("Tổng quan", "Bạn muốn tìm lại điều gì?")): bam(m); wait(dau); say(f"TalkBack, chữ 200%: mở được {m}")
bam("Ghi chú"); wait("Nội dung, mô tả", False); o = field(0); assert bat(); time.sleep(3); sh(f"input tap {o[0]} {o[1]}"); time.sleep(1); sh(f"input tap {o[0]} {o[1]}; input tap {o[0]} {o[1]}"); time.sleep(2); sh("input text ghi_bang_talkback"); time.sleep(1)
bam("Lưu"); wait("Đã lưu"); wait("ghi_bang_talkback"); say("TalkBack, chữ 200%: soạn và lưu được một ghi nhớ")
sh("settings put secure enabled_accessibility_services ''"); sh("settings put secure accessibility_enabled 0"); sh("settings put system font_scale 1.0"); khong_dung(); adb("uninstall", P); print("TALKBACK: TAT CA DAT")
