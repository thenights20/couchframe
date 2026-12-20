# FrameXTV para TV — biblioteca pessoal (2.0 beta)

Aplicativo Android TV/Google TV para mídia autorizada pelo usuário. Preserva nome, ícone, banner, identificador de pacote e configuração de assinatura do projeto anterior; substitui o site incorporado por catálogo local nativo.

## Como usar
- Adicionar: link HTTPS ou código numérico AFTVnews (aftv.news); se for página, abrir navegador integrado e clicar no download. O aplicativo tenta verificar a URL com GET Range bytes=0-0, sem ler o arquivo completo. Captura downloads HTTP GET compatíveis, não blobs, ZIP, POST, DRM ou páginas que exigem credenciais/cookies do navegador.
- QR Code: celular e TV na mesma LAN. Serviço HTTP local temporário com token aleatório de uso único, confirmação na TV e prazo de dois minutos. Não envie URLs privadas por esse canal sem criptografia.
- TMDB: em Configurações, inserir o **API Read Access Token** da própria conta (não publicar no GitHub). A pesquisa utiliza apenas título e ano inferidos; confira o resultado ou ID manualmente. O vídeo permanece no servidor de origem.
- Player Media3, progressivo MP4/MKV conforme codecs do dispositivo, HLS/DASH sem proteção, retomada, histórico, favoritos, faixas de áudio e legendas. Cache LRU de 128 MiB e buffer de 32 MiB. Resolução registrada a partir da reprodução real, até 4K segundo arquivo, rede e decodificador.
- URLs temporárias podem expirar: abra a origem novamente ou substitua o link na ficha, sem apagar progresso.
- Google Drive e Transfer.it: somente arquivos que o provedor disponibiliza por URL GET HTTPS reproduzível. Arquivos privados, autenticação OAuth do Drive, links blob e downloads em ZIP não estão implementados. A aceitação de Range não garante que todos os seeks funcionem.

## Validação
Código, testes unitários de nomes e reconhecimento de mídia e workflow de build de teste. A release exige execução manual em main com opção publish=true. Testar em TCL Android 12 física antes de considerar produção.
O link Transfer.it fornecido abriu mas ficou carregando, sem arquivo identificável; não houve confirmação de streaming. Nenhuma credencial TMDB fornecida; teste real depende de token válido. Não há teste físico local.

## Créditos
Base MIT: [martin6727/couchframe](https://github.com/martin6727/couchframe), veja LICENSE.
Este produto usa a API TMDB, mas não é endossado nem certificado pelo TMDB. Metadados: https://www.themoviedb.org/. Não somos afiliados ao FrameXTV original.
