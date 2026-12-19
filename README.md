# Slate TV Launcher

<p align="center">
  <strong>A lightweight, ad-free Android TV Leanback launcher inspired by pre-Liquid Glass tvOS</strong><br/>
  <a href="#english">English</a> • <a href="#tiếng-việt">Tiếng Việt</a>
</p>

---

## English

**Slate TV Launcher** is an ultra-lightweight, ad-free Android TV Leanback launcher inspired by **pre-Liquid Glass Apple TV (tvOS 15–18)**, engineered specifically for low-RAM (`1 GB`) Android TV set-top boxes and elder-friendly daily use.

### Highlights

- **Ultra-lightweight footprint:** Pure Android `Activity` + `RecyclerView` (no Jetpack Compose, AppCompat, Material Components, or Play Services). The R8-minified release APK is **~224 KB** and runs in **~7–14 MB** private dirty RAM (with a strict `6 MiB` `LruCache` artwork cap on `1 GB` boxes and `onTrimMemory` cleanup).
- **Pre-Liquid Glass tvOS Aesthetic:**
  - Frosted rounded **Top Dock** shelf aligned cleanly above the scrollable app grid.
  - `16:9` hardware-clipped rounded tiles with subtle focus lift, specular rim, and smart dominant-color gradient backdrops for sideloaded apps without TV banners.
  - **4 zero-bitmap themes:** `tvOS Dark`, `Deep Slate`, `Midnight Indigo`, and `tvOS Light`.
- **Elder-Friendly Clock & Offline Vietnamese Lunar Calendar:**
  - Customizable **Clock & Calendar** header: `12h` / `24h` format, `Compact` / `Standard` / `Large` clock size, optional seconds, toggleable **Vietnamese Lunar Calendar** (exact `UTC+7` Hanoi Hồ Ngọc Đức astronomical algorithm), and curated traditional Lunar/Solar holidays + 24 Solar Terms (*Tiết khí*) — 100% offline.
- **Pinning & Layout Lock:**
  - Dedicated **Manage Top Dock** picker (no silent evictions when full), persistent stable grid order, and **Lock Layout** mode that disables accidental tile edits, moves, hides, or uninstalls from the remote.
- **Android TV Settings-Style Two-Window Drawer:**
  - Right-side frosted drawer with stacked second-level selection panels and `✓` checkmarks so live changes remain visible on the left.
- **Bilingual UI:** Live in-app switch between **English** and **Tiếng Việt** (`res/values` and `res/values-vi`).
- **Resolution Adaptive (720p / 1080p / 4K):** Scales cleanly across `960dp × 540dp` TV layouts and adapts decoded banner resolution on higher-RAM 4K TVs.

### Remote Controls

| Action | Remote Key |
| :--- | :--- |
| Launch app | **OK / Enter** |
| App options (Pin, Move Left/Right, Hide, Info, Uninstall) | **Hold OK** *(when Layout Lock is off)* |
| Open **Customize** drawer from anywhere | **Menu** *(or top-right pill button)* |
| Return from sub-panel / scroll smoothly to Top Dock | **Back** |

### Building from Source

Requires **JDK 17** and **Android SDK (API 35 / Build-Tools 35.0.0)**.

```bash
# Run Android Lint & unit tests (includes 1900–2100 lunar calendar invariant verification)
./gradlew lintDebug lintRelease testDebugUnitTest testReleaseUnitTest

# Build R8-minified release APK
./gradlew assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`.

#### Optional Release Signing

By default, `assembleRelease` falls back to the debug keystore for easy local sideloading. To sign with your own release keystore, create a git-ignored `keystore.properties` in the repo root (or pass `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` as environment variables):

```properties
storeFile=/path/to/release.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

### Sideloading & Setting as Default Home

```bash
# 1. Install (preserves existing launcher preferences on upgrades)
adb install -r app/build/outputs/apk/release/app-release.apk

# 2. Launch to test before replacing your default launcher
adb shell am start -n com.slatetv.launcher/.LauncherActivity
```

To make **Slate TV** the default Home launcher on Android TV boxes where stock Google TV Home (`com.google.android.tvlauncher`) holds higher priority:

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
adb shell cmd package set-home-activity --user 0 com.slatetv.launcher/.LauncherActivity
```

To revert to the stock Android TV launcher at any time:

```bash
adb shell pm enable com.google.android.tvlauncher
```

### Requirements

- Android 5.0 Lollipop+ (`minSdk 21`, `targetSdk 35`)
- ABI-independent bytecode (works on 32-bit `armeabi-v7a` and 64-bit `arm64-v8a` TV boxes)

---

## Tiếng Việt

**Slate TV Launcher** là trình khởi chạy (launcher) Android TV siêu nhẹ, không quảng cáo, lấy cảm hứng từ giao diện **Apple TV (tvOS 15–18 trước kỷ nguyên Liquid Glass)** — được thiết kế tối ưu cho đầu thu Android TV cấu hình thấp (`1 GB` RAM) và dễ sử dụng cho người lớn tuổi.

### Điểm nổi bật

