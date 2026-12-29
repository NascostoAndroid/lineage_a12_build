# Fluxos dos aplicativos e adaptacao para o A12

## Objetivo e correcao da analise anterior

O usuario esclareceu que importa comparar o comportamento dos aplicativos diante da camera, e portar o que for aplicavel. Diferenca de chipset impede substituicao direta das bibliotecas nativas, mas nao impede adaptar coordenacao no aplicativo. A fase 14 enfatizou demais a necessidade de camera logica na HAL para o zoom: o SamsungCamera do A125M tambem possui um caminho de troca coordenado pelo proprio app.

O objetivo continua sendo expor capacidades corretamente no backend para apps capazes de usa-las. A adaptacao opt-in no Aperture e um prototipo de experiencia, nao cria uma camera logica generica nem implementa esse comportamento automaticamente para aplicativos de terceiros. O usuario mantem provisoriamente nosso APK; nao apresentar o prototipo como solucao definitiva de provider/HAL.

## Comparacao funcional rastreada

| Fluxo | Samsung Camera original A125M | Aperture 22.2/24.0 | Adaptacao/limite |
|---|---|---|---|
| Zoom entre lentes independentes | ZoomPresenter.onScrollChanged compara com 1000 (1x) e solicita troca de lente; caminho sem SUPPORT_SEAMLESS_ZOOM chama onSwitchLensRequested/switchCamera | Pinch e slider atuam no zoom da camera ativa; seletor troca camera explicitamente quando nao ha zoom logico | Implementar coordenador de zoom opt-in no app |
| Escala do usuario | Valores 500/1000 no caminho de ultra/principal e configuracao BACK_WIDE_CAMERA_ID=50 | intrinsicZoomRatio estima a escala a partir dos metadados (0,6 no A12) | Configurar escala UI original 0,5/1 sem alterar geometria/metadados da Camera2 |
| Macro | Shooting mode separado; ID 54; foco proximo | LensSelector pode mostrar sensor como aproximacao de zoom | Nome Macro separado da escala do zoom; nao usar para zoom normal |
| Profundidade | Principal+mono em camera logica 23 para DualBokehPhotoMaker | Enumera sensor se exposto e nao excluido | Excluir 52 do seletor normal; manter disponivel no backend/diagnostico |
| Troca durante video gravando | Verifica SUPPORT_RECORDING_LENS_CHANGE e capacidade; tem caminho proprio switchRecordingCamera | Rebind comum exige parada/novo vinculo da camera | Prototipo nao troca fonte durante gravacao; limita zoom a lente ativa |
| HDR | HdrPhotoMaker/ArcMfHdrNode coordenam processamento com SDK e metadados | Extensoes dependem do implementador vendor; SCENE_MODE_HDR nao comprova fusao | Nao portar so o seletor/flag como se entregasse HDR Samsung |
| Retrato | DualBokehPhotoMaker/SecDualBokehNode usa par, calibracao e metadados | Nao traz o processador Samsung | Continuar a investigacao da fase 13, sem anunciar efeito funcional |
| Resolucoes | App usa tamanhos privados do fabricante e modo remosaic | CameraX consome capacidades publicas | Adaptador do A12 ja expoe tamanhos reais; preservar selecao por camera |

Analise proprietaria permanece fora do Git em /work/out/camera-quality-audit: ZoomController.txt, ZoomPresenter.txt, ShootingModeMap.txt e classes*-dump.txt. Referencias chave: ZoomPresenter.onScrollChanged:(II)I em 0x42ffc0 (corpo a partir de 0x42ffd0); crossover em 1000, ultra em 500. switchCamera:(II)V em 0x431f88 (corpo a partir de 0x431f9c) chama Engine.switchCamera. Sao caminhos condicionais; nao afirmar que todo recurso presente no APK e ativado no modelo A12. A configuracao camera-feature.xml confirma wide=50 e macro=54.

## Prototipo em desenvolvimento

