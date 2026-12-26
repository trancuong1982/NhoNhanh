#!/usr/bin/env python3
"""Để màn Thư viện đang lọc Hôm nay qua nửa đêm thật của máy ảo, rồi đổi múi giờ, rồi quay lại app sang ngày khác.   thu-ngay.py app.apk"""
import calendar, sys, time
from may import *
chuan_bi(); sh("settings put global auto_time 0"); sh("settings put global auto_time_zone 0"); adb("uninstall", P, ok=False); adb("install", sys.argv[1])
def mui(z): print("KQ đổi múi giờ:", z, sh(f"su 0 cmd alarm set-timezone {z}").strip(), sh("date +%Z%z").strip(), flush=True); time.sleep(3)
def dat(s): print("KQ đặt giờ:", sh(f"su 0 date @{s}").strip(), flush=True)
mui("Asia/Ho_Chi_Minh"); y, m, d = map(int, sh("date +%Y,%m,%d").strip().split(",")); nua_dem = calendar.timegm((y, m, d, 0, 0, 0)) - 7 * 3600 + 86400   # 00:00 ngày mai, giờ Việt Nam
dat(nua_dem - 200); note("luu_truoc_nua_dem"); home(); tap("Thư viện"); wait("luu_truoc_nua_dem"); tap("Mọi lúc ▾"); tap("Hôm nay"); time.sleep(1.5); assert find("luu_truoc_nua_dem") and find("Hôm nay ▾"), texts(); shot("ng-truoc")
con = nua_dem - int(sh("date +%s")); assert con > 5, con; time.sleep(con + 65)   # không chạm gì; Android phát nhịp phút lúc 00:00
print("KQ giờ máy:", sh("date").strip(), flush=True); shot("ng-sau"); assert not find("luu_truoc_nua_dem"), texts(); say("màn để yên qua 00:00: Hôm nay tự bỏ ghi nhớ của ngày cũ")
tap("Hôm nay ▾"); tap("7 ngày"); time.sleep(1.5); assert find("luu_truoc_nua_dem"), texts(); tap("7 ngày ▾"); tap("Hôm nay"); time.sleep(1); assert not find("luu_truoc_nua_dem")
mui("Pacific/Honolulu"); time.sleep(2); assert find("luu_truoc_nua_dem"), texts(); say("đổi múi giờ lùi về ngày trước: danh sách tính lại ngay")
sh("input keyevent 3"); time.sleep(1.5); dat(int(sh("date +%s")) + 2 * 86400); sh(f"monkey -p {P} -c android.intent.category.LAUNCHER 1"); time.sleep(3); assert find("Hôm nay ▾"), texts(); assert not find("luu_truoc_nua_dem"), texts(); say("quay lại app sau hai ngày: bộ lọc đúng ngày mới")
khong_dung(); adb("uninstall", P); print("NGAY: TAT CA DAT")
