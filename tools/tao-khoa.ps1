# Tạo hai khóa ký cho Nhớ Nhanh ngay trên máy tính của anh, rồi mở từng giá trị để dán vào GitHub.
# Khóa không đi qua mạng hay chat. Chạy lại bao nhiêu lần cũng được: khóa đã có và mở được thì dùng lại.
$ErrorActionPreference = 'Stop'
$dir = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'NhoNhanh-Khoa'
$txt = Join-Path $dir 'MAT-KHAU-GIU-KIN.txt'
$ten = @(@('THU', 'Nho Nhanh Thu'), @('CHINH', 'Nho Nhanh'))
function MatKhau { $b = New-Object byte[] 24; $r = [Security.Cryptography.RandomNumberGenerator]::Create(); $r.GetBytes($b); $r.Dispose(); ([Convert]::ToBase64String($b) -replace '[^A-Za-z0-9]', 'x') }
function DocMatKhau($k) { [regex]::Match((Get-Content $txt -Raw), "NN_${k}_PASS = (\S+)").Groups[1].Value }
function KhoaDung {
    if (-not (Test-Path $txt)) { return $false }
    foreach ($k in $ten) {
        $f = Join-Path $dir "khoa-$($k[0].ToLower()).p12"
        if (-not (Test-Path $f)) { return $false }
        try { $c = New-Object Security.Cryptography.X509Certificates.X509Certificate2($f, (DocMatKhau $k[0])); if (-not $c.HasPrivateKey) { return $false } } catch { return $false }
    }
    return $true
}
if (KhoaDung) { Write-Host "Khóa đã có và mở được. Dùng lại khóa này, không tạo mới." -ForegroundColor Green }
else {
    if (Test-Path $dir) { $cu = "$dir-cu-$(Get-Date -Format yyyyMMdd-HHmmss)"; Rename-Item $dir $cu; Write-Host "Thư mục khóa cũ bị thiếu. Đã đổi tên thành $cu, không xóa gì." -ForegroundColor Yellow }
    New-Item -ItemType Directory $dir | Out-Null
    $note = @()
    foreach ($k in $ten) {
        $p = MatKhau
        $c = New-SelfSignedCertificate -Subject "CN=$($k[1]), O=Tom Tom" -KeyAlgorithm RSA -KeyLength 3072 -HashAlgorithm SHA256 -KeyExportPolicy Exportable -KeyUsage DigitalSignature -Type Custom -CertStoreLocation Cert:\CurrentUser\My -NotAfter (Get-Date).AddYears(40)
        Export-PfxCertificate -Cert $c -FilePath (Join-Path $dir "khoa-$($k[0].ToLower()).p12") -Password (ConvertTo-SecureString $p -AsPlainText -Force) | Out-Null
        $h = [Security.Cryptography.SHA256]::Create(); $fp = -join ($h.ComputeHash($c.RawData) | ForEach-Object { $_.ToString('x2') })
        Remove-Item "Cert:\CurrentUser\My\$($c.Thumbprint)" -DeleteKey
        $note += "NN_$($k[0])_PASS = $p`r`nVan tay SHA-256 (cong khai duoc) = $fp`r`n"
    }
    Set-Content $txt $note -Encoding UTF8
    if (-not (KhoaDung)) { throw 'Khóa vừa tạo không mở lại được' }
    Write-Host "Đã tạo xong hai khóa ở $dir" -ForegroundColor Green
}

# Mỗi giá trị nằm trong một tệp mang đúng tên cần đặt trên GitHub.
$dan = Join-Path $dir 'DAN-VAO-GITHUB'
New-Item -ItemType Directory $dan -Force | Out-Null
$viec = @()
foreach ($k in $ten) {
    $viec += , @("NN_$($k[0])_KEYSTORE_B64", [Convert]::ToBase64String([IO.File]::ReadAllBytes((Join-Path $dir "khoa-$($k[0].ToLower()).p12"))))
    $viec += , @("NN_$($k[0])_PASS", (DocMatKhau $k[0]))
}
Write-Host "`nMở trang: github.com/trancuong1982/NhoNhanh/settings/secrets/actions"
$i = 0
foreach ($v in $viec) {
    $i++; $f = Join-Path $dan "$($v[0]).txt"
    [IO.File]::WriteAllText($f, $v[1])
    Start-Process notepad.exe "`"$f`""
    Write-Host "`n[$i/4] $($v[0])  (dài $($v[1].Length) ký tự)" -ForegroundColor Green
    Write-Host "  Notepad vừa mở tệp $($v[0]).txt: bấm Ctrl+A rồi Ctrl+C."
    Write-Host "  Trên GitHub, ở dòng $($v[0]) bấm hình cây bút (chưa có thì New repository secret), Ctrl+V vào ô Value/Secret, rồi bấm nút lưu màu xanh."
    Read-Host '  GitHub đã báo lưu xong thì đóng Notepad và nhấn Enter ở đây'
}
if (-not $env:NN_GIU_TEP) { Remove-Item $dan -Recurse -Force; Write-Host "`nĐã xóa 4 tệp tạm dùng để dán." }
Write-Host "Hoàn tất. Khóa nằm ở $dir" -ForegroundColor Green
Write-Host 'Chép cả thư mục này ra một USB hoặc két mật khẩu. Mất khóa CHINH là không cập nhật được app nữa.' -ForegroundColor Yellow
Write-Host 'Đừng gửi thư mục này cho ai, kể cả qua chat.' -ForegroundColor Yellow
Read-Host 'Nhấn Enter để đóng'
