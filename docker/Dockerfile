# Ambiente de build reprodutivel para o projeto GalaxyA12-LineageOS.
# Mesmo script da distribuicao WSL a12-build e do GitHub Actions: scripts/setup-build-host.sh
#
# Build:  docker build -f docker/Dockerfile -t a12-build .
# Uso:    docker run --rm -it -v "$PWD:/project" -v a12-work:/work a12-build
FROM ubuntu:24.04

COPY scripts/setup-build-host.sh /tmp/setup-build-host.sh
RUN bash /tmp/setup-build-host.sh && rm -rf /var/lib/apt/lists/* /tmp/setup-build-host.sh

# Mesmo UID/GID do dono da arvore no host, para os arquivos de /work continuarem dele
ARG UID=1000
ARG GID=1000
RUN (userdel -r ubuntu 2>/dev/null || true) \
 && groupadd -g "$GID" builder && useradd -m -u "$UID" -g "$GID" -s /bin/bash builder
USER builder
ENV A12_WORK=/work \
    USE_CCACHE=1 \
    CCACHE_DIR=/work/ccache
WORKDIR /project
CMD ["bash"]
