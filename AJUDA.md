# Ajuda do Torii

Respostas rápidas para as dúvidas mais comuns. Não achou o que precisa? Abra um pedido em [Issues](https://github.com/lohanlilson/Torii/issues).

## Primeiros passos

1. Na primeira abertura, o Torii cria a própria pasta para backups e capítulos baixados. Se você já usa o Torii, entre com o Google ali mesmo para restaurar tudo.
2. O repositório de extensões Keiyoushi já vem instalado. Vá em **Navegar → Extensões** e instale as fontes que você usa (o app mostra só as fontes em português do Brasil).
3. Abra uma fonte em **Navegar → Fontes**, procure um título e toque em **Adicionar à estante**.
4. Vindo de outro leitor de mangás? Faça um backup nele e restaure no Torii em **Você → Configurações → Dados e armazenamento**, ou direto na primeira abertura.

## Armazenamento

O Torii guarda tudo na pasta dele, `Android/media/<app>/Torii` (ou na que você escolher nas configurações): os backups automáticos (pasta `autobackup`), os capítulos baixados (`downloads`) e a fonte local (`local`).

Para trocar a pasta: **Você → Configurações → Dados e armazenamento → Local de armazenamento**. Os arquivos da pasta antiga não são movidos sozinhos; copie as pastas para o novo local se quiser mantê-los.

A pasta criada pelo Torii é apagada pelo Android se você desinstalar o app. Para manter os downloads, escolha outra pasta nas configurações; a conta Google guarda a estante e os backups.

Se você escolheu outra pasta e o Android apagar a permissão dela (acontece ao limpar dados ou trocar de celular), escolha a pasta de novo no mesmo menu.

## Fonte local

Para ler arquivos que você já tem no celular (CBZ, ZIP, RAR, EPUB ou pastas de imagens):

1. Dentro da pasta do Torii, abra a pasta `local`.
2. Crie uma pasta para cada título, por exemplo `local/Nome do Mangá/`.
3. Coloque os capítulos dentro dela, um arquivo ou uma pasta por capítulo.
4. Opcional: coloque uma imagem `cover.jpg` na pasta do título para usar como capa.

Depois, abra **Navegar → Fontes → Fonte local**.

## Trocar de fonte

Quando uma fonte sai do ar ou para de atualizar, dá para passar seus títulos para outra sem perder o progresso:

1. **Navegar → Migração**, escolha a fonte antiga.
2. Selecione os títulos e toque em migrar.
3. O Torii procura o mesmo título nas outras fontes instaladas; confira a correspondência e confirme.

Capítulos lidos, categorias e rastreamento são levados junto.

## Rastreadores

O Torii sincroniza o progresso de leitura com **AniList**, **MyAnimeList** e **MangaUpdates**.

1. **Você → Configurações → Rastreamento** e entre na sua conta.
2. Na página de um título, toque no botão de rastreamento e vincule ao título certo no serviço.
3. A partir daí, cada capítulo lido atualiza o progresso lá também.

## Cloudflare

Alguns sites usam uma verificação de segurança (Cloudflare) que bloqueia o app. Quando aparecer erro de Cloudflare:

1. Abra o título ou a fonte e toque no ícone de **WebView** (o globo).
2. Espere a página carregar e passe pela verificação, se aparecer.
3. Volte e tente de novo.

Se continuar falhando, atualize o **Android System WebView** e o **Chrome** na Play Store e tente outra vez.

<a id="atualizar-a-biblioteca"></a>

## Atualizar a estante

O Torii avisa quando uma atualização vai buscar muitos títulos da mesma fonte de uma vez. Muitas requisições seguidas podem fazer o site bloquear temporariamente o seu acesso. Para evitar:

- Use categorias e atualize uma de cada vez.
- Em **Você → Configurações → Estante**, desligue a atualização de títulos concluídos ou que você não está lendo.
- Evite baixar centenas de capítulos de uma só vez da mesma fonte.

## Agenda

A tela **Próximo** (ícone de calendário em **Atualizações**) estima quando sairão os próximos capítulos, com base no ritmo de lançamentos de cada título. É só uma previsão: atrasos e pausas da scan não aparecem ali.

## Problemas

- **Título sem capítulos ou com erro:** abra no WebView para conferir se o site está no ar; se o site mudou de endereço, atualize a extensão em **Navegar → Extensões**.
- **Extensão sumiu ou não instala:** em **Navegar → Extensões**, puxe a tela para baixo para atualizar a lista.
- **Imagens não carregam:** limpe o cache em **Você → Configurações → Dados e armazenamento → Limpar cache de capítulos**.
- **O app fechou sozinho:** o Torii mostra uma tela de erro; use o botão para compartilhar o registro e mande em [Issues](https://github.com/lohanlilson/Torii/issues).
