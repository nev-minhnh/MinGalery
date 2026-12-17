# MinGalery

Ứng dụng thư viện ảnh Android cá nhân: giao diện phong cách One UI, bộ chỉnh ảnh gom từ HyperOS và ColorOS, AI nhẹ chạy offline trên máy.

Đặc tả đầy đủ: https://claude.ai/artifact/RgRYu98o843K5szKVzB5VV

## v0.1.0 — bản chạy thử giai đoạn 1

Đã có:
- Xin quyền ảnh/video, hỗ trợ chế độ "chỉ một phần ảnh" của Android 14+
- Tab Ảnh: lưới nhóm theo ngày (theo tháng khi ≥ 9 ảnh/hàng), chụm/giãn hai ngón để đổi 1·3·4·6·9·12 ảnh/hàng
- Header lớn tự thu gọn kiểu One UI, thanh tab dưới (Ảnh · Album · Menu)
- Trình xem: vuốt chuyển ảnh, zoom chụm và chạm đúp, phát video (Media3), bảng thông tin + EXIF
- Album theo thư mục, Yêu thích, Video
- Chọn nhiều (nhấn giữ): chia sẻ, yêu thích, chuyển vào thùng rác
- Thùng rác hệ thống: khôi phục, xóa vĩnh viễn, đếm ngày còn lại
- Mở ảnh/video từ app khác (ACTION_VIEW)

Chưa có (theo đặc tả): chỉ mục Room, kéo để chọn liền, subsampling cho ảnh 200 MP, album tự tạo, album bảo mật, tìm kiếm, cài đặt, giao diện tiếng Anh.

## Build

CI (`.github/workflows/build.yml`) build APK mỗi lần push lên `main` (tải ở tab Actions) và tạo Release khi push tag `v*`.

Khóa ký trong `keystore/test.keystore` là khóa thử nghiệm, cố ý commit để mọi bản CI cài đè được lên nhau. Trước v1.0 sẽ chuyển sang khóa riêng lưu trong GitHub Secrets.
