# Regressão da câmera após recompilar com linux-nascosto

## Diagnóstico em 27/12/2026

A ROM construída diretamente com `docker exec a12-camera-dev` sem definir
`A12_DEBUG_BOOT` iniciou com SELinux **enforcing**. O Android reportou zero
câmeras e o serviço `sec-camera-provider-4-0` não foi observado em execução.
O Aperture fechava ao inicializar. A causa específica da falha de inicialização
do provider ainda precisa ser confirmada por logs de boot; o modo enforcing é
uma diferença comprovada em relação à ROM anterior que funcionava.

A ROM anterior `lineage-22.2-20261227-flash-camera-a12.zip` contém no comando
de boot `androidboot.selinux=permissive`; a ROM nova construída sem a variável
não contém esse parâmetro. `device/samsung/a12/BoardConfig.mk` acrescenta o
parâmetro quando `A12_DEBUG_BOOT=1`. A mesma opção em `device.mk` inclui
`init.a12.debug.rc`, com o serviço root de diagnóstico. O script
`scripts/in-container.sh` já usava essa opção por padrão; a chamada direta ao
container não herdou esse padrão.

Os diretórios de sensores, ISP e CCU da câmera e os DTS do A12 foram
comparados com a árvore nhansp anterior e são iguais; o DTB compilado também
é idêntico. A configuração gerada difere pela opção detectada
`CONFIG_TOOLS_SUPPORT_RELR=y`. Essas verificações não provam que todos os
componentes do kernel são idênticos nem descartam outras causas.

## Reprodução e pendências

`scripts/build-lineage.sh` passa a usar `A12_DEBUG_BOOT=1` por padrão também
quando executado diretamente. Uma compilação com `A12_DEBUG_BOOT=0` continua
possível explicitamente, mas não está validada para a câmera. O modo
permissivo reduz a proteção do SELinux e é apenas a configuração experimental
preexistente; para uso com SELinux enforcing, investigar as negativas e
implementar e testar as políticas necessárias, sem presumir que isso por si só
resolve todas as falhas.

## Instalação e verificação

A ROM com o kernel linux-nascosto e `A12_DEBUG_BOOT=1` foi compilada e seu ZIP
validado; SHA-256 `8b8ad83f1fc68d1e4ae948b72c77757fda9dddddd26e2d86e83b9ceda38dce2c`.
O sideload terminou com status 0, sem limpeza de dados, e preservou o DTBO.
Após reiniciar, `getenforce` confirmou `Permissive`, `uname -r` mostrou
`4.19.325-30124-g2ae9a7f6976d` e o provider da câmera passou a `running`.
O CameraService voltou a reportar cinco câmeras públicas; o Aperture abriu e
registrou conexões com as câmeras 0 e 50, com prévia ativa na 50. Isso confirma
o retorno da detecção e abertura, não a qualidade visual nem o funcionamento
de todas as lentes, resoluções, vídeo e flash, que dependem de testes adicionais.

Na validação seguinte, o Aperture abriu a câmera 50, mas o kernel registrou
`CAMA Lost p1 done`; em seguida o provider morreu com `ERROR_CAMERA_DEVICE` e
foi reiniciado pelo init. O app então passou a fechar imediatamente porque o
CameraService perdeu todos os dispositivos durante a reinicialização. O LED não
foi a primeira causa registrada. O adaptador experimental que anunciava e
encaminhava flash para as câmeras 50/54 foi removido para a próxima build, a
fim de validar a câmera principal com o módulo original antes de retomar o
controle compartilhado do LED.

## Validação final do flash

Na build seguinte, o módulo original de controle foi mantido e foram
acrescentados somente os metadados `FLASH_INFO_AVAILABLE` e os modos AE de
flash para as câmeras auxiliares 50/54. O usuário confirmou que a câmera ficou
funcionando completamente e de forma estável: o botão de flash aparece no modo
foto, o flash fotográfico dispara e o LED de vídeo continua funcionando.
