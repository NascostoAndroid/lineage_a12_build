#!/usr/bin/env bash
# Instala as dependencias de build do LineageOS / kernel em Ubuntu 24.04.
# Usado pela distribuicao WSL dedicada (a12-build), pelo docker/Dockerfile e pelo GitHub Actions.
# Uso: sudo scripts/setup-build-host.sh
set -euo pipefail

if [[ $EUID -ne 0 ]]; then
  echo "Execute como root (sudo)." >&2
  exit 1
fi

export DEBIAN_FRONTEND=noninteractive
apt-get update
# Lista baseada na pagina "Build for <device>" da wiki do LineageOS, adaptada ao Ubuntu 24.04
# (libncurses5 e lib32ncurses5-dev nao existem mais no 24.04; usamos as versoes 6).
apt-get install -y --no-install-recommends \
  bc bison build-essential ca-certificates ccache curl flex g++-multilib gcc-multilib \
  git git-lfs gnupg gperf imagemagick lib32readline-dev lib32z1-dev libelf-dev \
  liblz4-tool lz4 libsdl1.2-dev libssl-dev libxml2 libxml2-utils lzop pngcrush \
  rsync schedtool squashfs-tools xsltproc zip unzip zlib1g-dev \
  libncurses-dev lib32ncurses-dev \
  python3 python3-pip python3-venv python-is-python3 \
  openjdk-21-jdk-headless \
  cpio kmod device-tree-compiler android-sdk-libsparse-utils erofs-utils \
  shellcheck jq file xz-utils p7zip-full \
  binutils-aarch64-linux-gnu binutils-arm-linux-gnueabi

# Ferramenta "repo" oficial do Google (o hash e impresso para registro em documentation/porting-notes).
REPO_URL="https://storage.googleapis.com/git-repo-downloads/repo"
install -d /usr/local/bin
curl -fsSL "$REPO_URL" -o /usr/local/bin/repo
chmod a+rx /usr/local/bin/repo
echo "repo instalado: $(sha256sum /usr/local/bin/repo | cut -d' ' -f1)"
