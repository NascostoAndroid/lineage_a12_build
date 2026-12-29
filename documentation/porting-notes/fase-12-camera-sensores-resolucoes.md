# Sensores e resolucoes do A125M no LineageOS

## Pesquisa e objetivo (20/12/2026)

O usuario pediu integrar os sensores e todas as resolucoes suportadas diretamente ao LineageOS/Aperture, sem incluir o aplicativo Samsung. A Samsung descreve principal de 48 MP f/2.0, ultra-angular de 5 MP f/2.2 (123 graus), macro de 2 MP f/2.4, profundidade de 2 MP f/2.4 e frontal de 8 MP f/2.2; video FHD a 30 fps. Os 48 MP sao um modo da principal, nao outro sensor.

Fontes primarias:
- https://news.samsung.com/br/tela-grande-cameras-poderosas-e-bateria-de-longa-duracao-samsung-apresenta-galaxy-a02s-e-galaxy-a12-no-brasil
- https://www.samsung.com/sg/business/smartphones/galaxy-a/galaxy-a12-a125-sm-a125fzkhxsp/
- https://www.samsung.com/hk_en/news/product/entry-level-smartphone-galaxy-a12/

Ha variantes norte-americanas A125U de 16 MP; suas fichas nao representam o A125M. Neste aparelho, o driver e os metadados privados identificam S5KGM2 e modo 8000x6000.

## Enumeracao da HAL Samsung

`getCameraIdList` no provider Samsung descarta IDs maiores que 19. O metodo privado `sehGetCameraIdList` nao tem esse filtro. Na biblioteca original A125MUBS6CXJ1, a comparacao esta em 0x1aa3c e o salto em 0x1aa40. O teste substituiu somente esse salto por NOP; o provider padrao enumerou os sete dispositivos ja existentes. `vendor.camprovider.enable_hidden=1` sozinho nao resolveu; o patch de enumeracao funciona tambem com essa propriedade vazia apos reboot.

| ID | Sensor/modo | Tamanho JPEG maximo anunciado | Estado inicial |
|---|---|---|---|
| 0 | S5KGM2 principal | 4000x3000; 8000x6000 somente na lista privada | Foto 12 MP e video FHD passaram |
| 1 | SR846D frontal | 3264x2448 (high-resolution) | Foto 8 MP passou |
| 2 | SR846D frontal recortada | 2640x1980 (high-resolution) | Mesmo sensor frontal |
| 23 | Camera logica principal + profundidade | 4000x3000 | Foto 12 MP passou; physical IDs 0 e 52 |
| 50 | GC5035 ultra-angular | 2576x1932 | Foto 5 MP e video passaram |
| 52 | GC02M1B mono/profundidade | 1600x1200 (high-resolution) | JPEG 2 MP passou |
| 54 | GC02M1 macro | 1600x1200 (high-resolution) | Passou apos corrigir headers do kernel |

Inventarios completos e logs em `logs/device/camera-codex/all-cameras-inventory*.txt` e `all-cameras-dump.txt`, fora do Git. O inventario lista todos os tamanhos JPEG normal/high-resolution, YUV, video, RAW e profundidade anunciados, separando-os de capturas validadas. As listas da HAL podem incluir tamanhos de video acima do limite do encoder.

## Alimentacao da macro

O Makefile pai de imgsensor usava CONFIG_ARCH_MTK_PROJECT (a12_eur_open_w00_r07), mas o Makefile filho selecionava aat_v12 via CONFIG_CAMERA_AAT_V12. Assim, parte do driver incluia o header generico, sem MIPI_SWITCH, e outra parte usava o header AAT com enums MCLK e arrays diferentes. O log da macro mostrava MCLK pin=9 despachado ao hw_id=0 (regulador), seguido por falhas I2C.

