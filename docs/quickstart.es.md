# Inicio rápido: cinco minutos hasta tener tu proyecto en marcha

<!-- languages -->
[English](quickstart.md) · **Español** · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · [Português (Brasil)](quickstart.pt.md) · [Bahasa Indonesia](quickstart.id.md) · [Filipino](quickstart.tl.md) · [Tiếng Việt](quickstart.vi.md) · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

Esta página pone en marcha uno de tus propios proyectos dentro de NMOX
Studio. Solo cubre lo que necesitas para eso. [La guía del
usuario](user-guide.es.md) es el manual completo. Si usas VS Code, lee
después [si vienes de VS Code](coming-from-vscode.es.md).

<a id="1-install-one-minute"></a>
## 1. Instalar (un minuto)

**macOS, con Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew pregunta una sola vez si confías en este cask: responde `y`. No
vuelve a preguntar cuando actualizas.

**macOS, Windows y Linux, sin Homebrew:** descarga la última versión para
tu sistema desde
[la página de versiones](https://github.com/NMOX/NMOX-Studio/releases/latest):

| Sistema | Archivo | Después |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Arrastra la app a Aplicaciones. |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Ejecuta el instalador. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Otro Linux | `NMOX-Studio-<version>-linux.tar.gz` | Descomprímelo y ejecuta `bin/nmoxstudio`. |

Cada uno de estos archivos trae su propio entorno de ejecución de Java,
así que no tienes nada más que instalar. Solo el zip portátil necesita
Java 21 o posterior ya instalado en la máquina. Tus proyectos siguen
necesitando sus propias herramientas: un proyecto de JavaScript necesita
Node y npm. Una página sencilla de HTML, CSS y JavaScript no necesita
ninguna.

El archivo de macOS está hecho para Apple silicon, el de Windows para x64 y
los de Linux para x86-64. En cualquier otro procesador, usa el zip portátil
con un Java 21 o posterior que pongas tú. El tamaño, la memoria y lo que la
app envía por la red están en [las preguntas que todos hacen
primero](faq.md), en inglés.

En macOS la app está notarizada por Apple. La primera vez que la abres,
macOS pregunta si quieres abrir una aplicación descargada de internet:
pulsa **Abrir**.

En Windows el instalador aún no está firmado, así que SmartScreen dice la
primera vez *Windows protegió su PC* (*Windows protected your PC*). Pulsa
**Más información** (More info) y después **Ejecutar de todas formas** (Run
anyway).

<a id="2-open-your-project-one-minute"></a>
## 2. Abrir tu proyecto (un minuto)

Arranca **NMOX Studio**. Se abre con tres pestañas: **Bienvenida**,
**Rack de tareas** y **Navegador web**.

Para abrir tu proyecto, elige **Archivo ▸ Abrir carpeta…** (⌥⌘O en macOS,
Ctrl+Alt+O en Windows y Linux) y selecciona su carpeta. También puedes
hacerlo desde una terminal, como harías con `code .`:

```bash
cd ~/code/my-app
nmox .
```

El comando vuelve al instante. Si NMOX Studio ya está en marcha, recibe la
carpeta; si no, arranca. Homebrew, el instalador de Windows y los paquetes
de Linux ponen `nmox` en tu PATH. Si instalaste desde el DMG, consulta
[cómo poner `nmox` en tu PATH](user-guide.es.md#2-first-launch).

Una carpeta cuenta como proyecto si tiene un `package.json`, `Cargo.toml`,
`go.mod`, `pom.xml`, `composer.json`, `pyproject.toml` o alguno de otros 57
archivos de proyecto. Una carpeta de simples archivos HTML también cuenta.

Al abrir un proyecto pasan tres cosas:

- El **Estudio de proyecto**, a la izquierda, muestra tus archivos.
- La barra de estado, abajo, muestra tu rama de git. El número de archivos
  cambiados aparece cuando la carpeta es de confianza, porque contarlos
  ejecuta git.
- El **Rack de tareas** se prepara para el tipo de proyecto que es. Un
  proyecto Vite recibe una consola de Vite, un proyecto Cargo recibe
  carriles de ejecución, depuración y pruebas, y así con cada tipo. Una
  carpeta que todavía no es un proyecto pero tiene un solo script —un
  `hello.py`, un `app.js`, un `main.go`— recibe un dispositivo **SOLDER**
  ajustado para ejecutar ese archivo: abre la pestaña **Rack de tareas** y
  pulsa **GO**.

Si la carpeta es un repositorio git en el que todavía no confías, un aviso
dice qué está esperando hasta que lo hagas: el número de archivos cambiados,
y el hover, el autocompletado y el ir a la definición de los lenguajes cuyos
servidores ejecutan el código del proyecto. Haz clic en el aviso para
decidir.

El hover, el autocompletado y el ir a la definición vienen de servidores de
lenguaje. El de TypeScript y JavaScript viene en los instaladores para
macOS, Windows y Linux: un archivo `.ts` o `.js` los tiene desde la primera
vez que lo abres, sin instalar nada más. Un proyecto que tiene TypeScript 7
instalado usa su propio compilador en cuanto confías en él.

Si el proyecto tiene instalado TypeScript 5 o 6, el servidor incluido da el
hover y el autocompletado, y un aviso nombra `typescript-language-server`
para lo demás: los errores de la versión que usa tu proyecto. Un clic lo
instala con npm, junto con el servidor de ESLint cuando el proyecto tiene
una configuración de ESLint. (Sin npm en tu PATH, el clic copia el comando.)
Los archivos que tienes abiertos reciben su inteligencia cuando termina la
instalación; no hace falta volver a abrirlos. El zip portátil no trae
TypeScript: ahí un aviso ofrece instalar lo que falta.

<a id="3-run-it-one-minute"></a>
## 3. Ejecutarlo (un minuto)

Pulsa **▶** en la barra de herramientas, o F6. Ejecuta tu proyecto como lo
ejecutan sus herramientas: el script `dev`, `start` o `serve` de
`package.json`, `cargo run`, `go run`. Usa el propio gestor de paquetes de
tu proyecto: npm, pnpm o yarn, o bun en un proyecto Bun.

NMOX Studio pregunta si confías en una carpeta cuando haces clic en ese
aviso, o la primera vez que ejecutas algo en ella. Un proyecto en el que no
confías no ejecuta nada de su propio código: ni scripts, ni compilaciones,
ni pruebas, y tampoco git ni servidores de lenguaje, porque ambos ejecutan
lo que el proyecto nombra. Pulsa **Confiar en el espacio de trabajo** para
tu propio código.

Si tu proyecto es un servidor de desarrollo, su dirección aparece en la
barra de estado junto a un símbolo **⇄**, y la página se abre en la pestaña
**Navegador web**. Edita un archivo y guárdalo, y la página se recarga.

Para detener todo lo que está en marcha, pulsa **■** junto a ▶, o ⌥⌘.
(Opción, Comando y punto).

Si no pasa nada, mira la pestaña **Output** de abajo. Explica por qué no
pudo arrancar la ejecución —por ejemplo, que falta una herramienta o que
las dependencias aún no están instaladas— y ofrece arreglarlo.
**Herramientas ▸ Doctor del entorno…** enumera todas las herramientas que
NMOX Studio puede usar y muestra cuáles están instaladas.

<a id="4-find-anything-thirty-seconds"></a>
## 4. Encontrar cualquier cosa (treinta segundos)

Pulsa **⌘I** (Ctrl+I en Windows y Linux) y escribe. La Búsqueda rápida
encuentra archivos, acciones de los menús, símbolos, dispositivos del
rack, servidores y comandos en marcha, y los scripts de tu `package.json`.
Pulsa Entrar para abrir o ejecutar el resultado.

Pulsa **⌘P** para abrir un archivo por su nombre (Ir al archivo).

<a id="5-test-it-thirty-seconds"></a>
## 5. Probarlo (treinta segundos)

Pulsa **⌃F6** (Alt+F6 en Windows y Linux) para ejecutar las pruebas de tu
proyecto. Para ver todas las pruebas del proyecto antes de ejecutar
ninguna, abre la ventana **Pruebas** con ⌥⌘2.

<a id="6-plug-a-cable-one-minute"></a>
## 6. Conecta un cable (un minuto)

Con un cable, una herramienta arranca otra. Aquí tus pruebas arrancan tu
servidor.

1. Abre la pestaña **Rack de tareas**. Necesitas dos dispositivos:
   **VERITAS** ejecuta las pruebas y **SURGE** el servidor. Si falta uno,
   haz doble clic en él en el estante de la izquierda.
2. Pulsa **Tab**. El rack se da la vuelta y ves los conectores. Haz clic
   en **OK** de VERITAS y luego en **RUN** de SURGE: ese es tu cable.
3. Pulsa **Tab** otra vez y luego **TEST** en VERITAS. Si las pruebas
   pasan, el servidor arranca. Si una falla, no.

¿No tienes un proyecto con pruebas? Clona el repositorio de NMOX Studio y
abre [`examples/demo-shop`](../examples/demo-shop/README.md): su rack ya
está cableado y una de sus pruebas falla a propósito.

<a id="if-you-have-no-project-handy"></a>
## Si no tienes un proyecto a mano

- **Archivo ▸ Nuevo proyecto…** crea un proyecto real a partir de una
  plantilla (Angular, Vue, Svelte, React con Vite, JavaScript sin
  framework, PHP, Elixir con Mix y más). Crea los archivos, inicia git e
  instala las dependencias.
- **Archivo ▸ Nuevo espacio de aprendizaje…** abre un tutorial guiado.
  *Tu primera página web* es el primero de la lista.

<a id="where-to-go-next"></a>
## Por dónde seguir

- **[El rack de tareas](user-guide.es.md#4-the-task-rack)**. Cada
  herramienta que ejecutas es un dispositivo del rack, y los cables entre
  dispositivos los encadenan: por ejemplo, ejecutar las pruebas cada vez
  que la compilación pasa.
- **[El editor](user-guide.es.md#5-the-editor)**. Incluye Emmet, muestras
  de color, depuración con puntos de interrupción para Node y Chrome, y
  plantillas de Angular.
- **[Los estudios](user-guide.es.md#6-the-studios)**. Los estudios de API,
  de bases de datos, de contratos y de bloques, y el Tablero de tareas.
- **[El glosario](glossary.es.md)** explica las palabras propias del
  producto: rack, patch, jack, carril, apuntar, KVASIR.
