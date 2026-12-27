#!/usr/bin/env python3
"""Tạo các tệp mẫu giả mà bài thử cần: ảnh có serial, PDF bốn trang, một phút ghi âm. Mọi quy trình dùng chung chỗ này để không bài nào thiếu tệp."""
import math, struct, wave
from PIL import Image, ImageDraw, ImageFont as F
def t(s): i = Image.new('RGB', (1000, 500), 'white'); ImageDraw.Draw(i).text((60, 150), s, fill='black', font=F.load_default(80)); return i
i = t('Serial ABX 778899'); i.save('/tmp/chu.png'); i.save('/tmp/ho_so.pdf')
a = [t(s) for s in ('Trang mot 110011', 'Trang hai 220022', 'Trang ba 330033', 'Trang bon 440044')]; a[0].save('/tmp/bon_trang.pdf', save_all=True, append_images=a[1:])
w = wave.open('/tmp/ghi_am.wav', 'wb'); w.setparams((1, 2, 16000, 0, 'NONE', '')); w.writeframes(b''.join(struct.pack('<h', int(9000 * math.sin(n / 8))) for n in range(960000))); w.close()
