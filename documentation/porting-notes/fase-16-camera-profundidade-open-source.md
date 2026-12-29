# Fase 16 — Retrato com profundidade e redução de ruído abertos

Estado em 24/12/2026: implementado, compilado e instalado como atualização normal do Aperture. Não houve compilação/gravação de nova ROM. O Retrato é experimental e ainda precisa de avaliação com pessoas, cabelo, movimento, outras distâncias e iluminação. Não afirmar paridade com a Samsung.

## Comportamento instalado

- Efeito **Retrato 12 MP** no seletor de efeitos (botão Pro). Captura lógica23 com fluxos físicos0 e52: principal4000x3000 + mono1600x1200. O sensor mono não aparece como lente nem como resolução individual configurável.
- **Usar profundidade no Retrato**, true por padrão, permite desligar o auxílio. Desligado, usa a captura normal CameraX. Não aplica profundidade ao zoom/foto normal; só há evidência de uso conjunto no LIVE_FOCUS original, não no zoom comum.
- Retrato mantém1× e4:3. Selecionar0,5× sai do efeito e troca para a ultra. Macro/frontal também saem do efeito. ZSL continua sem efeitos. Captura em worker, liberação de CameraX, cancelamento ao sair e reabertura da prévia.
- Luz contínua durante a captura conjunta quando o flash está ligado. AUTO consulta AE/ISO/exposição antes de decidir iluminar. Não há promessa de sincronismo perfeito: a HAL anuncia sincronismo aproximado.
- **Redução de ruído nas fotos**, false por padrão: implementação própria de filtro bilateral suave em luminância/crominância usando OpenCV. Preserva dimensões e APP1 (EXIF/XMP). Até16MP; acima disso salva o JPEG original com aviso. Não filtra vídeo.
- Baixa confiança de profundidade salva uma foto normal e avisa. Não inventar máscara quando o segundo fluxo não fornece informação útil. Falha de captura restaura a prévia e avisa.

## Implementação e licenças

Aperture: commit local159300b, patch0004. Módulo opcional em `third_party/aperture-depth`, habilitado apenas no A12 por `apertureCameraVars.depth_portrait`. Outros produtos não precisam carregar OpenCV. Recursos genéricos usam configuração false e chamadas opcionais por reflexão. As bibliotecas JNI e classes nativas têm regras de preservação para R8.

`prepare-aperture-depth.sh` verifica o AAR oficial `org.opencv:opencv:4.14.0`, SHA256 `6d11b40f6a54113dafe8540b1237b637193cb21e83deb11bc53d6757d35d494d`, extrai classes/recursos e somente JNI arm64. Prepara `/work/lineage/external/aperture-depth`. É chamado pelo setup da árvore; o cache fica fora do Git. Não foram copiados código, filtros, assets ou calibração do aplicativo proprietário Samsung. A HAL/ISP já instalada permanece a mesma.

OpenCV Apache-2.0 e avisos dos componentes distribuídos preservados em `third_party/aperture-depth/licenses`. Inclui licença libc++ Apache com exceção LLVM, Carotene BSD, KleidiCV Apache e opção BSD do ITT. Não inclui IPP nem opção GPL do ITT. `assets/depth-licenses.txt` é empacotado e acessível nas configurações. A versão inicial em raw foi removida pelo otimizador e foi substituída por asset; o APK instalado foi conferido e o diálogo abriu no aparelho.

Fontes próprios principais: `StereoPortrait.java`, `FramePairCapture.java`, `DepthPortraitEngine.java` e `NoiseReductionEngine.java` no módulo; integração Kotlin no patch0004. Os probes CLI compilam a mesma fonte canônica, por `scripts/camera-probe/build-photo-processing-probe.sh`.

## Processamento do Retrato

Calibração original de760bytes lida por Camera2, sem alterá-la nem incluí-la no Git. Layout experimental A125M: intrínsecos nos offsets76 e124; dimensões1600x1200 em116/120 e164/168; distorção por bloco; Rodrigues em172/176/180 e translação em196/200/204. Validar layout e correspondências antes de processar; não generalizar para outros aparelhos.

NV21 dos dois sensores →640x480 →retificação estéreo →verificação ORB (mínimo25 correspondências, erro epipolar mediano até3px) →StereoSGBM com par vertical rotacionado →validação de profundidade (fração válida mínima0,25; no foco0,30) →coordenadas da principal. A profundidade estável fornece sementes para GrabCut; cores/bordas da principal refinam os contornos. Exigir sementes reais de primeiro plano/fundo, remover pequenos componentes falsos e rejeitar segmentação sem planos separados. Máscara suavizada, desfoque do fundo e JPEG na resolução original da principal. Não é segmentação independente de um único sensor.

