#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Build isolated, non-production 0+50 concurrency diagnostics in Docker.
Needs a pulled copy of the installed stock HAL. Never edits vendor/source originals.
"""
from pathlib import Path
import json,subprocess,struct,re,hashlib,os
assert Path('/.dockerenv').exists(), 'Run inside Docker'
work=Path(os.environ.get('A12_WORK','/work'));tree=work/'lineage'
project=Path(__file__).resolve().parents[2]
out=work/'out/camera-fusion/concurrency-test';out.mkdir(parents=True,exist_ok=True)
original=out/'stock-installed.so';data=bytearray(original.read_bytes())
symbol='_ZNK5NSCam23CameraDeviceManagerImpl29onGetMaxNumOfMultiOpenCamerasEv'
readelf=tree/'prebuilts/clang/host/linux-x86/clang-r536225/bin/llvm-readelf'
symbols=subprocess.check_output([str(readelf),'-sW',str(original)],text=True)
lines=[line for line in symbols.splitlines() if line.split() and line.split()[-1]==symbol]
assert lines,'Missing expected camera manager symbol'
address=int(lines[0].split()[1],16)
assert data[:6]==b'\x7fELF\x02\x01','Expected AArch64 little-endian ELF64'
phoff=struct.unpack_from('<Q',data,32)[0];entry,count=struct.unpack_from('<HH',data,54)
offset=None
for i in range(count):
 fields=struct.unpack_from('<IIQQQQQQ',data,phoff+i*entry)
 if fields[0]==1 and fields[3]<=address<fields[3]+fields[5]:offset=fields[2]+address-fields[3];break
assert offset is not None
assert data[offset:offset+8]==bytes.fromhex('20008052c0035fd6'),'Unexpected routine; refusing to patch'
data[offset:offset+4]=bytes.fromhex('40008052')
patched=out/'camera.mt6765.stock.probe.so';patched.write_bytes(data)
audit={'symbol':symbol,'file_offset':offset,'original_sha256':hashlib.sha256(original.read_bytes()).hexdigest(),'probe_sha256':hashlib.sha256(data).hexdigest(),'change':'camera-open limit 1 to 2; diagnostic only'}
(out/'stock-probe-audit.json').write_text(json.dumps(audit,indent=2))
source=(project/'device/samsung/a12/camera/camera_module.c').read_text()
source=source.replace('static camera_module_t *stock;', 'static camera_module_t *stock;\nstatic char *diagnostic_conflicts[2][MAX_CAMERAS];')
needle='    pthread_mutex_lock(&metadata_lock);\n    if (!cached[id])'
replacement="""    // DIAGNOSTIC ONLY: permit testing 0+50, keep every other exclusion.
    if (id == 0 || id == 50) {
        pthread_mutex_lock(&metadata_lock);
        size_t count = 0;
        int slot = id == 0 ? 0 : 1;
        const char *partner = id == 0 ? "50" : "0";
        for (size_t i = 0; i < info->conflicting_devices_length && count < MAX_CAMERAS; i++) {
            char *other = info->conflicting_devices[i];
            if (strcmp(other, partner)) diagnostic_conflicts[slot][count++] = other;
        }
        info->resource_cost = 50;
        info->conflicting_devices = diagnostic_conflicts[slot];
        info->conflicting_devices_length = count;
        __android_log_print(ANDROID_LOG_WARN, TAG, "DIAGNOSTIC ONLY: camera %d test cost 50", id);
        pthread_mutex_unlock(&metadata_lock);
    }
    pthread_mutex_lock(&metadata_lock);
    if (!cached[id])"""
assert source.count(needle)==1
source=source.replace(needle,replacement)
probe_source=out/'camera_module_probe.c';probe_source.write_text(source)
commands=subprocess.check_output(['prebuilts/build-tools/linux-x86/bin/ninja','-f','out/combined-lineage_a12.ninja','-t','commands','camera.a12'],cwd=tree,text=True).splitlines()
compile=[line for line in commands if 'camera_module.c' in line and ' -c ' in line];assert len(compile)==1
link=[line for line in commands if 'clang' in line and ' -shared ' in line and 'camera.a12' in line and '.so.rsp' in line];assert len(link)==1
command=compile[0]
obj=re.search(r' -o (\S+)',command)[1]
probe_object=str(out/'camera_module_probe.o')
command=command.replace(obj,probe_object).replace('device/samsung/a12/camera/camera_module.c',str(probe_source))
subprocess.run(command,cwd=tree,shell=True,check=True)
command=link[0];rsp=re.search(r'@(\S+)',command)[1]
newrsp=out/'link.rsp';newrsp.write_text((tree/rsp).read_text().replace(obj,probe_object))
output=re.search(r' -o (\S+)',command)[1]
command=command.replace('@'+rsp,'@'+str(newrsp)).replace(' -o '+output,' -o '+str(out/'camera.mt6765.probe.so'))
subprocess.run(command,cwd=tree,shell=True,check=True)
print('DIAGNOSTIC_BUILD_PASS',json.dumps(audit))
