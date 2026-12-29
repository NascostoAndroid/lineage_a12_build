> Continuacao: [sensores e resolucoes, fase 12](fase-12-camera-sensores-resolucoes.md).

# Camera do Galaxy A12 no LineageOS 22.2

## 20/12/2026: correcao da ABI e do driver ISP

O handoff registrou dois bloqueios: abort em `Thread::run` e, depois de usar `libutils-v32`, perda de conclusoes do pass1 com travamento do aparelho.

As correcoes que existiam apenas nos bind mounts agora estao na extracao:

- `device/samsung/a12/extract-files.py`: provider Samsung, `hw/camera.mt6765.so` e `libmtkcam_device3_legacy.so` usam `libutils-v32.so`.
- Patch `0009` de `mt6765-common`: as 55 bibliotecas `libmtkcam*` da lista comum que dependem de `libutils.so` usam `libutils-v32.so`. A lista foi conferida com `readelf -d` nos arquivos originais do dump.
- As quatro dependencias carregadas por `dlopen` ja estavam em `blobs-a12-camera.txt`; a lista gerada `proprietary-files.txt` foi atualizada pela extracao.

O ISP MT6765 do Tab adicionou `ISP_SET_VIR_CQCNT` e condiciona `wake_up_interruptible(...ISP_WAITQ_HEAD_IRQ_SOF)` a igualdade entre o contador fisico e o virtual. O driver original do A12 acorda a HAL incondicionalmente. O pstore do travamento registra `CAMA PHY cqcnt:1 != VIR cqcnt:0` e perdas de pass1. Isso e evidencia de incompatibilidade; sua relacao com o travamento completo precisa ser validada no aparelho.

O patch `0041` do kernel restaura apenas `cameraisp/src/mt6765/camera_isp.c` e `inc/camera_isp.h` do codigo original A125M. Isso tambem restaura a numeracao dos ioctls e o tratamento do wakelock. Os drivers compartilhados de display, SMI e M4U continuam os atuais.

Validacao inicial: kernel e dtbo compilaram; extracao terminou sem erros; `readelf` confirmou `libutils-v32.so` no provider e nas bibliotecas corrigidas; o prebuilt foi comparado com o kernel compilado. A primeira ROM compilou com sucesso (15:01), foi verificada e instalada por sideload. O kernel em uso nessa instalacao e `7fa0cf23d554`.

O teste em `scripts/camera-probe/` exige 100 buffers YUV e um JPEG por camera, pela API Camera2. Complementa a verificacao manual no Aperture.

## Testes da primeira ROM e firmware CCU (ao vivo)

A primeira ROM esta em `/work/flash/lineage-22.2-20261220-camera-isp-a12.zip`, SHA-256 `f443efec9ade5a8cdab64ebcf2dc116be185a8f386f01fa2d42afc8b057b77e3`.

- IDs 0 e 1: 100 buffers YUV e um JPEG 1920x1080 decodificavel por camera. O usuario confirmou previa funcional na frontal e traseira no Aperture. A primeira foto escura estava com a lente tapada, confirmado pelo usuario.
- O ID 2 tambem e frontal (SR846D, modo de recorte 2640x1980), nao a ultra-angular. Na primeira tentativa ele entregou JPEG e depois congelou o aparelho. Logs preservados em `logs/device/camera-codex/crash-id2`.
- O firmware CCU do A12 nao inicializava com o driver nhansp. A HAL entregava `SENSOR_TIMESTAMP` relativo ao inicio da sessao (ex.: 71694000 ns quando o relogio do sistema estava em 620835967497 ns). O gravador descartava os quadros e `MediaRecorder.stop()` falhava com -1007.
- Teste por bind mount do arquivo original, sem modificacoes, `HEAD:proprietary/vendor/firmware/lib3a.ccu` de `vendor/samsung/mt6765-common` (nhansp): a CCU iniciou e os timestamps passaram a corresponder ao relogio do sistema.
- Com esse firmware ao vivo: H.264 1280x720 na principal (5650 ms) e frontal (5672 ms), ambos com quadro decodificado. O ID 2 passou no teste de 100 buffers YUV + JPEG sem travamento e em H.264 1280x720 (5605 ms), com quadro decodificado. A principal tambem passou em JPEG 4000x3000 (12 MP, 7024024 bytes), e a frontal em JPEG 3264x2448 (8 MP, 2355299 bytes).
- `scripts/gen-a12-blob-lists.sh` agora preserva esse firmware do Tab por hash fixo (`TAB_FILES`), assim como ja fazia para a pilha de display.

