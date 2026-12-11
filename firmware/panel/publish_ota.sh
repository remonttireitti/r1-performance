#!/bin/bash
# Julkaisee paneelin OTA-päivityksen Cloudflare Workeriin "r1-panel-ota"
# (staattiset tiedostot). Saatavilla: workers.dev ja bestcool.eu/r1-mittari/panel/*
# (vain tämä polku; muu sivusto jää Pagesiin). Sama malli kuin kameravalvonta-ota.
# Käyttö:  ./publish_ota.sh           (vaatii build_all.sh:n tuottaman dist/ota/)
#          ./publish_ota.sh --dry-run
# Ei koskaan kopioi keys/ota_priv.pem tai muuta yksityisavainta julkaisuun.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
SRC=$ROOT/dist/ota
OUT=$ROOT/ota-worker/public
DRY=0
[ "${1:-}" = "--dry-run" ] && DRY=1
[ -f "$SRC/manifest.json" ] || { echo "VIRHE: $SRC/manifest.json puuttuu – aja ensin ./build_all.sh"; exit 1; }
PRIV=$ROOT/keys/ota_priv.pem
rm -rf "$OUT"
mkdir -p "$OUT"
# vain nykyisen manifestin viittaamat tiedostot + manifest + otsakkeet
python3 - "$SRC" "$OUT" "$PRIV" << 'PY'
import json, sys, shutil
from pathlib import Path
src, out, priv = map(Path, sys.argv[1:4])
m = json.loads((src/'manifest.json').read_text())
files = ['manifest.json']
for v in m.get('variants', {}).values():
    files.append(Path(v['binUrl']).name)
if 'heltec' in m:
    files.append(Path(m['heltec']['binUrl']).name)
priv_bytes = priv.read_bytes() if priv.exists() else b''
out.mkdir(parents=True, exist_ok=True)
copied=[]
for name in files:
    p = src/name
    if not p.is_file():
        sys.exit(f'VIRHE: manifestin tiedosto puuttuu: {p}')
    data = p.read_bytes()
    if priv_bytes and priv_bytes in data:
        sys.exit(f'VIRHE: yksityisavain löytyi tiedostosta {name}')
    if b'-----BEGIN EC PRIVATE KEY-----' in data and name.endswith('.json'):
        sys.exit(f'VIRHE: yksityisavain-merkkijono manifestissa {name}')
    shutil.copy2(p, out/name)
    copied.append(name)
(out/'_headers').write_text('/*\n  X-Robots-Tag: noindex\n  X-Content-Type-Options: nosniff\n  Cache-Control: no-cache\n')
print('julkaisuun:', ', '.join(copied))
PY
# SHA256SUMS ilman avaimia
( cd "$OUT" && sha256sum manifest.json r1panel-*.bin $([ -f r1-heltec-v4-*.bin ] && echo r1-heltec-v4-*.bin) > SHA256SUMS.txt )
# viimeinen varmistus: julkaisuhakemistossa ei salaisuuksia
if grep -lE 'BEGIN EC PRIVATE KEY|BEGIN PRIVATE KEY|ota_priv' "$OUT"/manifest.json "$OUT"/SHA256SUMS.txt "$OUT"/_headers 2>/dev/null; then
  echo "VIRHE: salaisuus julkaisuhakemistossa"; exit 1
fi
echo "public/ valmis ($OUT)"
if [ "$DRY" = 1 ]; then
  echo "dry-run: wrangler deploy jää tekemättä"
  exit 0
fi
cd "$ROOT/ota-worker"
npx -y wrangler@4 deploy
