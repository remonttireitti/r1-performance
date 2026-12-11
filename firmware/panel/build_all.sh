#!/bin/bash
# Kaantaa kaikki 4 varianttia (LCD V1/V2 x P4 rev1/rev3) ja kokoaa paikallisen (EI julkaistun) OTA-manifestin hakemistoon dist/ota/.
# Vaatii ESP-IDF v5.5.x (~/esp/esp-idf-v5.5.6). Allekirjoitus: keys/ota_priv.pem (vain boxilla, ei repoon).
# USB-flashaus: kirjoita vain app 0x20000 (esptool write_flash 0x20000 .../r1panel.bin); merge-bin 0x0 pyyhkii NVS:n (Wi-Fi-tunnukset, pilvikirjautuminen).
set -e
cd "$(dirname "$0")"
[[ "$IDF_PATH" == *5.5* ]] || . "$HOME/esp/esp-idf-v5.5.6/export.sh" >/dev/null
VER=$(grep -oP 'PROJECT_VER "\K[^"]+' CMakeLists.txt)
ARGS=()
for REV in rev_lt3 rev3; do
  for LCD in lcd_v1 lcd_v2; do
    B=build-$REV-$LCD
    echo "=== $B ==="
    idf.py -B $B -D SDKCONFIG=$B/sdkconfig -D SDKCONFIG_DEFAULTS="sdkconfig.defaults;variants/$REV.defaults;variants/$LCD.defaults" build
    V=${LCD/lcd_/LCD}-${REV/rev_lt3/P4rev1}; V=${V/rev3/P4rev3}
    ARGS+=("$V=$B/r1panel.bin")
  done
done
HELT=(); H=$(ls ../firmware-bin/r1-heltec-v4-*-app.bin 2>/dev/null | tail -1)
if [ -n "$H" ]; then HV=$(basename "$H" | sed -E 's/r1-heltec-v4-(.*)-app\.bin/\1/'); HELT=(--heltec "$HV" "$H"); fi
if [ -f keys/ota_priv.pem ]; then
  python3 tools/make_manifest.py dist/ota keys/ota_priv.pem "$VER" "${ARGS[@]}" "${HELT[@]}"
  python3 tools/verify_manifest.py dist/ota/manifest.json
else echo "VAROITUS: keys/ota_priv.pem puuttuu - manifestia ei tehty"; fi
