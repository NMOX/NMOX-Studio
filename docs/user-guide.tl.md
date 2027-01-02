# NMOX Studio — Gabay ng gumagamit

<!-- languages -->
[English](user-guide.md) · [Español](user-guide.es.md) · [Français](user-guide.fr.md) · [Deutsch](user-guide.de.md) · [Русский](user-guide.ru.md) · [Українська](user-guide.uk.md) · [Polski](user-guide.pl.md) · [Português (Brasil)](user-guide.pt.md) · [Bahasa Indonesia](user-guide.id.md) · **Filipino** · [Tiếng Việt](user-guide.vi.md) · [简体中文](user-guide.zh.md) · [हिन्दी](user-guide.hi.md) · [עברית](user-guide.he.md) · [العربية](user-guide.ar.md)
<!-- /languages -->

Kung paano gamitin ang produkto. Dinadaanan ng gabay na ito ang mga tampok sa pagkakasunod-sunod na makakaharap mo: pag-install, unang pagbukas, mga proyekto, ang rack, ang mga studio, ang mga wizard at ang mga panangga.

---

<a id="1-install"></a>
## 1. Pag-install

**macOS (inirerekomenda):**
```bash
brew trust --cask nmox/nmox-studio/nmox-studio
brew install nmox/nmox-studio/nmox-studio
```

Ang linyang `brew trust` ang minsanang kumpirmasyon ng Homebrew para sa anumang third-party na tap — hindi ka na tatanungin muli sa mga update. Ang app ay nilagdaan gamit ang Apple Developer ID at notarized ng Apple, kaya tinatanggap ito ng Gatekeeper gaya ng dumating — kinokopya lang ito ng cask at wala nang iba. Ganoon din kung mano-manong i-install mula sa DMG.

