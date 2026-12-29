# O que vem do firmware de fabrica, o que fica de fora e o que tem alternativa aberta

Estado de 20/12/2026. Blobs: 817 entradas na lista comum (`device/samsung/mt6765-common`, filtrada
para o A12) + 55 do aparelho (`device/samsung/a12`), todas extraidas do A125MUBS6CXJ1.

## Levado do firmware original (blobs)

| Area | O que e | Alternativa aberta hoje |
| --- | --- | --- |
| GPU (PowerVR Rogue GE8320) | EGL/GLES/Vulkan da Imagination (`libGLES_mtk`, `libsrv_um`, `libIMGegl`) e firmware | Mesa "powervr" (Vulkan, Zink para GL) existe para Rogue, mas o GE8320 nao esta na lista de GPUs suportadas e exige o driver DRM `pvr` do Linux 6.8+ (o kernel aqui e 4.19). Nao viavel por ora |
| Display | `hwcomposer.mt6765.so`, PQ (`libpq_*`), `libged`, gralloc da MTK | Sem HWC aberto para o display legado da MTK; a mainline usa DRM/KMS da MediaTek (kernel novo) |
| Camera | HAL da MediaTek (`camerahalserver`, `libmtkcam_*`, tuning por sensor `*_IdxMgr`) | Nenhuma HAL aberta para o ISP da MTK; libcamera nao suporta este ISP |
| Audio | HAL de audio MTK + amplificador SMA1303 + parametros (`GainTableParamParser`) | Sem HAL aberta; o driver do amplificador (kernel) ja e aberto |
| Radio / modem | RIL da Samsung (`libsec-ril`, `secril_config_svc`, `sehradiomanager`) + firmware do modem (`md1img`) | libsamsung-ipc/Samsung-RIL (Replicant) cobre so aparelhos Samsung antigos; nada para MTK. O firmware do modem nunca sera aberto |
| Wi-Fi / BT / GPS / FM | Pilha "connectivity" da MTK (WMT, `wmt_loader`, `mnld`, firmwares) | Drivers de kernel sao abertos; os firmwares e o `mnld` (GPS) nao |
| TEE (TEEGRIS) | Trustlets em `vendor/tee`, keymaster, gatekeeper, `tzdaemon` | Nao ha alternativa: e o ambiente seguro da Samsung. Keymaster/gatekeeper abertos (software) perdem a seguranca por hardware |
| Biometria | `libbauthserver` + trustlet do sensor Goodix | HAL do LineageOS ja e aberta; a parte no TEE nao |
| Sensores | `sensors.sensorhub.so`, `sensors.inputvirtual.so`, `sensors.grip.so` | Multihal do LineageOS e aberto; os sub-HALs do SHUB nao |
| Midia | Codecs MTK (OMX/C2, `libvcodec`) | Decodificacao por software (codec2 do AOSP) funciona, mais lenta |
| DRM | Widevine | Nenhuma; com bootloader aberto tende a cair para L3 |
| Energia/termica | `mtkpower`, perfis | HALs de energia e termica do LineageOS/Pixel (abertas) ja estao em uso |

## Deixado de fora por enquanto

- Extensoes da Samsung que so o One UI usa (`vendor.samsung.hardware.*`: radio estendido, audio,
  camera, segurança, Knox, Samsung Pay/Pass, Pasta Segura).
- Desbloqueio facial da Samsung.
- Depuracao Samsung (`SEC_DEBUG`, `SEC_ABC`), Knox NCM, DSMS.
- No kernel novo: `CONFIG_SEC_DEBUG_TSP_LOG` (log do toque) e dump do SCP do sensorhub (stubs em
  `drivers/misc/a12_compat.c`).

## O que nao da para levar

- Recursos que dependem do Knox (o bit de garantia ja foi marcado ao desbloquear): Samsung Pay,
  Pass, Pasta Segura, Health com dados protegidos.
- Widevine L1 (provavelmente cai para L3: streaming em SD).
- Apps e servicos proprietarios do One UI.

## Fontes

- Mesa PowerVR: https://docs.mesa3d.org/drivers/powervr.html
- Imagination, driver aberto: https://developer.imaginationtech.com/solutions/open-source-gpu-driver/
- Phoronix, PowerVR Vulkan 2026: https://www.phoronix.com/news/Mesa-PowerVR-Vulkan-2026
- postmarketOS, MT6765 (mainline): https://wiki.postmarketos.org/wiki/MediaTek_Helio_G35_(MT6765G)
- Replicant, Samsung-RIL / libsamsung-ipc: https://redmine.replicant.us/projects/replicant/wiki/Libsamsung-ril
- Camera MTK em LineageOS (Echo Show): https://github.com/jxlarrea/lineageos-echo-show-camera
