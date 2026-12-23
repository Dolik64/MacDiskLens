#!/bin/bash
# Přesune zbytky po Xcode do ~/Documents/bordel RRRR-MM-DD. Nic nemaže.
# Jen ukázat, co by se přesunulo:  ./uklid-xcode.command --ukaz
# Schválně vynechává Command Line Tools (git, Homebrew) a tvoje projekty.
shopt -s nullglob
UKAZ=0; [ "$1" = "--ukaz" ] && UKAZ=1

if [ -d /Applications/Xcode.app ]; then
  echo "V Aplikacích je Xcode. Nejdřív ho odstraň, jinak by se rozbil. Končím."; exit 1
fi

ZAKLAD="$HOME/Documents/bordel $(date +%Y-%m-%d)"
CIL="$ZAKLAD"; n=2
while [ -e "$CIL" ]; do CIL="$ZAKLAD ($n)"; n=$((n+1)); done
OK=0; CHYBY=0

presun() {   # $1 = co, $2 = "sudo" pro systémové složky
  local kam="$CIL$1"
  [ -e "$1" ] || return 0
  if [ $UKAZ = 1 ]; then echo "  $(du -sh "$1" 2>/dev/null | cut -f1)  $1"; return 0; fi
  mkdir -p "$(dirname "$kam")" || { CHYBY=$((CHYBY+1)); return 0; }
  if $2 mv -n "$1" "$kam" 2>/dev/null && [ ! -e "$1" ]; then
    [ -n "$2" ] && sudo chown -R "$(id -un)" "$kam"
    echo "  přesunuto: $1"; OK=$((OK+1))
  else
    echo "  NEŠLO PŘESUNOUT: $1"; CHYBY=$((CHYBY+1))
  fi
}

L="$HOME/Library"
echo "Zbytky po Xcode ve tvé domovské složce:"
for p in "$L/Developer/CoreSimulator" "$L/Developer/DVTDownloads" \
  "$L/Developer/DeveloperDiskImages" "$L/Developer/XCTestDevices" "$L/Developer/Xcode" \
  "$L/Logs/CoreSimulator" "$L/Caches/"com.apple.dt.* \
  "$L/Preferences/"com.apple.dt.*.plist "$L/Preferences/com.apple.iphonesimulator.plist" \
  "$L/HTTPStorages/"com.apple.dt.* "$L/Application Scripts/"com.apple.dt.* \
  "$L/Containers/"com.apple.dt.* "$L/Group Containers/"*.com.apple.dt.*; do
  presun "$p" ""
done

SYS=(/Library/Developer/CoreDevice /Library/Developer/CoreSimulator
  /Library/Developer/DeveloperDiskImages /Library/Developer/DeviceKit
  /Library/Developer/PrivateFrameworks /Library/Preferences/com.apple.dt.Xcode.plist)
echo; echo "Systémové zbytky (asi 180 MB):"
if [ $UKAZ = 1 ]; then
  for p in "${SYS[@]}"; do presun "$p" ""; done
  echo; echo "Jen ukázka, nic se nepřesunulo. Cíl by byl: $CIL"; exit 0
fi
read -r -p "Přesunout i je? Zeptá se to na heslo k Macu. [a/N] " odp
case "$odp" in a|A|ano|Ano) if sudo -v; then for p in "${SYS[@]}"; do presun "$p" sudo; done; fi;; *) echo "  vynechávám";; esac

echo; echo "Hotovo. Přesunuto: $OK, nešlo: $CHYBY"
[ -d "$CIL" ] && { du -sh "$CIL"; open "$CIL"; }
echo "Místo se uvolní, až složku dáš do koše a koš vysypeš."
