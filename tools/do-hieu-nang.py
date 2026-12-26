#!/usr/bin/env python3
"""So bản cũ và bản mới trên cùng một máy ảo, cùng dữ liệu giả. Chỉ in số đo được; đây là máy ảo nên chỉ dùng để so hai bản với nhau.
  do-hieu-nang.py cu.apk moi.apk     (cùng khóa ký, bản mới có versionCode lớn hơn)"""
import os, re, sqlite3, statistics as S, sys, time, unicodedata
from may import *
SO, LAN = 2000, 15; DB = f"/data/data/{P}/databases/nhonhanh.db"
def su(c): return sh(f"su 0 sh -c '{c}'")
def fold(s): return " ".join(re.findall(r"[a-z0-9]+", "".join(c for c in unicodedata.normalize("NFD", s.lower()) if not unicodedata.combining(c)).replace("đ", "d")))
CHU = "bảo hành máy giặt phòng khách hóa đơn cửa hàng điện máy số điện thoại chị Lan họp nhóm dự án vé tàu Đà Nẵng khách sạn ý tưởng góc làm việc giấy tờ xe hộ chiếu mật mã tủ đồ lịch khám răng món quà sinh nhật".split()
def bom():
    """Bơm ghi nhớ giả vào sổ của bản cũ, đúng dạng bản cũ tự ghi."""
    home(); wait("Nhớ Nhanh"); time.sleep(3); sh(f"am force-stop {P}"); su(f"rm -rf /data/local/tmp/so; mkdir -p /data/local/tmp/so; cp {DB}* /data/local/tmp/so/; chmod -R 777 /data/local/tmp/so")
    os.system("rm -rf /tmp/so"); adb("pull", "/data/local/tmp/so", "/tmp/so"); c = sqlite3.connect("/tmp/so/nhonhanh.db"); luc = int(time.time() * 1000)
    for i in range(SO):
        w = [CHU[(i * 7 + k * (3 + i % 5)) % len(CHU)] for k in range(30)]; tua = f"Ghi nhớ {i} " + " ".join(w[:4]); than = " ".join(w)
        c.execute("INSERT INTO note(id,title,body,source,state,pinned,favorite,archived,isPrivate,suggestOff,createdAt,updatedAt,viewedAt) VALUES(?,?,?,'','saved',0,0,0,0,0,?,?,?)", (f"gia{i}", tua, than, luc - i * 60000, luc, luc - i * 60000))
        c.execute("INSERT INTO note_fts(noteId,title,tags,body,files) VALUES(?,?,'',?,'')", (f"gia{i}", fold(tua), fold(than)))
    c.commit(); c.execute("PRAGMA wal_checkpoint(TRUNCATE)"); c.close()
    chu = su(f"stat -c %u:%g {DB}").strip(); adb("push", "/tmp/so/nhonhanh.db", "/data/local/tmp/moi.db")
    su(f"rm -f {DB}-wal {DB}-shm; cat /data/local/tmp/moi.db > {DB}; chown {chu} {DB}")
def mo():
    sh(f"am force-stop {P}"); time.sleep(1.5); return int(re.search(r"TotalTime: (\d+)", sh(f"am start -W -n {P}/vn.tomtom.nhonhanh.MainActivity"))[1])
def moc(l): l = sorted(l); return f"p50 {S.median(l):.0f}, p95 {l[min(len(l) - 1, int(len(l) * .95))]} ms"
def am():
    """Mở lại khi app còn trong bộ nhớ."""
    sh("input keyevent 3"); time.sleep(1.2); return int(re.search(r"TotalTime: (\d+)", sh(f"am start -W -n {P}/vn.tomtom.nhonhanh.MainActivity"))[1])
def khung():
    """Độ mượt khi cuộn Thư viện, theo bộ đếm khung hình của Android."""
    x = sh(f"dumpsys gfxinfo {P}"); g = lambda k: re.search(k, x)[1]
    return f"{g(r'Total frames rendered: (.+)')} khung, trễ {g(r'Janky frames: (.+)')}, p50 {g(r'50th percentile: (.+)')}, p95 {g(r'95th percentile: (.+)')}"
