# Fase 2 (inicio): comparacao dos kernels

Analise de 21/11/2026 sobre os clones fixados em `manifests/sources.lock.md`. Reproduzivel lendo os
arquivos citados em cada clone.

## Conclusao

O caminho mais curto e levar o suporte do A12 (DTS, defconfig e drivers Samsung que faltam) para o
kernel `nhansp/android_kernel_samsung_mt6765` (4.19.325), que ja roda LineageOS 22.2 em outros
Samsung MT6765 (A03s, A04e, M04, Tab A7 Lite). O kernel do OPPO A5s (4.9.77) usa outra geracao da
BSP MediaTek e serve so para consulta pontual de drivers.

## Kernel oficial SM-A125M (atualizado em 21/11/2026)

O codigo oficial da Samsung para o firmware do aparelho foi obtido e **compila** com o mesmo
toolchain que gerou o kernel do telefone.

| Item | Valor |
| --- | --- |
| Pacotes | `SM-A125M_12_Opensource.zip` (base A125MUBU4CVL3) + `SM-A125M_12_Opensource_A125MUBS6CXJ1_A125MUBS6CXJ2.zip` |
| Reconstrucao | `scripts/import-samsung-oss.sh` confere os SHA-256 e gera sempre os mesmos commits: `8588364` (tag A125MUBU4CVL3) e `449db4c` (tag A125MUBS6CXJ1), arvore `81d8d6c75cee` |
| Atualizacao CXJ1 | 144 arquivos: driver GPU `gpu_rgx/m1.13ED5776728`, ged, usb notify/gadget, mm, net (unix, ipv4, ipv6, xfrm), ext4, mmc, mtk-vcu, som USB. Sao correcoes de seguranca, nao mudam a configuracao |
| Versao | Linux 4.19.188 |
| Toolchain | clang r383902 (11.0.1, `b397f81060ce`) + LLD 11.0.1, baixado do AOSP com SHA-256 fixo |
| Comando | `scripts/build-kernel.sh` (padrao: kernel oficial, `a12_defconfig`) |
| Resultado | `Image` 33 MB, `Image.gz` 15 MB, 9 modulos, em cerca de 3 min (16 threads) |
| Assinatura do binario | `Linux version 4.19.188-g449db4c... (Android (6443078 based on r383902) clang version 11.0.1 ... LLD 11.0.1 ...)`, igual a do aparelho exceto o sufixo da versao e o host |

Observacoes:

- **dtbo da placa:** `scripts/build-dtbo.sh` compila as 6 overlays `a12_eur_open_w00_r{00,01,03,04,06,07}.dts`
  (clang -E + dtc do kernel) e monta o `dtbo.img` com o `mkdtboimg.py` do AOSP (android-12.0.0_r1,
  hash fixo). As 6 entradas saem **identicas byte a byte** as do `dtbo.img` de fabrica guardado em
  `lolipuru/android_device_samsung_a12/prebuilts`; a imagem inteira so difere no preenchimento com zeros
  no final (o mkdtboimg completa a pagina de 2048 bytes). Faixas de revisao da placa (custom0..custom1):
  r00 0-0, r01 1-2, r03 3-3, r04 4-5, r06 6-6, r07 7-32.
- O build do kernel gera so o `mt6765.dtb` do SoC. As DTS da placa (`arch/arm64/boot/dts/samsung/a12/`, revisoes
  r00 a r07, e as variantes `kor_single`) nao tem Makefile no pacote: a Samsung gera o `dtbo.img` fora
  do kernel. Compilar essas DTS e a primeira tarefa da Fase 3.
- O kernel edward0181 (A125F) nao compila com o clang da Samsung: usa flags Polly de outro clang.
  O physwizz (A125M, 4.19.127) compila e e o padrao do workflow do GitHub Actions enquanto o kernel
  oficial nao estiver num repositorio remoto.

## Versoes e organizacao

