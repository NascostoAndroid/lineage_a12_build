# Qualidade Samsung, HDR e retrato com duas cameras

## Objetivo atual

O usuario quer uma experiencia proxima da camera Samsung: qualidade e opcoes de fabrica, com os recursos expostos pelo backend da ROM a aplicativos capazes de usa-los. O Aperture com seletor continua provisoriamente, por solicitacao expressa; o usuario nao quer manter um app proprio como dependencia permanente. Nao mudar o objetivo para instalar GCam. Nao incluir o framework Samsung completo na ROM.

## ROM instalada e base preservada

A OTA `lineage-22.2-20261220-all-cameras-fhd-a12.zip` foi instalada com sucesso, sideload codigo 0 e Total xfer 1.00x. Android iniciou, e o inventario `final-fhd-inventory.txt` confirmou frontal ID 1 HIGH e 1080p em 1920x1080/30 fps. Gravacao real da frontal passou em `final-fhd-video/1-1920x1080.txt`. Kernel continua bff56de5c77c; DTBO SHA-256 755a1a68d667e9486f19d1944adcc51f3a6e154e2c8f993bff3ec365200f870b; CCU SHA-1 72e8ad55168f980086de24a76e59b4d58dd9af34. Bibliotecas carregam diretamente do vendor, sem bind mounts.

Em 21/12 os containers haviam parado com o host. Foram reiniciados; o usuario colocou o telefone em sideload e depois selecionou reiniciar. Nenhuma nova ROM foi gravada nessa retomada. Android desbloqueado e testes externos retomados.

Os cinco arquivos *_tuning.so (S5KGM2, SR846D, GC5035, GC02M1, GC02M1B), libDualCamBokehCapture.camera.samsung.so, libBeauty_v4.camera.samsung.so, libhigh_dynamic_range_bokeh.so, libdualcam_refocus_image.so e libmpbase.so do resultado da ROM sao identicos aos do firmware A125MUBS6CXJ1, verificados por SHA-256. Isso preserva os arquivos originais, mas nao prova por si so que todos os caminhos de processamento sao acionados nem que a qualidade final e identica.

## Quando o Samsung Camera combina sensores

Referencias locais do firmware original:
- system/cameradata/camera-feature.xml: LIVE_FOCUS traseiro, LIVE_FOCUS_LITE frontal, foto, video, Pro Lite, Comida, Panorama, Macro; SUPPORT_BACK_WIDE_NORMAL_DUAL_PORTRAIT=true; auto HDR menu=true.
- SamsungCamera.apk, classe util.ShootingModeMap.initializeBackCameraIdListMap: modo LIVE_FOCUS=28; com a flag acima, seleciona ID 23 em vez de 21. No classes3.dex, trecho a partir de 0x0f27c2, selecao de 23 em 0x0f27d2/0x0f27da. Nao publicar disassembly proprietario no Git.
- A HAL Camera2 identifica ID 23 como logica com physicalIds [0,52], principal S5KGM2 e mono GC02M1B.
- core2.maker.DualBokehPhotoMaker contem configuracoes de imagem principal, secundaria e profundidade (mMainPhysicalId, mSubPhysicalId, createDepthCbConfig, prepareFirstPicCbConfig, prepareSecondPicCbConfig).
- core2.node.dualBokeh.samsung.v1.SecDualBokehNode recebe imagens, foco, calibracao, orientacao e intensidade de desfoque.
- LIVE_FOCUS_LITE usa SingleBokehPhotoMaker; a frontal tem um unico sensor fisico.

A Samsung descreve oficialmente o sensor de profundidade do A12 como usado para Foco Dinamico: https://news.samsung.com/br/tela-grande-cameras-poderosas-e-bateria-de-longa-duracao-samsung-apresenta-galaxy-a02s-e-galaxy-a12-no-brasil

