# Tutorial: Umstieg von Postman (und von Insomnia, und aus dem Browser)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · **Deutsch** · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

Das API-Studio liest die Dateien, die Sie schon haben: eine Sammlung oder
Umgebung aus Postman, einen Export aus Insomnia v4 (Struktur des
Arbeitsbereichs und `{{ _.templates }}` werden übersetzt), einen
HAR-Mitschnitt aus den DevTools, einen curl-Befehl, eine `.http`-Datei,
eine OpenAPI-Spezifikation.
Dieser Rundgang nimmt einen echten Postman-Export von Anfang bis Ende
durch und sagt offen, was herüberkommt und was nicht. Das eine, was NMOX
Studio mit Absicht anders macht: **Zugangsdaten, die der Import erkennt,
kommen in den Schlüsselbund Ihres Systems, nicht in eine Datei, die Sie
einchecken** — und alles, was nicht vollständig herübergekommen ist, steht
in einem Importbericht, der offen bleibt, bis Sie ihn schließen.

![Das API-Studio, wo Importe landen: der Sammlungsbaum, eine gesendete Anfrage und ihre Note für die Sicherheits-Header](../images/de/api-studio.png)

## Bevor Sie beginnen

[Installieren Sie NMOX Studio](../quickstart.de.md#1-install-one-minute),
falls noch nicht geschehen: eine Minute, unter macOS, Windows oder Linux.

Exportieren Sie Ihre Sammlung aus Postman: Sammlung ▸ … ▸ Export ▸
**Collection v2.1**. (Ein v1-Export wird abgelehnt, mit der Lösung
ausgeschrieben — als v2.1 neu exportieren.) Umgebungen werden getrennt
exportiert und über **Importieren… ▸ Postman-Umgebung…** eingelesen —
einfache Werte kommen herein, die Umgebung ist ausgewählt, sobald sie
angekommen ist, Importe gleichen Namens werden zusammengeführt, ohne zu
überschreiben, was Sie schon gesetzt haben, und ein Wert, den Postman als
*secret* markiert oder dessen Name nach Zugangsdaten aussieht, wird zu einer
geheimen Variable: Sein Wert kommt in den Schlüsselbund Ihres
Betriebssystems, und die einzucheckende `.nmoxapi.json` behält nur den
Namen.

## Schritte

1. **Öffnen Sie zuerst Ihr Repository** ([so geht es](../quickstart.de.md#2-open-your-project-one-minute)).
   Das API-Studio hält seinen Workspace in einer einzigen Datei,
   `.nmoxapi.json`, auf der obersten Ebene des geöffneten Projekts; so
   reist er mit dem Repository. Ist kein Projekt geöffnet, ist die Datei
   `.nmoxapi.json` in Ihrem Benutzerordner — ein anderer Workspace als
   der, den Sie sehen, sobald ein Projekt geöffnet ist. Importieren Sie
   also, nachdem Sie das Repository geöffnet haben, nicht vorher.

2. **Öffnen Sie das API-Studio** (⌥⌘8 unter macOS, Strg+Alt+8 unter
   Windows und Linux) und drücken Sie
   **Importieren… ▸ Postman-Sammlung…**. Wählen Sie Ihre exportierte
   `.json`.

3. **Lesen Sie den Importbericht.** Ist etwas nicht vollständig
   herübergekommen, führt ein Dialog es auf, je eine Zeile, und bleibt,
   bis Sie ihn schließen; **Kopieren** legt die Liste in Ihre
   Zwischenablage.

4. **Prüfen Sie, was angekommen ist.** Ordner behalten ihre Identität als
   Namen der Form „Ordner / Anfrage“, wie lang sie auch werden. Die
   `{{variables}}` aus Postman werden *wörtlich* importiert — sie sind die
   Syntax des API-Studios selbst. Sammlungsvariablen treten Ihrer aktiven
   Umgebung bei. Gibt diese Umgebung einem dieser Namen schon einen anderen
   Wert (ein neuer Workspace beginnt mit `base_url` auf
   `http://localhost:3000`), wird nichts überschrieben: Die Variablen der
   Sammlung kommen in eine eigene Umgebung, die nach der Sammlung benannt
   und ausgewählt ist, und der Bericht sagt das. Pfadvariablen `:id`
   werden zu `{{id}}`, mit dem Wert, den Postman für sie hatte.

5. **Sehen Sie sich den Tab Auth einer Anfrage an, die ein Bearer-Token
   hatte.** Das Token ist *da* — aber es kam über das Auth-Feld mit
   Schlüsselbund-Anbindung herein, nicht als Header-Zeile, gleich ob Postman
   es auf seinem Tab Authorization hielt oder als Header
   `Authorization: Bearer …` oder `Basic …`. Dieses Token steht nicht in
   `.nmoxapi.json`. Auch ein API-Key steht nicht darin: Postmans
   API-Key-Auth kommt als Header- oder Query-Zeile herein, die eine geheime
   Variable sendet, und der Schlüssel selbst liegt im Schlüsselbund. Eine
   Art von Zugangsdaten steht dennoch in der Datei, und der Bericht nennt
   sie: Ein `Authorization`-Header in einem anderen Schema als Bearer oder
   Basic bleibt eine einfache Zeile. Eine Variable, deren Name nach
   Zugangsdaten aussieht (`api_key`, `authToken`), bleibt nicht in der
   Datei: Sie wird zu einer geheimen Variable, ihr Wert liegt im
   Schlüsselbund und nur ihr Name in `.nmoxapi.json`, und der Bericht führt
   auch diese auf. **Variablen…** zeigt sie maskiert, mit einem
   Kontrollkästchen **Geheim** in jeder Zeile. Lesen Sie den Bericht, bevor
   Sie die Datei einchecken. Wenn eine Anfrage eine geheime Variable zum
   ersten Mal an einen Host senden würde, fragt API-Studio, ob sie dorthin
   gehört, und merkt sich ein Ja für diesen Host.

6. **Sehen Sie sich den Tab Tests an.** Die vorgefertigten Prüfungen von
   Postman — der Statuscode ist N, die Antwortzeit liegt unter N, ein
   Header ist vorhanden, der Body enthält eine Zeichenfolge — werden
   dort zu Zeilen und laufen bei jedem Senden. Kein anderes Skript wird
   ausgeführt: Eine Postman-Sandbox gibt es hier nicht. Der Bericht
   sagt, wie viele Prüfungen übersetzt wurden, und nennt jede Anfrage,
   deren Skript nicht übersetzt wurde. Eine Zeile, die einen einfachen
   Wert der Antwort für spätere Anfragen behält, etwa
   `pm.environment.set("token", json.token)`, wird zu einer Zeile auf
   dem Tab **Behalten**.

7. **Importieren Sie einen Browser-Mitschnitt.** Im Tab Network der
   DevTools „Save all as HAR“ wählen, dann
   **Importieren… ▸ HAR-Mitschnitt…**. Importiert wird nur Ihr
   XHR/fetch-Verkehr (Assets der Seite werden laut mitgezählt), Sitzungs-Cookies werden verworfen — ein
   mitgeschnittenes Cookie ist ein Zugangsdatum —, und ein aufgezeichneter
   `Authorization`-Header wandert entweder in den Schlüsselbund
   (Bearer/Basic) oder wird verworfen und gezählt (alles Undurchsichtige).

8. **Senden Sie eine.** Wählen Sie eine importierte Anfrage und drücken
   Sie **Senden** — und lesen Sie bei der Gelegenheit die Note für die
   Sicherheits-Header im Tab Standards. Um dieselben Anfragen auf einen
   anderen Server zu richten, fügt **Umgebungen… ▸ Neue Umgebung…** eine
   Umgebung hinzu, und die Auswahl daneben schaltet zwischen ihnen um.

9. **Gehen Sie den umgekehrten Weg.**
   **Importieren… ▸ Sammlung nach .http exportieren…** schreibt die ganze
   Sammlung im Dialekt von REST Client, für jeden Editor und jeden
   CI-Runner. Die Authentifizierung steht mit
   Absicht nicht in der Datei; jede authentifizierte Anfrage trägt einen
   Kommentar, der nennt, was wieder hinzuzufügen ist.

## Was Sie gerade gelernt haben

- Der Umstieg ist ein einziges Menü: curl / `.http` / OpenAPI / Postman /
  Insomnia / HAR hinein, `.http` hinaus.
- Bearer- oder Basic-Zugangsdaten kommen beim Import in den Schlüsselbund,
  ebenso der Wert einer Variable, deren Name nach Zugangsdaten aussieht.
  Auch ein API-Key wird zu einer geheimen Variable. Ein
  `Authorization`-Header in einem anderen Schema bleibt eine Zeile in
  `.nmoxapi.json`, und der Importbericht nennt ihn, sodass Sie entscheiden,
  bevor Sie einchecken.
- OAuth 2 wird zu einer Anfrage, der ersten der Sammlung, die sich anmeldet. Senden Sie sie einmal, dann senden die Anfragen, die das Token brauchen, es mit.
- Abgelehnt, und gesagt: jeder Auth-Typ außer Bearer, Basic, API-Key und OAuth 2; jedes Skript jenseits der vorgefertigten Prüfungen und der behaltenen Werte. Gespeicherte Antwortbeispiele und
  Beschreibungen werden nicht importiert, und der Bericht zählt sie.
- Der Importbericht führt auf, was nicht
  herübergekommen ist, und er bleibt, bis Sie ihn schließen.
