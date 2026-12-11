#!/usr/bin/env python3
"""Tarkistaa manifestin allekirjoitukset julkisella avaimella (main/ota_pub.pem) ja tiedostojen SHA-256:t.
Kaytto: verify_manifest.py <manifest.json> [ota_pub.pem]"""
import hashlib, json, os, subprocess, sys, tempfile
mf = sys.argv[1]; pub = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), '..', 'main', 'ota_pub.pem')
m = json.load(open(mf)); d = os.path.dirname(mf)
def ok(msg, sig):
    with tempfile.NamedTemporaryFile(delete=False) as a, tempfile.NamedTemporaryFile(delete=False) as b:
        a.write(msg.encode()); b.write(bytes.fromhex(sig))
    r = subprocess.run(['openssl', 'dgst', '-sha256', '-verify', pub, '-signature', b.name, a.name], capture_output=True)
    os.unlink(a.name); os.unlink(b.name); return r.returncode == 0
bad = 0
for n, v in m['variants'].items():
    data = open(os.path.join(d, os.path.basename(v['binUrl'])), 'rb').read()
    good = hashlib.sha256(data).hexdigest() == v['sha256'] and len(data) == v['sizeBytes'] and ok(f"r1pnl1|{n}|{m['versionName']}|{v['sizeBytes']}|{v['sha256']}", v['sig'])
    print(n, 'OK' if good else 'VIRHE'); bad += not good
h = m.get('heltec')
if h:
    data = open(os.path.join(d, os.path.basename(h['binUrl'])), 'rb').read()
    good = hashlib.sha256(data).hexdigest() == h['sha256'] and len(data) == h['sizeBytes'] and ok(f"r1hlt1|{h['version']}|{h['sizeBytes']}|{h['sha256']}", h['sig'])
    print('heltec', h['version'], 'OK' if good else 'VIRHE'); bad += not good
sys.exit(1 if bad else 0)