Nao ha evidencia de soma permanente das quatro traseiras para aumentar a resolucao da foto normal. Retrato combina principal e profundidade; ultra e macro atendem outros enquadramentos. HDR combina quadros/exposicoes e nao deve ser confundido com essa combinacao de sensores.

## Fluxos fisicos validados pela Camera2 padrao

O probe ganhou --ez physicalPair true: abre a camera logica, cria dois OutputConfiguration com physicalCameraId 0 e 52, e recebe YUV simultaneo. Em 640x480, 35 buffers de cada fluxo passaram, incluindo pares com timestamps identicos. Imagens de diagnostico confirmam principal colorida e auxiliar monocromatica, com paralaxe. Arquivos fora do Git em logs/device/camera-codex/physical-0.png e physical-52.png.

Foi adicionado pareamento explicito por timestamp e exportacao NV21 normalizada com os strides de cada plano. `physical-pair-23-synced.txt` confirmou PHYSICAL_SAVED_PAIR timestamp=758328595000, 640x480. Calculo de profundidade e desfoque ainda nao validados. Metadados fisicos aparecem corretamente quando os outputs fisicos estao configurados; uma sessao JPEG logica sem outputs fisicos registra avisos de Physical device not found e nao e evidencia de retrato funcional.

O teste inicial solicitado em 1600x1200 caiu para 176x144 porque o helper antigo escolhia o menor tamanho quando o pedido nao existia. Isso foi corrigido: o modo fisico agora exige o tamanho exato e inclui YUV high-resolution. Principal nao anuncia YUV 1600x1200; profundidade anuncia esse tamanho apenas em high-resolution. Ambos anunciam 1440x1080. A tentativa 1440 recebeu buffers mas o pareamento foi prejudicado pelo custo de copiar cada byte via DirectByteBuffer e descartar imagens antigas. O helper foi otimizado para copia por linha e acquireNextImage; repetir esse teste antes de usar os arquivos como entrada nativa. Nunca usar arquivos NV21 de uma execucao anterior como se fossem da resolucao pedida.

## Calibracao original acessivel

A chave exata, localizada no APK, e `samsung.android.logicalMultiCamera.dualCalibration` (byte[]). CameraCharacteristics.get funciona mesmo sem a chave aparecer na lista getKeys(). ID 23 fornece 760 bytes; os demais IDs retornam nulo. O probe salva dual-calibration-23.bin nos dados privados; copia de trabalho em /work/out/camera-quality-audit/dual-calibration-23.bin. Nao colocar calibracao especifica do aparelho no Git.

## Plugin de retrato Samsung: ABI e estado experimental

libDualCamBokehCapture.camera.samsung.so e seu libdualcam_refocus_image.so/ArcSoft sao os originais do A12. Probe C isolado, fora do provider, comprovou dlopen, getVersionName=1.0, getVersionCode=100, LiveFocusCapture_initialize, init_plugin=0, deinit_plugin=0 e destroy. Relatorios native-bokeh-load.txt e native-bokeh-initialize.txt. Nenhuma API Java Samsung foi adicionada ao framework.

A interface foi rastreada pelo libnode-jni.so original do APK e pelo plugin do firmware. Pontos conhecidos deste ABI especifico:
- LiveFocusCapture_initialize(void) retorna objeto; LiveFocusCapture_destroy(obj) libera.
- set_plugin(obj,int,void*): buffer=0, foco=1, metadados=2, calibracao stereo=8, intensidade blur=9, shot mode=12. Calibracao ToF e 19: NAO confundir com stereo 8.
- buffer da versao 1.0 tem 104 bytes; ponteiros de entrada Y/UV em 16/24, saida em 32/40, formatos em 48/52, dimensoes de entrada em 56/60, dimensoes de saida em 64/68, total de bytes em 76, stride em 80 e flag auxiliar em 96. Formato 3 corresponde ao NV21 usado pelo caller original.
- calibracao: ponteiro seguido de int tamanho; 760 bytes neste aparelho.

