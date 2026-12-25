#!/usr/bin/env python3
"""Bật TalkBack thật cùng cỡ chữ 200% rồi dùng app bằng đúng cử chỉ của TalkBack: chạm một lần để nghe, chạm hai lần để bấm.
  thu-talkback.py app.apk
Lệnh đọc màn hình (uiautomator) tạm ngắt TalkBack, nên lấy tọa độ trước, đợi TalkBack lên lại rồi mới chạm."""
import sys, time
import re, struct, subprocess
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky"); adb("uninstall", P, ok=False); adb("install", sys.argv[1])
if len(sys.argv) > 2: print(sys.argv[2])
sv = [l.strip() for l in sh("cmd package query-services --components -a android.accessibilityservice.AccessibilityService").splitlines() if "talkback" in l.lower()]
print("KQ TalkBack:", sv, flush=True)
if not sv: print("KQ khong co TalkBack tren may ao nay"); sys.exit(3)
sh("settings put system font_scale 2.0"); sh(f"pm grant {sv[0].split('/')[0]} android.permission.POST_NOTIFICATIONS"); home()
sh(f"settings put secure enabled_accessibility_services {sv[0]}"); sh("settings put secure accessibility_enabled 1"); time.sleep(8)
# "input tap" chèn sự kiện sau bộ lọc cử chỉ nên TalkBack không thấy. Ở đây phát thẳng từ tấm cảm ứng của máy ảo.
def cam_ung():
    # Máy ảo có nhiều tấm cảm ứng; tấm số 1 gắn với màn hình chính.
    best = None
    for k in sh("su 0 getevent -lp").split("add device")[1:]:
        ten = re.search(r'name:\s+"([^"]*)"', k); x = re.search(r"ABS_MT_POSITION_X.*?max (\d+)", k); y = re.search(r"ABS_MT_POSITION_Y.*?max (\d+)", k)
        if x and y:
            r = (0 if ten and re.search(r"multi_touch_1$", ten[1]) else 1, k.split(":")[1].split()[0], int(x[1]), int(y[1]), ten and ten[1]); best = min(best or r, r)
    print("KQ chọn tấm:", best, flush=True); return best[1:4]
DEV, MX, MY = cam_ung(); W, H = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]); print("KQ tấm cảm ứng:", DEV, MX, MY, W, H, flush=True)
so = [100]
def cham(c, lan=1):
    """Gói sẵn sự kiện thành tệp rồi đổ một lần, vì gọi sendevent từng cái chậm hơn ngưỡng chạm đôi."""
    x, y = c[0] * MX // W, c[1] * MY // H; goi = lambda l: b"".join(struct.pack("<qqHHi", 0, 0, *e) for e in l); lenh = []
    for k in range(lan):
        so[0] += 1
        for ten, l in ((f"x{k}", [(3, 47, 0), (3, 57, so[0]), (3, 53, x), (3, 54, y), (3, 58, 1024), (1, 330, 1), (0, 0, 0)]), (f"n{k}", [(3, 47, 0), (3, 58, 0), (3, 57, -1), (1, 330, 0), (0, 0, 0)])):
            open("/tmp/" + ten, "wb").write(goi(l)); adb("push", "/tmp/" + ten, "/data/local/tmp/" + ten); lenh.append(f"cat /data/local/tmp/{ten} > {DEV}; sleep {0.01 if ten[0] == 'x' else 0.07}")
    sh("su 0 sh -c '" + "; ".join(lenh) + "'")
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
def bam(s, dau, dung=True):
    """Chạm một lần để lấy tiêu điểm, chạm hai lần để bấm. Nhịp chạm đôi giả lập có lúc lệch ngưỡng: chạm lại như người dùng và in ra số lần."""
    c = wait(s, dung)
    for lan in range(1, 7):
        assert bat(), "TalkBack không lên lại"; time.sleep(3); cham(c); time.sleep(1.5); shot("tb-" + str(bam.n)); bam.n += 1
        cham(c, 2); time.sleep(3)
        if find(dau, False): print(f"  bấm {s}: lần chạm đôi thứ {lan}", flush=True); return
    raise SystemExit(f"LOI: chạm đôi 6 lần không mở được {s}: {texts()}")
bam.n = 1
# Một chạm chỉ đọc, không mở: chứng tỏ TalkBack thật đang chạy.
c = wait("Thư viện"); assert bat(); time.sleep(3); cham(c); time.sleep(2); shot("tb-mot-cham"); assert find("Bạn muốn tìm lại điều gì?"), f"một chạm đã chuyển màn: {texts()}"; say("một chạm chỉ đọc, chưa mở")
for m, dau in (("Thư viện", "Mọi loại ▾"), ("Tìm kiếm", "Bộ lọc"), ("Nhắc lại", "Chưa có lời nhắc"), ("Tổng quan", "Bạn muốn tìm lại điều gì?")): bam(m, dau); say(f"TalkBack, chữ 200%: mở được {m}")
bam("Ghi chú", "Nội dung, mô tả"); sh("input text ghi_bang_talkback"); time.sleep(1); wait("ghi_bang_talkback")
bam("Lưu", "Đã lưu"); bam("Thư viện", "ghi_bang_talkback"); say("TalkBack, chữ 200%: soạn và lưu được một ghi nhớ")
sh("settings put secure enabled_accessibility_services ''"); sh("settings put secure accessibility_enabled 0"); sh("settings put system font_scale 1.0"); khong_dung(); adb("uninstall", P); print("TALKBACK: TAT CA DAT")
