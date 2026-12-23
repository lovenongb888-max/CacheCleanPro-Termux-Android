#!/data/data/com.termux/files/usr/bin/bash
set -e
pkg update -y
pkg install -y bash coreutils
mkdir -p "$HOME/CacheCleanPro"
cp "$(dirname "$0")/cacheclean.sh" "$HOME/CacheCleanPro/cacheclean.sh"
chmod +x "$HOME/CacheCleanPro/cacheclean.sh"

echo
echo "CacheClean Pro ต้องใช้ RunCommandService เพื่อรับคำสั่งจากแอป Android"
echo "การเปิด allow-external-apps อนุญาตให้แอปภายนอกที่ได้รับสิทธิ์เรียกคำสั่งใน Termux ได้"
read -r -p "ต้องการเปิด allow-external-apps เพื่อใช้งาน CacheClean Pro หรือไม่? [y/N] " answer
case "$answer" in
  y|Y|yes|YES)
    mkdir -p "$HOME/.termux"
    touch "$HOME/.termux/termux.properties"
    if grep -qE '^[[:space:]]*allow-external-apps[[:space:]]*=' "$HOME/.termux/termux.properties"; then
      sed -i 's/^[[:space:]]*#\?[[:space:]]*allow-external-apps[[:space:]]*=.*/allow-external-apps = true/' "$HOME/.termux/termux.properties"
    else
      printf '\nallow-external-apps = true\n' >> "$HOME/.termux/termux.properties"
    fi
    termux-reload-settings || true
    echo "เปิด allow-external-apps แล้ว"
    ;;
  *)
    echo "ยังไม่เปิดสิทธิ์นี้ คำสั่งจาก CacheClean Pro จะยังทำงานไม่ได้"
    echo "หากต้องการเปิดภายหลัง ให้เพิ่ม allow-external-apps = true ใน ~/.termux/termux.properties"
    ;;
esac

echo
echo "ติดตั้งแล้ว รันด้วย: bash ~/CacheCleanPro/cacheclean.sh"