**Lahat ng iba pa:** kumuha ng file mula sa [pinakabagong bersyon](https://github.com/NMOX/NMOX-Studio/releases/latest) — `.dmg` para sa macOS, `-setup.exe` para sa Windows, `.deb` para sa Debian/Ubuntu, karaniwang `.tar.gz` para sa Linux. Lahat ng apat ay may sariling Java runtime; walang kailangang i-install nang maaga. Ang `-portable.zip` lamang ang artefact na gumagamit ng sarili mong Java (kailangan ng Java 21+ sa PATH, o patakbuhin gamit ang `--jdkhome <landas-ng-jdk>`).

> **macOS, unang pagbukas:** i-double-click ito. Minsang itatanong ng macOS kung bubuksan ang isang app na na-download mula sa internet, at sasabihin nitong sinuri na ito ng Apple: i-click ang **Open**. Ang app ay nilagdaan gamit ang Apple Developer ID at notarized, at nakakabit ang tiket sa app at sa DMG, kaya gumagana ang pagsusuri kahit offline — walang right-click at walang `xattr`. Ang panloob na updater ay nag-i-install sa iyong user directory imbes na sa app bundle, kaya hindi kailanman nasisira ng pag-update ang lagdang iyon.
>
> Kung ang isang install ng 3.0.0, 3.0.1 o 3.0.2 ay sumagot ng *"NMOX Studio.app" Not Opened* (hindi nabuksan), iyon ay depekto sa paraan ng pagsisimula ng app sa launcher script nito, na naayos sa 3.1.0: i-install ang 3.1.0 o mas bago (`brew upgrade --cask nmox-studio`, o isang bagong download).

### Pagbe-verify ng iyong download

Opsyonal, dalawampung segundo, at dalawang pagsusuri dahil magkaiba ang tinatanong nila.

**Ito ba ang mga byte na inilabas namin?** Gumagana sa lahat ng plataporma at sakop ang bawat file — kasama sa release ang `SHA256SUMS` at `SHA256SUMS.asc`:

```bash
curl -sL https://raw.githubusercontent.com/NMOX/NMOX-Studio/main/KEYS | gpg --import
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

**Mananagot ba ang macOS para dito?** Ibang tanong, sinasagot ng Apple:

```bash
spctl --assess --type execute -vv "/Applications/NMOX Studio.app"
```

Dapat mong makita ang `source=Notarized Developer ID`. Hindi pa nilalagdaan ang mga Windows installer: para sa download sa Windows, ang pagsusuri sa itaas ang paraan.

### Pag-update

Nag-aalok ang **Kasangkapan ▸ Mga Plugin ▸ Mga Update** (o ang **Tulong ▸ Tingnan ang mga update**) ng mga modyul ng produkto mula sa anumang mas bagong bersyon, mula sa update center na “NMOX Studio Updates”, na nakaturo sa pinakabagong release sa GitHub. I-install, i-restart kapag hiniling, tapos na. Tumitingin din nang kusa ang plataporma, lingguhan bilang default (baguhin ito sa **Kasangkapan ▸ Mga Plugin ▸ Mga Setting**), at hiwalay doon, minsan sa isang araw ay binabanggit ng IDE ang mas bagong release; patayin iyon sa Mga Opsyon ▸ Pangkalahatan (NMOX Studio ▸ Settings… sa macOS, Kasangkapan ▸ Mga Opsyon sa ibang OS). Nilagdaan ang bawat modyul at kasama sa produkto ang sertipiko, kaya naiinstall ang mga update nang walang tanong tungkol sa sertipiko.

Pinapalitan ng updater ang mga modyul, hindi ang application na nakapalibot sa mga ito. Ang kasamang Java runtime, ang launcher at ang NetBeans Platform mismo ay nagbabago lamang kapag nag-install ka ng release (`brew upgrade --cask nmox-studio`, o isang bagong download), at sinasabi iyon ng release notes ng release na nagbabago sa isa sa mga ito — halimbawa ang command na `nmox` at ang mga ayos sa macOS launcher sa 3.1.0. Hindi makapag-update sa loob ng app ang isang install na mas luma sa 2.35.0, dahil inilipat ng 2.35.0 ang plataporma: mag-install na lang ng kasalukuyang release.

<a id="2-first-launch"></a>
## 2. Unang pagbukas

Mula sa terminal, binubuksan ng `nmox .` ang folder na kinatatayuan mo, gaya ng `code .`: `cd myproject && nmox .`. Itinututok ang isang folder nang eksakto gaya ng pagtutok ng Buksan ang Folder… sa welcome page, may manifest man o wala; ang isang file ay bumubukas sa editor (`nmox src/app.js`), sa isang linya kung pangalanan mo ito gaya ng ginagawa ng `code -g` (`nmox src/app.js:42` — tinatanggap ang column, at bumubukas ang editor sa simula ng linya). Tinatanggihan sa terminal ang pangalang wala roon (`nmox: typo.js: no such file or folder`) sa halip na may simulan. Tinatanggap ang `-r` ng VS Code at binubuksan ng `-n` sa iisang bintana; tinatanggihan ayon sa pangalan ang `-a` at `-v`. Binubuksan ng `nmox -w file` ang file at naghihintay hanggang isara mo ang tab nito, at ikinukumpara ng `nmox -d left right` ang dalawang file sa diff view, kaya nagiging editor at difftool ng git ang NMOX Studio: `git config --global core.editor "nmox -w"`, at ipinapakita ng `nmox --help` ang mga linyang gumagawa rito na difftool at mergetool. I-save ang mensahe, isara ang tab, at magpapatuloy ang git. Kapag nakatakda ang mergetool (`mergetool.nmox.cmd` na `nmox -w "$MERGED"`), binubuksan ng `git mergetool` sa editor ang bawat file na may conflict. Sa file na iyon, at sa anumang file na may mga conflict marker ng git, may isang kulay ang kasalukuyang panig ng bawat conflict at iba naman ang papasok, at may babala ang linyang `<<<<<<<` na ang quick fix nito (⌘. sa Mac, Alt+Enter sa iba, o ang bumbilya sa gilid) ay nag-aalok ng tatlong pagpipilian ng VS Code: **Tanggapin ang kasalukuyang pagbabago**, **Tanggapin ang papasok na pagbabago** at **Tanggapin ang parehong pagbabago**. Iisang edit ang bawat isa, na binabawi ng iisang ⌘Z; kung nagbago ang bloke matapos lumabas ang babala, walang napapalitan at sinasabi iyon ng status line. Walang alok ang bloke na hindi eksaktong hugis ng git (pangalawang separator, bloke sa loob ng bloke), sa halip na hula. Ang mga kulay ay ang mga entry na “Merge conflict” sa Mga Opsyon ▸ Mga font at kulay ▸ Highlighting. Ipinapakita ng **Pangkat ▸ Gamitin ang NMOX Studio sa Git…** ang mga setting na iyon katabi ng mga halaga nila ngayon, at itinatakda ang mga ito para sa iyo. Bumubukas ang commit message bilang sariling file ng git: komento ang mga linyang `#`, ang isinulat mo lang ang sinusuri ang baybay, at may babala ang summary line na lumampas sa 72 character kung saan pumuputol ang mga tool ng git. Hina-highlight ng listahan ng `git rebase -i` ang bawat command at commit, at inaalis ng I-toggle ang comment ang isang linya nang hindi ito binubura. Kung hindi, agad bumabalik ang command — sinisimulan ng unang `nmox` ang IDE sa background, at ibinibigay ng bawat kasunod ang folder nito sa IDE na tumatakbo na. Ang `nmox` lang ay nagsisimula lamang ng IDE. Paano ilalagay ang `nmox` sa iyong PATH:

- **macOS, Homebrew:** ang cask na ang nagli-link nito para sa iyo.
- **macOS, mula sa DMG:** i-link (hindi kopyahin) ang launcher ng app —
  `sudo mkdir -p /usr/local/bin && sudo ln -s "/Applications/NMOX Studio.app/Contents/MacOS/nmox-studio" /usr/local/bin/nmox`.
  Kapag sinimulan sa pamamagitan ng link, alam nitong galing ito sa terminal; kapag sinimulan mula sa Finder o sa Dock, kumikilos ito gaya ng dati.
- **Windows:** ang kahong *Add "nmox" to PATH* ng installer, naka-tsek bilang default. Magbukas ng bagong terminal pagkatapos; ang terminal na bukas na ay may lumang PATH pa rin.
- **Linux:** ini-install ng `.deb` ang `/usr/bin/nmox`. Mula sa tarball, i-link ito mismo: `ln -s "$PWD/nmox-studio-<version>/bin/nmox" ~/.local/bin/nmox`.

Sa Linux at Windows, maibibigay mo rin ang isang folder sa NMOX Studio nang walang terminal, at itinututok ito sa parehong paraan:

- **Linux (ang `.deb`):** inililista ng iyong file manager ang NMOX Studio sa ilalim ng *Open With* para sa isang folder. Hindi ito nagiging default mo para sa mga folder; nananatiling ang file manager iyon.
- **Windows:** i-tsek ang kahong *Add "Open with NMOX Studio" to the right-click menu of folders in Explorer* ng installer (nagsisimula itong walang tsek, gaya ng sa VS Code). Pagkatapos ay nag-aalok ang Explorer ng **Open with NMOX Studio** sa isang folder at sa bakanteng espasyo sa loob nito; sa Windows 11 nasa ilalim ito ng *Show more options*. Inaalis ito ng pag-uninstall.

Sa macOS, gamitin ang `nmox .` o ang **Talaksan ▸ Buksan ang Folder…**. Hindi pa kayang ibigay ng *Open With* ng Finder at ng icon sa Dock ang isang folder sa NMOX Studio, kaya hindi iniaalok ng app ang sarili nito roon.

Bumubukas ang IDE kasama ang tatlong tab sa tabi ng lugar ng editor: **Maligayang Pagdating → Rack ng Gawain → Browser**. Isang ⌥⌘ shortcut lang ang layo ng bawat ibang window, at nakalista ang mga ito sa hanay na MGA KASANGKAPAN ng welcome page. Sa kaliwang dock: **Studio ng Proyekto** (puno ng mga file at mga template), ang batayang **Lugar ng Trabaho** at ang **Explorer ng NPM**. Gumagawa ng folder na `~/NMOX` bilang default na workspace; doon nakaturo ang rack hanggang magbukas ka ng proyekto.

![Unang pagbukas — ang welcome page na may tatlong tab](images/tl/tabs/workbench.png)

Mga shortcut na sulit matutunan sa unang araw (nakalista rin silang lahat sa welcome tab):

| Shortcut | Binubuksan |
|---|---|
| **⌘I** | Mabilisang paghahanap — naaabot ang lahat |
| **⇧⌘P** | Mabilisang paghahanap din — ang kombinasyong tinatawag ng VS Code na Command Palette |
| **⌘9** | Rack ng Gawain |
| **⌥⌘0** | Lugar ng Trabaho |
| **⌥⌘1** | Task Board |
| **⌥⌘2** | Mga Test |
| **⌥⌘3** | Kliyente ng chat na IRC |
| **⌥⌘4** | Browser (nakapaloob na WebKit, may DevTools) |
| **⌥⌘5** | Studio ng Block |
| **⌥⌘6** | Studio ng Kontrata |
| **⌥⌘7** | Studio ng Database |
| **⌥⌘8** | Studio ng API |
| **⌥⌘9** | Taga-disenyo ng Infrastructure |
| **⌥⌘U** | Hub ng Ops |
| **⌘8** | Docker Panel |
| **⌘7** | Balangkas ng kasalukuyang file |
| **⇧⌘N / ⌥⌘O** | Bagong Proyekto… / Buksan ang Folder… |
| **⌥⌘K / ⇧⌘L** | Bagong Eksperimento… / Bagong Lugar ng Pag-aaral… |
| **⇧⌘E** | Studio ng Proyekto, nakatutok sa puno ng file |
| **⇧⌘X** | Kasangkapan ▸ Mga Plugin |
| **⌃\`** | Isang terminal sa folder ng proyekto, o ang nakabukas na (Ctrl+\` sa Windows at Linux) |
| **⌥⌘P / ⌥⇧⌘K** | Lumipat ng Proyekto… / Mga Eksperimento… |

Galing sa VS Code? Itinutugma ng [Galing sa VS Code](coming-from-vscode.tl.md) ang mga kombinasyon at ang mga ideya, kasama ang pagsulat sa Windows at Linux sa tabi ng sa macOS.

**Bumubukas sa ⌘-click ang mga lokasyon sa Terminal** (Ctrl-click sa Windows at Linux). I-click ang lugar na ipinrint ng isang tool at bubukas ang file sa linyang iyon: `src/app.ts:42:7` mula sa tsc, `(/abs/app.js:10:5)` sa stack frame ng Node o Jest, `tests/test_x.py:12:` mula sa pytest, `--> src/main.rs:3:5` mula sa rustc, `File "x.py", line 12` mula sa traceback ng Python. Bumubukas ang absolute path gaya ng pagkaka-print nito. Binabasa ang relative mula sa folder ng itinututok na proyekto, kung saan sinisimulan ng ⌃\` ang shell nito; pagkatapos ng `cd` papasok sa isang subfolder, maaaring tumukoy ang path sa file na wala roon, at sinasabi ng status line kung aling path ang hinanap nito sa halip na manghula. Hindi kailanman link ang URL o ang `host:port`.

<a id="3-projects"></a>
## 3. Mga Proyekto

**Pagbubukas:** anumang folder na may isa sa 64 kinikilalang manifest ay bumubukas bilang tunay na proyekto — `package.json`, `Cargo.toml`, `go.mod`, `pom.xml`, `composer.json`, `foundry.toml`, `bower.json`, `Gruntfile.js`, at mga kauri — kasama na ang mga manifest ng mga contract chain: ang isang Aiken (`aiken.toml`) o Clarinet (`Clarinet.toml`) na repositoryo ay bumubukas na nakakabit na ang tunay nitong mga linya. Bumubukas din ang payak na folder ng HTML na may `<script>` at **walang** manifest, bilang proyektong STATIC: ang klasikong web ay first-class dito, hindi isang mali.

**Paglikha:** nag-aalok ang *Bagong Proyekto…* ng tunay na mga balangkas — Angular, Vue, Svelte, payak na JavaScript, Elixir, PHP Web (LEMP), at Klasikong web (jQuery). Bawat isa ay dumarating na nakakabit na ang mga setting para sa lint, format at pagsusulit, at may nakahandang git na repositoryo: iisang commit ng balangkas na, kapag pinatakbo ng wizard ang pag-install para sa iyo, dala rin ang lockfile — kaya malinis ang iyong unang `git status`.

**Ang puno ng file** ay ang Studio ng Proyekto (⇧⌘E). I-right-click ang isang file o folder para sa Bago, Gupitin, Kopyahin, I-paste, Tanggalin at Palitan ang pangalan, at — gaya ng Explorer ng VS Code — **Kopyahin ang Path**, **Kopyahin ang Relative Path** (kaugnay ng proyekto) at **Ipakita sa Finder** (**Ipakita sa File Explorer** sa Windows, **Buksan ang Folder na Kinalalagyan** sa Linux). Para sa file na ine-edit mo, ganoon din ang ginagawa ng **Baguhin ▸ Kopyahin ang Path** (⌥⌘C, Ctrl+Alt+C sa Windows at Linux) at ng **Baguhin ▸ Kopyahin ang Relative Path** — mula rin sa terminal o sa puno, para sa editor na huli mong tinipahan.

**Ligtas ang paglipat:** kung may tumatakbong mga kagamitan (isang development server, isang tagamasid), nagtatanong ang IDE bago lumipat at malinis itong pinapatay. Sa paglabas, pinapatay ng IDE ang lahat ng sinimulan nito. Hindi nito magagawa iyon sa sapilitang pagsasara: walang oras ang pinatay na programa para patayin ang iba, kaya maaaring tumakbo pa ang isang development server.

**Ang mga eksperimento** ang pinakamabilis na paraan para subukan ang isang stack. Ang **Talaksan ▸ Bagong Eksperimento…** (⌥⌘K) ay pumipili ng template at gumagawa ng pansamantalang proyekto sa `~/.nmox/experiments`: walang git, walang kamakailan, pinagkakatiwalaan na, nakainstall na ang mga dependency — para **gumana agad ang unang Patakbuhin**. Bumubukas ito sa sarili nitong gabay na `EXPERIMENT.md`, na nagsasabi kung ano ang pipindutin, aling file ang babaguhin, at kung saan naroon ang talino ng IDE para sa stack na iyon. Itago ang nagiging kapaki-pakinabang: **Talaksan ▸ Mga Eksperimento…** ▸ **I-promote…** ang naglalabas nito at nag-uumpisa ng git, **I-duplicate** ang gumagawa ng kopya sa tabi para sa pangalawang paraan, at **Itapon…** ang nag-aalis ng iba. Ipinapakita ng istante ang edad ng bawat isa at ang nasukat nitong laki sa disk. Mas gusto mo ang gabay na landas? Inuuna ng dialog ang 93 espasyo ng pagkatuto.

![Ang istante ng mga espasyo ng pagkatuto — bilang, laki sa disk, edad, at ang buong siklo](images/tl/spaces-shelf.png)

![Isang bagong eksperimentong Express: bukas ang gabay, nakainstall ang mga dependency, naghahain na ang API](images/tl/experiment-walkthrough.png)

**Patakbuhin, buuin, subukin — at itigil:** ang ▶ sa toolbar (F6) ay pinapatakbo ang proyekto gaya ng pagpapatakbo ng sarili nitong mga kasangkapan: ang script na `dev`, `start` o `serve` mula sa package.json (ang unang mayroon ito), `cargo run`, `go run`, `dotnet run`, at para sa payak na folder ng HTML ay isang maliit na static na server sa unang bakanteng port mula 8000. Ang proyektong Node na walang alinman sa tatlong script na iyon ay nagsasabi nito kapag pinindot mo ang ▶, at ipinapakita ang mga script nito sa **Explorer ng NPM**, kung saan pinapatakbo ng double-click ang isa. Katabi nito at nasa menu ng Patakbuhin ang Buuin, Subukin at Linisin. Ang development server na nag-aanunsyo ng address nito ay nagpapailaw sa ⇄ sa status bar at binubuksan ang pahina sa nakapaloob na browser. Ang lahat ay dumadaan muna sa pagtatanong ng tiwala sa workspace. Ang pagtakbong hindi makasimula ay tapat na sinasabi ito at nag-aalok buksan ang Doktor ng Environment. Para huminto: ang ■ sa kanan ng Debug (⌥⌘.) ay pinapatigil ang lahat ng tumatakbong utos nang sabay at sinasabi kung ano ang pinatigil; ang **Patakbuhin ▸ Ihinto ang build/run** ay pinapatigil ang isa at pagkatapos ay nag-aalok ng **Ulitin**. Nakikita ng ■ ang lahat ng sinisimulan ng produkto para sa iyo, pati na ang mga pag-install; kapag inilapit ang cursor, pinangangalanan ng tooltip nang eksakto kung ano ang ititigil ng isang pindot, at kung mula kailan tumatakbo ang bawat isa.

**Sa isang repository kung ano ito:** binabasa ng ▶ kung ano ang naroon. Sinisimulan ang `manage.py` ng Django gamit ang `runserver`. Tumatakbo ang Python mula sa `.venv` o `venv` ng proyekto kapag pinagkatiwalaan mo ang folder. Maaaring nasa `cmd/` ang programa ng isang proyektong Go. Sa repository na maraming package, tinatanong ng ▶ kung alin ang patatakbuhin, at para sa lahat ang install na iniaalok nito.

**`.env` saanman:** kung may `.env` ang iyong proyekto, natatanggap ng mga kagamitang inilunsad mula sa rack ang mga variable na iyon. Baguhin ito at tatalâ ang status bar na kukunin ito ng mga muling pagsisimula — tapat na pinapanatili ng tumatakbong proseso ang lumang kapaligiran nito.

<a id="4-the-task-rack"></a>
## 4. Ang Rack ng Gawain

![Ang Rack ng Gawain](images/tl/tabs/the-task-rack.png)

Ang rack ang puso ng produkto. Bawat kasangkapan sa daloy ng iyong trabaho — npm, ang bundler, ang tagapagpatakbo ng pagsusulit, ang development server, ang linter, ang git, ang paglalagay — ay isang kagamitan sa isang rack: pumipili ng gawain ang mga knob, pinapatakbo ito ng GO, ipinapakita ng mga LED ang kalagayan, at sinasabi sa iyo ng isang LCD sa mga salita kung ano ang nangyari.

![Ang rack na nakatutok sa isang munting tindahan habang tumatakbo ito — pumasa ang mga pagsubok sa VERITAS, inihahain ng SURGE ang sityo, inililimbag ng MONITOR ang tala nito, nagbibigay ng kumpas ang TEMPO, at hinihingi ng PING ang pahina sa bawat kumpas](images/tl/task-rack.png)

**Ang batayan:**

- **Magdagdag ng kagamitan** sa pamamagitan ng paghila mula sa paleta (may mga kategorya at panala ito). May sariling kard na *Paano gamitin* ang bawat kagamitan.
- **Magpatakbo ng isang bagay** sa pagpindot ng GO ng isang kagamitan. Ilapit muna ang cursor: ipinapakita ng tooltip ang eksaktong linya ng utos na tatakbo. Walang mahika.
- **Ikabit ang isang daloy:** pindutin ang **Tab** upang ibaling ang rack sa likuran nito. Hilahin ang patch cable mula sa jack na **OK** ng isang kagamitan papunta sa jack na **GO** ng susunod. Ngayon ang `i-install → buuin → subukin` ay iisang pindot na lamang: umaandar ang tanikala nang mag-isa at humihinto sa unang pagkabigo. Umaagos ang output sa pantalang posporo ng kagamitang MONITOR.
- **Bawiin ang anumang pagbabago sa istruktura** sa pamamagitan ng **⌘Z** — pagdaragdag, pagtatanggal, muling pagkakabit. Ang pagtanggal ng tumatakbong kagamitan ay pinapatigil muna ang proseso nito.
- **Ang mga preset** ay nagbibigay ng buong nakakabit na rack sa isang pindot — Ship Gate, Dev Intelligence, Monorepo Lanes, E2E Loop, LAMP Bench, Web3 Bench, Uptime Watch. Isinusulat ng **I-save ang Patch** ang rack sa tabi ng proyekto bilang `.nmoxrack.json`; kapag tumutok muli sa proyektong iyon, nilo-load ito. Walang nai-save hanggang pindutin mo ito.

![Ibinabaling ng Tab ang rack — ang mga patch cable ng pagtakbo ring iyon: pinasisimulan ng VERITAS ang SURGE, kapwa sila sumusulat sa MONITOR, binubuksan ng SURGE ang TEMPO at ibinibigay sa PING ang address nito, at pinaaandar ng bawat kumpas ng TEMPO ang PING](images/tl/rack-rear.png)

**Pag-uugnay, kapag lumaki ang iyong daloy:**

- **QUORUM** ang nagtatagpo ng mga linya: pumuputok lamang ito kapag *lahat* ng nakakabit nitong pasukan ay nagtagumpay — ang klasikong “hintayin ang lint AT ang pagsusulit AT ang pagsusuri ng uri”.
- **Ang mga tarangkahang ENABLE** sa mga matagal tumakbo: ang pasukang ENABLE ng isang development server ay nangangahulugang “huwag magsimula hangga’t hindi pumuputok ito”.
- **REFLEX** ang nagbabantay sa mga file at nagruruta ayon sa padron — `src/**/*.css` sa isang tanikala, `**/*.ts` sa iba, kada linya sa isang monorepo.
- **ROSETTA** ang pumipili ng linya ng kasangkapan sa mga halo-halong repositoryo (tinutukoy ng rack ang Node/Rust/Go/PHP/… kada direktoryo at itinutok ang bawat kagamitan nang naaayon).

**Mga linyang nagsasalita ng sarili mong kasangkapan.** Sa AUTO, ang mga kagamitan sa lint at format (PURITY, GLOSS) ay nagsasalita ng kasangkapan ng mismong proyekto sa halip na abutin ang mga kagamitang Node saanman: ang isang workspace na Deno ay gumagamit ng `deno lint` at `deno fmt`, ang proyektong Cargo ng `cargo clippy` at `cargo fmt`, ang modyul na Go ng `go vet` (o `golangci-lint` kapag may dalang kompigurasyon ang proyekto) at `gofmt`. Binabaling ng isang `biome.json` ang mga linyang Node sa Biome, at laging nananaig sa AUTO ang tahasang posisyon ng knob.

**Ang sarili mong mga kagamitan.** Napapalawak ang istante gamit ang isang editor ng teksto: anumang `*.json` sa `~/.nmox/devices.d/` ay nagiging tunay na kagamitan — mga knob, pindutan, LED, port at kable, naiimbak sa kabitan at naaabot mula sa ⌘I. Ipahayag ang isang utos bilang hanay ng mga argumento, pangalanan ang isang knob, at ihahalili ang `{{knob}}` kapag pinindot ang pindutan. Nananatili sa punong-abala ang mga batas, hindi sa iyong file: **binabantayan ng tiwala sa workspace ang unang pagtakbo nang eksakto gaya sa isang kagamitang nakapaloob**. Para magsimula, pindutin ang **Bagong Device…** sa ilalim ng istante: sumusulat ito ng kagamitang gumagana at binubuksan ito para baguhin mo. Ang file na tinanggihan ng istante ay makikita roon kasama ang pangalan at dahilan.

**Ang mga tarangkahan ng kalidad** ang nagpapalit ng “mukhang tapos” sa “tapos na”:

- **VITALS** ang nagpapatakbo ng Lighthouse laban sa iyong buhay na server at humihingi ng pinakamababang antas ng bilis, ng pagkamaaabot, ng mabubuting kasanayan, o ng SEO.
- **VERITAS** ang nagpapatupad ng pinakamababang saklaw at inuulit nang eksakto ang mga pagsusulit na bumagsak, ayon sa pangalan.
- **GAUNTLET** ang naglalagay ng bigat sa isang endpoint at humihingi ng pinakamababang daloy. **PRISM** ang nagbabantay sa laki ng bundle, **BEACON** sa sertipiko at pagkabuhay ng isang URL, at **PREFLIGHT** ang tsek-lista bago magpadala — ikabit ang OK nito sa iyong kagamitan sa paglalagay at hindi talaga makakatakbo ang paglalagay hangga’t hindi berde ang lahat.
- **GOVERNOR** ang nagbabantay sa mga pag-urong ng gas sa gawaing Solidity (`.gas-snapshot`).

**Anupaman ang iba:** binabalot ng **SOLDER** ang anumang utos sa shell bilang isang ganap na kagamitan — at ang buong rack ay **nailalabas sa GitHub Actions** (ang iyong lokal na daloy at ang iyong integrasyon ay iisang kabitan). Nagpapatakbo ang **HELM** ng mga utos sa malayong server sa pamamagitan ng ssh, sinusundan ng **TAIL** ang anumang file ng talaan, at ang **PHOSPHOR** ay isang terminal sa loob ng rack. Kung magpi-print ang utos ng lokal na address, nagliliwanag ang ⇄ gaya sa anumang naghahaing kagamitan, at namamatay ito pagkatapos ng pagtakbo.

**Kusang nananatiling magkasundo ang rack.** Baguhin ang `package.json` at magsasariwa sa kinalalagyan ang knob ng mga script ng NPM-9000. Baguhin ang isang `Gruntfile` at babasahin muli ng DYNAMO ang mga gawain nito. Magdagdag ng dependency at magsasariwa ang tanaw ng CRATE. Walang muling pagtutok, walang pindutang pang-refresh.

### KVASIR — ipinapaliwanag ang huling pagkabigo

![KVASIR na nagpapaliwanag ng tunay na bumagsak na pagtakbo: ang pinahintulutang diyagnosis at ang pag-aayos sa harapan](images/tl/kvasir-explain.png)

Ang **KVASIR** ay tulong ng AI sa paraan ng rack: isang kagamitang nagpapaliwanag sa maling nasa MONITOR bus ngayon, hindi isang gilid na panel ng usapan. Kapag bumagsak ang isang pagtakbo, pindutin ang **EXPLAIN** at tatanungin ng KVASIR ang iyong AI kung ano ang nagkamali at kung ano ang konkretong susunod na hakbang. Isang maikling hatol ang dumadapo sa pantalan; binubuksan ng **VIEW** ang buong sagot. Pumipili ang **MODEL** ng **FAST** (mabilis at mura, ang likas) o **DEEP** (mas malakas). Asul ang EXPLAIN: nagbabasa ito at nagtatanong, hindi nito hinahawakan kailanman ang iyong proyekto.

Sumasagot ang KVASIR sa wikang nakatakda sa NMOX Studio.

**Piliin ang iyong AI, ilagay ang iyong susi.** Gumagana ang KVASIR sa **Claude (Anthropic)**, **ChatGPT (OpenAI)** o **Gemini (Google)** — iyong susi, iyong pili. Pindutin ang **KEY…** upang piliin ang tagapaglaan at idikit ang susi nito; naaalala ang pinili, at nakatira ang susi sa keychain ng operating system (sa Windows, naka-encrypt sa mga setting ng app). Binabasa rin ang karaniwang mga environment variable ng bawat tagapaglaan, at nananaig ang naimbak na susi sa isang mula sa kapaligiran. Kapag nagtanong ka sa KVASIR mula sa editor bago ito magkaroon ng key, iniaalok nito ang parehong form bago mo i-type ang tanong; sa settings, nasa **Rack at Cloud** ito sa likod ng **API Key…**. Para sa modelo sa sarili mong computer, may [sariling pahina](tutorials/local-model.tl.md).

**O ang sarili mong model server.** Ang ikaapat na pagpipilian sa parehong listahan ay ang sarili mong model server (Ollama, LM Studio, anumang compatible sa OpenAI): ibigay ang address nito at ang pangalan ng model. Hindi kailangan ng susi maliban kung hinihingi ito ng server mo. Ang payak na `http://` ay tinatanggap para sa makinang ito lamang (`localhost`, `127.0.0.1`, `[::1]`); `https://` dapat ang anumang ibang host. Pinapangalanan ng pahintulot ang server, at hinihingi itong muli kapag lumipat ang address sa ibang server.

**Kung ano ang ipinapadala ng KVASIR, at iyon na ang lahat.** Sa unang pagpindot mo sa EXPLAIN, inililista ng isang dayalogo nang eksakto kung ano ang aalis sa iyong makina at kung ano ang hindi; walang ipinapadala nang walang pahintulot na iyon, at ang pahintulot ay kada tagapaglaan. Pagkatapos ng matagumpay na EXPLAIN, binubuksan ng **VIEW** ang sagot bilang isang usapan — maaari kang magpatuloy sa pagtatanong tungkol sa parehong pagkabigo.

**Tanungin ang KVASIR tungkol sa iyong kodigo.** Naaabot ng parehong katulong ang editor: pumili ng kodigo at piliin ang **Tanungin ang KVASIR tungkol sa pinili…**, o **I-edit gamit ang KVASIR…** upang sabihin kung ano ang babaguhin at makita ang bago at pagkatapos bago pa may maisagawa. Ang **⌥⌘G** ay pumupuno sa kinaroroonan ng cursor ng multong teksto na pumapasok lamang kapag pinindot mo ang Tab, at kayang isulat ng tanda ng sanga ng git ang iyong mensahe ng commit.

**Itutok ang isang ahente sa iyong IDE.** Ang Kasangkapan ▸ Agent Port (MCP)… ay nagbubukas ng dulong MCP na maaaring tanungin ng katulong mula sa labas: ito ay **basahin-lamang ayon sa pagkakagawa**, patay hangga’t hindi mo binubuksan, nakikinig lamang sa lokal na interface, at humihingi ng tokeng nilikha nang buksan ito.

Napapalawak ang rack: maaaring magdagdag ng kagamitan ang mga plugin ng iba (i-install ang NBM nila sa Kasangkapan ▸ Mga Plugin). Upang sumulat ng isa, tingnan ang [device-spi.md](device-spi.md).

<a id="5-the-editor"></a>
## 5. Ang editor

![Kodigong jQuery sa paleta ng NMOX Phosphor, ang balangkas sa Navigator](images/tl/editor.png)

Mahigit 70 wika ang nakukulayan nang wasto — ang makabagong salansan, ang klasiko (kasama ang CoffeeScript), at ang buong patong ng kompigurasyon, hanggang sa `.env`, `.editorconfig`, mga kompigurasyon ng nginx at Apache, mga Dockerfile, at mga lockfile.

- **Ang pagkumpleto** ay may malay sa konteksto, at may malay din sa *klasikong aklatan*: kung may dalang jQuery, MooTools, Prototype, Backbone/Underscore, o Knockout ang iyong proyekto (sa pamamagitan ng mga dependency ng npm *o* payak na tag na `<script>`), lumilitaw ang kanilang mga API sa pagkumpleto. Ang mga proyektong jQuery 1.x at 2.x ay binibigyan ng tapat na tanda ng katapusan ng buhay, hindi ng paulit-ulit na paalala.
- **Ang balangkas ng Navigator (⌘7)** ay nagpapakita ng istruktura ng file para sa 64 uri; pindutin upang tumalon.
- **Ang minimap** — isang anyo ng buong file sa tabi ng scrollbar ng bawat editor; pindutin o hilahin upang mag-scroll. Laging kasya ang buong dokumento sa guhit: umuurong ang mga hanay habang lumalaki ang file. Ang Tingnan ▸ Minimap ay binubuksan at sinasara ito nang sabay para sa lahat ng bukás na editor.
- **Ang dumidikit na scroll** — ang mga deklarasyong bumabalot sa itaas ng tanaw (ang klase, saka ang paraang pinasok mo) ay nananatiling nakapaskil sa ibabaw ng teksto, hanggang tatlong hanay ng mismong kodigo; pindutin ang isa upang tumalon doon. Nawawala ang guhit kapag walang bumabalot sa pinakaunang nakikitang hanay.
- **Pumunta sa simbolo (⌥⇧⌘O)** ay tumatalon sa anumang function, klase, tuntunin, o pamagat sa buong proyekto sa pagta-type ng pangalan nito — may tugma ayon sa unlapi, sa malalaking titik sa gitna ng salita, o sa panghalili. Nakatakda at tapat ang indeks: nilalaktawan ang `node_modules`, at sa napakalaking proyekto sinasabi ng dayalogo na na-indeks nito ang unang 2,000 file sa halip na magkunwaring nabasa ang lahat.
- **Mga Simbolo sa File na Ito** — inilalagay ng Pumunta ▸ Pumunta sa Simbolo sa File na Ito… ang `@` sa Mabilis na Paghahanap at inililista ang sariling mga function, klase at tuntunin ng file kasama ang mga linya nila; mag-type pagkatapos ng `@` para paliitin, Enter para tumalon. Ito ang balangkas na ipinapakita ng Navigator, hinahanapan.
- **I-format** (Pinagmulan ▸ I-format; ⇧⌥F, ang kombinasyon ng VS Code, sa macOS) — fino-format ang HTML, CSS, JSON at YAML gamit ang sariling mga formatter ng editor, at ang JavaScript, TypeScript, Vue, Svelte, Astro o GraphQL file gamit ang sariling Prettier ng proyekto kapag may kino-configure ang proyekto. Ang proyektong wala nito ay sinasabihan sa guhit ng kalagayan, kasama ang pangalan ng pintong nagfo-format gamit ang mga default ng Prettier (*I-format gamit ang Prettier* sa right-click menu); hindi kailanman pinapatungan ang tinitipa mo habang tumatakbo ang Prettier.
- **I-toggle ang Block Comment** (⇧⌥A; Shift+Alt+A, at Ctrl+Shift+A sa Linux) — ibinabalot ang pinili, o ang linya ng cursor, sa mga delimiter ng block comment ng wika at inaalis ang mga ito muli. Ang saklaw na may delimiter na ay tinatanggihan sa halip na sirain, at sinasabi ng wikang walang block comment na wala ito. Ang **Tingnan ▸ Word Wrap** (⌥Z / Alt+Z) ay nagbabalot ng mahahabang linya para sa bawat editor ng wika ng file, at natatandaan ito.
- **Ang mga snippet ng iyong team** — iniaalok sa pagkumpleto ang mga file na `.vscode/*.code-snippets` na dala ng isang repository: mag-type ng prefix, pindutin ang ⌃Space, at mababasa sa hanay ang *prefix — Pangalan (paglalarawan)* katabi ang snippet file. Kapag tinanggap mo ito, ipinapasok ang body kasama ang mga tab stop nito (lumilipat ang Tab sa pagitan nila), mga mirror, variable at transform. Iniaalok lamang ang snippet sa mga wikang pinangangalanan ng `scope` nito.
- **Ang bintana ng pagsusulit (⌥⌘2)** ay nagpapakita ng bawat pagsusulit sa proyekto *bago pa may tumakbo*, at pinapatakbo ang isa, isang file, o lahat.
- **LSP**: magbukas ng file na naka-install ang language server (typescript, gopls, rust-analyzer, pyright, …) at makakakuha ka ng mga diyagnostiko, hover, at pagpunta sa depinisyon. Nagiging mga hanay din sa **Mga aksyon** (⌘6) ang mga error at babala ng server, nakapangalan sa server (`[lsp:gopls]`), para sa bawat file na naiulat na ng server. May mga server na nag-uulat lamang tungkol sa mga file na bukas mo; ang gopls ay nag-uulat tungkol sa buong package. Walang server? Iniaalok ng IDE ang utos sa pag-install sa halip na tahimik na mabigo.

  ![Mga aksyon na naglilista ng dalawang error ng gopls, ang isa sa file na hindi kailanman binuksan, kasama ang bilang na ✕ 2 ⚠ 0 sa guhit ng kalagayan](images/lsp-action-items.png)

- **Sinusunod ang `.editorconfig`** — habang nagta-type ka at kapag nag-save ka. Ang `indent_style`, `indent_size` at `tab_width` ang nagpapasya kung ano ang isinusulat ng Tab, Enter at ng muling pag-indent, kaya tab ang nakukuha ng proyektong gumagamit ng tab at apat na espasyo ang sa proyektong apat na espasyo, kada file at kada seksyon ng glob; inilalapat ng bawat pag-save ang `trim_trailing_whitespace` at `insert_final_newline`. Umaabot sa mga bukás na editor ang pagbabago sa `.editorconfig` sa loob ng ilang segundo. Ang literal na tab na nasa file na ay iginuguhit pa rin sa lapad ng tab na nakatakda sa Mga Opsyon, at hindi inilalapat ang `charset` at `end_of_line`. Ang iyong mga kagamitan sa pag-format (GLOSS at iba pa) ang bahala sa iba.
- **Sinusunod din sa parehong paraan ang `.vscode/settings.json` ng isang repository**: ang `editor.tabSize`, `editor.insertSpaces` at `editor.indentSize` ang nagpapasya sa pag-indent, inilalapat sa pag-save ang `files.trimTrailingWhitespace` at `files.insertFinalNewline` (kapag `true`), at pinapalitan ng isang bloke ng wika gaya ng `"[typescript]": {…}` ang mga iyon para sa wika nito. Kapag may `.editorconfig` din ang proyekto, ang `.editorconfig` ang nananaig saanman parehong may sinasabi ang dalawa. Walang katapat dito ang `editor.detectIndentation` ng VS Code, na nagpapahintulot na manaig ang sariling pag-indent ng isang file. Ang una sa `editor.rulers` nito ang lugar kung saan iginuguhit ng editor ang linya ng kanang margin nito, binabalot ng `editor.wordWrap` na `"on"` o `"off"` ang mga file ng proyektong iyon o pinananatiling hindi nakabalot, itinatago ng `files.exclude` sa mga puno ng proyekto ang pinangangalanan nito (nabubuksan pa rin ayon sa pangalan at naiko-commit pa rin ang nakatagong file), at nilalaktawan ng **Hanapin sa mga proyekto** ang pinangangalanan ng `files.exclude` at `search.exclude`.
- **Dumarating ang sarili mong mga setting ng VS Code** nang isang beses, kapag hiniling mo: binabasa ng **Kasangkapan ▸ I-import ang mga Setting ng VS Code…** ang personal mong `settings.json` ng VS Code (VS Code, Insiders o VSCodium) at inililista ang bawat setting na nakikilala nito kasama ang nagiging katumbas nito rito — indentation, word wrap, mga ruler, pagpapakita ng whitespace, pag-trim kapag nag-save, I-format kapag nag-save, ang minimap, ang Sticky scroll at ang awtomatikong pag-save. May tsek sa simula ang mga setting na eksaktong pareho ang kahulugan dito, sinasabi ng mga malapit kung paano sila naiiba, at ang mga may tsek lamang ang isinusulat ng Ilapat; ang anumang iba pa sa file ay binibilang, hindi kailanman ipinapakita o kinokopya.
- **Ang mga extension na inirerekomenda ng isang repository** — hindi naiinstall dito ang mga extension ng VS Code, kaya sinasagot ng **Kasangkapan ▸ Mga Inirerekomendang Extension ng VS Code…** ang tanong na ibinabangon ng isang `.vscode/extensions.json`: para sa bawat inirerekomendang extension, ano ang gumagawa ng trabahong iyon sa NMOX Studio (isang kasamang feature, isang bintana, isang device ng rack, isang language server at kung naka-install ito) o na walang gumagawa nito. Ang extension na hindi nito kilala ay sinasabing hindi kilala, hindi kailanman hinuhulaan.

### Buksan ang daglat (⌥⌘E)

Mag-type ng daglat ng Emmet at pindutin ang **⌥⌘E**: nagiging buong talaan ang `ul>li*3`. Gumagana ito sa HTML, sa mga template ng Angular, at — sa anyong CSS nito — sa loob ng mga bloke ng `<style>` at mga katangiang `style`, kung saan nakakulong ang hiwa sa rehiyon upang hindi nito kailanman malulon ang markup sa paligid. Ang daglat na hindi kilala ng produkto ay tinatanggihan at iniiwan nang buo ang iyong teksto.

### Mga token ng disenyo (mga sariling katangian)

Ang pag-type ng `var(` ay nag-aalok ng mga tokeng idineklara sa tunay na mga stylesheet ng iyong proyekto, bawat isa may sariling patse ng kulay at kung saan idineklara. Ang **⌘-pindot** sa isang paggamit ng `var(--token)` ay tumatalon sa deklarasyon nito. Ipininta ang mga kulay bilang ang kulay na sila nga — hex, `rgb()`, `hsl()`, mga pangalan, at pati `oklch()`, `lab()` at `color-mix()` — at ang **⌘-pindot** sa isang literal ng kulay ay nagbubukas ng pampili na papalit dito sa mismong anyong isinulat mo.

### Kilala ng katangiang class ang iyong mga stylesheet

Ang pag-type sa loob ng `class="…"` ay nag-aalok ng mga klaseng tunay na tinutukoy ng iyong proyekto, sabay sabi kung saang stylesheet nanggaling; ang **⌘-pindot** sa isang klase ay tumatalon sa tuntunin nito, at ang **⌘-pindot** sa isang pampiling `.klase` ay tumatalon sa unang paggamit nito sa markup. Ang **Palitan ang pangalan ng klase…** ay nagpapalit sa buong proyekto — buong token lamang, may bilang kada file — at tumatangging malakas kung nagagamit na ang bagong pangalan o may hindi pa naise-save na pagbabago.

### Patakbuhin ang script, mula sa cursor

Sa bahaging `scripts` ng isang `package.json`, pinapatakbo ng **Patakbuhin ang script** ang hanay na kinalalagyan ng cursor — sa parehong pagtatanong ng tiwala sa workspace at sa parehong ■ gaya ng anumang ibang pagtakbo.

### Mga susi ng kapaligiran, first-class

Ang pag-type ng `process.env.` o `import.meta.env.` ay nag-aalok ng mga susing talagang tinutukoy ng iyong pamilya ng mga file na `.env`, at ang **⌘-pindot** ay tumatalon sa hanay na nagdedeklara ng susi. Pinuputol ang mga halagang ipinapakita: naroon ang paalala, wala ang lihim.

### Mga pagsasalin sa iyong proyekto

Ang mga katalogo ng pagsasalin ng isang web project ay datos na binabasa ng editor, gaya ng iyong mga stylesheet at ng iyong `.env`. **Kasangkapan ▸ Suriin ang mga Salin…** ang humahanap ng mga katalogo (i18next, vue-i18n, svelte-i18n, XLIFF ng Angular, Lingui, Paraglide, react-intl, o ang sa I18n Kit), pumipili ng pinagmulang lengguwahe, at nag-uulat ng tatlong bagay bilang kulot na guhit at hanay sa Mga Gawain: **nawawala** (ang mga anyong pangmarami at pangkonteksto ay inihahambing sa batayang susi), **kapareho ng pinagmulan** (kinopya, hindi isinalin), at **hindi tugmang placeholder** — ito ang mali, dahil sirang pagsasalin ang may ibang hanay ng `{{name}}` o `%s`. Ang ikaapat, **hindi ginagamit**, lumilitaw lamang sa buong senso.

### Mga link sa iyong dokumentasyon

Binabasa sa GitHub ang isang README, at ang link doon na walang patutunguhan ay natutuklasan ng susunod na mambabasa, hindi mo. Binabasa ng **Kasangkapan ▸ Suriin ang mga Link ng Markdown…** ang bawat Markdown file sa tinutukang proyekto at sinusuri ang bawat relative na link at larawan ayon sa paraan ng pag-render ng GitHub: dapat umiral ang file o folder na pinangalanan nito, at dapat maging heading ng file na iyon ang isang `#heading` ayon sa anchor rule ng GitHub (maliliit na titik, walang bantas, gitling sa halip na espasyo, at may numerong `-1`, `-2` ang umuulit na heading). Mali ang link na walang patutunguhan; babala ang nawawalang heading, at ang link na lumalabas sa proyekto. Dumarating ang mga ito bilang kulot na guhit sa link at bilang hanay sa Mga Gawain, at binubuod ng status line ang takbo (`Mga link ng Markdown: 12 file, 148 link, 1 ang walang patutunguhan`).

Hindi sinusuri ang mga link na may scheme (`https:`, `mailto:`): walang lumalabas sa iyong makina. Hindi rin ang anumang nasa loob ng code fence o inline code, dahil halimbawa lamang ang link sa isang halimbawa, ni ang fragment ng link papunta sa isang source file (`app.js#L10` ang line anchor ng GitHub). Ang link na nagsisimula sa `/` ay binabasa mula sa ugat ng proyekto, gaya ng pagbasa rito ng GitHub.

### Mga template ng Angular, first-class

Bumubukas ang mga file na `.component.html` na may sariling pangkukulay ng template, may mga blokeng `@if`/`@for` at mga direktibang pang-istruktura sa pagkumpleto. I-install ang Angular Language Service at talagang dumarating ang pagsusuri ng uri sa template: mali ang pangalan ng isang katangian at ang mismong compiler ng Angular ang magmumungkahi ng tama. Ang **⌘B** sa loob ng isang template ay tumatalon sa deklarasyon, at ang menu ng konteksto ay lumilipat sa pagitan ng komponente, ng template nito, ng mga estilo nito, at ng pagsusulit nito.

### Mga komponente ng Vue at Svelte, first-class

Bumubukas ang mga file na `.vue` at `.svelte` na may sariling pangkukulay, sariling pagkumpleto (kasama ang tuldok na mga rune ng Svelte 5), at Emmet sa loob ng mga blokeng template nila. Talagang dumarating sa editor ang mga diyagnostiko ng Vue, sa pamamagitan ng sariling language server ng Vue.

### Pag-debug gamit ang tunay na breakpoint

Pindutin ang kaliwang gilid para maglagay ng breakpoint, saka pindutin ang F5. Kapag walang dine-debug, sinisimulan ng F5 ang pag-debug: iniaalok nito ang mga configuration ng `.vscode/launch.json` ng proyekto kapag mayroon, at kung wala, dine-debug nito ang sariling pasukan ng proyekto (**Debug ▸ Debug Pangunahing Proyekto**). Habang nakahinto ang isang programa, ipinagpapatuloy ito ng F5 ding iyon. Kapag walang configuration at wala ring pasukan ang proyekto, sinasabi iyon ng guhit ng kalagayan at itinuturo ang “I-debug ang file”. Para i-debug ang file lamang na nasa editor, pindutin ang ⇧⌘F5, piliin ang **Debug ▸ I-debug ang file**, o i-right-click → **I-debug ang file (breakpoints)**, at hihinto roon ang programa — kasama ang salansan, ang mga variable, at ang pagtaya ng mga ekspresyon. Gumagana ang JavaScript at TypeScript mula sa pabrika dahil sa kasamang adapter; gumagamit ang Python ng debugpy at ang Go ng delve, na ikaw ang mag-i-install. Ganoon din ang ginagawa ng **I-debug sa Chrome** para sa isang pahina: humihinto sa loob ng IDE ang mga breakpoint sa iyong pinagmulan habang tumatakbo ang browser sa isang pansamantalang profile. May isa pang pinto ang repository na may `.vscode/launch.json`: itipa ang pangalan ng isang configuration sa Mabilis na Paghahanap at sinisimulan ng Enter ang `program` na Node o Python ng configuration na iyon sa `cwd` nito, kasama ang `args` nito, ang `env` at `envFile` nito at ang runtime na pinangangalanan nito (`runtimeExecutable` at `runtimeArgs`, kaya nagsisimula ayon sa pagkakasulat ang isang configuration na `npm run dev` o `tsx`), nag-a-attach sa isang process na `node --inspect` sa makinang ito, o binubuksan ang `url` ng isang configuration na Chrome kasama ang `webRoot` nito. Ang `"program": "${file}"` ay ang file na ipinapakita ng editor, at nauunang tumakbo ang `preLaunchTask` na nagpapangalan ng isang task ng `.vscode/tasks.json`: nagsisimula ang debugger kapag nagtagumpay na ang task. Ang configuration na nagtatakda ng anumang hindi maipapasa ng debugger ay tinatanggihan ayon sa pangalan sa guhit ng kalagayan sa halip na simulan nang wala iyon. Dumadaan muna ang lahat sa pagtatanong ng tiwala sa workspace.

### Pag-debug sa browser

Ganoon din ang pag-debug ng JavaScript sa browser: i-right-click ang `.html`, `.js`, o `.ts` → **I-debug sa Chrome (breakpoints)**. Ang mga breakpoint sa editor ay humihinto sa kodigong tumatakbo *sa browser*, may kaparehong stack at mga variable. Sinusundan ng browser ang pinakabuhay na pinagmulan: kung may kagamitang nag-aanunsyo na ng URL ng proyekto, iyon ang pahinang bubukas; kung wala, mula sa disk bubukas ang `.html`. Ang nag-iisang script na walang server ay walang pahina — sinasabi iyon ng linya ng katayuan kaysa manghula. Nagsisimula ang Chrome sa itatapong profile; buo ang sarili mong profile. Nade-debug din ang **Web Workers**: bawat `new Worker(…)` ay sariling sesyon.

### Pagpapakita at pagbabahagi

Ang **Tingnan ▸ Mode ng presentasyon** ay sabay-sabay na nagpapalaki sa bawat bukás na editor, sa pahina sa nakapaloob na browser, sa bintana ng Output, at sa Terminal — at ibinabalik ang lahat nang eksakto pagkalabas mo. Ang **Tingnan ▸ Ipakita ang mga keystroke** ay ipinapakitang malaki ang kombinasyong katatapos mong pindutin, ngunit hindi kailanman ang tinitipa mo. Ang **Baguhin ▸ Kopyahin bilang Markdown** ay kinokopya ang pinili bilang nakabakod na bloke na may tamang tatak ng wika, at ang bersyong **may link** ay idinadagdag ang link ng GitHub sa mismong mga hanay na iyon. Ang **Baguhin ▸ Buksan sa GitHub** at **Baguhin ▸ Kopyahin ang GitHub link** (pati sa right-click, sa editor at sa puno ng Studio ng Proyekto) ay nagbibigay ng parehong link nang walang bloke: ang linya ng cursor o ang mga linya ng pinili, isang file, o isang folder (ang `tree` page nito; ang root folder ng proyekto ay ang front page ng repository). Sa sarili mong browser pumupunta ang Buksan, kung saan naka-sign in ka na, kaya gumagana ang blame at ang mga review comment. Tinatanggihan sa status line ang file na nasa labas ng git repository, ang repository na walang `origin`, o ang origin na hindi GitHub, at walang nakokopya — gayundin ang editor na may hindi pa naka-save na pagbabago, dahil magpapakita ang link ng mga linyang iba sa nakikita mo. Binubuksan ng **Pangkat ▸ Bagong Pull Request sa GitHub** (nasa menu rin ng tandang git) sa iyong browser ang mismong New Pull Request page ng GitHub para sa sangang naka-checkout sa iyo: ang hakbang pagkatapos ng push, nang hindi hinahanap nang mano-mano ang repository at ang sanga. Tinatanggihan ang detached HEAD, dahil wala itong sangang maipapanukala. Ang **Kasangkapan ▸ I-save ang Screenshot…** ay ipininta ang buong bintana sa doble ang laki, may mga bersyon para sa tab ng editor lamang, para sa clipboard, at para kopyahin ang puno ng proyekto bilang Markdown.

<a id="6-the-studios"></a>
## 6. Ang mga studio

### Pag-abot gamit ang teklado at ang screen reader

Bawat kontrol sa rack ay may pangalang naaabot, at sinusuri iyon sa bawat pagbuo. Ang mga knob ay mga slider na sumusunod sa mga arrow, sa Home at sa End; ang mga pindutan ay sumusunod sa Espasyo at Enter, pati na ang mga nakadimm na nagsasabi kung bakit sila tumatanggi; ang mga LED at pantalan ay ipinapahayag ang kanilang kalagayan. Ibinabaling ng Tab ang rack — maliban kung nasa isang kontrol ang pokus, kung saan ito ay nagbibigay-daan sa karaniwang paglipat.

### Git, sa status bar

Ipinapakita ng tandang **⎇ sanga** kung nasaang sanga ka at kung ilang file ang nabago; binabasa ito mula sa disk, kaya wala itong gastos na proseso. Ang isang pindot ay nagbubukas ng buong kasaysayan, at ang menu ay may **Pagkakaiba ng proyekto**, **Anotasyon**, ang mga pull request sa iyong sariling `gh`, at **Isulat ang mensahe ng commit gamit ang KVASIR**.

Pagkatapos nito, ang `↑2 ↓1` ay ang mga commit na mayroon ang iyong sanga na wala sa upstream nito (ipu-push) at ang kabaligtaran (ipu-pull), ipinapakita lamang kapag hindi zero at para lamang sa sangang may upstream. Nagsisimula ang menu nito sa **Lumipat ng Branch…**, **I-commit…**, **I-pull…** at **I-push…**, ang sariling mga dialog ng git module.

Sa tabi ng tanda, may mas tahimik na tala na sumasagot sa tanong na pinakamadalas mong itanong: sino ang sumulat ng linyang kinaroroonan ng cursor? Sinusundan ng `Ada Lovelace, 3 araw na ang nakalipas · Fix the parser` ang cursor, sa sarili mong wika, at pinangangalanan ng tooltip nito ang commit at ang petsa. Nag-aalok ang isang pindot ng **Ipakita ang mga Annotation** (ang sa buong file, ang parehong **Anotasyon** na inaalok ng tanda), **Buksan ang Commit sa GitHub** (ang sariling pahina ng commit, kapag GitHub remote ang origin) o **Kopyahin ang Commit ID**; sa linyang hindi pa naka-commit, diretso sa mga anotasyon ang pindot. Isang beses itong nagtatanong sa git sa bawat naka-save na bersyon ng file, hindi kailanman sa pagsisimula at hindi kailanman para sa file na nasa labas ng repository, at wala itong sinasabi para sa file na hindi sinusubaybayan ng git. **Hindi pa naka-commit** ang mababasa sa linyang binago mo pero hindi pa naka-commit. Habang may hindi pa naka-save na pagbabago ang file, **May-akda ng linya: may mga pagbabagong hindi pa naka-save** ang mababasa sa halip na pangalan, dahil binabasa ng git ang file gaya ng pagka-save nito, at hindi kailangang ang linya 40 sa screen ang linya 40 sa disk; i-save at babalik ang pangalan. Pinapatay at binubuksan ng **Tingnan ▸ May-akda ng linya** ang tala.

### Pisara ng Gawain (⌥⌘1)

Isang kanban kada proyekto na naka-imbak sa `.nmoxtasks.json` — katabi ng iyong kodigo at kasama nitong binibersyon. Hilahin ang mga kard o igalaw ang mga ito sa teklado: ang **⌘↑/⌘↓** ang nag-aayos muli, at ang inilipat na kard ay hawak pa rin ang pokus. Ang mga hangganan ng kasalukuyang gawain ay payo, hindi harang: nagpupula ang ulunan at walang pumipigil sa iyo. Ang pindutang **Pangkalahatang tanaw** ay pinapalitan ang mga hanay ng isang dashboard — kasalukuyang ginagawa, tapos ngayon at ngayong linggo, daloy kada araw, mga kard na tumatanda — at ang orasan (**Mag-time in**) ay sinusukat ang tunay na oras kada kard, na may iisang orasang umaandar sa buong pisara. Ang **Standup** ay ginagawang isang ulat na handang idikit ang lahat ng iyon.

### Studio ng Block (⌥⌘5)

Bumuo ng tunay na Web Components mula sa mga piyesang may uri na nagkakabit-kabit, sa paraang Scratch: tinatanggihan ang mga bawal na pagpapasok, isinisilang ang kodigo bilang isang custom element na nakatayo mag-isa, at ang pagpindot sa isang piyesa ay nagpapaliwanag sa mga hanay nito. Isang preview server sa memorya ang nagpapakita ng komponente nang totoo, kasama ng ibang mga wastong komponente sa iyong aklatan. Eksakto ang balikan: ang muling paglikha ng kabababasa lamang ay nagbibigay ng parehong file, byte kada byte.

### Studio ng API (⌥⌘8)

Mga koleksyon, kahilingan, kapaligirang may `{{variable}}`, at pagsusulit, na naka-imbak sa `.nmoxapi.json` — ang kredensyal na Bearer o Basic ng isang kahilingan ay itinatago sa keychain, hindi sa file na iyon; ang halaga ng isang variable ay nasa file, maliban kung i-check mo ang “Sikreto” sa “Mga Variable…”: sa gayon ay nasa keychain din ito, pangalan lang ang nasa file, at iniiwan ng kinopyang curl o `fetch` ang `{{name}}` kung paano ito nakasulat. Bawat tugon ay binibigyan ng marka ng seguridad mula sa sarili nitong mga header. Mag-import mula sa curl, `.http`, OpenAPI, Postman, Insomnia at HAR; mag-export sa `.http`, at kopyahin bilang curl o bilang `fetch`, na nakalagay na ang mga variable.

Ipinapadala ng **Patakbuhin ang Koleksyon** ang lahat ng kahilingan ng isang koleksyon nang sunod-sunod at ipinapakita ang kinalabasan ng bawat isa. Sa tab na “Body”, nagpapadala ang “Form” ng mga teksto at file (`multipart/form-data`), at nagpapadala ang “File” ng iisang file bilang buong body; bago unang mapunta ang isang file sa isang server, pinapangalanan ng isang tanong ang dalawa. Sa tab na “Itago”, kumukuha ang isang kahilingan ng halaga mula sa sagot nito, gaya ng token ng pag-login, at ginagamit iyon ng mga kasunod bilang `{{name}}`; kasama ring ipinapadala ang mga cookie gaya sa browser. Nasa memory lang ang lahat ng ito, nakalista sa tab na “Session”, at hindi napupunta sa ibang server ang itinagong halaga nang walang tanong.

Ang **Gumamit ng OAuth 2 Sign-In** sa tab na “Auth” ay nagpapadala ng token na itinatago ng sign-in ng koleksyon, o nagdaragdag ng sign-in na iyon para punan mo sa tab na “Body”. Kapag isang tao ang nagsa-sign in, pinapangalanan muna ng isang tanong ang pahina ng sign-in at ang address na tatanggap ng code, at saka bubukas ang browser. Ang client secret ay sikretong variable sa keychain mo, at nasa memorya lang ang token. Kapag nag-expire ito, ipadala ulit ang sign-in.

### Studio ng Database (⌥⌘7)

SQLite, PostgreSQL, MySQL, MariaDB, MongoDB at CouchDB, kasama na ang mga driver at ang mga password sa keychain. Kilala ng console ang makina, may sariling grid ng resulta ang bawat pahayag, at ang mga hanay ay ine-edit sa mismong grid kapag may pangunahing susi — may silip sa mismong mga UPDATE bago ilapat, at may tapat na dahilan kapag basahin-lamang ang isang bagay. Mag-export sa CSV o JSON, na pinawalang-bisa ang mga pormula.

### Studio ng Kontrata (⌥⌘6)

Ang puno ng mga artefact ng Foundry at Hardhat, isang **Makipag-ugnayan** na ginagabayan ng ABI na may nabasang mga balik at pagbawi, isang paneling **Bantayan** na sumusunod sa mga bloke at pangyayari, at ang **Pangangasiwa** na may talaan ng gas, mga hatol sa laking EIP-170, at ang aklat ng mga address. **Kailanma’y walang pribadong susi**: ang mga padala ay dumadaan sa mga hindi nakakandadong account ng isang lokal na network, at ang mga lihim na URL ay nakatira sa keychain.

### Taga-disenyo ng Infrastructure (⌥⌘9)

Isang lienzo para sa DigitalOcean, Hetzner at Cloudflare: itugma sa kung ano ang tunay na umiiral, i-refresh upang makita ang pagkakaiba, at gibain ang isang salansan habang nakalantad ang halaga nito. Ang mga bawal na kabit ay tumatanggi nang malakas at sinasabi kung bakit, at habang tumatakbo ang isang gawain sa ulap, nakakandado ang lienzo na may guhit na nagsasabi nito.

### Hub ng Ops (⌥⌘U)

![Ang Hub ng Ops — ang makinang ito, isang tunay na host at dalawang kunwaring server na nakapamaypay, isang deploy na nabasa pabalik bilang node ng serbisyo, at ang inspector na may mga datos, panukat, ugnayan at tracker ng deploy](images/ops-hub.png)

Ang Taga-disenyo ng Infrastructure ang gusto mong umiral; ang Hub ng Ops (**Bintana ▸ Hub ng Ops**) ang buhay na larawan ng umiiral: ang mga server na naaabot mo, at ang makinang ito sa kaliwa. Humihingi ang **Bagong Server…** ng isa sa DigitalOcean o Hetzner gamit ang token ng Taga-disenyo ng Infrastructure, ipinapakita ang presyo bago ka magkumpirma, at isinasalaysay ng mga event ang bawat naobserbahang hakbang. Nagbubukas ang **mosh** at **ssh** ng session sa terminal ng IDE. Bini-build ng **I-deploy…** sa host ang Dockerfile ng tinutukang proyekto at pinatatakbo ito; ipinapakita muna ang eksaktong mga command, at **Kanselahin** ang default. Sinusuri ang bawat naaabot na host tuwing 15 segundo (load, memory, disk, mga container), at buo ang guhit ng ugnay kung naobserbahan, putol-putol kung hinango, tuldok-tuldok kung idineklara. Para sa server na mayroon ka na ang **Magdagdag ng Host…**; kunwaring provider ang **Simulation**, may marka at walang singil.

Nagzu-zoom ang wheel, nagpa-pan ang pag-drag, at ibinabalik ng **Ikasya** ang lahat sa view. May **Mga log**, **Shell** at **I-roll back…** ang serbisyo; pinatatakbo ng huli ang dating image: walang ia-upload o ibi-build, at **Hindi** ang sagot ng Enter. May sariling `known_hosts` ang Hub sa `~/.nmox/ops/` at hindi kailanman sumusulat sa iyo.

### IRC (⌥⌘3)

Isang buong kliyente sa loob ng IDE: TLS na may tunay na pagsusuri ng pangalan, SASL, mga pagpapalawig ng IRCv3, pagkumpleto sa Tab, mga pagtatampok, mga URL na bumubukas sa nakapaloob na browser, pagtatala sa disk, sarili mong mga panala, at isang talaan ng mga channel na sinasala mo habang nagta-type.

### Ang kasamang websayt

Ang **Tulong ▸ Website ng NMOX Studio (lokal)** ay naghahain ng websayt ng produkto mula sa sarili nitong rack, sa lokal na interface. Nagsasalita ito ng parehong labinlima na wika na sinasalita ng IDE; nasa paanan ng pahina ang pampili.

### Browser (⌥⌘4)

Isang tunay na browser sa loob ng IDE, na may sariling mga kasangkapan ng developer — console, DOM, network, imbakan, at mga panel para sa Vue, Svelte at Angular — dahil walang dalang inspektor ang makina, at atin itong isa. May malay ito sa iyong pinagmulan: pumili ng elemento, buksan ang hanay na lumikha nito, baguhin ang estilo nito sa mismong kinaroroonan, at ang deklarasyon ay dadapo sa pinagmulang stylesheet. Ang pag-save ng file ay muling nagkakarga ng pahina, at may tunay na sukat ng kagamitan upang subukin ang iyong nakikiayong ayos.

Ang mga pahina sa masalimuot na sulat ay ipinipinta nang may tamang hugis: pinagdudugtong ng Arabic, Persian, Urdu (kasama ang Nastaliq), Kurdish, Pashto, Sindhi, Uyghur, Syriac, Thaana at N’Ko ang kanilang mga titik at binabasa sa sarili nilang pagkakasunod, at ang mga numero sa sarili din nilang pagkakasunod; inilalagay ng Hindi at ng iba pang sulat na Indic (Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam, Sinhala), ng Thai, Tibetan, Myanmar at Khmer sa tamang lugar ang kanilang mga tanda ng patinig at mga pinagsamang titik; at ang mga tuldik na isinulat bilang hiwalay na karakter (gaya ng pagsulat ng macOS sa mga pangalan ng file) ay nakapatong sa kanilang titik. Hindi ito ginagawa ng WebKit ng JavaFX nang mag-isa. Sa macOS at Windows, binubuksan ng Browser ang sariling makina ng WebKit para sa masalimuot na teksto, kaya eksaktong nasusukat ang mga field ng form, ang makapal at nakahilig na parirala, ang mga naka-justify na talata at ang mga pinili. Sa Linux, kung saan wala ang switch na iyon, ang Browser mismo ang humuhugis sa teksto at iniaangkop ang tantiya nito ng lapad sa mga font na ini-install ng iyong distribusyon, kaya ang pariralang puno ng pinagsamang titik o nakasulat sa Nastaliq ay maaaring lumihis nang ilang pixel. Hindi hinuhugis ang Lao: pati ang sariling teksto ng JavaFX ay naglilihis ng mga patinig nito. Tama ang pagpapakita ng Hebrew, Armenian, Georgian at Ethiopic nang mag-isa, kasama ang niqqud.

<a id="7-docker"></a>
## 7. Docker

Ang tab na Docker ay isang panel ng kontrol: kalagayan ng makina, mga lalagyan, imahen, volume, at network, kasama ang pagsisimula, paghinto, mga tala, at paglilinis. Ang kagamitang HARBOR sa rak ay nagpapakita ng gayon din sa isang sulyap. At gaya ng nasabi na: patakbuhin ang isang lalagyan ng Postgres, MySQL, o Mongo, at mag-aalok sa inyo ang Studio ng Database ng handa nang koneksyon.

Ang tab na **Dockerize** ay gumagawa ng `Dockerfile` na pang-produksiyon, ng `.dockerignore`, at ng talaksang pangkomposisyon na akma sa hanay ng kasangkapan ng inyong proyekto — Node, PHP-FPM kasama ang nginx, at iba pa.

<a id="8-wizards-and-kits"></a>
## 8. Mga pantulong at kit

Nasa *Bagong Talaksan…* silang lahat at nasa menu ng proyekto, at pawang **idempotente at hindi kailanman pumapatong**: ang muling pagpapatakbo ay nagsasariwa lamang sa kung ano ang kanila, at hindi ginagalaw ang inyong mga binago; ang hindi maaaring isulat muli ay dumadapo sa tabi bilang talaksang `.suggested`.

### Kit ng mga pamantayan

`robots.txt`, `sitemap.xml`, ang manipesto ng web, ang `security.txt` ayon sa RFC 9116, at `humans.txt`, na ginawa mula sa inyong mga sagot.

### Kit ng PWA

Isang buong hanay ng mga ikon na pinanday mula sa iisang larawan, kasama ang mga uring may maskara; isang service worker na mababasa — balat ng aplikasyon o unahin ang network, kayo ang pipili —, isang pahina para sa walang network, at ang pagkakabit sa `index.html` na nagtatali sa lahat.

### Kit ng aksesibilidad

Aksesibilidad bilang pinagsisimulan, hindi bilang pagsusuri pagkatapos ng lahat: `a11y.css` (nakikitang singsing ng pokus, kasangkapan para sa tekstong binabasa lamang ng mga tagabasa ng tabing, mga estilo ng tumatalong kawing, at bloke para sa mga nais ng mas kaunting galaw), `A11Y-NOTES.md` na may lakad sa pamamagitan ng teklado at ang mga tanong na hindi masasagot ng anumang awtomasyon, at ang idempotenteng pagkakabit sa `index.html` — ang wika, ang tumatalong kawing, ang tabing ng estilo. Ang viewport na pumipigil sa paglaki ay binabalaan, hindi kailanman isinusulat muli; ang hindi kayang ayusin ng kit ay sinasabi, hindi hinihipo.

### Kit ng internasyonalisasyon

Maisasalin mula sa unang araw, kapatid ng kit ng aksesibilidad: `locales/en.json` at `locales/es.json` (isang katalogo bawat wika, magkatulad na susi), isang `i18n.js` na walang kailangang iba na naglalapat ng katalogo sa markang `data-i18n` (ang teksto ng isang elemento at, sa pamamagitan ng `data-i18n-alt`, `data-i18n-aria-label`, `data-i18n-title` at `data-i18n-placeholder`, ang mga salitang binabasa para sa isang larawan o kontrol), nagpapanatiling totoo ang `<html lang>`, at nagpapakita ng nawawalang susi bilang sarili nito, hindi bilang tahimik na puwang; kasama ang `I18N-NOTES.md` — walang pinagdugtong-dugtong na piraso, `Intl` para sa petsa at bilang, ang lakad mula kanan pakaliwa, at ang seudolokalisasyon.

### Kit ng kontrata (Web3)

Pumili ng kadena — Solidity kasama ang Foundry, Soroban, Solana, CosmWasm, ink!, Cairo, Move, Bitcoin kasama ang Miniscript, Clarity sa Stacks, Cardano kasama ang Aiken, o TON kasama ang Tact — at ng pangalan ng kontrata, at itatayo ng kit ang pasimulang napatunayan nang buhay: manipesto, kontrata, katutubong pagsubok, at isang CONTRACT-NOTES.md na pumapangalan sa mga kagamitan ng rak at sa mga hakbang na minsanan. Hindi kailanman nahahawakan ng IDE ang mga susi.

### Klasikong kit

Idagdag sa anumang kodigo ang jQuery, MooTools, Prototype, Backbone kasama ang Underscore, o Knockout, maging nasa mismong imbakan (nakapakong bersiyon, nakatalang sha256) o bilang kailangan ng npm; kasama ang mga balangkas ng webpack, grunt, gulp, o bower.

<a id="9-quick-search-status-line-and-staying-oriented"></a>
## 9. Mabilisang paghahanap, guhit ng kalagayan, at hindi pagkaligaw

### Ang tanda na ⇄ naghahain

Lumilitaw sa guhit ng kalagayan ang tandang **⇄ naghahain** tuwing may mga tagapaglingkod na gising: ang pagtakbo ng IDE mismo, ang mga kagamitang naglilingkod, at anumang utos na nagpalimbag ng lokal na adres. Pindutin at pumili ng isa: bubukas ito sa nakapaloob na pantingin, o sa pantingin ng sistema kapag hindi ito kaya ng tab na iyon.

### ⌘I, ang pangkalahatang tagahanap

Isang kahon lamang ang umaabot sa inyong mga proyekto (ang kamakailan at ang kilala), sa bawat kagamitan ng rak — tuwid sa mga kontrol nito —, sa mga **tagapaglingkod na gising** (Enter ang magbubukas nito sa pantingin), sa mga kahilingan ng Studio ng API, sa mga koneksyon at talahanayan ng Studio ng Database, sa mga kontrata, sa mga buko ng imprastruktura, at sa mga kard ng Pisara ng Gawain, at pinapangalanan ng hanap ang hanay na kinalalagyan ng kard. Umaabot din ito sa **mga pangalan ng utos ng VS Code** (*Format Document*, *Toggle Terminal*, *Git: Commit*, *Open Settings* — bawat isa ay nakalista sa ilalim ng *Mga utos ng VS Code* katabi ng aksyong gumagawa ng parehong bagay dito, kaya ang pangalan nito rito ang itatipa ninyo sa susunod). At umaabot ito sa mga **npm script** ng tinutukang proyekto: itipa ang `dev` o `test` at mababasa sa hanap ang *Patakbuhin ang script: dev — vite*; pinapatakbo ito ng Enter gamit ang sariling package manager ng proyekto (npm, yarn o pnpm), eksaktong gaya ng double-click sa Explorer ng NPM — nagtatanong muna ang Tiwala sa Workspace sa proyektong hindi pa ninyo pinagkakatiwalaan, sumasama ang pagtakbo sa ■ ng toolbar, at pinapailaw ng dev server na nagpalimbag ng adres ang tandang ⇄. Sa isang monorepo, ang mga script ay ang mga ipinapakita ng Explorer ng NPM. Ganoon din inililista ang mga task ng isang repository na may `.vscode/tasks.json` — *Patakbuhin ang task: build — make all* — at pinapatakbo ng Enter ang task sa likod ng parehong tanong ng tiwala, sa bintana ng Output at sa ilalim ng ■ ng toolbar; tumatakbo ang shell task sa shell na gagamitin ng VS Code (ang inyong `$SHELL`, isang login shell sa macOS; PowerShell sa Windows) o sa shell na pinangangalanan ng `options.shell` nito; nauunang tumakbo ang mga task na nasa `dependsOn` nito, ang `${file}` ay ang file na nasa editor, at itinatanong ang tanong ng `${input:…}` bago magsimula ang anuman; ang task na nangangailangan ng halagang VS Code lamang ang makapagbibigay ay sinasabi iyon sa guhit ng kalagayan sa halip na tumakbo. Ginagawa ng `problemMatcher` ng isang task ang output nito na mga problema sa Mga aksyon at mga squiggle sa editor, at nagsisimula ang task o debug configuration na nakadepende sa isang background watcher (`tsc -w`) sa sandaling sabihin ng matcher ng watcher na natapos na ang isang cycle. Kino-quote para sa shell na iyon ang pangalan ng file, ang pinili o ang sagot na nasa command line ng isang shell task. Inililista ng `.vscode/launch.json` ng repository ang mga configuration nito sa tabi nila — *I-debug: Launch Program — ${workspaceFolder}/server.js* — at sinisimulan ng Enter ang breakpoint debugger sa configuration na iyon pagkatapos ng parehong tanong ng tiwala. Nasa mga menu rin ang dalawang listahan: **Patakbuhin ▸ Patakbuhin ang Task…** at **Debug ▸ Simulan ang Pag-debug…**.

**Ang Hanapin sa mga proyekto (⇧⌘F) ay naghahanap sa inyong code, hindi sa binabalewala ng repositoryo.** Sa isang git na repositoryo, nilalaktawan nito ang anumang binabalewala ng sariling mga file na `.gitignore` ng repositoryo (ang nasa ugat at anumang nakapaloob sa mga subfolder) at ng `.git/info/exclude`, pati ang `.git` mismo — kaya ang paghahanap ng pangalan ng isang function ay nakakatagpo ng `src/`, hindi ng mga kopya sa `node_modules` at `dist/` na nakalista sa `.gitignore` ng mga template. Hindi ito lumalampas kailanman sa binabalewala ng git: hinahanapan ang folder na sinusubaybayan ng inyong repositoryo, anuman ang pangalan nito. Sa labas ng repositoryo, nilalaktawan din nito ang mga folder ng build at ng package na nilalaktawan ng bawat paglalakad sa produkto (`node_modules`, `dist`, `build`, `out`, `target`, `coverage`, `.next`, `.nuxt`, `.svelte-kit`, `.angular`, `.venv`, `__pycache__`). Nananatili ang mga folder sa puno ng proyekto; ang paghahanap lamang ang lumalampas sa kanila. Para hanapan pa rin ang mga iyon, lagyan ng tsek ang **Maghanap sa mga generated na source** sa dialog na Hanapin sa mga proyekto (natatandaan ito hanggang alisin ninyo ang tsek); ang Palitan sa mga proyekto ay walang ganoong kahon at hindi kailanman binabago ang binabalewala ng repositoryo. Hindi binabasa ang inyong pandaigdigang git excludes file, kaya hinahanapan pa rin ang isang path na siya lamang ang bumabalewala.

### Sinasabi ng guhit ng kalagayan kung ano ang buhay

Katabi ng tanda ng mga tagapaglingkod ay ang tinutukang proyekto kasama ang hanay ng kasangkapan nito, at ang sanga ng Git kasama ang bilang ng talaksang binago ninyo. Habang may problema ang anumang sinusuri ng IDE, ipinapakita ng bilang na **✕ 2 ⚠ 1** ang mga error at babala mula sa bawat language server at kasangkapan; pindutin ito para buksan ang **Mga aksyon**. Lahat ito ay binabasa mula sa disk o mula sa mga talaang itinatago na ng produkto: ang pagtingin ay walang halagang proseso.

### Ang Lugar ng Trabaho

Ito ang tahanan: kasalukuyang proyekto, mga talaksang bukas at kamakailan, mga kamakailang proyekto, at panimula para sa bawat ibabaw. Habang may tumatakbo, ang bahaging **TUMATAKBO** ang nangunguna sa pahina — bawat utos na sinimulan ng produkto para sa inyo, kasama ang adres nito kung nagbigay ito ng isa at kung mula anong oras ito tumatakbo, dagdag pa ang bawat tagapaglingkod na hawak ng isang kagamitan ng rak. May tunay na butones na **Buksan** at **Ihinto** ang bawat hanay, naaabot ng teklado at ng tagabasa ng tabing, kaya maaaring ihinto ang isang pagtakbo nang hindi ibinabagsak ang iba. Tunay na butones ang lahat ng pamagat sa Lugar ng Trabaho: naaabot ng Tab, binubuksan ng Enter. Umaabot din ang ⌘I sa gayon ding mga pagtakbo: itipa ang «ihinto» at ihihinto ng Enter ang eksaktong iyon. Ang inyong ihininto mismo ay mababasang *ihininto* saanman iulat ang kinalabasan nito, hindi kailanman bilang kabiguan.

### Mga daglat ng Emacs (at ng Eclipse, at ng IntelliJ)

Ang Kasangkapan ▸ Mga Opsyon ▸ Mga keyboard shortcut (sa macOS: NMOX Studio ▸ Settings… ▸ Mga keyboard shortcut) ay nagpapalit ng buong hanay: ang mga galaw at ang gupit at dikit ng Emacs sa bawat patnugot, o ang mga hanay ng Eclipse at IDEA kung doon nakatira ang alaala ng inyong mga daliri. Nakatala sa lahat ng limang hanay ang bawat daglat ng NMOX (ang pamilyang ⌥⌘ ng mga bintana, ang ⌘P na Pumunta sa file, ang ⌥⌘E ng Emmet, ang mga daglat ng VS Code), kaya hindi kailanman nagagastos ng pagpapalit ang mga daglat ng mga studio. May isang sadyang eksepsiyon: sa hanay ng Eclipse, nananatiling sariling *Switch to Editor* ng Eclipse ang ⇧⌘E, dahil iyon ang inaasahan ng taong pumili ng Eclipse.

**Ang keymap profile na VS Code:** piliin ang **VS Code** sa ilalim ng parehong Mga keyboard shortcut ▸ Profile, o itipa ang *Gamitin ang Keymap ng VS Code* sa Mabilis na Paghahanap, at mananaig ang sariling mga kombinasyon ng VS Code saanman may ganoong aksyon ang produktong ito: sinisimulan o ipinagpapatuloy ng F5 ang pag-debug at nagbubukas ng file ang ⌘P, habang ang kombinasyong walang katapat dito, gaya ng ⌘B, ay iniiwang walang aksyon. May kombinasyon pa rin sa profile na iyon ang bawat aksyon ng NMOX.

<a id="10-the-safety-nets-things-you-dont-have-to-do-anything-for"></a>
## 10. Ang mga lambat ng kaligtasan (ang hindi ninyo kailangang gawin)

### Muling pagkabuhay ng sesyon

Kinukunan ng rak ng larawan ang tumatakbo kada ilang segundo. Isang sapilitang pagsara, isang pagbagsak, isang `kill -9` — sa muling pagbukas, may abisong nag-aalok na ibalik ang eksaktong sesyong nawala sa inyo, sa isang pindot.

### Ang katiyakan laban sa mga ulila

Ang paglabas sa IDE ay pumapatay sa bawat prosesong sinimulan nito — mga tagapaglingkod ng pagbuo, mga REPL, mga tanikala, mga bantay —, TERM muna at KILL kung tumatanggi, kasama ang mga inapo.

### BLACKBOX at SONAR

Ilagay ang **BLACKBOX** sa inyong rak at mayroon kayong itim na kahon: bawat pagsisimula at bawat paglabas, kasama ang tagal, ang takbo ng panahon, at kung ano ang nagbago mula sa huling luntiang pagbuo. Ang ihininto ninyo mismo ay mababasang IHININTO — hindi luntian, hindi kabiguan, at hindi kailanman ang bagay na ipinapaliwanag sa KVASIR. Ipinapakita ng **SONAR** kung sino ang may hawak sa inyong mga daungan, isinabay sa Docker, at sa isang pindot ay pinapaalis ang nakaupo sa 3000.

### Mga talaksang hindi kailanman pinapatungan

Ang apat na talaksang gawain ng mga studio (`.nmoxapi.json`, `.nmoxdb.json`, `.nmoxweb3.json`, `.nmoxinfra.json`) ay muling binabasa kapag binago ninyo ang mga ito sa labas ng IDE — ngunit kung may hindi pa naitalang pagbabago, kayo ang tatanungin, hindi papatungan. Ang talaksang sira ay inilalagay sa tabi bilang `.bak` at iniuulat, hindi kailanman pinapalitan nang tahimik.

### TypeScript nang walang pagbuo

Ang proyektong ang pasukan ay `index.ts`, `main.ts`, o `src/index.ts` ay tumatakbo mula sa IGNITION sa pamamagitan ng sariling paghuhubad ng uri ng Node (`--experimental-strip-types`, mula sa Node 22.6; likas na mula 23.6 at 22.18 LTS). Ang pagtanggi ng mas lumang Node ay isinasalin sa pangungusap na pumapangalan sa hangganang iyon.

### Ang inyong wika

Nagsasalita ang NMOX Studio ng labinlima na wika: English, Español, Français, Deutsch, Русский, Українська, Polski, Português (Brasil), Bahasa Indonesia, Filipino, Tiếng Việt, 简体中文, हिन्दी, עברית, at العربية. Piliin ang sa inyo sa **Mga Opsyon ▸ Pangkalahatan ▸ Wika** — bawat isa ay nakasulat sa sarili nitong pangalan, upang matagpuan ninyo palagi ang sa inyo. Isinusulat ang pinili sa inyong mga ayos ng pagsisimula (`etc/nmoxstudio.conf`, bilang argumentong `--locale`) at umiiral din agad. Nagbabago: ang mga menu, ang mga dayalogo, ang mga paalala, ang mga guhit ng kalagayan, ang pagsalubong, at ang mga pagpipilian. Nananatili: ang bokabularyo ng mga harapan ng rak (GO, STOP, EXPLAIN — mga tatak ng kasangkapan, tulad sa isang sintesayser), at ang mas malalalim na dayalogo ng plataporma, na wala pang salin. Maaaring hindi na kayo kailanman pumili: ang bagong instalasyon ay nagsasalita na ng wika ng inyong sistema, at maging mula sa bansang hindi namin kailanman pinangalanan — ang Taiwan, Singapur, Portugal, at Quebec ay dumadapo sa sariling wika at hindi sa Ingles, sapagkat ang mga katalogo ay ipinangalan sa isang wika at kailanman ay hindi sa isang bansa.

### Ang pang-araw-araw na tingin sa pagbabago

Tahimik, minsan sa isang araw: kung may mas bagong labas, may abisong maghahatid sa inyo sa tagapamahala ng modyul, sa tab nito ng mga pagbabago, kung saan inilalagay ng sentro ng pagbabago ang mga bagong modyul sa kinalalagyan nila. Patayin ito sa Mga Opsyon ▸ Pangkalahatan.

<a id="11-learning-spaces"></a>
## 11. Mga espasyo ng pagkatuto

### Suriin ang inyong gawa

May ilang espasyong may mga hintuan ng pagsusuri: pumili ng gayon at ang **Talaksan ▸ Suriin ang aking gawa** ay tunay na sumusuri sa mga pagsasanay — ang sinasabi ng mga talaksan ay sinusuri sa purong Java, kasama ang pagsusuri ng *kawalan*, na siyang tanging paraan upang mapatunayan ang «binago ninyo ang pamagat»: kailangang mawala na ang orihinal na teksto ng halimbawa. Ang sinasabi ng mga utos ay dumadaan sa sariling hanay ng kasangkapan ng espasyo. Bawat ✗ ay sumasagot gamit ang sariling pahiwatig ng espasyo, at kapag may pumalya, nag-aalok ang ulat ng **Ipaliwanag sa KVASIR…**: ang mga hintuang pumalya at, sa pagsusuri ng talaksan, ang inyong sariling talaksan, may hangganan at sa ilalim ng pahintulot na nagsasabi mismo kung ano ang lumalabas. Ang sagot ay parang sa isang tagapagturo: kung ano ang babaguhin, at pagkatapos ay suriin muli.

### Ang inyong sariling mga aralin

Maglagay ng talaksang `*.json` sa `~/.nmox/learn-catalog.d/` at sasama ito sa pampili, sa gayon ding balangkas ng mga likas; ang tumutugmang `slug` ay humahalili sa likas. Nagtuturo kayo? Sumulat sa pamamagitan ng paggawa: gawing pangkaraniwang proyekto ang pagsasanay, at ang **Talaksan ▸ I-export bilang Lugar ng Pag-aaral…** ang bubuo ng talaksang iyon para sa inyo — ang mga halimbawa, ang inyong `TUTORIAL.md`, ang tagapagpatakbo, at ang inyong mga hintuan — na pinatunayan laban sa sariling tagabasa ng pampili bago isulat, kaya ang ibibigay ninyo sa inyong mga mag-aaral ay eksaktong ilalapag ng kanilang pampili.

### Ang katalogo

Ang *Bagong Lugar ng Pag-aaral…* ay nag-aalok ng 93 likas na aralin — mga wika, balangkas, at aklatan. Bawat isa ay bumubuo ng maliit na halimbawang proyekto, isang giniyahang aralin, at isang rak na nakakabit na ang **tunay na tagapagsalin**: nagtatipa kayo sa rak at sumasagot ang buhay na tagapagsalin. Ang pihit na ENGINE ay pumipili sa 37 tagapagsalin; kung wala ang isa, inilalagay ito ng butones na INSTALL doon din, habang ipinapakita ang usad sa tabing. Nakatira ang mga espasyo sa `~/.nmox/learn`, hiwalay sa inyong tunay na gawain.

### Mga unang hakbang, sa pagsalubong

Isang ikaapat na hanay ang naglilista ng anim na unang kilos — magbukas ng proyekto, magpatakbo ng isang bagay sa rak, makita ang isang tagapaglingkod na magising, magtanong sa KVASIR tungkol sa kodigo, sumubok ng espasyo ng pagkatuto, at ituro ang isang ahente sa IDE — at minamarkahan ang bawat isa mula sa mga talang itinatago na ng produkto. Bawat hanay ay pintuan: isang pindot at bumubukas ang bintana o ang kilos. Hindi na nawawala ang marka; naglalaho ang hanay kapag tapos na ang anim, o kapag pinindot ninyo ang **Itago ang listahang ito**.

### Ang tatlong sagot ng menu ng Tulong

Ang **Ano ang Bago…** ay nagdadala ng mga tala ng bersiyong pinapatakbo ninyo, kasama sa mismong pagbuo; sa unang pagbukas matapos ang pagbabago, kusa itong bumubukas dala ang mga labas na hindi pa nakikita ng inyong instalasyon. Ang **Mag-ulat ng Problema…** ay bumubuo ng ulat mula sa inyong kapaligiran at sa huling apatnapung guhit ng talaan, sinala na — ang inyong sariling tahanan ay nagiging `~`, ang inyong pangalan sa pagpasok ay `<user>`, at anumang mukhang lihim ay `[redacted]` —; inaayos ninyo ito, at ang **Buksan sa GitHub** ang magpupuno ng isang isyung kayo mismo ang magpapadala, o kokopyahin ninyo. Hindi kailanman nagpapadala ng anuman ang produkto sa sarili nitong pasya. Ang **Mga Keyboard Shortcut…** ay naglilista ng bawat daglat ng NMOX sa inyong gamit na hanay, pati ang mga pangkalahatan (ang mga pinto ng pagsalubong na ⌥⌘K / ⇧⌘N / ⇧⌘L), binasa mula sa buhay na mapa ng teklado, kaya hindi ito maaaring lumihis sa ginagawa ng mga menu. **Magtanong…** ay nagbubukas ng pahina ng mga tanong ng proyekto sa iyong browser; walang ipinapadala ang app mismo.

<a id="12-when-somethings-wrong"></a>
## 12. Kapag may mali

### Ang Doktor ng Environment

Nasa menu na Kasangkapan, sinisiyasat nito nang buhay ang 66 panlabas na kasangkapan — node, npm, docker, forge, composer, gopls… — at ipinapakita ang natagpuang bersiyon at ang utos ng pag-instala para sa nawawala.

### Mga pader na may pinto

Kapag walang tagapaglingkod ng wika o kasangkapan, sinasabi ng IDE kung anong utos ang patatakbuhin, o nag-aalok itong patakbuhin mismo; hindi kailanman basta kabiguan. Walang dalang tsserver ang TypeScript 7, kaya pinapaandar ng patnugot ang sariling tagapaglingkod ng wika ng TypeScript 7 (`tsc --lsp`): ang sa iyo kaagad, ang sa isang proyekto kapag pinagkatiwalaan mo na ang proyekto. Ang TypeScript 5 at 6 ay pinaglilingkuran gaya ng dati. Kapag may kumuha na sa isang daungan, pinapangalanan ng mali ang prosesong nakaupo roon, at pinapaalis ito ng SONAR.

### Isang GO na walang ginagawa

Tingnan ang tabing nito: nagpapaliwanag ang mga kagamitan sa pamamagitan ng salita, at ipinapakita ng paalala sa butones na GO ang eksaktong utos na patatakbuhin sana nito, upang masubok ninyo ito sa isang terminal.

### Bumubukas ang aplikasyon sa wala (macOS)

Walang bintana at walang mali, sa unang pagbukas matapos mag-instala: sa isang nilagdaang build ay hindi ito dapat mangyari. Kung nangyari, sira ang kopya o binago ito pagkatapos i-download — suriin gamit ang `codesign --verify --deep --strict "/Applications/NMOX Studio.app"` at i-download muli kung pumalya. Nakatira ang mga talaan sa ilalim ng `~/Library/Application Support/nmoxstudio/…/var/log/` sakaling kailanganin ninyong magbukas ng isyu.

<a id="appendix-the-files-nmox-studio-writes-and-what-to-commit"></a>
## Dagdag: ang mga talaksang isinusulat ng NMOX Studio (at kung alin ang isasama sa imbakan)

Lahat ng itinatago ng IDE tungkol sa isang proyekto ay mababasang talaksang JSON sa ugat ng proyekto, ginawa upang maibahagi sa inyong pangkat.

| Talaksan | Ano ang laman | Isama sa imbakan? |
|---|---|---|
| `.nmoxapi.json` | Mga koleksyon, kahilingan, kapaligiran, at pagsubok ng Studio ng API | **Oo** — makukuha ng kasama ninyo ang buong lugar ng inyong trabaho |
| `.nmoxdb.json` | Mga koneksyon, naitagong tanong, at kasaysayan | **Oo** — *hindi kailanman* naroon ang mga hudyat (nasa keychain) |
| `.nmoxweb3.json` | Mga network at aklat ng adres ng Studio ng Kontrata | **Oo** — *hindi kailanman* naroon ang lihim na adres (nasa keychain) |
| `.nmoxinfra.json` | Ang lienso ng imprastruktura: buko, kableng, at katangian | **Oo** — *hindi kailanman* naroon ang mga token (nasa keychain) |
| `.nmoxtasks.json` | Ang Pisara ng Gawain: hanay, kard, at hangganan | **Oo** — iisang pisara ang hawak ng pangkat; huwag isama kung nais pansarili |
| `.gas-snapshot` | Ang panukat ng gas ng Foundry (binabantayan ito ng GOVERNOR) | **Oo** — gayon nahuhuli ang paurong na gas sa pagsusuri |
| `.env` | Ang inyong mga pabago ng kapaligiran | **Hindi** — iyan mismo ang dahilan ng `.env` |
| `*.bak` | Isang talaksang gawaing hindi nabasa, itinago para sa inyo | Hindi — kunin ang kailangan, saka burahin |

Baguhin ang alinman sa apat na talaksang `.nmox*.json` sa labas ng IDE, o hilahin ang mga pagbabago ng kasama, at kusang magbabasang muli ang katumbas na studio — maliban kung may hindi pa naitalang pagbabago kayo roon, at magtatanong muna ito.

Sa labas ng proyekto: ang `~/NMOX` ang likas na lugar ng trabaho, ang mga pagsubok ay nasa `~/.nmox/experiments`, ang mga espasyo ng pagkatuto ay nasa `~/.nmox/learn`, at ang kalagayan ng IDE mismo — ang ayos ng mga bintana, ang mga patch ng rak, ang mga pagpipilian — ay nasa direktoryo ng gumagamit ng plataporma.
