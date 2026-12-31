# Cài ZenTask Wear lên Galaxy Watch7

App ZenTask trên đồng hồ (Wear OS 5 trở lên) chạy độc lập: tự sync với server, không cần điện thoại ở gần.
Nó có version riêng (bắt đầu từ **0.1.0**, tag `wear-vX.Y.Z` trên GitHub), tách khỏi version của bản Mac/Android.

Galaxy Watch không tự mở được file APK, nên lần cài đầu phải đẩy APK qua "gỡ lỗi qua Wi‑Fi": từ **điện thoại Android**
(cách 1, không cần máy tính) hoặc từ Mac (cách 2). Từ lần sau app tự cập nhật bằng nút **Update** ngay trên đồng hồ.

## 1. Lấy file APK

Tải `ZenTask-Wear-0.1.0.apk` ở https://github.com/vuhpquang/zentask/releases/tag/wear-v0.1.0 về điện thoại (cách 1)
hoặc về Mac (cách 2: `gh release download wear-v0.1.0 -R vuhpquang/zentask -p '*.apk' -D ~/Downloads`).

## 2. Bật gỡ lỗi qua Wi‑Fi trên đồng hồ

1. Đồng hồ: **Cài đặt → Thông tin đồng hồ → Thông tin phần mềm** → bấm 7 lần vào **Phiên bản phần mềm**
   (hiện "Chế độ nhà phát triển đã bật").
2. Đồng hồ phải **vào Wi‑Fi** (cùng mạng với điện thoại/Mac): **Cài đặt → Kết nối → Wi‑Fi**. Khi đang nối Bluetooth với
   điện thoại, đồng hồ hay tắt Wi‑Fi; nếu mục gỡ lỗi qua Wi‑Fi không bật được, tạm **tắt Bluetooth trên đồng hồ**.
3. **Cài đặt → Tùy chọn nhà phát triển** → bật **Gỡ lỗi ADB** và **Gỡ lỗi qua Wi‑Fi**.
4. Mở **Gỡ lỗi qua Wi‑Fi**: dòng trên cùng là `IP:cổng kết nối`. Bấm **Ghép nối thiết bị mới**: đồng hồ hiện
   `IP:cổng ghép nối` và **mã 6 số** (cổng ghép nối khác cổng kết nối; mã đổi mỗi lần mở lại màn này).

## 3a. Cài từ điện thoại Android (cách 1)

1. Trên điện thoại cài app **Wear Installer 2** (Play Store, miễn phí) và mở nó.
2. Nhập **IP của đồng hồ** (số trước dấu `:`) vào ô IP.
3. Bấm menu ⋮ → **Pair with Watch** → nhập **cổng ghép nối** và **mã 6 số** đang hiện trên đồng hồ → ghép nối.
4. Chọn cài **APK tự chọn** (Custom APK) → chọn `ZenTask-Wear-0.1.0.apk` trong thư mục Download → **Install**.
   Đồng hồ có thể hỏi "Cho phép gỡ lỗi?" → **Cho phép**. Đợi báo thành công.
5. Báo lỗi vì đồng hồ đang có một bản ZenTask ký bằng key khác: gỡ ZenTask trên đồng hồ (chạm giữ icon → Gỡ cài đặt)
   rồi cài lại.

Tên menu có thể khác một chút giữa các bản Wear Installer 2. App khác làm được việc tương tự: **Bugjaeger** (trả phí).

## 3b. Cài từ Mac (cách 2)

```bash
ADB=~/Library/Android/sdk/platform-tools/adb
$ADB pair <IP>:<cổng ghép nối>          # nhập mã 6 số
$ADB connect <IP>:<cổng kết nối>
$ADB -s <IP>:<cổng kết nối> install -r ~/Downloads/ZenTask-Wear-0.1.0.apk
```

- Thấy `Success` là xong.
- Báo `INSTALL_FAILED_UPDATE_INCOMPATIBLE`: `$ADB -s <IP>:<cổng kết nối> uninstall com.vuhpquang.zentask` rồi cài lại.
- `pair` báo `protocol fault (couldn't read status message)`, `connect` báo `No route to host` dù ping được đồng hồ: macOS đang chặn
  `adb` mở từ terminal đó ra mạng nội bộ (gặp ở Wisp ngày 2026-12-26). Mở app **Terminal** của macOS, chạy
  `export ANDROID_ADB_SERVER_PORT=5038` (để không dùng lại tiến trình `adb` cũ đang bị chặn) rồi làm lại các lệnh trên.
