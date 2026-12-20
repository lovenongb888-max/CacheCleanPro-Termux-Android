# ตั้งค่า Firebase สำหรับ CacheClean Pro

## สิ่งที่เตรียมไว้ใน repository
- Firebase Hosting ใช้โฟลเดอร์ `web/`
- หน้าเว็บดาวน์โหลด APK: `/`
- หน้าแอดมิน: `/admin`
- Google Authentication และการอัปโหลด APK ไป Firebase Storage
- Firestore/Storage Rules จำกัดการเขียนไว้เฉพาะบัญชีผู้ดูแลที่กำหนด

## ทำใน Firebase Console
1. Authentication > Settings > Authorized domains: ตรวจให้มีโดเมน Hosting หลัง deploy (เช่น `cachecleanpro.web.app`).
2. Firestore Database > Create database (เลือก production mode).
3. Storage > Get started.
4. Firestore Rules: วางเนื้อหาจากไฟล์ `firestore.rules` แล้ว Publish.
5. Storage Rules: วางเนื้อหาจากไฟล์ `storage.rules` แล้ว Publish.

## Deploy Hosting
ติดตั้ง Firebase CLI บนคอมพิวเตอร์:
```bash
npm install -g firebase-tools
firebase login
firebase use cachecleanpro
firebase deploy --only hosting
```

## ความปลอดภัย
- `apiKey` ใน `web/firebase-config.js` เป็น Firebase Web API key ซึ่งเป็นค่าระบุโปรเจกต์ ไม่ใช่ Service Account key.
- ห้ามนำ Service Account Private Key หรือ Admin SDK credentials ไปใส่ในเว็บหรือ Git.
- Firestore/Storage Rules เป็นตัวบังคับสิทธิ์จริง; การตรวจอีเมลใน JavaScript เป็นเพียง UX เพิ่มเติม.
- บัญชีแอดมินต้องยืนยันอีเมล Google และต้องตรงกับ allowlist ใน Rules.
- การเปิดอ่าน release records และไฟล์ APK เป็นแบบสาธารณะ เพื่อให้ผู้ใช้ดาวน์โหลดได้.

## ข้อจำกัดในรุ่นเริ่มต้น
- หน้านี้รองรับอัปโหลด APK, เผยแพร่เวอร์ชัน และแสดงรายการดาวน์โหลด.
- ยังไม่มีตัวนับยอดดาวน์โหลดที่เชื่อถือได้, การลบ/ย้อนเวอร์ชัน, audit log หรือ backend analytics.
- ต้องสร้าง Firestore และ Storage และ publish rules ก่อนหน้าเว็บจึงทำงานได้.
