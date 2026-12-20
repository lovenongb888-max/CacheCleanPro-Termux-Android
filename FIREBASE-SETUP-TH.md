# ตั้งค่า Firebase สำหรับ CacheClean Pro

## สิ่งที่เตรียมไว้ใน repository
- Firebase Hosting ใช้โฟลเดอร์ `web/`
- หน้าเว็บดาวน์โหลด APK: `/`
- หน้าแอดมิน: `/admin`
- Google Authentication และการอัปโหลด APK ไป Firebase Storage
- Firestore/Storage Rules ใช้ UID allowlist โดยไม่ฝังอีเมลผู้ดูแลไว้ใน source code

## ทำใน Firebase Console
1. Authentication > Sign-in method: เปิด Google (ทำแล้วตามภาพที่ส่ง).
2. Authentication > Settings > Authorized domains: ตรวจให้มีโดเมน Hosting หลัง deploy (เช่น `cachecleanpro.web.app`).
3. Firestore Database > Create database (เลือก production mode).
4. Storage > Get started.
5. Firestore Rules: วางเนื้อหาจากไฟล์ `firestore.rules` แล้ว Publish.
6. Storage Rules: วางเนื้อหาจากไฟล์ `storage.rules` แล้ว Publish.

## Deploy Hosting และ Rules
ติดตั้ง Firebase CLI บนคอมพิวเตอร์:
```bash
npm install -g firebase-tools
firebase login
firebase use cachecleanpro
firebase deploy --only hosting,firestore:rules,storage
```

## เปิดสิทธิ์ผู้ดูแลครั้งแรก
1. เปิดเว็บไซต์ที่ deploy แล้วไปที่ `/admin` และกดเข้าสู่ระบบด้วยบัญชี Google ที่กำหนดเป็นผู้ดูแล.
2. ใน Firebase Console เปิด Authentication > Users แล้วค้นหาบัญชีผู้ดูแล คัดลอกค่า User UID.
3. เปิด Firestore Database > Data แล้วสร้าง collection ชื่อ `admins`.
4. สร้าง document โดยใช้ Document ID เป็น User UID ที่คัดลอกมา.
5. เพิ่ม field: `role` (string) = `admin`.
6. กลับไปหน้า `/admin` แล้วเข้าสู่ระบบใหม่.

การเพิ่มเอกสาร admins ทำจาก Firebase Console โดยเจ้าของโปรเจกต์เท่านั้น; กฎฐานข้อมูลไม่อนุญาตให้ผู้ใช้สร้างสิทธิ์แอดมินเอง.

## ความปลอดภัย
- `apiKey` ใน `web/firebase-config.js` เป็น Firebase Web API key ซึ่งเป็นค่าระบุโปรเจกต์ ไม่ใช่ Service Account key.
- ห้ามนำ Service Account Private Key หรือ Admin SDK credentials ไปใส่ในเว็บหรือ Git.
- Firestore/Storage Rules เป็นตัวบังคับสิทธิ์จริง; การตรวจหน้าเว็บเป็นเพียง UX เพิ่มเติม.
- หน้าเผยแพร่ APK และไฟล์ APK อ่านได้สาธารณะเพื่อให้ผู้ใช้ดาวน์โหลดได้; เฉพาะแอดมินที่ผ่าน UID allowlist เท่านั้นที่เขียน/อัปโหลดได้.

## ข้อจำกัดในรุ่นเริ่มต้น
- รองรับอัปโหลด APK, เผยแพร่เวอร์ชัน และแสดงรายการดาวน์โหลด.
- ยังไม่มีตัวนับยอดดาวน์โหลดที่เชื่อถือได้, การลบ/ย้อนเวอร์ชัน, audit log หรือ backend analytics.
- ต้องสร้าง Firestore และ Storage และ publish rules ก่อนหน้าเว็บจึงทำงานได้.