- Luôn nhập đủ `IP:cổng`. Cổng và mã ghép nối đổi mỗi lần mở lại màn ghép nối.
- Bản build sẵn cũng nằm ở `projects/zentask/build/ZenTask-Wear-0.1.0.apk`.

## 4. Mở lần đầu

1. Mở **ZenTask** trên đồng hồ → đồng hồ hỏi quyền **thông báo** → **Cho phép** (để nhắc việc hiện trên đồng hồ).
2. Kéo xuống cuối màn Today → **Sign in with a phone** → trên điện thoại mở ZenTask → Settings → **Account & sync** → **Sign in a device**, quét mã
   trên đồng hồ rồi chọn đúng con số đồng hồ đang hiện. Không quét được thì bấm **Enter code** trên điện thoại và gõ mã dưới hình QR. Vẫn có thể nhập
   **mật khẩu server** → **Sign in** như trước. Đồng hồ là một thiết bị riêng (đăng xuất từ xa trong **Account & sync** → **Devices**).
3. Xong thì tắt **Gỡ lỗi ADB** cho đỡ tốn pin, và bật lại Bluetooth nếu đã tắt ở bước 2.

## 5. Tile, thẻ và complication (không bắt buộc)

- **Tile (One UI Watch 8)**: ở mặt đồng hồ vuốt sang trái tới cuối danh sách tile → **+ Thêm** → chọn một hay nhiều:
  - **ZenTask Today**: 2 task kế tiếp (vòng đỏ = trễ hạn). **Chạm một dòng là tick xong ngay trên tile**; nút + mở Add task.
  - **ZenTask Quick add**: 4 vòng tròn Personal, Works, list kế tiếp, More. Chạm một list là nói tên task ngay.
  - **ZenTask Progress**: vòng tiến độ task hôm nay, chuỗi ngày (streak), task kế tiếp, nút + Add.
- **Thẻ (One UI Watch 9 trở lên)**: trong chồng thẻ, thêm **ZenTask Add task** (thẻ nhỏ), **ZenTask Today** (thẻ lớn,
  chạm vòng tròn để tick), **ZenTask Next task** (thẻ nhỏ, nút ✓). One UI 8 không hiện các thẻ này, chỉ hiện tile ở trên.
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

- Khi có bản mới, màn Today hiện nút xanh lá **Update · X.Y.Z is ready** ngay dưới tiêu đề. Chạm → tải → tự cài, app đóng
  lại → mở lại là bản mới. Nếu đồng hồ vẫn hỏi, nút đổi thành **Confirm · Tap to install**: chạm để mở màn xác nhận
  (tắt màn hình giữa chừng cũng không mất, mở app chạm lại).
- Đang **Downloading** thì chạm vào nút để giữ màn hình sáng (**Screen stays on**); chạm lần nữa để tắt. App nhớ lựa chọn này.
- Bản **0.2.1 trở xuống** còn lỗi kẹt ở **Installing… · Confirm next** nếu màn hình tắt lúc đang tải: giữ màn hình sáng tới khi hiện màn
  xác nhận. Đã kẹt thì tắt hẳn app (Cài đặt → Ứng dụng → ZenTask → Buộc dừng), mở lại, **Check for updates**.
- **Lần đầu** đồng hồ sẽ mở màn "Cài ứng dụng không rõ nguồn gốc" cho ZenTask: bật lên, quay lại, chạm **Update** lần nữa.
- App tự kiểm tra lúc mở (6 giờ một lần); cuối màn Today có **Check for updates** để kiểm tra ngay.

## 8. Nếu thấy nhắc việc bị trùng

Đồng hồ tự hiện nhắc việc của nó và đã tắt việc chép thông báo ZenTask từ điện thoại sang. Nếu Galaxy Wearable vẫn
chép sang (thấy hai thông báo giống nhau): trên điện thoại mở **Galaxy Wearable → Cài đặt đồng hồ → Thông báo** →
tắt **ZenTask**.
