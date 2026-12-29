# Sensores do A125M

O registro do firmware original lista 20 sensores e a ROM testada expõe 14.
O acelerômetro emite leituras e `Hover Proximity` aparece na lista. Os dois
sensores ABOV de pegada não apareciam, embora seus drivers e o sub-HAL estivessem
presentes. Na árvore de dispositivos ativa, os dois nós estão sob `/i2c@30`,
mas o controlador `i2c-gpio` não tinha driver vinculado: a configuração usada
tinha `CONFIG_I2C_GPIO` desligado. O defconfig original da Samsung o habilita.

O commit local `8a990075cea0` do kernel habilita o controlador. O probe dos dois
drivers também recusa inicializar se as versões do firmware não combinarem,
em vez de gravar firmware automaticamente durante esta investigação. A build
isolada do kernel compilou e o DTB base é idêntico ao da ROM anterior. Seu
funcionamento no aparelho ainda requer teste; sensores de pegada podem interagir
com controle de potência de rádio e não devem ser considerados validados apenas
por aparecerem na lista.

A ROM experimental compilou com sucesso. O `boot.img` foi extraído e seu kernel
comparado com o `Image.gz` compilado. ZIP de teste:
`/work/flash/lineage-22.2-20261228-sensors-experimental-a12.zip`, SHA-256
`1624e83b5c4910c60f042a4a3ff5605ad178c7e693f6041fde4f226d7f60db61`.
O pacote anterior sem as mudanças de sensores está preservado em
`/work/flash/lineage-22.2-20261228-sim-hotswap-fennec-a12.zip`. A ROM
experimental foi instalada sem apagar dados e o recovery registrou status 0.
O kernel em execução é `4.19.325-30125-g8a990075cea0`; `i2c@30` vinculou
ao `i2c-gpio`, e `30-0020`/`30-0021` aos dois drivers ABOV. Os dois sensores
passaram a ser listados, aumentando de 14 para 16; ambos produziram eventos
com valores 0 e 5 enquanto o usuário segurava e soltava o aparelho. As versões
de firmware lidas do chip e da imagem coincidem: principal `0x4e09`, sub
`0x4f09`. Esses testes não medem nem certificam o comportamento de SAR.

Foi criada a aplicação aberta `A12SensorTest` no device tree: lista os sensores
que o Android expõe e permite acompanhar eventos de um sensor selecionado,
incluindo sensores do fabricante. Não cria nem simula sensores ausentes. A
permissão de atividade física só é solicitada para os sensores de passos.
O contador de passos passou de 0 para 21 durante uma caminhada curta do
usuário em trajetos de três passos para frente e para trás. O total real não
foi contado, portanto o teste confirma eventos, mas não precisão.
Em uma segunda caminhada, com contador e detector habilitados simultaneamente
e sem cabo, o usuário contou 38 passos, o contador indicou 38 e o detector
entregou 18 eventos. Os sensores permaneceram registrados no período. O arquivo
`drivers/sensorhub/sensor/step.c` é idêntico ao código do kernel original da
Samsung; essa comparação não prova onde ocorreu a diferença. Conforme pedido,
não foi alterado o algoritmo herdado e a causa segue indeterminada.
O `Tilt Detector` gerou sete eventos após o usuário inclinar o aparelho,
confirmados também nos logs do sensor hub. O acelerômetro exibiu em repouso
aproximadamente 9,9 m/s² no eixo vertical; isso não substitui calibração.
O `Pick Up Gesture` entregou quatro eventos durante o teste de levantar; sua
taxa de falsos positivos em uso prolongado não foi avaliada.
O `Significant Motion` foi habilitado no sensor hub, mas não disparou em um
teste breve envolvendo movimentação e um trajeto curto; resultado inconclusivo,
pois o algoritmo pode exigir movimento sustentado.