`scripts/camera-probe/native-bokeh-probe.c` e um experimento de interoperabilidade, nao componente da ROM. O carregamento/inicializacao passou; as tentativas de processar o par 640x480 terminaram em SIGSEGV dentro de libdualcam_refocus_image.so ao calcular disparidade. O provider e Android permaneceram vivos. A primeira tentativa tambem tinha dimensoes de saida ausentes; corrigidas na segunda, ainda houve falha. Nao declarar efeito funcional a partir do status dos setters. Investigar entradas/resolucao/metadados antes de qualquer integracao. Arquivos native-bokeh-process*.txt/.logcat.txt e native-bokeh-tombstone.txt registram o problema.

O helper valida dimensoes e tamanhos dos arquivos antes de processar; uma entrada antiga de 176x144 foi rejeitada ao pedir 1440x1080. Prototipo pode receber --process largura altura main.nv21 aux.nv21 calibration.bin output.nv21. O resultado PASS_PROCESS_ABI ainda exigiria confirmar mapa de profundidade e efeito correto; mera diferenca de pixels nao comprova retrato.

## HDR e controles: limites da evidencia

A Camera2 anuncia SCENE_MODE_HDR=18. Principal 4000x3000 e frontal 3264x2448 capturaram com CONTROL_MODE_USE_SCENE_MODE e devolveram sceneMode=18. Isso comprova que o pedido e aceito, mas nao que o HDR multiquadro Samsung foi executado: hdrDetectionResult=-1 e os logs ainda nao comprovam fusao HDR. Nao anunciar qualidade HDR equivalente.

O APK original inclui HdrPhotoMaker e ArcMfHdrNode e a configuracao aponta mfhdr.arcsoft.v1, alem de dual_bokeh.samsung.v1 e single_bokeh.samsung.v2. Parte do processamento e coordenada pelo aplicativo/framework Samsung, alem da HAL. A comparacao de qualidade com a ROM original ainda precisa de fotos em condicoes controladas.

## Retomada e limpeza

Containers: a12-camera-dev (/project,/work) e a12-live (ADB). Os testes de maior resolucao ainda estao em desenvolvimento no probe; recompilacao do APK de diagnostico nao recompila a ROM. Nenhum novo flash e necessario para os proximos testes externos.

Ao concluir a etapa: restaurar stay_on_while_plugged_in=0, manter Aperture principal=12 MP e flash=auto, remover APK de diagnostico e seus helpers temporarios. Preservar apenas logs/medias fora do Git. O APK de diagnostico e helpers ainda estao no aparelho para continuar esta investigacao.


## Progresso posterior da captura sincronizada

A copia YUV foi otimizada para ler planos por linha, e o teste usa acquireNextImage para conservar pares. `physical-pair-23-1440-optimized.txt` passou com 35 quadros de cada sensor em 1440x1080; primeiro, quadro 30 e ultimo timestamps corresponderam. O par bruto sincronizado tem 2.332.800 bytes por imagem e foi conferido antes do processamento. As tentativas anteriores com arquivos antigos foram rejeitadas pelo helper e nao contam como testes de processamento validos.

A tentativa nativa com esse par 1440x1080 tambem terminou em SIGSEGV durante CalcDisparity dentro de libdualcam_refocus_image.so. A leitura de setShotMode no APK mostrou que o parametro vem de CONTROL_DYNAMIC_SHOT_HINT/DynamicShotUtils, nao do ID do modo de interface: LIVE_FOCUS=28 seleciona a camera; CONTROL_DS_MODE_DUAL_BOKEH_SINGLE=46 seleciona processamento de um par. O helper foi corrigido para 46 e repetido; ainda falhou. Relatorios native-bokeh-process-1440-valid.* e native-bokeh-process-single.*. Nao fazer integracao desse processamento no provider.

A biblioteca reconhece a calibracao A12/MT6765, dimensoes de calibracao 1600x1200 e dados plausiveis de intrinsecos/baseline. Falta reproduzir os metadados e condicoes de captura do maker Samsung, e validar o formato completo das entradas. Nao alterar arbitrariamente a calibracao para evitar a falha.

