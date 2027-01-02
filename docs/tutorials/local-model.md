# Tutorial: A model on your own computer

<!-- languages -->
**English** · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR can answer from a model that runs on this computer. Your code stays
here, and you need no account and no key. The longest step is the download.

## 1. Start a server with a model

Ollama is the shortest way. Install it from <https://ollama.com/download>, then
type in a terminal:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**See:** the model's name in the first column. You will need it exactly as it
stands there. This one is a download of 4.7 GB; any other model of Ollama's
library that can chat does as well.

| Server | How it is started | Address for KVASIR |
|---|---|---|
| Ollama | its app, or `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | the switch **Start server** on its **Developer** tab | `http://localhost:1234/v1` |

The llama.cpp line fetches a very small model. It shows that the connection
works and is no help with code.

## 2. Tell KVASIR

1. Select a few lines of code, right-click and choose **Ask KVASIR About Selection…**. Nothing is set up yet, so KVASIR says so. Press **Set Up KVASIR…**. If KVASIR uses another AI already, press **API Key…** on the settings page **Rack & Cloud** instead.
2. Choose **Your own model (OpenAI-compatible)** and type the address from the table. Under **Model for Fast** type the name from the first step.
3. Press **Test Connection**.
4. Press OK.

**See:** *The server at localhost:11434 answered as the model qwen2.5-coder:7b.*

## 3. Ask

Type a question about the lines you selected. The first time, KVASIR says what it
sends and to which address, and asks. After that the answer comes, and you can go on asking.

When a run fails, the KVASIR device in the rack answers from the same model:
press **EXPLAIN**.

## If no answer comes

| What you see | What it means |
|---|---|
| *Nothing is listening at localhost:11434. Is your model server running?* | The server is not running, or it listens on another port. |
| The server does not know the model | The name differs from the one the server lists. |
| *took too long to answer* after **Test Connection** | The test waits 30 seconds, and a large model can take longer to load. Press OK and ask: a question waits five minutes. |
| Nothing for a long time | The first answer loads the model. KVASIR waits five minutes. |

Every night the product's own tests ask a real Ollama and a real llama.cpp server
for an answer. LM Studio describes the same interface in its documentation;
KVASIR has not been run against it yet.
