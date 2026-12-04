# Guitar Glasses

แอปดูเนื้อเพลงและคอร์ดกีตาร์บนแว่น Rokid AI Glasses (YodaOS-Sprite) สำหรับคนที่เล่นกีตาร์ไปร้องไป

A lyrics + guitar chords viewer for Rokid AI Glasses. Chords are drawn above the lyrics, pages turn from the
temple touchpad, and the song can scroll by itself at the song's tempo. Songs are ChordPro files and can be
added from an iPhone in Safari while the glasses are on the same Wi-Fi.

## ทำอะไรได้ (เวอร์ชัน 0.1)

- แสดงคอร์ดตัวหนาเหนือเนื้อร้อง วางตรงพยางค์ไทย (สระบน/ล่าง วรรณยุกต์ และสระหน้าไม่หลุดจากพยัญชนะ)
- ตัดบรรทัดยาวตามคำภาษาไทย ฝังฟอนต์ Noto Sans Thai ไว้ในแอป
- เลื่อนหน้าด้วยทัชแพด และเลื่อนอัตโนมัติตาม BPM ของเพลง
- ปรับคีย์ (transpose) และแสดง Capo
- รับเพลงจาก iPhone ผ่านหน้าเว็บที่แว่นเปิดเอง (ไม่ต้องมีเซิร์ฟเวอร์ ไม่ต้องใช้อินเทอร์เน็ต)
- แปลงเพลงที่คอร์ดอยู่บรรทัดบนเนื้อร้อง (แบบเว็บคอร์ดทั่วไป) เป็น ChordPro ให้อัตโนมัติ

## ดาวน์โหลด

ไฟล์ติดตั้ง: [release/guitar-glasses-0.1.0.apk](release/guitar-glasses-0.1.0.apk) (เปิดลิงก์แล้วกดปุ่มดาวน์โหลด ⤓ มุมขวา)

## ติดตั้งผ่านแอป Hi Rokid บน iPhone

1. ดาวน์โหลดไฟล์ .apk ลงแอป Files ของ iPhone
2. เปิดแอป Hi Rokid ที่เชื่อมกับแว่นอยู่ > Toolbox > Install a new app
3. เลือกไฟล์ guitar-glasses-0.1.0.apk แล้วกดยืนยันการติดตั้ง

## ติดตั้งลงแว่น (ADB)

1. ติดตั้ง ADB บนคอมพิวเตอร์
   - Mac: `brew install android-platform-tools`
   - Windows: ดาวน์โหลด "SDK Platform-Tools" จากเว็บ Android Developers แล้วแตกไฟล์
2. ต่อแว่นเข้าคอมด้วยสายดีบัก แล้วรัน `adb devices` ต้องเห็นเครื่องขึ้นมา (ถ้าขึ้น unauthorized ให้กดยอมรับบนแว่น)
3. ติดตั้ง: `adb install -r guitar-glasses-0.1.0.apk`
4. เปิดแอปจากหน้ารวมแอปของแว่น หรือรัน `adb shell am start -n com.guitarglasses/.MainActivity`

ใส่ไฟล์เพลงผ่านสายก็ได้:
`adb push เพลง.cho /sdcard/Android/data/com.guitarglasses/files/songs/`

## การควบคุม

| ที่ไหน | ปัดไปข้างหน้า | ปัดกลับ | แตะ | กลับ / กดค้าง |
|---|---|---|---|---|
| รายการเพลง | เลื่อนลง | เลื่อนขึ้น | เปิดเพลง | ออกจากแอป |
| หน้าเพลง | หน้าถัดไป | หน้าก่อน | เริ่ม/หยุดเลื่อนอัตโนมัติ | กลับไปรายการเพลง |
| ระหว่างเลื่อนอัตโนมัติ | เร็วขึ้น 10% (จำไว้ต่อเพลง) | ช้าลง 10% (จำไว้ต่อเพลง) | หยุด | กลับไปรายการเพลง |

