# Tutorial: Isang modelo sa sarili mong computer

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · **Filipino** · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

Kayang sumagot ng KVASIR gamit ang modelong tumatakbo sa computer na ito. Nananatili rito ang
code mo, at hindi kailangan ng account o key. Ang pag-download ang pinakamatagal.

## 1. Magpatakbo ng server na may modelo

Ollama ang pinakamaikling daan. I-install ito mula sa <https://ollama.com/download>, saka i-type
sa terminal:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Makikita:** ang pangalan ng modelo sa unang column. Kailangan mo ito nang eksakto sa pagkakasulat
doon. 4.7 GB ang download na ito; puwede rin ang ibang modelo sa library ng Ollama na marunong
makipag-chat.

| Server | Paano patakbuhin | Address para sa KVASIR |
|---|---|---|
| Ollama | ang app nito, o `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | ang switch na **Start server** sa tab nitong **Developer** | `http://localhost:1234/v1` |

Napakaliit na modelo ang kinukuha ng linya ng llama.cpp. Ipinapakita nitong gumagana ang koneksyon
at hindi ito makakatulong sa code.

## 2. Sabihin sa KVASIR

1. Pumili ng ilang linya ng code, mag-right-click at piliin ang **Magtanong sa KVASIR Tungkol sa Napili…**. Wala pang naka-set up, at sasabihin iyon ng KVASIR. Pindutin ang **I-set Up ang KVASIR…**. Kung may ibang AI nang gamit ang KVASIR, pindutin ang **API Key…** sa settings page na **Rack at Cloud**.
2. Piliin ang **Your own model (OpenAI-compatible)** at i-type ang address mula sa talahanayan. Sa **Model para sa Mabilis**, i-type ang pangalan mula sa unang hakbang.
3. Pindutin ang **Subukan ang Koneksyon**.
4. Pindutin ang OK.

**Makikita:** *Sumagot ang server sa localhost:11434 bilang model na qwen2.5-coder:7b.*

## 3. Magtanong

Mag-type ng tanong tungkol sa mga napiling linya. Sa unang beses, sinasabi ng KVASIR kung ano ang
ipapadala nito at sa aling address, at humihingi ng pahintulot. Pagkatapos ay darating ang sagot, at puwede kang magpatuloy.

Kapag nabigo ang isang pagtakbo, ang KVASIR device sa rack ang sasagot gamit ang parehong modelo:
pindutin ang **EXPLAIN**.

## Kung walang dumarating na sagot

| Ang nakikita mo | Ang ibig sabihin |
|---|---|
| *Walang nakikinig sa localhost:11434. Tumatakbo ba ang iyong model server?* | Hindi tumatakbo ang server, o nakikinig ito sa ibang port. |
| Hindi kilala ng server ang modelo | Iba ang pangalan sa nakalista sa server. |
| Masyadong matagal pagkatapos ng **Subukan ang Koneksyon** | Naghihintay ang pagsubok ng 30 segundo, at mas matagal minsan ang pag-load ng malaking modelo. Pindutin ang OK at magtanong: limang minutong naghihintay ang tanong. |
| Matagal na walang nangyayari | Nilo-load ng unang sagot ang modelo. Limang minutong naghihintay ang KVASIR. |

Gabi-gabi, humihingi ng sagot ang mga test ng produkto sa totoong Ollama at totoong llama.cpp server.
Inilalarawan ng LM Studio ang parehong interface sa dokumentasyon nito; hindi pa napapatakbo ang
KVASIR dito.
