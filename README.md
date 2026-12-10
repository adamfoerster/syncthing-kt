# MeshSync

🇬🇧 [Read in English](README.en.md)

MeshSync é uma reimplementação do app Android do Syncthing em Kotlin Multiplatform + Compose Multiplatform
(Android, Windows e macOS), com a interface "Neon Grid" do redesign e um
resolvedor de conflitos no estilo do GitHub.

## Destaques

Dois recursos que fazem falta no `syncthing-android` e que são o foco deste projeto:

- **Resolução de conflitos dentro do app**: compare as duas versões, escolha trecho a trecho ou edite à mão,
  sem abrir um editor nem apagar arquivos às cegas. Veja [Resolução de conflitos](#resolução-de-conflitos).
- **Arquivos ignorados para leigos**: escolha o que uma pasta não deve sincronizar com um toque (temporários,
  restos de sistema, miniaturas) ou digitando um nome ou tipo, e abra o **modo avançado** só se quiser editar o
  `.stignore` direto. Veja [Arquivos ignorados](#arquivos-ignorados).

## Como funciona

Igual ao `syncthing-android`: o núcleo oficial do Syncthing (Go) roda como processo filho e o app
conversa com ele pela [REST API](https://docs.syncthing.net/dev/rest.html) em `127.0.0.1`.
O app gera a chave da API e a porta e as passa ao núcleo (`--gui-address`, `--gui-apikey`), então
nunca precisa ler o `config.xml`. Um foreground service (`specialUse`) mantém o processo vivo.

## Módulos

| Módulo | Conteúdo |
|---|---|
| `build-logic` | Convention plugins (`syncthing.kmp.library`, `.compose`, `.feature`) |
| `core:domain` | Modelos, `Result`/`DataError`, contratos `SyncthingRepository`, `SyncthingCore`, `ConflictSummary` |
| `core:data` | Cliente Ktor da REST API, DTOs, repositório com long-poll em `/rest/events` |
| `core:design-system` | Tokens, fontes (Chakra Petch, IBM Plex), cantos chanfrados, ícones e componentes; logotipo MeshSync no ícone do app (`androidApp/res/drawable/ic_launcher_*`) |
| `core:presentation` | `UiText`, formatadores, `ObserveAsEvents`, `PlatformActions`, aviso de estado do núcleo |
| `feature:home` | Início: status e mapa de aparelhos |
| `feature:sharing` | Quem compartilha o quê (grafo aparelhos ↔ pastas) |
| `feature:folders` | Lista de pastas, ofertas de pastas, adicionar/aceitar pasta, arquivos ignorados |
| `feature:files` | Gerenciador de arquivos: `domain` (`FileManager`), `data` (Okio), `presentation` |
| `feature:devices` | Aparelhos (pausar, renomear, remover, listar arquivos pendentes de cada um via `SyncthingRepository.pendingFiles` → `/rest/db/remoteneed`), aprovação de pendentes, fluxo de 3 passos com QR (sugere o nome da máquina quando ela já pediu conexão) |
| `feature:onboarding` | Introdução da primeira abertura (explica o app e pergunta se compartilha ou pega uma pasta) |
| `feature:settings` | Ajustes (nome, código, versões do app e do núcleo, novidades da versão, iniciar/parar núcleo, aceite automático de pastas, tema claro/escuro, idioma) |
| `feature:conflicts` | `domain` (diff Myers, modelo de merge), `data` (varredura e resolução no disco), `presentation` |
| `app` | NavHost, barra de abas, agregação dos módulos Koin |
| `androidApp` | Activity, serviço, gerenciador do processo do núcleo, scanner QR (ZXing) |
| `desktopApp` | App Windows e macOS (JVM): bandeja/barra de menus, processo do núcleo, autostart, instaladores MSI/EXE/DMG |
| `syncthing-native` | Tasks que compilam o núcleo Go (Android, Windows e macOS) |

## Resolução de conflitos

O Syncthing guarda a versão perdedora como `nome.sync-conflict-AAAAMMDD-HHMMSS-<aparelho>.ext`.
O app varre as pastas (de novo sempre que o índice de uma pasta muda), identifica quem fez cada versão
(`/rest/db/file` para a atual, o ID curto no nome para a cópia) e classifica:

- **Texto** (UTF-8, até 2 MB): diff por linhas; cada trecho diferente é resolvido com
  "este celular", "o outro aparelho" ou "as duas"; cada botão tem a cor do trecho que escolhe
  (verde para a primeira versão, azul para a segunda). Os botões "Tudo de …" mostram a data e a hora de cada versão. Há visão de resultado final e **edição à mão**
  a partir do texto com marcadores `<<<<<<<`/`=======`/`>>>>>>>`, como no GitHub; só conclui sem marcadores.
- **Binário / imagem**: escolher uma versão ou manter as duas (`nome (cópia).ext`), com prévia para imagens.

Conflitos em que as duas versões têm exatamente os mesmos bytes (por exemplo, depois de mover uma pasta)
são resolvidos automaticamente na varredura: fica o arquivo mais antigo e o outro vai para `.stversions/`.
Se os textos não têm nenhum trecho diferente mas os bytes não são iguais, a lista e a tela de resolução explicam
o motivo (`TextDifference`: quebras de linha ou quebra de linha final).

Para não gerar conflitos que ninguém editou, as pastas são criadas com `ignorePerms = true` (o armazenamento do
Android grava tudo como `0660`, e sem isso o celular anuncia uma versão só de metadados para cada arquivo recebido,
que colide com a próxima edição em outro aparelho). `FolderPermissionsMigrator` corrige as pastas existentes.

Nada é apagado: as versões substituídas vão para `.stversions/` dentro da pasta, com o mesmo formato
de nome do versionamento do Syncthing (que nunca sincroniza esse diretório). Se o arquivo mudar no disco
enquanto o usuário decide, a gravação é recusada.

Sem ancestral comum (o Syncthing não guarda um), todo o merge é de duas vias.

## Detalhes e erros de uma pasta

Tocar em um cartão da aba **Pastas** abre o diálogo da pasta (`FolderDetailDialog`, em `feature:folders`): situação, tamanho,
progresso, local no aparelho e com quais aparelhos ela é compartilhada. Se a pasta está com **erro**, o diálogo mostra o
motivo: o erro da própria pasta (`error` de `/rest/db/status`, por exemplo um caminho inexistente) e, arquivo por arquivo, o
texto de erro do núcleo (`GET /rest/folder/errors`, via `SyncthingRepository.folderErrors`, até 100 entradas). O botão
**Verificar de novo** lê os erros de novo. O mapa de quem compartilha o quê e a lista de conflitos abrem por botões do diálogo.

## Arquivos ignorados

Cada cartão da aba **Pastas** tem o botão **Arquivos ignorados**, que abre o editor das regras do `.stignore`
daquela pasta. O app lê e grava as regras pela REST API (`GET`/`POST /rest/db/ignores`), sem tocar no arquivo;
o núcleo reescaneia sozinho depois de salvar. As regras valem só no aparelho onde foram salvas, e arquivos que
já foram sincronizados não são apagados: só deixam de ser sincronizados.

- **Modo simples** (padrão): escolhas rápidas liga/desliga (arquivos temporários, sobras de Windows/Mac,
  miniaturas e lixeira do Android, pastas de programação), um campo para ignorar um arquivo, uma pasta ou um
  tipo (`*.mp3`), e a lista do que está ignorado, com um botão para remover cada item.
- **Modo avançado** (botão no fim da tela): editor de texto com uma regra por linha, igual ao `.stignore`, e um
  guia rápido da sintaxe: `*`, `**`, `?`, `{a,b}`, `/` na raiz, `!` para exceções, `(?i)` para ignorar maiúsculas,
  `(?d)` para permitir apagar a pasta e `//` para comentários. O Syncthing usa padrões com curingas (glob), **não
  expressões regulares**.

Os dois modos editam o mesmo texto, então alternar entre eles não perde nada; regras que o modo simples não
entende (exceções, `(?i)`, curingas, comentários) aparecem como "regra avançada" e são mantidas como estão.
A lógica está em `core:domain` (`IgnoreRules`, `IgnorePreset`) e a tela em `feature:folders` (pacote `ignore`).

## Gerenciador de arquivos

O botão **Explorar arquivos**, abaixo da lista na aba **Pastas**, abre `FilesRoot` (`feature:files`) no armazenamento
compartilhado do aparelho. Toque abre a pasta; toque e segure seleciona, e a barra de baixo oferece **Copiar**, **Mover**,
**Renomear**, **Remover** e **Compartilhar** (só arquivos, pelo diálogo do sistema via `PlatformActions.shareFiles` e
um `FileProvider`); **Colar aqui** aparece quando há algo copiado ou cortado. Colar nunca sobrescreve (`nome (1).ext`) e
uma pasta não vai para dentro dela mesma. Pastas que o MeshSync sincroniza (caminho igual ao de uma pasta de
`SyncOverview.folders`) usam `NgFolderIcon(shared = true)`, o ícone da pasta com a marca do app. Para uma pasta ainda não
sincronizada, **Sincronizar** navega para `AddFolderRoute(path = …)`, que preenche o caminho e o nome. Precisa do acesso a
todos os arquivos; as operações são de arquivo (Okio) em `feature:files:data`, sem passar pelo núcleo.

**Receber arquivos de outros apps (Android):** o MeshSync aparece no menu Compartilhar do sistema
(`ACTION_SEND`/`ACTION_SEND_MULTIPLE`, qualquer tipo). `MainActivity` entrega o conteúdo ao `IncomingShareInbox`
(`feature:files:domain`); `App` abre `ShareTargetRoute` (`ShareTargetViewModel`), o usuário escolhe uma pasta sincronizada e
`AndroidShareImporter` copia os arquivos (texto vira `shared-text.txt`) sem sobrescrever nada.


## Pastas conhecidas

Quando um aparelho que você já adicionou oferece uma pasta que você já compartilha com outro aparelho (mesmo ID,
tipo Enviar e receber), o app o inclui na pasta sem perguntar e mostra um aviso rápido. Ofertas de pastas novas, de
aparelhos desconhecidos ou de pastas Somente enviar/receber continuam pedindo sua resposta. A opção fica em
**Ajustes → Pastas conhecidas** (ligada por padrão; desligada, tudo volta a perguntar). A regra pura é
`knownFolderOffers` em `core:domain`; quem a aplica é o `FolderOfferAutoAccepter` em `core:data`, iniciado pelo
`SyncthingApplication`. As preferências ficam em `AppPreferences` (`core:domain`), guardadas em SharedPreferences.

## Ofertas recusadas

**Recusar** uma oferta de pasta grava a recusa no núcleo (`ignoredFolders` do aparelho, via
`SyncthingRepository.declineFolderOffer`), então ela não reaparece quando o aparelho reconecta. A aba Pastas lista
essas ofertas em **Ofertas recusadas** (`SyncOverview.declinedFolders`); **Aceitar** chama `restoreDeclinedFolder` e abre
o mesmo fluxo de aceitar pasta.

## Introdução (onboarding)

Na primeira abertura o app mostra três telas curtas explicando como funciona, uma tela pedindo o acesso a todos os arquivos (sem ele o núcleo não
inicia, nem para conectar a outro aparelho; `PlatformActions.hasStorageAccess` é relido a cada retomada) e uma pergunta final: compartilhar uma
pasta deste aparelho (abre *Adicionar pasta*), pegar uma pasta de outro aparelho (abre *Adicionar aparelho*) ou decidir
depois. O fim ou o "Pular" grava `AppPreferences.onboardingCompleted`, então ela não volta. A página atual sobrevive a
morte de processo via `SavedStateHandle`. Os formulários *Adicionar pasta* e *Adicionar aparelho* observam `SyncthingCore.state`:
enquanto o núcleo não está `Running` mostram o `CoreStatusCallout` e bloqueiam salvar/confirmar.

## Novidades da versão

Depois de cada atualização o app abre uma mensagem curta com as novidades e correções daquela versão, uma única vez
(`AppPreferences.lastSeenReleaseNotes` guarda a última versão vista; `ReleaseNotesPolicy` decide quando abrir). Numa
instalação nova ela não aparece. Para rever, toque em **Novidades** ao lado da versão do MeshSync em Configurações. O texto
fica em `core:presentation` (`ReleaseNotes`, strings `release_notes_*` nos 7 idiomas) e é um resumo curto do CHANGELOG, sem
detalhes de implementação; uma versão sem entrada em `ReleaseNotes` não abre mensagem.

## Escolher a pasta no celular

Em *Adicionar pasta*, o botão **Escolher ou criar pasta** chama `PlatformActions.pickFolder`, que no Android abre o seletor de
pastas do sistema (`OpenDocumentTree`, com opção de criar pasta). O ID do documento escolhido vira um caminho de arquivo
(`documentIdToPath` em `core:presentation`: `primary:` → armazenamento interno, `XXXX-XXXX:` → cartão SD), já que o Syncthing
trabalha com caminhos e o app tem acesso a todos os arquivos. O campo de texto continua editável.

## Tema claro e escuro

O app tem duas paletas, `NgColors.Dark` e `NgColors.Light` (o claro escurece os acentos neon para ter contraste sobre
fundo branco). Por padrão segue o modo do aparelho; em **Ajustes → Tema** dá para forçar **Claro** ou **Escuro**
(**Aparelho** volta a seguir o sistema). A escolha é o `ThemeMode` de `AppPreferences`; o `MainActivity` resolve
claro/escuro com `ThemeMode.isDark`, ajusta as barras do sistema e passa o resultado para `App` → `SyncthingTheme`.
Componentes só usam cores de `NgTheme.colors`, então qualquer tela já funciona nos dois temas.

## Idiomas

O app está traduzido para português (`pt`), inglês (`en`), espanhol (`es`), italiano (`it`), alemão (`de`),
francês (`fr`) e grego (`el`). Segue o idioma do aparelho; qualquer outro cai no **inglês**, que é o padrão. Em **Ajustes → Idioma** dá para
sobrescrever essa escolha só no app (**Idioma do aparelho** volta a seguir o sistema); o `MainActivity` aplica a
escolha em `attachBaseContext` e se recria ao mudar.
Os textos ficam em `composeResources/values/strings.xml` de cada módulo (inglês, o padrão) e em
`values-<idioma>/strings.xml` (as traduções); o `androidApp` tem o mesmo esquema em `res/` (notificação, scanner QR)
e declara os idiomas em `res/xml/locales_config.xml` (seletor de idioma por app do Android 13+).
`TranslationsTest` falha se uma tradução faltar, sobrar ou tiver placeholders (`%1$s`) diferentes do inglês.
Para adicionar um idioma: crie o `values-<idioma>` em todos os módulos, inclua-o em `locales_config.xml`,
em `localeFilters` (`androidApp/build.gradle.kts`) e na lista de `TranslationsTest`.

## Ficha da Play Store

`store-listing/<locale>/` (`en-US`, `pt-BR`) guarda `title.txt`, `short-description.txt` (≤ 80 caracteres) e
`full-description.txt` (≤ 4000); `store-listing/feature-graphic.png` é o gráfico de destaque (1024×500) e `app-icon.png` (+ `.svg`) o ícone de 512×512, quadrado e sem cantos arredondados (a Play aplica a máscara).

`store-screenshots/en/{phone,tablet-7,tablet-10}/` guarda as 8 capturas de cada formato (modo escuro):
celular 1080×2160, tablet de 7" 1200×1920 e tablet de 10" 1600×2560. Para refazê-las: emulador com
`wm size` e `wm density 320`/`420` do formato, `adb shell cmd uimode night yes`, instale o debug, ative o modo demo,
defina o idioma com `adb shell cmd locale set-app-locales com.adamfoerster.meshsync.debug --locales en-US` e capture com
`adb exec-out screencap -p`. Hoje só existe `en/`.

## Compilar

```bash
./gradlew :androidApp:assembleDebug
```

O APK só sincroniza de verdade com o núcleo embutido. Compile-o uma vez (precisa de git, Go e Android NDK):

```bash
./gradlew :syncthing-native:buildNative -Pabis=arm64-v8a,x86_64
```

Isso clona o Syncthing `v2.1.6` em `syncthing-native/go/` e grava `androidApp/src/main/jniLibs/<abi>/libsyncthing.so`
(ambos fora do git). Sem o binário, o app mostra "Núcleo do Syncthing ausente".

## Windows

O MeshSync também roda no Windows (`desktopApp`): o mesmo app Compose, com o núcleo `syncthing.exe` como processo filho e
um ícone na bandeja (o ícone do app; o estado aparece na dica). Dados e configuração ficam em `%LOCALAPPDATA%\MeshSync`; o autostart usa
`HKCU\...\Run` com `--minimized`. Código específico de SO fica só em `desktopApp`.

```bash
./gradlew :syncthing-native:buildWindows   # syncthing.exe em desktopApp/resources/windows-x64 (precisa de Go >= 1.26.2)
./gradlew :desktopApp:run                  # executa o app
./gradlew :desktopApp:packageMsi :desktopApp:packageExe   # instaladores em desktopApp/build/compose/binaries/main/{msi,exe}
```

O instalador é por usuário (sem administrador) e **não é assinado**, então o SmartScreen avisa. O `upgradeUuid` em
`desktopApp/build.gradle.kts` nunca deve mudar: é ele que faz o Windows tratar uma versão nova como atualização.

### Aviso de atualização (Windows e macOS)

Ao abrir e depois a cada 12 horas, o app desktop lê
[`meshsync-version.txt`](https://reinoeterno.online/90._assets/reinoeterno.online/meshsync-version.txt), um arquivo com uma
linha `plataforma=versão` por plataforma (`android`, `windows`, `macos`). Se a versão da linha do sistema atual for maior
que `app.version`, aparece o aviso **MeshSync X.Y.Z está disponível**, cujo botão **Baixar** abre a
[página de downloads](https://reinoeterno.online/90._assets/reinoeterno.online/meshsync_-_downloads/) no navegador, e o menu da bandeja/barra de menus ganha
**Atualização disponível**. Ao publicar um instalador novo, atualize a linha da plataforma nesse arquivo. A lógica fica em
`desktopApp/.../update/UpdateChecker.kt`; falha de rede ou arquivo inválido não mostra nada.

## macOS

O mesmo `desktopApp` roda no macOS (só Apple Silicon): o núcleo `syncthing` é processo filho, o ícone fica na barra de menus (monocromático, ícone template do macOS desenhado em vetor por `MenuBarIcon`, com vértices sólidos)
e clicar no Dock reabre a janela; ⌘Q encerra o núcleo antes de sair. Dados em `~/Library/Application Support/MeshSync`;
**Abrir ao iniciar sessão** grava `~/Library/LaunchAgents/com.adamfoerster.meshsync.plist` (com `--minimized`).
**Compartilhar** mostra o arquivo no Finder.

```bash
./gradlew :syncthing-native:buildMacos     # syncthing em desktopApp/resources/macos-arm64 (precisa de Go >= 1.26.2)
./gradlew :desktopApp:run                  # executa o app
./gradlew :desktopApp:packageDmg           # desktopApp/build/compose/binaries/main/dmg/MeshSync-X.Y.Z.dmg
```

O DMG precisa ser gerado num Mac com um JDK 17+ arm64 que tenha `jpackage` e não seja do Homebrew (o plugin do Compose recusa; o JBR do Android Studio não tem `jpackage`). O build escolhe sozinho um JDK adequado (`JAVA_HOME`, o JVM do Gradle ou os instalados em `/Library/Java/JavaVirtualMachines`); para forçar um, use `-Pmeshsync.packagingJdk=<caminho do JDK>`. Se nenhum servir, instale um, por exemplo Temurin ou Corretto 17+ arm64. O app **não é assinado com Developer ID nem notarizado**: na primeira
abertura, clique com o botão direito em MeshSync › **Abrir** (ou em Ajustes do Sistema › Privacidade e Segurança › **Abrir Mesmo Assim**).

### Build de release (R8 + assinatura)

O build de release usa R8 (ofuscação, minificação e `shrinkResources`; regras em `androidApp/proguard-rules.pro`).
Para assiná-lo, aponte `meshsync.signing` (em `~/.gradle/gradle.properties`, nunca no repositório) para um `.properties`
com `storeFile`, `storePassword`, `keyAlias` e `keyPassword`; sem isso o APK sai sem assinatura.
Envie o `mapping.txt` (`androidApp/build/outputs/mapping/release/`) à Play Store/Amazon para desofuscar crashes.

```bash
./gradlew :androidApp:bundleRelease   # AAB para a Play Store
./gradlew :androidApp:assembleRelease # APK (Amazon Appstore)
```

### Modo demo (só debug)

Para ver a interface sem o núcleo: crie o arquivo de flag e reabra o app. A REST é simulada, mas os
conflitos são arquivos reais em `Android/data/<app>/files/Documents`, então detecção e resolução rodam de verdade.

```bash
adb shell run-as com.adamfoerster.meshsync.debug touch files/demo
```

## Testes

```bash
./gradlew testAndroidHostTest :desktopApp:test
```

## Versionamento e contribuição

Versão atual: **1.18.0** (`app.version` em `gradle.properties`, SemVer). Histórico em [CHANGELOG.md](CHANGELOG.md).

Cada alteração precisa de testes, um bump de versão, uma entrada no CHANGELOG e a documentação atualizada;
as regras completas estão em [CLAUDE.md](CLAUDE.md). `./gradlew verifyVersion` (que roda antes de todo
build do app) falha se a versão e o CHANGELOG não baterem.

## Licenças

Fontes Chakra Petch e IBM Plex sob SIL OFL 1.1 (`licenses/`). O processo de build do núcleo segue o
`build-syncthing.py` do syncthing-android.
