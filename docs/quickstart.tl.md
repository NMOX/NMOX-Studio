# Mabilisang simula: limang minuto hanggang tumakbo ang iyong proyekto

<!-- languages -->
[English](quickstart.md) · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · [Português (Brasil)](quickstart.pt.md) · [Bahasa Indonesia](quickstart.id.md) · **Filipino** · [Tiếng Việt](quickstart.vi.md) · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

Pinapatakbo ng pahinang ito ang isa sa sarili mong mga proyekto sa loob ng NMOX Studio. Sinasaklaw lang nito ang kailangan mo para roon. Ang [gabay ng gumagamit](user-guide.tl.md) ang buong manwal. Kung gumagamit ka ng VS Code, basahin ang [galing sa VS Code](coming-from-vscode.tl.md) pagkatapos nito.

<a id="1-install-one-minute"></a>
## 1. Mag-install (isang minuto)

**macOS, gamit ang Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Minsang itatanong ng Homebrew kung pinagkakatiwalaan mo ang cask na ito: sagutin ng `y`. Hindi na ito magtatanong muli kapag nag-update ka.

**macOS, Windows, Linux, nang walang Homebrew:** i-download ang pinakabagong release para sa iyong OS mula sa [pahina ng mga release](https://github.com/NMOX/NMOX-Studio/releases/latest):

| OS | File | Pagkatapos |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Hilahin ang app papunta sa Applications. |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Patakbuhin ang installer. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Ibang Linux | `NMOX-Studio-<version>-linux.tar.gz` | I-unpack ito at patakbuhin ang `bin/nmoxstudio`. |

May sariling Java runtime ang bawat isa sa mga file na ito, kaya wala ka nang ibang kailangang i-install. Ang portable zip lang ang nangangailangan ng Java 21 o mas bago na nasa makina na. Kailangan pa rin ng mga proyekto mo ang sarili nilang mga tool: kailangan ng proyektong JavaScript ang Node at npm. Walang kailangan sa mga ito ang isang simpleng pahinang HTML, CSS at JavaScript.

Para sa Apple silicon ang file ng macOS, para sa x64 ang file ng Windows, at para sa x86-64 ang mga file ng Linux. Sa ibang processor, gamitin ang portable zip at ang sarili mong Java 21 o mas bago. Nasa [mga tanong na unang itinatanong](faq.md), sa Ingles, ang laki, ang memory at kung ano ang ipinapadala ng app sa network.

Sa macOS, notarized ng Apple ang app. Sa unang beses na buksan mo ito, itatanong ng macOS kung bubuksan ang isang app na na-download mula sa internet: i-click ang **Open**.

Sa Windows, hindi pa napipirmahan ang installer, kaya sa unang beses ay sasabihin ng SmartScreen na *Windows protected your PC*. I-click ang **More info**, saka ang **Run anyway**.

<a id="2-open-your-project-one-minute"></a>
## 2. Buksan ang iyong proyekto (isang minuto)

Buksan ang **NMOX Studio**. Nagbubukas ito ng tatlong tab: **Maligayang Pagdating**, **Rack ng Gawain** at **Browser**.

Para buksan ang iyong proyekto, piliin ang **Talaksan ▸ Buksan ang Folder…** (⌥⌘O sa macOS, Ctrl+Alt+O sa Windows at Linux) at piliin ang folder nito. Magagawa mo rin ito mula sa terminal, gaya ng gagawin mo gamit ang `code .`:

```bash
cd ~/code/my-app
nmox .
```

Agad bumabalik ang command. Kung tumatakbo na ang NMOX Studio, sa kanya mapupunta ang folder; kung hindi, magsisimula ito. Inilalagay ng Homebrew, ng Windows installer at ng mga package para sa Linux ang `nmox` sa iyong PATH. Para sa install mula sa DMG, tingnan ang [paglalagay ng `nmox` sa iyong PATH](user-guide.tl.md#2-first-launch).

Itinuturing na proyekto ang isang folder kung mayroon itong `package.json`, `Cargo.toml`, `go.mod`, `pom.xml`, `composer.json`, `pyproject.toml` o isa sa 57 pang file ng proyekto. Itinuturing ding proyekto ang isang folder ng payak na mga HTML file.

Tatlong bagay ang nangyayari kapag nagbukas ka ng proyekto:

- Ipinapakita ng **Studio ng Proyekto**, sa kaliwa, ang iyong mga file.
- Ipinapakita ng status line, sa ibaba, ang iyong git branch. Sumasama rito ang bilang ng mga binagong file kapag pinagkakatiwalaan na ang folder, dahil pinapatakbo ng pagbibilang ang git.
- Inihahanda ang **Rack ng Gawain** ayon sa uri ng proyekto. Vite console ang nakukuha ng proyektong Vite, mga lane para sa pagpapatakbo, pag-debug at pagsubok ang nakukuha ng proyektong Cargo, at iba pa. Ang folder na hindi pa proyekto pero may iisang script — isang `hello.py`, `app.js` o `main.go` — ay binibigyan ng device na **SOLDER** na nakatakda nang patakbuhin ang file na iyon: buksan ang tab na **Rack ng Gawain** at pindutin ang **GO**.

Kung ang folder ay isang git repository na hindi mo pa pinagkakatiwalaan, sinasabi ng isang abiso kung ano ang naghihintay hanggang gawin mo iyon: ang bilang ng mga binagong file, at ang hover, completion at go-to-definition para sa mga wikang ang mga server ay nagpapatakbo ng code ng proyekto. I-click ang abiso para magpasya.

Galing sa mga language server ang hover, completion at go-to-definition. Kasama sa mga installer para sa macOS, Windows at Linux ang para sa TypeScript at JavaScript: mayroon na ng mga ito ang `.ts` o `.js` na file sa unang bukas mo pa lang, nang walang ibang ini-install. Ang proyektong may naka-install na TypeScript 7 ay gumagamit ng sarili nitong compiler kapag pinagkatiwalaan mo na ito.

Kapag TypeScript 5 o 6 ang naka-install sa proyekto, ang kasamang server ang nagbibigay ng hover at completion, at pinapangalanan ng isang abiso ang `typescript-language-server` para sa natitira: ang mga error ng bersyong ginagamit ng proyekto mo. Ini-install ito ng isang click gamit ang npm, kasama ang server ng ESLint kapag may ESLint configuration ang proyekto. (Kung walang npm sa iyong PATH, kinokopya na lang ng click ang command.) Nakukuha ng mga nakabukas na file ang kanilang intelligence pagkatapos ng install; hindi mo na kailangang buksan muli ang mga ito. Walang dalang TypeScript ang portable zip: doon, isang abiso ang nag-aalok na i-install ang kulang.

<a id="3-run-it-one-minute"></a>
## 3. Patakbuhin ito (isang minuto)

Pindutin ang **▶** sa toolbar, o ang F6. Pinapatakbo nito ang iyong proyekto gaya ng pagpapatakbo ng mga tool nito: ang script na `dev`, `start` o `serve` mula sa `package.json`, `cargo run`, `go run`. Ginagamit nito ang sariling package manager ng iyong proyekto: npm, pnpm o yarn, o bun para sa proyektong Bun.

Itinatanong ng NMOX Studio kung pinagkakatiwalaan mo ang isang folder kapag na-click mo ang abisong iyon, o sa unang beses na magpatakbo ka ng anuman doon. Walang pinapatakbong sariling code ang proyektong hindi mo pa pinagkakatiwalaan: walang script, build o test, at wala ring git o language server, dahil pareho nilang pinapatakbo ang tinutukoy ng proyekto. I-click ang **Pagkatiwalaan ang Workspace** para sa sarili mong code.

Kung dev server ang iyong proyekto, lilitaw ang address nito sa status line sa tabi ng simbolong **⇄**, at bubukas ang pahina sa tab na **Browser**. Baguhin ang isang file at i-save, at muling maglo-load ang pahina.

Para ihinto ang lahat ng tumatakbo, pindutin ang **■** sa tabi ng ▶, o ang ⌥⌘. (Option, Command at tuldok).

Kung walang nangyari, tingnan ang tab na **Output** sa ibaba. Ipinapaliwanag nito kung bakit hindi makapagsimula ang pagtakbo, halimbawa na hindi naka-install ang isang tool o hindi pa naka-install ang mga dependency, at nag-aalok itong ayusin iyon. Inililista ng **Kasangkapan ▸ Doktor ng Environment…** ang bawat tool na magagamit ng NMOX Studio at ipinapakita kung alin ang naka-install.

<a id="4-find-anything-thirty-seconds"></a>
## 4. Hanapin ang kahit ano (tatlumpung segundo)

Pindutin ang **⌘I** (Ctrl+I sa Windows at Linux) at mag-type. Hinahanap ng **Mabilis na Paghahanap** ang mga file, mga aksyon sa menu, mga simbolo, mga device ng rack, mga tumatakbong server at command, at ang mga script sa iyong `package.json`. Pindutin ang Enter para buksan o patakbuhin ang resulta.

Pindutin ang **⌘P** para magbukas ng file ayon sa pangalan.

<a id="5-test-it-thirty-seconds"></a>
## 5. Subukin ito (tatlumpung segundo)

Pindutin ang **⌃F6** (Alt+F6 sa Windows at Linux) para patakbuhin ang mga test ng iyong proyekto. Para makita ang bawat test sa proyekto bago mo patakbuhin ang alinman, buksan ang bintanang **Mga Test** gamit ang ⌥⌘2.

<a id="6-plug-a-cable-one-minute"></a>
## 6. Magkabit ng kable (isang minuto)

Sa kable, napapasimulan ng isang tool ang isa pa. Dito, ang mga test mo ang nagpapasimula ng server mo.

1. Buksan ang tab na **Rack ng Gawain**. Kailangan mo ng dalawang device: **VERITAS** ang nagpapatakbo ng mga test at **SURGE** ng server. Kung wala ang isa, i-double-click ito sa istante sa kaliwa.
2. Pindutin ang **Tab**. Iikot ang rack at makikita mo ang mga jack. I-click ang **OK** ng VERITAS, tapos ang **RUN** ng SURGE: iyan ang kable mo.
3. Pindutin muli ang **Tab**, tapos ang **TEST** sa VERITAS. Kapag pumasa ang mga test, magsisimula ang server. Kapag may bumagsak, hindi.

Walang proyektong may mga test? I-clone ang repository ng NMOX Studio at buksan ang [`examples/demo-shop`](../examples/demo-shop/README.md): nakakabit na ang mga kable ng rack nito, at sinadyang bumagsak ang isa sa mga test nito.

<a id="if-you-have-no-project-handy"></a>
## Kung wala kang proyektong handa

- Gumagawa ang **Talaksan ▸ Bagong Proyekto…** ng tunay na proyekto mula sa isang template (Angular, Vue, Svelte, React na may Vite, payak na JavaScript, PHP, Elixir na may Mix at iba pa). Nililikha nito ang mga file, inihahanda ang git at ini-install ang mga dependency.
- Nagbubukas ang **Talaksan ▸ Bagong Lugar ng Pag-aaral…** ng isang may-gabay na tutorial. Nauuna sa listahan ang *Ang Iyong Unang Web Page*.

<a id="where-to-go-next"></a>
## Saan susunod

- **[Ang Rack ng Gawain](user-guide.tl.md#4-the-task-rack)**. Isang device sa rack ang bawat tool na pinapatakbo mo, at pinagdudugtong sila ng mga kable sa pagitan ng mga device: halimbawa, patakbuhin ang mga test tuwing pumapasa ang build.
- **[Ang editor](user-guide.tl.md#5-the-editor)**. Kasama ang Emmet, mga patse ng kulay, pag-debug gamit ang breakpoint para sa Node at Chrome, at mga template ng Angular.
- **[Ang mga studio](user-guide.tl.md#6-the-studios)**. Ang Studio ng API, Studio ng Database, Studio ng Kontrata at Studio ng Block, at ang Task Board.
- Ipinapaliwanag ng **[talahuluganan](glossary.tl.md)** ang sariling mga salita ng produkto: rack, patch, jack, lane, pagtutok (aim), KVASIR.
