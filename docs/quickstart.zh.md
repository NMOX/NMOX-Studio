# 快速上手：五分钟让你的项目跑起来

<!-- languages -->
[English](quickstart.md) · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · [Português (Brasil)](quickstart.pt.md) · [Bahasa Indonesia](quickstart.id.md) · [Filipino](quickstart.tl.md) · [Tiếng Việt](quickstart.vi.md) · **简体中文** · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

这一页带你在 NMOX Studio 里把你自己的一个项目跑起来，只讲做到这一步需要的东西。[用户指南](user-guide.zh.md)是完整的手册。如果你用 VS Code，接下来读[从 VS Code 迁移](coming-from-vscode.zh.md)。

<a id="1-install-one-minute"></a>
## 1. 安装（一分钟）

**macOS，使用 Homebrew：**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew 会问一次你是否信任这个 cask：回答 `y`。以后更新时不会再问。

**macOS、Windows、Linux，不用 Homebrew：**从[版本发布页](https://github.com/NMOX/NMOX-Studio/releases/latest)下载适合你系统的最新版本：

| 系统 | 文件 | 然后 |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | 把应用拖进“应用程序”文件夹。 |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | 运行安装程序。 |
| Debian、Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| 其他 Linux | `NMOX-Studio-<version>-linux.tar.gz` | 解压后运行 `bin/nmoxstudio`。 |

这些文件都自带 Java 运行时，所以你不需要再装别的东西。只有便携版 zip 需要机器上已经装好 Java 21 或更新的版本。你的项目仍然需要自己的工具：JavaScript 项目需要 Node 和 npm。只用 HTML、CSS 和 JavaScript 写的普通页面则一样都不需要。

macOS 的文件为 Apple silicon 构建，Windows 的文件为 x64 构建，Linux 的文件为 x86-64 构建。在其他处理器上，请用便携版 zip，并自备 Java 21 或更新的版本。大小、内存占用，以及应用会通过网络发送什么，见[大家最先问的问题](faq.md)（英文）。

在 macOS 上，应用经过了 Apple 公证。第一次打开时，macOS 会问是否打开这个从互联网下载的应用：点击**打开**。

在 Windows 上，安装程序还没有签名，所以第一次运行时 SmartScreen 会提示“Windows 已保护你的电脑”（Windows protected your PC）。点击**更多信息**（More info），再点击**仍要运行**（Run anyway）。

<a id="2-open-your-project-one-minute"></a>
## 2. 打开你的项目（一分钟）

启动 **NMOX Studio**。它会打开三个标签页：**欢迎**、**任务机架**和**浏览器**。

要打开你的项目，选择**文件 ▸ 打开文件夹…**（macOS 上是 ⌥⌘O，Windows 和 Linux 上是 Ctrl+Alt+O），然后选中项目的文件夹。你也可以在终端里这样做，就像用 `code .` 一样：

```bash
cd ~/code/my-app
nmox .
```

命令会立即返回。如果 NMOX Studio 已经在运行，文件夹会交给它；如果没有，它会启动。Homebrew、Windows 安装程序和 Linux 软件包都会把 `nmox` 放进 PATH。用 DMG 安装的，请看[把 `nmox` 放进 PATH](user-guide.zh.md#2-first-launch)。

一个文件夹只要带有 `package.json`、`Cargo.toml`、`go.mod`、`pom.xml`、`composer.json`、`pyproject.toml` 或另外 57 种项目文件之一，就算一个项目。只有普通 HTML 文件的文件夹也算。

打开项目时会发生三件事：

- 左边的**项目工作室**显示你的文件。
- 底部的状态栏显示你的 git 分支。文件夹受信任之后，改动了的文件数才会出现在旁边，因为数它们要运行 git。
- **任务机架**会按项目的类型配置好。Vite 项目会得到一个 Vite 控制台，Cargo 项目会得到运行、调试和测试通道，以此类推。还不是项目、但里面只有一个脚本（`hello.py`、`app.js` 或 `main.go`）的文件夹，会得到一台已经调好、用来运行这个文件的 **SOLDER** 设备：打开**任务机架**标签页，按 **GO**。

如果文件夹是一个你还没信任的 git 仓库，会有一条通知说明哪些东西在等你信任：改动了的文件数，以及那些语言服务器会运行项目代码的语言的悬停提示、补全和转到定义。点击这条通知来做决定。

悬停提示、补全和转到定义来自语言服务器。TypeScript 和 JavaScript 的服务器随 macOS、Windows 和 Linux 的安装包一起提供：第一次打开 `.ts` 或 `.js` 文件时就有这些功能，无需再安装任何东西。装有 TypeScript 7 的项目，在你信任它之后使用它自己的编译器。

如果项目装的是 TypeScript 5 或 6，自带的服务器提供悬停提示和补全，同时一条通知会指出 `typescript-language-server`，由它补上其余部分：你的项目所用版本的错误。点一下就用 npm 安装它；项目有 ESLint 配置时，ESLint 的服务器也一并安装。（PATH 里没有 npm 时，点击改为复制那条命令。）安装完成后，已经打开的文件就会获得智能功能，不必重新打开。便携版 zip 不带 TypeScript：在那里，一条通知会提议安装缺少的部分。

<a id="3-run-it-one-minute"></a>
## 3. 运行它（一分钟）

按工具栏上的 **▶**，或者 F6。它按项目自己的工具那样运行项目：`package.json` 里的 `dev`、`start` 或 `serve` 脚本，`cargo run`，`go run`。它用的是你项目自己的包管理器：npm、pnpm 或 yarn，Bun 项目则用 bun。

当你点击那条通知，或者第一次在某个文件夹里运行任何东西时，NMOX Studio 会问你是否信任这个文件夹。你还没信任的项目不会运行它自己的任何代码：没有脚本、没有构建、没有测试，也没有 git 和语言服务器，因为这两者都会运行项目指定的东西。对你自己的代码，点击**信任工作区**。

如果你的项目是一个开发服务器，它的地址会出现在状态栏上的 **⇄** 符号旁边，页面会在**浏览器**标签页里打开。编辑一个文件并保存，页面就会重新加载。

要停止所有正在运行的东西，按 ▶ 旁边的 **■**，或者 ⌥⌘.（Option、Command 加句点）。

如果什么都没发生，看看底部的 **Output** 标签页。它会解释这次运行为什么没能启动，例如某个工具没装，或者依赖还没安装，并提出替你解决。**工具 ▸ 环境诊断…** 列出 NMOX Studio 能用的每一个工具，并显示哪些已经装好。

<a id="4-find-anything-thirty-seconds"></a>
## 4. 找到任何东西（三十秒）

按 **⌘I**（Windows 和 Linux 上是 Ctrl+I），然后输入。快速搜索能找到文件、菜单操作、符号、机架设备、正在运行的服务器和命令，以及你的 `package.json` 脚本。按回车打开或运行结果。

按 **⌘P** 按文件名打开文件。

<a id="5-test-it-thirty-seconds"></a>
## 5. 测试它（三十秒）

按 **⌃F6**（Windows 和 Linux 上是 Alt+F6）运行项目的测试。想在运行任何测试之前看到项目里的每一个测试，用 ⌥⌘2 打开**测试**窗口。

<a id="6-plug-a-cable-one-minute"></a>
## 6. 插一根线（一分钟）

一根线能让一个工具启动另一个工具。这里由测试来启动你的服务器。

1. 打开**任务机架**标签页。你需要两个设备：**VERITAS** 运行测试，**SURGE** 运行服务器。缺哪一个，就在左边的设备架上双击它。
2. 按 **Tab**。机架会翻过来，露出插孔。点 VERITAS 的 **OK**，再点 SURGE 的 **RUN**：线就接好了。
3. 再按一次 **Tab**，然后按 VERITAS 上的 **TEST**。测试通过，服务器就启动；有一个失败，就不启动。

手边没有带测试的项目？克隆 NMOX Studio 的仓库，打开 [`examples/demo-shop`](../examples/demo-shop/README.md)：它的机架已经接好线，其中一个测试是故意失败的。

<a id="if-you-have-no-project-handy"></a>
## 如果手边没有项目

- **文件 ▸ 新建项目…** 用模板创建一个真正的项目（Angular、Vue、Svelte、React 配 Vite、纯 JavaScript、PHP、Elixir 配 Mix 等等）。它会创建文件、配置好 git，并安装依赖。
- **文件 ▸ 新建学习空间…** 打开一个带引导的教程。列表里排第一的是*你的第一个网页*。

<a id="where-to-go-next"></a>
## 接下来去哪里

- **[任务机架](user-guide.zh.md#4-the-task-rack)**。你运行的每个工具都是机架上的一台设备，设备之间的跳线把它们串起来：例如，构建一通过就运行测试。
- **[编辑器](user-guide.zh.md#5-the-editor)**。包括 Emmet、颜色色块、Node 和 Chrome 的断点调试，以及 Angular 模板。
- **[各工作室](user-guide.zh.md#6-the-studios)**。API、数据库、合约和块工作室，以及任务看板。
- **[术语表](glossary.zh.md)**解释本产品自己的词：机架、配线、插孔、通道、指向、KVASIR。
