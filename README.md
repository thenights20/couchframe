# FrameXTV para TV — biblioteca pessoal (2.0 beta4)

Aplicativo Android TV/Google TV para mídia autorizada pelo usuário. Preserva nome, ícone, banner, identificador de pacote e configuração de assinatura do projeto anterior; substitui o site incorporado por catálogo local nativo.

## Como usar
- Adicionar: link HTTPS ou código numérico AFTVnews (aftv.news); se for página, abrir navegador integrado e clicar no download. O aplicativo tenta verificar a URL com GET Range bytes=0-0, sem ler o arquivo completo. Captura downloads HTTP GET compatíveis, não blobs, ZIP, POST, DRM ou páginas que exigem credenciais/cookies do navegador.
- QR Code: celular e TV na mesma LAN. Serviço HTTP local temporário com token aleatório de uso único, confirmação na TV e prazo de dois minutos. Não envie URLs privadas por esse canal sem criptografia.
- TMDB: em Configurações, inserir o **API Read Access Token** da própria conta (não publicar no GitHub). A pesquisa utiliza apenas título e ano inferidos; confira o resultado ou ID manualmente. O vídeo permanece no servidor de origem.
- Player Media3, progressivo MP4/MKV conforme codecs do dispositivo, HLS/DASH sem proteção, retomada, histórico, favoritos, faixas de áudio e legendas. Sem cache de vídeo em disco; buffer alvo de 32 MiB. MP4/MKV e outros progressivos usam requisições HTTPS de até 4 MiB com validação obrigatória de HTTP 206. Resolução registrada a partir da reprodução real, até 4K segundo arquivo, rede e decodificador.
- URLs temporárias podem expirar: abra a origem novamente ou substitua o link na ficha, sem apagar progresso.
- Transfer.it: consulta de metadados de links públicos e resolução autorizada do endereço por arquivo, renovado ao abrir o player. Google Drive: links públicos /file/d, /open e /uc são normalizados para o endereço de download autorizado, preservando resourcekey. Se aparecer uma confirmação oficial, use o navegador. Nunca são fabricados tokens de confirmação. Somente arquivos disponibilizados por URL GET HTTPS reproduzível. Arquivos privados, autenticação OAuth do Drive, links blob e downloads em ZIP não estão implementados. A aceitação de Range não garante que todos os seeks funcionem.

- Navegador: clique em Play e depois **Capturar streaming**. O aplicativo examina as fontes HTML5 e requisições GET de MP4, MKV, HLS e DASH; ignora blobs, segmentos isolados e fontes protegidas. Não exporta cookies ou autenticação.
- Atualizações: Configurações > Verificar atualização do APK. Confere a versão, pacote, SHA-256 e certificado do APK instalado antes de abrir o instalador Android. Requer uma chave permanente nos secrets do GitHub Actions para atualizar sem reinstalar. Um APK com assinatura diferente é sempre recusado.

## Validação
Código, testes unitários de nomes e reconhecimento de mídia e workflow de build de teste. A release Beta 4 é publicada no branch de streaming somente após os testes, build e verificação de assinatura no workflow. Testar em TCL Android 12 física antes de considerar produção.
O teste de acesso parcial do Transfer.it utiliza um arquivo MKV de 56,8 GB; não se realiza download integral. A reprodução no aparelho ainda depende de testes físicos e dos codecs suportados. Nenhuma credencial TMDB fornecida; teste real depende de token válido. Não há teste físico local.