Os relatorios e arquivos de teste estao em `logs/device/camera-codex/`. O APK de teste e instalado com `--no-incremental`. Apos reboot, `run-as` pode dizer "unknown package" e `am start` retornar Error type 3 enquanto o usuario esta `RUNNING_LOCKED`, mesmo com o APK instalado. Isso foi confirmado pelo `dumpsys user` na instalacao final; aguarde o desbloqueio normal da tela antes dos testes. Nao confundir esse estado com perda do APK. Use `adb shell sync` apos salvar resultados.

## Flash SM5714

O usuario confirmou que o flash nao acendia. Embora `a12_defconfig` solicitasse `LEDS_SM5714` e `MTK_SM5714_FLASHLIGHT`, o arquivo `drivers/leds/leds-sm5714-fled.c` e suas entradas de Kconfig/Makefile estavam ausentes. Kconfig descartava as opcoes. A HAL registrava `Find no flashlight device` e falha de ioctl type/ct (1,1).

O patch `0042` importa o driver LED original e seu header SM5714 correspondente (campo `factory_current` e assinatura de `sm5714_fled_mode_ctrl` com brilho). O kernel `cad5c113d` compilou, com ambos os simbolos agora em `y`.

A compilacao intermediaria `a12-camera-rom-flash` ainda continha o firmware CCU antigo. O build `a12-camera-rom-final` foi executado em seguida com o blob correto e o mesmo BUILD_DATETIME. O firmware foi conferido tanto no staging vendor como em `target_files/VENDOR` antes de validar e instalar o ZIP final.

ROM intermediaria validada: `/work/flash/lineage-22.2-20261220-camera-ccu-flash-a12.zip`, SHA-256 `acbabdbe6be02bf3135f04c13d8a225bd8687a3d42ecab6b18a2d4bb86aac59c`. Sideload concluido com sucesso, preservando os dados. No aparelho, kernel `4.19.325-gcad5c113d491`, firmware CCU SHA-1 `72e8ad55168f980086de24a76e59b4d58dd9af34` e `/sys/class/camera/flash` presente. Apos o desbloqueio normal da tela, a lanterna passou pelo CameraManager/TorchCallback e o usuario confirmou o LED aceso. A API foi desligada automaticamente apos 2,5 segundos.

Ultra-angular, macro e profundidade ainda nao foram validadas; os tres IDs publicos atuais nao representam tres sensores fisicos distintos.

O probe inclui `getHighResolutionOutputSizes(JPEG)` ao selecionar a resolucao. Sem isso, o tamanho 3264x2448 da frontal nao aparecia em `getOutputSizes(JPEG)` e o teste caia para 320x240; o relatorio `STREAMS` permitiu identificar e corrigir essa limitacao do diagnostico.


## Validacao da ROM instalada (sem bind mounts)

