# Nhớ Nhanh

Lưu trong vài giây, tìm lại bất cứ lúc nào. Tác giả: Tom Tom.

App Android ghi nhớ cá nhân, chạy hoàn toàn trong máy: không quảng cáo, không đăng nhập. App chỉ dùng Internet khi bạn bấm **Kiểm tra bản mới**: hỏi GitHub số phiên bản, không gửi nội dung nào của bạn.

## Bản 0.5.0-rc3

Bản ứng viên để nghiệm thu, chưa phải Stable. Thông tin đã xác nhận mà nguồn đổi hoặc mất thì phải kiểm lại trước khi dùng, kể cả ở Nên xem lại. Cấu trúc dữ liệu không đổi so với rc2.

## Bản 0.5.0-rc2

Bản ứng viên để nghiệm thu, chưa phải Stable. Sửa các lỗi báo ở rc1: đổi mẫu làm sai nghĩa của ô, tìm gần đúng bị chặn khi có bộ lọc, thông tin chưa xác nhận dùng được ngay, ảnh bìa không còn thuộc hồ sơ, ô của mẫu không nhớ nguồn.

## Bản 0.5.0-rc1

Bản ứng viên để nghiệm thu, chưa phải Stable.

- Nhận diện thông tin trong ghi nhớ kèm nguồn, tìm kiếm xếp hạng và gần đúng, ghi nhớ liên quan
- Hồ sơ, sáu mẫu ghi nhớ, nhắc lại có mục Nên xem lại
- Cài đặt sáu mục, năm widget theo giao diện mới; bảng chọn widget hiện đúng tên từng loại
- Bản ứng viên thấy được bản chính thức cùng số khi bấm Kiểm tra bản mới

## Bản 0.4.2

- Kiểm tra bản mới chặt hơn: chỉ nhận đúng thẻ và đúng tệp cài chính thức; trả lời lạ thì báo lỗi, không báo đang mới nhất
- Gồm toàn bộ thay đổi của 0.4.1 (bản nháp, không phát hành)

## Bản 0.4.1

- Giao diện mới: màu theo loại nội dung, bộ icon mới, ô Tìm kiếm nổi bật, Cài đặt chia theo mục
- Nhóm có trang riêng, mỗi nhóm một icon và màu
- Kiểm tra bản mới trong Cài đặt; có bản mới thì hiện nút Cập nhật ở Cài đặt và Tổng quan
- Phần gửi thống kê đi kèm thư viện đọc chữ đã bị gỡ; app chỉ kết nối được tới `api.github.com`

## Bản 0.4.0

Chức năng như bản 0.4.0-rc1 bên dưới, cộng các ca biên đã sửa:
- Lưu: mỗi lần bấm là một lần lưu riêng, giữ đúng nội dung lúc bấm; lưu xong không đóng nhầm màn khác
- Ghi âm: mỗi phiên có tệp và ID riêng; không ghi đè bản gốc chưa cất được
- Đổi sổ: chia sẻ trong lúc đổi bị từ chối rõ ràng, chia sẻ lúc đang kiểm tệp thì đợi; kết quả còn hiện tới khi bấm Đóng
- Bộ lọc 7, 30 ngày, 1 năm tính theo ngày và múi giờ của máy, gồm hôm nay
- Kết quả tìm kiếm gắn với đúng từ khóa và bộ lọc; bản sao của ghi nhớ thiếu tệp vẫn báo thiếu
- Đọc chữ: app bị tắt giữa lúc đọc ảnh hoặc PDF thì lần mở sau tự đọc tiếp
- Bốn nút mặc định: Chụp ảnh, Chọn ảnh, Ghi chú, Ghi âm. Thêm tệp nằm trong màn soạn

## Bản 0.4.0-rc1

- Lưu ghi chú, checklist, ảnh, link, PDF, âm thanh và tệp bất kỳ; nhận chia sẻ từ app khác. Tệp chép dở được ghi sổ, thiếu tệp nào báo rõ tệp đó
- Đọc chữ tiếng Việt trong ảnh và từng trang PDF ngay trên máy; tách bản gốc, chữ máy đọc, chữ đã sửa
- Ghi âm, nghe lại, nói để ghi chú (nếu máy có bộ nhận dạng tiếng Việt chạy trong máy)
- Nhắc xem lại, nhắc sau và đổi lịch là hai việc riêng
- Sao lưu một tệp có mật khẩu (Tink, AES-256-GCM), kiểm lại từng tệp sau khi ghi; bản thiếu tệp được ghi rõ là không hoàn chỉnh
- Khôi phục có xem trước và quay lại được. Việc đổi dữ liệu có nhật ký từng bước: app bị tắt giữa chừng thì lần mở sau làm tiếp hoặc trả lại sổ cũ
- Khóa app bằng khóa của máy; 5 widget, mặc định ẩn nội dung
- Tổng quan: bốn nút ghi nhanh tự chọn, việc cần xử lý, nhóm và tag hay dùng, đã xem gần đây
- Tìm kiếm: từ khóa gần đây (tắt hoặc xóa được), lọc theo loại, nhóm, tag, khoảng ngày, nguồn; Quay lại giữ nguyên từ khóa, bộ lọc, chỗ cuộn
- Dán từ bộ nhớ tạm, chỉ đọc đúng lúc bấm nút Dán
- Chọn nhiều ghi nhớ để đổi nhóm, thêm tag, ghim, lưu trữ, có Hoàn tác; tạo bản sao độc lập, tệp gốc dùng chung
- PDF và ghi âm nhớ chỗ đang xem, đang nghe
- Đã chọn sao lưu có mật khẩu thì không có đường nào tự ra tệp không mã hóa; mất mật khẩu giữa chừng thì hỏi lại
- Trong lúc thay sổ, mọi việc ghi đều dừng cho tới khi app mở lại

## Giới hạn

- Khóa app không đồng nghĩa dữ liệu được mã hóa: khóa chỉ che màn hình, widget và thông báo. Dữ liệu trong máy không được app mã hóa riêng; chỉ tệp sao lưu có mật khẩu là được mã hóa.
- Chưa tự chép lời từ file ghi âm.
- Bản sao lưu không gồm từ khóa tìm gần đây và chỗ đang xem, đang nghe.

Kết quả kiểm của từng bản, gồm cả lỗi chưa rõ nguyên nhân, ghi trong trang Releases.

## Bản build

Mỗi lần build đạt kiểm thử tạo một bản nháp riêng, kèm tệp JSON ghi commit và SHA-256 của đúng APK đó. Không ghi đè bản cũ. APK thử là bản thu gọn, đã ký, và chính APK đó được thử cài đè, sao lưu, gỡ, cài lại, khôi phục.

Bản chính (`vn.tomtom.nhonhanh`) và bản thử (`vn.tomtom.nhonhanh.thu`) là hai app riêng, cài song song. Chuyển dữ liệu từ bản thử sang bản chính bằng sao lưu và khôi phục. versionCode của bản chính nằm ở `tools/ma-ban-chinh.txt`, mỗi lần phát hành phải tăng.

Khóa ký không nằm trong kho này. Icon lấy từ Material Symbols của Google, giấy phép Apache 2.0. Chủ kho chạy `tools/tao-khoa.ps1` trên máy tính của mình rồi tự thêm bốn giá trị vào GitHub Secrets. Vân tay công khai của hai khóa nằm ở `tools/van-tay-thu.txt` và `tools/van-tay-chinh.txt`; bản build trên `main` ký sai khóa thử sẽ bị chặn.
