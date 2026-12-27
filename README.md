# Tuk Camera

กล้องพูดได้สำหรับคนที่มองไม่เห็น แอปจะบอกด้วยเสียงว่าใบหน้าอยู่ตรงไหนของภาพ แล้วถ่ายรูปให้เมื่อจัดใบหน้าเข้ากลางเฟรมแล้ว

- package: `th.cameraguide`
- ชื่อที่แสดงบนเครื่อง: Tuk Camera
- เวอร์ชัน 1.18 (versionCode 19)

## แอปนี้ทำอะไร

- เปิดกล้องหน้า/หลัง แล้วตรวจจับใบหน้าด้วย ML Kit แบบเรียลไทม์ (ประมวลผลนอกเธรดหน้าจอ และเก็บเฉพาะเฟรมล่าสุด)
- พูดบอกทิศทางของใบหน้าเป็นเสียงสั้นๆ: ซ้าย ขวา ขึ้น ลง (ขยับสองทางพร้อมกันได้)
- เมื่อใบหน้าอยู่กลางภาพ จะเล่นเสียง "หยุดยิ้ม" แล้วถ่ายภาพให้อัตโนมัติ
- บันทึกลงแกลเลอรีที่ `Pictures/CameraGuide` แล้วเล่นเสียงชัตเตอร์
- ปุ่มทั้งหมดอ่านออกเสียงด้วย TalkBack และบรรทัดสถานะเป็น live region
- มีโหมดถ่ายภาพด้วยตนเอง และปุ่ม "เตรียมถ่ายรูปถัดไป" สำหรับถ่ายหลายภาพติดกัน
- ถ้าเครื่องเปิดกล้องพร้อมการตรวจจับไม่ได้ จะสลับไปโหมดถ่ายเองให้อัตโนมัติ

## เสียงพูด

- `app/src/main/assets/myvoice/` เสียงที่เจ้าของแอปอัดด้วยเสียงตัวเอง 6 คำ (left, right, up, down, center = "หยุดยิ้ม", shutter) มีทั้ง `.wav` และ `.mp3`
- `app/src/main/assets/voice/` ชุดเสียงภาษาไทยชุดเต็ม (ข้อความสถานะ `v01`-`v32`, ระดับ `level_1`-`level_3`, การเลือกสี `pick_color`, `share_pick`, `removed`) พร้อมตารางข้อความใน `voice_table.txt`
- `app/src/main/res/raw/shutter.wav` เสียงชัตเตอร์สำรอง
- เสียงทั้งหมดเป็นบันทึกเสียงของเจ้าของแอปเอง

## การ build

ต้องมี Android Studio (JDK 17) หรือ Gradle ที่รองรับ Android Gradle Plugin 9.5.3

```bash
git clone https://github.com/pornthika/tuk-camera.git
```

เปิดโฟลเดอร์นี้ใน Android Studio แล้วกด Run หรือสร้าง APK ด้วย `assembleDebug`

- โปรเจกต์นี้ไม่มี Gradle wrapper มาด้วย ให้ Android Studio สร้าง wrapper ให้ หรือติดตั้ง Gradle เองแล้วรัน `gradle assembleDebug`
- `compileSdk 37` (minorApiLevel 2), `minSdk 30`, `targetSdk 37`, Java 17
- ไลบรารี: CameraX 1.7.0, ML Kit face-detection 16.1.7, androidx.activity 1.9.3
- ABI ที่ build: `arm64-v8a`, `armeabi-v7a`

## การเซ็นชื่อแอป

คีย์และรหัสผ่านสำหรับเซ็นชื่อ (keystore) ไม่ได้อยู่ในโปรเจกต์นี้ ถ้าจะสร้างเวอร์ชัน release ให้ตั้ง `signingConfigs` ในเครื่องเอง หรือให้ Android Studio ใช้ debug key และอย่า commit keystore หรือรหัสผ่านลงใน repo

## สิทธิ์ที่ใช้

- `CAMERA`
- เขียนรูปผ่าน MediaStore ไปที่ `Pictures/CameraGuide`

## โครงสร้างโปรเจกต์

```
app/src/main/java/th/cameraguide/MainActivity.java  หน้าจอหลักทั้งหมด (Java)
app/src/main/AndroidManifest.xml
app/src/main/assets/myvoice/   เสียงที่อัดเอง (ทิศทาง, หยุดยิ้ม, ชัตเตอร์)
app/src/main/assets/voice/     ชุดเสียงสถานะภาษาไทย
app/src/main/res/raw/          เสียงชัตเตอร์สำรอง
voice_table.txt                ข้อความของไฟล์เสียง v01-v32
app/build.gradle.kts
settings.gradle.kts
gradle.properties
```
