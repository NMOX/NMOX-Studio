# Szybki start: pięć minut do działającego projektu

<!-- languages -->
[English](quickstart.md) · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · **Polski** · [Português (Brasil)](quickstart.pt.md) · [Bahasa Indonesia](quickstart.id.md) · [Filipino](quickstart.tl.md) · [Tiếng Việt](quickstart.vi.md) · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

Ta strona uruchamia jeden z twoich własnych projektów w NMOX Studio. Omawia
tylko to, czego do tego potrzebujesz. Pełnym podręcznikiem jest
[Podręcznik użytkownika](user-guide.pl.md). Jeśli używasz VS Code, przeczytaj
potem [Przesiadkę z VS Code](coming-from-vscode.pl.md).

<a id="1-install-one-minute"></a>
## 1. Instalacja (minuta)

**macOS, z Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew raz pyta, czy ufasz temu caskowi: odpowiedz `y`. Przy
aktualizacjach nie zapyta ponownie.

**macOS, Windows, Linux, bez Homebrew:** pobierz najnowsze wydanie dla
swojego systemu ze
[strony wydań](https://github.com/NMOX/NMOX-Studio/releases/latest):

| System | Plik | Potem |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Przeciągnij aplikację do Aplikacji (Applications). |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Uruchom instalator. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Inny Linux | `NMOX-Studio-<version>-linux.tar.gz` | Rozpakuj i uruchom `bin/nmoxstudio`. |

Każdy z tych plików zawiera własne środowisko uruchomieniowe Javy, więc
niczego więcej nie trzeba instalować. Tylko przenośne archiwum zip
wymaga Javy 21 lub nowszej już zainstalowanej na komputerze. Twoje
projekty nadal potrzebują własnych narzędzi: projekt w JavaScripcie
potrzebuje Node i npm. Zwykła strona z HTML, CSS i JavaScriptu nie
potrzebuje żadnego z nich.

Plik dla macOS jest zbudowany dla Apple silicon, plik dla Windows dla x64,
a pliki dla Linuksa dla x86-64. Na każdym innym procesorze użyj przenośnego
archiwum zip i własnej Javy 21 lub nowszej. Rozmiary, pamięć i to, co
aplikacja wysyła przez sieć, opisują [pytania, które padają
najpierw](faq.md), po angielsku.

W macOS aplikacja jest notaryzowana przez Apple. Przy pierwszym otwarciu
macOS pyta, czy otworzyć aplikację pobraną z internetu: kliknij **Otwórz**.

W Windows instalator nie jest jeszcze podpisany, więc za pierwszym razem
SmartScreen pisze, że system Windows ochronił komputer (*Windows protected
your PC*). Kliknij **Więcej informacji** (More info), a potem **Uruchom
mimo to** (Run anyway).

<a id="2-open-your-project-one-minute"></a>
## 2. Otwórz swój projekt (minuta)

Uruchom **NMOX Studio**. Otwiera trzy karty: **Witamy**, **Stojak zadań**
i **Przeglądarka**.

Aby otworzyć projekt, wybierz **Plik ▸ Otwórz katalog…** (⌥⌘O w macOS,
Ctrl+Alt+O w Windows i Linuksie) i wskaż jego katalog. Możesz to zrobić też
z terminala, tak jak z `code .`:

```bash
cd ~/code/my-app
nmox .
```

Polecenie wraca od razu. Jeśli NMOX Studio już działa, dostaje katalog;
jeśli nie, uruchamia się. Homebrew, instalator Windows i pakiety dla Linuksa
dodają `nmox` do PATH. Przy instalacji z DMG zobacz
[jak dodać `nmox` do PATH](user-guide.pl.md#2-first-launch).

Katalog jest projektem, jeśli ma `package.json`, `Cargo.toml`, `go.mod`,
`pom.xml`, `composer.json`, `pyproject.toml` albo jeden z 57 innych plików
projektu. Katalog ze zwykłymi plikami HTML też się liczy.

Po otwarciu projektu dzieją się trzy rzeczy:

- **Studio projektu** po lewej pokazuje twoje pliki.
- Pasek stanu na dole pokazuje gałąź git. Liczba zmienionych plików dołącza
  do niej, gdy katalog jest zaufany, bo policzenie ich uruchamia git.
- **Stojak zadań** jest przygotowany pod rodzaj projektu. Projekt Vite
  dostaje konsolę Vite, projekt Cargo dostaje tory uruchamiania,
  debugowania i testów, i tak dalej. Katalog, który nie jest jeszcze
  projektem, ale zawiera jeden skrypt — `hello.py`, `app.js`, `main.go` —
  dostaje urządzenie **SOLDER** ustawione na uruchomienie tego pliku:
  otwórz kartę **Stojak zadań** i naciśnij **GO**.

Jeśli katalog jest repozytorium git, któremu jeszcze nie ufasz,
powiadomienie mówi, co na to czeka: liczba zmienionych plików oraz
podpowiedzi po najechaniu, uzupełnianie i przejście do definicji dla
języków, których serwery uruchamiają kod projektu. Kliknij powiadomienie,
żeby zdecydować.

Podpowiedzi po najechaniu, uzupełnianie i przejście do definicji pochodzą z
serwerów językowych. Serwer dla TypeScriptu i JavaScriptu jest w
instalatorach dla systemów macOS, Windows i Linux: plik `.ts` albo `.js` ma
to wszystko od pierwszego otwarcia, bez instalowania czegokolwiek. Projekt,
w którym zainstalowano TypeScript 7, używa własnego kompilatora, gdy tylko
mu zaufasz.

Jeśli w projekcie zainstalowano TypeScript 5 albo 6, dołączony serwer daje
podpowiedzi i uzupełnianie, a powiadomienie wymienia
`typescript-language-server` od reszty: błędów wersji, której używa twój
projekt. Kliknięcie instaluje go przez npm, razem z serwerem ESLint, jeśli
projekt ma konfigurację ESLint. (Bez npm w twoim PATH kliknięcie kopiuje
polecenie.) Otwarte pliki dostają swoją inteligencję, gdy instalacja się
skończy; nie trzeba ich otwierać ponownie. Przenośny zip nie zawiera
TypeScriptu: tam powiadomienie proponuje zainstalowanie tego, czego brakuje.

<a id="3-run-it-one-minute"></a>
## 3. Uruchom go (minuta)

Naciśnij **▶** na pasku narzędzi albo F6. Projekt uruchamia się tak, jak
uruchamiają go jego narzędzia: skrypt `dev`, `start` albo `serve`
z `package.json`, `cargo run`, `go run`. Używany jest własny menedżer
pakietów projektu: npm, pnpm albo yarn, a dla projektu Bun — bun.

NMOX Studio pyta, czy ufasz katalogowi, gdy klikasz to powiadomienie albo
gdy pierwszy raz coś w nim uruchamiasz. Projekt, któremu nie zaufano, nie
uruchamia żadnego własnego kodu: ani skryptów, ani budowania, ani testów, a
także ani gita, ani serwera językowego, bo oba uruchamiają to, co wskaże
projekt. Dla własnego kodu kliknij **Zaufaj obszarowi roboczemu**.

Jeśli twój projekt jest serwerem deweloperskim, jego adres pojawia się na
pasku stanu obok symbolu **⇄**, a strona otwiera się na karcie
**Przeglądarka**. Zmień plik i zapisz, a strona się przeładuje.

Aby zatrzymać wszystko, co działa, naciśnij **■** obok ▶ albo ⌥⌘. (Option,
Command i kropka).

Jeśli nic się nie dzieje, zajrzyj do karty **Output** na dole. Wyjaśnia,
dlaczego uruchomienie nie mogło wystartować, na przykład że narzędzie nie
jest zainstalowane albo zależności nie są jeszcze zainstalowane, i proponuje
naprawę. **Narzędzia ▸ Diagnostyka środowiska…** wymienia każde narzędzie,
z którego może korzystać NMOX Studio, i pokazuje, które są zainstalowane.

<a id="4-find-anything-thirty-seconds"></a>
## 4. Znajdź cokolwiek (pół minuty)

Naciśnij **⌘I** (Ctrl+I w Windows i Linuksie) i pisz. Szybkie wyszukiwanie
znajduje pliki, akcje menu, symbole, urządzenia stojaka, działające serwery
i polecenia oraz skrypty z twojego `package.json`. Naciśnij Enter, aby
otworzyć albo uruchomić wynik.

Naciśnij **⌘P**, aby otworzyć plik po nazwie.

<a id="5-test-it-thirty-seconds"></a>
## 5. Przetestuj go (pół minuty)

Naciśnij **⌃F6** (Alt+F6 w Windows i Linuksie), aby uruchomić testy
projektu. Aby zobaczyć wszystkie testy projektu, zanim jakikolwiek
uruchomisz, otwórz okno **Testy** skrótem ⌥⌘2.

<a id="6-plug-a-cable-one-minute"></a>
## 6. Podłącz kabel (minuta)

Kabel sprawia, że jedno narzędzie uruchamia drugie. Tutaj testy
uruchamiają twój serwer.

1. Otwórz kartę **Stojak zadań**. Potrzebujesz dwóch urządzeń: **VERITAS**
   uruchamia testy, a **SURGE** serwer. Jeśli któregoś brakuje, kliknij je
   dwukrotnie na półce po lewej.
2. Naciśnij **Tab**. Stojak się odwraca i widać gniazda. Kliknij **OK** w
   VERITAS, a potem **RUN** w SURGE: to jest twój kabel.
3. Naciśnij **Tab** jeszcze raz, a potem **TEST** w VERITAS. Gdy testy
   przejdą, serwer się uruchomi. Gdy choć jeden zawiedzie, nie.

Nie masz projektu z testami? Sklonuj repozytorium NMOX Studio i otwórz
[`examples/demo-shop`](../examples/demo-shop/README.md): jego stojak jest
już okablowany, a jeden z testów celowo zawodzi.

<a id="if-you-have-no-project-handy"></a>
## Jeśli nie masz projektu pod ręką

- **Plik ▸ Nowy projekt…** tworzy prawdziwy projekt z szablonu (Angular,
  Vue, Svelte, React z Vite, czysty JavaScript, PHP, Elixir z Mix i inne).
  Tworzy pliki, zakłada repozytorium git i instaluje zależności.
- **Plik ▸ Nowa przestrzeń nauki…** otwiera kurs z przewodnikiem. *Twoja
  pierwsza strona internetowa* jest pierwsza na liście.

<a id="where-to-go-next"></a>
## Co dalej

- **[Stojak zadań](user-guide.pl.md#4-the-task-rack)**. Każde narzędzie,
  które uruchamiasz, jest urządzeniem na stojaku, a kable między
  urządzeniami łączą je w łańcuchy: na przykład uruchom testy za każdym
  razem, gdy budowanie się powiedzie.
- **[Edytor](user-guide.pl.md#5-the-editor)**. Emmet, próbki kolorów,
  debugowanie z pułapkami dla Node i Chrome oraz szablony Angulara.
- **[Studia](user-guide.pl.md#6-the-studios)**. Studio API, Studio baz
  danych, Studio kontraktów, Studio bloków oraz Tablica zadań.
- **[Słowniczek](glossary.pl.md)** wyjaśnia własne słowa produktu: stojak,
  patch, gniazdo, tor, celowanie, KVASIR.
