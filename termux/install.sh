#!/data/data/com.termux/files/usr/bin/bash
set -e
pkg update -y
pkg install -y bash coreutils
mkdir -p "$HOME/CacheCleanPro"
cp "$(dirname "$0")/cacheclean.sh" "$HOME/CacheCleanPro/cacheclean.sh"
chmod +x "$HOME/CacheCleanPro/cacheclean.sh"
echo "ติดตั้งแล้ว รันด้วย: bash ~/CacheCleanPro/cacheclean.sh"
