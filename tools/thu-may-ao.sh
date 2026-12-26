#!/bin/bash
# Kiểm thử đầy đủ trên máy ảo CI. $1: thư mục bản 0.2.0 để thử cài đè và tắt tiến trình thật (có thể trống)
# Ẩn hộp báo treo của trình khởi chạy máy ảo vì nó che màn hình cần thử. Đổi lại, cuối bài kiểm nhật ký: Nhớ Nhanh không được treo.
adb shell settings put global hide_error_dialogs 1; adb shell logcat -G 8M
adb shell settings put global window_animation_scale 0; adb shell mkdir -p /sdcard/nnshot
gradle connectedDebugAndroidTest --no-daemon 2>&1 | tee lan1.txt; R=${PIPESTATUS[0]}
# Khung kiểm thử Compose đôi khi vẽ giao diện trên luồng nền (app thật luôn vẽ trên luồng chính), làm chính nó hỏng.
# Chỉ đúng hai vết lỗi đó mới được chạy lại MỘT lần, và phải ghi vào ghi chú bản nháp. Lỗi khác vẫn là lỗi.
# LapTest bên dưới thử cùng thao tác trên app thật, không qua khung này.
rm -f chay-lai.txt
if [ $R != 0 ] && grep -qE 'SlotTableKt\.dataAnchor|Calling: (arch_disk_io|nn-db)' lan1.txt && [ "$(grep -cE '\] .*FAILED' lan1.txt)" = 1 ]; then
  grep -E '\] .*FAILED' lan1.txt | sed 's/\x1b\[[0-9;]*m//g; s/\[emulator.*//' > chay-lai.txt; echo "CHAY LAI vi loi luong cua khung thu: $(cat chay-lai.txt)"
  gradle connectedDebugAndroidTest --no-daemon; R=$?
fi
adb logcat -d -s NNDO
if [ $R = 0 ]; then
  P=vn.tomtom.nhonhanh.thu; RUN=$P.test/vn.tomtom.nhonhanh.MayThu
  gradle installDebug installDebugAndroidTest --no-daemon -q; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
  adb shell am instrument -w -e lap 25 -e class vn.tomtom.nhonhanh.LapTest $RUN | tee that.txt | cut -c1-300 | head -20; grep -q "OK (1 test)" that.txt && echo "APP THAT 25 lan: DAT" || { echo "LapTest FAILED"; R=1; }
fi
adb pull /sdcard/nnshot || true
if [ -n "$1" ] && [ $R = 0 ]; then
  P=vn.tomtom.nhonhanh.thu; RUN=$P.test/vn.tomtom.nhonhanh.MayThu
  adb uninstall $P; adb uninstall $P.test
  adb install $1/app/build/outputs/apk/debug/app-debug.apk && adb install $1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb shell am instrument -w -e class vn.tomtom.nhonhanh.ManHinhTest#chiaSeNhieuAnhLuuMotBanGhi $P.test/androidx.test.runner.AndroidJUnitRunner | tee cu.txt; grep -q "OK (1 test)" cu.txt || R=1
  adb install -r app/build/outputs/apk/debug/app-debug.apk && adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || R=1
  adb shell am instrument -w -e caide 1 -e class vn.tomtom.nhonhanh.CaiDeTest $RUN | tee moi.txt; grep -q "OK (1 test)" moi.txt || { echo "CaiDe FAILED"; R=1; }
  # Giết tiến trình thật ở từng thao tác, cả lúc khôi phục lẫn lúc quay lại.
  T(){ adb shell am instrument -w -e class vn.tomtom.nhonhanh.TatThatTest#$2 -e buoc $1 -e o $O $RUN; }
  for O in gop ghi-leaving ra-data.db ra-files ghi-entering vao-data.db vao-files ghi-checking kiem ghi-so-truoc ghi-ket-qua ghi-done; do
    T 1 t1KhoiPhucB >/dev/null; T 0 t3LaA >/dev/null      # lần mở này bị giết ở $O
    T 2 t2LaBRoiQuayLai > b.txt; grep -q "crash" b.txt || { echo "TatThat FAILED o $O (B)"; cat b.txt; R=1; }
    T 0 t3LaA >/dev/null
    T 3 t3LaA > a.txt; grep -q "OK (1 test)" a.txt || { echo "TatThat FAILED o $O (A)"; cat a.txt; R=1; }
    echo "TAT THAT o $O: xong"
  done
fi
adb logcat -d -s NNDO
if adb logcat -d -b events | grep "am_anr" | grep -q "vn.tomtom.nhonhanh.thu,"; then echo "LOI: Nho Nhanh bi treo"; adb logcat -d -b events | grep am_anr | cut -c1-300; R=1; fi
echo "TRINH KHOI CHAY MAY AO TREO: $(adb logcat -d -b events | grep am_anr | grep -c -i launcher) lan"
exit $R
