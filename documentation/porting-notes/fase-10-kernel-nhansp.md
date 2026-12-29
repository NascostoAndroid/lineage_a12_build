# Fase 10: suporte do A12 no kernel nhansp 4.19.325

Decisao de 19/12/2026: o kernel oficial do A12 (4.19.188) chega ao `system_server` no LineageOS 22,
mas trava na GPU (PowerVR, `PVRSRV_BridgeDispatchKM`) e no display (`cmdq_pkt_auto_release_work`).
O kernel nhansp do Galaxy Tab A7 Lite (`sources/samsung-mt6765-common/kernel`, 4.19.325, mesmo
MT6765, mesma GPU 1.13@5776728) ja roda LineageOS 22. Vamos levar a placa do A12 para ele.

## Arvore de trabalho

- Base: `sources/samsung-mt6765-common/kernel` (nhansp, clone raso). Nunca alterado.
- Trabalho: `sources/samsung-a12/kernel-nhansp-a12` (clone local da base) com os commits do porte,
  exportados como patches em `patches/kernel-nhansp-a12/` e aplicados por `scripts/build-kernel.sh`.
- Defconfig: `a12_defconfig` do kernel oficial, ajustada para o que existe na base.

## O que falta na base (73 simbolos, `logs/a12-kconfig-ausentes-no-nhansp.txt`)

| Grupo | Simbolos | Origem no kernel oficial | Prioridade |
| --- | --- | --- | --- |
| Painel | `SMCDSD_PANEL`, `SMCDSD_PANEL_A12` | `drivers/misc/mediatek/lcm/smcdsd_panel` | 1 (sem tela) |
| Toque | `TOUCHSCREEN_ILITEK_ILI9881X(_SPI)` (+ NVT ja na base?) | `drivers/input/touchscreen` | 1 |
| Carga/USB | `MUIC_*`, `PDIC_*`, `IF_CB_MANAGER`, `AFC_*`, `BATTERY_*`, `LEDS_SM5714`, `MTK_SM5714_FLASHLIGHT`, `USB_TYPEC_MANAGER_NOTIFIER`, `USE_MUIC`, `SUPPORT_HV_CTRL` | `drivers/muic`, `drivers/usb/typec`, `drivers/battery` | 1 |
| Sensores | `SHUB*` | `drivers/sensorhub` | 2 |
| Audio | `SND_SOC_SMA1303`, `SND_SOC_SAMSUNG_AUDIO` | `sound/soc/codecs` | 2 |
| Vibracao | `SEC_VIBRATOR`, `SEC_VIB_NOTIFIER`, `DC_VIBRATOR` | `drivers/vibrator/common` | 2 |
| Digital | `SENSORS_FINGERPRINT*`, `SENSORS_GW3X`, `FINGERPRINT_SECURE` | `drivers/fingerprint` | 3 |
| Grip | `SENSORS_A96T3X6*` | `drivers/sensors_lego` | 3 |
| Camera | `CAMERA_AAT_V12`, `IMGSENSOR_CUSTOM_CAMERA` | `drivers/misc/mediatek/imgsensor` | 3 |
| Debug/seguranca Samsung | `SEC_DEBUG_*`, `SEC_ABC*`, `KNOX_NCM`, `SECURITY_DSMS`, ... | varios | nao portar |

Device tree: `arch/arm64/boot/dts/mediatek/a12/` (dtbo da placa) + `mt6765.dts` e os `.dtsi`
`cust_mt6765_*`, `sensorhub_mt6765_shub.dtsi`.

## Ordem

1. Arvore de trabalho e `a12_defconfig` compilando so com o que ja existe na base.
2. Painel + toque + carga: primeiro boot com tela no recovery (o recovery usa o mesmo kernel).
3. Sensores, audio, vibracao.
4. Digital, grip, camera.
5. Boot completo do LineageOS 22 com o kernel novo.

## Estado em 19/12/2026 (noite): kernel compila

`Image.gz` (16,7 MB) compila no container e o build do proprio kernel aplica o overlay rev 07 no
`mt6765.dtb` (`dtbo_check`). O dtbo do A12 sai igual ao do kernel oficial. Unico modulo:
`mt6359-accdet.ko` (nao usado); o resto e embutido, como no A12 de fabrica.

Como recriar a arvore:

