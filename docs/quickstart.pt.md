# Início rápido: cinco minutos até o seu projeto rodar

<!-- languages -->
[English](quickstart.md) · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · **Português (Brasil)** · [Bahasa Indonesia](quickstart.id.md) · [Filipino](quickstart.tl.md) · [Tiếng Việt](quickstart.vi.md) · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

Esta página põe um projeto seu para rodar dentro do NMOX Studio. Ela
cobre só o que você precisa para isso. [O guia do usuário](user-guide.pt.md)
é o manual completo. Se você usa o VS Code, leia
[Vindo do VS Code](coming-from-vscode.pt.md) em seguida.

<a id="1-install-one-minute"></a>
## 1. Instalar (um minuto)

**macOS, com o Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

O Homebrew pergunta uma única vez se você confia neste cask: responda `y`.
Ele não pergunta de novo quando você atualiza.

**macOS, Windows e Linux, sem o Homebrew:** baixe a última versão para o
seu sistema na
[página de versões](https://github.com/NMOX/NMOX-Studio/releases/latest):

| Sistema | Arquivo | Depois |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Arraste o aplicativo para Aplicativos. |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Rode o instalador. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Outros Linux | `NMOX-Studio-<version>-linux.tar.gz` | Descompacte e rode `bin/nmoxstudio`. |

Cada um desses arquivos traz o próprio ambiente de execução do Java,
então não há mais nada para instalar. Só o zip portátil precisa de Java
21 ou mais novo já instalado na máquina. Seus projetos continuam
precisando das próprias ferramentas: um projeto JavaScript precisa de
Node e npm. Uma página simples de HTML, CSS e JavaScript não precisa de
nenhuma.

O arquivo do macOS é feito para Apple silicon, o do Windows para x64 e os
do Linux para x86-64. Em qualquer outro processador, use o zip portátil com o seu próprio Java 21 ou mais novo. Tamanho, memória e o que o aplicativo envia
pela rede estão nas [perguntas que todo mundo faz primeiro](faq.md), em
inglês.

No macOS, o aplicativo é notarizado pela Apple. Na primeira vez que você o
abre, o macOS pergunta se deve abrir um aplicativo baixado da internet:
clique em **Abrir**.

No Windows, o instalador ainda não é assinado, então na primeira vez o
SmartScreen diz que o Windows protegeu o computador (*Windows protected
your PC*). Clique em **Mais informações** (More info) e depois em
**Executar assim mesmo** (Run anyway).

<a id="2-open-your-project-one-minute"></a>
## 2. Abrir o seu projeto (um minuto)

Abra o **NMOX Studio**. Ele abre três abas: **Bem-vindo**, **Rack de
tarefas** e **Navegador web**.

Para abrir o seu projeto, escolha **Arquivo ▸ Abrir pasta…** (⌥⌘O no
macOS, Ctrl+Alt+O no Windows e no Linux) e selecione a pasta dele. Você
também pode fazer isso pelo terminal, do jeito que faria com `code .`:

```bash
cd ~/code/my-app
nmox .
```

O comando volta na hora. Se o NMOX Studio já está rodando, ele recebe a
pasta; se não, ele inicia. O Homebrew, o instalador do Windows e os pacotes
do Linux põem o `nmox` no seu PATH. Para uma instalação pelo DMG, veja
[como pôr o `nmox` no seu PATH](user-guide.pt.md#2-first-launch).

Uma pasta conta como projeto se tiver um `package.json`, `Cargo.toml`,
`go.mod`, `pom.xml`, `composer.json`, `pyproject.toml` ou um dos outros 57
arquivos de projeto. Uma pasta com arquivos HTML simples também conta.

Três coisas acontecem quando você abre um projeto:

- O **Estúdio de projeto**, à esquerda, mostra os seus arquivos.
- A barra de status, embaixo, mostra o seu ramo do git. O número de arquivos
  alterados aparece ao lado quando a pasta é confiável, porque contá-los
  executa o git.
- O **Rack de tarefas** é montado para o tipo de projeto que ele é. Um
  projeto Vite ganha um console Vite, um projeto Cargo ganha trilhas de
  executar, depurar e testar, e assim por diante. Uma pasta que ainda não é
  um projeto, mas tem um único script — um `hello.py`, um `app.js`, um
  `main.go` —, ganha um dispositivo **SOLDER** ajustado para rodar esse
  arquivo: abra a aba **Rack de tarefas** e aperte **GO**.

Se a pasta é um repositório git em que você ainda não confiou, um aviso diz
o que está esperando por isso: o número de arquivos alterados, e as dicas ao
passar o mouse, o autocompletar e o ir para a definição das linguagens cujos
servidores rodam o código do projeto. Clique no aviso para decidir.

As dicas ao passar o mouse, o autocompletar e o ir para a definição vêm de
servidores de linguagem. O de TypeScript e JavaScript vem nos instaladores
para macOS, Windows e Linux: um arquivo `.ts` ou `.js` já os tem na primeira
vez que você o abre, sem instalar mais nada. Um projeto que tem o TypeScript
7 instalado usa o próprio compilador assim que você confia nele.

Se o projeto tem o TypeScript 5 ou 6 instalado, o servidor incluído dá as
dicas e o autocompletar, e um aviso nomeia o `typescript-language-server`
para o resto: os erros da versão que o seu projeto usa. Um clique o instala
com o npm, junto com o servidor do ESLint quando o projeto tem uma
configuração do ESLint. (Sem o npm no seu PATH, o clique copia o comando.)
Os arquivos abertos ganham a inteligência quando a instalação termina; não é
preciso reabri-los. O zip portátil não traz o TypeScript: nele, um aviso
oferece instalar o que falta.

<a id="3-run-it-one-minute"></a>
## 3. Executar (um minuto)

Aperte **▶** na barra de ferramentas, ou F6. Ele executa o seu projeto do
jeito que as ferramentas dele executam: o script `dev`, `start` ou `serve`
do `package.json`, `cargo run`, `go run`. Ele usa o gerenciador de pacotes
do próprio projeto: npm, pnpm ou yarn, ou bun num projeto Bun.

O NMOX Studio pergunta se você confia numa pasta quando você clica nesse
aviso, ou na primeira vez que você executa qualquer coisa nela. Um projeto
em que você não confiou não roda nada do próprio código: nem scripts, nem
builds, nem testes, e também nem o git nem um servidor de linguagem, já que
os dois rodam o que o projeto indica. Clique em **Confiar no espaço de
trabalho** para o seu próprio código.

Se o seu projeto é um servidor de desenvolvimento, o endereço dele aparece
na barra de status ao lado de um símbolo **⇄**, e a página abre na aba
**Navegador web**. Edite um arquivo e salve, e a página recarrega.

Para parar tudo que está rodando, aperte **■** ao lado do ▶, ou ⌥⌘. (Option,
Command e ponto).

Se nada acontecer, olhe a aba **Output** embaixo. Ela explica por que a
execução não conseguiu começar, por exemplo porque uma ferramenta não está
instalada ou as dependências ainda não foram instaladas, e se oferece para
resolver. **Ferramentas ▸ Doutor do ambiente…** lista todas as ferramentas
que o NMOX Studio sabe usar e mostra quais estão instaladas.

<a id="4-find-anything-thirty-seconds"></a>
## 4. Encontrar qualquer coisa (trinta segundos)

Aperte **⌘I** (Ctrl+I no Windows e no Linux) e digite. A Pesquisa rápida
encontra arquivos, ações de menu, símbolos, dispositivos do rack,
servidores e comandos em execução, e os scripts do seu `package.json`.
Aperte Enter para abrir ou executar o resultado.

Aperte **⌘P** para abrir um arquivo pelo nome.

<a id="5-test-it-thirty-seconds"></a>
## 5. Testar (trinta segundos)

Aperte **⌃F6** (Alt+F6 no Windows e no Linux) para rodar os testes do seu
projeto. Para ver todos os testes do projeto antes de rodar qualquer um,
abra a janela **Testes** com ⌥⌘2.

<a id="6-plug-a-cable-one-minute"></a>
## 6. Ligar um cabo (um minuto)

Com um cabo, uma ferramenta inicia outra. Aqui os seus testes iniciam o
seu servidor.

1. Abra a aba **Rack de tarefas**. Você precisa de dois dispositivos:
   **VERITAS** roda os testes e **SURGE** o servidor. Se faltar um, dê um
   duplo clique nele na prateleira à esquerda.
2. Aperte **Tab**. O rack vira e você vê os conectores. Clique em **OK**
   do VERITAS e depois em **RUN** do SURGE: esse é o seu cabo.
3. Aperte **Tab** de novo e depois **TEST** no VERITAS. Se os testes
   passarem, o servidor inicia. Se um falhar, não.

Não tem um projeto com testes? Clone o repositório do NMOX Studio e abra
[`examples/demo-shop`](../examples/demo-shop/README.md): o rack dele já
está ligado, e um dos testes falha de propósito.

<a id="if-you-have-no-project-handy"></a>
## Se você não tem um projeto à mão

- **Arquivo ▸ Novo projeto…** cria um projeto de verdade a partir de um
  modelo (Angular, Vue, Svelte, React com Vite, JavaScript puro, PHP,
  Elixir com Mix e outros). Ele cria os arquivos, prepara o git e instala
  as dependências.
- **Arquivo ▸ Novo espaço de aprendizado…** abre um tutorial guiado. *Sua
  primeira página web* é o primeiro da lista.

<a id="where-to-go-next"></a>
## Para onde ir depois

- **[O Rack de tarefas](user-guide.pt.md#4-the-task-rack)**. Cada ferramenta
  que você roda é um dispositivo no rack, e cabos entre os dispositivos os
  encadeiam: por exemplo, rodar os testes sempre que o build passa.
- **[O editor](user-guide.pt.md#5-the-editor)**. Inclui Emmet, amostras de
  cor, depuração com pontos de interrupção para Node e Chrome, e modelos do
  Angular.
- **[Os estúdios](user-guide.pt.md#6-the-studios)**. Os estúdios de API,
  de banco de dados, de contratos e de blocos, e o Quadro de tarefas.
- **[O glossário](glossary.pt.md)** explica as palavras próprias do
  produto: rack, patch, jack, trilha, apontar, KVASIR.
