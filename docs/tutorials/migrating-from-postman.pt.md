# Tutorial: migrando do Postman (e do Insomnia, e do navegador)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · **Português (Brasil)** · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

O Estúdio de API lê os arquivos que você já tem: uma coleção ou um ambiente
do Postman, uma exportação v4 do Insomnia (a estrutura do workspace e os
`{{ _.templates }}` traduzidos), uma captura HAR das ferramentas de
desenvolvedor, um comando curl, um arquivo `.http`, uma especificação
OpenAPI.
Este passeio leva uma exportação real do Postman de ponta a ponta e diz
com todas as letras o que atravessa e o que não atravessa. A única coisa
que o NMOX Studio faz diferente de propósito: **uma credencial que a
importação reconhece vai para o chaveiro do sistema operacional, não para
um arquivo que você versiona** — e tudo o que não atravessou inteiro fica
listado em um relatório de importação que continua aberto até você
fechá-lo.

![O Estúdio de API, onde as importações chegam: a árvore de coleções, uma requisição enviada e a nota dos cabeçalhos de segurança dela](../images/pt/api-studio.png)

## Antes de começar

[Instale o NMOX Studio](../quickstart.pt.md#1-install-one-minute) se ainda
não instalou: um minuto, no macOS, no Windows ou no Linux.

Exporte a sua coleção no Postman: coleção ▸ … ▸ Export ▸
**Collection v2.1**. (Uma exportação v1 é recusada com a correção explicada
— exporte de novo como v2.1.) Os ambientes são exportados à parte e
importados por **Importar… ▸ Ambiente do Postman…** — os valores comuns
entram, o ambiente fica selecionado assim que chega, importações com o mesmo
nome se mesclam sem sobrescrever o que você já definiu, e um valor que o
Postman marca como *secret*, ou cujo nome parece uma credencial, vira uma
variável secreta: o valor vai para o chaveiro do seu sistema, e o
`.nmoxapi.json` versionável guarda só o nome.

## Passos

1. **Abra o seu repositório primeiro** ([como](../quickstart.pt.md#2-open-your-project-one-minute)).
   O Estúdio de API guarda o espaço de trabalho em um único arquivo,
   `.nmoxapi.json`, na raiz do projeto que está aberto, então ele viaja
   com o repositório. Sem nenhum projeto aberto, o arquivo é o
   `.nmoxapi.json` da sua pasta pessoal — um espaço de trabalho diferente
   do que você vê quando há um projeto aberto. Por isso, importe depois de
   abrir o repositório, não antes.

2. **Abra o Estúdio de API** (⌥⌘8 no macOS, Ctrl+Alt+8 no Windows e no
   Linux) e aperte **Importar… ▸ Coleção do Postman…**. Escolha o `.json`
   exportado.

3. **Leia o relatório de importação.** Se algo não atravessou inteiro, um
   diálogo lista tudo, uma linha para cada item, e fica ali até você
   fechá-lo; **Copiar** põe a lista na área de transferência.

4. **Confira o que chegou.** As pastas mantêm a identidade como nomes
   “Pasta / Requisição”, por mais longos que sejam. As `{{variables}}` do
   Postman entram *literalmente* — são a sintaxe do próprio Estúdio de
   API. As variáveis da coleção se juntam ao seu ambiente ativo. Se esse
   ambiente já dá um valor diferente a um desses nomes (um espaço de
   trabalho novo começa com `base_url` definido como
   `http://localhost:3000`), nada é sobrescrito: as variáveis da coleção
   vão para um ambiente próprio, com o nome da coleção e já selecionado, e
   o relatório diz isso. As variáveis de caminho `:id` viram `{{id}}`, com
   o valor que o Postman guardava para elas.

5. **Olhe a aba Auth de uma requisição que tinha um token bearer.** O token
   *está lá* — mas chegou pelo campo Auth guardado no chaveiro, não como uma
   linha de cabeçalho, quer o Postman o mantivesse na aba Authorization
   dele, quer em um cabeçalho `Authorization: Bearer …` ou `Basic …`. Esse
   token não está no `.nmoxapi.json`. Uma chave de API também não está: a
   autenticação por chave de API do Postman entra como uma linha de
   cabeçalho ou de consulta que envia uma variável secreta, e a chave em si
   fica no chaveiro. Um tipo de credencial ainda está no arquivo, e o
   relatório o nomeia: um cabeçalho `Authorization` em um esquema que não
   seja Bearer nem Basic continua como uma linha comum. Uma variável cujo
   nome parece uma credencial (`api_key`, `authToken`) não fica no arquivo:
   ela vira uma variável secreta, com o valor no chaveiro e só o nome no
   `.nmoxapi.json`, e o relatório lista essas também. **Variáveis…** mostra
   cada uma mascarada, com uma caixa **Secreta** em cada linha. Leia o
   relatório antes de versionar o arquivo. Na primeira vez que uma
   requisição for enviar uma variável secreta a um host, o Estúdio de API
   pergunta se é ali o lugar dela, e lembra um sim para esse host.

6. **Olhe a aba Testes.** As verificações prontas do Postman — o código
   de status é N, o tempo de resposta está abaixo de N, um cabeçalho
   está presente, o corpo contém um texto — viram linhas ali e rodam a
   cada envio. Nenhum outro script é executado: aqui não há sandbox do
   Postman. O relatório diz quantas verificações foram traduzidas e
   nomeia cada requisição cujo script não foi. Uma linha que guarda um
   valor simples da resposta para as próximas requisições, como
   `pm.environment.set("token", json.token)`, vira uma linha na aba
   **Guardar**.

7. **Importe uma captura do navegador.** Na aba Network das ferramentas de
   desenvolvedor, use “Save all as HAR”, depois
   **Importar… ▸ Captura HAR…**. Só o seu tráfego XHR/fetch é importado
   (os recursos da página são contados em voz alta), os cookies de sessão
   são descartados — um cookie capturado é uma credencial — e um
   `Authorization` gravado ou vai para o chaveiro (Bearer/Basic) ou é
   descartado e contado (qualquer coisa opaca).

8. **Envie uma.** Escolha uma requisição importada e aperte **Enviar** — e,
   já que está ali, leia a nota dos cabeçalhos de segurança na aba Padrões.
   Para apontar as mesmas requisições para outro servidor,
   **Ambientes… ▸ Novo ambiente…** adiciona um ambiente, e o seletor ao
   lado alterna entre eles.

9. **Faça o caminho inverso.** **Importar… ▸ Exportar coleção para .http…**
   grava a coleção inteira no dialeto do REST Client, para qualquer editor
   ou executor de CI. A autenticação fica de fora do arquivo de propósito;
   cada requisição autenticada leva um comentário dizendo o que acrescentar
   de volta.

## O que você aprendeu

- A migração é um menu só: curl / `.http` / OpenAPI / Postman / Insomnia /
  HAR para dentro, `.http` para fora.
- Uma credencial Bearer ou Basic vai para o chaveiro na importação, assim
  como o valor de uma variável cujo nome parece uma credencial. Uma chave de
  API também vira uma variável secreta. Um cabeçalho `Authorization` em
  qualquer outro esquema continua como uma linha no `.nmoxapi.json`, e o
  relatório de importação o nomeia, para você decidir antes de versionar.
- OAuth 2 vira uma requisição, a primeira da coleção, que faz a entrada. Envie-a uma vez, e as requisições que precisam do token dela o enviam.
- Recusado, e dito: todo tipo de autenticação exceto Bearer, Basic, chave de API e
  OAuth 2; qualquer
  script além das verificações prontas e dos valores guardados. Exemplos de resposta salvos e
  descrições não são importados, e o relatório os conta.
- O relatório de importação lista o que não
  atravessou, e fica aberto até você fechá-lo.