O firmware original possui o aplicativo proprietário `CameraLightSensor`,
com permissão de câmera, para brilho adaptativo virtual. A inspeção local do
APK original confirma `CameraManager.openCamera`, solicitações repetidas de
captura, condições de tela interativa e uma interface para fornecer lux. Ele não
está na ROM; restaurar essa função precisa de investigação separada, com atenção
à privacidade, concorrência com a câmera e compatibilidade com a API de sensores.
O usuário aceitou o uso da câmera para esse fim se isso corresponder ao
funcionamento original. A ROM atual anuncia a chave de resultado
`samsung.android.control.brightnessValue`, mas ainda é preciso verificar se ela
recebe valores úteis e como calibrá-los. Um diagnóstico em primeiro plano foi
acrescentado à ferramenta; a câmera abre somente após ação do usuário, as
imagens são descartadas e nenhum sensor de luz calibrado é anunciado por ele.
Em teste posterior, `brightnessValue` foi -1024 com a câmera frontal coberta
e cerca de 793 a 896 apontada para uma fonte iluminada; `aeLuxIndex` permaneceu
em zero. Com um LED sobre a frontal, o valor variou até 2278. O primeiro
metadado responde à luz, mas isso não estabelece sua
conversão em lux nem implementa brilho automático. O diagnóstico foi parado e
o ajuste temporário para manter a tela ligada no USB foi restaurado a zero.

## Proximidade virtual (28/12)

O `Hover Proximity` é alimentado pelo driver Novatek da tela via
`sec_touchproximity` e pelo sub-HAL proprietário `sensors.inputvirtual`. No
teste, o estado bruto foi 1 e depois 2 com a região superior coberta, e 0 ao
descobrir. O serviço Samsung do Lineage expunha esses valores como proximidade
padrão com alcance máximo 1, mas o Android interpreta valores menores que 1
como perto: a interpretação ficava invertida.

Os patches em `patches/lineage/hardware/samsung/` restringem a correção ao
dispositivo `a12` e ao sensor hover: convertem os estados brutos 1, 2 e 4
em distância 0 (perto), e 0 e 5 em distância 1 (longe), preservando outros
eventos. O estado 4 ocorre quando a tela entra em baixa potência; nesse ponto
o serviço solicita `prox_lp_scan_mode,1` ao driver, para que ele continue
detectando a retirada da mão. O controlador registrou a operação como bem
sucedida nos três ciclos observados.

Compilado e carregado temporariamente por bind mount, o serviço corrigido foi
testado em ligação com o auricular: a tela apagou ao cobrir e voltou ao
descobrir em três ciclos; após normalizar também o estado 5, o usuário confirmou
mais dois ciclos. A leitura inicial após ativação pode demorar até uma mudança
de estado. O bind mount desaparece ao reiniciar; para permanência é necessário
compilar e instalar uma ROM com os patches e repetir o teste após reiniciar.

A inspeção de strings da `system/lib64/libsensorservice.so` original identificou
funções virtuais `PROTOS_L`, `LpScanState` e `CameraLightSensor`. A solução
implementada restaura o comportamento básico de proximidade para chamadas, não
reproduz toda a fusão Samsung de movimento, inclinação e demais entradas.
O teste temporário rodou com SELinux permissivo; sua política precisa de análise
específica antes de declarar compatibilidade com enforcing.

O ZIP da instalação limpa foi compilado com os quatro patches de proximidade e
o APK de comparação de passos. Pacote preservado em
`/work/flash/lineage-22.2-20261228-sensores-proximidade-final-a12.zip`,
SHA-256 `1bf853a357f1c9e9843012388d25822490d698c6f0d67d3283d8dccc1d1200a5`.
A integridade ZIP foi verificada, e os arquivos do serviço e do APK na árvore
empacotada foram comparados aos resultados compilados. A instalação limpa e a
limpeza foram confirmadas pelo usuário; o recovery registrou `Install completed
with status 0`. A verificação após o primeiro início ainda está pendente.
