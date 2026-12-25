# Tutoriel : migrer depuis Postman (et Insomnia, et le navigateur)

<!-- languages -->
[English](migrating-from-postman.md) · [Español](migrating-from-postman.es.md) · **Français** · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

Le Studio d’API lit les fichiers que vous avez déjà : une collection ou un
environnement Postman, un export Insomnia v4 (structure de l’espace de
travail et `{{ _.templates }}` traduits), une capture HAR des outils de
développement, une commande curl, un fichier `.http`, une spécification
OpenAPI.
Ce parcours prend un vrai export Postman de bout en bout, et dit
clairement ce qui passe et ce qui ne passe pas. La seule chose que NMOX
Studio fait autrement exprès : **un identifiant que l’import reconnaît va
dans le trousseau de votre système, pas dans un fichier que vous
versionnez** — et tout ce qui n’est pas passé en entier est listé dans un
rapport d’import qui reste ouvert jusqu’à ce que vous le fermiez.

![Le Studio d’API, là où arrivent les imports : l’arborescence de la collection, une requête envoyée et la note de ses en-têtes de sécurité](../images/fr/api-studio.png)

## Avant de commencer

[Installez NMOX Studio](../quickstart.fr.md#1-install-one-minute) si ce
n’est pas déjà fait : une minute, sous macOS, Windows ou Linux.

Exportez votre collection depuis Postman : collection ▸ … ▸ Export ▸
**Collection v2.1**. (Un export v1 est refusé avec la correction écrite noir
sur blanc — réexportez en v2.1.) Les environnements s’exportent à part et
s’importent par **Importer… ▸ Environnement Postman…** — les valeurs simples
arrivent, l’environnement est sélectionné dès son arrivée, un import de même
nom fusionne sans écraser ce que vous avez déjà défini, et une valeur que
Postman marque *secrète*, ou dont le nom ressemble à un identifiant, devient
une variable secrète : sa valeur va dans le trousseau de votre système, et
le `.nmoxapi.json` versionnable ne garde que son nom.

## Étapes

1. **Ouvrez d’abord votre dépôt** ([comment](../quickstart.fr.md#2-open-your-project-one-minute)).
   Le Studio d’API garde son espace de travail dans un seul fichier,
   `.nmoxapi.json`, à la racine du projet ouvert : il voyage donc avec le
   dépôt. Sans projet ouvert, le fichier est le `.nmoxapi.json` de votre
   dossier personnel — un autre espace de travail que celui que vous voyez
   une fois un projet ouvert. Importez donc après avoir ouvert le dépôt,
   pas avant.

2. **Ouvrez le Studio d’API** (⌥⌘8 sous macOS, Ctrl+Alt+8 sous Windows et
   Linux) et pressez **Importer… ▸ Collection Postman…**. Choisissez le
   `.json` exporté.

3. **Lisez le rapport d’import.** Si quelque chose n’est pas passé en
   entier, une boîte de dialogue le liste, une ligne par élément, et reste
   là jusqu’à ce que vous la fermiez ; **Copier** place la liste dans le
   presse-papiers.

4. **Vérifiez ce qui est arrivé.** Les dossiers gardent leur identité sous
   forme de noms « Dossier / Requête », quelle qu’en soit la longueur. Les
   `{{variables}}` de Postman s’importent *telles quelles* — c’est la
   syntaxe même du Studio d’API. Les variables de collection rejoignent
   votre environnement actif. Si cet environnement donne déjà une autre
   valeur à l’un de ces noms (un nouvel espace de travail démarre avec
   `base_url` réglé sur `http://localhost:3000`), rien n’est écrasé : les
   variables de la collection vont dans un environnement à elles, nommé
   d’après la collection et sélectionné, et le rapport le dit. Les
   variables de chemin `:id` deviennent `{{id}}`, avec la valeur que
   Postman leur gardait.

5. **Regardez l’onglet Auth d’une requête qui avait un jeton bearer.** Le
   jeton est *là* — mais il est arrivé par le champ Auth adossé au
   trousseau, pas par une ligne d’en-tête, que Postman l’ait gardé dans son
   onglet Authorization ou dans un en-tête `Authorization: Bearer …` ou
   `Basic …`. Ce jeton n’est pas dans `.nmoxapi.json`. Une clé d’API n’y est
   pas non plus : l’authentification par clé d’API de Postman arrive comme
   une ligne d’en-tête ou de requête qui envoie une variable secrète, la clé
   elle-même étant dans le trousseau. Une sorte d’identifiant reste pourtant
   dans le fichier, et le rapport la nomme : un en-tête `Authorization` d’un
   autre schéma que Bearer ou Basic reste une simple ligne. Une variable
   dont le nom ressemble à un identifiant (`api_key`, `authToken`) ne reste
   pas dans le fichier : elle devient une variable secrète, sa valeur dans
   le trousseau et son nom seul dans `.nmoxapi.json`, et le rapport les
   liste aussi. **Variables…** les montre masquées, avec une case
   **Secrète** sur chaque ligne. Lisez le rapport avant de versionner le
   fichier. La première fois qu’une requête enverrait une variable secrète à
   un hôte, Studio d’API demande si c’est bien sa destination, et retient un
   oui pour cet hôte.

6. **Regardez l’onglet Tests.** Les vérifications prédéfinies de Postman
   — le code de statut vaut N, le temps de réponse est inférieur à N, un
   en-tête est présent, le corps contient une chaîne — y deviennent des
   lignes et s’exécutent à chaque envoi. Aucun autre script n’est
   exécuté : il n’y a pas de bac à sable Postman ici. Le rapport dit
   combien de vérifications ont été traduites et nomme chaque requête
   dont le script ne l’a pas été. Une ligne qui garde une valeur simple
   de la réponse pour les requêtes suivantes, comme
   `pm.environment.set("token", json.token)`, devient une ligne de
   l’onglet **Conserver**.

7. **Importez une capture du navigateur.** Dans l’onglet Network des outils
   de développement, « Save all as HAR », puis **Importer… ▸ Capture HAR…**.
   Seul votre trafic XHR/fetch est importé (les ressources de la page sont
   décomptées à voix haute), les cookies de session sont écartés — un
   cookie capturé est un identifiant — et un `Authorization` enregistré
   passe soit dans le trousseau (Bearer/Basic), soit est écarté et compté
   (tout ce qui est opaque).

8. **Envoyez-en une.** Choisissez une requête importée et pressez
   **Envoyer** — et lisez au passage la note des en-têtes de sécurité dans
   l’onglet Standards. Pour diriger les mêmes requêtes vers un autre
   serveur, **Environnements… ▸ Nouvel environnement…** ajoute un
   environnement, et le sélecteur placé à côté passe de l’un à l’autre.

9. **Faites le chemin inverse.** **Importer… ▸ Exporter la collection vers .http…**
   écrit toute la collection dans le dialecte REST Client, pour n’importe
   quel éditeur ou exécuteur d’intégration continue. L’authentification
   n’est volontairement pas dans le fichier ; chaque requête authentifiée
   porte un commentaire qui nomme ce qu’il faut rajouter.

## Ce que vous venez d’apprendre

- La migration tient dans un seul menu : curl / `.http` / OpenAPI /
  Postman / Insomnia / HAR en entrée, `.http` en sortie.
- Un identifiant Bearer ou Basic va dans le trousseau dès l’import, tout
  comme la valeur d’une variable dont le nom ressemble à un identifiant. Une
  clé d’API devient elle aussi une variable secrète. Un en-tête
  `Authorization` d’un autre schéma reste une ligne dans `.nmoxapi.json`, et
  le rapport d’import le nomme : à vous de décider avant de versionner.
- OAuth 2 devient une requête, la première de la collection, qui se connecte. Envoyez-la une fois, et les requêtes qui ont besoin de son jeton l’envoient.
- Refusé, et dit : tout type d’authentification autre que Bearer, Basic, clé d’API et
  OAuth 2 ; tout script au-delà des vérifications prédéfinies et des valeurs conservées. Les exemples
  de réponse enregistrés et les descriptions ne sont pas importés, et le
  rapport les compte.
- Le rapport d’import liste ce qui n’est
  pas passé, et il reste jusqu’à ce que vous le fermiez.
