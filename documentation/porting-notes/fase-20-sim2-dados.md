# SIM 2: dados móveis no A125M

Em 27/12/2026, com um chip Vivo no slot 2 e o slot 1 vazio, a ROM detectou
o chip e registrou na rede, mas `setPreferredDataModem(1)` terminava em
`INTERNAL_ERR`. Chamadas funcionavam conforme teste do usuário. A configuração
do Android selecionava a interface de rádio 1.1 por versão, embora a troca para
o segundo modem falhasse com o RIL original Samsung.

A correção usa, apenas em `Build.DEVICE == a12`, o caminho já existente de
controle de dados por telefone (`ALLOW_DATA`) no lugar de
`SET_PREFERRED_DATA_MODEM`. Está em
`patches/lineage/frameworks/opt/telephony/0001-telephony-use-per-phone-data-control-for-Galaxy-A12.patch`.
O build foi instalado por sideload sem apagar dados; o recovery confirmou
`Install completed with status 0`.

Após reiniciar, o RIL respondeu com sucesso a `ALLOW_DATA` para o segundo slot;
`mActiveDataSubId=1` e o Android reportou conexão móvel validada em LTE. Em
seguida, com preferência temporária apenas para UMTS, reportou conexão móvel
validada em HSPA. A preferência original (GSM/WCDMA/LTE) foi restaurada e a
rede voltou a LTE. O usuário confirmou que o Fennec navegou pelo SIM 2. Depois
trocou o mesmo chip para o SIM 1 e relatou que o outro slot funcionou; o Android
confirmou dados móveis conectados e validados em LTE no SIM 1. O teste usou um
chip de cada vez: alternância de dados e chamadas com dois chips simultâneos ainda
requer validação. Uma ligação no SIM 2 antes da atualização funcionou; chamadas
após a atualização ainda requerem confirmação específica.

Com Wi-Fi desligado, uma requisição HTTPS feita pelo aparelho ao serviço de
verificação de conectividade respondeu HTTP 204. O Fennec preinstalado fechava
por não encontrar `libjnidispatch.so`; uma instalação de atualização do mesmo
APK (`adb install -r --no-incremental`) preservou seus dados e o processo abriu.
A falha do navegador era independente da rede móvel.

Na ROM seguinte, a preparação extrai as bibliotecas arm64 do APK para uma
pasta identificada pelo SHA-256 do próprio APK; a build instala as 17 bibliotecas
ao lado do aplicativo sem modificar sua assinatura. `productimage` compilou e
os arquivos instalados foram comparados com os extraídos; após o sideload, as
17 bibliotecas estão em `/product/app/FennecFDroid/lib/arm64`. Ainda falta
validar a abertura da versão de sistema após uma instalação limpa, pois existe
uma atualização do Fennec instalada em `/data` preservando os dados do usuário.

O Android detectou remoção e reinserção do SIM com o aparelho ligado, mas
`config_hotswapCapable=false` fazia aparecer um pedido de reinício. Após a
reinserção no SIM 2, o chip se registrou em LTE e a internet respondeu HTTP 204
sem reboot. Um overlay do A12 define essa opção como verdadeira; após o sideload,
`cmd overlay lookup` confirmou seu valor efetivo. Posteriormente o usuário
confirmou que o chip funciona sem reiniciar.

A ROM combinada foi instalada com status 0 e dados preservados. ZIP em
`/work/flash/lineage-22.2-20261228-sim-hotswap-fennec-a12.zip`, SHA-256
`a69df3e15009bab122635102fd2989e08c1b0252903f75f99f7c95f1a5280b5d`.
Após o reboot, o SIM 2 voltou a conectar em LTE com HTTP 204. O Wi-Fi foi
deixado desligado e os dados móveis do chip ligados para os testes.

O ZIP de teste de dados instalado tem SHA-256
`f53480c348104044874b7fca75e21dcfc75cc6b93a1792633ab5d883798fbfd1`.
Dados móveis do chip foram habilitados durante os testes.

## Sensores: comparação inicial com fábrica

Na ROM em execução, `dumpsys sensorservice` listou 14 sensores. O inventário
original em `documentation/hardware/sm-a125m-adb-2026-11-21.md` listava 20.
Os nomes registrados em fábrica que não apareceram na consulta atual foram
`Camera Light Sensor`, `A96T3X6 Grip sensor`, `A96T3X6 Grip sensor for sub`,
`Ear Hover Proximity Lite Sensor`, `LP Scan State(Protos Lite)` e
`Motion Sensor`. O acelerômetro está emitindo leituras e `Hover Proximity`
está listado. A ausência de nomes pode envolver sensores virtuais e serviços
Samsung: investigar a enumeração e testar brilho automático, proximidade
em chamada e grip antes de concluir que há falha de hardware ou de driver.
