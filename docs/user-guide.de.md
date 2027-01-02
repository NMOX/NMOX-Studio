# NMOX Studio — Benutzerhandbuch

<!-- languages -->
[English](user-guide.md) · [Español](user-guide.es.md) · [Français](user-guide.fr.md) · **Deutsch** · [Русский](user-guide.ru.md) · [Українська](user-guide.uk.md) · [Polski](user-guide.pl.md) · [Português (Brasil)](user-guide.pt.md) · [Bahasa Indonesia](user-guide.id.md) · [Filipino](user-guide.tl.md) · [Tiếng Việt](user-guide.vi.md) · [简体中文](user-guide.zh.md) · [हिन्दी](user-guide.hi.md) · [עברית](user-guide.he.md) · [العربية](user-guide.ar.md)
<!-- /languages -->

Wie man das Produkt tatsächlich benutzt. Dieses Handbuch geht die Funktionen in der Reihenfolge durch, in der Sie ihnen begegnen: Installation, erster Start, Projekte, das Rack, die Studios, die Assistenten und die Sicherheitsnetze.

---

<a id="1-install"></a>
## 1. Installation

**macOS (empfohlen):**
```bash
brew trust --cask nmox/nmox-studio/nmox-studio
brew install nmox/nmox-studio/nmox-studio
```

Die Zeile `brew trust` ist Homebrews einmalige Bestätigung für jeden Tap von Dritten — bei Aktualisierungen werden Sie nicht erneut gefragt. Die Anwendung ist mit einer Apple Developer ID signiert und von Apple notarisiert, daher akzeptiert Gatekeeper sie so, wie sie ist — der Cask kopiert sie und tut sonst nichts damit. Die Installation von Hand aus dem DMG funktioniert genauso.

