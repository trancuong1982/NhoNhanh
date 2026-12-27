"""Bấm màn hình thật qua adb, dùng chung cho các bài thử APK đã ký."""
import os, subprocess, sys, time, re, html
P = os.environ.get("NN_MA_APP", "vn.tomtom.nhonhanh.thu")
_moi = True   # vừa cài: lần mở đầu có thể hiện hướng dẫn
def adb(*x, ok=True):
    global _moi
    if x[0] in ("install", "uninstall") or "pm clear" in " ".join(x): _moi = True
    r = subprocess.run(["adb", *x], capture_output=True, text=True, timeout=180)
    if ok and r.returncode: raise SystemExit(f"LOI adb {x}: {r.stdout}{r.stderr}")
    return r.stdout + r.stderr
def sh(c, ok=False): return adb("shell", c, ok=ok)
def nodes():
    for _ in range(5):
        sh("uiautomator dump /sdcard/ui.xml"); x = adb("exec-out", "cat", "/sdcard/ui.xml", ok=False)
        if "<hierarchy" in x: break
        time.sleep(1)
    out = []
    for m in re.finditer(r'<node [^>]*>', x):
        g = lambda k: html.unescape((re.search(rf'\b{k}="([^"]*)"', m[0]) or [0, ""])[1])
        b = list(map(int, re.findall(r"\d+", g("bounds"))))
        if len(b) == 4: out.append((g("text"), g("content-desc"), g("class"), ((b[0]+b[2])//2, (b[1]+b[3])//2), g("checked")))
    return out
_nodes = nodes
def nodes():
    """Máy ảo CI hay treo trình khởi chạy: bấm Chờ rồi đọc lại. Nếu chính Nhớ Nhanh bị treo hoặc dừng thì là lỗi, không bỏ qua."""
    for _ in range(8):
        l = _nodes(); b = [t for t, *_ in l if "isn't responding" in t or "keeps stopping" in t or "has stopped" in t]
        if not b: return l
        if any("Nhớ Nhanh" in t for t in b): shot("loi"); raise SystemExit(f"LOI: app bị treo hoặc dừng: {b}")
        print("MAY AO:", b[0], flush=True); c = [c for t, d, k, c, _ in l if t in ("Wait", "Close app")]
        if c: sh(f"input tap {c[-1][0]} {c[-1][1]}")
        time.sleep(3)
    return l
def texts(): return [t or d for t, d, *_ in nodes() if t or d]
def find(s, exact=True, n=0):
    l = [c for t, d, k, c, _ in nodes() if (s in (t, d) if exact else s in t or s in d)]
    return l[n] if len(l) > n else None
def shot(n): sh(f"mkdir -p /sdcard/nnky; touch /sdcard/nnky/.nomedia; screencap -p /sdcard/nnky/{n}.png")
def wait(s, exact=True, sec=40):
    t = time.time()
    while time.time() - t < sec:
        c = find(s, exact)
        if c: return c
        time.sleep(.7)
    shot("loi"); print(sh("logcat -d -v brief -s NhoNhanh:* AndroidRuntime:E | tail -60")); print("HE THONG:", "\n".join([l for l in sh("logcat -d -b events -v time").splitlines() if P in l][-40:])); raise SystemExit(f"LOI: chờ '{s}' không thấy. Đang có: {texts()}")
def tap(s, exact=True, sec=40): c = wait(s, exact, sec); sh(f"input tap {c[0]} {c[1]}"); time.sleep(.8)
def scroll_to(s, exact=True):
    for _ in range(10):
        c = find(s, exact)
        if c: return c
        sh("input swipe 500 1500 500 700 300"); time.sleep(.6)
    raise SystemExit(f"LOI: cuộn không thấy '{s}': {texts()}")
def field(i): return [c for t, d, k, c, _ in nodes() if k.endswith("EditText")][i]
def typ(i, s): c = field(i); sh(f"input tap {c[0]} {c[1]}"); time.sleep(.5); sh(f"input text {s}"); time.sleep(.5)
def home():
    """Mở app từ đầu. Bản 0.6 cài mới thì hướng dẫn hiện đúng một lần: bấm Bỏ qua như người dùng."""
    global _moi
    sh(f"am force-stop {P}"); sh(f"monkey -p {P} -c android.intent.category.LAUNCHER 1"); time.sleep(3)
    if _moi:
        _moi = False
        if find("Lưu trong vài giây", False): shot("huong-dan"); tap("Bỏ qua"); print("KQ hướng dẫn lần đầu: hiện và bỏ qua được", flush=True)
def thay_so(s):
    """Tìm một ghi nhớ trong Thư viện. Tổng quan chỉ hiện vài ghi nhớ mới nhất nên không dùng để kiểm đủ thiếu."""
    tap("Thư viện"); wait("Hồ sơ"); return scroll_to(s) if not find(s) else True
def soan():
    """Mở màn soạn ở mọi bản: từ 0.6 không còn nút nổi Ghi nhớ trên Tổng quan."""
    wait("Bạn muốn tìm lại điều gì?"); tap("Ghi nhớ" if find("Ghi nhớ") else "Ghi chú"); wait("Nội dung, mô tả", False); time.sleep(1.5)
def say(s): print("DAT:", s, flush=True)
def note(s): sh(f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{s}' -n {P}/vn.tomtom.nhonhanh.ShareActivity"); tap("Lưu"); time.sleep(2)

def tai_xuong(ten):
    """Tìm tệp trong trình chọn tệp của Android. Chỉ khớp tên tệp, không khớp nút xem trước ("Preview the file ...")."""
    tep = lambda: next((c for t, d, k, c, _ in nodes() if ten in t and "Preview" not in t), None)
    time.sleep(3)
    if not tep():
        c = find("Show roots")
        if c: sh(f"input tap {c[0]} {c[1]}"); time.sleep(1.5); l = [c for t, d, k, c, _ in nodes() if t == "Downloads"]; sh(f"input tap {l[-1][0]} {l[-1][1]}")
    for _ in range(20):
        c = tep()
        if c: sh(f"input tap {c[0]} {c[1]}"); time.sleep(1); return
        time.sleep(1)
    shot("loi"); raise SystemExit(f"LOI: trình chọn tệp không có {ten}: {texts()}")
def them_tep():
    """Mở thực đơn Thêm tệp. Máy ảo vừa mở app có lúc nuốt cú chạm đầu: chạm lại và in ra để biết."""
    if not find("Thêm tệp"):   # từ 0.4.0-rc2 nút này nằm trong màn soạn, mở bằng nút Ghi nhớ
        soan(); tap("Thêm tệp"); return
    for i in range(3):
        tap("Thêm tệp"); time.sleep(1.5)
        if find("PDF, âm thanh, tệp khác"): tap("PDF, âm thanh, tệp khác"); return
        print("CHAM LAI: Thêm tệp", flush=True)
    wait("PDF, âm thanh, tệp khác", sec=1)
def cai_dat():
    """Mở Cài đặt ở mọi bản: thứ tự các mục khác nhau, nên chờ một mục bất kỳ nằm ở đầu trang của từng bản."""
    tap("Cài đặt"); t = time.time()
    while time.time() - t < 40:
        if any(find(x) for x in ("Sao lưu và khôi phục", "Nút ghi nhanh", "Các mục trên Tổng quan")): return
        time.sleep(.7)
    shot("loi"); raise SystemExit(f"LOI: không mở được Cài đặt: {texts()}")
def backup_screen(): home(); tap("Cài đặt"); scroll_to("Sao lưu và khôi phục"); tap("Sao lưu và khôi phục"); wait("Sao lưu có mật khẩu")
def pick(): tap("Khôi phục từ tệp"); tai_xuong("NhoNhanh-"); wait("Nhập mật khẩu của tệp")
def khong_dung():
    """Hộp báo lỗi của máy ảo đã ẩn, nên kiểm nhật ký hệ thống: Nhớ Nhanh không được dừng hay treo lần nào."""
    xau = [l for l in sh("logcat -d -b events,crash -v brief").splitlines() if P in l and ("am_crash" in l or "am_anr" in l or "Process: " in l)]
    if xau: raise SystemExit(f"LOI: app từng dừng hoặc treo: {xau[:5]}")
def chuan_bi():
    sh("settings put system screen_off_timeout 1800000"); sh("svc power stayon true"); sh("settings put global hide_error_dialogs 1"); sh("logcat -b all -c"); sh("logcat -G 8M"); time.sleep(20); nodes()
def cho_mang(sec=240):
    """Máy ảo có lúc chưa nối được mạng. Đo bằng công cụ của hệ thống, không qua app; quá một phút thì tắt bật Wi-Fi."""
    t = time.time(); lan = 0
    while time.time() - t < sec:
        if "1 received" in sh("ping -c 1 -W 3 api.github.com") or any("VALIDATED" in l and "NOT_VALIDATED" not in l for l in sh("dumpsys connectivity").splitlines() if "NetworkAgentInfo" in l):
            print(f"KQ máy ảo có mạng sau {time.time()-t:.0f} giây, đã bật lại Wi-Fi {lan} lần", flush=True); return
        if time.time() - t > 60 * (lan + 1): sh("svc wifi disable"); time.sleep(3); sh("svc wifi enable"); lan += 1
        time.sleep(5)
    raise SystemExit("LOI MOI TRUONG: máy ảo không có mạng, chưa thử được app")
# ---- Thông báo và đồng hồ của máy ----
def tb(s): return [l for l in sh("dumpsys notification --noredact").splitlines() if s in l and "android.t" in l]
def doi_tb(s, sec=600):
    t = time.time()
    while time.time() - t < sec:
        if tb(s): return
        time.sleep(5)
    raise SystemExit(f"LOI: không có thông báo {s}")
def toi(phut): sh("settings put global auto_time 0"); g = int(sh("date +%s")) + phut * 60; sh(f"su 0 date @{g}")
def keo():
    """Mở khay thông báo và mở rộng thông báo của Nhớ Nhanh để thấy các nút."""
    sh("cmd statusbar collapse"); time.sleep(1); sh("cmd statusbar expand-notifications"); time.sleep(2)
def nut(t):
    keo()
    for _ in range(6):
        c = find(t)
        if c: sh(f"input tap {c[0]} {c[1]}"); time.sleep(2); return
        l = [c for x, d, k, c, _ in nodes() if d == "Expand" or x == "Expand"]
        if l: sh(f"input tap {l[0][0]} {l[0][1]}")
        time.sleep(1.5)
    shot("loi"); raise SystemExit(f"LOI: thông báo không có nút {t}: {texts()}")
