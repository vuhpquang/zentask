# Cài ZenTask Wear lên Galaxy Watch7

App ZenTask trên đồng hồ (Wear OS 5 trở lên) chạy độc lập: tự sync với server, không cần điện thoại ở gần.
Nó có version riêng (bắt đầu từ **0.1.0**, tag `wear-vX.Y.Z` trên GitHub), tách khỏi version của bản Mac/Android.

Cài lần đầu phải dùng `adb` qua Wi‑Fi (Galaxy Watch không cài được file APK bằng tay). Từ lần sau app tự cập nhật
bằng nút **Update** ngay trên đồng hồ.

## 1. Lấy file APK

Một trong hai cách:

- Tải `ZenTask-Wear-0.1.0.apk` ở https://github.com/vuhpquang/zentask/releases/tag/wear-v0.1.0
- Hoặc trên Mac:

  ```bash
  gh release download wear-v0.1.0 -R vuhpquang/zentask -p '*.apk' -D ~/Downloads
  ```

  (bản build sẵn cũng nằm ở `projects/zentask/build/ZenTask-Wear-0.1.0.apk`)

## 2. Bật gỡ lỗi qua Wi‑Fi trên đồng hồ

1. Đồng hồ: **Cài đặt → Thông tin đồng hồ → Thông tin phần mềm** → bấm 7 lần vào **Phiên bản phần mềm**
   (hiện "Chế độ nhà phát triển đã bật").
2. **Cài đặt → Tùy chọn nhà phát triển** → bật **Gỡ lỗi ADB** và **Gỡ lỗi qua Wi‑Fi**. Đồng hồ và Mac phải cùng một mạng Wi‑Fi.
3. Trong **Gỡ lỗi qua Wi‑Fi** → **Ghép nối thiết bị mới**: đồng hồ hiện `IP:cổng ghép nối` và một mã 6 số.
   Màn hình "Gỡ lỗi qua Wi‑Fi" cũng hiện `IP:cổng gỡ lỗi` (khác cổng ghép nối).

## 3. Cài (trên Mac)

```bash
ADB=~/Library/Android/sdk/platform-tools/adb
$ADB pair <IP>:<cổng ghép nối>          # nhập mã 6 số
$ADB connect <IP>:<cổng gỡ lỗi>
$ADB -s <IP>:<cổng gỡ lỗi> install -r ~/Downloads/ZenTask-Wear-0.1.0.apk
```

- Thấy `Success` là xong.
- Báo `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (đồng hồ đang có một bản ZenTask ký bằng key khác): gỡ bản cũ rồi cài lại:
  `$ADB -s <IP>:<cổng gỡ lỗi> uninstall com.vuhpquang.zentask`

## 4. Mở lần đầu

1. Mở **ZenTask** trên đồng hồ → đồng hồ hỏi quyền **thông báo** → **Cho phép** (để nhắc việc hiện trên đồng hồ).
2. Kéo xuống cuối màn Today → nhập **mật khẩu server** → **Sign in**. Đồng hồ là một thiết bị riêng
   (xem/thu hồi trong app Mac như bước 6.4 của `setup-guide.md`).
3. Xong thì tắt **Gỡ lỗi ADB** cho đỡ tốn pin.

## 5. Tile và complication (không bắt buộc)

- **Tile**: ở mặt đồng hồ vuốt sang trái tới cuối danh sách tile → **+ Thêm** → chọn **ZenTask Today**.
  Tile hiện số task còn lại hôm nay, 2 task kế tiếp và nút **+ Add** to ở dưới cùng.
- **Complication**: chạm giữ mặt đồng hồ → **Tùy chỉnh** → chọn một ô complication → **ZenTask → Tasks left today**.
  Số ở giữa là task còn lại; vòng tròn đầy dần khi tick. Chạm vào là mở Add task.

## 6. Dùng

- **Today**: task quá hạn ở trên (ngày trễ màu đỏ, nút **Move to today**), rồi task hôm nay. Chạm một task để tick;
  thanh **Done · Undo** hiện 3 giây nếu chạm nhầm.
- **Add task**: chọn list (Personal và Works ở trên cùng, các list khác ở dưới, Inbox cuối) → nói tên task (tiếng Việt).
  - Câu có ngày giờ ("Gọi điện cho mẹ **chiều mai 5 giờ**") → task được thêm luôn với ngày giờ đó, bỏ qua bước chọn ngày.
  - Câu không có ngày → chọn **Today**, **Tomorrow** hoặc **No date** (chỉ thêm task, chưa cần ngày).
  - Màn **Added** có nút **Undo** trong 2,5 giây.
- **Nhắc việc**: thông báo trên đồng hồ có **Done**, **Snooze 15 min**, **Snooze 1 hour**.

## 7. Cập nhật

- Khi có bản mới, màn Today hiện nút xanh lá **Update · X.Y.Z is ready** ngay dưới tiêu đề. Chạm → tải → đồng hồ hỏi
  cài → đồng ý.
- **Lần đầu** đồng hồ sẽ mở màn "Cài ứng dụng không rõ nguồn gốc" cho ZenTask: bật lên, quay lại, chạm **Update** lần nữa.
- App tự kiểm tra lúc mở (6 giờ một lần); cuối màn Today có **Check for updates** để kiểm tra ngay.

## 8. Nếu thấy nhắc việc bị trùng

Đồng hồ tự hiện nhắc việc của nó và đã tắt việc chép thông báo ZenTask từ điện thoại sang. Nếu Galaxy Wearable vẫn
chép sang (thấy hai thông báo giống nhau): trên điện thoại mở **Galaxy Wearable → Cài đặt đồng hồ → Thông báo** →
tắt **ZenTask**.