Proximo teste precisa capturas still fisicas e seus metadados Samsung, em vez de usar apenas buffers de preview. Tambem falta uma verificacao controlada de foco/exposicao: os testes de resolucao anteriores nao validam nitidez. Foi pedido ao usuario apontar para objeto iluminado a 50-100 cm, com fundo distante, para essa etapa. APK de diagnostico permanece instalado; tela mantida ligada temporariamente no USB.


## SDK original: inicializacao e captura com metadados reais (21/12)

Para eliminar suposicoes da interface C manual, um probe Java usa DexClassLoader com o SamsungCamera.apk **inalterado** e suas bibliotecas originais em /data/local/tmp/a12-samsung-sdk, sem instalar o aplicativo nem substituir o framework. Tres adaptadores existem apenas no processo de teste: DebugUtils.isShipMode baseado em Build.TYPE, SemFloatingFeature leitor do XML original e SemSystemProperties encaminhando somente leituras reais. Nao foram alteradas permissoes, AppOps ou propriedades do sistema. O cliente executa como UID 2000 e usa sua identidade com.android.shell, validada pelo CameraService.

NativeNode.loadLibrary deve terminar antes da criacao dos comandos: TypeConverters contem 79 entradas. Foi necessario fornecer libOpenCv.camera.samsung.so original no diretorio privado de bibliotecas do teste. SecDualBokehNode foi construido, initialize(true,false) retornou isInitialized=true; deinitialize/release passaram.

O teste seguinte capturou still em dois outputs fisicos 0/52 de 1440x1080, fornecendo os dois NV21 de 2.332.800 bytes e TotalCaptureResult real no mesmo processo do SDK. Relatorio samsung-sdk-capture-shell.txt: timestamp 3463509832000, ISO 1735, physicalIds [0,52], inicializacao/captura/encerramento sem erro. Isso ainda nao comprova processamento de retrato. Uma implementacao para alimentar processPicture foi preparada, mas sua execucao foi interrompida antes do inicio porque o telefone desapareceu do USB. Nao existe resultado novo de processPicture.

Fontes proprias e build reproduzivel em scripts/camera-probe/samsung-sdk-probe/. Nenhum APK, biblioteca, disassembly proprietario, calibracao individual ou foto foi incluido no Git. O build do JAR e do APK de diagnostico passou no container. Nao foi necessario compilar ou gravar uma ROM.

Outros testes posteriores: physical-pair-23-still.txt passou com captura still sincronizada e metadados; physical-pair-23-samsung-bokeh.txt aceitou shootingMode=21 e blurStrength=5, mas dynamicShotHint/streamType/bokehState vieram nulos. Esse aceite nao prova efeito aplicado. Distinguir modo da interface LIVE_FOCUS=28, CaptureRequest CONTROL_SHOOTING_MODE_DUAL_BOKEH=21 e modo do algoritmo CONTROL_DS_MODE_DUAL_BOKEH_SINGLE=46.

O HAL anuncia sincronismo fisico APPROXIMATE (0). Timestamps de buffers iguais nao provam exposicoes simultaneas perfeitas: os metadados fisicos podem diferir cerca de 75-90 ms. Nao omitir essa limitacao ao avaliar retrato em objetos em movimento.

Foi preparado --ez focusTest true no APK: dispara AF, espera FOCUSED_LOCKED/NOT_FOCUSED_LOCKED e retorna FAIL_FOCUS se nao confirmar foco. Ainda pendente de teste com objeto iluminado. A fonte do FP5529AF do porte coincide byte a byte com a original, e o driver registra movimentos reais do motor; metadado negativo de distancia sozinho nao comprova defeito de foco.

Proximo passo: restabelecer USB; executar o SDK capture/processPicture com buffers e metadados reais; investigar logs/saida e confirmar profundidade/desfoque antes de integrar. Aguardar preparacao da cena para teste controlado de foco. Nenhuma nova gravacao da ROM e necessaria.


