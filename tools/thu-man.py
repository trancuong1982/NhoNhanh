#!/usr/bin/env python3
"""Khổ màn hình và cỡ chữ thật của máy: 360 / 384 / 412 / 432dp, chữ 100 / 130 / 200%, sáng tối, bàn phím mở, xoay ngang.   thu-man.py app.apk
Mỗi lượt: gõ ghi chú, hai nút Lưu phải nằm trọn trên bàn phím; xoay ngang rồi xoay lại, chữ còn nguyên; bấm Lưu, thanh báo không đè thanh bốn mục."""
import html, re, sys, time
from may import *
chuan_bi(); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); sh("settings put system accelerometer_rotation 0")
def khung(*ds):
    """Khung [trái, trên, phải, dưới] của từng chữ, đọc trong cùng một lần chụp cây giao diện: thanh báo chỉ hiện 8 giây."""
    for _ in range(12):
        sh("uiautomator dump /sdcard/ui.xml"); x = adb("exec-out", "cat", "/sdcard/ui.xml", ok=False); d = {}
        for m in re.finditer(r'<node [^>]*>', x):
            t = html.unescape(re.search(r'\btext="([^"]*)"', m[0])[1]) or html.unescape(re.search(r'\bcontent-desc="([^"]*)"', m[0])[1])
            if t in ds: d.setdefault(t, list(map(int, re.findall(r"\d+", re.search(r'bounds="([^"]*)"', m[0])[1]))))
        if len(d) == len(ds): return [d[t] for t in ds]
        time.sleep(1)
    shot("loi"); raise SystemExit(f"LOI: không thấy đủ {ds}: {texts()}")
def ban_phim():
    """Mép trên của bàn phím trên màn hình: mép trên cửa sổ bàn phím cộng phần trong suốt phía trên các phím. Không mở thì None."""
    if "mInputShown=true" not in sh("dumpsys input_method"): return None
    x = sh("dumpsys window InputMethod"); t = re.search(r"\bframe=\[\d+,(\d+)\]", x); i = re.search(r"mGivenContentInsets=\[\d+,(\d+)\]", x); return int(t[1]) + int(i[1])
def xoay(n):
    sh(f"cmd window user-rotation lock {n}"); sh(f"settings put system user_rotation {n}"); time.sleep(3)
    w, h = map(int, re.search(r"cur=(\d+)x(\d+)", sh("dumpsys window displays")).groups()); assert (w > h) == (n == 1), f"máy ảo chưa xoay: {w}x{h}"
home(); n = 0
for d, w in ((480, 360), (450, 384), (420, 412), (400, 432)):
    for f in (1.0, 1.3, 2.0):
        n += 1; toi = n % 2 == 0; chu = f"thu_{w}_{int(f * 100)}"; sh(f"wm density {d}"); sh(f"settings put system font_scale {f}"); sh(f"cmd uimode night {'yes' if toi else 'no'}"); time.sleep(3)
        home(); soan(); typ(0, chu); time.sleep(1); k = ban_phim(); luu, nhac = khung("Lưu", "Lưu & nhắc")
        if f == 1.3: shot(f"mh-{w}-130-ban-phim")
        assert k, f"{chu}: bàn phím không mở"; assert luu[3] <= k + 2 and nhac[3] <= k + 2, f"{chu}: bàn phím ở {k} che nút {luu} {nhac}"; assert luu[0] >= nhac[2], (luu, nhac)
        sh("input keyevent 4"); time.sleep(1)
        if f != 1.0 or w in (360, 432):
            xoay(1); khung("Lưu"); assert any(chu in t for t in texts()) or find(chu, False), f"{chu}: xoay ngang mất chữ {texts()}"
            if f == 1.3: shot(f"mh-{w}-130-ngang")
            xoay(0)
        assert find(chu, False), f"{chu}: xoay lại mất chữ"; tap("Lưu"); b, t, g, _ = khung("Đã lưu", "Tổng quan", "Ghi tiếp", "Xem"); assert max(b[3], g[3]) <= t[1], f"{chu}: thanh báo {b} đè thanh bốn mục {t}"
        print(f"KQ {w}dp chữ {int(f * 100)}% {'tối' if toi else 'sáng'}: đạt", flush=True)
sh("wm density reset"); sh("settings put system font_scale 1.0"); sh("cmd uimode night no"); khong_dung(); say("12 tổ hợp khổ màn và cỡ chữ: nút Lưu không bị che, xoay máy không mất chữ, thanh báo không đè thanh dưới"); print("KHO MAN: TAT CA DAT")
