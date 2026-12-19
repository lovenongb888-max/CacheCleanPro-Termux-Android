# CacheClean Pro (ไม่มี Root)

โปรเจกต์ประกอบด้วย:
- `termux/cacheclean.sh` เมนูภาษาไทยสำหรับ Termux
- `android/` โปรเจกต์ Android Native (Kotlin)

## ข้อจำกัดของ Android แบบไม่มี Root
- แอป Android ลบได้เฉพาะ cache ของตัวแอปเอง และไฟล์ที่ผู้ใช้เลือก/อนุญาต
- ไม่สามารถล้าง private cache ของแอปอื่นหรือ browser โดยตรง
- เมนูเบราว์เซอร์จะเปิดหน้า App info เพื่อให้ผู้ใช้จัดการพื้นที่จัดเก็บเอง
- งานรายวันทำงานผ่าน WorkManager และอาจเลื่อนตามระบบประหยัดพลังงาน
- ไม่สั่งรีสตาร์ตเครื่องอัตโนมัติ

## ติดตั้งส่วน Termux
1. ติดตั้ง Termux จากแหล่งทางการ F-Droid หรือ GitHub
2. เปิด Termux แล้วรัน:

```sh
pkg update -y
pkg install -y bash coreutils
termux-setup-storage
mkdir -p ~/CacheCleanPro
```

3. คัดลอก `termux/cacheclean.sh` ไปที่ `~/CacheCleanPro/cacheclean.sh`
4. รัน:

```sh
chmod +x ~/CacheCleanPro/cacheclean.sh
bash ~/CacheCleanPro/cacheclean.sh
```

สคริปต์จะลบเฉพาะไฟล์ใน `$PREFIX/tmp`, `$HOME/.cache` และ cache ของแพ็กเกจ Termux ผ่าน `pkg clean` เท่านั้น
ไม่แตะ Downloads, รูปภาพ, เอกสาร หรือข้อมูลแอปอื่น

## สร้าง APK
เปิดโฟลเดอร์ `android/` ด้วย Android Studio แล้วเลือก Build > Build Bundle(s) / APK(s) > Build APK(s).
ไฟล์ APK ปกติอยู่ที่ `android/app/build/outputs/apk/debug/app-debug.apk`.

ต้องใช้ Android SDK และการเชื่อมต่ออินเทอร์เน็ตครั้งแรกเพื่อดาวน์โหลด Gradle dependencies.
