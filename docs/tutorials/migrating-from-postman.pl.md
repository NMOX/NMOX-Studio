# Samouczek: Przesiadka z Postmana (i z Insomnii, i z przeglądarki)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · **Polski** · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

Studio API czyta pliki, które już masz: kolekcję albo środowisko Postmana,
eksport Insomnii v4 (ze strukturą przestrzeni roboczej i przetłumaczonymi
`{{ _.templates }}`), przechwycenie HAR z narzędzi deweloperskich,
polecenie curl, plik `.http`, specyfikację OpenAPI.
To przejście prowadzi prawdziwy eksport z Postmana od początku do końca
i mówi wprost, co przechodzi, a co nie. Jedna rzecz, którą NMOX Studio
celowo robi inaczej: **poświadczenie, które import rozpozna, trafia do pęku
kluczy systemu, a nie do pliku, który wersjonujesz** — a wszystko, co nie
przeszło w całości, jest wypisane w raporcie z importu, który zostaje
otwarty, dopóki go nie zamkniesz.

![Studio API, dokąd trafiają importy: drzewo kolekcji, wysłane żądanie i jego ocena nagłówków bezpieczeństwa](../images/pl/api-studio.png)

## Zanim zaczniesz

[Zainstaluj NMOX Studio](../quickstart.pl.md#1-install-one-minute), jeśli
jeszcze tego nie zrobiłeś: minuta, w macOS, Windows albo Linuksie.

Wyeksportuj kolekcję z Postmana: kolekcja ▸ … ▸ Export ▸
**Collection v2.1**. (Eksport v1 zostanie odrzucony, a komunikat powie, jak
to naprawić — wyeksportuj ponownie jako v2.1.) Środowiska eksportuje się
osobno i importuje przez **Importuj… ▸ Środowisko Postman…** — zwykłe
wartości wchodzą, środowisko jest wybrane, gdy tylko się pojawi, importy
o tej samej nazwie scalają się, nie nadpisując tego, co już ustawiłeś,
a wartość oznaczona w Postmanie jako *secret* albo taka, której nazwa
wygląda na poświadczenie, staje się tajną zmienną: jej wartość trafia do
pęku kluczy systemu, a wersjonowany `.nmoxapi.json` zachowuje tylko nazwę.

## Kroki

1. **Najpierw otwórz repozytorium** ([jak](../quickstart.pl.md#2-open-your-project-one-minute)).
   Studio API trzyma swój obszar roboczy w jednym pliku, `.nmoxapi.json`,
   na samej górze otwartego projektu, więc podróżuje on razem
   z repozytorium. Gdy żaden projekt nie jest otwarty, tym plikiem jest
   `.nmoxapi.json` w twoim katalogu domowym — inny obszar roboczy niż ten,
   który widzisz po otwarciu projektu. Dlatego importuj po otwarciu
   repozytorium, nie przed.

2. **Otwórz Studio API** (⌥⌘8 w macOS, Ctrl+Alt+8 w Windows i Linuksie)
   i naciśnij **Importuj… ▸ Kolekcja Postman…**. Wskaż wyeksportowany plik
   `.json`.

3. **Przeczytaj raport z importu.** Jeśli coś nie przeszło w całości, okno
   dialogowe to wypisuje, po jednym wierszu na każdą rzecz, i zostaje,
   dopóki go nie zamkniesz; **Kopiuj** umieszcza listę w schowku.

4. **Sprawdź, co przyszło.** Foldery zachowują tożsamość jako nazwy
   „Folder / Żądanie”, bez względu na długość. `{{variables}}` z Postmana
   importują się *dosłownie* — to własna składnia Studia API. Zmienne
   kolekcji dołączają do aktywnego środowiska. Jeśli to środowisko nadaje
   już którejś z tych nazw inną wartość (nowy obszar roboczy zaczyna
   z `base_url` ustawionym na `http://localhost:3000`), nic nie zostaje
   nadpisane: zmienne kolekcji trafiają do własnego środowiska, nazwanego
   tak jak kolekcja i od razu wybranego, a raport o tym mówi. Zmienne
   ścieżki `:id` stają się `{{id}}`, z wartością, którą trzymał dla nich
   Postman.

5. **Zajrzyj na kartę Auth żądania, które miało token bearer.** Token *jest*
   — ale przyszedł przez pole Auth oparte na pęku kluczy, a nie jako wiersz
   nagłówka, niezależnie od tego, czy Postman trzymał go na swojej karcie
   Authorization, czy jako nagłówek `Authorization: Bearer …` albo
   `Basic …`. Tego tokenu nie ma w `.nmoxapi.json`. Klucza API też tam nie
   ma: uwierzytelnianie kluczem API z Postmana trafia jako wiersz nagłówka
   albo zapytania, który wysyła tajną zmienną, a sam klucz jest w pęku
   kluczy. Jeden rodzaj poświadczeń jednak zostaje w pliku, a raport go
   wymienia: nagłówek `Authorization` w schemacie innym niż Bearer i Basic
   zostaje zwykłym wierszem. Zmienna, której nazwa wygląda na poświadczenie
   (`api_key`, `authToken`), nie zostaje w pliku: staje się tajną zmienną,
   jej wartość jest w pęku kluczy, a w `.nmoxapi.json` tylko nazwa, i raport
   wypisuje także takie zmienne. Okno **Zmienne…** pokazuje je zamaskowane,
   z polem wyboru **Tajna** w każdym wierszu. Przeczytaj raport, zanim
   wrzucisz plik do repozytorium. Gdy żądanie po raz pierwszy miałoby wysłać
   tajną zmienną do jakiegoś hosta, Studio API pyta, czy to dla niej
   właściwe miejsce, i zapamiętuje odpowiedź „tak” dla tego hosta.

6. **Zajrzyj na kartę Testy.** Gotowe sprawdzenia Postmana — kod statusu
   to N, czas odpowiedzi jest poniżej N, nagłówek jest obecny, treść
   zawiera ciąg znaków — stają się tam wierszami i uruchamiają się przy
   każdym wysłaniu. Żaden inny skrypt nie jest uruchamiany: nie ma tu
   piaskownicy Postmana. Raport mówi, ile sprawdzeń przełożono, i
   wymienia każde żądanie, którego skryptu nie przełożono. Linia, która
   zachowuje prostą wartość z odpowiedzi dla kolejnych żądań, na
   przykład `pm.environment.set("token", json.token)`, staje się
   wierszem na karcie **Zachowaj**.

7. **Zaimportuj przechwycenie z przeglądarki.** Na karcie Network narzędzi
   deweloperskich wybierz „Save all as HAR”, potem
   **Importuj… ▸ Przechwycenie HAR…**. Importuje się tylko twój ruch
   XHR/fetch (zasoby strony zostają policzone na głos), ciasteczka sesji są
   odrzucane —
   przechwycone ciasteczko to poświadczenie — a nagrany `Authorization`
   albo przenosi się do pęku kluczy (Bearer/Basic), albo zostaje odrzucony
   i policzony (wszystko nieprzejrzyste).

8. **Wyślij jedno.** Wybierz zaimportowane żądanie i naciśnij **Wyślij**
   — i skoro już tam jesteś, przeczytaj ocenę nagłówków bezpieczeństwa na
   karcie Standardy. Aby skierować te same żądania na inny serwer,
   **Środowiska… ▸ Nowe środowisko…** dodaje środowisko, a selektor obok
   przełącza między nimi.

9. **W drugą stronę.** **Importuj… ▸ Eksportuj kolekcję do .http…**
   zapisuje całą kolekcję w dialekcie REST Client dla dowolnego edytora
   albo uruchamiacza CI. Uwierzytelniania celowo nie ma w pliku; każde
   żądanie z uwierzytelnianiem niesie komentarz, co trzeba dodać
   z powrotem.

## Czego się właśnie nauczyłeś

- Przesiadka to jedno menu: curl / `.http` / OpenAPI / Postman / Insomnia /
  HAR na wejściu, `.http` na wyjściu.
- Poświadczenie Bearer albo Basic trafia przy imporcie do pęku kluczy, tak
  samo jak wartość zmiennej, której nazwa wygląda na poświadczenie. Klucz
  API także staje się tajną zmienną. Nagłówek `Authorization` w dowolnym
  innym schemacie zostaje wierszem w `.nmoxapi.json`, a raport z importu go
  wymienia, więc decydujesz, zanim wrzucisz plik do repozytorium.
- OAuth 2 staje się jednym żądaniem, pierwszym w kolekcji, które loguje. Wyślij je raz, a żądania, które potrzebują jego tokenu, będą go wysyłać.
- Odrzucone, i powiedziane: każdy typ uwierzytelniania poza Bearer, Basic, kluczem API i OAuth 2;
  każdy skrypt wykraczający poza gotowe sprawdzenia i zachowywane wartości. Zapisane przykłady
  odpowiedzi i opisy się nie importują, a raport je liczy.
- Raport z importu wypisuje, co nie przeszło,
  i zostaje, dopóki go nie zamkniesz.
