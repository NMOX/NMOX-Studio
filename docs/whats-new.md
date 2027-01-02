# What's new

What you can do now that you could not do before, newest first, one screen
for each version. The [changelog](../CHANGELOG.md) has every change and how
it was proven.

## 3.24

**Your first project runs on a computer with nothing else installed.**
Choose Vanilla Web in File ▸ New Project…, press ▶, and the page opens in the
Browser. NMOX Studio serves it itself. For every other template the wizard
says what it needs before you press Create, and where to get it.
*(3.24.29)*

**A repository you already have starts with ▶.** Django, a Python project
with its own `.venv`, a Go program under `cmd/`, a repository of many
packages: each is read as it is laid out. Where there is more than one
program to start, you are asked which. *(3.24.30)*

**An AI agent can see what your runs did.** Connect Claude Code, Cursor or
any other MCP client to the Agent Port: it reads the results of your tests
and builds, and changes nothing. Keep the address and the token once, and it
finds the IDE again tomorrow. Keys that a run printed are taken out first.
*(3.24.28, 3.24.31)* [The Agent Port](tutorials/agent-port.md)

**You can make a rack device of your own in a minute.** Press New Device…
under the shelf. Each time you save the file, the shelf shows what you
changed, or says what is wrong with it. *(3.24.32)*
[Your own device](tutorials/your-own-device.md)

**Keep your page beside your code.** The Browser can be made as narrow as
its controls now. *(3.24.33)* To see it, open the
[demo shop](../examples/demo-shop/README.md): it needs no install.

**You decide what may start, and you can take it back.** Options ▸ NMOX
Studio ▸ Trusted Folders lists every folder you said yes to. Hooks, filters
and language servers that run a repository's own programs ask first.
*(3.24.0 to 3.24.21)*

**Breakpoints work on Windows in Python, Go and Chrome.** *(3.24.18)*

**An update is checked before it is installed.** What the release did not
sign is turned away. *(3.24.2)*

## 3.23

**npm and the tools it installs start on Windows.** So do PHP's.
*(3.23.1, 3.23.4)*

**You are asked about the folders above a project,** where they hold
settings or programs that your tools would run. *(3.23.0)*

## 3.22

**API Studio signs in with OAuth 2.** The browser opens after you said yes,
the token stays in memory, and the client secret is in your keychain.
Postman, Insomnia and OpenAPI imports bring their sign-in along.

## 3.21

**API Studio sends a file as it is,** which is how a picture goes to
S3-style storage and what Postman calls "binary".

## 3.20

**Log in once in API Studio.** It keeps cookies while the project is open,
and a request can keep a value out of its answer for the requests after it.

## 3.19

**Run a whole collection of requests** with one button, and send forms with
files. Both come in from curl, Postman, Insomnia and HAR, and go out again.

## 3.18

**JavaScript and TypeScript work the moment you open a file.** The
installers bring TypeScript 7, so completion, errors and go to definition
need no Node and no npm.

## 3.17

**A secret is kept in your keychain and not in the project's file.** API
Studio asks before it sends one to a server it was not typed for.

## 3.16

**Changes to rows in DB Studio are written together or not at all.** You
see the statements first, and each must change exactly one row.

## 3.15

**The AI can be a model on your own computer.** KVASIR talks to Ollama, LM
Studio and any other server that speaks the OpenAI chat protocol, and then
nothing leaves the machine. [A model of your own](tutorials/local-model.md)