**Alles andere:** Laden Sie eine Datei der [neuesten Version](https://github.com/NMOX/NMOX-Studio/releases/latest) herunter — `.dmg` für macOS, `-setup.exe` für Windows, `.deb` für Debian/Ubuntu, generisches `.tar.gz` für Linux. Alle vier bringen ihre eigene Java-Laufzeit mit; vorher ist nichts zu installieren. Die `-portable.zip` ist das einzige Artefakt mit eigenem Java (benötigt Java 21+ im PATH oder Start mit `--jdkhome <Pfad-zum-JDK>`).

> **macOS, erster Start:** Doppelklicken Sie die Anwendung. macOS fragt einmal, ob eine aus dem Internet geladene App geöffnet werden soll, und sagt dabei, dass Apple sie geprüft hat: Klicken Sie auf **Öffnen**. Die Anwendung ist mit einer Apple Developer ID signiert und notarisiert, und das Ticket ist an App und DMG geheftet, sodass die Prüfung offline funktioniert — kein Rechtsklick, kein `xattr`. Die integrierte Aktualisierung installiert in Ihr Benutzerverzeichnis statt in das App-Bundle, sodass ein Update diese Signatur nie beschädigt.
>
> Hat eine Installation von 3.0.0, 3.0.1 oder 3.0.2 mit *„NMOX Studio.app“ nicht geöffnet* (*Not Opened*) geantwortet, lag das an einem Fehler darin, wie die Anwendung ihr Startskript aufrief; behoben in 3.1.0. Installieren Sie 3.1.0 oder neuer (`brew upgrade --cask nmox-studio` oder ein neuer Download).

### Ihren Download überprüfen

Optional, zwanzig Sekunden, und zwei Prüfungen, weil sie verschiedene Fragen beantworten.

**Sind das die Bytes, die wir veröffentlicht haben?** Funktioniert auf jeder Plattform und deckt jede Datei ab — `SHA256SUMS` und `SHA256SUMS.asc` liegen der Veröffentlichung bei:

```bash
curl -sL https://raw.githubusercontent.com/NMOX/NMOX-Studio/main/KEYS | gpg --import
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

**Bürgt macOS dafür?** Eine andere Frage, von Apple beantwortet:

```bash
spctl --assess --type execute -vv "/Applications/NMOX Studio.app"
```

Erwartet wird `source=Notarized Developer ID`. Windows-Installer sind noch nicht signiert; für einen Windows-Download ist die obige Prüfung der Weg.

### Aktualisieren

**Extras ▸ Plugins ▸ Aktualisierungen** (oder **Hilfe ▸ Nach Aktualisierungen suchen**) bietet die Produktmodule jeder neueren Version an, aus dem Aktualisierungszentrum „NMOX Studio-Updates“, das auf die neueste GitHub-Version zeigt. Installieren, bei Aufforderung neu starten, fertig. Die Plattform prüft auch von sich aus, standardmäßig wöchentlich (einstellbar unter **Extras ▸ Plugins ▸ Einstellungen**), und unabhängig davon weist die IDE einmal am Tag auf eine neuere Version hin; das schalten Sie unter Optionen ▸ Allgemein ab (unter macOS NMOX Studio ▸ Einstellungen…, sonst Extras ▸ Optionen). Jedes Modul ist signiert und das Zertifikat liegt dem Produkt bei, daher installieren sich Aktualisierungen ohne Zertifikatsabfragen.

Die Aktualisierung ersetzt Module, nicht die Anwendung um sie herum. Die mitgelieferte Java-Laufzeit, der Starter und die NetBeans-Plattform selbst ändern sich nur, wenn Sie eine Version installieren (`brew upgrade --cask nmox-studio` oder ein neuer Download), und eine Version, die eines davon ändert, sagt das in ihren Anmerkungen — der Befehl `nmox` und die Korrekturen am macOS-Starter in 3.1.0 sind Beispiele. Eine Installation, die älter als 2.35.0 ist, kann sich gar nicht in der Anwendung aktualisieren, weil 2.35.0 die Plattform gewechselt hat: Installieren Sie stattdessen eine aktuelle Version.

<a id="2-first-launch"></a>
## 2. Erster Start

Aus einem Terminal öffnet `nmox .` den Ordner, in dem Sie gerade stehen, so wie `code .` es tut: `cd myproject && nmox .`. Ein Ordner wird genau so angepeilt, wie „Ordner öffnen…“ auf der Willkommensseite ihn anpeilt, mit Manifest oder ohne; eine Datei öffnet sich im Editor (`nmox src/app.js`), und zwar an einer bestimmten Zeile, wenn Sie eine nennen, so wie bei `code -g` (`nmox src/app.js:42` — eine Spalte wird akzeptiert, und der Editor öffnet am Anfang der Zeile). Ein Name, den es nicht gibt, wird im Terminal abgelehnt (`nmox: typo.js: no such file or folder`), statt irgendetwas zu starten. VS Codes `-r` wird akzeptiert, und `-n` öffnet im einzigen Fenster; `-a` und `-v` werden mit ihrem Namen abgelehnt. `nmox -w file` öffnet die Datei und wartet, bis Sie ihren Tab schließen, und `nmox -d left right` vergleicht zwei Dateien in der Diff-Ansicht; damit wird NMOX Studio zum Editor und Difftool von git: `git config --global core.editor "nmox -w"`, und `nmox --help` gibt die Zeilen aus, die es zum Difftool und zum Mergetool machen. Speichern Sie die Nachricht, schließen Sie den Tab, und git macht weiter. Ist das Mergetool gesetzt (`mergetool.nmox.cmd` auf `nmox -w "$MERGED"`), öffnet `git mergetool` jede Datei mit Konflikten im Editor. In dieser Datei und in jeder anderen, die gits Konfliktmarken trägt, ist die aktuelle Seite jedes Konflikts in einer Farbe getönt und die eingehende in einer anderen, und die Zeile `<<<<<<<` trägt eine Warnung, deren Schnellkorrektur (⌘. auf dem Mac, sonst Alt+Enter, oder die Glühbirne am Rand) die drei Möglichkeiten von VS Code anbietet: **Aktuelle Änderung übernehmen**, **Eingehende Änderung übernehmen** und **Beide Änderungen übernehmen**. Jede ist eine einzige Bearbeitung, die ein einziges ⌘Z zurücknimmt; hat sich der Block geändert, seit die Warnung erschien, wird nichts ersetzt, und die Statuszeile sagt es. Ein Block, der nicht genau gits Form hat (ein zweiter Trenner, ein Block in einem Block), bekommt kein Angebot statt einer Vermutung. Die Tönungen sind die Einträge „Merge-Konflikt“ unter Optionen ▸ Schriften und Farben ▸ Highlighting. **Team ▸ NMOX Studio mit Git verwenden…** zeigt diese Einstellungen neben ihren aktuellen Werten und setzt sie für Sie. Eine Commit-Nachricht öffnet sich als Datei von git selbst: Die `#`-Zeilen sind Kommentare, nur was Sie schreiben, wird auf Rechtschreibung geprüft, und eine Zusammenfassungszeile, die über die 72 Zeichen hinausgeht, bei denen gits Werkzeuge abschneiden, bekommt eine Warnung. Eine `git rebase -i`-Liste hebt jeden Befehl und jeden Commit hervor, und Kommentar umschalten nimmt eine Zeile heraus, ohne sie zu löschen. Ansonsten kehrt der Befehl sofort zurück — das erste `nmox` startet die IDE im Hintergrund, und jedes weitere übergibt seinen Ordner an die bereits laufende IDE. Ein bloßes `nmox` startet nur die IDE. So kommt `nmox` in Ihren PATH:

- **macOS, Homebrew:** Der Cask verlinkt ihn für Sie.
- **macOS, aus dem DMG:** Verlinken (nicht kopieren) Sie den Starter der Anwendung —
  `sudo mkdir -p /usr/local/bin && sudo ln -s "/Applications/NMOX Studio.app/Contents/MacOS/nmox-studio" /usr/local/bin/nmox`.
  Über einen Link gestartet, weiß er, dass er aus einem Terminal kommt; aus dem Finder oder dem Dock gestartet, verhält er sich wie immer.
- **Windows:** Das Kästchen *„nmox“ zum PATH hinzufügen* im Installationsprogramm, standardmäßig angehakt. Öffnen Sie danach ein neues Terminal; ein bereits offenes behält seinen alten PATH.
- **Linux:** Das `.deb` installiert `/usr/bin/nmox`. Aus dem Tarball verlinken Sie ihn selbst: `ln -s "$PWD/nmox-studio-<version>/bin/nmox" ~/.local/bin/nmox`.

Unter Linux und Windows können Sie NMOX Studio einen Ordner auch ohne Terminal übergeben, und er wird genauso angepeilt:

- **Linux (das `.deb`):** Ihr Dateimanager führt NMOX Studio für einen Ordner unter *Öffnen mit* auf. Es wird dadurch nicht Ihr Standardprogramm für Ordner; das bleibt der Dateimanager.
- **Windows:** Haken Sie im Installationsprogramm das Kästchen *„Mit NMOX Studio öffnen“ zum Kontextmenü von Ordnern im Explorer hinzufügen* an (es ist anfangs nicht angehakt, wie bei VS Code). Der Explorer bietet dann **Mit NMOX Studio öffnen** auf einem Ordner und auf der leeren Fläche darin an; unter Windows 11 steht es unter *Weitere Optionen anzeigen*. Die Deinstallation entfernt es wieder.

Unter macOS verwenden Sie `nmox .` oder **Datei ▸ Ordner öffnen…**. *Öffnen mit* im Finder und das Dock-Symbol können NMOX Studio noch keinen Ordner übergeben; deshalb bietet sich die App dort nicht an.

Die IDE öffnet sich mit drei Tabs am Editorbereich: **Willkommen → Task-Rack → Browser**. Jedes weitere Fenster ist ein ⌥⌘-Kürzel entfernt und steht in der Spalte WERKZEUGE der Willkommensseite. Im linken Dock: **Projekt-Studio** (Dateibaum und Vorlagen), die Basis **Arbeitsplatz** und der **NPM-Explorer**. Ein Ordner `~/NMOX` wird als Standardarbeitsbereich angelegt; das Rack zeigt dorthin, bis Sie ein Projekt öffnen.

![Erster Start — die Willkommensseite mit drei Tabs](images/de/tabs/workbench.png)

Tastenkürzel, die sich am ersten Tag lohnen (sie stehen auch alle auf dem Willkommens-Tab):

| Kürzel | Öffnet |
|---|---|
| **⌘I** | Schnellsuche — erreicht alles (siehe §9) |
| **⇧⌘P** | Ebenfalls die Schnellsuche — das Kürzel, das VS Code Befehlspalette nennt |
| **⌘9** | Task-Rack |
| **⌥⌘0** | Arbeitsplatz |
| **⌥⌘1** | Aufgaben-Board |
| **⌥⌘2** | Tests |
| **⌥⌘3** | IRC-Chat-Client |
| **⌥⌘4** | Browser (integriertes WebKit, mit DevTools) |
| **⌥⌘5** | Block-Studio |
| **⌥⌘6** | Smart-Contract-Studio |
| **⌥⌘7** | Datenbank-Studio |
| **⌥⌘8** | API-Studio |
| **⌥⌘9** | Infrastruktur-Designer |
| **⌥⌘U** | Ops-Hub |
| **⌘8** | Docker-Panel |
| **⌘7** | Gliederung der aktuellen Datei |
| **⇧⌘N / ⌥⌘O** | Neues Projekt… / Ordner öffnen… |
| **⌥⌘K / ⇧⌘L** | Neues Experiment… / Neuer Lernraum… |
| **⇧⌘E** | Projekt-Studio, mit dem Fokus im Dateibaum |
| **⇧⌘X** | Extras ▸ Plugins |
| **⌃\`** | Ein Terminal im Projektordner oder das bereits offene (Strg+\` unter Windows und Linux) |
| **⌥⌘P / ⌥⇧⌘K** | Projekt wechseln… / Experimente… |

Sie kommen von VS Code? [Von VS Code kommend](coming-from-vscode.de.md) ordnet die Tastenkürzel und die Ideen einander zu, mit der Schreibweise für Windows und Linux neben der für macOS.

**Orte im Terminal öffnen sich per ⌘-Klick** (Strg-Klick unter Windows und Linux). Klicken Sie auf eine Stelle, die ein Werkzeug ausgegeben hat, und die Datei öffnet sich an dieser Zeile: `src/app.ts:42:7` von tsc, `(/abs/app.js:10:5)` in einem Stack-Frame von Node oder Jest, `tests/test_x.py:12:` von pytest, `--> src/main.rs:3:5` von rustc, `File "x.py", line 12` aus einem Python-Traceback. Ein absoluter Pfad öffnet sich so, wie er ausgegeben wurde. Ein relativer wird vom Ordner des angepeilten Projekts aus gelesen, wo ⌃\` seine Shell startet; nach einem `cd` in einen Unterordner kann der Pfad eine Datei nennen, die es dort nicht gibt, und die Statuszeile sagt, nach welchem Pfad sie gesucht hat, statt zu raten. Eine URL oder ein `host:port` ist nie ein Link.

<a id="3-projects"></a>
## 3. Projekte

**Öffnen:** Jeder Ordner mit einem der 64 erkannten Manifeste öffnet sich als echtes Projekt — `package.json`, `Cargo.toml`, `go.mod`, `pom.xml`, `composer.json`, `foundry.toml`, `bower.json`, `Gruntfile.js` und Verwandte — einschließlich der Manifeste der Contract-Chains: Ein Aiken-Repository (`aiken.toml`) oder ein Clarinet-Repository (`Clarinet.toml`) öffnet sich mit seinen echten, verdrahteten Spuren. Auch ein bloßer Ordner mit HTML und `<script>`-Tags und **ohne** Manifest öffnet sich, als STATIC-Projekt: Das klassische Web ist erstklassig, kein Fehler.

**Anlegen:** *Neues Projekt…* bietet echte Gerüste — Angular, Vue, Svelte, reines JavaScript, Elixir, PHP Web (LEMP) und Klassisches Web (jQuery). Jedes kommt mit fertig verdrahteten Lint-, Format- und Testkonfigurationen und einem initialisierten Git-Repository: ein einziger Gerüst-Commit, der die Lock-Datei mit enthält, wenn der Assistent die Installation für Sie ausführt — Ihr erstes `git status` ist damit sauber.

**Der Dateibaum** ist das Projekt-Studio (⇧⌘E). Ein Rechtsklick auf eine Datei oder einen Ordner bietet Neu, Ausschneiden, Kopieren, Einfügen, Löschen und Umbenennen und — wie im Explorer von VS Code — **Pfad kopieren**, **Relativen Pfad kopieren** (relativ zum Projekt) und **Im Finder anzeigen** (**Im Datei-Explorer anzeigen** unter Windows, **Übergeordneten Ordner öffnen** unter Linux). Für die Datei, die Sie bearbeiten, tun **Bearbeiten ▸ Pfad kopieren** (⌥⌘C, Strg+Alt+C unter Windows und Linux) und **Bearbeiten ▸ Relativen Pfad kopieren** dasselbe — auch aus dem Terminal oder dem Baum heraus, für den Editor, in dem Sie zuletzt getippt haben.

**Der Projektwechsel ist sicher:** Laufen Geräte (ein Entwicklungsserver, ein Watcher), fragt die IDE vor dem Wechsel und fährt sie sauber herunter. Beim Beenden hält die IDE alles an, was sie gestartet hat. Bei einem erzwungenen Beenden kann sie das nicht: Ein Programm, das abgeschossen wird, hält nichts mehr an, und ein Entwicklungsserver läuft dann womöglich weiter.

**Experimente** sind der schnellste Weg, einen Stack auszuprobieren. **Datei ▸ Neues Experiment…** (⌥⌘K) wählt eine Vorlage und erzeugt ein Wegwerfprojekt unter `~/.nmox/experiments`: kein Git, keine zuletzt geöffneten Einträge, bereits vertraut, Abhängigkeiten installiert — damit der **erste Start einfach funktioniert**. Es öffnet sich mit seinem eigenen `EXPERIMENT.md`-Rundgang, der sagt, was zu drücken ist, welche Datei zu ändern ist und wo die IDE-Intelligenz für diesen Stack wohnt. Behalten Sie, woraus etwas wird: **Datei ▸ Experimente…** ▸ **Übernehmen** holt es heraus und legt ein Git-Repository an, **Duplizieren** legt eine Kopie für einen zweiten Ansatz daneben, **Verwerfen** räumt den Rest weg. Das Regal zeigt das Alter jedes Eintrags und seine gemessenen Speicherkosten. Lieber der geführte Weg? Der Dialog stellt die 93 Lernräume voran.

![Das Regal der Lernräume — Anzahl, Speicherkosten, Alter und der gesamte Lebenszyklus](images/de/spaces-shelf.png)

![Ein frisches Express-Experiment: der Rundgang offen, die Abhängigkeiten installiert, die API bereits erreichbar](images/de/experiment-walkthrough.png)

**Ausführen, Bauen, Testen — und Anhalten:** Das ▶ der Werkzeugleiste (F6) führt das Projekt so aus, wie seine Toolchain es ausführt: das Skript `dev`, `start` oder `serve` aus der package.json (das erste, das sie hat), `cargo run`, `go run`, `dotnet run`, und für einen Ordner mit HTML einen kleinen statischen Server auf dem ersten freien Port ab 8000. Ein Node-Projekt ohne eines dieser drei Skripte sagt das, wenn Sie ▶ drücken, und zeigt seine Skripte im NPM-Explorer, wo ein Doppelklick eines davon ausführt. Bauen, Testen und Aufräumen liegen daneben und im Menü Ausführen. Ein Entwicklungsserver, der seine Adresse ankündigt, lässt das ⇄-Zeichen in der Statusleiste aufleuchten und öffnet die Seite im eingebauten Browser. Alles läuft beim ersten Mal hinter der Arbeitsbereichs-Vertrauensabfrage. Ein Start, der nicht gelingen konnte, sagt das und bietet an, den Environment Doctor zu öffnen. Zum Anhalten: Das ■ rechts von Debuggen (⌥⌘.) hält jeden laufenden Befehl auf einmal an und sagt, was es angehalten hat; **Ausführen ▸ Build/Ausführen stoppen** hält einen an und bietet danach **Wiederholen**. Das ■ sieht alles, was das Produkt für Sie startet, Installationen eingeschlossen; beim Überfahren nennt der Hinweis genau, was ein Druck anhalten würde, und seit wann jedes läuft.

**In einem Repository, wie es ist:** ▶ liest, was da liegt. Die `manage.py` von Django wird mit `runserver` gestartet. Python läuft aus der `.venv` oder `venv` des Projekts, sobald Sie dem Ordner vertrauen. Ein Go-Projekt darf sein Programm unter `cmd/` haben. In einem Repository mit mehreren Paketen fragt ▶, welches laufen soll, und die Installation, die es anbietet, gilt für alle.

**`.env` überall:** Hat Ihr Projekt eine `.env`, erhalten die aus dem Rack gestarteten Geräte diese Variablen. Bearbeiten Sie sie, vermerkt die Statusleiste, dass Neustarts sie übernehmen — laufende Prozesse behalten ehrlicherweise ihre alte Umgebung.

<a id="4-the-task-rack"></a>
## 4. Das Task-Rack

![Das Task-Rack](images/de/tabs/the-task-rack.png)

Das Rack ist das Herz des Produkts. Jedes Werkzeug Ihres Arbeitsablaufs — npm, der Bundler, der Testläufer, der Entwicklungsserver, der Linter, git, das Ausrollen — ist ein Gerät im Rack: Drehregler wählen die Aufgabe, GO führt sie aus, LEDs zeigen den Zustand, und ein LCD sagt Ihnen mit Worten, was geschehen ist.

![Das Rack auf einen kleinen Shop gerichtet, während er läuft — VERITAS hat die Tests bestanden, SURGE liefert die Seite aus, MONITOR zeigt ihr Protokoll, TEMPO gibt den Takt und PING ruft die Seite bei jedem Takt ab](images/de/task-rack.png)

**Die Grundlagen:**

- **Geräte hinzufügen**, indem Sie sie aus der Palette ziehen (sie hat Kategorien und einen Suchfilter). Jedes Gerät bringt seine Karte *So wird es benutzt* mit.
- **Etwas ausführen**, indem Sie den GO-Knopf eines Geräts drücken. Fahren Sie vorher darüber: Der Hinweis zeigt die genaue Befehlszeile, die ausgeführt wird. Keine Magie.
- **Eine Kette verkabeln:** Drücken Sie **Tab**, um das Rack auf seine Rückseite zu drehen. Ziehen Sie ein Patchkabel von der **OK**-Buchse eines Geräts zur **GO**-Buchse des nächsten. Jetzt ist `installieren → bauen → testen` ein einziger Tastendruck: Die Kette läuft von selbst und hält beim ersten Fehlschlag an. Die Ausgabe läuft über den Phosphorschirm des MONITOR-Geräts.
- **Jede strukturelle Änderung rückgängig machen** mit **⌘Z** — Hinzufügen, Entfernen, Umverkabeln. Ein laufendes Gerät zu entfernen hält zuerst seinen Prozess an.
- **Vorlagen** geben Ihnen mit einem Klick ein ganzes verkabeltes Rack — Ship Gate, Dev Intelligence, Monorepo Lanes, E2E Loop, LAMP Bench, Web3 Bench, Uptime Watch. **Patch speichern** schreibt das Rack als `.nmoxrack.json` neben das Projekt; zielen Sie erneut auf dieses Projekt, wird es geladen. Nichts wird gespeichert, bevor Sie diesen Knopf drücken.

![Tab dreht das Rack — die Patchkabel desselben Laufs: VERITAS startet SURGE, beide schreiben in MONITOR, SURGE schaltet TEMPO ein und gibt PING seine Adresse, und jeder Takt von TEMPO löst PING aus](images/de/rack-rear.png)

**Koordination, wenn Ihre Kette wächst:**

- **QUORUM** führt Spuren zusammen: Es löst erst aus, wenn *alle* seine verkabelten Eingänge erfolgreich waren — das klassische „warte auf Lint UND Test UND Typprüfung“.
- **ENABLE-Tore** an Langläufern: Der ENABLE-Eingang eines Entwicklungsservers heißt „starte nicht, bevor dies auslöst“.
- **REFLEX** beobachtet Dateien und leitet nach Muster weiter — `src/**/*.css` in die eine Kette, `**/*.ts` in die andere, je Spur in einem Monorepo.
- **ROSETTA** wählt die Werkzeugspur in gemischten Repositories (das Rack erkennt Node/Rust/Go/PHP/… je Verzeichnis und richtet jedes Gerät entsprechend aus).

**Spuren, die Ihre eigene Werkzeugkette sprechen.** Auf AUTO sprechen die Lint- und Format-Geräte (PURITY, GLOSS) die Werkzeugkette des Projekts selbst, statt überall nach Node-Werkzeugen zu greifen: Ein Deno-Arbeitsbereich nutzt `deno lint` und `deno fmt`, ein Cargo-Projekt `cargo clippy` und `cargo fmt`, ein Go-Modul `go vet` (oder `golangci-lint`, wenn das Projekt seine Konfiguration mitbringt) und `gofmt`. Eine `biome.json` schaltet die Node-Spuren auf Biome um, und ausdrückliche Reglerstellungen schlagen AUTO immer.

**Ihre eigenen Geräte.** Das Regal erweitert sich mit einem Texteditor: Jede `*.json` in `~/.nmox/devices.d/` wird ein echtes Gerät — Regler, Knöpfe, LEDs, Anschlüsse und Kabel, in der Verkabelung gesichert und über ⌘I erreichbar. Erklären Sie einen Befehl als Argumentliste, benennen Sie einen Regler, und `{{regler}}` wird beim Knopfdruck eingesetzt. Die Gesetze bleiben beim Wirt, nicht in Ihrer Datei: **die Arbeitsbereichs-Vertrauensabfrage sichert den ersten Start genau wie bei einem eingebauten Gerät**. Zum Anfangen drücken Sie **Neues Gerät…** unter dem Regal: Es schreibt ein Gerät, das funktioniert, und öffnet es zum Ändern. Eine Datei, die das Regal ablehnt, steht dort mit Namen und Grund.

**Qualitätsschranken** machen aus „sieht fertig aus“ ein „ist fertig“:

- **VITALS** lässt Lighthouse gegen Ihren laufenden Server antreten und fordert eine Untergrenze für Leistung, Barrierefreiheit, gute Praxis oder Auffindbarkeit.
- **VERITAS** setzt eine Abdeckungsuntergrenze durch und wiederholt genau die Tests, die fehlgeschlagen sind, namentlich.
- **GAUNTLET** belastet einen Endpunkt und fordert einen Mindestdurchsatz. **PRISM** wacht über die Bündelgröße, **BEACON** über Zertifikat und Erreichbarkeit einer URL, und **PREFLIGHT** ist die Checkliste vor dem Ausliefern — verkabeln Sie sein OK mit Ihrem Ausrollgerät, und ein Ausrollen kann schlicht nicht laufen, solange nicht alles grün ist.
- **GOVERNOR** wacht bei Solidity-Arbeit über Gas-Rückschritte (`.gas-snapshot`).

**Alles andere:** **SOLDER** kleidet jeden Shell-Befehl als vollwertiges Gerät ein — und das ganze Rack **exportiert nach GitHub Actions** (Ihre lokale Kette und Ihre Integration sind dieselbe Verkabelung). **HELM** führt Befehle über ssh auf einem entfernten Server aus, **TAIL** folgt jeder Protokolldatei, und **PHOSPHOR** ist ein Terminal im Rack. Druckt der Befehl eine lokale Adresse, leuchtet das ⇄-Zeichen wie bei jedem ausliefernden Gerät und erlischt, wenn der Lauf endet.

**Das Rack hält sich von selbst im Takt.** Ändern Sie `package.json`, und der Skript-Regler von NPM-9000 aktualisiert sich an Ort und Stelle. Ändern Sie ein `Gruntfile`, und DYNAMO liest seine Aufgaben neu. Fügen Sie eine Abhängigkeit hinzu, und CRATEs Anzeige frischt auf. Kein neues Ausrichten, keine Aktualisierungsknöpfe.

### KVASIR — erklärt den letzten Fehlschlag

![KVASIR erklärt einen echten fehlgeschlagenen Lauf: die eingewilligte Diagnose und die Lösung auf der Frontplatte](images/de/kvasir-explain.png)

**KVASIR** ist KI-Unterstützung nach Art des Racks: ein Gerät, das den Fehler erklärt, der gerade auf dem MONITOR-Bus liegt — keine Chat-Seitenleiste. Schlägt ein Lauf fehl, drücken Sie **EXPLAIN**, und KVASIR fragt Ihre KI, was schiefging und was der konkrete nächste Schritt ist. Ein kurzes Urteil erscheint auf der Anzeige; **VIEW** öffnet die ganze Antwort. **MODEL** wählt zwischen **FAST** (schnell und günstig, die Voreinstellung) und **DEEP** (stärker). EXPLAIN ist blau: Es liest und fragt, es rührt Ihr Projekt nie an.

KVASIR antwortet in der Sprache, auf die NMOX Studio eingestellt ist.

**Wählen Sie Ihre KI, hinterlegen Sie Ihren Schlüssel.** KVASIR arbeitet mit **Claude (Anthropic)**, **ChatGPT (OpenAI)** oder **Gemini (Google)** — Ihr Schlüssel, Ihre Wahl. Drücken Sie **KEY…**, um den Anbieter zu wählen und seinen Schlüssel einzufügen; die Wahl wird gemerkt, und der Schlüssel wohnt im Schlüsselbund des Systems (unter Windows verschlüsselt in den Einstellungen der App). Die üblichen Umgebungsvariablen jedes Anbieters werden ebenfalls gelesen, und ein hinterlegter Schlüssel schlägt einen aus der Umgebung. Fragen Sie KVASIR aus dem Editor, bevor es einen Schlüssel hat, bietet es dasselbe Formular an, ehe Sie Ihre Frage tippen; in den Einstellungen liegt es unter **Rack & Cloud** hinter **API-Schlüssel…**. Für ein Modell auf Ihrem eigenen Computer gibt es [eine eigene Seite](tutorials/local-model.de.md).

**Oder Ihr eigener Modellserver.** Die vierte Wahl in derselben Liste ist ein eigener Modellserver (Ollama, LM Studio, alles OpenAI-Kompatible): Geben Sie seine Adresse und einen Modellnamen an. Ein Schlüssel ist nur nötig, wenn Ihr Server einen verlangt. Einfaches `http://` wird nur für diesen Rechner angenommen (`localhost`, `127.0.0.1`, `[::1]`); jeder andere Host muss `https://` sein. Die Einwilligung nennt den Server und wird erneut erfragt, wenn die Adresse auf einen anderen zeigt.

**Was KVASIR sendet, und alles, was es sendet.** Beim ersten Druck auf EXPLAIN führt ein Dialog genau auf, was Ihren Rechner verlässt und was nicht; ohne diese Einwilligung wird nichts gesendet, und die Einwilligung gilt je Anbieter. Nach einem erfolgreichen EXPLAIN öffnet **VIEW** die Antwort als Gespräch — Sie können zum selben Fehlschlag weiterfragen.

**Fragen Sie KVASIR zu Ihrem Code.** Derselbe Assistent erreicht den Editor: Markieren Sie Code und wählen Sie **KVASIR zur Auswahl fragen…**, oder **Mit KVASIR bearbeiten…**, um zu sagen, was sich ändern soll, und ein Vorher und Nachher zu sehen, bevor irgendetwas angewandt wird. **⌥⌘G** vervollständigt an der Schreibmarke als Geistertext, der sich nur mit Tab einfügt, und das git-Zweigzeichen kann Ihre Commit-Nachricht entwerfen.

**Richten Sie einen Agenten auf Ihre IDE.** Extras ▸ Agent Port (MCP)… öffnet einen MCP-Zugang, den ein fremder Assistent abfragen kann: **von Bauart nur lesend**, aus, bis Sie ihn einschalten, nur auf der lokalen Schnittstelle lauschend und auf das beim Start erzeugte Token angewiesen.

Das Rack ist erweiterbar: Erweiterungen von Dritten können Geräte hinzufügen (deren NBM über Extras ▸ Plugins installieren). Zum Selberschreiben siehe [device-spi.md](device-spi.md).

<a id="5-the-editor"></a>
## 5. Der Editor

![jQuery-Code in der NMOX-Phosphor-Palette, die Struktur im Navigator](images/de/editor.png)

Über 70 Sprachen werden richtig eingefärbt — der moderne Stapel, der klassische (CoffeeScript eingeschlossen) und die ganze Konfigurationsschicht bis hinunter zu `.env`, `.editorconfig`, nginx- und Apache-Konfigurationen, Dockerfiles und Sperrdateien.

- **Die Vervollständigung** kennt den Zusammenhang und auch *die klassischen Bibliotheken*: Trägt Ihr Projekt jQuery, MooTools, Prototype, Backbone/Underscore oder Knockout (über npm-Abhängigkeiten *oder* schlichte `<script>`-Tags), erscheinen deren APIs beim Vervollständigen. Projekte mit jQuery 1.x oder 2.x bekommen einen ehrlichen Hinweis auf das Lebensende, keine Ermahnung.
- **Die Navigator-Gliederung (⌘7)** zeigt die Struktur der Datei für 64 Dateitypen; ein Klick springt hin.
- **Die Minimap** — ein Umriss der ganzen Datei neben der Bildlaufleiste jedes Editors; klicken oder ziehen bewegt den Ausschnitt. Das ganze Dokument passt immer in den Streifen: Die Zeilen schrumpfen, während die Datei wächst. Ansicht ▸ Minimap schaltet sie für alle offenen Editoren auf einmal.
- **Die klebende Gliederung** — die Deklarationen, die den oberen Rand der Ansicht umschließen (die Klasse, dann die Methode, in die Sie gescrollt sind), bleiben über dem Text angeheftet, bis zu drei Zeilen des Quelltexts selbst; ein Klick springt dorthin. Die Leiste verschwindet, wenn nichts die oberste sichtbare Zeile umschließt.
- **Gehe zu Symbol (⌥⇧⌘O)** springt zu jeder Funktion, Klasse, Regel oder Überschrift im ganzen Projekt, indem Sie den Namen tippen — mit Treffern nach Präfix, Binnenmajuskel oder Platzhalter. Der Index ist begrenzt und ehrlich: `node_modules` wird übersprungen, und bei einem sehr großen Projekt sagt der Dialog, dass er die ersten 2.000 Dateien erfasst hat, statt vorzugeben, alles gelesen zu haben.
- **Symbole in dieser Datei** — Navigieren ▸ Gehe zu Symbol in dieser Datei… setzt `@` in die Schnellsuche und listet die eigenen Funktionen, Klassen und Regeln der Datei mit ihren Zeilen auf; tippen Sie nach dem `@` weiter, um einzugrenzen, und Eingabe springt hin. Es ist die Gliederung, die der Navigator zeigt, durchsuchbar.
- **Formatieren** (Quelltext ▸ Formatieren; ⇧⌥F, das Kürzel von VS Code, unter macOS) formatiert HTML, CSS, JSON und YAML mit den eigenen Formatierern des Editors und eine JavaScript-, TypeScript-, Vue-, Svelte-, Astro- oder GraphQL-Datei mit dem eigenen Prettier des Projekts, wenn das Projekt eines konfiguriert. Ein Projekt, das keines konfiguriert, erfährt das in der Statuszeile, zusammen mit der Stelle, die mit den Standardeinstellungen von Prettier formatiert (Rechtsklick ▸ Mit Prettier formatieren); Text, den Sie tippen, während Prettier läuft, wird nie überschrieben.
- **Blockkommentar umschalten** (⇧⌥A; Umschalt+Alt+A, unter Linux auch Strg+Umschalt+A) setzt die Auswahl oder die Zeile des Cursors in die Blockkommentar-Begrenzer der Sprache und nimmt sie wieder weg. Ein Bereich, der schon einen Begrenzer enthält, wird abgelehnt statt beschädigt, und eine Sprache ohne Blockkommentar sagt das. **Ansicht ▸ Zeilenumbruch** (⌥Z / Alt+Z) bricht lange Zeilen in jedem Editor der Sprache der Datei um und merkt sich das.
- **Die Snippets Ihres Teams** — die `.vscode/*.code-snippets`-Dateien, die ein Repository mitbringt, werden in der Vervollständigung angeboten: Tippen Sie ein Präfix, drücken Sie ⌃Space, und die Zeile lautet *Präfix — Name (Beschreibung)*, mit der Snippet-Datei daneben. Wenn Sie es annehmen, wird der Rumpf eingefügt, mit seinen Tabstopps (Tab wandert zwischen ihnen), Spiegelungen, Variablen und Transformationen. Ein Snippet wird nur in den Sprachen angeboten, die sein `scope` nennt.
- **LSP** — Öffnen Sie eine Datei, deren Sprachserver installiert ist (typescript, gopls, rust-analyzer, pyright, …), und Sie bekommen Diagnosen, Hover-Hinweise und Gehe-zu-Definition. Die Fehler und Warnungen des Servers stehen außerdem als Zeilen in der **Aufgabenliste** (⌘6), benannt nach dem Server (`[lsp:gopls]`), für jede Datei, zu der der Server etwas gemeldet hat. Manche Server melden nur die Dateien, die Sie geöffnet haben; gopls meldet das ganze Paket. Fehlt ein Server? Die IDE bietet den Installationsbefehl an, statt stillschweigend zu scheitern.

  ![Die Aufgabenliste mit zwei Fehlern von gopls, einer davon in einer nie geöffneten Datei, und der Zahl ✕ 2 ⚠ 0 in der Statuszeile](images/lsp-action-items.png)

- **Das Testfenster (⌥⌘2)** zeigt jeden Test des Projekts, *bevor irgendetwas läuft*, und startet einen, eine Datei oder alle.
- **`.editorconfig` wird beachtet** — beim Tippen und beim Speichern. `indent_style`, `indent_size` und `tab_width` bestimmen, was Tab, Eingabe und Neu-Einrücken schreiben: Ein Tab-Projekt bekommt Tabs, ein Projekt mit vier Leerzeichen bekommt vier Leerzeichen, je Datei und je Glob-Abschnitt; jedes Speichern wendet `trim_trailing_whitespace` und `insert_final_newline` an. Eine Änderung an `.editorconfig` erreicht offene Editoren innerhalb weniger Sekunden. Ein Tabzeichen, das schon in der Datei steht, wird weiterhin in der Tabbreite aus den Optionen gezeichnet, und `charset` und `end_of_line` werden nicht angewandt. Den Rest erledigen Ihre Formatierungsgeräte (GLOSS und Co.).
- **Die `.vscode/settings.json` eines Repositorys wird genauso beachtet**: `editor.tabSize`, `editor.insertSpaces` und `editor.indentSize` bestimmen die Einrückung, `files.trimTrailingWhitespace` und `files.insertFinalNewline` (wenn `true`) wirken beim Speichern, und ein Sprachblock wie `"[typescript]": {…}` überschreibt sie für seine Sprache. Hat das Projekt auch eine `.editorconfig`, gewinnt die `.editorconfig` überall, wo beide etwas sagen. `editor.detectIndentation` aus VS Code, das die eigene Einrückung einer Datei gewinnen lässt, hat hier kein Gegenstück. Das erste Element von `editor.rulers` ist die Stelle, an der der Editor seine Linie für den rechten Rand zeichnet, `editor.wordWrap` `"on"` oder `"off"` bricht die Dateien dieses Projekts um oder lässt sie ungebrochen, `files.exclude` blendet aus den Projektbäumen aus, was es nennt (eine ausgeblendete Datei lässt sich weiterhin über ihren Namen öffnen und wird weiterhin committet), und **In Projekten suchen** überspringt, was `files.exclude` und `search.exclude` nennen.
- **Ihre eigenen Einstellungen aus VS Code** kommen einmal herüber, wenn Sie darum bitten: **Extras ▸ VS Code-Einstellungen importieren…** liest Ihre persönliche `settings.json` von VS Code (VS Code, Insiders oder VSCodium) und listet jede Einstellung, die es erkennt, mit dem auf, was hier daraus wird — Einrückung, Zeilenumbruch, Randlinien, die Anzeige von Leerraum, das Entfernen beim Speichern, Beim Speichern formatieren, die Minimap, Sticky Scroll und automatisches Speichern. Einstellungen, die hier genau dasselbe bedeuten, sind zu Beginn markiert, die ähnlichen sagen, worin sie sich unterscheiden, und Übernehmen schreibt nur die markierten; alles andere in der Datei wird gezählt, nie angezeigt oder kopiert.
- **Die Erweiterungen, die ein Repository empfiehlt** — Erweiterungen für VS Code lassen sich hier nicht installieren, deshalb beantwortet **Extras ▸ Empfohlene VS Code-Erweiterungen…** die Frage, die eine `.vscode/extensions.json` aufwirft: was für jede empfohlene Erweiterung in NMOX Studio diese Arbeit tut (eine eingebaute Funktion, ein Fenster, ein Rack-Gerät, ein Sprachserver und ob er installiert ist) oder dass nichts sie tut. Eine Erweiterung, die es nicht kennt, wird als unbekannt bezeichnet, nie erraten.

### Abkürzung ausschreiben (⌥⌘E)

Tippen Sie eine Emmet-Abkürzung und drücken Sie **⌥⌘E**: Aus `ul>li*3` wird die fertige Liste. Das gilt in HTML, in Angular-Vorlagen und — in seiner CSS-Form — auch in `<style>`-Blöcken und `style`-Attributen, wo der Ausschnitt auf die Region begrenzt bleibt und deshalb nie das umgebende Markup verschlingt. Eine Abkürzung, die das Produkt nicht kennt, wird abgelehnt und lässt Ihren Text unberührt.

### Gestaltungsmarken (eigene Eigenschaften)

`var(` zu tippen bietet die Marken an, die in den echten Stilvorlagen Ihres Projekts erklärt sind — jede mit ihrem Farbfeld und dem Ort ihrer Erklärung. **⌘-Klick** auf eine Verwendung von `var(--marke)` springt zu ihrer Erklärung. Farben werden als die Farbe gemalt, die sie sind — hex, `rgb()`, `hsl()`, Namen und auch `oklch()`, `lab()` und `color-mix()` — und **⌘-Klick** auf ein Farbliteral öffnet einen Wähler, der es in genau der Schreibweise ersetzt, in der Sie es geschrieben haben.

### Das class-Attribut kennt Ihre Stilvorlagen

In `class="…"` zu tippen bietet die Klassen an, die Ihr Projekt wirklich erklärt, samt der Stilvorlage, aus der sie stammen; **⌘-Klick** auf eine Klasse springt zu ihrer Regel, **⌘-Klick** auf einen `.klasse`-Selektor zu ihrer ersten Verwendung im Markup. **Klasse umbenennen…** benennt im ganzen Projekt um — nur ganze Bezeichner, mit der Anzahl je Datei — und verweigert laut, wenn der neue Name schon vergeben ist oder ungespeicherte Änderungen offen sind.

### Skript ausführen, von der Schreibmarke aus

Im `scripts`-Abschnitt einer `package.json` führt **Skript ausführen** die Zeile aus, in der die Schreibmarke steht — durch dieselbe Arbeitsbereichs-Vertrauensabfrage und dasselbe ■ wie jeder andere Lauf.

### Umgebungsschlüssel, vollwertig

`process.env.` oder `import.meta.env.` zu tippen bietet die Schlüssel an, die Ihre `.env`-Familie tatsächlich erklärt, und **⌘-Klick** springt zu der Zeile, die den Schlüssel erklärt. Werte werden gekürzt angezeigt: Die Erinnerung ist da, das Geheimnis nicht.

### Übersetzungen in Ihrem Projekt

Die Übersetzungskataloge eines Webprojekts sind Daten, die der Editor liest — wie Ihre Stilvorlagen und Ihre `.env`. **Extras ▸ Übersetzungen prüfen…** findet die Kataloge (i18next, vue-i18n, svelte-i18n, Angulars XLIFF, Lingui, Paraglide, react-intl oder die des I18n-Kits), wählt die Quellsprache und meldet drei Dinge als Wellenlinien und Einträge in den Aufgaben: **fehlend** (Plural- und Kontextformen werden auf ihrem Basisschlüssel verglichen), **identisch zur Quelle** (kopiert statt übersetzt) und **Platzhalter weicht ab** — das ist der Fehler, denn eine Übersetzung mit anderem `{{name}}`- oder `%s`-Satz als die Quelle ist defekt. Ein vierter Befund, **unbenutzt**, erscheint nur bei vollständiger Erhebung.

### Links in Ihrer Dokumentation

Ein README wird auf GitHub gelesen, und einen Link darin, der ins Leere führt, findet der nächste Leser, nicht Sie. **Extras ▸ Markdown-Links prüfen…** liest jede Markdown-Datei des angepeilten Projekts und prüft jeden relativen Link und jedes Bild so, wie GitHub sie darstellen wird: Die genannte Datei oder der genannte Ordner muss existieren, und ein `#heading` muss eine Überschrift dieser Datei nach GitHubs Ankerregel sein (kleingeschrieben, Satzzeichen entfernt, Leerzeichen als Bindestriche, eine wiederholte Überschrift mit `-1`, `-2` nummeriert). Ein Link, der ins Leere führt, ist ein Fehler; eine fehlende Überschrift und ein Link, der aus dem Projekt hinausführt, sind Warnungen. Sie erscheinen als Wellenlinien am Link und als Einträge in den Aufgaben, und die Statuszeile fasst den Lauf zusammen (`Markdown-Links: 12 Dateien, 148 Links, 1 führt ins Leere`).

Links mit einem Schema (`https:`, `mailto:`) werden nicht geprüft: Nichts verlässt Ihren Rechner. Ebenso wenig alles in einem Codeblock oder in Inline-Code, denn ein Link in einem Beispiel ist ein Beispiel, und auch nicht das Fragment eines Links in eine Quelldatei (`app.js#L10` ist GitHubs Zeilenanker). Ein Link, der mit `/` beginnt, wird vom Projektstamm aus gelesen, so wie GitHub ihn liest.

### Angular-Vorlagen, vollwertig

`.component.html`-Dateien öffnen mit eigener Vorlagen-Einfärbung, mit `@if`/`@for`-Blöcken und Strukturdirektiven in der Vervollständigung. Installieren Sie den Angular Language Service, und die Typprüfung der Vorlagen kommt wirklich an: Schreiben Sie einen Eigenschaftsnamen falsch, schlägt Angulars eigener Compiler den richtigen vor. **⌘B** in einer Vorlage springt zur Deklaration, und das Kontextmenü wechselt zwischen der Komponente, ihrer Vorlage, ihren Stilen und ihrem Test.

### Vue- und Svelte-Komponenten, vollwertig

`.vue`- und `.svelte`-Dateien öffnen mit eigener Einfärbung, eigener Vervollständigung (die gepunkteten Runen von Svelte 5 eingeschlossen) und Emmet in ihren Vorlagenblöcken. Vues Diagnosen erreichen den Editor wirklich, über Vues eigenen Sprachserver.

### Fehlersuche mit echten Haltepunkten

Klicken Sie in den Rand, um einen Haltepunkt zu setzen, und drücken Sie dann F5. Wird gerade nichts debuggt, startet F5 das Debugging: Die Taste bietet die Konfigurationen aus der `.vscode/launch.json` des Projekts an, wenn es welche gibt, und debuggt sonst den eigenen Einstieg des Projekts (**Debuggen ▸ Debuggen Hauptprojekt**). Ist ein Programm angehalten, setzt dieselbe Taste es fort. Hat ein Projekt weder eine Konfiguration noch einen Einstieg, sagt die Statuszeile das und verweist auf „Datei debuggen“. Um nur die Datei im Editor zu debuggen, drücken Sie ⇧⌘F5, wählen Sie **Debuggen ▸ Datei debuggen** oder per Rechtsklick → **Datei debuggen (Haltepunkte)**, und das Programm hält dort an — mit Aufrufliste, Variablen und Ausdrucksauswertung. JavaScript und TypeScript laufen ab Werk über den mitgelieferten Adapter; Python nutzt debugpy und Go delve, die Sie selbst installieren. Ein Repository mit `.vscode/launch.json` bietet eine weitere Tür: Tippen Sie den Namen einer Konfiguration in die Schnellsuche, und Eingabe startet das Node- oder Python-`program` dieser Konfiguration in ihrem `cwd`, mit ihren `args`, ihrem `env` und ihrer `envFile` und der Laufzeit, die sie nennt (`runtimeExecutable` und `runtimeArgs`, sodass eine Konfiguration mit `npm run dev` oder mit `tsx` so startet, wie sie geschrieben ist), hängt sich an einen `node --inspect`-Prozess auf diesem Rechner an oder öffnet die `url` einer Chrome-Konfiguration mit ihrem `webRoot`. `"program": "${file}"` ist die Datei, die der Editor zeigt, und ein `preLaunchTask`, der eine Aufgabe der `.vscode/tasks.json` nennt, läuft zuerst: Der Debugger startet, wenn die Aufgabe erfolgreich war. Eine Konfiguration, die etwas setzt, das der Debugger nicht weitergeben kann, wird in der Statuszeile mit Namen abgelehnt, statt ohne es gestartet zu werden. **In Chrome debuggen** tut dasselbe für eine Seite: Die Haltepunkte in Ihrem Quelltext halten in der IDE, während der Browser mit einem Wegwerfprofil läuft. Alles geht zuerst durch die Arbeitsbereichs-Vertrauensabfrage.

### Fehlersuche im Browser

Browser-JavaScript wird genauso untersucht: Rechtsklick auf eine `.html`-, `.js`- oder `.ts`-Datei → **In Chrome debuggen (Haltepunkte)**. Haltepunkte im Editor halten den Code an, der *im Browser* läuft, mit demselben Stapel und denselben Variablen. Wohin der Browser geht, richtet sich nach der lebendigsten Quelle: läuft schon ein Serve-Gerät für das Projekt, öffnet sich genau diese Seite; sonst eine `.html` direkt von der Platte. Ein reines Skript ohne Server hat keine Seite — die Statuszeile sagt das, statt zu raten. Chrome startet mit einem Wegwerfprofil, Ihr eigenes bleibt unberührt. Auch **Web Worker** werden untersucht: jeder `new Worker(…)` wird eine eigene Sitzung.

### Vorführen und Weitergeben

**Ansicht ▸ Präsentationsmodus** vergrößert auf einen Schlag jeden Editor, die Seite im eingebauten Browser, das Ausgabefenster und das Terminal — und stellt beim Verlassen alles genau wieder her. **Ansicht ▸ Tastenanschläge anzeigen** blendet den eben gedrückten Tastengriff groß ein, aber nie das, was Sie tippen. **Bearbeiten ▸ Als Markdown kopieren** kopiert die Auswahl als abgegrenzten Block mit der richtigen Sprachmarke, und die Variante **mit Link** hängt den GitHub-Link auf dieselben Zeilen an. **Bearbeiten ▸ Auf GitHub öffnen** und **Bearbeiten ▸ GitHub-Link kopieren** (auch per Rechtsklick, im Editor und im Baum des Projekt-Studios) liefern denselben Link ohne den Block: die Zeile des Cursors oder die Zeilen der Auswahl, eine Datei oder einen Ordner (seine `tree`-Seite; der Wurzelordner des Projekts ist die Startseite des Repositorys). Öffnen geht in Ihren eigenen Browser, in dem Sie angemeldet sind, sodass Blame und Review-Kommentare funktionieren. Eine Datei außerhalb eines Git-Repositorys, ein Repository ohne `origin` oder ein origin, der nicht GitHub ist, wird in der Statuszeile abgelehnt, und nichts wird kopiert — ebenso ein Editor mit ungespeicherten Änderungen, weil der Link andere Zeilen zeigen würde, als Sie sehen. **Team ▸ Neuer Pull Request auf GitHub** (auch im Menü des Git-Zeichens) öffnet in Ihrem Browser die Seite „New Pull Request“ von GitHub selbst für den Zweig, den Sie ausgecheckt haben: der Schritt nach einem Push, ohne Repository und Zweig von Hand zu suchen. Ein losgelöster HEAD wird abgelehnt, denn er hat keinen Zweig, den er vorschlagen könnte. **Extras ▸ Screenshot speichern…** malt das ganze Fenster in doppelter Größe, mit Varianten für den Editor-Tab allein, für die Zwischenablage und für den Projektbaum als Markdown.

<a id="6-the-studios"></a>
## 6. Die Studios

### Zugang über Tastatur und Bildschirmleser

Jedes Bedienelement im Rack trägt einen zugänglichen Namen, und das wird bei jedem Bauen geprüft. Drehregler sind Schieberegler, die auf Pfeiltasten, Pos1 und Ende hören; Knöpfe hören auf Leertaste und Eingabe, auch die abgeblendeten, die sagen, warum sie ablehnen; LEDs und Anzeigen melden ihren Zustand. Tab dreht das Rack — außer wenn der Fokus auf einem Bedienelement liegt, wo es dem gewohnten Weiterspringen den Vortritt lässt.

### Git, in der Statusleiste

Das Zeichen **⎇ Zweig** zeigt, auf welchem Zweig Sie sind und wie viele Dateien sich geändert haben; es wird von der Platte gelesen und kostet daher keinen Prozess. Ein Klick öffnet die vollständige Geschichte, und das Menü trägt **Projektunterschiede**, **Anmerken**, die Pull Requests über Ihr eigenes `gh` und **Commit-Nachricht mit KVASIR entwerfen**.

Dahinter stehen mit `↑2 ↓1` die Commits, die Ihr Zweig hat und sein Upstream nicht (zum Pushen), und umgekehrt (zum Pullen) — nur angezeigt, wenn sie nicht null sind, und nur für einen Zweig mit Upstream. Sein Menü beginnt mit **Branch wechseln…**, **Commit…**, **Pull…** und **Push…**, den eigenen Dialogen des Git-Moduls.

Neben dem Zeichen beantwortet eine leisere Notiz die Frage, die Sie am häufigsten stellen: Wer hat die Zeile geschrieben, auf der der Cursor steht? `Ada Lovelace, vor 3 Tagen · Fix the parser` folgt dem Cursor, in Ihrer Sprache, und ihr Tooltip nennt den Commit und das Datum. Ein Klick bietet **Annotationen anzeigen** (die der ganzen Datei, dasselbe **Anmerken**, das das Zeichen anbietet), **Commit auf GitHub öffnen** (die Seite des Commits selbst, wenn origin ein GitHub-Remote ist) oder **Commit-ID kopieren**; auf einer Zeile, die noch nicht committet ist, führt der Klick direkt zu den Anmerkungen. Die Notiz fragt git einmal pro gespeicherter Fassung der Datei, nie beim Start und nie für eine Datei außerhalb eines Repositorys, und schweigt bei einer Datei, die git nicht verfolgt. Eine Zeile, die Sie geändert, aber noch nicht committet haben, lautet **Noch nicht committet**. Solange die Datei ungespeicherte Änderungen hat, steht dort **Zeilenautor: ungespeicherte Änderungen** statt eines Namens, denn git liest die Datei so, wie sie gespeichert ist, und Zeile 40 auf dem Bildschirm muss nicht Zeile 40 auf der Platte sein; speichern Sie, und der Name kommt zurück. **Ansicht ▸ Zeilenautor** schaltet die Notiz aus und ein.

### Aufgabenbrett (⌥⌘1)

Ein Kanban je Projekt, gesichert in `.nmoxtasks.json`, neben Ihrem Code und mit ihm versioniert. Ziehen Sie Karten oder bewegen Sie sie mit der Tastatur: **⌘↑/⌘↓** ordnet um, und die bewegte Karte behält den Fokus. Grenzen für angefangene Arbeit sind Ratschläge, keine Schranken: Die Kopfzeile wird rot, und nichts hält Sie auf. Der Knopf **Überblick** tauscht die Spalten gegen eine Übersicht — angefangen, heute und diese Woche fertig, Fluss je Tag, alternde Karten — und die Stechuhr (**Einstempeln**) misst die wirkliche Zeit je Karte, mit genau einer laufenden Uhr auf dem ganzen Brett. **Standup** macht daraus einen Bericht zum Einfügen.

### Block-Studio (⌥⌘5)

Setzen Sie echte Web Components aus typisierten, ineinandergreifenden Teilen zusammen, nach Art von Scratch: unerlaubte Schachtelungen werden abgelehnt, der Code entsteht als eigenständiges Custom Element, und ein Klick auf ein Teil hebt seine Zeilen hervor. Ein Vorschauserver im Speicher zeigt die Komponente wirklich, zusammengesetzt mit den anderen gültigen Komponenten Ihrer Bibliothek. Der Hin- und Rückweg ist genau: das eben Gelesene neu zu erzeugen ergibt Byte für Byte dieselbe Datei.

### API-Studio (⌥⌘8)

Sammlungen, Anfragen, Umgebungen mit `{{Variablen}}` und Tests, gesichert in `.nmoxapi.json` — die Bearer- oder Basic-Zugangsdaten einer Anfrage liegen im Schlüsselbund, nicht in dieser Datei; der Wert einer Variablen steht in der Datei, es sei denn, Sie setzen unter „Variablen…“ den Haken bei „Geheim“: Dann liegt auch er im Schlüsselbund, die Datei behält nur den Namen, und ein kopiertes curl oder `fetch` lässt `{{name}}` stehen. Jede Antwort bekommt eine Sicherheitsnote aus ihren Kopfzeilen. Einlesen aus curl, `.http`, OpenAPI, Postman, Insomnia und HAR; Ausgabe als `.http` und Kopieren als curl oder als `fetch`, mit bereits aufgelösten Variablen.

**Sammlung ausführen** sendet alle Anfragen einer Sammlung der Reihe nach und zeigt, was aus jeder geworden ist. Im Tab „Body“ sendet „Formular“ Texte und Dateien (`multipart/form-data`), und „Datei“ sendet eine einzige Datei als ganzen Body; bevor eine Datei zum ersten Mal an einen Server geht, nennt eine Frage beide. Im Tab „Behalten“ nimmt eine Anfrage einen Wert aus ihrer Antwort, etwa das Token einer Anmeldung, und spätere Anfragen verwenden ihn als `{{name}}`; Cookies gehen mit wie in einem Browser. All das liegt nur im Arbeitsspeicher, der Tab „Sitzung“ listet es auf, und ein behaltener Wert geht nicht ohne Frage an einen anderen Server.

**OAuth-2-Anmeldung verwenden** auf dem Tab „Auth“ sendet das Token, das die Anmeldung der Sammlung behält, oder fügt diese Anmeldung hinzu, damit Sie sie auf dem Tab „Body“ ausfüllen. Meldet sich eine Person an, nennt vorher eine Frage die Anmeldeseite und die Adresse, die den Code bekommt; dann öffnet sich der Browser. Das Client-Secret ist eine geheime Variable im Schlüsselbund, und das Token lebt nur im Arbeitsspeicher. Läuft es ab, senden Sie die Anmeldung noch einmal.

### Datenbank-Studio (⌥⌘7)

SQLite, PostgreSQL, MySQL, MariaDB, MongoDB und CouchDB, mit mitgelieferten Treibern und Kennwörtern im Schlüsselbund. Die Konsole kennt die Maschine, jede Anweisung hat ihr eigenes Ergebnisgitter, und Zeilen lassen sich im Gitter selbst bearbeiten, sofern ein Primärschlüssel da ist — mit einer Vorschau der genauen UPDATEs vor dem Anwenden und einem ehrlichen Grund, wenn etwas nur lesbar ist. Ausgabe als CSV oder JSON, Formeln entschärft.

### Smart-Contract-Studio (⌥⌘6)

Der Artefaktbaum von Foundry und Hardhat, ein von der ABI geführtes **Interagieren** mit entschlüsselten Rückgaben und Rücknahmen, eine **Beobachten**-Ansicht für Blöcke und Ereignisse, und **Aufsicht** mit der Gastabelle, den EIP-170-Größenurteilen und dem Adressbuch. **Niemals private Schlüssel**: Sendungen laufen über die entsperrten Konten eines lokalen Netzes, und geheime URLs wohnen im Schlüsselbund.

### Infrastruktur-Designer (⌥⌘9)

Eine Fläche für DigitalOcean, Hetzner und Cloudflare: gleichen Sie ab, was wirklich existiert, frischen Sie auf, um Abweichungen zu sehen, und zerstören Sie einen Stapel mit seinen Kosten vor Augen. Unerlaubte Verbindungen lehnen laut ab und sagen warum, und solange eine Wolkenoperation läuft, sperrt sich die Fläche mit einem Band, das genau das sagt.

### Ops-Hub (⌥⌘U)

![Der Ops-Hub — dieser Rechner, ein echter Host und zwei simulierte Server im Fächer, ein Deploy als Dienstknoten zurückgelesen, daneben der Inspektor mit Fakten, Anzeigen, Beziehungen und Deploy-Verlauf](images/ops-hub.png)

Der Infrastruktur-Designer zeigt, was es geben soll; der Ops-Hub (**Fenster ▸ Ops-Hub**) ist das Live-Bild dessen, was es gibt: die Server, die Sie erreichen, mit diesem Rechner links. **Neuer Server…** fordert bei DigitalOcean oder Hetzner einen an, mit dem Token des Infrastruktur-Designers, nennt den Preis, bevor Sie bestätigen, und die Ereignisliste erzählt jeden Schritt, den der Hub beobachtet. **mosh** und **ssh** öffnen eine Sitzung im Terminal der IDE. **Deploy…** baut das Dockerfile des angepeilten Projekts auf dem Host und startet es; der Dialog zeigt zuerst die genauen Befehle, und **Abbrechen** ist die Vorgabe. Jeder erreichbare Host wird alle 15 s abgefragt (Last, Speicher, Platte, Container), und die Verbindungen sind durchgezogen für beobachtet, gestrichelt für abgeleitet, gepunktet für deklariert. **Host hinzufügen…** nimmt einen Server auf, den Sie schon haben; **Simulation** ist ein vorgetäuschter Anbieter, klar markiert und ohne Rechnung.

Das Mausrad zoomt, Ziehen auf leerer Fläche verschiebt die Ansicht, und **Einpassen** holt alles wieder ins Bild. Ein Dienst hat **Logs**, **Shell** und **Zurückrollen…**: Letzteres startet das Image, das zuvor lief, nichts wird hochgeladen oder gebaut, und Eingabe antwortet **Nein**. Der Hub führt seine eigene `known_hosts` unter `~/.nmox/ops/` und schreibt nie in Ihre.

### IRC (⌥⌘3)

Ein vollständiger Client in der IDE: TLS mit echter Namensprüfung, SASL, IRCv3-Erweiterungen, Vervollständigung per Tabulator, Hervorhebungen, URLs, die im eingebauten Browser öffnen, Mitschrift auf Platte, eigene Filter und eine Kanalliste, die Sie beim Tippen filtern.

### Die mitgelieferte Website

**Hilfe ▸ NMOX-Studio-Website (lokal)** liefert die Seite des Produkts aus seinem eigenen Rack aus, auf der lokalen Schnittstelle. Sie spricht die fünfzehn Sprachen, die die IDE spricht; der Wähler steht im Fuß der Seite.

### Browser (⌥⌘4)

Ein echter Browser in der IDE, mit eigenen Entwicklerwerkzeugen — Konsole, DOM, Netzwerk, Speicher und Ansichten für Vue, Svelte und Angular — weil die Maschine keinen Inspektor mitbringt und dieser hier unserer ist. Er kennt Ihre Quellen: Wählen Sie ein Element, öffnen Sie die Zeile, die es erzeugt hat, gestalten Sie es an Ort und Stelle um, und die Deklaration landet in der Quell-Stilvorlage. Eine gesicherte Datei lädt die Seite neu, und echte Gerätegrößen dienen dazu, Ihr anpassungsfähiges Layout zu erproben.

Seiten in komplexen Schriften werden geformt gemalt: Arabisch, Persisch, Urdu (Nastaliq eingeschlossen), Kurdisch, Paschtu, Sindhi, Uigurisch, Syrisch, Thaana und N’Ko verbinden ihre Buchstaben und lesen sich in ihrer eigenen Reihenfolge, Zahlen in der ihren; Hindi und die übrigen indischen Schriften (Bengalisch, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam, Singhalesisch), Thai, Tibetisch, Birmanisch und Khmer setzen ihre Vokalzeichen und Ligaturen an die richtige Stelle; und als eigene Zeichen geschriebene Akzente (so schreibt macOS Dateinamen) sitzen auf ihren Buchstaben. Das WebKit von JavaFX tut nichts davon von sich aus. Unter macOS und Windows schaltet der Browser WebKits eigene Maschine für komplexen Text ein, sodass Formularfelder, fette und kursive Wendungen, Blocksatz und Auswahlen genau vermessen werden. Unter Linux, wo es diesen Schalter nicht gibt, formt der Browser den Text selbst und passt seine Breitenschätzungen an die Schriften an, die Ihre Distribution installiert hat; eine Wendung voller Ligaturen oder in Nastaliq gesetzt kann deshalb ein paar Pixel danebenliegen. Laotisch wird nicht geformt: JavaFX’ eigener Text verschiebt dessen Vokale ebenfalls. Hebräisch, Armenisch, Georgisch und Äthiopisch werden von sich aus richtig dargestellt, Niqqud eingeschlossen.

<a id="7-docker"></a>
## 7. Docker

Der Docker-Reiter ist eine Schaltzentrale: Zustand der Engine, Container, Images, Volumes und Netzwerke, mit Starten, Stoppen, Protokollen und Aufräumen. Das Rack-Gerät HARBOR zeigt dasselbe auf einen Blick. Und wie schon gesagt: Starten Sie einen Postgres-, MySQL- oder Mongo-Container, bietet Ihnen das DB-Studio eine fertige Verbindung an.

Der Reiter **Dockerize** erzeugt ein produktionstaugliches `Dockerfile`, eine `.dockerignore` und eine Compose-Datei, zugeschnitten auf die Werkzeugkette Ihres Projekts — Node, PHP-FPM mit nginx und weitere.

<a id="8-wizards-and-kits"></a>
## 8. Assistenten und Kits

Alle liegen unter *Neue Datei…* und im Kontextmenü des Projekts, und alle sind **idempotent und überschreiben nie**: ein zweiter Lauf aktualisiert, was ihm gehört, und lässt Ihre Änderungen in Ruhe; was er nicht überschreiben darf, landet daneben als `.suggested`-Datei.

### Standards-Kit

`robots.txt`, `sitemap.xml`, das Web-Manifest, die `security.txt` nach RFC 9116 und `humans.txt`, erzeugt aus Ihren Antworten.

### PWA-Kit

Ein vollständiger Satz Symbole, geschmiedet aus einem einzigen Bild, maskierbare Varianten eingeschlossen; ein lesbarer Service Worker — App-Shell oder Netz zuerst, Ihre Wahl —, eine Offline-Seite und die Verdrahtung in `index.html`, die alles zusammenhält.

### Barrierefreiheits-Kit

Barrierefreiheit als Ausgangspunkt, nicht als nachträgliche Prüfung: `a11y.css` (ein sichtbarer Fokusring, ein Hilfsmittel für Text, den nur Screenreader lesen, Stile für den Sprunglink und ein Block für alle, die weniger Bewegung wünschen), `A11Y-NOTES.md` mit dem Tastaturdurchgang und den Fragen, die keine Automatik beantwortet, sowie die idempotente Verdrahtung in `index.html` — Sprache, Sprunglink, Stylesheet. Ein Viewport, der das Vergrößern verbietet, wird gemeldet, nie umgeschrieben; was das Kit nicht beheben kann, sagt es, statt es anzufassen.

### Internationalisierungs-Kit

Übersetzbar vom ersten Tag an, das Geschwister des Barrierefreiheits-Kits: `locales/en.json` und `locales/es.json` (ein Katalog je Sprache, dieselben Schlüssel), ein `i18n.js` ohne Abhängigkeiten, das den Katalog auf `data-i18n`-Markup anwendet (den Text eines Elements und, über `data-i18n-alt`, `data-i18n-aria-label`, `data-i18n-title` und `data-i18n-placeholder`, die Worte, mit denen ein Bild oder ein Bedienelement vorgelesen wird), `<html lang>` ehrlich hält und einen fehlenden Schlüssel als sich selbst zeigt statt als stille Lücke; dazu `I18N-NOTES.md` — keine zusammengesetzten Fragmente, `Intl` für Datum und Zahlen, der Durchgang von rechts nach links und die Pseudolokalisierung.

### Vertrags-Kit (Web3)

Wählen Sie eine Kette — Solidity mit Foundry, Soroban, Solana, CosmWasm, ink!, Cairo, Move, Bitcoin mit Miniscript, Clarity auf Stacks, Cardano mit Aiken oder TON mit Tact — und einen Vertragsnamen, und das Kit legt den live erprobten Anfang an: Manifest, Vertrag, nativer Test und eine CONTRACT-NOTES.md, die die Rack-Geräte und die einmaligen Schritte benennt. Schlüssel berühren die IDE nie.

### Klassik-Kit

Ergänzen Sie beliebigen Code um jQuery, MooTools, Prototype, Backbone mit Underscore oder Knockout, entweder mitgeliefert im Repository (feste Versionen, sha256 vermerkt) oder als npm-Abhängigkeiten; dazu Gerüste für webpack, grunt, gulp oder bower.

<a id="9-quick-search-status-line-and-staying-oriented"></a>
## 9. Schnellsuche, Statuszeile und die Orientierung behalten

### Das Zeichen ⇄ bereitgestellt

In der Statuszeile erscheint ein **⇄ bereitgestellt**-Zeichen, sobald Server laufen: der Lauf der IDE selbst, die bedienenden Geräte und jeder Befehl, der eine lokale Adresse ausgegeben hat. Klicken Sie und wählen Sie einen aus — er öffnet sich im eingebauten Browser, oder im Browser des Systems, wenn jener Reiter ihn nicht nehmen kann.

### ⌘I, der allgemeine Finder

Ein einziges Feld erreicht Ihre Projekte (die zuletzt benutzten und die bekannten), jedes Rack-Gerät — samt Sprung zu seinen Bedienelementen —, die **laufenden Server** (Eingabe öffnet sie im Browser), die Anfragen des API-Studios, die Verbindungen und Tabellen des DB-Studios, die Verträge, die Infrastrukturknoten, die Karten der Aufgabentafel, deren Treffer die Spalte nennt, in der sie stehen, die **Befehlsnamen von VS Code** (*Format Document*, *Toggle Terminal*, *Git: Commit*, *Open Settings* — jeder unter *VS-Code-Befehle* neben der Aktion gelistet, die hier dasselbe tut, sodass ihr Name hier derjenige ist, den Sie beim nächsten Mal tippen) und die **npm-Skripte** des angepeilten Projekts: Tippen Sie `dev` oder `test`, und der Treffer lautet etwa *Skript ausführen: dev — vite*; Eingabe führt ihn mit dem Paketmanager des Projekts aus (npm, yarn oder pnpm), genau wie ein Doppelklick im NPM-Explorer — bei einem Projekt, dem Sie noch nicht vertraut haben, fragt zuerst das Arbeitsbereichsvertrauen, der Lauf reiht sich beim ■ der Werkzeugleiste ein, und ein Entwicklungsserver, der eine Adresse ausgibt, lässt das ⇄-Zeichen aufleuchten. In einem Monorepo sind es die Skripte, die der NPM-Explorer zeigt. Ein Repository mit `.vscode/tasks.json` listet seine Aufgaben genauso — *Aufgabe ausführen: build — make all* —, und Eingabe führt die Aufgabe hinter derselben Vertrauensfrage aus, im Fenster Output und unter dem ■ der Werkzeugleiste; eine Shell-Aufgabe läuft in der Shell, die VS Code verwenden würde (Ihre `$SHELL`, unter macOS eine Login-Shell; unter Windows PowerShell), oder in der, die ihr `options.shell` nennt; die Aufgaben, von denen sie per `dependsOn` abhängt, laufen zuerst, `${file}` ist die Datei im Editor, und eine `${input:…}`-Frage wird gestellt, bevor irgendetwas startet; eine Aufgabe, die einen Wert braucht, den nur VS Code liefern kann, sagt das in der Statuszeile, statt zu laufen. Der `problemMatcher` einer Aufgabe macht aus ihrer Ausgabe Probleme in der Aufgabenliste und Wellenlinien im Editor, und eine Aufgabe oder Debug-Konfiguration, die von einem Watcher im Hintergrund (`tsc -w`) abhängt, startet, sobald der Matcher des Watchers meldet, dass ein Durchlauf abgeschlossen ist. Ein Dateiname, die Auswahl oder eine Antwort in der Befehlszeile einer Shell-Aufgabe wird für diese Shell gequotet. Die `.vscode/launch.json` des Repositorys listet ihre Konfigurationen daneben — *Debuggen: Launch Program — ${workspaceFolder}/server.js* —, und Eingabe startet nach derselben Vertrauensfrage den Haltepunkt-Debugger für diese Konfiguration. Beide Listen stehen auch in den Menüs: **Ausführen ▸ Aufgabe ausführen…** und **Debuggen ▸ Debugging starten…**.

**In Projekten suchen (⇧⌘F) durchsucht Ihren Code, nicht das, was das Repository ignoriert.** In einem Git-Repository überspringt die Suche alles, was die eigenen `.gitignore`-Dateien des Repositorys (die im Wurzelverzeichnis und alle verschachtelten) und `.git/info/exclude` ignorieren, dazu `.git` selbst — die Suche nach einem Funktionsnamen findet also `src/`, nicht die Kopien in `node_modules` und `dist/`, die die `.gitignore` der Vorlagen aufführt. Sie geht nie über das hinaus, was Git ignoriert: Ein Ordner, den Ihr Repository verfolgt, wird durchsucht, wie auch immer er heißt. Außerhalb eines Repositorys überspringt sie außerdem die Build- und Paketordner, die jeder Durchlauf des Produkts überspringt (`node_modules`, `dist`, `build`, `out`, `target`, `coverage`, `.next`, `.nuxt`, `.svelte-kit`, `.angular`, `.venv`, `__pycache__`). Die Ordner bleiben im Projektbaum; nur die Suche geht an ihnen vorbei. Um sie trotzdem zu durchsuchen, aktivieren Sie **In generierten Quellen suchen** im Dialog „In Projekten suchen“ (die Einstellung bleibt, bis Sie sie wieder deaktivieren); In Projekten ersetzen bietet dieses Kästchen nicht an und schreibt nie um, was das Repository ignoriert. Ihre globale Git-Ausschlussdatei wird nicht gelesen; ein Pfad, den nur sie ignoriert, wird also durchsucht.

### Die Statuszeile sagt, was lebt

Neben dem Server-Zeichen stehen das angepeilte Projekt mit seiner Werkzeugkette und der Git-Zweig samt der Zahl geänderter Dateien. All das wird von der Platte oder aus Aufzeichnungen gelesen, die das Produkt ohnehin führt — Hinsehen kostet keine Prozesse. Solange irgendetwas, das die IDE prüft, ein Problem hat, zeigt eine Zahl **✕ 2 ⚠ 1** die Fehler und Warnungen aller Sprachserver und Werkzeuge; ein Klick darauf öffnet die Aufgabenliste.

### Der Arbeitsplatz

Das ist der Heimathafen: das laufende Projekt, offene und zuletzt benutzte Dateien, zuletzt benutzte Projekte und ein Starter für jede Oberfläche. Solange etwas läuft, führt der Abschnitt **LÄUFT** die Seite an — jeder Befehl, den das Produkt für Sie gestartet hat, mit seiner Adresse, sofern er eine genannt hat, und seit wann er läuft, dazu jeder Server, den ein Rack-Gerät bedient. Jede Zeile trägt echte Knöpfe **Öffnen** und **Anhalten**, mit Tastatur und Screenreader erreichbar, sodass ein einzelner Lauf angehalten werden kann, ohne die übrigen mitzunehmen. Jeder Titel auf dem Arbeitsplatz ist ein echter Knopf: Tab kommt hin, Eingabe öffnet. ⌘I erreicht dieselben Läufe: tippen Sie „anhalten“, und Eingabe hält genau diesen an. Was Sie selbst angehalten haben, liest sich überall dort *angehalten*, wo sein Ausgang berichtet wird — nie als Fehlschlag.

### Die Tastenkürzel von Emacs (und Eclipse und IntelliJ)

Extras ▸ Optionen ▸ Tastaturbelegung (unter macOS NMOX Studio ▸ Einstellungen… ▸ Tastaturbelegung) wechselt das ganze Profil: die Bewegungs- und Ausschneidekürzel von Emacs in jedem Editor, oder die Sätze von Eclipse und IDEA, wenn dort Ihr Muskelgedächtnis liegt. Jedes NMOX-Kürzel (die ⌥⌘-Fensterfamilie, ⌘P für Gehe zu Datei, ⌥⌘E für Emmet, die Kürzel aus VS Code) ist in allen fünf Profilen eingetragen, ein Profilwechsel kostet Sie also nie die Studio-Kürzel. Eine Ausnahme ist gewollt: Im Eclipse-Profil bleibt ⇧⌘E das eigene *Switch to Editor* von Eclipse, weil jemand, der Eclipse gewählt hat, genau das erwartet.

**Das Tastaturbelegungsprofil VS Code:** Wählen Sie **VS Code** unter demselben Tastaturbelegung ▸ Profile, oder tippen Sie *VS Code-Tastaturbelegung verwenden* in die Schnellsuche, und die eigenen Kürzel von VS Code gewinnen überall dort, wo dieses Produkt die Aktion hat: F5 startet oder setzt das Debugging fort, und ⌘P öffnet eine Datei, während ein Kürzel, dem hier nichts entspricht, ⌘B zum Beispiel, unbelegt bleibt. Auch in diesem Profil behält jede NMOX-Aktion ein Kürzel.

<a id="10-the-safety-nets-things-you-dont-have-to-do-anything-for"></a>
## 10. Die Sicherheitsnetze (wofür Sie nichts tun müssen)

### Die Auferstehung der Sitzung

Das Rack macht alle paar Sekunden eine Aufnahme dessen, was läuft. Ein erzwungenes Beenden, ein Absturz, ein `kill -9` — beim nächsten Start bietet Ihnen eine Meldung an, genau die verlorene Sitzung mit einem Klick wieder aufzunehmen.

### Die Waisen-Garantie

Das Beenden der IDE tötet jeden Prozess, den sie gestartet hat — Entwicklungsserver, REPLs, Ketten, Wächter —, erst TERM, dann KILL, wenn sie sich sträuben, Nachkommen eingeschlossen.

### BLACKBOX und SONAR

Setzen Sie **BLACKBOX** in Ihr Rack, und Sie haben einen Flugschreiber: jeden Start und jedes Ende, mit Dauern, Verläufen und dem, was sich seit dem letzten grünen Bau geändert hat. Was Sie selbst angehalten haben, liest sich ANGEHALTEN — weder grün noch Fehlschlag, und nie das, was KVASIR erklären soll. **SONAR** zeigt, wer Ihre Ports besetzt, abgeglichen mit Docker, und wirft den Besetzer auf 3000 mit einem Klick hinaus.

### Dateien, die nie überschrieben werden

Die vier Arbeitsdateien der Studios (`.nmoxapi.json`, `.nmoxdb.json`, `.nmoxweb3.json`, `.nmoxinfra.json`) laden neu, wenn Sie sie außerhalb der IDE ändern — haben Sie aber ungesicherte Änderungen, werden Sie gefragt und nie überschrieben. Eine beschädigte Datei wird als `.bak` beiseitegelegt und gemeldet, nie stillschweigend ersetzt.

### TypeScript ohne Bauschritt

Ein Projekt, dessen Einstieg `index.ts`, `main.ts` oder `src/index.ts` heißt, läuft aus IGNITION mit Nodes eigenem Entfernen der Typen (`--experimental-strip-types`, ab Node 22.6; Vorgabe seit 23.6 und 22.18 LTS). Die Weigerung eines älteren Node wird in den Satz übersetzt, der diese Untergrenze benennt.

### Ihre Sprache

NMOX Studio spricht fünfzehn Sprachen: English, Español, Français, Deutsch, Русский, Українська, Polski, Português (Brasil), Bahasa Indonesia, Filipino, Tiếng Việt, 简体中文, हिन्दी, עברית und العربية. Wählen Sie Ihre unter **Optionen ▸ Allgemein ▸ Sprache** — jede steht in ihrem eigenen Namen, damit Sie Ihre immer finden. Die Wahl wird in Ihre Starteinstellungen geschrieben (`etc/nmoxstudio.conf`, als `--locale`-Argument) und greift auch sofort. Es wechseln: Menüs, Dialoge, Kurzhinweise, Statuszeilen, der Willkommensschirm und die Optionen. Es bleibt: das Vokabular der Rack-Frontplatten (GO, STOP, EXPLAIN — Gerätebeschriftungen wie an einem Synthesizer) sowie die tieferen Dialoge der Plattform, für die es noch keine Übersetzung gibt. Vielleicht müssen Sie nie wählen: eine frische Installation spricht schon die Sprache Ihres Systems, und auch aus einem Land, das wir nie genannt haben — Taiwan, Singapur, Portugal und Québec landen in ihrer Sprache statt im Englischen, weil die Kataloge nach einer Sprache benannt sind und nie nach einem Land.

### Die tägliche Prüfung auf Aktualisierungen

Leise, einmal am Tag: Gibt es eine neuere Ausgabe, führt Sie eine Meldung in die Modulverwaltung auf deren Aktualisierungsreiter, wo das Aktualisierungszentrum die neuen Module an Ort und Stelle einspielt. Abschalten unter Optionen ▸ Allgemein.

<a id="11-learning-spaces"></a>
## 11. Lernräume

### Ihre Arbeit prüfen

Manche Räume tragen Prüfpunkte: wählen Sie einen davon, und **Datei ▸ Arbeit prüfen** prüft die Übungen wirklich — was die Dateien behaupten, wird in reinem Java geprüft, samt der *Abwesenheits*-Prüfungen, mit denen sich „Sie haben die Überschrift geändert“ überhaupt prüfen lässt: der ursprüngliche Text des Beispiels muss verschwunden sein. Was die Befehle behaupten, geht durch die Werkzeugkette des Raums selbst. Jedes ✗ antwortet mit dem eigenen Hinweis des Raums, und bei Fehlschlägen bietet der Bericht **Mit KVASIR erklären…** an: die gescheiterten Punkte und, bei einer Dateiprüfung, Ihre eigene Datei, begrenzt und unter einer Einwilligung, die genau benennt, was hinausgeht. Die Antwort liest sich wie ein Tutor: was zu ändern ist, und dann noch einmal prüfen.

### Ihre eigenen Anleitungen

Legen Sie eine `*.json`-Datei in `~/.nmox/learn-catalog.d/`, und sie tritt der Auswahl bei, mit demselben Schema wie die mitgelieferten; ein gleicher `slug` ersetzt einen davon. Sie unterrichten? Schreiben Sie, indem Sie bauen: Machen Sie die Übung zu einem gewöhnlichen Projekt, und **Datei ▸ Als Lernraum exportieren…** erzeugt diese Datei für Sie — die Beispieldateien, Ihre `TUTORIAL.md`, den Starter und Ihre Prüfpunkte —, geprüft am Parser der Auswahl selbst, bevor sie geschrieben wird, damit das, was Sie Ihren Lernenden geben, genau das ist, was ihre Auswahl lädt.

### Der Katalog

*Neuer Lernraum…* bietet 93 mitgelieferte Anleitungen — Sprachen, Rahmenwerke und Bibliotheken. Jede erzeugt ein kleines Beispielprojekt, eine begleitete Anleitung und ein Rack, in dem schon ein **echter Interpreter** hängt: Sie tippen ins Rack, und ein lebendiger Interpreter antwortet. Der ENGINE-Knopf wählt unter 37 Interpretern; fehlt einer, holt ihn der INSTALL-Knopf gleich dort, mit dem Fortschritt auf dem Schirm. Die Räume wohnen in `~/.nmox/learn`, abseits Ihrer richtigen Arbeit.

### Erste Schritte, auf dem Willkommensschirm

Eine vierte Spalte listet die sechs ersten Handgriffe — ein Projekt öffnen, etwas im Rack laufen lassen, einen Server hochkommen sehen, KVASIR nach Code fragen, einen Lernraum ausprobieren, einen Agenten auf die IDE richten — und hakt jeden aus Aufzeichnungen ab, die das Produkt ohnehin führt. Jede Zeile ist eine Tür: ein Klick öffnet das Fenster oder die Aktion. Ein Haken verschwindet nie wieder; die Spalte geht, wenn alle sechs stehen oder Sie **Diese Liste ausblenden** drücken.

### Die drei Antworten des Hilfemenüs

**Neuerungen…** zeigt die Anmerkungen zu der Ausgabe, die Sie fahren, im Bau mitgeliefert; beim ersten Start nach einer Aktualisierung öffnen sie sich von selbst mit dem, was Ihre Installation noch nicht gesehen hat. **Problem melden…** setzt einen Bericht aus Ihrer Umgebung und den letzten vierzig Zeilen des Protokolls zusammen, schon geschwärzt — Ihr Heimverzeichnis wird `~`, Ihr Anmeldename `<user>`, alles, was nach einem Geheimnis aussieht, `[redacted]` —; Sie bearbeiten ihn, dann füllt **Auf GitHub öffnen** ein Ticket vor, das Sie selbst absenden, oder Sie kopieren ihn. Das Produkt schickt nie etwas von sich aus. **Tastenkürzel…** listet jedes NMOX-Kürzel Ihres aktiven Profils, gelesen aus der laufenden Belegung, sodass es nicht von dem abweichen kann, was die Menüs tun. **Frage stellen…** öffnet die Fragenseite des Projekts in Ihrem Browser; die Anwendung selbst sendet nichts.

<a id="12-when-somethings-wrong"></a>
## 12. Wenn etwas nicht stimmt

### Der Environment Doctor

Im Menü Extras prüft er 66 äußere Werkzeuge im Betrieb — node, npm, docker, forge, composer, gopls… — und zeigt die gefundene Fassung sowie den Installationsbefehl für alles, was fehlt.

### Mauern mit Tür

Fehlt ein Sprachserver oder ein Werkzeug, sagt Ihnen die IDE, welchen Befehl Sie ausführen sollen, oder bietet an, ihn auszuführen; nie ein blanker Fehlschlag. TypeScript 7 liefert keinen tsserver, also startet der Editor den eigenen Sprachserver von TypeScript 7 (`tsc --lsp`): Ihren eigenen sofort, den eines Projekts, sobald Sie dem Projekt vertrauen. TypeScript 5 und 6 werden wie bisher bedient. Ist ein Port belegt, benennt der Fehler den Prozess, der sich daraufgesetzt hat, und SONAR wirft ihn hinaus.

### Ein GO, das nichts tut

Sehen Sie auf seinen Schirm: Geräte erklären sich mit Worten, und der Kurzhinweis am GO-Knopf zeigt genau den Befehl, den er ausführen würde, damit Sie ihn im Terminal versuchen können.

### Die Anwendung öffnet ins Leere (macOS)

Kein Fenster, kein Fehler, beim ersten Start nach der Installation: bei einem signierten Build sollte das nicht passieren. Falls doch, ist die Kopie beschädigt oder wurde nach dem Download verändert — prüfen Sie mit `codesign --verify --deep --strict "/Applications/NMOX Studio.app"` und laden Sie sie neu, wenn das fehlschlägt. Die Protokolle liegen unter `~/Library/Application Support/nmoxstudio/…/var/log/`, falls Sie ein Ticket aufmachen müssen.

<a id="appendix-the-files-nmox-studio-writes-and-what-to-commit"></a>
## Anhang: die Dateien, die NMOX Studio schreibt (und was davon ins Repository gehört)

Alles, was die IDE zu einem Projekt aufbewahrt, ist eine lesbare JSON-Datei in der Projektwurzel, gemacht zum Teilen mit Ihrem Team.

| Datei | Was darin steht | Einchecken? |
|---|---|---|
| `.nmoxapi.json` | Sammlungen, Anfragen, Umgebungen und Tests des API-Studios | **Ja** — Ihr Gegenüber bekommt Ihren ganzen Arbeitsstand |
| `.nmoxdb.json` | Verbindungen, gespeicherte Abfragen und Verlauf | **Ja** — Passwörter stehen *nie* darin (sondern im Schlüsselbund) |
| `.nmoxweb3.json` | Netze und Adressbuch des Vertrags-Studios | **Ja** — geheime URLs stehen *nie* darin (sondern im Schlüsselbund) |
| `.nmoxinfra.json` | Die Infrastruktur-Leinwand: Knoten, Verdrahtung, Eigenschaften | **Ja** — Zugriffsmarken stehen *nie* darin (sondern im Schlüsselbund) |
| `.nmoxtasks.json` | Die Aufgabentafel: Spalten, Karten, Grenzen | **Ja** — das Team teilt eine Tafel; ignorieren Sie sie, wenn sie persönlich bleiben soll |
| `.gas-snapshot` | Foundrys Gas-Bezugswerte (GOVERNOR wacht darüber) | **Ja** — so werden Gas-Rückschritte in der Durchsicht gefunden |
| `.env` | Ihre Umgebungsvariablen | **Nein** — genau dafür gibt es `.env` |
| `*.bak` | Eine Arbeitsdatei, die sich nicht lesen ließ, für Sie aufbewahrt | Nein — holen Sie sich heraus, was Sie brauchen, dann löschen |

Ändern Sie eine der vier `.nmox*.json`-Dateien außerhalb der IDE, oder holen Sie die Änderungen einer Kollegin, und das zugehörige Studio lädt von selbst neu — es sei denn, Sie haben dort ungesicherte Änderungen, dann fragt es vorher.

Außerhalb des Projekts: `~/NMOX` ist der voreingestellte Arbeitsplatz, Versuche wohnen in `~/.nmox/experiments`, Lernräume in `~/.nmox/learn`, und der Zustand der IDE selbst — Fensteranordnung, Rack-Patches, Einstellungen — im Benutzerverzeichnis der Plattform.
