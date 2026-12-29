# Fases 7 e 8: arvore LineageOS 22.2 e primeiro build experimental

## Resultado (22/11/2026)

`lineage-22.2-20261122-UNOFFICIAL-a12.zip` (1078 MB) compilou com `lunch lineage_a12-bp1a-userdebug`
e `m bacon`. Fica em `~/a12-work/lineage/out/target/product/a12/` (fora do Git).

**Este build NAO deve ser gravado no aparelho.** Ele valida que a arvore compila, mas:

- os blobs do vendor sao os do Galaxy Tab A7 Lite (`nhansp/proprietary_vendor_samsung_mt6765-common`,
  Android 14), nao os do A12 (Android 12). A12 e Tab A7 Lite tem camera, tela, touch, RIL e TEE diferentes;
- os tamanhos de particao vieram do A125F (lolipuru) e nao foram conferidos no PIT do A125M;
- nunca foi testado em aparelho.

| Arquivo | Tamanho | SHA-256 |
| --- | --- | --- |
| lineage-22.2-20261122-UNOFFICIAL-a12.zip | 1078 MB | `95a8c5d0a469984bf00d5b7a8db23ebb1662eb42d12aa4b79b8003e9a7f00bb6` |
| boot.img | 32 MB | `739b69828f3c2fbb4153bd2dac81f065de527e7397301ebb1a527484201b4237` |
| dtbo.img | 16 MB | `3a0c94708088246935c185c50bd6e3eb44b636e9dcd5f585bd618c57bc784a80` |
| recovery.img | 32 MB | `d06f6aeedc9a379964db9b9370531e45d74ff5673b2b7f7daf5fb14ec334957a` |
| vendor.img | 531 MB | `7686e6edf4770352cec5ff9afaa6682c6032462f6d7440b9de1b1f370b8cd7fd` |

Outras imagens: system 920 MB, system_ext 388 MB, product 487 MB, odm 2 MB, vbmeta, super_empty.

## Como reproduzir

```bash
scripts/import-samsung-oss.sh /mnt/d/Android/Downloads
scripts/build-kernel.sh
scripts/build-dtbo.sh
scripts/setup-lineage-tree.sh      # repo sync (cerca de 116 GB) + manifest local fixado + patches
scripts/build-lineage.sh           # m bacon
```

## Tempos (i5-13400, 16 threads, WSL2 com 24 GB)

- repo sync: 51 min, 116 GB.
- Primeiro build: 5h34 ate 86%; depois mais 45 min + 25 min + 34 min nas retomadas. Gargalo: CPU
  (75 a 80% de uso), depois disco (10 a 20% de espera) e memoria (swap em uso).

## Falhas corrigidas

| Falha | Causa | Correcao |
| --- | --- | --- |
| `vendor/build.prop`: `ro.sf.lcd_density` duplicado (213 e 300) | a arvore comum fixa a densidade do Tab A7 Lite | `patches/lineage/device/samsung/mt6765-common/0001-...patch`, aplicado por `setup-lineage-tree.sh` |
| `system.img`: `set_selinux_xattr ... "/keydata"` | `BOARD_ROOT_EXTRA_FOLDERS` com pastas sem rotulo SELinux | lista reduzida a efs, omr, optics, prism (keydata, keyrefuge e spu ficam pendentes) |

## Proximos passos

1. Firmware A125MUBS6CXJ1 (ZTO) para extrair os blobs do A12 com `extract-files.py` e gerar `vendor/samsung/a12`.
2. Conferir o PIT do A125M (super, dtbo, recovery).
3. Rotulos SELinux para keydata, keyrefuge e spu.
4. Fase 9 so com autorizacao explicita do dono do aparelho.

## Licoes do segundo build (22/11/2026)

- `repo sync` (inclusive `repo sync -l`) volta `device/samsung/mt6765-common` ao commit do manifest e
  desfaz os patches de `patches/lineage`. Depois de qualquer sync, rode `scripts/extract-a12-blobs.sh`.
  `scripts/build-lineage.sh` agora recusa compilar se algum patch estiver faltando.
- A analise do Soong precisa de ~24-28 GB de RAM. Com WSL em 25 GB num PC de 32 GB ela termina em
  cerca de 1h10, usando swap, e o Windows fica sem memoria nesse intervalo. Limites menores (20-22 GB)
  ou GOGC/GOMEMLIMIT deixam a analise parada no swap.
- 47 projetos Qualcomm foram retirados com `manifests/local_manifests/a12-remove-qcom.xml`; o ganho de
  memoria foi pequeno.