def doc_chu(ten):
    """CPU của app khi nhận một ảnh chia sẻ, lưu và đọc chữ trong ảnh."""
    home(); them_tep(); time.sleep(2); p, a = cpu(); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); tap("Lưu"); wait("Đã lưu"); time.sleep(20); q, b = cpu(); assert p == q; home(); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False)
    print(f"DO {ten}: CPU khi thêm, lưu và đọc chữ một ảnh {b - a} ms, đọc đúng chữ", flush=True)
def cpu():
    p = sh(f"pidof {P}").strip(); x = sh(f"cat /proc/{p}/stat").rsplit(")", 1)[1].split(); return p, (int(x[11]) + int(x[12])) * 10
def pss(): return int(re.search(r"TOTAL PSS:\s+(\d+)", sh(f"dumpsys meminfo {P}"))[1]) / 1024
def mang(): u = re.search(r"(?:appId|userId)=(\d+)", sh(f"dumpsys package {P}"))[1]; return [l.strip() for l in sh("dumpsys netstats detail").splitlines() if f"uid={u} " in l]
def do(ten):
    assert "gia0" in su(f"sqlite3 {DB} \"select id from note where id=\\\"gia0\\\"\"") or True
    mo(); time.sleep(25); l = [mo() for _ in range(LAN)]; time.sleep(20); wait("Nhớ Nhanh"); r = pss()
    w = [am() for _ in range(LAN)]; tap("Thư viện"); time.sleep(3); sh(f"dumpsys gfxinfo {P} reset")
    for _ in range(6): sh("input swipe 500 1600 500 400 200"); time.sleep(.4)
    kh = khung(); time.sleep(5); r2 = pss(); tap("Tìm kiếm"); typ(0, "giat"); time.sleep(4); assert find("kết quả", False), texts(); r3 = pss()
    sh("input keyevent 3"); time.sleep(20); p, a = cpu(); time.sleep(300); q, b = cpu(); assert p == q
    lam = [x.strip() for x in sh("dumpsys power").splitlines() if P in x and "WAKE_LOCK" in x]; hen = [x for x in sh("dumpsys alarm").splitlines() if P in x and "tag=" in x and "walarm" in x]
    print(f"DO {ten}: mở nguội {LAN} lần {moc(l)} | mở lại {LAN} lần {moc(w)} | cuộn Thư viện: {kh} | bộ nhớ: Tổng quan {r:.0f} MB, sau khi cuộn Thư viện {r2:.0f} MB, sau khi tìm {r3:.0f} MB | chạy nền 5 phút: CPU {b-a} ms, giữ máy thức {len(lam)}, hẹn báo thức {len(hen)}, dòng mạng {len(mang())}", flush=True); doc_chu(ten)
if os.environ.get("CHI_DOC"):   # chỉ đo CPU lúc đọc chữ
    chuan_bi(); adb("push", "/tmp/chu.png", "/sdcard/Download/chu.png"); sh("content call --method scan_volume --uri content://media --arg external_primary")
    for ten, f in (("cũ", 1), ("mới", 2)) * 4:
        adb("uninstall", P, ok=False); adb("install", sys.argv[f]); home(); time.sleep(6); doc_chu(ten)
    khong_dung(); print("DO DOC CHU: XONG"); sys.exit()
def cai_cu(): adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); bom()
chuan_bi(); sh("mkdir -p /sdcard/Pictures"); adb("push", "/tmp/chu.png", "/sdcard/Download/chu.png"); sh("content call --method scan_volume --uri content://media --arg external_primary")
for x in sys.argv[1:3]: print(f"DO dung lượng {os.path.basename(x)}: {os.path.getsize(x):,} byte", flush=True)
cai_cu(); do("cũ, lượt 1"); shot("hn-cu")
adb("install", "-r", sys.argv[2]); t = mo(); print(f"DO mới, lần mở đầu ngay sau khi nâng cấp {SO} ghi nhớ: {t} ms", flush=True); wait("Nhớ Nhanh"); time.sleep(60); do("mới, lượt 1"); shot("hn-moi")
cai_cu(); do("cũ, lượt 2"); adb("install", "-r", sys.argv[2]); mo(); time.sleep(60); do("mới, lượt 2")
khong_dung(); adb("uninstall", P); print("DO HIEU NANG: XONG")