Kernel `bff56de5c77c`, patch 0044: o Makefile pai agora respeita CONFIG_CAMERA_AAT_V12. O .cmd compilado confirmou o header AAT em imgsensor_hw.o. Atualizacao somente de boot instalada: `/work/flash/a12-camera-aux-boot-20261220.zip`, SHA-256 `4ce964ce1428c2a8628a4f0d4a7bec739d05db46a9dfad8831cc02527fb8b998`. Macro passou em JPEG real 1600x1200 + 100 buffers e video 1280x720. Principal 4000x3000, frontal 3264x2448 e video principal 1920x1080 tambem passaram nesse kernel.

## Adaptador Camera2 e matriz de resolucoes

Pedir 8000x6000 apenas pelo ImageReader resultou em JPEG 1920x1080: o framework escolheu outro tamanho porque 48 MP nao esta no mapa publico. O probe agora confere os limites reais do JPEG e falha se diferirem da resolucao solicitada.

O adaptador experimental em `device/samsung/a12/camera/` carrega a HAL original como `camera.mt6765.stock.so` e publica o modo JPEG 8000x6000 que a propria tabela privada Samsung anuncia. Foi integrado a PRODUCT_PACKAGES como camera.a12. As capturas posteriores confirmaram JPEG 8000x6000 decodificavel e remosaic real, conforme abaixo.

### Progresso do adaptador e do Aperture

A primeira captura 8000x6000 era somente uma imagem ampliada: o plugin registrava `disable remosaic` no teste incompleto de appISOSpeed. O seletor `vendor.debug.camera.remo.enable=1` ativou o caminho real: logs `Run_4pixelproc` com 8000/6000, buffers RAW de 96 MB e JPEG de 32,8 MB. O adaptador agora seleciona esse processamento somente quando ha stream JPEG 8000x6000 na camera 0, e volta para -1 (automatico de fabrica) nas demais sessoes e no fechamento. `vendor.remo.enable=1` nao foi necessario e ficou em 0.

A HAL Samsung exporta HMI de 368 bytes; o `camera_module_t` generico do Android 15 tem 344. O adaptador preserva tambem os tres callbacks privados nos 24 bytes finais. Copiar somente a parte padrao fazia um callback privado chamar acidentalmente a funcao open do adaptador, abrindo a camera 0 durante a enumeracao e causando CAMERA_IN_USE. A estrutura completa corrigiu isso; abertura, configuracao, captura e fechamento foram validados, incluindo remosaic real.

O adaptador tambem adiciona as resolucoes JPEG da tabela privada Samsung que nao estavam no mapa publico, sem ultrapassar as dimensoes maximas ja anunciadas em cada dispositivo (exceto o modo 8000x6000 comprovado da principal). O inventario passou a ter 156 combinacoes JPEG nos sete IDs. A matriz terminou: 156/156 combinacoes JPEG e 101/101 combinacoes de video aprovadas, com dimensoes reais e decodificacao verificadas. Videos foram limitados a 1920x1080 conforme o limite do aparelho; nao sao testes de todas as combinacoes simultaneas de streams ou de todos os controles Camera2.

Patches do Aperture adicionam opcao de resolucao por camera nas configuracoes, nomes de lentes no seletor e defaults explicitos (principal 12 MP, frontal 8 MP). A camera 2 e oferecida como selfie recortada, e o ID 23 logico fica fora do seletor por duplicar principal + profundidade. A profundidade pode ser visualizada isoladamente como sensor monocromatico; isso nao significa que o processamento de retrato Samsung foi portado.

A sequencia de force-stop/reabertura na matriz deixou a tela bloquear entre atividades. O teste foi pausado e `svc power stayon true` aplicado temporariamente apos salvar o valor original (0) em `out/camera-probe/original-stay-awake.txt`. Restaurar esse valor ao concluir. As falhas com CameraService isUidVisible=0 foram repetidas apos desbloqueio, sem alterar AppOps nem privacidade.

Durante o preparo do pacote, foi corrigido `setup-lineage-tree.sh` para usar como referencia o DTBO original de 8 MiB, SHA-256 `5da2711e82cc8e75758c47d56cfb88cbde3c89344dc0e437dd1323c691c3f8a3`. O DTBO gerado por build-dtbo.sh serve para diagnostico e nao deve ser instalado. O boot-only instalado para testar a macro preservou a particao DTBO.


