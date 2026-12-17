# MinGalery

Ứng dụng thư viện ảnh Android cá nhân: giao diện phong cách One UI, bộ chỉnh ảnh gom từ HyperOS và ColorOS, AI nhẹ chạy offline trên máy.

Đặc tả đầy đủ: https://claude.ai/artifact/RgRYu98o843K5szKVzB5VV

## v1.0.0

**Thư viện (giai đoạn 1):** lưới ảnh nhóm theo ngày/tháng, chụm ngón đổi 1–12 ảnh/hàng, header One UI, trình xem zoom/vuốt, phát video, EXIF, album theo thư mục, Yêu thích, Video, chọn nhiều để chia sẻ/yêu thích/xóa, thùng rác hệ thống, mở ảnh từ app khác.

**Chỉnh ảnh (giai đoạn 2):** cắt/xoay/lật/làm thẳng với tỷ lệ có sẵn, 13 thanh chỉnh (phơi sáng, tương phản, vùng sáng/tối, bão hòa, sống động, nhiệt độ, sắc thái, độ nét, độ phai, tối viền, hạt phim), 16 bộ lọc có cường độ, vẽ (bút, bút dạ), chữ (màu, cỡ, nền), khảm/làm mờ, khung (viền, nền mờ, dải thông số máy). Hoàn tác/làm lại, giữ để so sánh, lưu thành bản sao và mở lại để sửa tiếp.

**AI trên máy (giai đoạn 3):** xóa vật thể (MI-GAN), nâng nét 4K (Real-ESRGAN x4v3), Portrait Glow (độ sâu Depth Anything V2 + mặt nạ người ML Kit), xóa phông sau khi chụp, làm mịn da, tự động chỉnh. Không cần mạng.

**Thông minh (giai đoạn 4):** phân tích thư viện khi sạc (nhãn ML Kit, chữ trong ảnh, hash ảnh), tìm kiếm tiếng Việt theo nội dung/chữ/ngày, album thông minh (Giấy tờ, Đồ ăn, Thú cưng, Thiên nhiên, Con người), Câu chuyện (ngày này năm xưa, sự kiện, tổng kết tháng) với trình chiếu, dọn ảnh trùng, nhận chữ và sao chép trong trình xem.

**Chưa làm:** album tự tạo, album bảo mật, cài đặt, giao diện tiếng Anh, gom nhóm theo khuôn mặt, bản đồ ảnh, widget, gép ảnh, nối ảnh chụp màn hình, cắt video, làm nét khuôn mặt, khử mờ, thay bầu trời, xóa phản chiếu, subsampling cho ảnh 200 MP, chỉ mục Room.

Mô hình AI: MI-GAN (MIT), Depth Anything V2 Small (Apache-2.0), Real-ESRGAN (BSD-3), ML Kit (Google). Được tải và đóng gói khi build (`tools/fetch_models.sh`).

## Build

CI (`.github/workflows/build.yml`) build APK mỗi lần push lên `main` (tải ở tab Actions) và tạo Release khi push tag `v*`.

Khóa ký trong `keystore/test.keystore` là khóa thử nghiệm, cố ý commit để mọi bản CI cài đè được lên nhau. Trước v1.0 sẽ chuyển sang khóa riêng lưu trong GitHub Secrets.
