# Fases 0 e 1: ambiente e coleta

## 21/11/2026

- Plano aprovado pelo autor.
- Distribuicao WSL dedicada `a12-build` importada em `D:\WSL\a12-build` a partir da imagem oficial
  `ubuntu-24.04.5-wsl-amd64.wsl` (SHA-256 `bb415d824822c4b878125729af451a5d18fb13d1cf5cbed9a7393ad64ac6039e`,
  conferido contra https://releases.ubuntu.com/24.04/SHA256SUMS). O Ubuntu que ja existia no
  computador nao foi alterado.
- `%USERPROFILE%\.wslconfig` criado: 24 GB de RAM, 16 processadores, 32 GB de swap em `D:\WSL\swap.vhdx`.
- `/etc/wsl.conf` da `a12-build`: systemd ativo, usuario padrao `builder`, PATH do Windows desligado.
- Leitura do aparelho via adb (somente leitura): ver `documentation/hardware/sm-a125m-adb-2026-11-21.md`.
- Fontes selecionadas e fixadas em `manifests/sources.tsv`; lock em `manifests/sources.lock.md`.

## Pendentes

- Kernel oficial SM-A125M A125MUBS6CXJ1 no Samsung Open Source Release Center (download exige aceitar
  os termos do site; feito pelo autor).
- Firmware original A125MUBS6CXJ1 / ZTO para extrair blobs (Fase 4).

## Pacote Samsung Open Source recebido (21/11/2026)

- Arquivo: `SM-A125M_LATIN_QQ_Opensource.zip`, 209.006.742 bytes,
  SHA-256 `c5d892e11676da59f2cfc6210f146b9ff9445e232b76f4bba15764ad596b648c`.
- Conteudo: `Kernel.tar.gz`, `Platform.tar.gz`, `README_Kernel.txt`, `README_Platform.txt`.
- E o pacote de **Android 10 (QQ)**: kernel 4.9.190, `a12_defconfig`, toolchain gcc 4.9 + clang r353983c.
  Nao corresponde ao firmware do aparelho (A125MUBS6CXJ1, Android 12, kernel 4.19.188).
- Extraido fora do Git em `~/a12-work/samsung-oss/SM-A125M_LATIN_QQ/` (975 MB). Fica como referencia
  historica; ainda falta o pacote Android 12 (SS) correspondente ao A125MUBS6CXJ1.

## Kernel oficial Android 12 (21/11/2026)

- Recebido `SM-A125M.zip` (603.532.210 bytes, SHA-256 `429e9c7d3a4d1fd52b4df52df6450987e0a90a8fc14ed56c24ae9da7351fdb74`),
  que contem os dois pacotes oficiais (pacote completo e atualizacao A125MUBS6CXJ1).
- Importado com `scripts/import-samsung-oss.sh` em `~/a12-work/sources/samsung-a12/kernel-oss-A125M`;
  a importacao foi repetida do zero e gerou a mesma arvore Git.
- Compilado com `scripts/build-kernel.sh`. Detalhes em `documentation/compatibility/kernels.md`.
- Pacotes de build adicionados ao setup: `binutils-aarch64-linux-gnu`, `binutils-arm-linux-gnueabi`.