## Integracao final e aplicativo opcional

O usuario esclareceu que nao pretende manter um aplicativo de camera proprio. O backend publica sensores e resolucoes pela Camera2; qualquer aplicativo capaz de selecionar esses IDs e tamanhos pode utiliza-los. O Aperture com seletor fica mantido por enquanto, por solicitacao expressa. Seu patch e opt-in: overlay do A12 habilita o recurso, e as preferencias usam somente tamanhos JPEG publicados pela API padrao. Isso nao garante que todo aplicativo de terceiros ofereca todos os modos na interface.

O patch comum 0011 inclui perfis de gravacao para IDs 23, 50, 52 e 54. Principal, frontal e ultra-angular suportaram FHD nos testes. Macro e profundidade suportaram ate 1440x1080; seus perfis HIGH usam esse tamanho, preservando 720p e omitindo o perfil exato 1920x1080. Os perfis precisam ser conferidos apos instalar a ROM, pois o processo Android pode manter o XML antigo em cache.

O Aperture instalado para teste salvou principal em 4000x3000 e 8000x6000, ultra em 2576x1932 e macro/profundidade em 1600x1200. A profundidade e uma imagem monocromatica independente; nao foi implementada a fusao/retrato proprietaria Samsung. As cameras nao precisam funcionar todas simultaneamente para produzir uma foto da principal.

A HAL original foi renomeada com SONAME `camera.mt6765.stock.so`, e o adaptador exporta HMI de 368 bytes como `camera.mt6765.so`. O APK final e o overlay foram compilados com o patch Aperture `9448d4c`; o kernel e `bff56de5c77c`.

O DTBO funcionando no aparelho tem SHA-256 `755a1a68d667e9486f19d1944adcc51f3a6e154e2c8f993bff3ec365200f870b`, diferente da referencia acima. A OTA do A12 omite dtbo.img e qualquer escrita nessa particao; preserva o DTBO instalado. Os ajustes de camera estao no DTB base do boot. Nenhuma verificacao de assinatura foi alterada. Em build incremental, apos alterar releasetools.py, foi necessario atualizar sua copia no target_files/META e tocar target_files.zip.list para regenerar a OTA.

## Pacote final instalado (validacao apos reboot pendente)

- ROM: `/work/flash/lineage-22.2-20261220-all-cameras-a12.zip`
- SHA-256: `b2653673b2e3d8e47d40624bb47490a8065319620ed146b818308f7b5ac4b376`
- Aperture opcional: `/work/flash/Aperture-A12-resolucoes.apk`
- SHA-256 APK: `8fdff9138f0931896f7982b7160007dc542e8cd96fd6214233726aa4f84d73fc`
- CRC integral do ZIP aprovado; sem entrada dtbo.img e com mensagem de preservacao no updater-script.
- Sideload completo concluiu com codigo 0 e Total xfer: 1.00x; reboot solicitado.
- Pendencias: conferir persistencia sem bind mounts, perfis de video, capturas de regressao; restaurar stay_on_while_plugged_in=0 e principal 12 MP, remover probe.


Resultados por Camera2 ID (fotos/videos aprovados): 0=28/14, 1=24/14, 2=20/14, 23=31/14, 50=23/15, 52=15/15, 54=15/15. Os relatorios e midias estao em `/work/logs/device/camera-codex/matrix-final-photo/` e `matrix-final-video/`. O firmware CCU final continua intacto, SHA-1 `72e8ad55168f980086de24a76e59b4d58dd9af34`.

Validacao do preparo: shell syntax dos scripts, git diff --check fora dos patches exportados e git apply --reverse --check dos patches kernel 0044, common 0010/0011 e Aperture passaram. A compilacao completa terminou com sucesso (`camera-all-resolutions-rom-8.log`).