CameraZoomGroup faz conversao de zoom global para camera e zoom local. O overlay A12 define ID 0 base 1 e ID 50 base 0,5. Somente cameras disponiveis no modo/facing e com faixas validas participam. Grupo vazio e o padrao para outros aparelhos. Uma camera que ja usa zoom logico nativo nao e substituida pelo roteador.

Pinch, slider, atalhos e botoes de zoom usam a mesma politica. Ao cruzar 1x, o app fecha/revincula a sessao com a lente correta e reaplica o zoom local. Pedidos durante a troca conservam o ultimo alvo. Em foto/captura/gravacao que impede rebind, a politica trava a lente e limita o zoom a faixa dela, sem interromper o arquivo. Macro continua identificada separadamente; profundidade nao aparece como lente normal.

Nao ha alteracao de camera_module.c, vendor blobs, CameraCharacteristics, calibracao ou firmware. Uma eventual pausa visual no rebind precisa ser medida no aparelho; nao chamar de transicao sem interrupcao antes de testar.

Testes iniciais da politica passaram: 0,5 -> ultra local 1; 0,75 -> ultra local 1,5; 1 -> principal local 1; 2 -> principal local 2; limites, NaN/infinito, trava durante gravacao e conversao do slider por campo de visao. Script scripts/camera-probe/check-zoom-router.sh usa o compilador Kotlin existente no container.

Build do APK e overlay em andamento. Ainda nao instalado nem validado em dispositivo no momento deste registro.


## Progresso de integracao no aparelho

O APK e RRO compilaram; backups dos pacotes efetivamente instalados foram salvos em /work/out/camera-donor-analysis/a12-before-autozoom. As atualizacoes foram instaladas por adb install normal, sem permissao nova, alteracao de assinatura ou gravacao de ROM.

O primeiro teste de gesto apresentou retorno indevido para a principal, mas o usuario informou ter mexido na interface; nao conta como execucao isolada para atribuir a causa. A implementacao foi reforcada para manter o zoom solicitado independente dos callbacks transitorios de zoom do CameraX durante rebind e ignorar falhas/cancelamentos de pedidos ja substituidos. Houve tambem uma execucao com LER/QR restaurado pelas preferencias: o roteador e intencionalmente desativado nesse modo; ela nao conta como teste de zoom em foto.

Apos fixar o modo FOTO, os testes isolados por gesto passaram:
- Saida da principal para ultra: pedido final global 0,84112376; CameraService confirmou ID 50, native zoom 1,68224752 (base 0,5 -> global 0,84112376).
- Retorno por gesto: pedido final global 1,441922; CameraService confirmou ID 0, native zoom 1,44192195.
- Relatorios autozoom-v2-{wide,primary}-camera.txt e autozoom-v2-switches.txt em /work/logs/device/camera-codex.

O fator geometrico injetado no gesto nao equivale exatamente ao fator aceito pelo ZoomGestureDetector devido ao limiar de inicio de gesto. Comparar o pedido registrado com o resultado nativo, em vez de chamar o fator bruto injetado de zoom efetivo.

O helper CameraPinchProbe usa InputManagerGlobal e a permissao normal de injecao de eventos do usuario adb shell (UID 2000). Nao altera permissoes do app. Uma tentativa inicial com InputManager.getInstance sem Context falhou; foi corrigida usando a API global existente. Os erros do helper nao derrubaram o provider.

O layout foi ajustado para respeitar minimumWidth e minWidth do botao, evitando sobreposicao com Pro/flash. O controle agrupado mostra escala de zoom; Macro permanece identificada por nome, e 52 nao aparece. Falta concluir regressao de capturas e da previa de video e registrar a versao final.


## Versao instalada e regressao final

Fonte Aperture: commits 73736ee (nomes para lentes dedicadas) e 9250751 (roteamento opt-in). Patches exportados como 0002 e 0003 em patches/lineage/packages/apps/Aperture. O patch 0002 sozinho nao e a implementacao de zoom; o comportamento desta etapa requer 0003 e config_zoomCameraRatios no overlay A12.

