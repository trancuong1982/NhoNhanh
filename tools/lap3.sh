adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; adb shell mkdir -p /sdcard/nnshot
for c in TienIchTest CapNhatTest GiaoDienTest ManHinhTest CaBienTest Chang2Test#mangChiDeHoiBanMoi; do adb shell am instrument -w -e class vn.tomtom.nhonhanh.$c vn.tomtom.nhonhanh.thu.test/androidx.test.runner.AndroidJUnitRunner > k.txt; echo "TH $c $(grep -E '^OK|^Tests run' k.txt)"; grep -E -A2 "^[0-9]+\) " k.txt | cut -c1-400 | sed "s/^/TH    /"; done
adb logcat -d -s NNDO | grep MANG | sed 's/^/TH /'
python3 tools/thu-cap-nhat.py cu.apk 0.4.0 2>&1 | sed 's/^/TH /'; adb shell 'cp /sdcard/nnky/cn-* /sdcard/nnshot/'; python3 tools/thu-cap-nhat.py moi.apk 2>&1 | sed 's/^/TH /'
adb pull /sdcard/nnshot >/dev/null; pip install -q --break-system-packages pillow; python3 - <<'Y'
import glob,base64,io
from PIL import Image
f=sorted(glob.glob('nnshot/*.png')); print('TH',len(f))
for k in range(0,len(f),8):
    o=Image.new('RGB',(4*376,2*830),'#777')
    for i,x in enumerate(f[k:k+8]):
        im=Image.open(x).convert('RGB'); s=min(368/im.width,820/im.height); im=im.resize((int(im.width*s),int(im.height*s))); o.paste(im,((i%4)*376+4,(i//4)*830+4))
    b=io.BytesIO(); o.save(b,'JPEG',quality=72); d=base64.b64encode(b.getvalue()).decode(); print('TH tam',k//8,[x[7:-4] for x in f[k:k+8]])
    for j in range(0,len(d),4000): print('B64',k//8,d[j:j+4000])
Y