- **Siêu nhẹ, tiết kiệm RAM:** Viết hoàn toàn bằng Android `Activity` + `RecyclerView` thuần (không Jetpack Compose, không AppCompat/Material, không Play Services). File APK bản release đã tối ưu R8 chỉ nặng **~224 KB**, tiêu thụ **~7–14 MB** RAM thực tế (giới hạn cache ảnh tối đa `6 MiB` trên máy `1 GB` RAM và tự dọn bộ nhớ qua `onTrimMemory`).
- **Giao diện tvOS cổ điển gọn gàng:**
  - **Thanh chính (Top Dock)** bo tròn mờ ở trên cùng, tách biệt rõ ràng với lưới ứng dụng bên dưới.
  - Thẻ ứng dụng tỉ lệ `16:9` bo góc mượt, nổi nhẹ khi di chuyển con trỏ, tự động tạo nền gradient hài hòa theo màu biểu tượng cho các ứng dụng cài ngoài chưa có banner TV.
  - **4 giao diện sẵn có:** `Tối (tvOS)`, `Xám đậm`, `Xanh đêm`, `Sáng (tvOS)` (không dùng ảnh nền nặng).
- **Đồng hồ lớn & Lịch Âm Việt Nam ngoại tuyến:**
  - Tùy biến **Đồng hồ & Lịch**: định dạng `24 giờ` / `12 giờ`, cỡ chữ `Nhỏ` / `Vừa` / `Lớn`, bật/tắt giây, bật/tắt **Lịch Âm Việt Nam** (tính chuẩn múi giờ `UTC+7` Hà Nội theo thuật toán Hồ Ngọc Đức) và hiển thị các ngày lễ truyền thống, ngày Rằm/Mùng 1, cùng 24 **Tiết khí** — hoạt động 100% không cần mạng.
- **Ghim thanh chính & Khóa bố cục cho người lớn tuổi:**
  - Mục **Quản lý thanh chính** cho phép chọn đích danh các ứng dụng hiển thị trên hàng đầu (không tự ý đẩy ứng dụng khác ra ngoài khi đầy).
  - Chế độ **Khóa bố cục** tắt thao tác giữ nút OK trên thẻ ứng dụng để người lớn tuổi không vô tình di chuyển, ẩn hoặc gỡ nhầm ứng dụng.
- **Menu cài đặt 2 cửa sổ kiểu Android TV:**
  - Ngăn **Tùy chỉnh** trượt bên phải màn hình, mở bảng chọn cấp 2 với dấu tích `✓`, cho phép nhìn trực tiếp thay đổi ở bên trái.
- **Song ngữ trực tiếp:** Chuyển đổi ngay lập tức giữa **Tiếng Việt** và **English** ngay trong mục **Ngôn ngữ** mà không cần khởi động lại ứng dụng.
- **Tương thích nhiều độ phân giải (720p / 1080p / 4K):** Tự co giãn đúng chuẩn `960dp × 540dp` của Android TV và tự nâng chất lượng giải mã banner trên các TV 4K nhiều RAM.

### Phím điều khiển (Remote)

| Thao tác | Phím bấm |
| :--- | :--- |
| Mở ứng dụng | **OK / Enter** |
| Tùy chọn ứng dụng (Ghim, Di chuyển, Ẩn, Thông tin, Gỡ) | **Giữ nút OK** *(khi đang mở khóa bố cục)* |
| Mở menu **Tùy chỉnh** từ bất kỳ đâu | **Menu** *(hoặc bấm nút Tùy chỉnh ở góc trên phải)* |
| Quay lại bảng trước / Cuộn mượt về đầu trang | **Back (Quay lại)** |

### Biên dịch từ mã nguồn

Yêu cầu **JDK 17** và **Android SDK (API 35 / Build-Tools 35.0.0)**.

```bash
# Chạy Android Lint & bộ test đơn vị (bao gồm kiểm tra lịch âm 1900–2100)
./gradlew lintDebug lintRelease testDebugUnitTest testReleaseUnitTest

# Đóng gói APK bản release (R8)
./gradlew assembleRelease
```

File APK thành phẩm nằm tại `app/build/outputs/apk/release/app-release.apk`.

#### Ký số (Release Signing - Tùy chọn)

Mặc định `assembleRelease` dùng debug keystore để cài đặt nhanh qua ADB. Để ký bằng keystore riêng, tạo file `keystore.properties` (đã nằm trong `.gitignore`) ở thư mục gốc hoặc truyền biến môi trường `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`:

```properties
storeFile=/duong-dan/release.jks
storePassword=mat-khau-keystore
keyAlias=ten-alias
keyPassword=mat-khau-key
```

### Cài đặt qua ADB & Đặt làm màn hình chính mặc định

```bash
# 1. Cài đặt (giữ nguyên dữ liệu và vị trí ứng dụng đã sắp xếp)
adb install -r app/build/outputs/apk/release/app-release.apk

# 2. Mở thử trước khi thay thế launcher mặc định
adb shell am start -n com.slatetv.launcher/.LauncherActivity
```

Để đặt **Slate TV** làm màn hình chính mặc định trên các TV Box dùng Google TV Home (`com.google.android.tvlauncher`):

```bash
adb shell pm disable-user --user 0 com.google.android.tvlauncher
adb shell cmd package set-home-activity --user 0 com.slatetv.launcher/.LauncherActivity
```

Để khôi phục launcher gốc bất kỳ lúc nào:

```bash
adb shell pm enable com.google.android.tvlauncher
```

### Yêu cầu hệ thống

- Android 5.0 Lollipop trở lên (`minSdk 21`, `targetSdk 35`)
- Tương thích cả TV Box 32-bit (`armeabi-v7a`) lẫn 64-bit (`arm64-v8a`)

---

## License / Giấy phép

[MIT](LICENSE)
