# Tutorial: Un modelo en tu propio ordenador

<!-- languages -->
[English](local-model.md) · **Español** · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR puede responder con un modelo que se ejecuta en este ordenador. Tu código se
queda aquí, y no necesitas cuenta ni clave. El paso más largo es la descarga.

## 1. Inicia un servidor con un modelo

Ollama es el camino más corto. Instálalo desde <https://ollama.com/download> y
escribe en un terminal:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Verás:** el nombre del modelo en la primera columna. Lo necesitarás tal y como
aparece ahí. Este es una descarga de 4,7 GB; también sirve cualquier otro modelo de
la biblioteca de Ollama que sepa conversar.

| Servidor | Cómo se inicia | Dirección para KVASIR |
|---|---|---|
| Ollama | su aplicación, o `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | el interruptor **Start server** de su pestaña **Developer** | `http://localhost:1234/v1` |

La línea de llama.cpp descarga un modelo muy pequeño. Demuestra que la conexión
funciona y no ayuda con el código.

## 2. Díselo a KVASIR

1. Selecciona unas líneas de código, haz clic derecho y elige **Preguntar a KVASIR sobre la selección…**. Todavía no hay nada configurado, y KVASIR lo dice. Pulsa **Configurar KVASIR…**. Si KVASIR ya usa otra IA, pulsa **Clave de API…** en la página de ajustes **Rack y nube**.
2. Elige **Your own model (OpenAI-compatible)** y escribe la dirección de la tabla. En **Modelo para Rápido**, escribe el nombre del primer paso.
3. Pulsa **Probar conexión**.
4. Pulsa Aceptar.

**Verás:** *El servidor de localhost:11434 respondió como el modelo qwen2.5-coder:7b.*

## 3. Pregunta

Escribe una pregunta sobre las líneas seleccionadas. La primera vez, KVASIR dice qué
envía y a qué dirección, y pide permiso. Después llega la respuesta, y puedes seguir preguntando.

Cuando falla una ejecución, el dispositivo KVASIR del rack responde con el mismo
modelo: pulsa **EXPLAIN**.

## Si no llega ninguna respuesta

| Lo que ves | Lo que significa |
|---|---|
| *No hay nada escuchando en localhost:11434. ¿Está en marcha tu servidor de modelos?* | El servidor no está en marcha, o escucha en otro puerto. |
| El servidor no conoce el modelo | El nombre no es el que muestra el servidor. |
| Tardó demasiado después de **Probar conexión** | La prueba espera 30 segundos, y un modelo grande puede tardar más en cargarse. Pulsa OK y pregunta: una pregunta espera cinco minutos. |
| Nada durante mucho tiempo | La primera respuesta carga el modelo. KVASIR espera cinco minutos. |

Cada noche, las pruebas del producto piden una respuesta a un Ollama y a un servidor
llama.cpp de verdad. LM Studio describe la misma interfaz en su documentación; KVASIR
todavía no se ha probado con él.
