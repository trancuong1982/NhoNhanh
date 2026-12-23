# Tạo hai khóa ký cho Nhớ Nhanh ngay trên máy tính của anh. Khóa không đi qua mạng hay chat.
# Cách chạy: bấm chuột phải tệp này, chọn "Run with PowerShell".
$ErrorActionPreference = 'Stop'
$dir = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'NhoNhanh-Khoa'
if (Test-Path $dir) { Write-Host "Thư mục $dir đã có. Dừng lại để không ghi đè khóa cũ." -ForegroundColor Red; Read-Host 'Nhấn Enter để đóng'; exit 1 }
New-Item -ItemType Directory $dir | Out-Null
function MatKhau { $b = New-Object byte[] 24; $r = [Security.Cryptography.RandomNumberGenerator]::Create(); $r.GetBytes($b); $r.Dispose(); ([Convert]::ToBase64String($b) -replace '[^A-Za-z0-9]', 'x') }
$note = @()
foreach ($k in @(@('THU', 'Nho Nhanh Thu'), @('CHINH', 'Nho Nhanh'))) {
    $p = MatKhau
    $c = New-SelfSignedCertificate -Subject "CN=$($k[1]), O=Tom Tom" -KeyAlgorithm RSA -KeyLength 3072 -HashAlgorithm SHA256 -KeyExportPolicy Exportable -KeyUsage DigitalSignature -Type Custom -CertStoreLocation Cert:\CurrentUser\My -NotAfter (Get-Date).AddYears(40)
    $f = Join-Path $dir "khoa-$($k[0].ToLower()).p12"
    Export-PfxCertificate -Cert $c -FilePath $f -Password (ConvertTo-SecureString $p -AsPlainText -Force) | Out-Null
    $h = [Security.Cryptography.SHA256]::Create(); $fp = -join ($h.ComputeHash($c.RawData) | ForEach-Object { $_.ToString('x2') })
    Remove-Item "Cert:\CurrentUser\My\$($c.Thumbprint)" -DeleteKey
    $note += "NN_$($k[0])_PASS = $p`r`nVan tay SHA-256 (cong khai duoc) = $fp`r`n"
    foreach ($s in @(@("NN_$($k[0])_KEYSTORE_B64", [Convert]::ToBase64String([IO.File]::ReadAllBytes($f))), @("NN_$($k[0])_PASS", $p))) {
        Set-Clipboard $s[1]
        Write-Host "`nĐã chép vào clipboard giá trị của: $($s[0])" -ForegroundColor Green
        Write-Host "Vào github.com/trancuong1982/NhoNhanh/settings/secrets/actions, bấm New repository secret,"
        Write-Host "Name: $($s[0])   Secret: Ctrl+V   rồi Add secret."
        Read-Host 'Xong thì nhấn Enter'
    }
}
Set-Clipboard ' '
Write-Host "`nNếu anh có bật lịch sử clipboard (Win+V), hãy mở Win+V và bấm Clear all." -ForegroundColor Yellow
Set-Content (Join-Path $dir 'MAT-KHAU-GIU-KIN.txt') $note -Encoding UTF8
Write-Host "`nHoàn tất. Khóa nằm ở $dir" -ForegroundColor Green
Write-Host 'Chép cả thư mục này ra một USB hoặc két mật khẩu. Mất khóa CHINH là không cập nhật được app nữa.' -ForegroundColor Yellow
Write-Host 'Đừng gửi thư mục này cho ai, kể cả qua chat.' -ForegroundColor Yellow
Read-Host 'Nhấn Enter để đóng'
