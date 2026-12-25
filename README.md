# IP Net Tools (app Android công cụ mạng)

App dò mạng chạy hết trên điện thoại, không cần máy chủ. Lấy ý tưởng từ Fing và ping.eu.

## Bốn thẻ trong app

- **Thiết bị:** dò mọi máy trong Wi-Fi. Với mỗi IP, app gom tên máy từ nhiều nguồn:
  - mDNS (iPhone, Mac, máy in, TV, máy Linux tự báo tên `.local`)
  - SSDP/UPnP (TV, router, camera, loa báo tên, hãng, model)
  - NetBIOS (máy Windows báo tên máy và MAC thật)
  - Router (tên máy lúc router cấp IP qua DHCP)
  - Cổng mở, trang web của thiết bị, TTL của lệnh ping
  - MAC tra ra hãng theo danh sách IEEE (tải về máy một lần, khoảng 6 MB)

  Máy chưa rõ thì app đoán loại máy, kèm mức chắc chắn và lý do. Anh đặt tên một lần là app nhớ. Máy mới vào mạng được đánh dấu "Máy mới".
- **Camera:** liệt kê thiết bị giống camera (hãng camera, cổng 554, 8000, 8899, 34567, 37777, dịch vụ RTSP/ONVIF), dò bằng cảm biến từ trường, đèn pin soi phản quang ống kính.
- **Wi-Fi:** sóng, kênh, mạng xung quanh, gợi ý kênh thoáng, tìm chỗ làm mạng chậm (router, Internet hay DNS), đo tốc độ.
- **Công cụ:** IP của tôi, ping, traceroute, DNS, whois, kiểm tra cổng, tra ngược IP, SSL, proxy/Tor.

## Giới hạn của Android

- Android 10 trở lên không cho app đọc bảng MAC của máy khác. App vẫn đọc được MAC của router, và MAC thật của máy Windows qua NetBIOS. Máy khác hiện "MAC ẩn" và dựa vào các nguồn còn lại.
- Điện thoại, laptop đời mới dùng MAC ngẫu nhiên cho mỗi Wi-Fi, nên có MAC cũng không ra hãng.
- App không chặn được máy dùng ké. Việc đó làm trong trang quản lý router.
- Camera dùng SIM hoặc chỉ ghi thẻ nhớ thì không dò bằng mạng được.

## Cấu trúc code

- `app/src/main/java/.../core/`: phần lõi viết thuần Kotlin, không dùng Android, có kiểm thử: đoán thiết bị (`DeviceGuess.kt`), tra hãng (`Mac.kt`), gói DNS/mDNS (`DnsMessage.kt`), UPnP và NetBIOS (`Upnp.kt`), whois, ping, kênh Wi-Fi, SSL.
- `net/`: phần chạy trên điện thoại: dò mạng (`LanScanner.kt`, `Discovery.kt`, `Probe.kt`) và các công cụ (`Tools.kt`).
- `data/`: lưu danh sách hãng và các máy đã thấy.
- `ui/`: 4 màn hình viết bằng Jetpack Compose.

## Build ra file APK

Cách 1, GitHub: đẩy code lên một repo, GitHub Actions tự chạy `.github/workflows/build-apk.yml` và để file APK ở mục Artifacts.

Cách 2, Android Studio trên máy tính: mở thư mục này, chờ Gradle tải xong, chọn Build > Build APK(s). File nằm ở `app/build/outputs/apk/debug/`.

Cài lên điện thoại: chép file APK vào máy, mở ra, cho phép cài từ nguồn ngoài khi Android hỏi.

Kiểm thử phần lõi: `./gradlew testDebugUnitTest`
