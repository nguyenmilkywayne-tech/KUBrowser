# UA Browser (Android)

Trình duyệt Android đổi User Agent chuyên sâu, kết nối proxy, nhiều tab.

## Chức năng
- **Giao diện gọn kiểu Chrome:** thanh địa chỉ + số tab + menu ⋮ (Tab mới, Tải lại, Lịch sử, User Agent, Proxy, Lưu dữ liệu, Xóa sạch).
- **User Agent:** 8 hồ sơ thiết bị + UA tùy chỉnh, áp dụng cho mọi tab. Đồng bộ `navigator.platform`, `vendor`, `maxTouchPoints`, kích thước màn hình, `devicePixelRatio`.
- **Proxy HTTP/HTTPS:** tắt / nhập tay (có ô tài khoản + mật khẩu cho proxy riêng tư) / chỉnh sửa proxy đang dùng / tự lấy proxy miễn phí.
- **Tự lấy proxy:** nguồn chính là free-proxy-list.net (ưu tiên dòng Https = Yes), thêm vài nguồn phụ. Mọi proxy đều được thử kết nối tới một trang HTTPS thật, proxy không hỗ trợ HTTPS bị loại, kết quả xếp theo ping thấp nhất.
- **Danh sách proxy đã lưu:** tự loại trùng theo `ip:port`; dùng, sửa, xóa từng cái, xóa tất cả.
- **Tự đổi proxy khi chết** (bật/tắt): thử proxy đã lưu, không có thì lấy mới. Tối đa 3 lần mỗi lượt truy cập.
- **Nhiều tab:** tab mới, chuyển tab, đóng tab.
- **Tải ảnh/tệp lên web:** xin quyền truy cập ảnh khi trang mở ô chọn tệp, rồi mở trình chọn của hệ thống.
- **Lưu dữ liệu BẬT/TẮT:** TẮT = không ghi lịch sử, không dùng cache, xóa cookie và dữ liệu web khi thoát app.
- **Xóa sạch dữ liệu:** xóa cookie, cache, bộ nhớ web, lịch sử, dữ liệu biểu mẫu, đóng tab hiện tại và mở tab mới. Proxy đã lưu được giữ lại.

- **Nhập proxy từ clipboard:** mở free-proxy-list.net từ menu Proxy, lọc HTTPS = Yes, bấm Copy, app tự nhận danh sách, kiểm tra và lưu proxy dùng được (tự loại trùng).
- **Kiểm tra proxy nghiêm hơn:** phải qua cả 3 trang HTTPS (Google, gstatic, Cloudflare) với ping trung bình dưới 3 giây.
- **Nhật ký lỗi** (menu ⋮): ghi lỗi mạng, lỗi HTTP, lỗi JS và thao tác chọn tệp để chẩn đoán khi trang web không chạy đúng.
- Tắt header `X-Requested-With` và bật cookie bên thứ ba để hành xử giống Chrome hơn.

- **Lớp phủ màn hình** (menu ⋮): thêm, kéo, chỉnh cỡ, xóa, ẩn/hiện, lưu và mở lại theo tên.

## Build
**Android Studio:** mở thư mục dự án (Hedgehog trở lên) > Sync > Run, hoặc Build > Build APK.

**GitHub Actions:** mỗi lần push lên `main`, workflow `Build APK` tự build file APK debug.
Vào tab **Actions** > chọn lần chạy mới nhất > tải `UABrowser-debug-apk` ở mục Artifacts.
Muốn tạo Release có sẵn APK: `git tag v1.0 && git push origin v1.0`.

## Đưa lên GitHub
```
git init
git add .
git commit -m "UA Browser"
git branch -M main
git remote add origin https://github.com/<tên-bạn>/<tên-repo>.git
git push -u origin main
```

## Lưu ý
- Proxy miễn phí không an toàn: đừng đăng nhập hay nhập thông tin nhạy cảm khi đang dùng.
- Tài khoản/mật khẩu proxy được lưu dạng văn bản trong bộ nhớ riêng của app (các app khác không đọc được).
- Chưa hỗ trợ chụp ảnh trực tiếp từ camera trong ô tải tệp, và chưa hỗ trợ proxy SOCKS.
