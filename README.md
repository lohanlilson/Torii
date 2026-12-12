# Torii

Leitor de mangás, manhwas e webtoons para Android (antes chamado Lectio), da mesma família do Dispersio PDF, Convergio, Instantia, Ratio e Pons.

Software livre sob licença Apache 2.0 (veja [LICENSE](LICENSE) e [NOTICE](NOTICE)).

## Download

Baixe o `Torii.apk` da versão mais nova: [download direto](https://github.com/lohanlilson/Torii/releases/latest/download/Torii.apk). Um arquivo só, funciona em qualquer celular Android 8 ou mais novo.

## O que o Torii tem

- Menu próprio com Estante, Novidades, Explorar e Você
- +18 desligado por padrão (extensões mistas aparecem)
- Aba "Para você" com sugestões baseadas no que você lê
- Visual próprio de inspiração japonesa (papel washi no claro, nanquim no escuro, destaques em carmim)
- Já vem com o repositório de extensões Keiyoushi e mostra só as fontes em português do Brasil
- Manhwa, manhua e webtoon abrem em rolagem vertical
- Backup automático diário (guarda as 5 últimas cópias)
- Categorias Lendo, Favoritos e Concluídos criadas de início
- Avisa e baixa as versões novas pelo próprio app
- Rastreamento com AniList, MyAnimeList e MangaUpdates
- Sem telemetria
- Para trazer sua biblioteca de outro leitor compatível, faça um backup nele e restaure no Torii

Dúvidas de uso: veja a [Ajuda](AJUDA.md).

## Compilar

Requer JDK 21 e Android SDK (plataforma 37.2).

```bash
./gradlew :app:assembleRelease
```

Para assinar, crie `keystore.properties` na raiz (não versionado):

```properties
storeFile=/caminho/lectio.jks
storePassword=...
keyAlias=lectio
keyPassword=...
```

Releases automáticas: crie os secrets `KEYSTORE_BASE64` (keystore em base64) e `KEYSTORE_PASSWORD` no repositório e altere `versionName` em `app/build.gradle.kts`: ao enviar para o `main`, o GitHub compila e publica a release `v<versão>` sozinho.

## Licença

Fontes Shippori Mincho e Zen Kaku Gothic New sob a SIL Open Font License 1.1.


Apache 2.0 — veja [LICENSE](LICENSE). Desenvolvido por Lohan Lilson S. Lopes (lohanlilson@gmail.com).
