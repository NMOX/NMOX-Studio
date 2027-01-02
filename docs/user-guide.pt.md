# NMOX Studio — Guia do usuário

<!-- languages -->
[English](user-guide.md) · [Español](user-guide.es.md) · [Français](user-guide.fr.md) · [Deutsch](user-guide.de.md) · [Русский](user-guide.ru.md) · [Українська](user-guide.uk.md) · [Polski](user-guide.pl.md) · **Português (Brasil)** · [Bahasa Indonesia](user-guide.id.md) · [Filipino](user-guide.tl.md) · [Tiếng Việt](user-guide.vi.md) · [简体中文](user-guide.zh.md) · [हिन्दी](user-guide.hi.md) · [עברית](user-guide.he.md) · [العربية](user-guide.ar.md)
<!-- /languages -->

Como usar o produto. Este guia percorre os recursos na ordem em que você vai encontrá-los: instalação, primeira execução, projetos, o rack, os estúdios, os assistentes e as redes de segurança.

---

<a id="1-install"></a>
## 1. Instalação

**macOS (recomendado):**
```bash
brew trust --cask nmox/nmox-studio/nmox-studio
brew install nmox/nmox-studio/nmox-studio
```

A linha `brew trust` é a confirmação única do Homebrew para qualquer tap de terceiros: nas atualizações ninguém pergunta de novo. O aplicativo é assinado com um Apple Developer ID e notarizado pela Apple, então o Gatekeeper o aceita como está — o cask apenas o copia e não faz mais nada com ele. Instalar à mão pelo DMG funciona do mesmo jeito.

