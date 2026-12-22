#!/data/data/com.termux/files/usr/bin/bash
# CacheClean Pro - safe Termux cleanup; no root required.
set -u
BLUE='\033[1;34m'
GREEN='\033[1;32m'
YELLOW='\033[1;33m'
RESET='\033[0m'

bytes_in_dir() {
  local p="$1"
  if [ -d "$p" ]; then du -sk "$p" 2>/dev/null | awk '{print $1*1024}'; else echo 0; fi
}
human() {
  awk -v b="${1:-0}" 'BEGIN {
    if (b >= 1073741824) printf "%.2f GB", b/1073741824;
    else if (b >= 1048576) printf "%.2f MB", b/1048576;
    else if (b >= 1024) printf "%.2f KB", b/1024;
    else printf "%d B", b;
  }'
}
show_scan() {
  echo
  echo -e "${BLUE}ผลการตรวจสอบไฟล์ชั่วคราวของ Termux${RESET}"
  for p in "$PREFIX/tmp" "$HOME/.cache"; do
    printf ' • %-24s %s\n' "$p" "$(human "$(bytes_in_dir "$p")")"
  done
  echo " • cache ของแพ็กเกจ: จัดการด้วย pkg clean"
  echo
  echo -e "${YELLOW}หมายเหตุ: ไม่สามารถสแกน/ลบ private cache ของแอปอื่นได้โดยไม่มีสิทธิ์ Android เพิ่มเติม${RESET}"
}
clean_termux() {
  local before after
  before=$(( $(bytes_in_dir "$PREFIX/tmp") + $(bytes_in_dir "$HOME/.cache") ))
  echo "กำลังล้างไฟล์ชั่วคราวของ Termux..."
  find "$PREFIX/tmp" -mindepth 1 -maxdepth 1 -exec rm -rf -- {} + 2>/dev/null || true
  find "$HOME/.cache" -mindepth 1 -maxdepth 1 -exec rm -rf -- {} + 2>/dev/null || true
  pkg clean >/dev/null 2>&1 || true
  after=$(( $(bytes_in_dir "$PREFIX/tmp") + $(bytes_in_dir "$HOME/.cache") ))
  echo -e "${GREEN}เสร็จแล้ว${RESET} (พื้นที่ที่คืนได้โดยประมาณ: $(human "$((before-after))"))"
}
open_app_settings() {
  local package="$1"
  if command -v am >/dev/null 2>&1; then
    am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d "package:$package" >/dev/null 2>&1 &&
      echo "เปิดหน้าตั้งค่าแอปแล้ว" || echo "เปิดหน้าตั้งค่าไม่สำเร็จ"
  else
    echo "คำสั่ง am ไม่พร้อมใช้งาน"
  fi
}
clean_uninstall_residue() {
  local package="$1"
  local shared="${HOME}/storage/shared"
  local candidates=() existing=() total=0 path size
  echo
  echo -e "${BLUE}ตรวจสอบไฟล์ตกค้างของ $package${RESET}"

  if pm list packages -3 2>/dev/null | grep -Fxq "package:$package"; then
    echo "ยังพบแอปนี้ในระบบ หรือยังถอนการติดตั้งไม่สำเร็จ"
    echo "ยกเลิกการลบไฟล์ตกค้างเพื่อป้องกันข้อมูลเสียหาย"
    return 1
  fi

  if [ ! -d "$shared" ]; then
    echo "ยังไม่ได้เปิดสิทธิ์พื้นที่จัดเก็บ Termux"
    echo "ให้รัน termux-setup-storage แล้วอนุญาต จากนั้นลองตรวจสอบอีกครั้ง"
    return 1
  fi

  candidates=(
    "$shared/Android/data/$package"
    "$shared/Android/obb/$package"
    "$shared/Android/media/$package"
  )
  for path in "${candidates[@]}"; do
    if [ -d "$path" ] && [ ! -L "$path" ]; then
      existing+=("$path")
      size=$(bytes_in_dir "$path")
      total=$((total + size))
      printf ' • %s — %s\n' "$path" "$(human "$size")"
    fi
  done

  if [ "${#existing[@]}" -eq 0 ]; then
    echo "ไม่พบโฟลเดอร์ตกค้างในตำแหน่งที่ Termux เข้าถึงได้"
    echo "อาจยังมีข้อมูลในตำแหน่งที่ Android ป้องกันการเข้าถึง"
    return 0
  fi

  echo
  echo "พบข้อมูลรวมประมาณ $(human "$total")"
  echo -e "${YELLOW}ตรวจสอบรายการข้างต้นก่อนลบ ข้อมูลที่ลบแล้วกู้คืนไม่ได้${RESET}"
  read -r -p "พิมพ์ DELETE เพื่อลบเฉพาะโฟลเดอร์ของแพ็กเกจนี้: " confirm
  [ "$confirm" = "DELETE" ] || { echo "ยกเลิก ไม่ได้ลบข้อมูล"; return 0; }

  for path in "${existing[@]}"; do
    case "$path" in
      "$shared/Android/data/$package"|"$shared/Android/obb/$package"|"$shared/Android/media/$package")
        if [ -d "$path" ] && [ ! -L "$path" ]; then
          rm -rf -- "$path" && echo "ลบแล้ว: $path" || echo "ลบไม่สำเร็จ: $path"
        fi
        ;;
      *) echo "ข้ามพาธที่ไม่ตรงเงื่อนไข: $path" ;;
    esac
  done
  echo "เสร็จสิ้นการตรวจสอบไฟล์ตกค้าง"
}

