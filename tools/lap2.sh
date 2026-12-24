gradle installDebug installDebugAndroidTest --no-daemon -q
for k in 1 2 3 4 5; do adb shell am instrument -w -e class vn.tomtom.nhonhanh.CaBienTest#batTatGiuaLucDocChuThiMoLaiDocTiep vn.tomtom.nhonhanh.thu.test/androidx.test.runner.AndroidJUnitRunner > k.txt; grep -q "^OK (1" k.txt && echo "TH $k DAT" || { echo "TH $k HONG"; grep -E "Error|Exception" k.txt | head -3 | sed "s/^/TH    /"; }; done
