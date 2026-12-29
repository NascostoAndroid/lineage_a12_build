# Firmware SM-A125M A125MUBS6CXJ1 (ZTO): o que ele confirma

Arquivo `SM-A125M_A125MUBS6CXJ1_ZTO.zip` (4.552.207.235 bytes,
SHA-256 `1f99fb924fee3dea121002f3a4d0cf68b3717ea78fc67ef26cece46aae2baec7`), changelist CL25461540,
o mesmo numero do kernel do aparelho (`4.19.188-25461540`). Os checksums MD5 internos dos tars do Odin
(AP, BL e CSC) conferem. Mantido fora do Git em `~/a12-work/firmware/A125MUBS6CXJ1/`.

## Particoes (PIT `A12_EUR_OPEN.pit` e `lpdump` do super)

| Particao | Tamanho | Observacao |
| --- | --- | --- |
| boot | 33.554.432 | igual a arvore |
| recovery | 33.554.432 | igual a arvore |
| dtbo | **8.388.608** | o lolipuru usava 16 MiB; corrigido para 8 MiB |
| vbmeta, vbmeta_samsung, vbmeta_vendor | 65.536 cada | |
| super | 5.679.087.616 | igual a arvore |
| grupo dinamico `main` | 5.674.893.312 | igual a arvore (nome do grupo diferente) |
| cache | 209.715.200 | igual a arvore comum |

Dentro do super de fabrica: system 3,69 GB, vendor 618 MB, product 1,07 GB, odm 4 MB. Nao ha system_ext.

## dtbo

Os primeiros 524.111 bytes do `dtbo.img` de fabrica sao identicos ao gerado por `scripts/build-dtbo.sh`.
Os 4.209 bytes finais da imagem de fabrica tem dados nao nulos (provavelmente a assinatura da Samsung).

## Blobs

A lista da arvore comum (`mt6765-common/proprietary-files.txt`, feita para o Tab A7 Lite com Android 14)
tem 1840 entradas; 1043 nao existem no vendor do A12. 856 delas sao parametros de audio `audio_param_huaqin`
do tablet; as outras 187 sao bibliotecas, binarios e firmwares que mudam entre Android 14 e Android 12
ou entre os aparelhos. A lista propria do A12 e gerada em `device/samsung/a12`.
