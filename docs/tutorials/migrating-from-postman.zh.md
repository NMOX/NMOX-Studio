# 教程：从 Postman 迁移（以及 Insomnia 和浏览器）

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · **简体中文** · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

API 工作室能读你手里已有的文件：Postman 的集合或环境、Insomnia v4 导出（工作区结构和 `{{ _.templates }}` 都会被转换）、开发者工具的 HAR 捕获文件、一条 curl 命令、一个 `.http` 文件、一份 OpenAPI 规范。
这一趟从头到尾处理一份真实的 Postman 导出，并明说哪些过得来、哪些过不来。NMOX Studio 刻意与众不同的只有一点：**导入时认得出的凭据会落进你的操作系统钥匙串，而不是进一个你会提交的文件** — 凡是没能完整过来的，都会列在一份导入报告里，这份报告一直开着，直到你把它关掉。

![API 工作室，导入的东西落脚的地方：集合树、一个已发送的请求，以及它的安全响应头评分](../images/zh/api-studio.png)

## 开始之前

还没装的话，先[安装 NMOX Studio](../quickstart.zh.md#1-install-one-minute)：一分钟，macOS、Windows 或 Linux 都行。

从 Postman 导出你的集合：集合 ▸ … ▸ Export ▸ **Collection v2.1**。（v1 导出会被拒绝，并写明修复办法 — 重新以 v2.1 导出。）环境是单独导出的，通过 **导入… ▸ Postman 环境…** 导入 — 普通的值会进来，环境一落地就被选中，同名的导入会合并而不覆盖你已经设好的东西，而被 Postman 标为 *secret* 的值，或者名字看起来像凭据的值，会成为机密变量：它的值进入系统的钥匙串，可以提交的 `.nmoxapi.json` 里只留名称。

## 步骤

1. **先打开你的仓库**（[怎么做](../quickstart.zh.md#2-open-your-project-one-minute)）。API 工作室把它的工作区放在一个文件里：已打开项目顶层的 `.nmoxapi.json`，所以它跟着仓库走。没有打开项目时，这个文件是你主目录里的 `.nmoxapi.json` — 和你打开项目之后看到的不是同一个工作区。所以要在打开仓库之后导入，而不是之前。

2. **打开 API 工作室**（macOS 上是 ⌥⌘8，Windows 和 Linux 上是 Ctrl+Alt+8），按**导入… ▸ Postman 集合…**。挑出你导出的 `.json`。

3. **读一读导入报告**。只要有东西没能完整过来，就会有一个对话框把它们逐条列出，每项一行，并一直留到你关掉它；**复制**会把这份清单放进剪贴板。

4. **看看进来了什么**。文件夹以“文件夹 / 请求”这样的名字保留它们的身份，名字多长都行。Postman 的 `{{variables}}` 会*原样*导入 — 它们本来就是 API 工作室自己的语法。集合变量会加入你当前的环境。如果那个环境已经给其中某个名字设了不同的值（新工作区一开始就把 `base_url` 设为 `http://localhost:3000`），什么都不会被覆盖：集合的变量会放进它们自己的环境，以集合的名字命名并被选中，报告里也会这样写明。`:id` 这样的路径变量会变成 `{{id}}`，并带着 Postman 为它们保存的值。

5. **看一个原本带 bearer 令牌的请求的 Auth 标签页**。令牌*就在那里* — 但它是经由钥匙串支撑的 Auth 字段进来的，而不是一行请求头，不管 Postman 原先把它放在自己的 Authorization 标签页上，还是写成 `Authorization: Bearer …` 或 `Basic …` 请求头。这个令牌不在 `.nmoxapi.json` 里。API 密钥同样不在里面：Postman 的 API 密钥认证会作为一行请求头或查询参数进来，这一行发送的是机密变量，密钥本身在钥匙串里。但有一类凭据仍然在文件里，报告会点名：Bearer 和 Basic 以外的其他方案的 `Authorization` 请求头，会保留为普通的一行。名字看起来像凭据的变量（`api_key`、`authToken`）则不会留在文件里：它会成为机密变量，值在钥匙串里，`.nmoxapi.json` 中只有名称，报告也会把它们列出来。**变量…** 以掩码显示它们，每一行都有一个 **机密** 复选框。提交这个文件之前，先读一读报告。当一个请求第一次要把机密变量发送到某个主机时，API 工作室会询问它是否该去那里，并针对该主机记住你的同意。

6. **看看“测试”标签页**。Postman 的现成断言 — 状态码为 N、响应时间低于 N、存在某个标头、正文包含某个字符串 — 会变成那里的一行行断言，并在每次发送时运行。别的脚本一概不运行：这里没有 Postman 沙箱。报告会说明转换了多少条断言，并点名每一个脚本未被转换的请求。为之后的请求保留响应中某个简单值的语句，例如 `pm.environment.set("token", json.token)`，会变成“**保留**”标签页中的一行。

7. **导入一次浏览器捕获**。在开发者工具的 Network 标签页里选“Save all as HAR”，然后按**导入… ▸ HAR 捕获文件…**。只有你的 XHR/fetch 流量会被导入（页面资源会被计数并明说），会话 cookie 会被丢弃 — 捕获到的 cookie 就是一份凭据 — 而录下来的 `Authorization` 要么移进钥匙串（Bearer/Basic），要么被丢弃并计数（任何不透明的形式）。

8. **发一个试试**。挑一个导入的请求，按**发送** — 顺便在“标准”标签页上读一读安全响应头的评分。想把同样这些请求指向另一台服务器，用 **环境… ▸ 新建环境…** 添加一个环境，旁边的选择器可以在它们之间切换。

9. **反方向走一趟**。**导入… ▸ 将集合导出为 .http…** 会把整个集合写成 REST Client 方言，任何编辑器或 CI 运行器都能用。认证信息故意不写进文件；每个带认证的请求都附一条注释，点名需要补回什么。

## 你刚学到了什么

- 迁移就是一个菜单：curl / `.http` / OpenAPI / Postman / Insomnia / HAR 进，`.http` 出。
- Bearer 或 Basic 凭据在导入时进钥匙串，名字看起来像凭据的变量的值也一样。API 密钥也会成为机密变量。任何其他方案的 `Authorization` 请求头会保留为 `.nmoxapi.json` 里的一行，导入报告会点名它，所以提交之前由你来定。
- OAuth 2 会变成一个负责登录的请求，排在集合的第一位。发送它一次，需要其令牌的请求就会发送该令牌。
- 会被拒绝，并且明说：除 Bearer、Basic、API 密钥和 OAuth 2 之外的所有认证类型；现成断言和保留值之外的任何脚本。已保存的响应示例和描述不会导入，报告会给出它们的数量。
- 导入报告列出没过来的东西，并一直留到你关掉它。