A primeira máscara usava preenchimento de disparidades e produziu manchas sobre o objeto. A inspeção da foto45 revelou isso; foi substituída antes de considerar o efeito validado. Fotos48/49 e56 têm a nova máscara. Ainda há limites em bordas, regiões sem textura e oclusões.

Tempo no A12: nova máscara6,3–7,8s de processamento, além de cerca2,3s de estabilização/captura e gravação do JPEG. Com redução de ruído, somar cerca0,9s. A prévia não mostra o desfoque em tempo real. Troca de lentes continua sendo a adaptação do app da fase15, sem fusão contínua de zoom.

## Validação real

- Captura inicial CLI com luz: principal12MP + mono2MP, timestamps físicos separados em0,15ms nessa amostra. Não tratar isso como garantia de sincronismo.
- Controle negativo no A12, mono uniforme: `NEGATIVE_CONTROL_PASS Not enough texture in the depth image`. O efeito não aceitou um segundo fluxo sem textura.
- Ruído CLI12MP:1020ms. Pelo app:944ms; combinado com Retrato:876ms. JPEG12MP e EXIF originais preservados.
- Foto46, auxílio desligado:4000x3000, captura normal CameraX, flash e EXIF preservados.
- Fotos48/49, auxílio ligado: fluxos físicos[0,52], torch3, processamento6329/7262ms; máscara inspecionada.
- Foto56, **APK final instalado**: fluxos[0,52], torch3, ISO407,355 correspondências, erro epipolar1,79px, fração válida0,389, no foco0,496, processamento7787ms. JPEG2324618bytes,4000x3000, EXIF orientação6, exposição0,041668s, f/2, flash1. Prévia e processo permaneceram funcionais.
- Cancelamento ao ir para Home durante captura: OperationCanceledException esperada, sem crash; retorno ao mesmo processo5471 e nova prévia. Troca Retrato→0,5× corrigida e validada.
- APK final: fotos51 ultra2576x1932;52 macro1600x1200;53 frontal3264x2448. São IDs de **MediaStore**, não IDs de sensor. JPEGs totalmente decodificados; frontal preserva espelhamento EXIF.
- Vídeo54:1920x1080,3574ms,107 quadros; todos107 decodificados, rotação90°. Nenhum filtro novo aplicado a vídeo.
- Foto55, ruído ativado +48MP: salvou JPEG original8000x6000,8537150bytes, ISO84,4,6mm, f/2, flash9, orientação6. Decodificação completa. O guard de16MP avisou e não reduziu a resolução.
- Replay dos patches0001–0004 sobre aa77d42 reproduziu exatamente a árvore159300b (`PATCH_REPLAY_PASS`). Regras do roteador de zoom aprovadas. CLI final compilado da fonte canônica.

Registros: `/work/logs/device/camera-codex/depth-app-final.txt`, `depth-final-regression-logcat.txt`, `depth-noise-cli-tests.txt`; imagens/relatórios em `/work/logs/device/camera-codex/depth-open/`, incluindo `app-photo-validation.jsonl`, `app-video-validation.json`, `48mp-validation.json` e `final-portrait-validation.json`. Build final: `aperture-depth-lens-exit-build.log`. A foto45 é protótipo rejeitado, não exemplo final.

## Artefatos e estado de saída

- `/work/flash/Aperture-A12-portrait-noise.apk`: SHA256 `e94af1901effc65dbbb0e0c2044c9df1cd9df610a059b5f724bdd2c4b1913754`. Hash do APK instalado conferido igual.
- `/work/flash/Aperture-A12-portrait-noise-overlay.apk`: SHA256 `79b9cd47039cb38c4294992a71c413ed7fdf0908de7186a6a02d2ecaf5981405`. Configuração de profundidade consultada por overlay: true.
- ROM continua `22.2-20261221-UNOFFICIAL-a12`, pacote final Full HD da fase13. Não reinstalar a ROM antiga para testar este APK.
- Aparelho deixado em foto normal, principal1×,12MP. Ruído desligado; auxílio de profundidade ligado quando selecionar Retrato. Fotos/vídeo da galeria preservados.
- `stay_on_while_plugged_in` restaurado ao original0. Temporários novos `/data/local/tmp/a12-depth-open`, JAR de captura e XML de UI removidos. Bibliotecas do app estão embutidas no APK; não dependem dos temporários CLI. Nenhuma permissão/AppOps adicional, nenhum novo root/bind mount ou alteração de segurança.

Próximo trabalho de qualidade: avaliar pessoas/cabelo/objetos separados com boa iluminação, movimento e bordas; melhorar latência e refinar a máscara conforme evidências. HDR/noite/embelezamento Samsung não foram portados nesta fase; não afirmar que todos os filtros ou a mesma qualidade do original já estão disponíveis.