Artefatos de teste, fora do Git:
- /work/flash/Aperture-A12-autozoom.apk — SHA-256 52e9505a50cfcfc13e2034c41b255b74634ec0e25d76511a2324c028d5d86db7.
- /work/flash/Aperture-A12-autozoom-overlay.apk — SHA-256 68f1dec1cc6ac3a7589a7adeee69c508994fab6ce822ab5a4129323422f52184.

O APK instalado foi atualizado normalmente, preservando dados/preferencias. O overlay esta ativo. A versao final corrige tambem o toque no ponto de zoom ja selecionado: tocar em 0,5 volta ao enquadramento completo da ultra, sem saltar para principal. O botao ativo exibe o zoom global atual, Macro continua por nome e os botoes cabem entre Pro e flash.

Capturas finais decodificadas integralmente:

| Camera | MediaStore ID | Dimensoes reais |
|---|---|---|
| Principal 0 | 1000000040 | 4000x3000 |
| Ultra 50 | 1000000041 | 2576x1932 |
| Macro 54 | 1000000042 | 1600x1200 |
| Frontal 1 | 1000000043 | 3264x2448 |

Ponto 0,5 e toque repetido nele: CameraService permaneceu ID 50 com native zoom 1 em ambos os casos, comprovando reset para campo completo da ultra. Relatorios autozoom-final-ultra-camera.txt e autozoom-final-ultra-repeat-camera.txt.

Video: a previa aceitou gesto da principal para a ultra, ID 50 com native zoom 1,68224752. Durante a gravacao, novo gesto elevou o zoom nativo para 2,88384390 e manteve ID 50, sem rebind. O arquivo MediaStore 1000000044 tem 1920x1080 e 11575 ms. CameraMediaCheck decodificou um quadro intermediario valido, 1080x1920 apos aplicar a rotacao do video. Relatorios autozoom-video-{preview,recording}-camera.txt, autozoom-video-recording-ui.xml e autozoom-media-decode.txt. Copias das quatro fotos e do video em /work/logs/device/camera-codex/autozoom-media/.

As fontes dos helpers estao em scripts/camera-probe/CameraPinchProbe.java e CameraMediaCheck.java; build-ui-probes.sh gera um JAR CLI com ambos usando javac/D8 ja existentes. O decodificador usa MediaDataSource publico para ler os arquivos nomeados; a sobrecarga baseada em pathname depende de Context ausente em app_process, por isso nao foi usada no teste final. Nao houve alteracao de permissoes, propriedades de camera ou framework para os helpers.

Teste da politica, build Kotlin/R8, instalacao, roteamento por gesto, pontos de zoom e regressao de capturas passaram. Isso verifica o fluxo e arquivos, **nao** comprova paridade de nitidez/HDR/retrato com One UI. O rebind entre lentes tem pausa perceptivel e nao e fusao continua nem troca de fonte durante uma gravacao. A escala 0,5 segue a interface original; ainda falta medir alinhamento/campo de visao na transicao, sem alterar calibracao ou CameraCharacteristics para maquiar o resultado.

Ao terminar, o app foi deixado na principal, modo foto, 1x. stay_on_while_plugged_in foi restaurado a 0. Os JARs de diagnostico, copias temporarias de midia e XMLs desta etapa foram removidos de /data/local/tmp; arquivos novos da galeria e copias no PC foram preservados. Helpers antigos da investigacao da fase 13 nao foram alterados nesta etapa.

Proximos trabalhos: validacao visual da transicao e do foco com cena controlada; continuar a investigacao do processamento HDR/retrato original. O comportamento agrupado implementado aqui pertence ao Aperture; outros aplicativos continuam vendo as capacidades Camera2 do A12 sem nova camera logica principal+ultra.

Verificacao de reproducibilidade: os tres patches de Aperture foram aplicados com git am em worktree temporario a partir de aa77d42; a arvore resultante coincide integralmente com a fonte testada (9250751). Registro /work/logs/aperture-autozoom-patch-check.log. O hash do APK instalado foi conferido contra o artefato final e corresponde. Build dos helpers e check-zoom-router.sh passaram.
