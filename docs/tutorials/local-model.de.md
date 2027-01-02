# Tutorial: Ein Modell auf Ihrem eigenen Computer

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · **Deutsch** · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR kann mit einem Modell antworten, das auf diesem Computer läuft. Ihr Code bleibt
hier, und Sie brauchen weder Konto noch Schlüssel. Am längsten dauert der Download.

## 1. Einen Server mit einem Modell starten

Ollama ist der kürzeste Weg. Installieren Sie es von <https://ollama.com/download> und
geben Sie in einem Terminal ein:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Zu sehen:** der Name des Modells in der ersten Spalte. Sie brauchen ihn genau so, wie er
dort steht. Dieses Modell ist ein Download von 4,7 GB; jedes andere aus Ollamas
Bibliothek, das chatten kann, geht auch.

| Server | So wird er gestartet | Adresse für KVASIR |
|---|---|---|
| Ollama | seine App oder `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | der Schalter **Start server** auf seinem Tab **Developer** | `http://localhost:1234/v1` |

Die Zeile für llama.cpp holt ein sehr kleines Modell. Es zeigt, dass die Verbindung
steht, und hilft bei Code nicht.

## 2. KVASIR davon erzählen

1. Wählen Sie ein paar Zeilen Code aus, klicken Sie rechts und wählen Sie **KVASIR zur Auswahl fragen…**. Es ist noch nichts eingerichtet, und KVASIR sagt das. Klicken Sie auf **KVASIR einrichten…**. Nutzt KVASIR schon eine andere KI, klicken Sie stattdessen auf der Einstellungsseite **Rack & Cloud** auf **API-Schlüssel…**.
2. Wählen Sie **Your own model (OpenAI-compatible)** und geben Sie die Adresse aus der Tabelle ein. Unter **Modell für Fast** geben Sie den Namen aus dem ersten Schritt ein.
3. Klicken Sie auf **Verbindung testen**.
4. Klicken Sie auf OK.

**Zu sehen:** *Der Server unter localhost:11434 hat als Modell qwen2.5-coder:7b geantwortet.*

## 3. Fragen

Geben Sie eine Frage zu den ausgewählten Zeilen ein. Beim ersten Mal sagt KVASIR, was es
an welche Adresse sendet, und fragt. Danach kommt die Antwort, und Sie können weiterfragen.

Schlägt ein Lauf fehl, antwortet das KVASIR-Gerät im Rack mit demselben Modell:
Drücken Sie **EXPLAIN**.

## Wenn keine Antwort kommt

| Was Sie sehen | Was es bedeutet |
|---|---|
| *Unter localhost:11434 lauscht nichts. Läuft Ihr Modellserver?* | Der Server läuft nicht oder lauscht an einem anderen Port. |
| Der Server kennt das Modell nicht | Der Name ist nicht der, den der Server auflistet. |
| Zeitüberschreitung nach **Verbindung testen** | Der Test wartet 30 Sekunden, und ein großes Modell kann länger laden. Klicken Sie auf OK und fragen Sie: Eine Frage wartet fünf Minuten. |
| Lange Zeit nichts | Die erste Antwort lädt das Modell. KVASIR wartet fünf Minuten. |

Jede Nacht bitten die Tests des Produkts ein echtes Ollama und einen echten
llama.cpp-Server um eine Antwort. LM Studio beschreibt dieselbe Schnittstelle in seiner
Dokumentation; mit ihm wurde KVASIR noch nicht ausprobiert.
