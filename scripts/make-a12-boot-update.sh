#!/usr/bin/env bash
# Gera, sem instalar, um ZIP de recovery que atualiza somente o boot do A12.
# Execute dentro do container apos compilar bootimage.
# Uso: scripts/make-a12-boot-update.sh ROM_DE_ORIGEM ZIP_DE_SAIDA [BOOT_IMG]
set -euo pipefail
[[ $# -ge 2 && $# -le 3 ]] || { echo "Uso: $0 ROM_DE_ORIGEM ZIP_DE_SAIDA [BOOT_IMG]" >&2; exit 2; }
WORK="${A12_WORK:-/work}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"
source_rom="$1"
output_zip="$2"
boot_img="${3:-$TREE/out/target/product/a12/boot.img}"
key="$TREE/build/make/target/product/security/testkey"
staging=$(mktemp -d "$WORK/out/a12-boot-update.XXXXXX")
trap 'rm -rf -- "${staging:?}"' EXIT
mkdir -p "$(dirname "$output_zip")"
python3 - "$source_rom" "$boot_img" "$staging/unsigned.zip" "$key.x509.pem" <<'PY'
import sys
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo
source, boot_path, target, cert = map(Path, sys.argv[1:])
boot = boot_path.read_bytes()
assert boot[:8] == b'ANDROID!' and len(boot) == 33554432, 'Boot fora do formato/tamanho do A12'
with ZipFile(source) as src:
    assert src.read('META-INF/com/android/otacert').strip() == cert.read_bytes().strip(), 'Certificado diferente da ROM de origem'
    metadata = dict(line.split('=', 1) for line in src.read('META-INF/com/android/metadata').decode().splitlines() if '=' in line)
    assert metadata.get('pre-device') == 'a12', 'ROM de origem nao e do A12'
    updater = src.read('META-INF/com/google/android/update-binary')
    with ZipFile(target, 'w', compression=ZIP_DEFLATED, compresslevel=6) as out:
        binary = ZipInfo('META-INF/com/google/android/update-binary')
        binary.external_attr = 0o100755 << 16
        binary.compress_type = ZIP_DEFLATED
        out.writestr(binary, updater)
        out.writestr('META-INF/com/google/android/updater-script', '''ui_print("Galaxy A12: camera flash boot update");
assert(getprop("ro.product.device") == "a12" || getprop("ro.build.product") == "a12");
assert(package_extract_file("boot.img", "/dev/block/platform/bootdevice/by-name/boot"));
ui_print("Boot update complete.");
''')
        keys = ('ota-type', 'ota-required-cache', 'pre-device', 'post-build', 'post-build-incremental', 'post-sdk-level', 'post-security-patch-level', 'post-timestamp')
        out.writestr('META-INF/com/android/metadata', ''.join(f'{k}={metadata[k]}\n' for k in keys if k in metadata))
        out.writestr('boot.img', boot)
PY
java -Xmx512m -Djava.library.path="$TREE/out/host/linux-x86/lib64" \
  -jar "$TREE/out/host/linux-x86/framework/signapk.jar" -w \
  "$key.x509.pem" "$key.pk8" "$staging/unsigned.zip" "$output_zip"
python3 - "$output_zip" "$boot_img" "$staging" <<'PY'
import sys
from pathlib import Path
from zipfile import ZipFile
import struct
with ZipFile(sys.argv[1]) as z:
    assert z.testzip() is None
    assert z.read('boot.img') == Path(sys.argv[2]).read_bytes()
data = Path(sys.argv[1]).read_bytes()
start, magic, comment = struct.unpack('<HHH', data[-6:])
assert magic == 65535 and 6 < start <= comment
stage = Path(sys.argv[3])
(stage / 'signature.der').write_bytes(data[-start:-6])
(stage / 'signed-content.bin').write_bytes(data[:-comment-2])
print('ZIP e boot conferidos.')
PY
# Assinatura OTA whole-file (o formato usado pelo recovery), com o certificado da ROM.
openssl cms -verify -binary -inform DER -in "$staging/signature.der" \
  -content "$staging/signed-content.bin" -CAfile "$key.x509.pem" \
  -purpose any -out /dev/null
sha256sum "$output_zip"