```bash
git clone --depth=1 <nhansp/android_kernel_samsung_mt6765> sources/samsung-a12/kernel-nhansp-a12
scripts/in-container.sh scripts/build-kernel.sh /work/sources/samsung-a12/kernel-nhansp-a12 a12_defconfig
scripts/in-container.sh scripts/build-dtbo.sh /work/sources/samsung-a12/kernel-nhansp-a12 /work/out/kernel-kernel-nhansp-a12-a12
scripts/in-container.sh bash -c 'KSRC=/work/sources/samsung-a12/kernel-nhansp-a12 KOUT=/work/out/kernel-kernel-nhansp-a12-a12 scripts/setup-lineage-tree.sh --no-sync && scripts/build-lineage.sh'
```

`build-kernel.sh` aplica `patches/kernel-nhansp-a12/*.patch` (19 commits, base 90c3c5636).

Decisoes do porte:
- `a12_defconfig` = `gta7lite_defconfig` (nucleo, display, GPU, CMDQ e USB da arvore) + opcoes de
  placa do A12. MTK charger desligado; pilha de bateria Samsung (sm5714) como no A12.
- Vieram do A12 inteiros: drivers LEGO (bateria, muic, pdic, typec manager, sensorhub, grip,
  digital, vibracao), `smcdsd_panel`, toque ili9881x e nt36525, `imgsensor`, `cam_cal`,
  `sound/soc/mediatek`, `lcm`, `leds`, `flashlight`, `power_supply` (nucleo), `spu_verify`,
  `evdev.c` (so o input booster) e a device tree.
- Ficaram da arvore do Tab: display (`video`), CMDQ, GPU, USB e o resto do nucleo MTK.
- `drivers/misc/a12_compat.c`: funcoes fracas para ganchos do A03s (hs03s) chamados sem guarda.

## 20/12/2026: primeiro boot completo com o kernel nhansp

- Tela preta apos o logo: o driver PVR do kernel recusava as bibliotecas de GPU do A12
  (`PVRSRV_ERROR_HANDLE_INDEX_OUT_OF_RANGE`). Solucao: secao `# Display` inteira do Tab A7 Lite
  (130 blobs, hashes fixos; `gen-a12-blob-lists.sh`, `TAB_SECTIONS`).
- Travamento no logo do LineageOS (rcu stall em `cmdq_pkt_auto_release_work`, BootAnimation preso
  na GPU): `vendor.debug.hwc.bypassMDP=1` contorna. Com isso `sys.boot_completed=1` em ~60 s
  (SurfaceFlinger "Boot is finished"). Pendente: corrigir o caminho MDP/CMDQ e tirar o bypass.

## 20/12/2026 (tarde): toque, USB, Wi-Fi, RIL e o travamento da tela

- Bootloader so aceita o dtbo assinado de fabrica ("SECURE CHECK FAIL: dtbo"; particao protegida contra
  escrita fora do download mode). O dtb base do boot.img leva os ajustes (pad-select do spi4) e o dtbo de
  fabrica e aplicado por cima; o dtb com overlay embutido (.merge) passa do limite do LK.
- Toque: spi-mt65xx sem pad select no MT6765 (como o A12), firmware do toque/grip embutido no kernel,
  drivers ignoram enable_sysinput_enabled (o LineageOS nao escreve em /sys/class/sec/tsp/enabled).
- USB: usb_notifier.c do A12 (MUIC/PDIC) e CABLE_TYPE_NOTIFIER desligado.
- Wi-Fi/BT: firmware connsys do A12 (1c_1, tambem com nome 1_1) e NVRAM padrao /vendor/firmware/WIFI.
- RIL: init.vendor.rilchip.rc do A12 + manifest_ril.xml/framework_compatibility_matrix.xml do aparelho.
- Travamento ao desligar/ligar a tela: kernel BUG em smcdsd_board.c:751 (regulator gpio_lcd_rst ausente).
  Causa: CONFIG_REGULATOR_FIXED_VOLTAGE desligado no defconfig do Tab. Capturado com logcat ao vivo.
- Pendente: camera (provider da Samsung), som em uso real, sensores.

## Pendencias anotadas (20/12/2026 noite)

- Proximidade na ligacao (ROM sem o fix do sec_cmd ainda): ao aproximar o rosto a tela apagou e depois
  ficou piscando (apaga/acende) ate encerrar a chamada. Verificar com o fix do sec_cmd (a12_compat) se o
  "ear_detect" do NVT para de oscilar; se continuar, olhar o HoverProximity (sensors.inputvirtual) e o
  evento do sec_touchproximity (debounce).
- Dados no slot 2: setPreferredDataModem(1) expira (INTERNAL_ERR) no libsec-ril.
- Camera: provider Samsung sobe com 3 cameras; abrir aborta em Thread::run (libutils). Testando
  libutils-v32 no executavel, nas libmtkcam* e no camera.mt6765.so.