uninstall_user_app() {
  if ! command -v pm >/dev/null 2>&1 || ! command -v am >/dev/null 2>&1; then
    echo "ไม่พบคำสั่ง pm หรือ am ของ Android ใน Termux"
    return 1
  fi
  local packages=()
  mapfile -t packages < <(pm list packages -3 2>/dev/null | sed 's/^package://' | grep -E '^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)+$' | sort)
  if [ "${#packages[@]}" -eq 0 ]; then
    echo "ไม่พบรายชื่อแอป หรือ Android ไม่อนุญาตให้ Termux อ่านรายชื่อแอป"
    return 1
  fi
  echo
  echo -e "${BLUE}แอปที่ติดตั้งจากผู้ใช้${RESET}"
  local i=1 package
  for package in "${packages[@]}"; do
    printf '%3d) %s\n' "$i" "$package"
    i=$((i + 1))
  done
  echo
  read -r -p "กรอกหมายเลขแอปที่ต้องการถอน (0 ยกเลิก): " choice
  [[ "$choice" =~ ^[0-9]+$ ]] || { echo "หมายเลขไม่ถูกต้อง"; return 1; }
  [ "$choice" -eq 0 ] && { echo "ยกเลิกแล้ว"; return 0; }
  [ "$choice" -ge 1 ] && [ "$choice" -le "${#packages[@]}" ] || { echo "ไม่มีหมายเลขนี้"; return 1; }
  package="${packages[$((choice - 1))]}"
  echo
  echo -e "${YELLOW}เลือกแอป: $package${RESET}"
  echo "Android จะเปิดหน้าต่างยืนยันถอนการติดตั้ง"
  echo "ข้อมูลภายในแอปจะถูกจัดการโดย Android ส่วนไฟล์ในพื้นที่แชร์อาจยังคงอยู่"
  read -r -p "ยืนยันเปิดหน้าถอนการติดตั้ง? (y/N): " ok
  case "$ok" in
    y|Y)
      if am start -a android.intent.action.DELETE -d "package:$package"; then
        echo "กรุณายืนยันการถอนการติดตั้งบนหน้าจอ Android"
        read -r -p "เมื่อถอนเสร็จแล้ว ให้กลับมาที่ Termux และกด Enter เพื่อตรวจสอบไฟล์ตกค้าง..." _
        clean_uninstall_residue "$package"
      else
        echo "เปิดหน้าถอนการติดตั้งไม่สำเร็จ"
        return 1
      fi
      ;;
    *) echo "ยกเลิกแล้ว" ;;
  esac
}
case "${1:-}" in
  --clean) clean_termux; exit 0 ;;
  --scan) show_scan; exit 0 ;;
esac
while true; do
  clear 2>/dev/null || true
  echo -e "${BLUE}====================================${RESET}"
  echo -e "${GREEN}       CacheClean Pro - Termux${RESET}"
  echo -e "${BLUE}====================================${RESET}"
  echo "1) ตรวจสอบขนาดไฟล์ชั่วคราว"
  echo "2) ล้างไฟล์ชั่วคราวของ Termux"
  echo "3) เปิดหน้าจัดการพื้นที่ Chrome"
  echo "4) เปิดหน้าจัดการพื้นที่ Samsung Internet"
  echo "5) เปิดหน้าจัดการพื้นที่ Firefox"
  echo "6) ถอนการติดตั้งแอปที่เลือก"
  echo "0) ออกจากโปรแกรม"
  echo
  read -r -p "เลือกเมนู: " choice
  case "$choice" in
    1) show_scan; read -r -p "กด Enter เพื่อกลับ..." _ ;;
    2) show_scan; read -r -p "ยืนยันล้างไฟล์ของ Termux? (y/N): " ok
       case "$ok" in y|Y) clean_termux ;; *) echo "ยกเลิกแล้ว" ;; esac
       read -r -p "กด Enter เพื่อกลับ..." _ ;;
    3) open_app_settings com.android.chrome; sleep 1 ;;
    4) open_app_settings com.sec.android.app.sbrowser; sleep 1 ;;
    5) open_app_settings org.mozilla.firefox; sleep 1 ;;
    6) uninstall_user_app; read -r -p "กด Enter เพื่อกลับ..." _ ;;
    0) exit 0 ;;
    *) echo "เมนูไม่ถูกต้อง"; sleep 1 ;;
  esac
done
