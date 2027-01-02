# Samouczek: Model na własnym komputerze

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · **Polski** · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR może odpowiadać z modelu, który działa na tym komputerze. Twój kod zostaje tutaj, a
konto i klucz nie są potrzebne. Najdłużej trwa pobieranie.

## 1. Uruchom serwer z modelem

Najkrótsza droga to Ollama. Zainstaluj ją z <https://ollama.com/download> i wpisz w
terminalu:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Zobaczysz:** nazwę modelu w pierwszej kolumnie. Będzie potrzebna dokładnie w tej postaci.
Ten model to pobranie 4,7 GB; nada się też każdy inny z biblioteki Ollamy, który potrafi
rozmawiać.

| Serwer | Jak go uruchomić | Adres dla KVASIR |
|---|---|---|
| Ollama | jego aplikacja albo `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | przełącznik **Start server** na jego karcie **Developer** | `http://localhost:1234/v1` |

Wiersz dla llama.cpp pobiera bardzo mały model. Pokazuje, że połączenie działa, ale w kodzie
nie pomoże.

## 2. Powiedz o tym KVASIR

1. Zaznacz kilka linii kodu, kliknij prawym przyciskiem i wybierz **Ask KVASIR: zapytaj o zaznaczenie…**. Nic nie jest jeszcze ustawione i KVASIR to powie. Naciśnij **Skonfiguruj KVASIR…**. Jeśli KVASIR używa już innej SI, naciśnij **Klucz API…** na stronie ustawień **Stojak i chmura**.
2. Wybierz **Your own model (OpenAI-compatible)** i wpisz adres z tabeli. W polu **Model dla trybu Szybko** wpisz nazwę z pierwszego kroku.
3. Naciśnij **Testuj połączenie**.
4. Naciśnij OK.

**Zobaczysz:** *Serwer pod adresem localhost:11434 odpowiedział jako model qwen2.5-coder:7b.*

## 3. Zapytaj

Wpisz pytanie o zaznaczone linie. Za pierwszym razem KVASIR mówi, co i na jaki adres wyśle, i
pyta o zgodę. Potem przychodzi odpowiedź i można pytać dalej.

Gdy uruchomienie padnie, urządzenie KVASIR w stojaku odpowiada z tego samego modelu:
naciśnij **EXPLAIN**.

## Jeśli odpowiedź nie przychodzi

| Co widzisz | Co to znaczy |
|---|---|
| *Pod adresem localhost:11434 nic nie nasłuchuje. Czy serwer modeli jest uruchomiony?* | Serwer nie działa albo nasłuchuje na innym porcie. |
| Serwer nie zna tego modelu | Nazwa różni się od tej, którą pokazuje serwer. |
| Zbyt długo po **Testuj połączenie** | Test czeka 30 sekund, a duży model może ładować się dłużej. Naciśnij OK i zapytaj: pytanie czeka pięć minut. |
| Długo nic się nie dzieje | Pierwsza odpowiedź ładuje model. KVASIR czeka pięć minut. |

Co noc testy produktu proszą o odpowiedź prawdziwą Ollamę i prawdziwy serwer llama.cpp.
LM Studio opisuje ten sam interfejs w swojej dokumentacji; KVASIR nie był z nim jeszcze
uruchamiany.
