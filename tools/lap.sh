#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner; T=vn.tomtom.nhonhanh.CaBienTest
adb shell settings put global hide_error_dialogs 1
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
for m in nutLuuChayTheoBanPhimVanNhanCuBam bayNgayTinhTheoNgayCuaMay chamKetQuaCuLucDangTimTuMoi luuXongKhongDongNhamManMoi; do
  timeout 120 adb shell am instrument -w -e class $T#$m $RUN > k.txt; if grep -q "OK (1 test)" k.txt; then echo "TH $m: dat"; else echo "TH $m: HONG"; grep -E "AssertionError|IllegalState|crashed|expected" k.txt | head -4 | cut -c1-420 | sed 's/^/TH    /'; fi
done
adb logcat -d -s NNDO | grep -E "LUONG CHINH|GHI MOI" | sed 's/.*NNDO/TH NNDO/'
adb logcat -d -b crash | grep -E "FATAL|IllegalState|^.*Exception" | head | cut -c1-240 | sed 's/^/TH crash /'
exit 0
