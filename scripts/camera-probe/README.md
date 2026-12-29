# Teste Camera2 do A12

Diagnostico no aparelho: abre uma camera, recebe pelo menos 100 buffers YUV e salva um JPEG. Um resultado `PASS` exige os dois. O JPEG tambem precisa ser decodificavel. O modo de video grava seis segundos em H.264, exige duracao minima de tres segundos e decodifica um quadro. Nao valida foco, cores, audio ou qualidade da imagem.

Compile dentro do container, com o SDK da arvore:

```bash
scripts/in-container.sh scripts/camera-probe/build.sh
```

Com `a12-live` disponivel e o aparelho desbloqueado:

```bash
docker exec a12-live adb install --no-incremental -r /work/out/camera-probe/camera-probe.apk
docker exec a12-live adb shell pm grant org.lineageos.a12.cameraprobe android.permission.CAMERA
docker exec a12-live adb shell am force-stop org.lineageos.a12.cameraprobe
docker exec a12-live adb shell am start -n org.lineageos.a12.cameraprobe/.CameraProbe --es camera 0
```

O teste termina em ate 20 segundos. Leia o relatorio:

```bash
docker exec a12-live adb shell run-as org.lineageos.a12.cameraprobe cat files/camera-0.txt
```

Repita com cada ID da linha `IDS`. Antes de cada execucao, use `am force-stop`. Para copiar uma foto para o PC, redirecione a saida dentro do container:

```bash
docker exec a12-live bash -c 'adb exec-out run-as org.lineageos.a12.cameraprobe cat files/camera-0.jpg > /work/logs/device/camera-codex/camera-0.jpg'
```

O APK tem apenas permissao de camera, sem acesso a rede, e guarda os resultados nos dados privados do app. Remova-o depois com `adb uninstall org.lineageos.a12.cameraprobe`, tambem pelo container.

Para testar video, inicie a atividade com `--ez video true` alem de `--es camera 0`. O relatorio sera `files/video-0.txt` e a gravacao `files/video-0.mp4`. O teste de video nao grava audio.

Para solicitar uma resolucao JPEG especifica, acrescente `--ei jpegWidth 4000 --ei jpegHeight 3000`. Se ela nao estiver anunciada pela HAL, o teste usa a menor resolucao disponivel e registra a escolha em `STREAMS`.

Para testar a lanterna pela Camera2, use `--ez torch true --es camera 0`. Ela e solicitada por 2,5 segundos e desligada ao concluir ou encerrar o teste. O relatorio `files/torch-0.txt` exige callback de estado ligado; a confirmacao visual do LED continua necessaria.

Depois de reiniciar, confirme `RUNNING_UNLOCKED` em `adb shell dumpsys user` antes de iniciar. `Error type 3` na atividade ou `run-as: unknown package` tambem podem ocorrer com o usuario ainda bloqueado; desbloqueie a tela normalmente.

Para verificar uma resolucao sem capturar em tamanho menor, acrescente `--ez requireRequestedSize true`. Exemplo para 48 MP: `--ei jpegWidth 8000 --ei jpegHeight 6000 --ez requireRequestedSize true`. O teste registra as listas JPEG normal, alta resolucao e maximum-resolution, alem do tamanho do sensor anunciado. Se o tamanho solicitado nao estiver na lista normal ou high-resolution, termina em `UNSUPPORTED_RESOLUTION`, sem capturar. A lista maximum-resolution e apenas informativa; o probe nao configura esse modo separado.


O modo `--ez inventory true` apenas enumera metadados, resolucoes e perfis de gravacao, sem abrir uma sessao. O inventario fica em `files/camera-0.txt`. Ele separa JPEG normal/high-resolution, YUV, video, RAW e DEPTH16. As combinacoes anunciadas pelo codec a 30 fps sao informativas; a validacao real deve usar os arquivos gravados.

Para verificar uma resolucao de video, use `--ez video true --ei videoWidth 1920 --ei videoHeight 1080 --ez requireRequestedSize true`. O probe confere as dimensoes do quadro decodificado. Para JPEG, `JPEG_DIMENSIONS` confere as dimensoes reais; um retorno menor que o pedido e uma falha, mesmo que o arquivo seja decodificavel.

`--ei frameTarget 35` reduz a verificacao de continuidade por foto (o padrao continua 100). A captura e solicitada no quadro 30. Isso permite percorrer a matriz sem repetir 100 quadros em cada tamanho.

A matriz roda somente no container com ADB. Primeiro copie o relatorio de inventario para o PC, gere os planos e execute o runner:

```bash
# No container de build:
scripts/camera-probe/make-resolution-plan.py /work/logs/device/camera-codex/inventory.txt /work/out/camera-probe
# No container a12-live, com o projeto montado em /work/GalaxyA12-LineageOS:
bash /work/GalaxyA12-LineageOS/scripts/camera-probe/run-resolution-matrix.sh photo
bash /work/GalaxyA12-LineageOS/scripts/camera-probe/run-resolution-matrix.sh video
```

O runner aceita plano e diretorio de resultados como segundo e terceiro argumentos. Cada caso salva relatorio, arquivo de midia e logcat; casos ja aprovados no mesmo diretorio sao pulados. Para parar entre casos, crie `/work/out/camera-probe/stop-resolution-matrix`; remova o marcador antes de retomar. Ele usa dados privados do probe e nao apaga fotos da galeria.

Mantenha a tela desbloqueada e o probe em primeiro plano. Para sessoes longas, salve `settings get global stay_on_while_plugged_in`, aplique `svc power stayon true` e restaure o valor original ao terminar. Isso evita bloqueio nos intervalos entre atividades; nao altera permissoes nem desbloqueia a tela.


Para inventario dos controles, o probe registra metadados padrao e chaves de request/result, alem de tentar ler a calibracao Samsung do dispositivo logico. Calibracoes sao especificas do aparelho; nao publique os arquivos binarios.

`--ei sceneMode 18` solicita HDR pela Camera2 e exige que o resultado devolva o modo pedido. O relatorio registra exposicao, ISO, foco, ganhos, reducao de ruido e resultados HDR. Aceitar sceneMode=18 nao prova fusao multiquadro nem paridade com o processamento Samsung.

`--ez physicalPair true --es camera 23` testa duas saidas YUV fisicas simultaneas, uma por physicalCameraId. O padrao e 640x480; use `--ei physicalWidth 1440 --ei physicalHeight 1080` para outro tamanho, exigido exatamente. O pareamento exporta NV21 dos dois sensores somente quando ha timestamps iguais. `--ez physicalSavePreviews false` evita converter previews PNG em testes maiores. Arquivos physical-ID-synced.nv21 sao apagados no inicio para impedir resultados antigos.

O helper C `native-bokeh-probe.c`, compilado com `build-native-bokeh-probe.sh` depois de um build Lineage, testa o ABI do plugin A125M original em processo separado. O modo sem argumentos apenas carrega e consulta versao; --initialize cria, inicializa e libera. A etapa --process e experimental e atualmente falha dentro da biblioteca proprietaria; nao use como funcionalidade da ROM. Antes de testar, confira a biblioteca original SHA-256 9f0a0706e46e46b0bc31f34299aa716b89a3296b9485c8ad579a259acd6541d2. Veja fase 13 para entradas, limites e evidencias.