**Todo o resto:** baixe um arquivo da [última versão](https://github.com/NMOX/NMOX-Studio/releases/latest) — `.dmg` para macOS, `-setup.exe` para Windows, `.deb` para Debian/Ubuntu, `.tar.gz` genérico para Linux. Os quatro trazem o próprio ambiente de execução do Java; não é preciso instalar nada antes. O `-portable.zip` é o único artefato que usa o seu Java (precisa de Java 21+ no PATH, ou inicie com `--jdkhome <caminho-do-jdk>`).

> **macOS, primeira execução:** dê um duplo clique. O macOS pergunta uma única vez se deve abrir um aplicativo baixado da internet, e diz que a Apple o verificou: clique em **Abrir**. O aplicativo é assinado com um Apple Developer ID e notarizado, e o tíquete fica grampeado no app e no DMG, então a verificação funciona offline — sem botão direito e sem `xattr`. O atualizador interno instala no seu diretório de usuário, e não no pacote do app, de modo que atualizar nunca quebra essa assinatura.
>
> Se uma instalação da 3.0.0, 3.0.1 ou 3.0.2 respondeu *“NMOX Studio.app” Not Opened* (“não foi aberto”), era um defeito na forma como o aplicativo iniciava o seu script de inicialização, corrigido na 3.1.0: instale a 3.1.0 ou uma mais nova (`brew upgrade --cask nmox-studio`, ou um novo download).

### Verificar o seu download

Opcional, vinte segundos, e duas verificações porque respondem a perguntas diferentes.

**São estes os bytes que publicamos?** Funciona em todas as plataformas e cobre cada arquivo — `SHA256SUMS` e `SHA256SUMS.asc` acompanham a versão:

```bash
curl -sL https://raw.githubusercontent.com/NMOX/NMOX-Studio/main/KEYS | gpg --import
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

**O macOS responde por ele?** Outra pergunta, respondida pela Apple:

```bash
spctl --assess --type execute -vv "/Applications/NMOX Studio.app"
```

Você quer `source=Notarized Developer ID`. Os instaladores do Windows ainda não são assinados: para um download do Windows, a verificação acima é o caminho.

### Atualizar

**Ferramentas ▸ Plugins ▸ Atualizações** (ou **Ajuda ▸ Verificar atualizações**) oferece os módulos do produto de qualquer versão mais nova, vindos do centro “NMOX Studio Updates”, que aponta para a última versão no GitHub. Instale, reinicie quando for pedido e pronto. A plataforma também verifica sozinha, uma vez por semana por padrão (mude isso em **Ferramentas ▸ Plugins ▸ Configurações**), e, separadamente, a IDE avisa uma vez por dia quando há uma versão mais nova; desligue esse aviso em Opções ▸ Geral (NMOX Studio ▸ Settings… no macOS, Ferramentas ▸ Opções nos demais sistemas). Cada módulo é assinado e o certificado vem dentro do produto, então as atualizações se instalam sem pedidos de certificado.

O atualizador troca módulos, não o aplicativo em volta deles. O ambiente Java embutido, o iniciador e a própria NetBeans Platform só mudam quando você instala uma versão (`brew upgrade --cask nmox-studio`, ou um novo download), e uma versão que muda um deles diz isso nas notas — o comando `nmox` e as correções do iniciador do macOS na 3.1.0 são exemplos. Uma instalação anterior à 2.35.0 não consegue se atualizar pelo aplicativo, porque a 2.35.0 trocou a plataforma: instale uma versão atual.

<a id="2-first-launch"></a>
## 2. Primeira execução

No terminal, `nmox .` abre a pasta em que você está, do jeito que `code .` faz: `cd myproject && nmox .`. Uma pasta é apontada exatamente como “Abrir pasta…” da página de boas-vindas a aponta, com manifesto ou sem; um arquivo abre no editor (`nmox src/app.js`), numa linha se você a nomear do jeito que `code -g` faz (`nmox src/app.js:42` — uma coluna é aceita e o editor abre no começo da linha). Um nome que não existe é recusado no terminal (`nmox: typo.js: no such file or folder`) em vez de iniciar qualquer coisa. O `-r` do VS Code é aceito e `-n` abre na única janela; as opções `-a` e `-v` são recusadas pelo nome. `nmox -w file` abre o arquivo e espera até você fechar a aba dele, e `nmox -d left right` compara dois arquivos na visualização de diferenças, o que faz do NMOX Studio o editor e o difftool do git: `git config --global core.editor "nmox -w"`, e `nmox --help` imprime as linhas que o tornam o difftool e o mergetool. Salve a mensagem, feche a aba e o git segue em frente. Com o mergetool definido (`mergetool.nmox.cmd` com `nmox -w "$MERGED"`), o `git mergetool` abre no editor cada arquivo em conflito. Nesse arquivo, e em qualquer arquivo que traga os marcadores de conflito do git, o lado atual de cada conflito ganha uma cor e o lado de entrada outra, e a linha `<<<<<<<` traz um aviso cuja correção rápida (⌘. no Mac, Alt+Enter nos outros, ou a lâmpada na margem) oferece as três escolhas do VS Code: **Aceitar alteração atual**, **Aceitar alteração de entrada** e **Aceitar ambas as alterações**. Cada uma é uma única edição, desfeita por um único ⌘Z; se o bloco mudou depois que o aviso apareceu, nada é substituído e a barra de status diz isso. Um bloco que não tem exatamente a forma do git (um segundo separador, um bloco dentro de outro) não recebe oferta nenhuma, em vez de um palpite. As cores são as entradas “Conflito de mesclagem” em Opções ▸ Fontes e cores ▸ Highlighting. **Equipe ▸ Usar o NMOX Studio com o Git…** mostra essas configurações ao lado dos valores que elas têm agora e as define para você. Uma mensagem de commit abre como o próprio arquivo do git: as linhas `#` são comentários, só o que você escreve passa pelo corretor ortográfico, e uma linha de resumo que passe dos 72 caracteres em que as ferramentas do git cortam recebe um aviso. Uma lista de `git rebase -i` destaca cada comando e cada commit, e Alternar comentário desativa uma linha sem apagá-la. Fora isso, o comando volta na hora — o primeiro `nmox` inicia a IDE em segundo plano, e cada um dos seguintes entrega a sua pasta à IDE que já está rodando. `nmox` sozinho apenas inicia a IDE. Para pôr o `nmox` no seu PATH:

- **macOS, Homebrew:** o cask cria o link para você.
- **macOS, pelo DMG:** crie um link (não uma cópia) para o iniciador do aplicativo —
  `sudo mkdir -p /usr/local/bin && sudo ln -s "/Applications/NMOX Studio.app/Contents/MacOS/nmox-studio" /usr/local/bin/nmox`.
  Iniciado por um link, ele sabe que veio de um terminal; iniciado pelo Finder ou pelo Dock, ele se comporta como sempre.
- **Windows:** a caixa *Adicionar “nmox” ao PATH* do instalador, marcada por padrão. Abra um terminal novo depois; um que já estava aberto mantém o PATH antigo.
- **Linux:** o `.deb` instala `/usr/bin/nmox`. A partir do tarball, crie o link você mesmo: `ln -s "$PWD/nmox-studio-<version>/bin/nmox" ~/.local/bin/nmox`.

No Linux e no Windows também dá para entregar uma pasta ao NMOX Studio sem terminal, e ela é apontada do mesmo jeito:

- **Linux (o `.deb`):** o seu gerenciador de arquivos lista o NMOX Studio em *Abrir com* para uma pasta. Ele não vira o aplicativo padrão para pastas; o gerenciador de arquivos continua sendo.
- **Windows:** marque no instalador a caixa *Adicionar “Abrir com o NMOX Studio” ao menu de contexto das pastas no Explorador* (ela vem desmarcada, como a do VS Code). O Explorador passa a oferecer **Abrir com o NMOX Studio** numa pasta e no espaço vazio dentro dela; no Windows 11 a opção fica em *Mostrar mais opções*. Desinstalar a remove.

No macOS, use `nmox .` ou **Arquivo ▸ Abrir pasta…**. O *Abrir com* do Finder e o ícone do Dock ainda não conseguem entregar uma pasta ao NMOX Studio, então o aplicativo não se oferece ali.

A IDE abre com três abas ao lado da área do editor: **Bem-vindo → Rack de tarefas → Navegador web**. Cada uma das outras janelas está a um atalho ⌥⌘ e aparece na coluna FERRAMENTAS da página de boas-vindas. No painel esquerdo: **Estúdio de projeto** (árvore de arquivos e modelos), a base **Bancada** e o **Explorador NPM**. Uma pasta `~/NMOX` é criada como espaço de trabalho padrão; o rack aponta para lá até você abrir um projeto.

![Primeira execução — a página de boas-vindas com três abas](images/pt/tabs/workbench.png)

Atalhos que valem o primeiro dia (todos também aparecem na aba de boas-vindas):

| Atalho | Abre |
|---|---|
| **⌘I** | Pesquisa rápida — alcança tudo (veja o §9) |
| **⇧⌘P** | Pesquisa rápida também — o atalho que o VS Code chama de Paleta de Comandos |
| **⌘9** | Rack de tarefas |
| **⌥⌘0** | Bancada |
| **⌥⌘1** | Quadro de tarefas |
| **⌥⌘2** | Testes |
| **⌥⌘3** | Cliente de bate-papo IRC |
| **⌥⌘4** | Navegador web (WebKit integrado, com DevTools) |
| **⌥⌘5** | Estúdio de blocos |
| **⌥⌘6** | Estúdio de contratos (Web3) |
| **⌥⌘7** | Estúdio de banco de dados |
| **⌥⌘8** | Estúdio de API |
| **⌥⌘9** | Designer de infraestrutura |
| **⌥⌘U** | Hub de operações |
| **⌘8** | Painel do Docker |
| **⌘7** | Estrutura do arquivo atual no Navegador |
| **⇧⌘N / ⌥⌘O** | Novo projeto… / Abrir pasta… |
| **⌥⌘K / ⇧⌘L** | Novo experimento… / Novo espaço de aprendizado… |
| **⇧⌘E** | Estúdio de projeto, com o foco na árvore de arquivos |
| **⇧⌘X** | Ferramentas ▸ Plugins |
| **⌃\`** | Um terminal na pasta do projeto, ou o que já está aberto (Ctrl+\` no Windows e no Linux) |
| **⌥⌘P / ⌥⇧⌘K** | Alternar projeto… / Experimentos… |

Vindo do VS Code? [Vindo do VS Code](coming-from-vscode.pt.md) mapeia os atalhos e as ideias, com as grafias do Windows e do Linux ao lado das do macOS.

**Locais no terminal abrem com ⌘-clique** (Ctrl-clique no Windows e no Linux). Clique num ponto que uma ferramenta imprimiu e o arquivo abre naquela linha: `src/app.ts:42:7` do tsc, `(/abs/app.js:10:5)` num quadro de pilha do Node ou do Jest, `tests/test_x.py:12:` do pytest, `--> src/main.rs:3:5` do rustc, `File "x.py", line 12` de um traceback do Python. Um caminho absoluto abre do jeito que foi impresso. Um relativo é lido a partir da pasta do projeto apontado, onde ⌃\` inicia o shell dele; depois de um `cd` para uma subpasta, o caminho pode nomear um arquivo que não está lá, e a barra de status diz qual caminho procurou, em vez de adivinhar. Uma URL ou um `host:port` nunca é um link.

<a id="3-projects"></a>
## 3. Projetos

**Abrir:** qualquer pasta com um dos 64 manifestos reconhecidos abre como um projeto de verdade — `package.json`, `Cargo.toml`, `go.mod`, `pom.xml`, `composer.json`, `foundry.toml`, `bower.json`, `Gruntfile.js` e afins — incluindo os manifestos das redes de contratos: um repositório Aiken (`aiken.toml`) ou Clarinet (`Clarinet.toml`) abre com suas trilhas reais já ligadas. Uma pasta simples de HTML com tags `<script>` e **sem** manifesto também abre, como projeto STATIC: a web clássica é de primeira classe, não um erro.

**Criar:** *Novo projeto…* oferece andaimes de verdade — Angular, Vue, Svelte, JavaScript puro, Elixir, PHP Web (LEMP) e Web clássica (jQuery). Cada um chega com as configurações de lint, formatação e testes já ligadas e um repositório git iniciado: um único commit de andaime que, quando o assistente roda a instalação para você, também carrega o arquivo de bloqueio — de modo que seu primeiro `git status` vem limpo.

**A árvore de arquivos** é o Estúdio de projeto (⇧⌘E). Clique com o botão direito num arquivo ou numa pasta para Novo, Recortar, Copiar, Colar, Excluir e Renomear e, como no Explorer do VS Code, **Copiar caminho**, **Copiar caminho relativo** (relativo ao projeto) e **Mostrar no Finder** (**Mostrar no Explorador de Arquivos** no Windows, **Abrir a pasta que contém** no Linux). Para o arquivo que você está editando, **Editar ▸ Copiar caminho** (⌥⌘C, Ctrl+Alt+C no Windows e no Linux) e **Editar ▸ Copiar caminho relativo** fazem o mesmo — também a partir do terminal ou da árvore, para o editor em que você digitou por último.

**Trocar de projeto é seguro:** se há dispositivos rodando (um servidor de desenvolvimento, um observador), a IDE pergunta antes de trocar e os desliga com limpeza. Ao sair, a IDE para tudo o que iniciou. Num encerramento forçado ela não consegue: um programa que é morto não tem tempo de parar os outros, então um servidor de desenvolvimento pode continuar rodando.

**Experimentos** são o jeito mais rápido de experimentar uma pilha. **Arquivo ▸ Novo experimento…** (⌥⌘K) escolhe um modelo e gera um projeto descartável em `~/.nmox/experiments`: sem git, sem recentes, já confiado, dependências instaladas — para que a **primeira execução simplesmente funcione**. Ele abre no próprio roteiro `EXPERIMENT.md`, que diz o que apertar, qual arquivo mudar e onde mora a inteligência da IDE para aquela pilha. Guarde o que virar alguma coisa: **Arquivo ▸ Experimentos…** ▸ **Promover** o tira de lá e inicia o git, **Duplicar** cria uma cópia ao lado para uma segunda abordagem, **Descartar** limpa o resto. A prateleira mostra a idade de cada um e seu custo medido em disco. Prefere o caminho guiado? A caixa de diálogo põe à frente os 93 espaços de aprendizado.

![A prateleira de espaços de aprendizado — quantidade, custo em disco, idade e todo o ciclo de vida](images/pt/spaces-shelf.png)

![Um experimento Express recém-criado: o roteiro aberto, as dependências instaladas, a API já servindo](images/pt/experiment-walkthrough.png)

**Executar, construir, testar — e parar:** o ▶ da barra (F6) executa o projeto do jeito que a cadeia de ferramentas dele executa: o script `dev`, `start` ou `serve` do package.json (o primeiro que houver), `cargo run`, `go run`, `dotnet run`, e para uma pasta de HTML um pequeno servidor estático na primeira porta livre a partir de 8000. Um projeto Node sem nenhum desses três scripts diz isso quando você aperta ▶ e mostra os scripts dele no **Explorador NPM**, onde um duplo clique roda um deles. Construir, Testar e Limpar ficam ao lado e no menu Executar. Um servidor de desenvolvimento que anuncia seu endereço acende o indicador ⇄ na barra de status e abre a página no navegador embutido. Tudo passa, na primeira vez, pela confirmação de confiança do espaço de trabalho. Uma execução que não conseguiu começar diz isso e oferece abrir o Doutor do ambiente. Para parar: o ■ à direita de Depurar (⌥⌘.) para todos os comandos em execução de uma vez e diz o que parou; **Executar ▸ Parar compilação/execução** para um e depois oferece **Repetir**. O ■ enxerga tudo que o produto inicia para você, instalações incluídas; ao passar o cursor, a dica nomeia exatamente o que uma pressão pararia, e desde quando cada coisa está rodando.

**Em um repositório como ele é:** o ▶ lê o que está lá. O `manage.py` do Django é iniciado com `runserver`. O Python roda a partir do `.venv` ou `venv` do projeto assim que você confia na pasta. Um projeto Go pode ter seu programa em `cmd/`. Em um repositório com vários pacotes, o ▶ pergunta qual executar, e a instalação que ele oferece vale para todos.

**`.env` em todo lugar:** se seu projeto tem um `.env`, os dispositivos lançados a partir do rack recebem essas variáveis. Edite-o e a barra de status anota que reinícios vão pegá-lo — processos em execução mantêm honestamente o ambiente antigo.

<a id="4-the-task-rack"></a>
## 4. O rack de tarefas

![O rack de tarefas](images/pt/tabs/the-task-rack.png)

O rack é o coração do produto. Cada ferramenta do seu fluxo de trabalho — npm, o empacotador, o executor de testes, o servidor de desenvolvimento, o linter, o git, a implantação — é um dispositivo físico num rack: os botões giratórios escolhem a tarefa, o GO executa, os LEDs mostram o estado e um visor conta em palavras o que aconteceu.

![O rack apontado para uma pequena loja em funcionamento — VERITAS passou nos testes, SURGE serve o site, MONITOR imprime o log, TEMPO marca o compasso e PING pede a página a cada batida](images/pt/task-rack.png)

**O básico:**

- **Adicione dispositivos** arrastando-os da paleta (ela tem categorias e um filtro de busca). Cada dispositivo traz seu cartão *Como usar*.
- **Rode alguma coisa** apertando o botão GO de um dispositivo. Passe o cursor antes: a dica mostra a linha de comando exata que será executada. Sem mágica.
- **Ligue um pipeline:** aperte **Tab** para girar o rack e ver a traseira. Puxe um cabo de patch da entrada **OK** de um dispositivo até a entrada **GO** do seguinte. Agora `instalar → construir → testar` é uma tecla só: a corrente anda sozinha e para na primeira falha. A saída rola pela tela de fósforo do dispositivo MONITOR.
- **Desfaça qualquer mudança de estrutura** com **⌘Z** — acrescentar, remover, recabear. Remover um dispositivo em execução para antes o processo dele.
- **As predefinições** entregam um rack inteiro já cabeado em um clique — Ship Gate, Dev Intelligence, Monorepo Lanes, E2E Loop, LAMP Bench, Web3 Bench, Uptime Watch. **Salvar patch** grava o rack ao lado do projeto como `.nmoxrack.json`; apontar para esse projeto de novo o carrega. Nada é salvo até você apertar esse botão.

![Tab gira o rack — os cabos da mesma execução: VERITAS inicia SURGE, os dois escrevem em MONITOR, SURGE liga TEMPO e dá a PING o seu endereço, e cada batida de TEMPO dispara PING](images/pt/rack-rear.png)

**Coordenação, quando o pipeline cresce:**

- **QUORUM** junta trilhas: só dispara quando *todas* as suas entradas cabeadas tiverem êxito — o clássico “espere o lint E os testes E a checagem de tipos”.
- **As comportas ENABLE** nos processos longos: a entrada ENABLE de um servidor de desenvolvimento quer dizer “não comece antes disto disparar”.
- **REFLEX** observa arquivos e roteia por padrão — `src/**/*.css` para uma corrente, `**/*.ts` para outra, por trilha num monorepo.
- **ROSETTA** escolhe a trilha de ferramentas em repositórios mistos (o rack detecta Node/Rust/Go/PHP/… por diretório e aponta cada dispositivo conforme).

**Trilhas que falam a sua própria cadeia de ferramentas.** Em AUTO, os dispositivos de lint e formatação (PURITY, GLOSS) falam a cadeia do próprio projeto em vez de recorrer a ferramentas Node em toda parte: um espaço Deno usa `deno lint` e `deno fmt`, um projeto Cargo usa `cargo clippy` e `cargo fmt`, um módulo Go usa `go vet` (ou `golangci-lint`, quando o projeto traz sua configuração) e `gofmt`. Um `biome.json` vira as trilhas Node para o Biome, e as posições explícitas do botão sempre vencem o AUTO.

**Seus próprios dispositivos.** A prateleira se estende com um editor de texto: qualquer `*.json` em `~/.nmox/devices.d/` vira um dispositivo de verdade — botões, LEDs, portas e cabos, salvo na montagem e alcançável pelo ⌘I. Declare um comando como uma lista de argumentos, dê nome a um botão, e `{{botão}}` é substituído quando o botão é apertado. As leis ficam com o anfitrião, não com o seu arquivo: **a confiança do espaço de trabalho guarda a primeira execução exatamente como num dispositivo embutido**. Para começar, pressione **Novo dispositivo…** embaixo da prateleira: ele grava um dispositivo que funciona e o abre para você mudar. Um arquivo que a prateleira recusa aparece ali com o nome e o motivo.

**As comportas de qualidade** transformam “parece pronto” em “está pronto”:

- **VITALS** roda o Lighthouse contra o seu servidor vivo e exige um piso de desempenho, acessibilidade, boas práticas ou SEO.
- **VERITAS** impõe um piso de cobertura e roda de novo exatamente os testes que falharam, pelo nome.
- **GAUNTLET** põe carga num endpoint e exige uma vazão mínima. **PRISM** vigia o tamanho do pacote, **BEACON** o certificado e a disponibilidade de uma URL, e **PREFLIGHT** é a lista de conferência antes do envio — ligue o OK dele ao seu dispositivo de implantação e as implantações fisicamente não saem enquanto tudo não estiver verde.
- **GOVERNOR** vigia regressões de gás no trabalho com Solidity (`.gas-snapshot`).

**Qualquer outra coisa:** **SOLDER** embrulha qualquer comando de shell como um dispositivo de primeira classe — e o rack inteiro **exporta para o GitHub Actions** (o seu pipeline local e a sua integração contínua são a mesma fiação). **HELM** roda comandos num servidor remoto por ssh, **TAIL** acompanha qualquer arquivo de log e **PHOSPHOR** é um terminal dentro do rack. Se o comando imprimir um endereço local, o indicador ⇄ acende como em qualquer dispositivo que sirva, e apaga quando a execução termina.

**O rack se mantém em dia sozinho.** Edite o `package.json` e o botão de scripts do NPM-9000 se atualiza no lugar. Edite um `Gruntfile` e o DYNAMO relê suas tarefas. Acrescente uma dependência e o visor do CRATE se atualiza. Sem reapontar, sem botões de atualizar.

### KVASIR — explica a última falha

![KVASIR explicando uma execução que falhou de verdade: o diagnóstico consentido e a correção no painel](images/pt/kvasir-explain.png)

**KVASIR** é assistência de IA do jeito do rack: um dispositivo que explica o erro que está agora no barramento MONITOR, não uma barra lateral de conversa. Quando uma execução falha, aperte **EXPLAIN** e o KVASIR pergunta à sua IA o que deu errado e qual é o próximo passo concreto. Um veredito curto aparece no visor; **VIEW** abre a resposta inteira. **MODEL** escolhe entre **FAST** (rápido e barato, o padrão) e **DEEP** (mais forte). EXPLAIN é azul: ele lê e pergunta, nunca toca no seu projeto.

O KVASIR responde no idioma configurado no NMOX Studio.

**Escolha sua IA, ponha sua chave.** O KVASIR funciona com **Claude (Anthropic)**, **ChatGPT (OpenAI)** ou **Gemini (Google)** — sua chave, sua escolha. Aperte **KEY…** para escolher o provedor e colar a chave dele; a escolha fica lembrada e a chave mora no chaveiro do sistema operacional (no Windows, criptografada nas configurações do aplicativo). As variáveis de ambiente usuais de cada provedor também são lidas, e uma chave guardada vence uma do ambiente. Se você perguntar ao KVASIR pelo editor antes de ele ter uma chave, ele oferece o mesmo formulário antes que você digite a pergunta; nas configurações, ele fica em **Rack e nuvem**, atrás de **Chave de API…**. Para um modelo no seu próprio computador há [uma página própria](tutorials/local-model.pt.md).

**Ou o seu próprio servidor de modelos.** A quarta opção da mesma lista é um servidor de modelos seu (Ollama, LM Studio, qualquer um compatível com OpenAI): informe o endereço dele e o nome de um modelo. Não é preciso chave, a menos que o seu servidor peça uma. O `http://` simples só é aceito para esta máquina (`localhost`, `127.0.0.1`, `[::1]`); qualquer outro host precisa ser `https://`. O consentimento nomeia o servidor, e é pedido de novo quando o endereço muda para outro.

**O que o KVASIR envia — e é tudo o que ele envia.** Na primeira vez que você aperta EXPLAIN, uma caixa de diálogo lista exatamente o que vai sair da sua máquina e o que não vai; nada é enviado sem esse consentimento, e o consentimento vale por provedor. Depois de um EXPLAIN bem-sucedido, o botão **VIEW** abre a resposta como uma conversa — dá para continuar perguntando sobre a mesma falha.

**Pergunte ao KVASIR sobre o seu código.** O mesmo assistente alcança o editor: selecione um trecho e escolha **Perguntar ao KVASIR sobre a seleção…**, ou **Editar com o KVASIR…** para dizer o que mudar e ver um antes e um depois antes de aplicar qualquer coisa. **⌥⌘G** completa no cursor com texto fantasma que só entra se você apertar Tab, e o indicador de ramo do git pode redigir a sua mensagem de commit.

**Aponte um agente para a sua IDE.** Ferramentas ▸ Agent Port (MCP)… abre um endpoint MCP que um assistente de fora pode consultar: ele é **somente leitura por construção**, fica desligado até você ligar, escuta apenas na interface local e exige o token gerado na partida.

O rack é extensível: plugins de terceiros podem acrescentar dispositivos (instale o NBM deles por Ferramentas ▸ Plugins). Para escrever um, veja [device-spi.md](device-spi.md).

<a id="5-the-editor"></a>
## 5. O editor

![Código jQuery na paleta NMOX Phosphor, a estrutura no Navegador](images/pt/editor.png)

Mais de 70 linguagens são realçadas como devem — a pilha moderna, a clássica (CoffeeScript incluído) e toda a camada de configuração, até `.env`, `.editorconfig`, configurações do nginx e do Apache, Dockerfiles e arquivos de bloqueio.

- **O autocompletar** conhece o contexto e também *as bibliotecas clássicas*: se o seu projeto carrega jQuery, MooTools, Prototype, Backbone/Underscore ou Knockout (por dependências do npm *ou* por simples tags `<script>`), as APIs delas aparecem ao completar. Projetos em jQuery 1.x ou 2.x ganham uma etiqueta honesta de fim de vida, não uma cobrança.
- **O esquema do Navegador (⌘7)** mostra a estrutura do arquivo para 64 tipos; clique para saltar.
- **O minimapa** — uma silhueta do arquivo inteiro ao lado da barra de rolagem de cada editor; clique ou arraste para rolar. O documento sempre cabe inteiro na faixa: as linhas encolhem à medida que o arquivo cresce. Exibir ▸ Minimapa liga e desliga em todos os editores abertos de uma vez.
- **A rolagem fixa** — as declarações que envolvem o topo da vista (a classe e depois o método em que você desceu) ficam presas acima do texto, até três linhas do próprio código; clique numa para saltar. A barra some quando nada envolve a primeira linha visível.
- **Ir para símbolo (⌥⇧⌘O)** salta para qualquer função, classe, regra ou título de todo o projeto digitando o nome, com correspondência por prefixo, por maiúsculas internas ou por curinga. O índice é limitado e honesto: `node_modules` é pulado e, num projeto muito grande, a caixa diz que indexou os primeiros 2.000 arquivos em vez de fingir que leu tudo.
- **Símbolos deste arquivo** — Navegar ▸ Ir para o símbolo neste arquivo… põe `@` na Pesquisa rápida e lista as funções, classes e regras do próprio arquivo com as linhas delas; digite depois do `@` para filtrar e aperte Enter para saltar. É a estrutura que o Navegador mostra, só que pesquisável.
- **Formatar** (Código-fonte ▸ Formatar; ⇧⌥F, o atalho do VS Code, no macOS) formata HTML, CSS, JSON e YAML com os formatadores do próprio editor, e um arquivo JavaScript, TypeScript, Vue, Svelte, Astro ou GraphQL com o Prettier do próprio projeto, quando o projeto configura um. Um projeto que não configura fica sabendo disso pela barra de status, que nomeia o comando que formata com os padrões do Prettier (botão direito, Formatar com Prettier); o texto que você digita enquanto o Prettier roda nunca é sobrescrito.
- **Alternar comentário de bloco** (⇧⌥A; Shift+Alt+A, e Ctrl+Shift+A no Linux) envolve a seleção, ou a linha do cursor, nos delimitadores de bloco da linguagem e os tira de novo. Um trecho que já contém um delimitador é recusado em vez de ser quebrado, e uma linguagem sem comentário de bloco diz isso. **Exibir ▸ Quebra automática de linha** (⌥Z / Alt+Z) quebra as linhas longas em todos os editores da linguagem do arquivo, e guarda a escolha.
- **Os snippets da sua equipe** — os arquivos `.vscode/*.code-snippets` que um repositório traz são oferecidos na completação: digite um prefixo, aperte ⌃Space, e a linha diz *prefixo — Nome (descrição)* com o arquivo do snippet ao lado. Aceitá-la insere o corpo com as paradas de tabulação (Tab passa de uma para outra), os espelhos, as variáveis e as transformações. Um snippet só é oferecido nas linguagens que o `scope` dele indica.
- **LSP** — abra um arquivo cujo servidor de linguagem esteja instalado (typescript, gopls, rust-analyzer, pyright, …) e você ganha diagnósticos, informações ao passar o mouse e ir para a definição. Os erros e avisos do servidor também viram linhas em **Itens de ação** (⌘6), com o nome do servidor (`[lsp:gopls]`), para cada arquivo sobre o qual o servidor já informou. Alguns servidores informam só sobre os arquivos que você tem abertos; o gopls informa sobre o pacote inteiro. Falta um servidor? A IDE oferece o comando de instalação em vez de falhar em silêncio.

  ![Itens de ação listando dois erros do gopls, um num arquivo que nunca foi aberto, com a contagem ✕ 2 ⚠ 0 na barra de status](images/lsp-action-items.png)

- **A janela de testes (⌥⌘2)** mostra todos os testes do projeto *antes de qualquer coisa rodar*, e roda um teste, um arquivo ou todos.
- **O `.editorconfig` é respeitado** — enquanto você digita e quando você salva. `indent_style`, `indent_size` e `tab_width` decidem o que Tab, Enter e a reindentação escrevem, então um projeto com tabulações recebe tabulações e um projeto de quatro espaços recebe quatro espaços, por arquivo e por seção de glob; cada gravação aplica `trim_trailing_whitespace` e `insert_final_newline`. Uma edição no `.editorconfig` chega aos editores abertos em poucos segundos. Um caractere de tabulação que já está no arquivo continua sendo desenhado com a largura de tabulação definida nas Opções, e `charset` e `end_of_line` não são aplicados. Os seus dispositivos de formatação (GLOSS e companhia) cuidam do resto.
- **O `.vscode/settings.json` de um repositório é respeitado do mesmo jeito**: `editor.tabSize`, `editor.insertSpaces` e `editor.indentSize` decidem a indentação, `files.trimTrailingWhitespace` e `files.insertFinalNewline` (quando valem `true`) são aplicados ao salvar, e um bloco de linguagem como `"[typescript]": {…}` os substitui para a linguagem dele. Quando o projeto também tem um `.editorconfig`, o `.editorconfig` vence onde quer que os dois digam algo. O `editor.detectIndentation` do VS Code, que deixa a indentação do próprio arquivo vencer, não tem equivalente aqui. O primeiro dos `editor.rulers` é onde o editor desenha a linha da margem direita, `editor.wordWrap` `"on"` ou `"off"` quebra as linhas dos arquivos desse projeto ou as mantém sem quebra, `files.exclude` esconde das árvores do projeto o que ele indica (um arquivo escondido continua abrindo pelo nome e continua indo nos commits), e **Localizar nos projetos** pula o que `files.exclude` e `search.exclude` indicam.
- **As suas próprias configurações do VS Code** vêm uma vez, quando você pede: **Ferramentas ▸ Importar configurações do VS Code…** lê o `settings.json` pessoal do seu VS Code (VS Code, Insiders ou VSCodium) e lista cada configuração que reconhece com o que ela vira aqui — indentação, quebra automática de linha, réguas, exibição de espaços em branco, remoção ao salvar, Formatar ao salvar, o minimapa, a Rolagem fixa e o salvamento automático. As configurações que significam exatamente o mesmo aqui começam marcadas, as parecidas dizem em que diferem, e Aplicar grava só as marcadas; todo o resto do arquivo é contado, nunca mostrado nem copiado.
- **As extensões que um repositório recomenda** — as extensões do VS Code não se instalam aqui, então **Ferramentas ▸ Extensões recomendadas do VS Code…** responde à pergunta que um `.vscode/extensions.json` levanta: para cada extensão recomendada, o que faz esse trabalho no NMOX Studio (um recurso integrado, uma janela, um dispositivo do rack, um servidor de linguagem e se ele está instalado) ou que nada o faz. Uma extensão que ele não conhece é dita desconhecida, nunca adivinhada.

### Expandir abreviação (⌥⌘E)

Digite uma abreviação do Emmet e aperte **⌥⌘E**: `ul>li*3` vira a lista pronta. Funciona em HTML, nos modelos do Angular e — na forma CSS — dentro de blocos `<style>` e atributos `style`, onde o recorte fica preso à região para que nunca engula a marcação em volta. Uma abreviação que o produto não reconhece é recusada e deixa o seu texto intacto.

### Tokens de design (propriedades personalizadas)

Digitar `var(` sugere os tokens declarados nas folhas de estilo reais do seu projeto, cada um com sua amostra de cor e o lugar onde está declarado. **⌘-clique** num uso de `var(--token)` salta para a declaração. As cores são pintadas como a cor que são — hex, `rgb()`, `hsl()`, nomes, e também `oklch()`, `lab()` e `color-mix()` — e **⌘-clique** num literal de cor abre um seletor que o substitui na mesma forma em que você escreveu.

### O atributo class conhece suas folhas de estilo

Digitar dentro de `class="…"` sugere as classes que o seu projeto realmente define, dizendo de qual folha vieram; **⌘-clique** numa classe salta para a regra dela, e **⌘-clique** num seletor `.classe` salta para o primeiro uso na marcação. **Renomear classe…** renomeia no projeto inteiro — só tokens completos, com a contagem por arquivo — e recusa em voz alta se o nome novo já existe ou se há mudanças não salvas.

### Rodar script, a partir do cursor

Na seção `scripts` de um `package.json`, **Rodar script** executa a linha onde está o cursor — pela mesma confirmação de confiança do espaço de trabalho e pelo mesmo ■ de qualquer outra execução.

### Chaves de ambiente, de primeira classe

Digitar `process.env.` ou `import.meta.env.` sugere as chaves que a sua família de arquivos `.env` realmente define, e **⌘-clique** salta para a linha que declara a chave. Os valores aparecem truncados: o lembrete está lá, o segredo não.

### As traduções do seu projeto

Os catálogos de tradução de um projeto web são dados que o editor lê, como suas folhas de estilo e seu `.env`. **Ferramentas ▸ Verificar traduções…** encontra os catálogos (i18next, vue-i18n, svelte-i18n, o XLIFF do Angular, Lingui, Paraglide, react-intl ou o do I18n Kit), escolhe o idioma de origem e relata três coisas, como sublinhados e linhas em Tarefas: **faltando** (formas de plural e de contexto são comparadas pela chave base), **idêntico à origem** (copiado em vez de traduzido) e **marcador divergente** — esse é o erro, porque uma tradução cujo conjunto de `{{name}}` ou `%s` difere da origem está quebrada. Um quarto achado, **não usado**, só aparece num censo completo.

### Os links da sua documentação

Um README é lido no GitHub, e um link nele que não leva a lugar nenhum é achado pelo próximo leitor, não por você. **Ferramentas ▸ Verificar links do Markdown…** lê cada arquivo Markdown do projeto apontado e verifica cada link e imagem relativos do jeito que o GitHub vai renderizá-los: o arquivo ou a pasta que ele nomeia precisa existir, e um `#heading` precisa ser um título desse arquivo pela regra de âncoras do GitHub (em minúsculas, sem pontuação, espaços viram hifens, um título repetido numerado `-1`, `-2`). Um link que não leva a lugar nenhum é um erro; um título que falta, e um link que sai do projeto, são avisos. Eles chegam como sublinhados no link e como linhas em Tarefas, e a barra de status resume a execução (`Links do Markdown: 12 arquivos, 148 links, 1 não leva a lugar nenhum`).

Links com esquema (`https:`, `mailto:`) não são verificados: nada sai da sua máquina. Nem o que está dentro de um bloco de código ou de um código em linha, já que um link num exemplo é um exemplo, nem o fragmento de um link para um arquivo de código-fonte (`app.js#L10` é a âncora de linha do GitHub). Um link que começa com `/` é lido a partir da raiz do projeto, como o GitHub o lê.

### Modelos do Angular, de primeira classe

Arquivos `.component.html` abrem com realce próprio de modelo, com os blocos `@if`/`@for` e as diretivas estruturais no autocompletar. Instale o Angular Language Service e a checagem de tipos do modelo chega de verdade: erre o nome de uma propriedade e o próprio compilador do Angular sugere o certo. **⌘B** num modelo salta para a definição, e o menu de contexto alterna entre o componente, seu modelo, seus estilos e seu teste.

### Componentes Vue e Svelte, de primeira classe

Arquivos `.vue` e `.svelte` abrem com realce próprio, autocompletar próprio (as runas pontuadas do Svelte 5 incluídas) e Emmet dentro dos blocos de modelo. Os diagnósticos do Vue chegam de verdade ao editor, pelo servidor de linguagem do próprio Vue.

### Depuração com pontos de parada de verdade

Clique na margem esquerda para pôr um ponto de parada e aperte F5. Quando nada está sendo depurado, o F5 começa a depuração: oferece as configurações do `.vscode/launch.json` do projeto quando existem e, se não, depura a entrada do próprio projeto (**Depurar ▸ Depurar Projeto principal**). Enquanto um programa está pausado, a mesma tecla o faz continuar. Se o projeto não tem nem configuração nem entrada, a barra de status diz isso e aponta para “Depurar o arquivo”. Para depurar só o arquivo que está no editor, aperte ⇧⌘F5, escolha **Depurar ▸ Depurar o arquivo** ou clique com o botão direito → **Depurar arquivo (pontos de interrupção)**, e o programa para ali — com a pilha, as variáveis e a avaliação de expressões. JavaScript e TypeScript funcionam de fábrica pelo adaptador embutido; Python usa debugpy e Go usa delve, que você instala. **Depurar no Chrome** faz o mesmo com uma página: os pontos de parada do seu código param dentro da IDE enquanto o navegador roda num perfil descartável. Tudo passa antes pela confirmação de confiança do espaço de trabalho. Um repositório que traz `.vscode/launch.json` tem uma terceira porta: digite o nome de uma configuração na Pesquisa rápida e Enter inicia o `program` de Node ou Python dessa configuração no `cwd` dela, com os `args`, o `env` e o `envFile` dela e o runtime que ela indica (`runtimeExecutable` e `runtimeArgs`, então uma configuração de `npm run dev` ou de `tsx` inicia como está escrita), se anexa a um processo `node --inspect` nesta máquina, ou abre a `url` de uma configuração de Chrome com o `webRoot` dela. `"program": "${file}"` é o arquivo que o editor mostra, e uma `preLaunchTask` que indica uma tarefa do `.vscode/tasks.json` roda primeiro: o depurador inicia quando a tarefa teve sucesso. Uma configuração que define qualquer coisa que o depurador não consegue repassar é recusada pelo nome na barra de status em vez de ser iniciada sem isso.

### Depuração no navegador

O JavaScript do navegador é depurado do mesmo jeito: clique com o botão direito num arquivo `.html`, `.js` ou `.ts` → **Depurar no Chrome (pontos de interrupção)**. Os pontos postos no editor param o código que roda *no navegador*, com a mesma pilha e as mesmas variáveis. O navegador segue a fonte mais viva: se um dispositivo já anuncia uma URL do projeto, é essa página que abre; senão, um `.html` abre do disco. Um script solto sem servidor não tem página — a linha de status diz isso em vez de adivinhar. O Chrome sobe com um perfil descartável e o seu fica intocado. Os **Web Workers** também são depurados: cada `new Worker(…)` vira a própria sessão.

### Apresentar e compartilhar

**Exibir ▸ Modo de apresentação** aumenta de uma vez todos os editores, a página do navegador embutido, a janela de saída e o terminal — e devolve tudo exatamente como estava ao sair. **Exibir ▸ Mostrar teclas** mostra em tamanho grande o atalho que você acabou de apertar, mas nunca o que você digita. **Editar ▸ Copiar como Markdown** copia a seleção como bloco cercado com a etiqueta de linguagem certa, e a variante **com link** acrescenta o link do GitHub para as mesmas linhas. **Editar ▸ Abrir no GitHub** e **Editar ▸ Copiar link do GitHub** (também pelo clique direito, no editor e na árvore do Estúdio de projeto) dão o mesmo link sem o bloco: a linha do cursor ou as linhas da seleção, um arquivo, ou uma pasta (a página `tree` dela; a pasta raiz do projeto é a página inicial do repositório). Abrir vai para o seu próprio navegador, onde você já está conectado, então blame e os comentários de revisão funcionam. Um arquivo fora de um repositório git, um repositório sem `origin` ou um origin que não é o GitHub é recusado na barra de status sem copiar nada, assim como um editor com alterações não salvas, já que o link mostraria linhas diferentes das que você vê. **Equipe ▸ Novo pull request no GitHub** (também no menu do indicador do git) abre no seu navegador a própria página New Pull Request do GitHub para o ramo em que você está: o passo depois de um push, sem procurar o repositório e o ramo à mão. Um HEAD destacado é recusado, já que não tem ramo nenhum para propor. **Ferramentas ▸ Salvar captura de tela…** pinta a janela inteira no dobro do tamanho, com variantes para a aba do editor sozinha, para a área de transferência e para copiar a árvore do projeto como Markdown.

<a id="6-the-studios"></a>
## 6. Os estúdios

### Acesso pelo teclado e por leitor de tela

Todo controle do rack tem um nome acessível, e isso é conferido a cada compilação. Os botões giratórios são controles deslizantes que respondem às setas, ao Início e ao Fim; os botões respondem a Espaço e Enter, inclusive os apagados, que dizem por que recusam; os LEDs e visores anunciam seu estado. Tab gira o rack — exceto quando o foco está num controle, onde ele cede lugar à navegação normal.

### Git, na barra de status

O indicador **⎇ ramo** mostra em que ramo você está e quantos arquivos mudaram; ele é lido do disco, então não custa processo nenhum. Um clique abre o histórico completo, e o menu traz **Diferenças do projeto**, **Anotar**, os pull requests pelo seu próprio `gh` e **Redigir mensagem de commit com o KVASIR**.

Depois dele, `↑2 ↓1` são os commits que o seu ramo tem e o upstream dele não tem (para enviar) e o contrário (para trazer), mostrados só quando não são zero e só para um ramo com upstream. O menu dele começa com **Trocar de branch…**, **Fazer commit…**, **Fazer pull…** e **Fazer push…**, os próprios diálogos do módulo git.

Ao lado do indicador, uma nota mais discreta responde à pergunta que você mais faz: quem escreveu a linha em que o cursor está? `Ada Lovelace, há 3 dias · Fix the parser` acompanha o cursor, no seu idioma, e a dica dela nomeia o commit e a data. Um clique oferece **Mostrar anotações** (as do arquivo inteiro, o mesmo **Anotar** que o indicador oferece), **Abrir commit no GitHub** (a página do próprio commit, quando o origin é um remoto do GitHub) ou **Copiar ID do commit**; numa linha ainda sem commit, o clique vai direto para as anotações. A nota pergunta ao git uma vez por versão salva do arquivo, nunca na inicialização e nunca para um arquivo fora de um repositório, e não diz nada de um arquivo que o git não acompanha. Uma linha que você alterou mas ainda não commitou mostra **Ainda sem commit**. Enquanto o arquivo tiver alterações não salvas, a nota mostra **Autoria da linha: alterações não salvas** em vez de um nome, porque o git lê o arquivo como ele está salvo e a linha 40 na tela não precisa ser a linha 40 no disco; salve e o nome volta. **Exibir ▸ Autoria da linha** esconde e mostra a nota.

### Quadro de tarefas (⌥⌘1)

Um kanban por projeto salvo em `.nmoxtasks.json` — ao lado do seu código e versionado junto com ele. Arraste os cartões ou mova-os pelo teclado: **⌘↑/⌘↓** reordena, e o cartão movido mantém o foco. Os limites de trabalho em andamento são conselho, não barreira: o cabeçalho fica vermelho e nada te impede. O botão **Visão geral** troca as colunas por um painel — em andamento, concluído hoje e na semana, fluxo por dia, cartões envelhecendo — e o relógio de ponto (**Bater ponto**) mede o tempo real por cartão, com um único relógio correndo no quadro inteiro. O **Standup** transforma tudo isso num relatório pronto para colar.

### Estúdio de blocos (⌥⌘5)

Componha Web Components de verdade com peças tipadas que se encaixam, ao jeito do Scratch: aninhamentos ilegais são recusados, o código nasce como um elemento personalizado autossuficiente, e clicar numa peça realça as linhas dela. Um servidor de pré-visualização em memória mostra o componente de verdade, composto com os demais componentes válidos da sua biblioteca. A ida e volta é exata: gerar de novo o que acabou de ser lido devolve o mesmo arquivo, byte a byte.

### Estúdio de API (⌥⌘8)

Coleções, requisições, ambientes com `{{variáveis}}` e testes, salvos em `.nmoxapi.json` — a credencial Bearer ou Basic de uma requisição fica guardada no chaveiro, não nesse arquivo; o valor de uma variável fica no arquivo, a menos que você marque “Secreta” em “Variáveis…”: aí ele também fica no chaveiro, o arquivo guarda só o nome, e um curl ou `fetch` copiado mantém `{{name}}` como está. Cada resposta ganha uma nota de segurança tirada dos seus cabeçalhos. Importe de curl, `.http`, OpenAPI, Postman, Insomnia e HAR; exporte para `.http` e copie como curl ou como `fetch`, com as variáveis já resolvidas.

**Executar coleção** envia em ordem todas as requisições de uma coleção e mostra em que deu cada uma. Na aba “Corpo”, “Formulário” envia textos e arquivos (`multipart/form-data`), e “Arquivo” envia um único arquivo como o corpo inteiro; antes de um arquivo ir pela primeira vez a um servidor, uma pergunta nomeia os dois. Na aba “Guardar”, uma requisição pega um valor da própria resposta, como o token de um login, e as seguintes o usam como `{{name}}`; os cookies vão e voltam como em um navegador. Tudo isso vive só na memória, a aba “Sessão” mostra a lista, e um valor guardado não vai a outro servidor sem uma pergunta.

**Usar uma entrada OAuth 2**, na aba “Auth”, envia o token que a entrada da coleção guarda, ou adiciona essa entrada para você preencher na aba “Corpo”. Quando quem entra é uma pessoa, uma pergunta nomeia antes a página e o endereço que receberá o código, e então o navegador se abre. O segredo do cliente é uma variável secreta do seu chaveiro, e o token vive só na memória. Quando ele expira, envie a entrada de novo.

### Estúdio de banco de dados (⌥⌘7)

SQLite, PostgreSQL, MySQL, MariaDB, MongoDB e CouchDB, com os drivers inclusos e as senhas no chaveiro. O console conhece o motor, cada instrução tem sua própria grade de resultados, e as linhas se editam na própria grade quando há chave primária — com prévia dos UPDATEs exatos antes de aplicar, e um motivo honesto quando algo é somente leitura. Exporta para CSV ou JSON, com as fórmulas neutralizadas.

### Estúdio de contratos (⌥⌘6)

A árvore de artefatos do Foundry e do Hardhat, um **Interagir** guiado pela ABI com retornos e reversões decodificados, um painel **Observar** que acompanha blocos e eventos, e a **Supervisão** com a tabela de gás, os veredictos de tamanho EIP-170 e a agenda de endereços. **Nunca chaves privadas**: os envios usam as contas destravadas de uma rede local, e as URLs secretas moram no chaveiro.

### Designer de infraestrutura (⌥⌘9)

Uma tela para DigitalOcean, Hetzner e Cloudflare: sincronize o que existe de verdade, atualize para ver as diferenças e destrua uma pilha com o custo dela à vista. Ligações ilegais recusam em voz alta e dizem por quê, e enquanto uma operação na nuvem está em curso a tela se tranca com uma faixa que avisa.

### Hub de operações (⌥⌘U)

![O Hub de operações — esta máquina, um host real e dois servidores simulados em leque, uma implantação lida de volta como nó de serviço, e o inspetor com fatos, medidores, relações e acompanhamento da implantação](images/ops-hub.png)

O Designer de infraestrutura é o que você quer que exista; o Hub de operações (**Janela ▸ Hub de operações**) é o retrato ao vivo do que existe: os servidores que você alcança, com esta máquina à esquerda. **Novo servidor…** pede um ao DigitalOcean ou Hetzner com o token do Designer de infraestrutura, mostra o preço antes da confirmação, e a lista de eventos narra cada passo observado. **mosh** e **ssh** abrem uma sessão no terminal do IDE. **Implantar…** compila o Dockerfile do projeto apontado no host e o executa; antes mostra os comandos exatos, com **Cancelar** como padrão. Cada host alcançável é sondado a cada 15 s (carga, memória, disco, contêineres), e as ligações são cheias se observadas, tracejadas se inferidas e pontilhadas se declaradas. **Adicionar host…** é para um servidor já seu; **Simulação** é um provedor de mentira, marcado e sem conta.

A roda aproxima e afasta, arrastar desloca a vista e **Ajustar** enquadra tudo. Um serviço tem **Logs**, **Shell** e **Reverter…**, que inicia a imagem anterior: nada é enviado nem compilado, e Enter responde **Não**. O Hub mantém seu próprio `known_hosts` em `~/.nmox/ops/` e nunca escreve no seu.

### IRC (⌥⌘3)

Um cliente completo dentro da IDE: TLS com verificação de nome de verdade, SASL, extensões IRCv3, completar com Tab, realces, URLs que abrem no navegador embutido, registro em disco, filtros seus e uma lista de canais que você filtra enquanto digita.

### O site que vem junto

**Ajuda ▸ Site do NMOX Studio (local)** serve o site do produto a partir do próprio rack dele, na interface local. Ele fala as mesmas quinze línguas que a IDE; o seletor fica no rodapé.

### Navegador web (⌥⌘4)

Um navegador de verdade dentro da IDE, com ferramentas de desenvolvedor próprias — console, DOM, rede, armazenamento e painéis para Vue, Svelte e Angular — porque o motor não traz inspetor e este aqui é nosso. Ele conhece o seu código: escolha um elemento, abra a linha que o produziu, mude o estilo ali mesmo, e a declaração vai parar na folha de estilo de origem. Salvar um arquivo recarrega a página, e há tamanhos de aparelho de verdade para testar o seu layout responsivo.

Páginas em escritas complexas aparecem com a forma certa: árabe, persa, urdu (nastaliq incluído), curdo, pashto, sindi, uigur, siríaco, thaana e n’ko ligam as letras e se leem na própria ordem, com os números na ordem deles; o hindi e as outras escritas índicas (bengali, gurmukhi, guzerate, oriá, tâmil, télugo, canarim, malaiala, cingalês), o tailandês, o tibetano, o birmanês e o khmer põem os sinais vocálicos e as conjunções consonantais no lugar; e os acentos escritos como caracteres separados (como o macOS escreve nomes de arquivo) ficam em cima das suas letras. O WebKit do JavaFX não faz nada disso sozinho. No macOS e no Windows, o navegador liga o próprio motor de texto complexo do WebKit, então campos de formulário, trechos em negrito e itálico, parágrafos justificados e seleções têm a medida exata. No Linux, onde esse interruptor não existe, o navegador dá forma ao texto ele mesmo e ajusta as suas estimativas de largura às fontes que a sua distribuição instalou, de modo que uma frase cheia de conjunções ou escrita em nastaliq pode ficar alguns pixels fora do lugar. O laosiano não recebe forma: o próprio texto do JavaFX também desloca as suas vogais. Hebraico, armênio, georgiano e etíope aparecem corretamente sozinhos, niqqud incluído.

<a id="7-docker"></a>
## 7. Docker

A aba Docker é um painel de controle: estado do motor, contêineres, imagens, volumes e redes, com iniciar, parar, ver registros e limpar. O dispositivo HARBOR do rack mostra o mesmo de relance. E como já foi dito: suba um contêiner de Postgres, MySQL ou Mongo e o Estúdio de banco de dados lhe oferece uma conexão pronta.

A aba **Dockerize** gera um `Dockerfile` de qualidade de produção, um `.dockerignore` e um arquivo de composição ajustados à cadeia de ferramentas do seu projeto — Node, PHP-FPM com nginx e outros.

<a id="8-wizards-and-kits"></a>
## 8. Assistentes e kits

Todos ficam em *Novo arquivo…* e no menu de contexto do projeto, e todos são **idempotentes e nunca sobrescrevem**: rodar de novo atualiza o que pertence ao próprio kit e deixa suas edições em paz; o que não pode ser reescrito aterrissa ao lado como um arquivo `.suggested`.

### Kit de padrões

`robots.txt`, `sitemap.xml`, o manifesto web, o `security.txt` do RFC 9116 e `humans.txt`, gerados a partir das suas respostas.

### Kit de PWA

Um conjunto completo de ícones forjado a partir de uma única imagem, variantes mascaráveis incluídas; um service worker legível — casca do aplicativo ou rede primeiro, você escolhe —, uma página para quando não há rede e a fiação do `index.html` que amarra tudo.

### Kit de acessibilidade

Acessibilidade como ponto de partida, não como auditoria depois do fato: `a11y.css` (um anel de foco visível, um utilitário para texto que só leitores de tela leem, estilos de link de salto e um bloco para quem prefere menos movimento), `A11Y-NOTES.md` com o percurso pelo teclado e as perguntas que nenhuma automação responde, e a fiação idempotente do `index.html` — o idioma, o link de salto, a folha de estilo. Um viewport que impede ampliar é avisado, nunca reescrito; o que o kit não consegue consertar, ele diz, sem tocar.

### Kit de internacionalização

Traduzível desde o primeiro dia, o irmão do kit de acessibilidade: `locales/en.json` e `locales/es.json` (um catálogo por idioma, as mesmas chaves), um `i18n.js` sem dependências que aplica o catálogo à marcação `data-i18n` (o texto de um elemento e, com `data-i18n-alt`, `data-i18n-aria-label`, `data-i18n-title` e `data-i18n-placeholder`, as palavras pelas quais uma imagem ou um controle é ouvido), mantém `<html lang>` honesto e mostra uma chave faltante como ela mesma, nunca como um vazio silencioso; mais `I18N-NOTES.md` — nada de fragmentos concatenados, `Intl` para datas e números, o percurso da direita para a esquerda e a pseudolocalização.

### Kit de contratos (Web3)

Escolha uma cadeia — Solidity com Foundry, Soroban, Solana, CosmWasm, ink!, Cairo, Move, Bitcoin com Miniscript, Clarity no Stacks, Cardano com Aiken ou TON com Tact — e um nome de contrato, e o kit monta o começo já provado ao vivo: manifesto, contrato, teste nativo e um CONTRACT-NOTES.md que nomeia os dispositivos do rack e os passos de uma vez só. As chaves nunca tocam o IDE.

### Kit clássico

Acrescente a qualquer código jQuery, MooTools, Prototype, Backbone com Underscore ou Knockout, seja versionado no repositório (versões fixadas, sha256 registrado) ou como dependências do npm; mais andaimes de webpack, grunt, gulp ou bower.

<a id="9-quick-search-status-line-and-staying-oriented"></a>
## 9. Busca rápida, barra de status e não perder o rumo

### O selo ⇄ servindo

Na barra de status aparece um selo **⇄ servindo** sempre que há servidores no ar: a execução do próprio IDE, os dispositivos que servem e qualquer comando que tenha impresso um endereço local. Clique e escolha um: ele abre no navegador embutido, ou no do sistema quando aquela aba não dá conta dele.

### ⌘I, o localizador universal

Uma única caixa alcança seus projetos (os recentes e os conhecidos), cada dispositivo do rack — pulando direto para os seus controles —, os **servidores no ar** (Enter abre no navegador), as requisições do Estúdio de API, as conexões e tabelas do Estúdio de banco de dados, os contratos, os nós de infraestrutura, os cartões do Quadro de tarefas (o resultado nomeia a coluna em que o cartão está), **os nomes dos comandos do VS Code** (*Format Document*, *Toggle Terminal*, *Git: Commit*, *Open Settings* — cada um aparece em *Comandos do VS Code* ao lado da ação que faz a mesma coisa aqui, então o nome dela aqui é o que você vai digitar da próxima vez) e os **scripts npm** do projeto apontado: digite `dev` ou `test` e o resultado diz *Executar script: dev — vite*; Enter o roda com o gerenciador de pacotes do próprio projeto (npm, yarn ou pnpm), exatamente como o duplo clique do Explorador NPM rodaria — a confiança do espaço de trabalho pergunta antes num projeto em que você ainda não confiou, a execução entra no ■ da barra de ferramentas, e um servidor de desenvolvimento que ela imprimir acende o selo ⇄. Num monorepo, os scripts são os que o Explorador NPM mostra. Um repositório que traz `.vscode/tasks.json` lista as tarefas dele do mesmo jeito — *Executar tarefa: build — make all* — e Enter executa a tarefa depois da mesma pergunta de confiança, na janela Output e sob o ■ da barra de ferramentas; uma tarefa de shell roda no shell que o VS Code usaria (o seu `$SHELL`, como shell de login no macOS; o PowerShell no Windows) ou naquele que o `options.shell` dela nomear; as tarefas das quais ela depende (`dependsOn`) rodam primeiro, `${file}` é o arquivo que está no editor e uma pergunta `${input:…}` é feita antes de qualquer coisa começar; uma tarefa que precisa de um valor que só o VS Code pode fornecer diz isso na barra de status em vez de rodar. O `problemMatcher` de uma tarefa transforma a saída dela em problemas nos Itens de ação e em sublinhados ondulados no editor, e uma tarefa ou configuração de depuração que depende de um observador em segundo plano (`tsc -w`) inicia assim que o matcher do observador diz que um ciclo terminou. Um nome de arquivo, a seleção ou uma resposta na linha de comando de uma tarefa de shell recebe as aspas daquele shell. O `.vscode/launch.json` do repositório lista as configurações dele ao lado — *Depurar: Launch Program — ${workspaceFolder}/server.js* — e Enter inicia o depurador de pontos de parada nessa configuração depois da mesma pergunta de confiança. As duas listas também estão nos menus: **Executar ▸ Executar tarefa…** e **Depurar ▸ Iniciar depuração…**.

**Localizar nos projetos (⇧⌘F) pesquisa o seu código, não o que o repositório ignora.** Num repositório git, a pesquisa pula tudo o que os próprios arquivos `.gitignore` do repositório (o da raiz e os aninhados) e `.git/info/exclude` ignoram, além do próprio `.git` — assim, pesquisar o nome de uma função encontra `src/`, e não as cópias em `node_modules` e `dist/` que o `.gitignore` dos modelos lista. Ela nunca vai além do que o git ignora: uma pasta que o seu repositório rastreia é pesquisada, seja qual for o nome dela. Fora de um repositório, ela também pula as pastas de build e de pacotes que toda varredura do produto pula (`node_modules`, `dist`, `build`, `out`, `target`, `coverage`, `.next`, `.nuxt`, `.svelte-kit`, `.angular`, `.venv`, `__pycache__`). As pastas continuam na árvore do projeto; só a pesquisa passa por elas sem entrar. Para pesquisar nelas mesmo assim, marque **Pesquisar em fontes geradas** na caixa de diálogo Localizar nos projetos (a escolha fica guardada até você desmarcá-la); Substituir nos projetos não oferece essa caixa e nunca reescreve o que o repositório ignora. Seu arquivo global de exclusões do git não é lido, então um caminho que só ele ignora continua sendo pesquisado.

### A barra de status diz o que está vivo

Ao lado do selo dos servidores estão o projeto mirado com sua cadeia de ferramentas e o ramo do Git com quantos arquivos você mudou. Tudo isso é lido do disco ou de registros que o produto já mantém: olhar não custa processo nenhum. Enquanto algo que a IDE verifica tiver um problema, uma contagem **✕ 2 ⚠ 1** mostra os erros e avisos de todos os servidores de linguagem e ferramentas; clique nela para abrir Itens de ação.

### A Bancada

É o porto seguro: projeto atual, arquivos abertos e recentes, projetos recentes e um atalho para cada superfície. Enquanto algo roda, a seção **EM EXECUÇÃO** abre a página — cada comando que o produto começou por você, com o endereço se ele anunciou um e desde que hora está rodando, mais cada servidor que um dispositivo do rack está servindo. Cada linha tem botões **Abrir** e **Parar** de verdade, alcançáveis pelo teclado e por leitor de tela, de modo que uma execução pode ser parada sem derrubar as outras. Todos os títulos da Bancada são botões de verdade: Tab chega, Enter abre. ⌘I alcança as mesmas execuções: digite «parar» e Enter para exatamente aquela. O que você mesmo parou se lê *parado* onde quer que o desfecho seja relatado, nunca como falha.

### Os atalhos do Emacs (e do Eclipse, e do IntelliJ)

Ferramentas ▸ Opções ▸ Atalhos de teclado (no macOS, NMOX Studio ▸ Settings… ▸ Atalhos de teclado) troca o perfil inteiro: os movimentos e o recortar e colar do Emacs em todo editor, ou os conjuntos do Eclipse e do IDEA se é ali que mora a sua memória muscular. Todo atalho do NMOX (a família de janelas ⌥⌘, o ⌘P de Ir para o arquivo, o ⌥⌘E do Emmet, os atalhos do VS Code) está registrado nos cinco perfis, então trocar de perfil nunca lhe custa os atalhos dos estúdios. Há uma exceção, de propósito: no perfil do Eclipse, ⇧⌘E continua sendo o Switch to Editor do próprio Eclipse, porque quem escolheu o Eclipse espera isso.

**O perfil de teclado do VS Code:** escolha **VS Code** no mesmo Atalhos de teclado ▸ Profile, ou digite *Usar o mapa de teclado do VS Code* na Pesquisa rápida, e os próprios atalhos do VS Code vencem onde quer que este produto tenha a ação: F5 começa ou continua a depuração e ⌘P abre um arquivo, enquanto um atalho sem nada aqui que corresponda, como o ⌘B, fica sem atribuição. Toda ação do NMOX também mantém um atalho nesse perfil.

<a id="10-the-safety-nets-things-you-dont-have-to-do-anything-for"></a>
## 10. As redes de segurança (aquilo pelo qual você não precisa fazer nada)

### A ressurreição da sessão

O rack fotografa o que está rodando a cada poucos segundos. Um fechamento forçado, uma queda, um `kill -9` — ao abrir de novo, um aviso lhe oferece retomar exatamente a sessão perdida, com um clique.

### A garantia contra órfãos

Sair do IDE mata todo processo que ele iniciou — servidores de desenvolvimento, interpretadores, correntes, vigias —, TERM primeiro, KILL se resistirem, descendentes incluídos.

### BLACKBOX e SONAR

Ponha o **BLACKBOX** no seu rack e você tem uma caixa-preta: cada partida e cada saída, com durações, tendências e o que mudou desde a última compilação no verde. O que você mesmo parou se lê PARADO — nem verde nem falha, e nunca aquilo que se pede ao KVASIR para explicar. O **SONAR** mostra quem ocupa suas portas, cruzado com o Docker, e com um clique expulsa quem se sentou na 3000.

### Arquivos que nunca são pisados

Os quatro arquivos de trabalho dos estúdios (`.nmoxapi.json`, `.nmoxdb.json`, `.nmoxweb3.json`, `.nmoxinfra.json`) recarregam quando você os edita fora do IDE — mas se houver mudanças por salvar, você é perguntado, nunca sobrescrito. Um arquivo corrompido é posto de lado como `.bak` e relatado, nunca trocado em silêncio.

### TypeScript sem compilar

Um projeto cuja entrada seja `index.ts`, `main.ts` ou `src/index.ts` roda a partir do IGNITION com a própria remoção de tipos do Node (`--experimental-strip-types`, a partir do Node 22.6; padrão desde o 23.6 e o 22.18 LTS). A recusa de um Node mais velho é traduzida na frase que nomeia esse piso.

### O seu idioma

O NMOX Studio fala quinze idiomas: English, Español, Français, Deutsch, Русский, Українська, Polski, Português (Brasil), Bahasa Indonesia, Filipino, Tiếng Việt, 简体中文, हिन्दी, עברית e العربية. Escolha o seu em **Opções ▸ Geral ▸ Idioma** — cada um escrito no próprio nome, para você sempre achar o seu. A escolha vai para os seus ajustes de inicialização (`etc/nmoxstudio.conf`, como um argumento `--locale`) e também vale na hora. Mudam: menus, diálogos, dicas, barras de status, a tela de boas-vindas e as opções. Fica: o vocabulário dos painéis do rack (GO, STOP, EXPLAIN — são etiquetas de aparelho, como num sintetizador), e os diálogos mais fundos da plataforma, que ainda não têm tradução. Talvez você nunca precise escolher: uma instalação nova já fala o idioma do seu sistema, e também a partir de um país que nunca nomeamos — Taiwan, Singapura, Portugal e Quebec aterrissam no próprio idioma, e não em inglês, porque os catálogos levam o nome de um idioma e jamais o de um país.

### A checagem diária de atualizações

Discreta, uma vez por dia: se há uma versão mais nova, uma notificação leva você ao gerenciador de módulos, na aba de atualizações, onde o centro de atualizações instala os módulos novos no lugar. Desliga-se em Opções ▸ Geral.

<a id="11-learning-spaces"></a>
## 11. Espaços de aprendizagem

### Confira o seu trabalho

Alguns espaços trazem pontos de conferência: escolha um deles e **Arquivo ▸ Verificar meu trabalho** verifica os exercícios de verdade — o que os arquivos afirmam é conferido em Java puro, inclusive as conferências de *ausência*, que são o jeito de verificar «você mudou o título»: o texto original do exemplo precisa ter sumido. O que os comandos afirmam passa pela própria cadeia de ferramentas do espaço. Cada ✗ responde com a dica do próprio espaço, e quando algo falha o relatório oferece **Explicar com o KVASIR…**: os pontos que falharam e, numa conferência de arquivo, o seu próprio arquivo, limitados e sob um consentimento que diz exatamente o que sai. A resposta se lê como a de um tutor: o que mudar, e depois confira de novo.

### Os seus próprios tutoriais

Ponha um arquivo `*.json` em `~/.nmox/learn-catalog.d/` e ele entra no seletor, com o mesmo esquema dos que já vêm; um `slug` igual substitui o da casa. Dá aula? Escreva construindo: faça do exercício um projeto normal e **Arquivo ▸ Exportar como espaço de aprendizado…** monta esse arquivo para você — os arquivos de amostra, o seu `TUTORIAL.md`, o roteiro de execução e os seus pontos de conferência —, validado contra o analisador do próprio seletor antes de ser escrito, de modo que o que você entrega aos alunos é exatamente o que o seletor deles vai carregar.

### O catálogo

*Novo espaço de aprendizagem…* oferece 93 tutoriais que já vêm juntos — linguagens, arcabouços e bibliotecas. Cada um gera um pequeno projeto de amostra, um tutorial guiado e um rack já com um **interpretador de verdade** montado: você digita no rack e um interpretador vivo responde. O botão ENGINE escolhe entre 37 interpretadores; se faltar algum, o botão INSTALL o instala ali mesmo, mostrando o progresso na tela. Os espaços moram em `~/.nmox/learn`, longe do seu trabalho de verdade.

### Primeiros passos, na tela de boas-vindas

Uma quarta coluna lista os seis primeiros gestos — abrir um projeto, rodar algo no rack, ver um servidor subir, perguntar ao KVASIR sobre código, experimentar um espaço de aprendizagem, apontar um agente para o IDE — e marca cada um a partir de registros que o produto já guarda. Cada linha é uma porta: um clique abre aquela janela ou ação. Uma marca nunca se desfaz; a coluna some quando os seis estão prontos, ou quando você aperta **Esconder esta lista**.

### As três respostas do menu Ajuda

**Novidades…** traz as notas da versão que você roda, embutidas na própria compilação; no primeiro início depois de uma atualização elas se abrem sozinhas com o que a sua instalação ainda não viu. **Relatar um problema…** monta um relato com o seu ambiente e as últimas quarenta linhas do registro, já ocultadas — a sua pasta pessoal vira `~`, o seu usuário `<user>`, e tudo que pareça uma credencial vira `[redacted]` —; você edita, e **Abrir no GitHub** preenche uma questão que você mesmo envia, ou copia. O produto nunca envia nada por conta própria. **Atalhos de teclado…** lista cada atalho do NMOX no seu perfil ativo, lido do mapa em uso, de modo que não pode divergir do que os menus fazem. **Fazer uma pergunta…** abre a página de perguntas do projeto no seu navegador; a aplicação não envia nada.

<a id="12-when-somethings-wrong"></a>
## 12. Quando algo dá errado

### O Doutor do ambiente

No menu Ferramentas, ele sonda ao vivo 66 ferramentas externas — node, npm, docker, forge, composer, gopls… — e mostra a versão encontrada e o comando de instalação do que faltar.

### Muros com porta

Se falta um servidor de linguagem ou uma ferramenta, o IDE diz qual comando rodar, ou se oferece para rodá-lo; nunca uma falha seca. O TypeScript 7 não traz tsserver, então o editor inicia o servidor de linguagem do próprio TypeScript 7 (`tsc --lsp`): o seu na hora, o de um projeto assim que você confia no projeto. O TypeScript 5 e o 6 são atendidos como antes. Se uma porta de rede está ocupada, o erro nomeia o processo que se sentou nela, e o SONAR o expulsa.

### Um GO que não faz nada

Olhe o visor dele: os dispositivos se explicam com palavras, e a dica do botão GO mostra o comando exato que ele rodaria, para você poder tentá-lo num terminal.

### O aplicativo abre no nada (macOS)

Sem janela e sem erro, no primeiro início depois de instalar: num build assinado isso não deveria acontecer. Se acontecer, a cópia está danificada ou foi alterada após o download — verifique com `codesign --verify --deep --strict "/Applications/NMOX Studio.app"` e baixe de novo se falhar. Os registros ficam em `~/Library/Application Support/nmoxstudio/…/var/log/` se você precisar abrir uma questão.

<a id="appendix-the-files-nmox-studio-writes-and-what-to-commit"></a>
## Apêndice: os arquivos que o NMOX Studio escreve (e quais versionar)

Tudo o que o IDE guarda de um projeto é um arquivo JSON legível na raiz do projeto, feito para ser compartilhado com o seu time.

| Arquivo | O que tem dentro | Versionar? |
|---|---|---|
| `.nmoxapi.json` | Coleções, requisições, ambientes e testes do Estúdio de API | **Sim** — o colega recebe toda a sua bancada |
| `.nmoxdb.json` | Conexões, consultas salvas e histórico | **Sim** — as senhas *nunca* estão ali (ficam no chaveiro) |
| `.nmoxweb3.json` | Redes e caderno de endereços do Estúdio de contratos | **Sim** — os endereços secretos *nunca* estão ali (ficam no chaveiro) |
| `.nmoxinfra.json` | A tela de infraestrutura: nós, fiação, propriedades | **Sim** — os tokens *nunca* estão ali (ficam no chaveiro) |
| `.nmoxtasks.json` | O Quadro de tarefas: colunas, cartões, limites | **Sim** — o time divide um quadro; ignore se quiser pessoal |
| `.gas-snapshot` | As referências de gás do Foundry (o GOVERNOR vigia) | **Sim** — é assim que as regressões de gás aparecem na revisão |
| `.env` | As suas variáveis de ambiente | **Não** — é exatamente para isso que existe o `.env` |
| `*.bak` | Um arquivo de trabalho ilegível, guardado para você | Não — recupere o que precisar e apague |

Edite qualquer um dos quatro arquivos `.nmox*.json` fora do IDE, ou traga as mudanças de um colega, e o estúdio correspondente recarrega sozinho — a não ser que você tenha mudanças por salvar ali, e aí ele pergunta antes.

Fora do projeto: `~/NMOX` é a bancada padrão, os experimentos moram em `~/.nmox/experiments`, os espaços de aprendizagem em `~/.nmox/learn`, e o estado do próprio IDE — disposição das janelas, patches do rack, preferências — no diretório de usuário da plataforma.
