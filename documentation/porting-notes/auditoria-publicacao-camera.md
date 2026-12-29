# Inventário preliminar para publicação — câmera A125M

Data: 27/12/2026. Levantamento técnico para orientar revisão jurídica, não parecer nem autorização de redistribuição. A licença e a proveniência devem ser verificadas por arquivo e versão, inclusive arquivos fora da câmera e partes incorporadas a imagens. A presença de um binário numa lista de extração não prova, por si só, que seu código-fonte seja fechado ou que sua redistribuição seja proibida.

## Resultado para a ROM atual

`/work/flash/lineage-22.2-20261227-flash-camera-a12.zip` contém sistema e imagens que incluem arquivos fornecidos por fabricantes. O manifesto `device/samsung/a12/blobs-a12-camera.txt` tem 43 entradas não comentadas; as 43 saídas foram encontradas na árvore target-files da build. São entradas, não 43 pacotes juridicamente classificados nem prova de que todos sejam indispensáveis ou sem licença de redistribuição. Além disso, a lista gerada do A12 tem 99 entradas e a lista comum mt6765 tem 858 entradas não comentadas, para várias funções, com possíveis sobreposições: não somar como contagem de itens únicos ou itens comprovadamente proprietários. Há ainda outras origens que precisam de inventário.

O repositório `/project` tinha 229 caminhos rastreados; nenhum terminou nas extensões .apk, .aar, .so, .ko, .img, .bin, .zip, .jar, .dat, .br ou .dex na inspeção. Esse filtro é insuficiente para provar ausência de binários ou conteúdo protegido: examinar tipos reais, arquivos grandes, submódulos, LFS, histórico Git, documentos, logs, imagens, dados pessoais e arquivos não rastreados antes de publicar. O diretório de trabalho, `vendor/`, firmwares, build output e APKs externos não se tornam publicáveis por estarem fora do repositório.

## Câmera: demanda de licença, substituição ou exclusão

| Grupo em target-files | Situação técnica | Tratamento até verificar licença |
|---|---|---|
| `vendor/bin/hw/vendor.samsung.hardware.camera.provider@4.0-service_64` e bibliotecas `vendor.samsung.hardware.camera.*` | Provider Samsung da câmera em uso | Identificar titular, versão e termos de redistribuição; se não houver autorização, não hospedar o binário. Um substituto aberto seria um projeto de engenharia separado. |
| `vendor/lib64/hw/camera.mt6765.stock.so`, `libmtkcam_device3_legacy.so`, bibliotecas `libmtkcam*` do comum | HAL e bibliotecas Samsung/MediaTek usadas na pilha; correções de dependência em binários durante a extração | Verificar termos de distribuição **e modificação** das versões usadas. Sem licença apropriada, obter autorização ou substituir/remover; não podemos relicenciar código alheio. |
| `vendor/firmware/lib3a.ccu` | Firmware CCU usado pela build, obtido da árvore comum de outro aparelho; original do A12 falhou nos testes | Identificar titular/licença específica e permissão de uso/redistribuição. Sem ela, buscar alternativa licenciada ou fonte compatível; substituição exige validar captura e vídeo. |
| `*_mipi_*_tuning.so` das câmeras | Ajustes de sensores usados pela pilha do fabricante | Verificar proveniência e licença por arquivo; substituição exige ajustes de ISP e validação de qualidade. |
| `libBeauty*`, `libbeautyshot.arcsoft.so`, `libDualCamBokehCapture*`, `libdualcam_refocus_*`, `libhigh_dynamic_range_bokeh.so` e outras bibliotecas de processamento | Incluídas no manifesto; uso e indispensabilidade individual não demonstrados | Verificar titulares e licenças. Candidatas a retirada mediante testes de dependências; não alegar que são dispensáveis antes da regressão. |
| `libtvm*`, `android.hardware.camera.*-legacy.so`, `camera.device@*.so` e demais dependências | Há binários de firmware na lista; alguns nomes correspondem a projetos que podem ter código aberto | Analisar licença e proveniência da versão exata. Não classificá-los automaticamente como proprietários só pelo nome ou por estarem no dump. |

Inventário integral de entradas específicas da câmera: `device/samsung/a12/blobs-a12-camera.txt`. Firmware e implementações de áudio, GPU, rádio, conectividade, codecs e outros componentes fora da câmera também exigem auditoria na ROM inteira.

## Código aberto e obrigações

- `device/samsung/a12/camera/camera_module.c`: licença declarada Apache-2.0; nosso código ajusta metadados e encaminha para a HAL original, que é independente. Manter licença e avisos.
- Aperture e patches locais: verificar cabeçalhos e proveniência por arquivo; arquivos principais declaram Apache-2.0. Preservar licenças, atribuições, avisos e identificação de alterações quando aplicável.
- `third_party/aperture-depth`: código próprio com Apache-2.0; OpenCV 4.14.0 e dependências têm licenças e avisos em `third_party/aperture-depth/licenses`. Conferir componentes efetivamente incluídos no APK e seus termos antes da distribuição.
- Kernel e drivers: auditar cada arquivo, seus cabeçalhos e licenças; o kernel distribuído normalmente exige cumprir GPLv2 conforme aplicável, inclusive disponibilização correspondente do código-fonte e scripts necessários. Os drivers SM5714 inspecionados declaram GPLv2. Verificar também possíveis blobs embutidos na imagem `boot`.
- Direitos sobre marcas, imagens, patentes, termos de firmware e permissões de modificações são questões distintas das licenças de software; revisão profissional é recomendada.

Referências primárias: https://www.apache.org/licenses/LICENSE-2.0.html ; https://www.kernel.org/doc/html/latest/process/license-rules.html ; https://source.android.com/docs/setup/download .

## Caminhos para publicação

1. Publicar apenas código e scripts após auditoria de conteúdo e licenças. Scripts de extração já existem, mas auditar sua proveniência e conteúdo; orientar usuário a fornecer seus próprios arquivos não concede automaticamente direitos de uso ou modificação.
2. Publicar imagem completa atual somente depois de obter e documentar direitos de distribuição e, quando necessário, modificação dos componentes incluídos e cumprir licenças dos componentes abertos.
3. Produzir uma imagem sem os arquivos de direitos não resolvidos; ela pode não ter câmera ou outros recursos. Para manter tais recursos, implementar substitutos sob licença adequada ou fornecer componentes com autorização. Adaptador aberto não substitui a HAL proprietária.

Não foi feita uma análise arquivo a arquivo de todos os componentes da ROM, nem verificação jurídica de contratos/licenças Samsung, MediaTek ou outros titulares; nenhum ZIP foi autorizado para publicação por este levantamento.