ทัชแพดที่ขาแว่น (ROKID,PSOC-TP-R) ส่งปุ่มลูกศร: ปัดหนึ่งครั้งได้ DPAD_RIGHT ตามด้วย DPAD_DOWN (แอปนับเป็นครั้งเดียว) แตะได้ ENTER
และการปัดแบบสัมผัสไว้ทั้งหมด และแสดง "ปุ่มล่าสุด" ด้านล่างของรายการเพลง ถ้าปัดแล้วไม่ตอบสนอง ให้ดูชื่อปุ่มตรงนั้นแล้วแจ้งเพื่อเพิ่มให้

## ใส่เพลงจาก iPhone

1. เปิด Wi-Fi ของแว่น แล้วต่อเข้า Personal Hotspot ของ iPhone (หรือ Wi-Fi บ้านวงเดียวกัน)
2. ในแอปบนแว่น เลือก "รับเพลงจาก iPhone" แว่นจะแสดงที่อยู่ (เช่น `172.20.10.3:8080`) และรหัส PIN 4 หลัก
3. พิมพ์ `http://` ตามด้วยที่อยู่นั้นใน Safari แล้วใส่ PIN
4. เพิ่ม/แก้/ลบเพลง กด "บันทึกลงแว่น" ได้เลย เพลงเก็บอยู่ในแว่น ตอนเล่นปิด Wi-Fi ได้

## รูปแบบไฟล์เพลง (ChordPro)

```
{title: ชื่อเพลง}
{artist: ศิลปิน}
{key: G}
{capo: 2}
{tempo: 84}          ← BPM สำหรับเลื่อนอัตโนมัติ
{time: 4/4}
{x_beats_per_line: 8} ← จำนวนจังหวะต่อบรรทัด (ไม่ใส่ = 2 ห้อง)
{transpose: 2}        ← ปรับคีย์ขึ้น 2 ครึ่งเสียง

{start_of_verse: Verse 1}
[G]ถนนสายเดิมที่[D]เคยเดินผ่าน
{end_of_verse}

{start_of_chorus}
[C]ทางกลับบ้าน [D]ไม่เคยไกล
{end_of_chorus}

{chorus}              ← เล่นท่อนฮุกซ้ำ
{comment: ข้อความเตือนตัวเอง}
```

## สำหรับนักพัฒนา

- โค้ด Kotlin อยู่ที่ `app/src/main/java/com/guitarglasses/`
  - `ChordPro.kt` อ่านไฟล์เพลงและ transpose (ไม่ขึ้นกับ Android, มีเทสต์)
  - `SongLayout.kt` จัดตำแหน่งคอร์ดเหนือเนื้อร้องและตัดบรรทัด (มีเทสต์)
  - `SongView.kt` วาดหน้าเพลง เลื่อนหน้า และเลื่อนอัตโนมัติตามจังหวะ
  - `WebServer.kt` + `assets/web/index.html` หน้าเว็บรับเพลง
- Build ปกติ: เปิดใน Android Studio หรือ `./gradlew assembleDebug` / `./gradlew test`
- Build แบบไม่ใช้ Android Gradle Plugin (เครื่องที่เข้า Google Maven ไม่ได้): `tools/build-offline.sh`
- เป้าหมาย: Android 12 (API 32) ซึ่งเป็นฐานของ YodaOS-Sprite, minSdk 29
- ฟอนต์ Noto Sans Thai ใช้สัญญาอนุญาต SIL Open Font License (`app/src/main/assets/OFL-NotoSansThai.txt`)

## สิ่งที่ยังไม่ได้ทดสอบกับเครื่องจริง

- ปุ่มแรกหลังเปิดแอปบางครั้งไม่ทำงาน (กำลังตรวจสอบ)
- จอจริงวัดได้ 480×640 แนวตั้ง (240 dpi) ทดสอบบนแว่นแล้วตั้งแต่ 0.1.3
- แว่นต่อฮอตสปอต iPhone แล้วเปิดพอร์ต 8080 ให้ iPhone เข้าได้หรือไม่