- Kernel em execucao: `4.19.325-gcad5c113d491` (#24).
- Firmware CCU instalado: SHA-1 `72e8ad55168f980086de24a76e59b4d58dd9af34`; nao ha bind mount sobre esse arquivo.
- Lanterna Camera2: `TORCH_STATE true` e `RESULT PASS mode=torch`, com confirmacao visual do usuario.
- Principal: 100 buffers YUV e JPEG 4000x3000, 6535416 bytes, decodificado; H.264 1280x720, 5641 ms, 2853222 bytes, quadro decodificado.
- Frontal: 100 buffers YUV e JPEG 3264x2448, 2775964 bytes, decodificado; H.264 1280x720, 5516 ms, 2829375 bytes, quadro decodificado.
- Relatorios: `logs/device/camera-codex/final-*`. O teste de video e sem audio.
- A lanterna funcionou, mas o disparo durante fotos ainda exigiu a ponte de plataforma descrita abaixo.

Esses resultados correspondem ao kernel `cad5c113d`. A validacao da ponte permanente esta registrada abaixo. Nenhum push remoto foi feito.


## Ponte permanente do flash e pacote definitivo

O driver LED corrigiu a lanterna, mas a ponte `flashlights-sm5714` nao tinha dispositivo de plataforma no DT. A HAL ainda recebia EINVAL nos ioctls do flash de foto. Um modulo temporario registrando os mesmos dados do driver original (type=0, ct=0, part=0, channel=1, decouple=0) confirmou a solucao: o usuario viu o disparo na foto e testou video com iluminacao no Aperture.

O patch `0043` registra `mediatek,flashlights_sm5714` no DT base, com filho `channel@1`, sem label. A ausencia de label preserva a numeracao de todos os phandles usados pelo overlay de fabrica. O DTB decompilado foi comparado: somente esse novo no foi acrescentado. O DTBO assinado de fabrica foi preservado.

- Kernel permanente: `4.19.325-gd35f4dfd803d`, build #26.
- `/sys/bus/platform/devices/flashlights_sm5714` ligado ao driver; `of_node` aponta para `/sys/firmware/devicetree/base/flashlights_sm5714`.
- Nenhum modulo auxiliar carregado; o arquivo temporario do modulo foi removido. Firmware CCU correto, sem bind mount.
- ROM completa: `/work/flash/lineage-22.2-20261220-camera-final-a12.zip`.
- SHA-256: `3ef53a88aa014368f66665ca500049c5ecfcaad5b2a7214adb22855604e63a15`.
- ZIP completo compilado e validado (CRC, boot com kernel/DTB esperado e CCU correto). O aparelho recebeu seus componentes em duas instalacoes completas anteriores e uma atualizacao somente de boot; nao foi necessario instalar novamente a ROM completa.
- Atualizacao pequena instalada: `/work/flash/a12-camera-flash-boot-20261220.zip`, SHA-256 `b4041997703a9f7862b52ff2e8be8673da881c24de882d2b90266f5b7e08a586`.
- `scripts/make-a12-boot-update.sh` gera esse formato com update-binary da ROM correspondente, assert de dispositivo a12 e escrita apenas em boot. Assinatura OTA normal usando a chave existente da build; verificacao whole-file CMS e instalacao no recovery bem-sucedidas.
- `setup-lineage-tree.sh` agora preserva mtime de APKs e Android.bp identicos. Isso evita refazer a analise Soong por uma copia sem mudanca; a recompilacao de boot seguinte executou somente quatro alvos Ninja.

### Abertura do Aperture depois do ultimo reboot

Durante as tentativas iniciais havia keyguard ativo. Depois do desbloqueio, o processo antigo do Aperture passou a fechar com CAMERA_DISABLED (CameraX codigo 5). O CameraService registrou permissao soft-denied, uid ativo e privacy=false; nao era prova de regressao na HAL. Nao havia administrador do dispositivo e a permissao CAMERA continuava concedida.

Sem alterar AppOps, privacidade ou permissoes, executar `am force-stop org.lineageos.aperture` e abrir normalmente a atividade `.CameraLauncher` resolveu. O novo processo conectou ao ID 0, entregou quadros e permaneceu aberto. O usuario confirmou novamente o disparo de flash e a previa acompanhando o movimento, agora no kernel permanente. A causa exata da negacao transitoria no processo anterior nao foi estabelecida; repetir esse diagnostico se voltar a ocorrer.

Relatorios finais no kernel permanente: `logs/device/camera-codex/permanent-*`. Ultra-angular, macro e profundidade continuam sem validacao; nao afirmar funcionamento de todos os sensores nem captura de 48 MP. A principal foi validada em 12 MP e a frontal em 8 MP.

Teste adicional de foto no kernel permanente: principal 4000x3000 (6654349 bytes) e frontal 3264x2448 (2503082 bytes), ambas com JPEG decodificavel e 100 buffers YUV. Video principal 1280x720, 5641 ms, 2851109 bytes, quadro decodificado. Relatorios `permanent-camera-0.txt`, `permanent-camera-1.txt` e `permanent-video-0.txt`.

Video frontal no kernel permanente: 1280x720, 5550 ms, 2850969 bytes, quadro decodificado (`permanent-video-1.txt`). O usuario tambem confirmou video no Aperture durante o teste anterior da ponte. Fotos, videos e relatorios de diagnostico foram copiados para os logs, o APK de teste foi removido e o Aperture reaberto.


## Verificacao de 48 MP solicitada pelo usuario

O driver `s5kgm2mipiraw_Sensor.c` possui modos 8000x6000 (48 MP), mas a Camera2 publica do ID 0 anuncia pixelArray/activeArray 4000x3000 e JPEG no maximo 4000x3000. A lista high-resolution esta vazia e nao existe mapa maximum-resolution. O probe solicitou 8000x6000 com `requireRequestedSize=true` e terminou em `UNSUPPORTED_RESOLUTION`; nao capturou nem confundiu uma foto menor com 48 MP. Relatorio: `logs/device/camera-codex/48mp-camera-0.txt`; dump: `camera-48mp-capabilities.txt`. Isso confirma a indisponibilidade do modo pela API publica atual, sem testar caminhos privados Samsung. Habilitar 48 MP na HAL/Aperture permanece pendente; nao basta adicionar um tamanho aos metadados. Nenhuma ROM ou kernel foi recompilado/gravado para essa verificacao.


## Teste temporario do aplicativo Samsung sem compilar a ROM

A pedido do usuario, foi tentada a instalacao externa do APK original `system/priv-app/SamsungCamera/SamsungCamera.apk` (com.sec.android.app.camera, 12.0.07.50). A primeira instalacao falhou por ausencia de `semextendedformat`. O manifest exige tambem `secimaging` e cinco bibliotecas nativas.

Para validar sem gravar outra ROM, copiamos as duas JARs e seus XMLs originais, as bibliotecas nativas exigidas e dependencias ausentes, preservando todas as bibliotecas ja existentes do LineageOS. Diretorios de teste em `/data/local/tmp/a12-samsung-camera-test/merged` foram montados por bind sobre `/system/framework`, `/system/lib64` e `/system/etc`; o zygote foi reiniciado. O pacote nativo foi limitado a 64 bits, sem preload. O PackageManager reconheceu as bibliotecas, e o APK original instalou com sucesso, sem modificar APK, assinaturas, controles de permissao ou framework da ROM.

Apos o desbloqueio normal, o app recebeu CAMERA e RECORD_AUDIO e foi aberto via `.Camera`. Ele abortou em `Camera.onCreate` com `NoClassDefFoundError: com.samsung.android.feature.SemFloatingFeature`. Portanto, as dependencias Java/nativas declaradas nao bastam: ele tambem usa APIs do framework Samsung ausentes no LineageOS. Nao houve captura nem validacao de 48 MP pelo app Samsung. Log: `logs/device/camera-codex/samsung-camera-external-launch.txt`. Arquivos de preparacao preservados fora do Git em `out/samsung-camera-external/`.

O APK foi desinstalado e as tres montagens temporarias foram desfeitas, com novo restart do zygote para retornar ao framework original. Nenhuma compilacao ou sideload foi necessario. Portar as APIs Samsung ou investigar o caminho privado de 48 MP permanece trabalho adicional; nao substituir o framework inteiro do LineageOS pelo de fabrica.
