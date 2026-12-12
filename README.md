# Torii

Leitor de mangás, manhwas e webtoons para Android (antes chamado Lectio), da mesma família do Dispersio PDF, Convergio, Instantia, Ratio e Pons.

Baseado no [Mihon](https://github.com/mihonapp/mihon) (v0.21.3), que é software livre sob licença Apache 2.0. Os créditos do código original são dos desenvolvedores do Mihon e do Tachiyomi.

## Download

Baixe o `Torii.apk` da versão mais nova: [download direto](https://github.com/lohanlilson/Lectio/releases/latest/download/Torii.apk). Um arquivo só, funciona em qualquer celular Android 8 ou mais novo.

## Diferenças em relação ao Mihon

- Nome, ícone e pacote próprios (`com.lohanlilson.lectio`): instala ao lado do Mihon (o identificador interno continua o da primeira versão, Lectio, para as atualizações instalarem por cima)
- Já vem com o repositório de extensões Keiyoushi (adicionado na primeira abertura)
- Mostra só fontes e extensões em português do Brasil (dá para ligar outros idiomas no filtro de idiomas)
- Sem telemetria (Firebase/Crashlytics desligados)
- Sem verificação de atualização do Mihon

As extensões do Mihon funcionam normalmente. Para trazer a biblioteca: faça backup no Mihon e restaure no Torii.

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

Apache 2.0 — veja [LICENSE](LICENSE). Desenvolvido por Lohan Lilson S. Lopes (lohanlilson@gmail.com).
