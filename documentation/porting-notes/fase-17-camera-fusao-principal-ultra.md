# Fase 17 — Fusão da principal com a ultra-angular (investigação)

Pedido de24/12/2026: manter o campo de visão amplo da ultra0,5× e aproveitar a imagem de maior qualidade da principal no centro. Usuário autorizou começar agora. Não é usar o sensor mono nem inventar detalhes. Não presumir que o original Samsung já fazia essa fusão.

Estado inicial: APK da fase16 instalado, fotos e vídeo funcionais. Câmera lógica23 contém somente[0,52] (principal+profundidade), não inclui ultra50. As duas RGB precisam de investigação separada: concorrência real, calibração, campo de visão, sincronismo e qualidade. Nenhuma nova alteração na ROM ou no app nesta fase até validação.

Caminho de validação: consultar concorrência Camera2 e características; testar dois dispositivos abertos antes de configurar sessões, começando com baixa resolução; somente depois tentar combinações maiores. Uma lista de concorrência vazia não deve ser tratada isoladamente como prova de impossibilidade física, mas não alterar metadados para fingir suporte. Se só houver captura sequencial, limitar o protótipo a cenas estáticas e medir intervalo/movimento.

Fusão: conservar a ultra como referência geométrica; estimar transformação e distorção na região sobreposta, corrigir diferenças de exposição/cor e substituir apenas regiões bem alinhadas por detalhe real da principal. Tratar paralaxe, oclusão, movimento e costuras. Comparar com ultra original no mesmo tamanho de saída. Não chamar interpolação de ganho real de resolução nem anunciar48MP para a imagem inteira.

Referências primárias:
- https://source.android.com/docs/core/camera/concurrent-streaming
- https://developer.android.com/media/camera/camera2/multi-camera
- https://docs.opencv.org/4.x/d1/de0/tutorial_py_feature_homography.html

Ainda em andamento. Avisar antes de fechar o Aperture para capturas exclusivas.

## Pedido posterior do usuário

Meta principal: **48 MP reais da principal + 5 MP da ultra capturados simultaneamente**, preservando o campo amplo e aproveitando detalhe real no centro. Como etapa posterior, investigar também adicionar o sensor mono de profundidade à combinação (48 + 5 + profundidade). Não há evidência de suporte a três sensores; não prometer.

## Investigação de hardware e software (24/12)

A MediaTek descreve o Helio P35 como suportando câmeras duplas até13+13MP, o que demonstra capacidade de dois sensores no SoC, não garante simultaneidade 48+5 neste aparelho: https://www.mediatek.com/products/smartphones/mediatek-helio-p35 . O A12 já capturou fisicamente principal12MP+mono2MP em simultâneo na fase16. Isso prova uso de dois sensores nesse par, não o par principal+ultra nem três sensores. O DTS declara switch MIPI; o código do board condiciona esse switch a determinados índices, mas não prova o roteamento elétrico exato desta unidade. O log identifica principal sensor_idx0 e ultra sensor_idx2; mono idx3.

Consulta pública em `/work/logs/device/camera-codex/fusion-inventory.txt`: CameraManager.getConcurrentCameraIds() = conjunto vazio; `isConcurrentSessionConfigurationSupported(0,50,640x480)` false. A lógica23 só contém [0,52], não50. `dumpsys media.camera` mostra custo100 e lista de conflitos para ambos. Teste sem alteração temporária: abre0, rejeita50 no CameraService por limite de câmeras (`fusion-concurrent-0-50.txt`).

Diagnóstico temporário, estritamente para isolar bloqueio: cópias da HAL e do adaptador, sem modificar partições; limite de abertura do gerenciador stock alterado de1 para2 apenas na cópia e custo/conflitos0+50 ajustados apenas no adaptador de diagnóstico. Auditoria de hash e alteração em `/work/out/camera-fusion/concurrency-test/stock-probe-audit.json`. Serviço root de debug montou cópias temporariamente, reiniciou serviços, e ao final desmontou/reiniciou e restaurou os originais. Teste e fonte em `scripts/camera-probe/{CameraFusionProbe.java,build-fusion-probe.sh,build-concurrency-diagnostic.py,run-concurrency-diagnostic-root.sh}`. Não reutilizar alterações como correção de produção: apenas permitem chegar à próxima falha, não tornam a combinação suportada.

Resultado: `OPEN 0`, `OPEN 50`; ambos sensores iniciaram alimentação (índices0 e2). Ao configurar a primeira sessão 640x480, a HAL selecionou sensor0 em4000x3000@30, e `TwinMgr` recusou: `over spec ... total:540800000 max clk:457000000(margin:434150000) ... twin_en(0)`; `configPipe Fail`, erro-38 Camera2. O segundo sensor não chegou a transmitir quadros. Logs `fusion-concurrent-diagnostic-active.txt` e `fusion-diagnostic-active.logcat.txt`. Não se pode concluir que os dois sensores estejam eletricamente impossibilitados apenas com esse resultado.

Solicitação de15fps via session parameters: `FPS_SESSION_SUPPORTED 0 false`, `50 false`; sensor continuou4000x3000@30 e rejeitou a mesma configuração. Logs `fusion-concurrent-15-ready.txt` e `fusion-concurrent-15-ready.logcat.txt`. Portanto não dizer que o hardware foi efetivamente testado a15fps. Driver S5KGM2 descreve prévia4000x3000/30, taxa MIPI540800000 e captura full8000x6000/10, taxa MIPI821600000; números são taxas do sensor e não equivalem diretamente a fps de saída ou a limites absolutos de todos os modos ISP. A captura48MP isolada comprovadamente funciona via remosaic; log anterior `48mp-session-adapter-fixed-logcat.txt` mostra `Sensor(8000x6000)` e processamento interno4000x6000. Não extrapolar que48+5 é impossível só dessa comparação; há forte indício de restrição de throughput e nenhuma prova de uma combinação que funcione.

Conclusão atual: **restrição de software confirmada e limitação de recursos do ISP observada; viabilidade física de 48+5 simultâneo permanece não demonstrada**. Não prometer captura sincronizada, não remover limites permanentemente, não mudar clocks ou forçar configuração além das especificações. Uma investigação futura deve identificar política oficial de seleção de modos, roteamento e divisão dos recursos, medir captura real dos dois sensores, estabilidade e sincronismo; só então validar remosaic48MP com ultra5MP. Par sequencial salvo antes do usuário informar possível movimento fica marcado como inválido para comprovar qualidade/sincronismo (`fusion-sequential-12mp.txt`, intervalo3,576s). Não integrar fusão sequencial por padrão.

## Flash ultra

O usuário relatou ausência do botão: tela estava em0,5×. `FLASH_INFO_AVAILABLE` é false na câmera50 e true na principal0. Controle de lanterna via câmera lógica23 foi tentado com ultra ativa; HAL respondeu `Too many users` (`fusion-torch-23.txt`), portanto não apresentar flash na ultra como funcional. O botão aparece na principal1×. Investigar solução real separadamente.