Primeira verificacao apos instalar: Android concluiu o boot (`sys.boot_completed=1`), kernel `4.19.325-gbff56de5c77c`, CameraService enumerou sete dispositivos, nenhum bind mount em /vendor/lib64, adaptador e HAL stock presentes diretamente no vendor. SHA-256 da particao DTBO permaneceu `755a1a68d667e9486f19d1944adcc51f3a6e154e2c8f993bff3ec365200f870b` e CCU manteve o SHA-1 acima. Relatorio: `/work/logs/device/camera-codex/final-installed-backend.txt`. Usuario ainda RUNNING_LOCKED: capturas e inventario de perfis aguardam desbloqueio normal.


## Ajuste encontrado na verificacao pos-reboot

As oito capturas de regressao passaram (principal 12/48 MP e IDs 1, 2, 23, 50, 52, 54 nos maximos respectivos). O inventario persistente confirmou os perfis novos das auxiliares, mas revelou que a frontal ID 1 ainda herdava HIGH=720p e 1080p ausente do Tab. A Camera2 gravava FHD; portanto o limite estava no XML dos perfis, e nao no sensor.

O XML completo agora pertence ao A12 em `device/samsung/a12/media/media_profiles_V1_0.xml`, com frontal HIGH/1080p em 1920x1080. O patch common 0011 apenas escolhe esse arquivo quando TARGET_PRODUCT=lineage_a12 e conserva o XML original para o Tab. Isso tambem isola os demais perfis auxiliares deste porte. Compilacao incremental 9 iniciada; instalar o pacote corrigido e conferir o inventario novamente antes de concluir.


Regressao da ROM instalada: 8/8 fotos e 7/7 videos passaram com resolucao exata e decodificacao. O primeiro teste frontal de video foi interrompido por force-stop do proprio diagnostico; repetido sozinho, passou em 1920x1080. Relatorios finais em `final-installed-photo/` e `final-installed-video/`. A preferencia do Aperture foi restaurada para principal 4000x3000 pela interface de configuracoes.


A compilacao 9 nao continha a alteracao da frontal: a nova pasta media ainda nao estava copiada para a arvore Lineage e TARGET_DEVICE nao estava definido durante a leitura inicial do produto. Corrigido para TARGET_PRODUCT=lineage_a12, copiado o XML e preparado novo build incremental. Nao instalar o pacote da compilacao 9. Conferir explicitamente HIGH e 1080p da frontal no XML staged antes de aceitar o proximo pacote.


A matriz completa de tamanhos comprovados foi registrada em [camera-a125m-resolucoes-validadas.tsv](camera-a125m-resolucoes-validadas.tsv): 257 linhas de resultados, separadas por tipo, ID e dimensoes. Ela corresponde aos arquivos reais da matriz final e nao a uma lista de resolucoes apenas anunciadas. Na verificacao apos reboot, o Aperture salvou tambem JPEG 4000x3000 (MediaStore ID 1000000037). Flash voltou a automatico; modo de foto principal voltou a 12 MP.


## Pacote com perfil frontal Full HD corrigido

Compilacao 10 concluida com sucesso. XML staged e target_files conferidos: frontal ID 1 HIGH/1080p=1920x1080, 30 fps. CRC integral da OTA aprovado e DTBO novamente ausente do ZIP, com preservacao explicita no updater-script.

- ROM corrigida: `/work/flash/lineage-22.2-20261220-all-cameras-fhd-a12.zip`
- SHA-256: `bf14e8c99c6de19f8bcf21fa5c84c5d488eceaaafe5943155446067bb1567a67`
- Ainda nao instalada: o aparelho desapareceu do ADB antes do comando de reboot para sideload. Aguardando verificar cabo/estado com o usuario; a ROM anterior segue com fotos e videos aprovados, mas perfil frontal HIGH=720p.
- Nenhum teste de captura esta em andamento. Aperture principal=12 MP e flash=auto; stay_on_while_plugged_in continua temporariamente ativado. Probe ainda instalado para conferir o perfil apos o proximo reboot; remover e restaurar stay-on=0 ao concluir.
