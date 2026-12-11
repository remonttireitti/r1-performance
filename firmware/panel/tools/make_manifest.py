#!/usr/bin/env python3
"""R1-paneelin OTA-manifestin teko (EI julkaise: kirjoittaa vain paikallisen tiedoston).
Kaytto: make_manifest.py <ulos-hakemisto> <yksityisavain.pem> <paneeli-versio> <paneelin-app.bin variantti=polku ...> [--heltec <versio> <heltec-app.bin>] [--base <url-polku>] [--notes "teksti"]
  esim: make_manifest.py out keys/ota_priv.pem 0.1.0 LCDv1-P4rev1=build-rev_lt3-lcd_v1/r1panel.bin --heltec 1.1.0-ap ../firmware-bin/r1-heltec-v4-1.1.0-ap-app.bin
Allekirjoitettavat viestit (ECDSA P-256 / SHA-256, DER hex):
  paneeli: r1pnl1|<variantti>|<versio>|<koko>|<sha256hex>        (versio luetaan imagen esp_app_desc_t:sta, projekti 'r1panel')
  heltec:  r1hlt1|<versio>|<koko>|<sha256hex>
"""
import hashlib, json, os, shutil, subprocess, sys, tempfile, time

def sign(key, msg):
    with tempfile.NamedTemporaryFile(delete=False) as f:
        f.write(msg.encode()); mp = f.name
    try:
        return subprocess.run(['openssl', 'dgst', '-sha256', '-sign', key, mp], check=True, capture_output=True).stdout.hex()
    finally:
        os.unlink(mp)

def app_desc(data):
    d = data[24 + 8:24 + 8 + 256]
    assert int.from_bytes(d[0:4], 'little') == 0xABCD5432, 'ei ESP-IDF app-image'
    return d[16:48].split(b'\0')[0].decode(), d[48:80].split(b'\0')[0].decode()

def main():
    a = sys.argv[1:]
    if len(a) < 4: sys.exit(__doc__)
    out, key, ver = a[0], a[1], a[2]
    rest = a[3:]
    heltec = None; base = ''; notes = ''
    variants = []
    i = 0
    while i < len(rest):
        if rest[i] == '--heltec': heltec = (rest[i + 1], rest[i + 2]); i += 3
        elif rest[i] == '--base': base = rest[i + 1].rstrip('/') + '/'; i += 2
        elif rest[i] == '--notes': notes = rest[i + 1]; i += 2
        else: variants.append(rest[i]); i += 1
    os.makedirs(out, exist_ok=True)
    m = {'versionName': ver, 'publishedAt': time.strftime('%Y-%m-%dT%H:%M:%S%z'), 'notes': notes, 'variants': {}}
    for v in variants:
        name, path = v.split('=', 1)
        data = open(path, 'rb').read()
        dv, proj = app_desc(data)
        assert proj == 'r1panel', proj
        assert dv == ver, f'imagen versio {dv} != {ver}'
        sha = hashlib.sha256(data).hexdigest()
        fn = f'r1panel-{name}-{ver}.bin'
        shutil.copy(path, os.path.join(out, fn))
        m['variants'][name] = {'binUrl': base + fn, 'sizeBytes': len(data), 'sha256': sha, 'sig': sign(key, f'r1pnl1|{name}|{ver}|{len(data)}|{sha}')}
    if heltec:
        hv, hp = heltec
        data = open(hp, 'rb').read()
        assert data[0] == 0xE9 and data[12] == 9, 'ei ESP32-S3-image'
        sha = hashlib.sha256(data).hexdigest()
        fn = f'r1-heltec-v4-{hv}.bin'
        shutil.copy(hp, os.path.join(out, fn))
        m['heltec'] = {'version': hv, 'binUrl': base + fn, 'sizeBytes': len(data), 'sha256': sha, 'sig': sign(key, f'r1hlt1|{hv}|{len(data)}|{sha}'), 'notes': ''}
    with open(os.path.join(out, 'manifest.json'), 'w') as f: json.dump(m, f, indent=2)
    print('kirjoitettu', os.path.join(out, 'manifest.json'), '(EI julkaistu)')

if __name__ == '__main__': main()
