# Diagnostico externo do SDK de camera A125M

Experimento de interoperabilidade, **nao componente da ROM**. Usa o APK e bibliotecas inalterados do firmware A125MUBS6CXJ1, fora do Git. Nao instala o aplicativo Samsung, altera framework, permissoes ou AppOps. O processo deve executar como o usuario ADB shell (UID 2000), com permissao CAMERA ja concedida pelo sistema. A identidade com.android.shell e verificada pelo CameraService.

`build.sh` roda dentro de a12-camera-dev e gera `/work/out/camera-quality-audit/sdk/sdk-probe.jar` usando javac e D8 existentes. Fontes Java usam reflexao para interagir com o SDK proprietario, sem compilar ou distribuir seus arquivos.

Preparacao no diretorio do dispositivo `/data/local/tmp/a12-samsung-sdk`:

- SamsungCamera.apk original de `dump/system/priv-app/SamsungCamera/`;
- lib64 com os arquivos arm64-v8a do APK e libOpenCv.camera.samsung.so original de `dump/system/lib64/`;
- floating_feature.xml original de `dump/system/etc/`;
- sdk-probe.jar gerado; subdiretorio cache;
- APK e JAR somente leitura (chmod 444), conforme requisito de carregamento dinamico do Android.

Adaptadores existem apenas no classloader deste processo: DebugUtils.isShipMode usa Build.TYPE; SemFloatingFeature le o XML original; SemSystemProperties encaminha somente leituras para propriedades reais. Nao alteram classes globais do sistema. NativeNode.loadLibrary deve concluir antes de inicializar os comandos do SecDualBokehNode.

Via container a12-live, executar:

```sh
adb shell -n 'CLASSPATH=/data/local/tmp/a12-samsung-sdk/sdk-probe.jar timeout 30 app_process /data/local/tmp SamsungSdkProbe /data/local/tmp/a12-samsung-sdk/SamsungCamera.apk /data/local/tmp/a12-samsung-sdk initialize'
```

Modos: inspect (APIs), construct, initialize, capture, process. capture abre Camera2 ID 23 com duas saidas fisicas 0/52 em 1440x1080 e captura still, mantendo o TotalCaptureResult real. O modo process usa INPUTPORT_PICTURE.set do SDK, que incrementa os contadores de MultiFrameNodeBase e chama processPicture. Os limites de entrada sao configurados para os dois buffers. DirectBuffer.loadLibrary carrega o alocador nativo antes de criar ImageBuffer. O SDK espera ImgFormat.YUV_420_888 (35), embora a memoria esteja normalizada NV21. Nao declarar sucesso pelo status ou por imagem de saida apenas: verificar profundidade, ausencia de fallback e desfoque correto.

Estado validado: construcao, inicializacao sincrona, captura de dois buffers de 2.332.800 bytes e metadados reais, deinit/release. O processamento via INPUTPORT_PICTURE tambem falhou em CalcDisparity, dentro de libdualcam_refocus_image.so, mesmo com buffers e TotalCaptureResult reais. CONTROL_DYNAMIC_SHOT_HINT veio nulo e o SDK selecionou dsMode=0. Nao declarar retrato funcional. A chamada direta a processPicture foi descartada: sem INPUTPORT_PICTURE, os contadores nao avancam e o algoritmo processava antes da entrada auxiliar ou nunca concluia. A tentativa C manual anterior falhou em CalcDisparity e nao deve ser integrada.

Nao incluir APK, libs, disassembly, calibracao individual ou imagens particulares no Git. Preservar logs em /work/logs/device/camera-codex. Remover estes temporarios do aparelho e restaurar stay_on_while_plugged_in ao concluir os testes.
