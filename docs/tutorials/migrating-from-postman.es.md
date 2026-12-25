# Tutorial: migrar desde Postman (y desde Insomnia, y desde el navegador)

<!-- languages -->
[English](migrating-from-postman.md) · **Español** · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

El Estudio de API lee los archivos que ya tienes: una colección o un
entorno de Postman, una exportación de Insomnia v4 (con la estructura del
espacio de trabajo y las `{{ _.templates }}` traducidas), una captura HAR
de las devtools, un comando curl, un archivo `.http`, una especificación
OpenAPI.
Este recorrido lleva una exportación real de Postman de principio a fin, y
dice con claridad qué cruza y qué no. Lo único que NMOX Studio hace
distinto a propósito: **una credencial que la importación reconoce va al
llavero de tu sistema operativo, no a un archivo que versionas**; y todo lo
que no cruzó entero aparece en un informe de importación que sigue abierto
hasta que lo cierras.

![El Estudio de API, donde aterrizan las importaciones: el árbol de colecciones, una petición enviada y la nota de sus cabeceras de seguridad](../images/es/api-studio.png)

## Antes de empezar

[Instala NMOX Studio](../quickstart.es.md#1-install-one-minute) si aún no
lo has hecho: un minuto, en macOS, Windows o Linux.

Exporta tu colección desde Postman: colección ▸ … ▸ Export ▸
**Collection v2.1**. (Una exportación v1 se rechaza explicando la solución:
vuelve a exportar como v2.1.) Los entornos se exportan por separado y se
importan con **Importar… ▸ Entorno de Postman…**: los valores normales
entran, el entorno queda seleccionado en cuanto llega, las importaciones con
el mismo nombre se fusionan sin pisar lo que ya habías puesto, y un valor
que Postman marca como *secret*, o cuyo nombre parece una credencial, se
convierte en una variable secreta: su valor va al llavero de tu sistema, y
el `.nmoxapi.json` versionable solo conserva el nombre.

## Pasos

1. **Abre primero tu repositorio** ([cómo](../quickstart.es.md#2-open-your-project-one-minute)).
   El Estudio de API guarda su espacio de trabajo en un solo archivo,
   `.nmoxapi.json`, en la raíz del proyecto que está abierto, así que
   viaja con el repositorio. Sin ningún proyecto abierto, el archivo es
   el `.nmoxapi.json` de tu carpeta personal: un espacio de trabajo
   distinto del que ves cuando hay un proyecto abierto. Así que importa
   después de abrir el repositorio, no antes.

2. **Abre el Estudio de API** (⌥⌘8 en macOS, Ctrl+Alt+8 en Windows y
   Linux) y pulsa **Importar… ▸ Colección de Postman…**. Elige el `.json`
   que exportaste.

3. **Lee el informe de importación.** Si algo no cruzó entero, un diálogo
   lo enumera, una línea por cosa, y se queda hasta que lo cierras;
   **Copiar** pone la lista en el portapapeles.

4. **Revisa lo que ha llegado.** Las carpetas conservan su identidad como
   nombres «Carpeta / Petición», por largos que sean. Las `{{variables}}`
   de Postman se importan *tal cual*: son la sintaxis propia del Estudio
   de API. Las variables de la colección se suman a tu entorno activo. Si
   ese entorno ya da un valor distinto a uno de esos nombres (un espacio
   de trabajo nuevo empieza con `base_url` puesto a
   `http://localhost:3000`), no se sobrescribe nada: las variables de la
   colección van a un entorno propio, que lleva el nombre de la colección
   y queda seleccionado, y el informe lo dice. Las variables de ruta
   `:id` se convierten en `{{id}}`, con el valor que Postman guardaba
   para ellas.

5. **Mira la pestaña Auth de una petición que llevaba un token bearer.** El
   token *está ahí*, pero entró por el campo Auth respaldado por el llavero,
   no como fila de cabecera, tanto si Postman lo tenía en su pestaña
   Authorization como en una cabecera `Authorization: Bearer …` o `Basic …`.
   Ese token no está en `.nmoxapi.json`. Tampoco está una API key: la
   autenticación por API key de Postman entra como una fila de cabecera o de
   consulta que envía una variable secreta, y la clave en sí queda en el
   llavero. Un tipo de credencial sí sigue en el archivo, y el informe lo
   nombra: una cabecera `Authorization` con un esquema distinto de Bearer o
   Basic se queda como fila normal. Una variable cuyo nombre parece una
   credencial (`api_key`, `authToken`) no se queda en el archivo: se
   convierte en una variable secreta, con su valor en el llavero y solo su
   nombre en `.nmoxapi.json`, y el informe también las enumera.
   **Variables…** las muestra enmascaradas, con una casilla **Secreta** en
   cada fila. Lee el informe antes de versionar el archivo. La primera vez
   que una petición vaya a enviar una variable secreta a un host, Estudio de
   API pregunta si ese es su sitio, y recuerda un sí para ese host.

6. **Mira la pestaña Tests.** Las comprobaciones predefinidas de Postman
   (el código de estado es N, el tiempo de respuesta está por debajo de
   N, una cabecera está presente, el cuerpo contiene una cadena) se
   convierten ahí en filas y se ejecutan en cada envío. Ningún otro
   script se ejecuta: aquí no hay sandbox de Postman. El informe dice
   cuántas comprobaciones se tradujeron y nombra cada petición cuyo
   script no se tradujo. Una línea que guarda un valor simple de la
   respuesta para peticiones posteriores, como
   `pm.environment.set("token", json.token)`, se convierte en una fila
   de la pestaña **Conservar**.

7. **Importa una captura del navegador.** En la pestaña Network de las
   devtools, «Save all as HAR», y luego **Importar… ▸ Captura HAR…**. Solo
   se importa tu tráfico XHR/fetch (los recursos de la página se cuentan
   en voz alta), las cookies de sesión se descartan —una cookie capturada
   es una credencial— y un `Authorization` grabado o pasa al llavero
   (Bearer/Basic) o se descarta y se cuenta (cualquier cosa opaca).

8. **Envía una.** Elige una petición importada y pulsa **Enviar**; y, ya
   que estás, lee la nota de cabeceras de seguridad en la pestaña
   Estándares. Para apuntar las mismas peticiones a otro servidor,
   **Entornos… ▸ Nuevo entorno…** añade un entorno, y el selector que
   tiene al lado cambia de uno a otro.

9. **Ve en sentido contrario.**
   **Importar… ▸ Exportar colección a .http…** escribe la colección
   entera en el dialecto de REST Client para cualquier editor o ejecutor
   de CI. La autenticación no va en el archivo, a propósito; cada
   petición autenticada lleva un comentario que dice qué volver a añadir.

## Lo que acabas de aprender

- Migrar es un solo menú: curl / `.http` / OpenAPI / Postman / Insomnia /
  HAR para entrar, `.http` para salir.
- Una credencial Bearer o Basic va al llavero al importar, igual que el
  valor de una variable cuyo nombre parece una credencial. Una API key
  también se convierte en una variable secreta. Una cabecera `Authorization`
  con cualquier otro esquema se queda como fila en `.nmoxapi.json`, y el
  informe de importación la nombra, para que decidas antes de versionar.
- OAuth 2 se convierte en una petición, la primera de la colección, que inicia sesión. Envíala una vez, y las peticiones que necesitan su token lo envían.
- Rechazado, y dicho: todo tipo de autenticación salvo Bearer, Basic, API key y OAuth 2;
  cualquier script más allá de las comprobaciones predefinidas y los valores conservados. Los
  ejemplos de respuesta guardados y las descripciones no se importan, y
  el informe los cuenta.
- El informe de importación enumera lo que
  no cruzó, y se queda hasta que lo cierras.
