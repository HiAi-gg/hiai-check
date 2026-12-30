#!/usr/bin/env bash
# Verify downloaded assets against this checkout and its generated portable build.
set -euo pipefail
assets=$(cd "${1:?Pass a directory with the four release assets}" && pwd)
cd "$(dirname "$0")/.."
cmp SHA256SUMS "$assets/SHA256SUMS"
(cd "$assets" && sha256sum -c SHA256SUMS)
bt="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
apk="$assets/HiAi-Check-v1.1.0.apk"
"$bt/apksigner" verify --print-certs "$apk" |
  grep -Fx 'Signer #1 certificate SHA-256 digest: 74d322a29619ba8f781444ce144dbf986d627494f458a2c01bf58f1b3ba87736'
"$bt/zipalign" -c -P 16 4 "$apk"
"$bt/aapt" dump badging "$apk" | grep -F "package: name='gg.hiai.check' versionCode='7' versionName='1.1.0'"
permissions=$("$bt/aapt" dump permissions "$apk")
if grep -Eq 'android.permission.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE)' <<<"$permissions"; then
  echo "Unexpected network permission" >&2
  exit 1
fi
python3 - "$assets" "$apk" <<'PY'
from pathlib import Path
import subprocess, sys, zipfile

licenses = Path('android/app/src/main/assets/licenses')
with zipfile.ZipFile(sys.argv[2]) as app:
    for name in ('MIT.txt', 'Apache-2.0.txt', 'BSL-1.0.txt', 'NOTICE.txt', 'components.txt'):
        data = (licenses / name).read_bytes()
        if not data or app.read('assets/licenses/' + name) != data:
            sys.exit('Missing or changed Android license asset: ' + name)
    if (licenses / 'MIT.txt').read_bytes() != Path('LICENSE').read_bytes():
        sys.exit('MIT license mismatch')
    print('Offline Android licenses verified')

for root, base in [('portable', 'HiAi-Check-0.3.0'), ('android', 'HiAi-Check-v1.1.0-android')]:
    tracked = subprocess.check_output(['git', 'ls-files', '-z', '--', root]).decode().split('\0')
    files = [Path(p) for p in tracked if p]
    if root == 'portable':
        files += [Path(root, 'dist', f) for f in (
            'index.html', 'web.html', 'sw.js', 'manifest.webmanifest', '192.png', '512.png')]
    expected = {base + '/' + p.relative_to(root).as_posix(): p for p in files}
    with zipfile.ZipFile(Path(sys.argv[1], base + '-source.zip')) as archive:
        names = archive.namelist()
        if len(names) != len(expected) or set(names) != expected.keys():
            sys.exit('Unexpected source archive inventory for ' + root)
        for name, local in expected.items():
            if local.is_symlink() or archive.read(name) != local.read_bytes():
                sys.exit('Mismatch: ' + name)
    print(root, len(files), 'files verified')
PY
