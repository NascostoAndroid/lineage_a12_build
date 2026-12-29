#!/system/bin/sh
# SPDX-License-Identifier: Apache-2.0
# Temporary diagnostic only. Always restores original mounts/services within 100s.
set -eu
[ "$(id -u)" = 0 ] || exit 1
probe=/data/local/tmp/a12-concurrency-test
adapter=/vendor/lib64/hw/camera.mt6765.so
stock=/vendor/lib64/hw/camera.mt6765.stock.so
[ -f "$probe/camera.mt6765.probe.so" ] && [ -f "$probe/camera.mt6765.stock.probe.so" ] || exit 1
if grep -q " $adapter " /proc/mounts || grep -q " $stock " /proc/mounts; then
 echo 'ABORT: existing camera bind mount';exit 1
fi
mounted_adapter=0
mounted_stock=0
stop_camera() {
 stop cameraserver
 stop sec-camera-provider-4-0
 sleep 1
}
rollback() {
 trap - EXIT HUP INT TERM
 stop_camera
 if [ "$mounted_adapter" = 1 ]; then umount "$adapter";fi
 if [ "$mounted_stock" = 1 ]; then umount "$stock";fi
 start sec-camera-provider-4-0
 start cameraserver
 echo RESTORED
}
trap rollback EXIT HUP INT TERM
rm -f "$probe/end"
stop_camera
chcon u:object_r:vendor_file:s0 "$probe/camera.mt6765.probe.so" "$probe/camera.mt6765.stock.probe.so"
mount --bind "$probe/camera.mt6765.stock.probe.so" "$stock"
mounted_stock=1
mount --bind "$probe/camera.mt6765.probe.so" "$adapter"
mounted_adapter=1
start sec-camera-provider-4-0
start cameraserver
echo READY
for attempt in $(seq 1 90); do
 [ -f "$probe/end" ] && break
 sleep 1
done