## Teste do processamento Java e reparo do seletor de lentes

O USB retornou e o teste processPicture foi executado. DirectBuffer.loadLibrary era necessario para nativeAllocateNativeHeap. A chamada direta a processPicture nao executa os contadores de MultiFrameNodeBase: com limite padrao processava antes de receber a auxiliar; com limite 2 nao concluia. O probe passou a alimentar INPUTPORT_PICTURE.set, com maxInputCount/maxYuvInputCount=2. Assim recebeu principal e auxiliar e iniciou CalcDisparity, mas terminou em SIGSEGV no mesmo offset 0x20a6dc de libdualcam_refocus_image.so. Relatorio samsung-sdk-process-input-port.txt/.logcat.txt. dynamicShotHint nulo leva dsMode=0. Nao foi fabricado CaptureResult nem alterada calibracao. O modo capture continua separado do process e pode validar somente a captura/inicializacao.

O usuario observou enquadramento de video mais fechado que foto e ausencia do 0,5x Samsung. Dumps confirmaram principal 0, zoomRatio=1, cropRegion=[0,0,4000,3000] e videoStabilizationMode=ON. Video 16:9 e estabilizacao podem recortar a imagem; esses dados nao quantificam o recorte interno da HAL nem comprovam qualidade equivalente. A diferenca nao era um zoom digital pedido pelo aplicativo.

Havia uma falha adicional concreta: a configuracao RRO do Aperture nao estava carregada (pkg=null no PackageManager), embora o APK correto existisse no vendor. Consequentemente enableAuxCameras=false, nomes e seletor de resolucao ausentes. O hash do APK Aperture instalado era identico ao da ROM; valores false no APK base sao esperados, pois os true e nomes ficam no RRO. Nao concluir que o APK esta errado sem inspecionar o overlay.

A reinstalacao normal do mesmo RRO assinado da ROM reparou o registro, mas provocou NPE em RemovePackageHelper.removePackageLI ao lidar com o registro pkg=null, reiniciando system_server/interface. O provider abortou depois por DEAD_OBJECT, como consequencia da morte do sistema, nao do processamento de retrato. A instalacao foi efetivada e, apos a interface voltar, cmd overlay enable --user 0 org.lineageos.aperture.auto_generated_rro_vendor__ retornou sucesso; lookup enableAuxCameras=true. Nao foram editados packages.xml, assinaturas, politicas de overlay ou permissoes. Relatorio aperture-overlay-install-crash.txt. Nao repetir instalacao indiscriminadamente: checar primeiro o estado do pacote/overlay.

O Aperture voltou a mostrar Ultra, Principal, Profund. e Macro em foto e video. A etiqueta aproximada da ultra e .6, calculada pelo CameraX, e nao o 0,5 comercial Samsung. A selecao foi confirmada abrindo ID 50; nao alterar geometria/focal da HAL apenas para mudar a etiqueta. Video real pelo Aperture na ultra foi salvo como MediaStore 1000000039, 1920x1080, 8008 ms. Copia aperture-ultra-video.mp4 fora do Git. Isso comprova gravacao pelo app; nitidez/desfoque e comparacao com stock continuam pendentes.

Estado final desta etapa: nenhuma nova ROM compilada/gravada; overlay de lentes reparado por atualizacao normal. SDK original ainda experimental fora da ROM. Stay-on USB e helpers permanecem para prosseguir testes; restaurar/limpar ao encerrar a investigacao.

Regressao do modo capture apos separar process: samsung-sdk-capture-regression.txt retornou EXIT 0, SDK_INITIALIZED=true, par still completo, SDK_DEINITIALIZED e RELEASED. Os dois probes compilaram, git diff --check passou. A cena controlada de foco ainda nao foi confirmada pelo usuario; ele informou as diferencas de foto/video em vez de sinalizar a preparacao. Nao registrar foco/nitidez como validados.
