# LineageOS A12 build system

Public build scripts, Docker configuration, patches and manifests for reproducible
LineageOS 22.2 builds for the Samsung Galaxy A12 SM-A125M (`a12`, MediaTek MT6765).

## Repositories

The Android source tree is assembled with `repo` from the public manifest:

- `NascostoAndroid/android_manifest_a12`
- `NascostoAndroid/android_device_samsung_a12`
- `NascostoAndroid/android_kernel_samsung_mt6765`
- `NascostoAndroid/android_vendor_samsung_a12` (private)

This repository does not contain the full LineageOS checkout, build output, cache,
firmware dumps, or external APKs.

## Build

Use the supplied Docker image and scripts. The private vendor repository must be
authenticated in the build environment; credentials are never stored in this tree.

```bash
docker build -f docker/Dockerfile -t a12-lineage-build .
scripts/setup-lineage-tree.sh
scripts/build-lineage.sh
```

The setup script synchronizes the manifest, builds the shallow-cloned kernel from
`kernel/samsung/mt6765`, and stages the signed DTBO before the Android build.

The scripts download or verify pinned tools and sources. The signed A125M DTBO is
provided by the private vendor repository. If it is unavailable, the build can use
an explicitly supplied stock firmware path through `A12_STOCK_DTBO`.

## Scope

The patches and scripts in this repository are the project changes. Upstream source
repositories retain their own history and licenses. Proprietary binaries remain in
the private vendor repository and are not redistributed here.
