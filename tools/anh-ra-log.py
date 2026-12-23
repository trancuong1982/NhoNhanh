"""In vài tấm ghép ảnh chụp ra nhật ký để soát giao diện trên nhánh thử. Dữ liệu trong ảnh là dữ liệu giả."""
import base64, glob, io, os, subprocess, sys
subprocess.run([sys.executable, "-m", "pip", "install", "-q", "--break-system-packages", "pillow"])
from PIL import Image
f = sorted(glob.glob(sys.argv[1] + "/[34][0-9]-*.png"))
for i in range(0, len(f), 5):
    l = [Image.open(x).convert("RGB") for x in f[i:i+5]]; l = [x.resize((430, x.height * 430 // x.width)) for x in l]
    s = Image.new("RGB", (440 * len(l), max(x.height for x in l)), "#888")
    for k, x in enumerate(l): s.paste(x, (440 * k, 0))
    o = io.BytesIO(); s.save(o, "JPEG", quality=62); d = base64.b64encode(o.getvalue()).decode()
    print("ANH", i // 5, " ".join(os.path.basename(x) for x in f[i:i+5]))
    for k in range(0, len(d), 4000): print("B64", i // 5, d[k:k+4000])
