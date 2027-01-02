# Tutorial: Um modelo no seu próprio computador

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · [Français](local-model.fr.md) · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · **Português (Brasil)** · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

O KVASIR pode responder com um modelo que roda neste computador. Seu código fica aqui, e você
não precisa de conta nem de chave. A etapa mais longa é o download.

## 1. Inicie um servidor com um modelo

O Ollama é o caminho mais curto. Instale-o a partir de <https://ollama.com/download> e digite
em um terminal:

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Você vê:** o nome do modelo na primeira coluna. Você vai precisar dele exatamente como está
lá. Este é um download de 4,7 GB; qualquer outro modelo da biblioteca do Ollama que saiba
conversar também serve.

| Servidor | Como iniciar | Endereço para o KVASIR |
|---|---|---|
| Ollama | o aplicativo dele, ou `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | a chave **Start server** na aba **Developer** dele | `http://localhost:1234/v1` |

A linha do llama.cpp baixa um modelo muito pequeno. Ele mostra que a conexão funciona e não
ajuda com código.

## 2. Conte ao KVASIR

1. Selecione algumas linhas de código, clique com o botão direito e escolha **Perguntar ao KVASIR sobre a seleção…**. Ainda não há nada configurado, e o KVASIR diz isso. Aperte **Configurar o KVASIR…**. Se o KVASIR já usa outra IA, aperte **Chave de API…** na página de configurações **Rack e nuvem**.
2. Escolha **Your own model (OpenAI-compatible)** e digite o endereço da tabela. Em **Modelo para Rápido**, digite o nome da primeira etapa.
3. Aperte **Testar conexão**.
4. Aperte OK.

**Você vê:** *O servidor em localhost:11434 respondeu como o modelo qwen2.5-coder:7b.*

## 3. Pergunte

Digite uma pergunta sobre as linhas selecionadas. Na primeira vez, o KVASIR diz o que envia e
para qual endereço, e pede permissão. Depois vem a resposta, e você pode continuar perguntando.

Quando uma execução falha, o dispositivo KVASIR do rack responde com o mesmo modelo: aperte
**EXPLAIN**.

## Se nenhuma resposta vier

| O que você vê | O que significa |
|---|---|
| *Não há nada escutando em localhost:11434. Seu servidor de modelos está em execução?* | O servidor não está em execução, ou escuta em outra porta. |
| O servidor não conhece o modelo | O nome é diferente do que o servidor lista. |
| Demorou demais depois de **Testar conexão** | O teste espera 30 segundos, e um modelo grande pode demorar mais para carregar. Aperte OK e pergunte: uma pergunta espera cinco minutos. |
| Nada por muito tempo | A primeira resposta carrega o modelo. O KVASIR espera cinco minutos. |

Toda noite, os testes do produto pedem uma resposta a um Ollama e a um servidor llama.cpp de
verdade. O LM Studio descreve a mesma interface na documentação dele; o KVASIR ainda não foi
testado com ele.
