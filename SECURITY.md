# Segurança
- Adicione apenas arquivos que você está autorizado a assistir. O aplicativo não pesquisa nem distribui fontes de filmes.
- A navegação e a reprodução remota exigem HTTPS, sem ignorar erros de certificado. A WebView não expõe ponte JavaScript nativa, não admite conteúdo local ou acesso a arquivos, nem janelas pop-up; cookies de terceiros desativados.
- O receptor de links é um servidor HTTP temporário na LAN (2 minutos), com token aleatório de uso único e confirmação na tela da TV. Não transmite catálogo ou token TMDB. Não envie links privados por redes não confiáveis; o tráfego local não é criptografado.
- URLs e token TMDB ficam no armazenamento privado do aplicativo, sem envio além dos serviços necessários. Backup Android desativado. Não publique segredos no repositório.
- Links de download podem expirar, exigir login, cookie, blob ou DRM; não tentamos contornar essas restrições. Não instalamos arquivos baixados.
- O APK de teste deve ser verificado antes de instalar; assinatura persistente depende da configuração existente de CI. Não desative o Play Protect.