| Kernel | Versao | Defconfigs relevantes | DTS do aparelho | Driver GPU | Drivers Samsung |
| --- | --- | --- | --- | --- | --- |
| physwizz/A125M (codigo Samsung A125M) | 4.19.127 | `a12_00_defconfig`, `a12_defconfig` | `arch/arm64/boot/dts/samsung/a12/` (revisoes r00 a r07) | `drivers/gpu/mediatek/gpu_rgx` | battery, muic, samsung, sensorhub, security/samsung |
| edward0181/SM-A125F-SS (Android 12) | 4.19.188 (mesma do aparelho) | `a12_00_defconfig`, `a12_defconfig` | mesmo diretorio `a12/` + `display_lcd_a12u_common.dtsi` | `drivers/gpu/mediatek/gpu_rgx` | battery, muic, samsung, sensorhub, security/samsung |
| nhansp/kernel_samsung_mt6765 (LineageOS 22.2) | 4.19.325 | gta7lite, hs03s (A03s), hs04 (A04e) | a03s, a04e, m04, gta7lite; **sem a12** | `drivers/gpu/mediatek/gpu_rgx` | battery, samsung, security/samsung; **sem sensorhub e muic** |
| LineageOS/kernel_motorola_mt6765 (oficial) | 4.19.325 | `k65v1_64_bsp_defconfig` + overlays Motorola | overlays `mt6765-*` Motorola | `drivers/gpu/mediatek/gpu_rgx` | nenhum |
| oppo-source/A5S-8.1 (OPPO A5s) | 4.9.77 | `oppo6765_18121_defconfig` | `mediatek/mt6765.dts` + `cust_mt6765_msdc.dtsi` | `drivers/misc/mediatek/gpu/gpu_rgx` (layout antigo) | nenhum |

O firmware do aparelho roda 4.19.188, a mesma versao do kernel edward0181. O codigo oficial do
A125MUBS6CXJ1 (Samsung Open Source) continua sendo a referencia final.

## Hardware declarado no `a12_00_defconfig` (edward0181, 4.19.188)

| Area | Configuracao | Observacao |
| --- | --- | --- |
| Projeto MediaTek | `CONFIG_ARCH_MTK_PROJECT="k65v1_64_bsp_titan_rat"` | Mesmo projeto base que existe no kernel nhansp |
| GPU | `CONFIG_MTK_GPU_VERSION="rgx doma m1.11ED5425693"` | Versao do driver PowerVR precisa casar com os blobs do vendor |
| Cameras | s5kgm2, s5k2p6, sr846d, s5k4hayx, gc5035, gc02m1b (mono), gc02m1 | Varias opcoes por fornecedor; o A125M real precisa ser identificado |
| Display | `CONFIG_CUSTOM_KERNEL_LCM="smcdsd_panel"` | Driver de painel Samsung |
| Touch | Ilitek ILI9881X (SPI), Novatek NT36xxx (SPI) | Dois fornecedores possiveis |
| Carregador / USB | MUIC SM5714, `BATTERY_SAMSUNG_LEGO_STYLE`, AFC (carga rapida Samsung) | Faltam no kernel nhansp (`drivers/muic`) |
| Audio | Amplificador SMA1303, `SND_SOC_SAMSUNG_AUDIO`, accdet MT6357 | A conferir no kernel nhansp |
| Sensores | `drivers/sensorhub` (Samsung) | Falta no kernel nhansp; liga com a proximidade virtual vista no aparelho |
| Seguranca Samsung | DEFEX ligado; FIVE e PROCA desligados | Recursos Samsung que podem ser desligados num build LineageOS |

## Classificacao

| Componente | Classificacao |
| --- | --- |
| Base 4.19 MediaTek (k65v1 titan_rat) | Reutilizavel (presente em nhansp e no codigo A12) |
| Driver GPU `gpu_rgx` | Adaptavel (mesma arvore; versao do driver x blobs a conferir) |
| DTS `samsung/a12/*` | Exclusivo do Samsung, a portar para o kernel nhansp |
| MUIC SM5714, bateria Samsung | Exclusivo do Samsung, a portar |
| sensorhub | Exclusivo do Samsung, a portar |
| Cameras e painel | Exclusivo do Samsung; Desconhecido qual combinacao o A125M usa |
| Kernel OPPO A5s | Exclusivo do OPPO (4.9, layout antigo): so consulta |

## Proximos passos

1. ~~Obter e compilar o codigo oficial SM-A125M A125MUBS6CXJ1.~~ Feito.
2. Identificar a revisao da placa do A125M (qual `a12_eur_open_w00_rXX.dts`) e os sensores de camera
   e o painel instalados.
3. Gerar o diff `samsung/a12` + muic + sensorhub contra o kernel nhansp e estimar o esforco do port.
4. Montar o workflow do GitHub Actions que compila o kernel resultante.