## Créditos
Base MIT: [martin6727/couchframe](https://github.com/martin6727/couchframe), veja LICENSE.
Este produto usa a API TMDB, mas não é endossado nem certificado pelo TMDB. Metadados: https://www.themoviedb.org/. Não somos afiliados ao FrameXTV original.


## Beta 4
- Player TV com controles nativos, foco destacado, avanço de 10/30/60 s, tempo e buffer, atalhos de mídia, faixas disponíveis, tamanho de legenda, velocidade, seleção de episódios já cadastrados por SxxExx e reconexão limitada.
- Tela inicial com destaque, continuar assistindo, favoritos e categorias.
- BitTorrent experimental v1 (inclusive híbrido com hashes v1), magnet com trackers UDP/HTTPS, .torrent via seletor ou URL HTTPS. Somente trackers e peers públicos IPv4, TCP, sem DHT, PEX, uTP ou upload de peças. O endereço IP fica visível para participantes. Torrents privados/v2-only não suportados. A disponibilidade depende de peers que ofereçam metadados e peças a clientes sem upload.
- O player solicita somente a peça necessária, valida SHA-1, mantém LRU de 48 MiB em RAM (nenhum vídeo em disco), com peças de até 8 MiB e buffer-alvo Media3 de 32 MiB. Seleção de arquivo; metadados são preservados, peças descartadas ao sair. Não garante reprodução 4K em redes/peers lentos.
- Testes JVM usam torrent sintético e peer de loopback; nenhum conteúdo comercial é usado. Testes físicos da TV e de swarms públicos ficam pendentes.

## Beta 5 — Cinematic Glass e painel
- Painel HTML autônomo (web/FrameXTV-Painel.html), sem backend. Abra o arquivo baixado em navegador no computador. Usa a API HTTPS do GitHub diretamente, com token apenas em memória. Navegadores móveis que não executam HTML local precisam hospedar apenas o código estático do painel por uma origem confiável (nunca os dados/tokens).
- Crie um repositório privado separado, inicializado com README, por exemplo `thenights20/framextv-library`. Não use o repositório público de código. Gere dois fine-grained PATs restritos ao repositório privado: Contents read/write para o painel, Contents read para a TV. O painel salva `framextv-library.json`. Adicione uma entrada; na TV, Configurações > Configurar biblioteca GitHub privada; depois Sincronizar. Novos links aparecem para confirmação e teste pelo player. Alterações/exclusões do painel não sobrescrevem nem apagam cópias locais na TV. Consulte links expirados e permissões do provedor. Não há controle remoto de reprodução.
- TMDB: use token de leitura renovado em Configurações. Android Keystore protege credenciais locais e migra token legado. Painel não grava token no catálogo. Pesquisa filmes e séries, seleção manual. Metadados de episódio específicos ainda não disponíveis.
- Qualidade: máximo anunciado pela fonte somente quando Media3 lê as faixas; sem confiar no nome. Mostra a resolução ativa separadamente. Original seleciona a maior faixa suportada; Automática usa adaptação; escolhas explícitas somente nas faixas disponíveis. Sem transcodificação. HDR PQ/HLG e Dolby Vision quando sinalizados; não infere HDR10+ nem qualidade nativa.
- DHT IPv4 get_peers experimental, consulta limitada sem anunciar peças, rotação de trackers. Sem PEX, uTP, upload ou arquivos de vídeo em disco. Testes de swarm público e TV física pendentes.
- Backup em Configurações exporta JSON escolhido pelo usuário e restaura por mesclagem, com metadados torrent; sem credenciais ou vídeo. Arquivo contém links privados.
- Verificação automática de atualizações a cada seis horas enquanto o app está aberto (fora do player/navegador), ETag, validação de hash, certificado, pacote e versão. Aviso sem download automático.
- Assinatura: a chave de teste das versões anteriores não é recuperável pelo APK. Não remova a instalação atual. Para emitir a primeira release com chave permanente, o dono deve configurar os secrets com `scripts/configure-signing.ps1` (Windows, JDK e GitHub CLI autenticado). Guarde a chave e senha em backup privado. Execute o workflow manual no branch `dev/personal-streaming-v2` com publish=true. O script gera uma nova chave, não permite atualização por cima de uma assinatura antiga diferente; uma migração de biblioteca deve ser resolvida antes de retirar a instalação antiga. Releases sem secrets são candidatos explicitamente incompatíveis com o canal de atualização automática.
Para hospedar o painel online no GitHub Pages (opcional), habilite Settings > Pages > Deploy from a branch > dev/personal-streaming-v2 > /docs. Somente o código estático é público; a biblioteca e os tokens permanecem privados. A publicação do Pages depende da configuração pelo proprietário.
