# 教程：在你自己的电脑上运行模型

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · **简体中文** · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR 可以用在这台电脑上运行的模型作答。你的代码留在这里，不需要账户，也不需要密钥。最久的一步是下载。

## 1. 启动一个带模型的服务器

Ollama 是最短的路。从 <https://ollama.com/download> 安装它，然后在终端中输入：

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**你会看到：**第一列中的模型名称。之后要原样使用它。这个模型需要下载 4.7 GB；Ollama 库中其他能对话的模型也可以。

| 服务器 | 如何启动 | 给 KVASIR 的地址 |
|---|---|---|
| Ollama | 它的应用，或 `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | 它的 **Developer** 标签页上的 **Start server** 开关 | `http://localhost:1234/v1` |

llama.cpp 那一行会下载一个很小的模型。它能说明连接可用，但对写代码没有帮助。

## 2. 告诉 KVASIR

1. 选择几行代码，点击右键，选择 **就所选内容询问 KVASIR…**。现在什么都还没设置，KVASIR 会这样告诉你。按 **设置 KVASIR…**。如果 KVASIR 已在使用其他 AI，请改在设置页 **机架与云** 上按 **API 密钥…**。
2. 选择 **Your own model (OpenAI-compatible)**，输入表格中的地址。在 **快速所用模型** 中输入第一步里的名称。
3. 按 **测试连接**。
4. 按“确定”。

**你会看到：***位于 localhost:11434 的服务器以模型 qwen2.5-coder:7b 作答。*

## 3. 提问

就所选的代码行输入一个问题。第一次时，KVASIR 会说明发送什么、发往哪个地址，并征求同意。之后回答就会出现，你可以继续提问。

运行失败时，机架中的 KVASIR 设备会用同一个模型作答：按 **EXPLAIN**。

## 如果没有回答

| 你看到的 | 它的意思 |
|---|---|
| *没有程序在 localhost:11434 上监听。您的模型服务器在运行吗？* | 服务器没有运行，或在另一个端口上监听。 |
| 服务器不认识这个模型 | 名称与服务器列出的不一样。 |
| 按**测试连接**后等得太久 | 测试只等 30 秒，大模型加载可能更久。按 OK 直接提问：提问会等五分钟。 |
| 很久没有动静 | 第一次回答要加载模型。KVASIR 会等五分钟。 |

每天夜里，产品自己的测试都会向真正的 Ollama 和真正的 llama.cpp 服务器请求回答。LM Studio 在其文档中描述了同样的接口；KVASIR 还没有与它一起运行过。
