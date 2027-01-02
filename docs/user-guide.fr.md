# NMOX Studio — Guide de l’utilisateur

<!-- languages -->
[English](user-guide.md) · [Español](user-guide.es.md) · **Français** · [Deutsch](user-guide.de.md) · [Русский](user-guide.ru.md) · [Українська](user-guide.uk.md) · [Polski](user-guide.pl.md) · [Português (Brasil)](user-guide.pt.md) · [Bahasa Indonesia](user-guide.id.md) · [Filipino](user-guide.tl.md) · [Tiếng Việt](user-guide.vi.md) · [简体中文](user-guide.zh.md) · [हिन्दी](user-guide.hi.md) · [עברית](user-guide.he.md) · [العربية](user-guide.ar.md)
<!-- /languages -->

Comment se servir du produit. Ce guide parcourt les fonctions dans l’ordre où vous les rencontrerez : installation, premier lancement, projets, le rack, les studios, les assistants et les filets de sécurité.

---

<a id="1-install"></a>
## 1. Installation

**macOS (recommandé) :**
```bash
brew trust --cask nmox/nmox-studio/nmox-studio
brew install nmox/nmox-studio/nmox-studio
```

La ligne `brew trust` est la confirmation unique de Homebrew pour tout tap tiers — on ne vous la redemandera pas lors des mises à jour. L’application est signée avec un Apple Developer ID et notariée par Apple, donc Gatekeeper l’accepte telle quelle — le cask la copie et ne lui fait rien d’autre. L’installation manuelle depuis le DMG fonctionne de la même façon.

**Tout le reste :** récupérez un fichier de la [dernière version](https://github.com/NMOX/NMOX-Studio/releases/latest) — `.dmg` pour macOS, `-setup.exe` pour Windows, `.deb` pour Debian/Ubuntu, `.tar.gz` générique pour Linux. Les quatre embarquent leur propre environnement Java ; rien à installer d’abord. Le `-portable.zip` est le seul artefact qui utilise votre propre Java (nécessite Java 21+ dans le PATH, ou lancez-le avec `--jdkhome <chemin-du-jdk>`).

> **macOS, premier lancement :** double-cliquez. macOS demande une seule fois s’il faut ouvrir une application téléchargée depuis Internet, et précise qu’Apple l’a vérifiée : cliquez sur **Ouvrir**. L’application est signée avec un Apple Developer ID et notariée, et le ticket est agrafé à l’application comme au DMG : la vérification fonctionne hors ligne — pas de clic droit, pas de `xattr`. La mise à jour intégrée installe dans votre répertoire utilisateur plutôt que dans le bundle, donc une mise à jour ne casse jamais cette signature.
>
> Si une installation de la 3.0.0, de la 3.0.1 ou de la 3.0.2 a refusé de s’ouvrir (macOS affichait *"NMOX Studio.app" Not Opened*, ou son équivalent dans la langue du système), c’était un défaut dans la façon dont l’application démarrait son script de lancement, corrigé dans la 3.1.0 : installez la 3.1.0 ou une version ultérieure (`brew upgrade --cask nmox-studio`, ou un nouveau téléchargement).

### Vérifier votre téléchargement

Facultatif, vingt secondes, et deux vérifications parce qu’elles répondent à des questions différentes.

**Est-ce bien les octets que nous avons publiés ?** Fonctionne sur toutes les plateformes et couvre chaque fichier — `SHA256SUMS` et `SHA256SUMS.asc` accompagnent la version :

```bash
curl -sL https://raw.githubusercontent.com/NMOX/NMOX-Studio/main/KEYS | gpg --import
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

**macOS se porte-t-il garant ?** Autre question, à laquelle répond Apple :

```bash
spctl --assess --type execute -vv "/Applications/NMOX Studio.app"
```

Vous attendez `source=Notarized Developer ID`. Les installateurs Windows ne sont pas encore signés : la vérification ci-dessus est la bonne pour un téléchargement Windows.

### Mise à jour

**Outils ▸ Plugins ▸ Mises à jour** (ou **Aide ▸ Rechercher des mises à jour**) propose les modules produit de toute version plus récente, depuis le centre « Mises à jour de NMOX Studio », qui pointe vers la dernière version publiée sur GitHub. Installez, redémarrez quand on vous le demande, c’est fait. La plateforme vérifie aussi d’elle-même, chaque semaine par défaut (réglable sous **Outils ▸ Plugins ▸ Paramètres**), et l’IDE signale en plus une version plus récente une fois par jour ; coupez ce rappel dans Options ▸ Général (NMOX Studio ▸ Settings… sous macOS, Outils ▸ Options ailleurs). Chaque module est signé et le certificat est livré dans le produit, donc les mises à jour s’installent sans demande de certificat.

La mise à jour remplace des modules, pas l’application qui les entoure. L’environnement Java embarqué, le lanceur et la plateforme NetBeans elle-même ne changent que lorsque vous installez une version (`brew upgrade --cask nmox-studio`, ou un nouveau téléchargement), et une version qui change l’un d’eux le dit dans ses notes — la commande `nmox` et les corrections du lanceur macOS de la 3.1.0 en sont des exemples. Une installation antérieure à la 2.35.0 ne peut pas du tout se mettre à jour dans l’application, parce que la 2.35.0 a changé de plateforme : installez plutôt une version actuelle.

<a id="2-first-launch"></a>
## 2. Premier lancement

Depuis un terminal, `nmox .` ouvre le dossier où vous vous trouvez, comme le fait `code .` : `cd myproject && nmox .`. Un dossier est visé exactement comme le vise « Ouvrir un dossier… » sur la page d’accueil, qu’il ait un manifeste ou non ; un fichier s’ouvre dans l’éditeur (`nmox src/app.js`), à une ligne précise si vous en nommez une comme le fait `code -g` (`nmox src/app.js:42` — une colonne est acceptée et l’éditeur s’ouvre au début de la ligne). Un nom qui n’existe pas est refusé dans le terminal (`nmox: typo.js: no such file or folder`) au lieu de démarrer quoi que ce soit. Le `-r` de VS Code est accepté et `-n` ouvre dans l’unique fenêtre ; les options `-a` et `-v` sont refusées par leur nom. `nmox -w file` ouvre le fichier et attend que vous fermiez son onglet, et `nmox -d left right` compare deux fichiers dans la vue des différences, ce qui fait de NMOX Studio l’éditeur et le difftool de git : `git config --global core.editor "nmox -w"`, et `nmox --help` affiche les lignes qui en font le difftool et le mergetool. Enregistrez le message, fermez l’onglet, et git poursuit. Une fois le mergetool réglé (`mergetool.nmox.cmd` sur `nmox -w "$MERGED"`), `git mergetool` ouvre chaque fichier en conflit dans l’éditeur. Dans ce fichier, et dans tout fichier qui porte les marqueurs de conflit de git, le côté actuel de chaque conflit est teinté d’une couleur et le côté entrant d’une autre, et la ligne `<<<<<<<` porte un avertissement dont le correctif rapide (⌘. sur Mac, Alt+Enter ailleurs, ou l’ampoule dans la marge) propose les trois choix de VS Code : **Accepter la modification actuelle**, **Accepter la modification entrante** et **Accepter les deux modifications**. Chacun est une seule modification, qu’un seul ⌘Z annule ; si le bloc a changé depuis l’apparition de l’avertissement, rien n’est remplacé et la barre d’état le dit. Un bloc qui n’a pas exactement la forme de git (un second séparateur, un bloc dans un bloc) ne reçoit aucune proposition plutôt qu’une supposition. Les teintes sont les entrées « Conflit de fusion » dans Options ▸ Polices et couleurs ▸ Highlighting. **Équipe ▸ Utiliser NMOX Studio avec Git…** affiche ces réglages à côté des valeurs qu’ils ont aujourd’hui, et les applique pour vous. Un message de commit s’ouvre comme le fichier propre à git : les lignes `#` sont des commentaires, seul ce que vous écrivez passe au correcteur orthographique, et une ligne de résumé qui dépasse les 72 caractères où les outils de git coupent reçoit un avertissement. Une liste `git rebase -i` met en évidence chaque commande et chaque commit, et Commenter/décommenter écarte une ligne sans la supprimer. Sinon, la commande rend la main aussitôt — le premier `nmox` démarre l’IDE en arrière-plan, et chacun des suivants confie son dossier à l’IDE déjà lancé. `nmox` seul démarre simplement l’IDE. Pour mettre `nmox` dans votre PATH :

- **macOS, avec Homebrew :** le cask crée le lien pour vous.
- **macOS, depuis le DMG :** créez un lien (pas une copie) vers le lanceur de l’application —
  `sudo mkdir -p /usr/local/bin && sudo ln -s "/Applications/NMOX Studio.app/Contents/MacOS/nmox-studio" /usr/local/bin/nmox`.
  Lancé par ce lien, il sait qu’il vient d’un terminal ; lancé depuis le Finder ou le Dock, il se comporte comme toujours.
- **Windows :** la case *Ajouter « nmox » au PATH* de l’installateur, cochée par défaut. Ouvrez ensuite un nouveau terminal ; un terminal déjà ouvert garde son ancien PATH.
- **Linux :** le `.deb` installe `/usr/bin/nmox`. Depuis l’archive tar, créez le lien vous-même : `ln -s "$PWD/nmox-studio-<version>/bin/nmox" ~/.local/bin/nmox`.

Sous Linux et Windows, vous pouvez aussi confier un dossier à NMOX Studio sans terminal, et il est visé de la même façon :

- **Linux (le `.deb`) :** votre gestionnaire de fichiers propose NMOX Studio sous *Ouvrir avec* pour un dossier. NMOX Studio ne devient pas votre application par défaut pour les dossiers ; le gestionnaire de fichiers le reste.
- **Windows :** cochez la case *Ajouter « Ouvrir avec NMOX Studio » au menu contextuel des dossiers dans l’Explorateur* de l’installateur (elle est décochée au départ, comme celle de VS Code). L’Explorateur de fichiers propose alors **Ouvrir avec NMOX Studio** sur un dossier et dans l’espace vide à l’intérieur d’un dossier ; sous Windows 11, l’entrée se trouve sous *Afficher plus d’options*. La désinstallation la retire.

Sous macOS, utilisez `nmox .` ou **Fichier ▸ Ouvrir un dossier…**. Le *Ouvrir avec* du Finder et l’icône du Dock ne peuvent pas encore confier un dossier à NMOX Studio ; l’application ne s’y propose donc pas.

L’IDE s’ouvre avec trois onglets le long de la zone d’édition : **Bienvenue → Rack de tâches → Navigateur web**. Chaque autre fenêtre est à un raccourci ⌥⌘ et figure dans la colonne OUTILS de la page d’accueil. Dans le dock de gauche : **Studio de projet** (arborescence et modèles), la base **Plan de travail** et l’**Explorateur NPM**. Un dossier `~/NMOX` est créé comme espace de travail par défaut ; le rack y pointe jusqu’à ce que vous ouvriez un projet.

![Premier lancement — la page d’accueil avec trois onglets](images/fr/tabs/workbench.png)

Raccourcis à apprendre dès le premier jour (ils sont aussi tous listés sur l’onglet d’accueil) :

| Raccourci | Ouvre |
|---|---|
| **⌘I** | Recherche rapide — atteint tout (voir §9) |
| **⇧⌘P** | La Recherche rapide aussi — l’accord que VS Code appelle la palette de commandes |
| **⌘9** | Rack de tâches |
| **⌥⌘0** | Plan de travail |
| **⌥⌘1** | Tableau des tâches |
| **⌥⌘2** | Tests |
| **⌥⌘3** | Client de discussion IRC |
| **⌥⌘4** | Navigateur web (WebKit intégré, avec DevTools) |
| **⌥⌘5** | Studio de blocs |
| **⌥⌘6** | Studio de contrats |
| **⌥⌘7** | Studio de bases de données |
| **⌥⌘8** | Studio d’API |
| **⌥⌘9** | Concepteur d’infrastructure |
| **⌥⌘U** | Hub Ops |
| **⌘8** | Panneau Docker |
| **⌘7** | Plan du fichier courant |
| **⇧⌘N / ⌥⌘O** | Nouveau projet… / Ouvrir un dossier… |
| **⌥⌘K / ⇧⌘L** | Nouvelle expérience… / Nouvel espace d’apprentissage… |
| **⇧⌘E** | Studio de projet, avec le focus sur l’arborescence des fichiers |
| **⇧⌘X** | Outils ▸ Plugins |
| **⌃\`** | Un terminal dans le dossier du projet, ou celui déjà ouvert (Ctrl+\` sous Windows et Linux) |
| **⌥⌘P / ⌥⇧⌘K** | Changer de projet… / Expériences… |

Vous arrivez de VS Code ? [Venir de VS Code](coming-from-vscode.fr.md) fait correspondre les accords et les idées, avec les combinaisons Windows et Linux à côté de celles de macOS.

**Les emplacements dans le terminal s’ouvrent d’un ⌘-clic** (Ctrl-clic sous Windows et Linux). Cliquez sur un endroit qu’un outil a affiché, et le fichier s’ouvre à cette ligne : `src/app.ts:42:7` de tsc, `(/abs/app.js:10:5)` dans une trame de pile de Node ou de Jest, `tests/test_x.py:12:` de pytest, `--> src/main.rs:3:5` de rustc, `File "x.py", line 12` d’une trace Python. Un chemin absolu s’ouvre tel qu’il est affiché. Un chemin relatif est lu depuis le dossier du projet visé, là où ⌃\` démarre son shell ; après un `cd` dans un sous-dossier, le chemin peut nommer un fichier qui n’y est pas, et la barre d’état dit quel chemin elle a cherché au lieu de deviner. Une URL ou un `host:port` n’est jamais un lien.

<a id="3-projects"></a>
## 3. Projets

**Ouvrir :** tout dossier portant l’un des 64 manifestes reconnus s’ouvre comme un vrai projet — `package.json`, `Cargo.toml`, `go.mod`, `pom.xml`, `composer.json`, `foundry.toml`, `bower.json`, `Gruntfile.js` et compagnie — y compris les manifestes des chaînes de contrats : un dépôt Aiken (`aiken.toml`) ou Clarinet (`Clarinet.toml`) s’ouvre avec ses vraies voies câblées. Un simple dossier de HTML avec des balises `<script>` et **sans** manifeste s’ouvre aussi, comme projet STATIC : le web classique est de premier rang, pas une erreur.

**Créer :** *Nouveau projet…* propose de vrais gabarits — Angular, Vue, Svelte, JavaScript sans cadriciel, Elixir, PHP Web (LEMP) et Web classique (jQuery). Chacun arrive avec ses configurations de lint, de format et de tests déjà câblées et un dépôt git initialisé : un seul commit d’échafaudage qui, lorsque l’assistant lance l’installation pour vous, contient aussi le fichier de verrouillage, si bien que votre premier `git status` est propre.

**L’arborescence des fichiers** est le Studio de projet (⇧⌘E). Un clic droit sur un fichier ou un dossier propose Nouveau, Couper, Copier, Coller, Supprimer et Renommer, et — comme dans l’Explorateur de VS Code — **Copier le chemin**, **Copier le chemin relatif** (relatif au projet) et **Afficher dans le Finder** (**Afficher dans l’Explorateur de fichiers** sous Windows, **Ouvrir le dossier parent** sous Linux). Pour le fichier que vous éditez, **Édition ▸ Copier le chemin** (⌥⌘C, Ctrl+Alt+C sous Windows et Linux) et **Édition ▸ Copier le chemin relatif** font de même — depuis le terminal ou l’arbre aussi, pour l’éditeur dans lequel vous avez tapé en dernier.

**Changer de projet est sûr :** si des appareils tournent (un serveur de développement, un observateur), l’IDE demande avant de changer et les arrête proprement. En quittant, l’IDE arrête tout ce qu’il a lancé. Un arrêt forcé ne le peut pas : un programme que l’on tue n’a pas le temps d’arrêter les autres, et un serveur de développement peut alors continuer à tourner.

**Les expériences** sont le moyen le plus rapide d’essayer une technologie. **Fichier ▸ Nouvelle expérience…** (⌥⌘K) choisit un gabarit et génère un projet jetable sous `~/.nmox/experiments` : pas de git, pas de récents, déjà approuvé, dépendances installées, pour que la **première exécution marche**. Il s’ouvre sur son propre parcours `EXPERIMENT.md`, qui dit quoi presser, quel fichier modifier et où vit l’intelligence de l’IDE pour cette technologie. Gardez ce qui prend forme : **Fichier ▸ Expériences…** ▸ **Promouvoir** l’en sort et initialise git, **Dupliquer** en crée une copie pour tenter une autre approche, **Abandonner…** supprime le reste. L’étagère montre l’âge de chacune et son coût disque mesuré. Vous préférez le chemin guidé ? La boîte de dialogue met en avant les 93 espaces d’apprentissage.

![L’étagère des espaces d’apprentissage — nombre, coût disque, âge et tout le cycle de vie](images/fr/spaces-shelf.png)

![Une expérience Express toute neuve : le parcours ouvert, les dépendances installées, l’API déjà servie](images/fr/experiment-walkthrough.png)

**Exécuter, construire, tester — et arrêter :** le ▶ de la barre (F6) exécute le projet comme sa chaîne d’outils l’exécute : le script `dev`, `start` ou `serve` de package.json (le premier qu’il contient), `cargo run`, `go run`, `dotnet run`, et pour un dossier de HTML un petit serveur statique sur le premier port libre à partir de 8000. Un projet Node qui n’a aucun de ces trois scripts le dit quand vous pressez ▶ et montre ses scripts dans l’**Explorateur NPM**, où un double-clic en exécute un. Construire, Tester et Nettoyer sont à côté et dans le menu Exécuter. Un serveur de développement qui annonce son adresse allume le témoin ⇄ de la barre d’état et ouvre la page dans le navigateur intégré. Tout passe la première fois par la confirmation de confiance de l’espace de travail. Une exécution qui n’a pas pu démarrer le dit et propose d’ouvrir le Docteur d’environnement. Pour arrêter : le ■ à droite de Déboguer (⌥⌘.) arrête d’un coup toutes les commandes en cours et dit ce qu’il a arrêté ; **Exécuter ▸ Arrêter la compilation/exécution** en arrête une et propose ensuite **Répéter**. Le ■ voit tout ce que le produit lance pour vous, installations comprises ; au survol, l’infobulle nomme exactement ce qu’une pression arrêterait, et depuis quand chaque chose tourne.

**Dans un dépôt tel qu’il est :** ▶ lit ce qui s’y trouve. Le `manage.py` de Django est lancé avec `runserver`. Python s’exécute depuis le `.venv` ou le `venv` du projet dès que vous faites confiance au dossier. Un projet Go peut avoir son programme sous `cmd/`. Dans un dépôt de plusieurs paquets, ▶ demande lequel exécuter, et l’installation qu’il propose vaut pour tous.

**`.env` partout :** si votre projet a un `.env`, les appareils lancés depuis le rack reçoivent ces variables. Modifiez-le et la barre d’état note que les redémarrages le prendront en compte — les processus en cours gardent honnêtement leur ancien environnement.

<a id="4-the-task-rack"></a>
## 4. Le rack de tâches

![Le rack de tâches](images/fr/tabs/the-task-rack.png)

Le rack est le cœur du produit. Chaque outil de votre flux de travail — npm, l’empaqueteur, le lanceur de tests, le serveur de développement, le linter, git, le déploiement — est un appareil matériel dans un rack : les boutons rotatifs choisissent la tâche, GO l’exécute, les LED montrent l’état, et un afficheur vous dit avec des mots ce qui s’est passé.

![Le rack pointé sur une petite boutique en marche — VERITAS a passé les tests, SURGE sert le site, MONITOR affiche son journal, TEMPO bat la mesure et PING demande la page à chaque battement](images/fr/task-rack.png)

**Les bases :**

- **Ajoutez des appareils** en les faisant glisser depuis la palette (elle a des catégories et un filtre de recherche). Chaque appareil porte sa fiche *Comment s’en servir*.
- **Lancez quelque chose** en pressant le bouton GO d’un appareil. Survolez-le d’abord : l’infobulle montre la ligne de commande exacte qui sera exécutée. Aucune magie.
- **Câblez un pipeline :** pressez **Tab** pour retourner le rack et voir sa face arrière. Tirez un cordon depuis la prise **OK** d’un appareil vers la prise **GO** du suivant. Désormais `installer → construire → tester` tient en une frappe : la chaîne se déroule seule et s’arrête au premier échec. La sortie défile sur l’écran phosphore de l’appareil MONITOR.
- **Annulez toute modification de structure** avec **⌘Z** — ajouts, retraits et recâblages. Retirer un appareil en marche arrête d’abord son processus.
- **Les préréglages** vous donnent un rack entier déjà câblé en un clic — Ship Gate, Dev Intelligence, Monorepo Lanes, E2E Loop, LAMP Bench, Web3 Bench, Uptime Watch. **Enregistrer le patch** écrit le rack à côté du projet sous le nom `.nmoxrack.json` ; viser de nouveau ce projet le recharge. Rien n’est enregistré tant que vous n’appuyez pas dessus.

![Tab retourne le rack — les cordons de la même exécution : VERITAS démarre SURGE, tous deux écrivent dans MONITOR, SURGE allume TEMPO et donne son adresse à PING, et chaque battement de TEMPO déclenche PING](images/fr/rack-rear.png)

**La coordination, quand votre pipeline grandit :**

- **QUORUM** réunit des voies : il ne se déclenche que lorsque *toutes* ses entrées câblées ont réussi — le classique « attends le lint ET les tests ET le typage ».
- **Les portes ENABLE** sur les processus longs : l’entrée ENABLE d’un serveur de développement veut dire « ne démarre pas avant que ceci se déclenche ».
- **REFLEX** surveille les fichiers et route par motif — `src/**/*.css` vers une chaîne, `**/*.ts` vers une autre, par voie dans un monorepo.
- **ROSETTA** choisit la voie d’outillage dans les dépôts mixtes (le rack détecte Node/Rust/Go/PHP/… par répertoire et pointe chaque appareil en conséquence).

**Des voies natives à votre outillage.** En AUTO, les appareils de lint et de format (PURITY, GLOSS) parlent l’outillage du projet lui-même plutôt que de recourir partout aux outils Node : un espace de travail Deno utilise `deno lint` et `deno fmt`, un projet Cargo `cargo clippy` et `cargo fmt`, un module Go `go vet` (ou `golangci-lint` si le projet porte sa configuration) et `gofmt`. Un `biome.json` bascule les voies Node vers Biome, et les positions explicites du bouton l’emportent toujours sur AUTO.

**Vos propres appareils.** L’étagère s’étend avec un éditeur de texte : n’importe quel `*.json` dans `~/.nmox/devices.d/` devient un véritable appareil — boutons, LED, prises et cordons, enregistré dans le montage et accessible depuis ⌘I. Déclarez une commande comme un tableau d’arguments, nommez un bouton, et `{{bouton}}` s’y substitue à la pression. Les lois restent chez l’hôte, pas dans votre fichier : **la confiance de l’espace de travail garde le premier lancement exactement comme pour un appareil intégré**. Pour commencer, pressez **Nouvel appareil…** sous l’étagère : il écrit un appareil qui fonctionne et l’ouvre pour que vous le modifiiez. Un fichier que l’étagère refuse y figure avec son nom et la raison.

**Les portes de qualité** transforment le « ça a l’air fini » en « c’est fini » :

- **VITALS** lance Lighthouse contre votre serveur vivant et exige un plancher de performance, d’accessibilité, de bonnes pratiques ou de référencement.
- **VERITAS** impose un plancher de couverture et relance exactement les tests qui ont échoué, nommément.
- **GAUNTLET** met un point d’entrée en charge et exige un débit minimal. **PRISM** veille sur la taille du paquet, **BEACON** sur le certificat et la disponibilité d’une URL, et **PREFLIGHT** est la liste de contrôle avant expédition — câblez son OK vers votre appareil de déploiement et les déploiements ne peuvent physiquement pas partir tant que tout n’est pas au vert.
- **GOVERNOR** surveille les régressions de gaz sur le travail Solidity (`.gas-snapshot`).

**Tout le reste :** **SOLDER** habille n’importe quelle commande shell en appareil à part entière — et le rack entier **s’exporte vers GitHub Actions** (votre pipeline local et votre intégration continue sont le même câblage). **HELM** exécute des commandes sur un serveur distant en ssh, **TAIL** suit n’importe quel journal, et **PHOSPHOR** est un terminal dans le rack. Si la commande imprime une adresse locale, le témoin ⇄ s’allume comme pour tout appareil qui sert, et s’éteint à la fin de l’exécution.

**Le rack reste synchronisé tout seul.** Modifiez `package.json` et le bouton de scripts de NPM-9000 se met à jour sur place. Modifiez un `Gruntfile` et DYNAMO relit ses tâches. Ajoutez une dépendance et l’affichage de CRATE se rafraîchit. Sans repointer, sans bouton de rafraîchissement.

### KVASIR — expliquer le dernier échec

![KVASIR expliquant un échec réel : le diagnostic consenti et la correction sur la façade](images/fr/kvasir-explain.png)

**KVASIR** est l’assistance par IA à la manière du rack : un appareil qui explique l’erreur présente sur le bus MONITOR, pas une barre latérale de discussion. Quand une exécution échoue, pressez **EXPLAIN** et KVASIR demande à votre IA ce qui a mal tourné et quelle est l’étape suivante concrète. Un verdict court s’affiche ; **VIEW** ouvre la réponse entière. **MODEL** choisit entre **FAST** (rapide et économique, par défaut) et **DEEP** (plus puissant). EXPLAIN est bleu : il lit et demande, il ne touche jamais à votre projet.

KVASIR répond dans la langue choisie pour NMOX Studio.

**Choisissez votre IA, posez votre clé.** KVASIR fonctionne avec **Claude (Anthropic)**, **ChatGPT (OpenAI)** ou **Gemini (Google)** — votre clé, votre choix. Pressez **KEY…** pour choisir le fournisseur et coller sa clé ; le choix est mémorisé et la clé vit dans le trousseau du système (sous Windows, chiffrée dans les réglages de l’application). Les variables d’environnement habituelles de chaque fournisseur sont lues aussi, et une clé enregistrée l’emporte sur une clé d’environnement. Si vous interrogez KVASIR depuis l’éditeur avant qu’il ait une clé, il propose le même formulaire avant que vous ne tapiez votre question ; dans les réglages, il se trouve sous **Rack et cloud**, derrière **Clé d’API…**. Pour un modèle sur votre propre ordinateur, il y a [une page à part](tutorials/local-model.fr.md).

**Ou votre propre serveur de modèles.** Le quatrième choix de la même liste est votre propre serveur de modèles (Ollama, LM Studio, tout serveur compatible OpenAI) : indiquez son adresse et un nom de modèle. Aucune clé n’est nécessaire, sauf si votre serveur en demande une. Le `http://` en clair n’est accepté que pour cette machine (`localhost`, `127.0.0.1`, `[::1]`) ; tout autre hôte doit être en `https://`. Le consentement nomme le serveur, et il est redemandé quand l’adresse désigne un autre serveur.

**Ce que KVASIR envoie, et tout ce qu’il envoie.** La première fois que vous pressez EXPLAIN, une boîte de dialogue énumère exactement ce qui quittera votre machine et ce qui n’en sortira pas ; rien n’est envoyé sans ce consentement, et le consentement vaut par fournisseur. Après un EXPLAIN réussi, le bouton **VIEW** ouvre la réponse comme une conversation : vous pouvez continuer à poser des questions sur le même échec.

**Interrogez KVASIR sur votre code.** Le même assistant atteint l’éditeur : sélectionnez du code et choisissez **Demander à KVASIR à propos de la sélection…**, ou **Modifier avec KVASIR…** pour dire quoi changer et voir un avant et un après avant d’appliquer quoi que ce soit. **⌥⌘G** complète au curseur en texte fantôme qui ne s’insère que si vous pressez Tab, et la pastille de branche git peut rédiger votre message de commit.

**Pointez un agent sur votre IDE.** Outils ▸ Agent Port (MCP)… ouvre un point d’accès MCP qu’un assistant extérieur peut interroger : il est **en lecture seule par construction**, éteint tant que vous ne l’allumez pas, à l’écoute de la seule interface locale, et exige le jeton engendré à son démarrage.

Le rack est extensible : des greffons tiers peuvent ajouter des appareils (installez leur NBM depuis Outils ▸ Plugins). Pour en écrire un, voyez [device-spi.md](device-spi.md).

<a id="5-the-editor"></a>
## 5. L’éditeur

![Du code jQuery dans la palette NMOX Phosphor, la structure dans le Navigateur](images/fr/editor.png)

Plus de 70 langages sont colorés comme il faut — la pile moderne, la pile classique (CoffeeScript compris) et toute la couche de configuration, jusqu’aux `.env`, `.editorconfig`, configurations nginx et Apache, Dockerfiles et fichiers de verrouillage.

- **La complétion** connaît le contexte et aussi *les bibliothèques classiques* : si votre projet porte jQuery, MooTools, Prototype, Backbone/Underscore ou Knockout (par des dépendances npm *ou* de simples balises `<script>`), leurs API apparaissent à la complétion. Les projets en jQuery 1.x ou 2.x reçoivent une pastille honnête de fin de vie, pas un rappel insistant.
- **Le plan du Navigateur (⌘7)** montre la structure du fichier pour 64 types ; cliquez pour y sauter.
- **La minicarte** — une silhouette du fichier entier le long de la barre de défilement de chaque éditeur ; cliquez ou faites glisser pour défiler. Le document entier tient toujours dans la bande : les lignes rétrécissent à mesure que le fichier grandit. Affichage ▸ Minicarte l’allume et l’éteint d’un coup pour tous les éditeurs ouverts.
- **Le défilement épinglé** — les déclarations qui englobent le haut de la vue (la classe, puis la méthode dans laquelle vous êtes descendu) restent épinglées au-dessus du texte, jusqu’à trois lignes du code lui-même ; cliquez-en une pour y sauter. La barre disparaît quand rien n’englobe la première ligne visible.
- **Aller au symbole (⌥⇧⌘O)** saute vers n’importe quelle fonction, classe, règle ou titre de tout le projet en tapant son nom, avec correspondance par préfixe, par majuscules internes ou par joker. L’index est borné et honnête : `node_modules` est ignoré, et sur un très gros projet la boîte de dialogue dit qu’elle a indexé les 2 000 premiers fichiers plutôt que de faire croire qu’elle a tout lu.
- **LSP** — ouvrez un fichier dont le serveur de langage est installé (typescript, gopls, rust-analyzer, pyright, …) et vous obtenez les diagnostics, les infobulles et l’accès à la définition. Les erreurs et avertissements du serveur sont aussi des lignes dans **Éléments à traiter** (⌘6), au nom du serveur (`[lsp:gopls]`), pour chaque fichier sur lequel le serveur s’est prononcé. Certains serveurs ne signalent que les fichiers que vous avez ouverts ; gopls signale tout le paquet. Il manque un serveur ? L’IDE propose la commande d’installation au lieu d’échouer en silence.

  ![Éléments à traiter listant deux erreurs de gopls, dont une dans un fichier jamais ouvert, avec le compte ✕ 2 ⚠ 0 dans la barre d’état](images/lsp-action-items.png)

- **Symboles de ce fichier** — Naviguer ▸ Aller au symbole dans ce fichier… met `@` dans la Recherche rapide et liste les fonctions, classes et règles du fichier avec leurs lignes ; tapez après le `@` pour affiner, Entrée pour y sauter. C’est le plan que montre le Navigateur, avec une recherche.
- **Mettre en forme** (Source ▸ Mettre en forme ; ⇧⌥F, l’accord de VS Code, sous macOS) met en forme HTML, CSS, JSON et YAML avec les outils de mise en forme de l’éditeur, et un fichier JavaScript, TypeScript, Vue, Svelte, Astro ou GraphQL avec le Prettier du projet quand le projet en configure un. Un projet qui n’en configure pas en est averti dans la barre d’état, qui nomme la porte qui met en forme avec les réglages par défaut de Prettier (clic droit, puis Formater avec Prettier) ; le texte que vous tapez pendant que Prettier tourne n’est jamais écrasé.
- **Activer/désactiver le commentaire de bloc** (⇧⌥A ; Shift+Alt+A, et Ctrl+Shift+A sous Linux) entoure la sélection, ou la ligne du curseur, des délimiteurs de bloc du langage, et les retire à nouveau. Une plage qui contient déjà un délimiteur est refusée plutôt que cassée, et un langage sans commentaire de bloc le dit. **Affichage ▸ Retour automatique à la ligne** (⌥Z / Alt+Z) renvoie à la ligne les lignes longues dans tous les éditeurs du langage du fichier, et s’en souvient.
- **Les extraits de votre équipe** — les fichiers `.vscode/*.code-snippets` que porte un dépôt sont proposés à la complétion : tapez un préfixe, pressez ⌃Space, et la ligne se lit *préfixe — Nom (description)* avec le fichier de l’extrait à côté. L’accepter insère le corps avec ses taquets de tabulation (Tab passe de l’un à l’autre), ses miroirs, ses variables et ses transformations. Un extrait n’est proposé que dans les langages que nomme son `scope`.
- **La fenêtre des tests (⌥⌘2)** montre tous les tests du projet *avant que quoi que ce soit ne s’exécute*, et lance un test, un fichier ou la totalité.
- **`.editorconfig` est respecté** — pendant la frappe et à l’enregistrement. `indent_style`, `indent_size` et `tab_width` décident de ce qu’écrivent Tab, Entrée et la réindentation : un projet à tabulations reçoit des tabulations et un projet à quatre espaces reçoit quatre espaces, par fichier et par section de motifs ; chaque enregistrement applique `trim_trailing_whitespace` et `insert_final_newline`. Une modification de `.editorconfig` atteint les éditeurs ouverts en une ou deux secondes. Un caractère de tabulation déjà présent dans le fichier reste dessiné à la largeur de tabulation réglée dans les Options, et `charset` et `end_of_line` ne sont pas appliqués. Vos appareils de formatage (GLOSS et les autres) font le reste.
- **Le `.vscode/settings.json` d’un dépôt est respecté de la même façon** : `editor.tabSize`, `editor.insertSpaces` et `editor.indentSize` décident de l’indentation, `files.trimTrailingWhitespace` et `files.insertFinalNewline` (quand ils valent `true`) s’appliquent à l’enregistrement, et un bloc de langage comme `"[typescript]": {…}` les remplace pour son langage. Là où le projet a aussi un `.editorconfig`, c’est le `.editorconfig` qui l’emporte partout où les deux disent quelque chose. `editor.detectIndentation` de VS Code, qui laisse l’indentation propre d’un fichier l’emporter, n’a pas d’équivalent ici. Le premier élément de ses `editor.rulers` est l’endroit où l’éditeur dessine sa ligne de marge droite, `editor.wordWrap` à `"on"` ou `"off"` active ou désactive le retour à la ligne des fichiers de ce projet, `files.exclude` cache ce qu’il nomme dans les arborescences du projet (un fichier caché s’ouvre toujours par son nom et est toujours versionné), et **Rechercher dans les projets** passe ce que nomment `files.exclude` et `search.exclude`.
- **Vos propres réglages de VS Code** passent une fois, quand vous le demandez : **Outils ▸ Importer les réglages de VS Code…** lit votre `settings.json` personnel de VS Code (VS Code, Insiders ou VSCodium) et liste chaque réglage qu’il reconnaît avec ce qu’il devient ici — indentation, retour à la ligne, règles, affichage des espacements, nettoyage à l’enregistrement, Formater à l’enregistrement, la minicarte, le défilement épinglé et l’enregistrement automatique. Les réglages qui signifient exactement la même chose ici commencent cochés, les réglages proches disent en quoi ils diffèrent, et Appliquer n’écrit que ceux qui sont cochés ; tout le reste du fichier est compté, jamais affiché ni copié.
- **Les extensions qu’un dépôt recommande** — les extensions VS Code ne s’installent pas ici ; **Outils ▸ Extensions VS Code recommandées…** répond donc à la question que pose un `.vscode/extensions.json` : pour chaque extension recommandée, ce qui fait ce travail dans NMOX Studio (une fonction intégrée, une fenêtre, un appareil du rack, un serveur de langage et s’il est installé), ou le fait que rien ne le fait. Une extension qu’il ne connaît pas est dite inconnue, jamais devinée.

### Développer l’abréviation (⌥⌘E)

Tapez une abréviation Emmet et pressez **⌥⌘E** : `ul>li*3` devient la liste complète. Cela marche en HTML, dans les gabarits Angular et — dans sa forme CSS — à l’intérieur des blocs `<style>` et des attributs `style`, où la découpe est bornée à la région pour qu’elle n’avale jamais le balisage autour. Une abréviation que le produit ne reconnaît pas est refusée et laisse votre texte intact.

### Jetons de conception (propriétés personnalisées)

Taper `var(` propose les jetons déclarés dans les vraies feuilles de style de votre projet, chacun avec sa pastille de couleur et l’endroit où il est déclaré. **⌘-clic** sur un usage de `var(--jeton)` saute à sa déclaration. Les couleurs sont peintes telles qu’elles sont — hex, `rgb()`, `hsl()`, noms, et aussi `oklch()`, `lab()` et `color-mix()` — et **⌘-clic** sur un littéral de couleur ouvre un sélecteur qui le remplace dans la forme où vous l’avez écrit.

### L’attribut class connaît vos feuilles de style

Taper dans `class="…"` propose les classes que votre projet définit réellement, en indiquant de quelle feuille elles viennent ; **⌘-clic** sur une classe saute à sa règle, et **⌘-clic** sur un sélecteur `.classe` saute à son premier usage dans le balisage. **Renommer la classe…** renomme dans tout le projet — jetons entiers seulement, avec le compte par fichier — et refuse à voix haute si le nouveau nom existe déjà ou s’il reste des modifications non enregistrées.

### Exécuter le script, depuis le curseur

Dans la section `scripts` d’un `package.json`, **Exécuter le script** exécute la ligne où se trouve le curseur — via la même confirmation de confiance de l’espace de travail et le même ■ que n’importe quelle autre exécution.

### Les clés d’environnement, de plein droit

Taper `process.env.` ou `import.meta.env.` propose les clés que votre famille de fichiers `.env` définit vraiment, et **⌘-clic** saute à la ligne qui déclare la clé. Les valeurs sont affichées tronquées : le rappel est là, le secret non.

### Les traductions de votre projet

Les catalogues de traduction d’un projet web sont des données que l’éditeur lit, comme vos feuilles de style et votre `.env`. **Outils ▸ Vérifier les traductions…** trouve les catalogues (i18next, vue-i18n, svelte-i18n, le XLIFF d’Angular, Lingui, Paraglide, react-intl ou celui de l’I18n Kit), choisit la langue source et signale trois choses, en soulignements et en tâches : **manquant** (les formes plurielles et contextuelles sont comparées sur leur clé de base), **identique à la source** (copié plutôt que traduit) et **espace réservé divergent** — celui-là est une erreur, car une traduction dont l’ensemble `{{name}}` ou `%s` diffère de la source est cassée. Un quatrième constat, **inutilisé**, n’apparaît que sur un recensement complet.

### Les liens de votre documentation

Un README se lit sur GitHub, et un lien qui n’y mène nulle part est trouvé par le lecteur suivant, pas par vous. **Outils ▸ Vérifier les liens Markdown…** lit chaque fichier Markdown du projet visé et vérifie chaque lien et chaque image relatifs comme GitHub les affichera : le fichier ou le dossier nommé doit exister, et un `#heading` doit être un titre de ce fichier selon la règle d’ancre de GitHub (en minuscules, ponctuation retirée, espaces changées en tirets, un titre répété numéroté `-1`, `-2`). Un lien qui ne mène nulle part est une erreur ; un titre manquant, et un lien qui sort du projet, sont des avertissements. Ils arrivent en soulignements sur le lien et en lignes dans les tâches, et la barre d’état résume le passage (`Liens Markdown : 12 fichiers, 148 liens, 1 ne mène nulle part`).

Les liens munis d’un schéma (`https:`, `mailto:`) ne sont pas vérifiés : rien ne quitte votre machine. Ni ce qui se trouve dans un bloc de code ou un code en ligne, puisqu’un lien dans un exemple est un exemple, ni le fragment d’un lien vers un fichier source (`app.js#L10` est l’ancre de ligne de GitHub). Un lien qui commence par `/` se lit depuis la racine du projet, comme GitHub le lit.

### Les gabarits Angular, de plein droit

Les fichiers `.component.html` s’ouvrent avec leur propre coloration de gabarit, les blocs `@if`/`@for` et les directives structurelles à la complétion. Installez l’Angular Language Service et le typage des gabarits arrive vraiment : écrivez mal un nom de propriété et le compilateur d’Angular lui-même vous propose le bon. **⌘B** dans un gabarit saute à la définition, et le menu contextuel passe entre le composant, son gabarit, ses styles et son test.

### Les composants Vue et Svelte, de plein droit

Les fichiers `.vue` et `.svelte` s’ouvrent avec leur propre coloration, leur propre complétion (les runes pointées de Svelte 5 comprises) et Emmet dans leurs blocs de gabarit. Les diagnostics de Vue arrivent réellement dans l’éditeur, par le serveur de langage de Vue.

### Le débogage avec de vrais points d’arrêt

Cliquez dans la marge pour poser un point d’arrêt, puis appuyez sur F5. Quand rien n’est en cours de débogage, F5 démarre le débogage : il propose les configurations du `.vscode/launch.json` du projet s’il y en a, et sinon débogue l’entrée du projet lui-même (**Déboguer ▸ Déboguer Projet principal**). Quand un programme est en pause, la même touche le fait continuer. Si le projet n’a ni configuration ni entrée, la barre d’état le dit et renvoie vers « Déboguer le fichier ». Pour ne déboguer que le fichier ouvert dans l’éditeur, appuyez sur ⇧⌘F5, choisissez **Déboguer ▸ Déboguer le fichier** ou faites un clic droit → **Déboguer le fichier (points d’arrêt)**, et le programme s’arrête là — avec la pile, les variables et l’évaluation d’expressions. JavaScript et TypeScript marchent d’origine grâce à l’adaptateur embarqué ; Python passe par debugpy et Go par delve, que vous installez vous-même. Un dépôt qui porte `.vscode/launch.json` offre une autre porte : tapez le nom d’une configuration dans la Recherche rapide, et Entrée démarre le `program` Node ou Python de cette configuration dans son `cwd`, avec ses `args`, son `env` et son `envFile` et le runtime qu’elle nomme (`runtimeExecutable` et `runtimeArgs`, si bien qu’une configuration `npm run dev` ou `tsx` démarre telle qu’elle est écrite), s’attache à un processus `node --inspect` de cette machine, ou ouvre l’`url` d’une configuration Chrome avec son `webRoot`. `"program": "${file}"` est le fichier que montre l’éditeur, et une `preLaunchTask` qui nomme une tâche de `.vscode/tasks.json` s’exécute d’abord : le débogueur démarre quand la tâche a réussi. Une configuration qui fixe quoi que ce soit que le débogueur ne peut pas transmettre est refusée par son nom dans la barre d’état au lieu d’être démarrée sans. **Déboguer dans Chrome** fait de même pour une page : les points d’arrêt de votre source s’arrêtent dans l’IDE pendant que le navigateur tourne sur un profil jetable. Tout passe d’abord par la confirmation de confiance de l’espace de travail.

### Le débogage dans le navigateur

Le JavaScript du navigateur se débogue pareillement : clic droit sur un fichier `.html`, `.js` ou `.ts` → **Déboguer dans Chrome (points d’arrêt)**. Les points d’arrêt posés dans l’éditeur arrêtent le code qui tourne *dans le navigateur*, avec la même pile et les mêmes variables. Le navigateur suit la source la plus vivante : si un périphérique de service annonce déjà une URL pour le projet, c’est cette page qui s’ouvre ; sinon un `.html` s’ouvre depuis le disque. Un script seul sans serveur n’a pas de page — la ligne d’état le dit au lieu de deviner. Chrome démarre sur un profil jetable, le vôtre reste intact. Les **Web Workers** se déboguent aussi : chaque `new Worker(…)` devient sa propre session.

### Présenter et partager

**Affichage ▸ Mode présentation** agrandit d’un coup tous les éditeurs, la page du navigateur intégré, la fenêtre de sortie et le terminal — et remet tout exactement comme c’était en sortant. **Affichage ▸ Afficher les frappes** montre en grand l’accord que vous venez de presser, mais jamais ce que vous tapez. **Édition ▸ Copier en Markdown** copie la sélection en bloc délimité avec la bonne étiquette de langage, et sa variante **avec lien** ajoute le lien GitHub vers ces mêmes lignes. **Édition ▸ Ouvrir sur GitHub** et **Édition ▸ Copier le lien GitHub** (aussi au clic droit, dans l’éditeur et dans l’arborescence du Studio de projet) donnent le même lien sans le bloc : la ligne du curseur ou les lignes de la sélection, un fichier, ou un dossier (sa page `tree` ; le dossier racine du projet est la page d’accueil du dépôt). Ouvrir passe par votre propre navigateur, où vous êtes connecté, si bien que blame et les commentaires de revue fonctionnent. Un fichier hors d’un dépôt git, un dépôt sans `origin` ou un origin qui n’est pas GitHub est refusé dans la barre d’état sans rien copier, de même qu’un éditeur aux modifications non enregistrées, puisque le lien montrerait d’autres lignes que celles que vous voyez. **Équipe ▸ Nouvelle pull request sur GitHub** (aussi dans le menu de la pastille git) ouvre dans votre navigateur la page New Pull Request de GitHub lui-même pour la branche que vous avez extraite : l’étape d’après un push, sans chercher le dépôt et la branche à la main. Un HEAD détaché est refusé, puisqu’il n’a aucune branche à proposer. **Outils ▸ Enregistrer la capture d’écran…** peint la fenêtre entière au double de la taille, avec des variantes pour l’onglet d’édition seul, pour le presse-papiers, et pour copier l’arborescence du projet en Markdown.

<a id="6-the-studios"></a>
## 6. Les studios

### Accès au clavier et au lecteur d’écran

Chaque commande du rack porte un nom accessible, et cela est vérifié à chaque compilation. Les boutons rotatifs sont des curseurs qui répondent aux flèches, à Début et à Fin ; les boutons répondent à Espace et Entrée, y compris ceux qui sont grisés, qui disent pourquoi ils refusent ; les LED et les afficheurs annoncent leur état. Tab retourne le rack, sauf quand le focus est sur une commande, où il cède la place au parcours normal.

### Git, sur la barre d’état

La pastille **⎇ branche** montre sur quelle branche vous êtes et combien de fichiers ont changé ; elle se lit sur le disque, donc elle ne coûte aucun processus. Un clic ouvre l’historique complet, et le menu porte **Afficher les modifications**, **Annoter**, les pull requests via votre propre `gh`, et **Rédiger le message de commit avec KVASIR…**.

Après elle, `↑2 ↓1` sont les commits que votre branche a et que son amont n’a pas (à pousser), et l’inverse (à tirer), affichés seulement s’ils ne sont pas nuls et seulement pour une branche qui a un amont. Son menu commence par **Changer de branche…**, **Valider…**, **Tirer (pull)…** et **Pousser (push)…**, les boîtes de dialogue du module git lui-même.

À côté de la pastille, une note plus discrète répond à la question que vous posez le plus souvent : qui a écrit la ligne où se trouve le curseur ? `Ada Lovelace, il y a 3 jours · Fix the parser` suit le curseur, dans votre langue, et son infobulle nomme le commit et la date. Un clic propose **Afficher les annotations** (celles du fichier entier, le même **Annoter** que propose la pastille), **Ouvrir le commit sur GitHub** (la page du commit lui-même, quand origin est un dépôt distant GitHub) ou **Copier l’identifiant du commit** ; sur une ligne pas encore validée, le clic mène directement aux annotations. La note interroge git une fois par version enregistrée du fichier, jamais au démarrage et jamais pour un fichier hors d’un dépôt, et ne dit rien d’un fichier que git ne suit pas. Une ligne que vous avez modifiée sans la valider affiche **Pas encore validé**. Tant que le fichier a des modifications non enregistrées, la note affiche **Auteur de la ligne : modifications non enregistrées** au lieu d’un nom, car git lit le fichier tel qu’il est enregistré, et la ligne 40 à l’écran n’est pas forcément la ligne 40 sur le disque ; enregistrez, et le nom revient. **Affichage ▸ Auteur de la ligne** masque et réaffiche la note.

### Tableau de tâches (⌥⌘1)

Un kanban par projet enregistré dans `.nmoxtasks.json`, à côté de votre code et versionné avec lui. Faites glisser les cartes ou déplacez-les au clavier : **⌘↑/⌘↓** les réordonne et la carte déplacée garde le focus. Les limites d’en-cours sont des conseils, pas des barrières : l’en-tête rougit et rien ne vous arrête. Le bouton **Vue d’ensemble** échange les colonnes contre un tableau de bord — en-cours, terminé aujourd’hui et cette semaine, flux par jour, cartes qui vieillissent — et l’horloge (**Démarrer le chrono**) mesure le temps réel par carte, avec une seule horloge en marche sur tout le tableau. **Standup** transforme tout cela en un rapport prêt à coller.

### Studio de blocs (⌥⌘5)

Composez de vrais Web Components avec des pièces typées qui s’emboîtent, à la manière de Scratch : les imbrications illégales sont refusées, le code est engendré en un élément personnalisé autonome, et cliquer une pièce surligne ses lignes. Un serveur d’aperçu en mémoire montre le composant pour de vrai, composé avec les autres composants valides de votre bibliothèque. L’aller-retour est exact : réengendrer ce qui vient d’être lu redonne le même fichier, octet pour octet.

### Studio d’API (⌥⌘8)

Collections, requêtes, environnements à `{{variables}}` et tests, enregistrés dans `.nmoxapi.json` — l’identifiant Bearer ou Basic d’une requête est gardé dans le trousseau, pas dans ce fichier ; la valeur d’une variable est dans le fichier, sauf si vous cochez « Secrète » dans « Variables… » : elle est alors gardée dans le trousseau elle aussi, le fichier ne garde que son nom, et un curl ou un `fetch` copié laisse `{{name}}` tel quel. Chaque réponse reçoit une note de sécurité tirée de ses en-têtes. Importez depuis curl, `.http`, OpenAPI, Postman, Insomnia et HAR ; exportez en `.http` et copiez en curl ou en `fetch`, variables déjà résolues.

**Exécuter la collection** envoie dans l’ordre toutes les requêtes d’une collection et montre ce que chacune a donné. Dans l’onglet « Corps », « Formulaire » envoie des textes et des fichiers (`multipart/form-data`), et « Fichier » envoie un seul fichier comme corps entier ; avant qu’un fichier parte pour la première fois vers un serveur, une question nomme les deux. Dans l’onglet « Conserver », une requête prend une valeur dans sa réponse, comme le jeton d’une connexion, et les suivantes l’utilisent sous le nom `{{name}}` ; les cookies circulent comme dans un navigateur. Tout cela ne vit qu’en mémoire, l’onglet « Session » en donne la liste, et une valeur conservée ne part pas vers un autre serveur sans une question.

**Utiliser une connexion OAuth 2**, dans l’onglet « Auth », envoie le jeton que conserve la connexion de la collection, ou ajoute cette connexion pour que vous la remplissiez dans l’onglet « Corps ». Quand une personne se connecte, une question nomme d’abord la page et l’adresse qui recevra le code, puis le navigateur s’ouvre. Le secret client est une variable secrète de votre trousseau, et le jeton ne vit qu’en mémoire. Quand il expire, renvoyez la connexion.

### Studio de bases de données (⌥⌘7)

SQLite, PostgreSQL, MySQL, MariaDB, MongoDB et CouchDB, pilotes inclus et mots de passe dans le trousseau. La console connaît le moteur, chaque instruction a sa propre grille de résultats, et les lignes s’éditent dans la grille même lorsqu’il y a une clé primaire — avec un aperçu des UPDATE exactes avant de les appliquer, et une raison honnête quand quelque chose est en lecture seule. Export en CSV ou JSON, formules neutralisées.

### Studio de contrats (⌥⌘6)

L’arbre des artefacts Foundry et Hardhat, un **Interagir** guidé par l’ABI avec retours et annulations décodés, un panneau **Surveiller** qui suit blocs et événements, et **Supervision** avec la table de gaz, les verdicts de taille EIP-170 et le carnet d’adresses. **Jamais de clés privées** : les envois passent par les comptes déverrouillés d’un réseau local, et les URL secrètes vivent dans le trousseau.

### Concepteur d’infrastructure (⌥⌘9)

Une toile pour DigitalOcean, Hetzner et Cloudflare : synchronisez ce qui existe réellement, rafraîchissez pour voir les écarts, détruisez une pile avec son coût sous les yeux. Les câbles illégaux refusent à voix haute en expliquant pourquoi, et pendant qu’une opération dans le nuage tourne, la toile se verrouille avec un bandeau qui le dit.

### Hub Ops (⌥⌘U)

![Le Hub Ops — cette machine, un hôte réel et deux serveurs simulés en éventail, un déploiement relu comme nœud de service, et l’inspecteur avec ses faits, jauges, relations et suivi de déploiement](images/ops-hub.png)

Le Concepteur d’infrastructure est ce que vous voulez voir exister ; le Hub Ops (**Fenêtre ▸ Hub Ops**) est l’image vivante de ce qui existe : les serveurs que vous pouvez joindre, avec cette machine à gauche. **Nouveau serveur…** en demande un à DigitalOcean ou Hetzner avec le jeton du Concepteur d’infrastructure, affiche le prix avant confirmation, et les événements racontent chaque étape observée. **mosh** et **ssh** ouvrent une session dans le terminal de l’IDE. **Déployer…** construit le Dockerfile du projet visé sur l’hôte et le lance ; les commandes exactes sont montrées d’abord, avec **Annuler** par défaut. Chaque hôte joignable est sondé toutes les 15 s (charge, mémoire, disque, conteneurs), et les liens sont en trait plein si observés, en tirets si inférés, en pointillés si déclarés. **Ajouter un hôte…** sert pour un serveur déjà à vous ; **Simulation** est un fournisseur fictif, marqué et sans facture.

La molette zoome, glisser déplace la vue, et **Ajuster** recadre tout. Un service a ses **Journaux**, son **Shell** et **Revenir en arrière…**, qui relance l’image précédente : rien n’est envoyé ni construit, et Entrée répond **Non**. Le Hub tient son propre `known_hosts` sous `~/.nmox/ops/` et n’écrit jamais dans le vôtre.

### IRC (⌥⌘3)

Un client complet dans l’IDE : TLS avec vraie vérification du nom, SASL, extensions IRCv3, complétion par tabulation, surlignages, URL qui s’ouvrent dans le navigateur intégré, journalisation sur disque, filtres à vous, et une liste de canaux que vous filtrez en tapant.

### Le site web embarqué

**Aide ▸ Site web de NMOX Studio (local)** sert le site du produit depuis son propre rack, sur l’interface locale. Il parle les quinze langues que parle l’IDE ; le sélecteur est en pied de page.

### Navigateur web (⌥⌘4)

Un vrai navigateur dans l’IDE, avec ses propres outils de développement — console, DOM, réseau, stockage, et des panneaux pour Vue, Svelte et Angular — parce que le moteur n’embarque aucun inspecteur et que celui-ci est le nôtre. Il connaît vos sources : désignez un élément, ouvrez la ligne qui l’a produit, restylez-le sur place, et la déclaration atterrit dans la feuille de style d’origine. Enregistrer un fichier recharge la page, et des tailles d’appareil réelles servent à éprouver votre mise en page adaptative.

Les pages en écritures complexes s’affichent mises en forme : l’arabe, le persan, l’ourdou (nastaliq compris), le kurde, le pachto, le sindhi, l’ouïghour, le syriaque, le thâna et le n’ko lient leurs lettres et se lisent dans leur propre ordre, les nombres dans le leur ; le hindi et les autres écritures indiennes (bengali, gurmukhi, gujarati, oriya, tamoul, télougou, kannada, malayalam, cinghalais), le thaï, le tibétain, le birman et le khmer placent leurs signes vocaliques et leurs ligatures ; et les accents écrits comme caractères séparés (comme macOS écrit les noms de fichiers) se posent sur leurs lettres. Le WebKit de JavaFX ne fait rien de tout cela par lui-même. Sous macOS et Windows, le navigateur active le moteur de texte complexe de WebKit, si bien que les champs de formulaire, les passages en gras et en italique, les paragraphes justifiés et les sélections se mesurent exactement. Sous Linux, où ce commutateur n’existe pas, le navigateur met lui-même le texte en forme et ajuste ses estimations de largeur aux polices installées par votre distribution, si bien qu’une phrase pleine de ligatures ou composée en nastaliq peut être décalée de quelques pixels. Le lao n’est pas mis en forme : le texte de JavaFX lui-même décale ses voyelles. L’hébreu, l’arménien, le géorgien et l’éthiopien s’affichent correctement d’eux-mêmes, niqqoud compris.

<a id="7-docker"></a>
## 7. Docker

L’onglet Docker est un tableau de bord : état du moteur, conteneurs, images, volumes et réseaux, avec démarrer, arrêter, consulter les journaux et nettoyer. Le module HARBOR du rack vous donne la même chose d’un coup d’œil. Et comme dit plus haut : lancez un conteneur Postgres, MySQL ou Mongo, et le Studio de bases de données vous propose une connexion toute prête.

L’onglet **Dockerize** génère un `Dockerfile` de qualité production, un `.dockerignore` et un fichier de composition taillés pour la chaîne d’outils de votre projet — Node, PHP-FPM avec nginx, et d’autres.

<a id="8-wizards-and-kits"></a>
## 8. Assistants et kits

Tous se trouvent dans *Nouveau fichier…* et dans le menu contextuel du projet, et tous sont **idempotents et n’écrasent jamais rien** : relancer l’un d’eux met à jour ce qui lui appartient et laisse vos modifications tranquilles ; ce qu’il ne peut pas réécrire atterrit à côté sous la forme d’un fichier `.suggested`.

### Kit des standards

`robots.txt`, `sitemap.xml`, le manifeste web, le `security.txt` du RFC 9116 et `humans.txt`, générés à partir de vos réponses.

### Kit PWA

Un jeu complet d’icônes forgé à partir d’une seule image, variantes masquables comprises ; un service worker lisible — coquille d’application ou réseau d’abord, à vous de choisir —, une page hors ligne, et le câblage de `index.html` qui relie le tout.

### Kit d’accessibilité

L’accessibilité comme point de départ, pas comme audit d’après-coup : `a11y.css` (un anneau de focus visible, un utilitaire pour le texte réservé aux lecteurs d’écran, des styles de lien d’évitement et un bloc pour qui préfère moins de mouvement), `A11Y-NOTES.md` avec le parcours au clavier et les questions qu’aucune automatisation ne tranche, et le câblage idempotent de `index.html` — la langue, le lien d’évitement, la feuille de style. Un viewport qui empêche le zoom est signalé, jamais réécrit ; ce que le kit ne peut pas réparer, il le dit sans y toucher.

### Kit d’internationalisation

Traduisible dès le premier jour, le frère du kit d’accessibilité : `locales/en.json` et `locales/es.json` (un catalogue par langue, les mêmes clés), un `i18n.js` sans dépendances qui applique le catalogue au balisage `data-i18n` (le texte d’un élément et, avec `data-i18n-alt`, `data-i18n-aria-label`, `data-i18n-title` et `data-i18n-placeholder`, les mots par lesquels une image ou un contrôle se fait entendre), garde `<html lang>` honnête et affiche une clé manquante telle quelle plutôt qu’un blanc silencieux ; plus `I18N-NOTES.md` — pas de fragments concaténés, `Intl` pour les dates et les nombres, le parcours de droite à gauche et la pseudo-localisation.

### Kit de contrats (Web3)

Choisissez une chaîne — Solidity avec Foundry, Soroban, Solana, CosmWasm, ink!, Cairo, Move, Bitcoin avec Miniscript, Clarity sur Stacks, Cardano avec Aiken ou TON avec Tact — et un nom de contrat, et le kit échafaude le démarrage éprouvé en conditions réelles : manifeste, contrat, test natif et un CONTRACT-NOTES.md qui nomme les modules du rack et les étapes à faire une seule fois. Les clés ne touchent jamais l’IDE.

### Kit classique

Ajoutez à n’importe quel code jQuery, MooTools, Prototype, Backbone avec Underscore ou Knockout, soit versionnés dans le dépôt (versions figées, sha256 consigné), soit en dépendances npm ; plus les échafaudages webpack, grunt, gulp ou bower.

<a id="9-quick-search-status-line-and-staying-oriented"></a>
## 9. Recherche rapide, barre d’état et garder le cap

### La pastille ⇄ en service

Une pastille **⇄ en service** apparaît dans la barre d’état dès que des serveurs tournent : l’exécution de l’IDE lui-même, les modules qui servent, et toute commande ayant imprimé une adresse locale. Cliquez et choisissez-en une : elle s’ouvre dans le navigateur intégré, ou dans celui du système quand cet onglet ne peut pas la prendre.

### ⌘I, le chercheur universel

Une seule boîte atteint vos projets (récents et connus), chaque module du rack — en sautant droit à ses commandes —, les **serveurs en marche** (Entrée l’ouvre dans le navigateur), les requêtes du Studio d’API, les connexions et les tables du Studio de bases de données, les contrats, les nœuds d’infrastructure, les cartes du Tableau des tâches, dont le résultat nomme la colonne où elles se trouvent, les **noms de commandes de VS Code** (*Format Document*, *Toggle Terminal*, *Git: Commit*, *Open Settings* — chacun listé sous *Commandes VS Code* à côté de l’action qui fait la même chose ici, si bien que son nom d’ici est celui que vous taperez la fois suivante), et les **scripts npm** du projet visé : tapez `dev` ou `test` et le résultat se lit *Exécuter le script : dev — vite* ; Entrée le lance avec le gestionnaire de paquets du projet (npm, yarn ou pnpm), exactement comme le ferait un double-clic dans l’Explorateur NPM — la confiance de l’espace de travail est demandée d’abord sur un projet que vous n’avez pas approuvé, l’exécution rejoint le ■ de la barre, et un serveur de développement qu’elle annonce allume la pastille ⇄. Dans un monorepo, ce sont les scripts que montre l’Explorateur NPM. Un dépôt qui porte `.vscode/tasks.json` liste ses tâches de la même façon — *Exécuter la tâche : build — make all* — et Entrée exécute la tâche derrière la même question de confiance, dans la fenêtre Output et sous le ■ de la barre ; une tâche shell s’exécute dans le shell que VS Code utiliserait (votre `$SHELL`, un shell de connexion sous macOS ; PowerShell sous Windows) ou dans celui que nomme son `options.shell` ; les tâches dont elle dépend par `dependsOn` s’exécutent d’abord, `${file}` est le fichier ouvert dans l’éditeur et une question `${input:…}` est posée avant que quoi que ce soit ne démarre ; une tâche qui a besoin d’une valeur que seul VS Code peut fournir le dit dans la barre d’état au lieu de s’exécuter. Le `problemMatcher` d’une tâche transforme sa sortie en problèmes dans Éléments à traiter et en soulignements ondulés dans l’éditeur, et une tâche ou une configuration de débogage qui dépend d’un observateur d’arrière-plan (`tsc -w`) démarre dès que le matcher de l’observateur dit qu’un cycle est terminé. Un nom de fichier, la sélection ou une réponse dans la ligne de commande d’une tâche shell est mis entre guillemets pour ce shell. Le `.vscode/launch.json` du dépôt liste ses configurations à côté — *Déboguer : Launch Program — ${workspaceFolder}/server.js* — et Entrée démarre le débogueur à points d’arrêt sur cette configuration après la même question de confiance. Les deux listes sont aussi dans les menus : **Exécuter ▸ Exécuter une tâche…** et **Déboguer ▸ Démarrer le débogage…**.

**Rechercher dans les projets (⇧⌘F) cherche dans votre code, pas dans ce que le dépôt ignore.** Dans un dépôt git, la recherche passe tout ce qu’ignorent les propres fichiers `.gitignore` du dépôt (celui de la racine et ceux des sous-dossiers) et `.git/info/exclude`, ainsi que `.git` lui-même — chercher le nom d’une fonction trouve donc `src/`, et non les copies de `node_modules` et de `dist/` que liste le `.gitignore` des modèles. Elle ne va jamais au-delà de ce que git ignore : un dossier que votre dépôt suit est parcouru, quel que soit son nom. Hors d’un dépôt, elle passe aussi les dossiers de build et de paquets que tout parcours du produit passe (`node_modules`, `dist`, `build`, `out`, `target`, `coverage`, `.next`, `.nuxt`, `.svelte-kit`, `.angular`, `.venv`, `__pycache__`). Les dossiers restent dans l’arborescence du projet ; seule la recherche les laisse de côté. Pour y chercher malgré tout, cochez **Rechercher dans les sources générées** dans la boîte de dialogue Rechercher dans les projets (le choix est mémorisé jusqu’à ce que vous le décochiez) ; Remplacer dans les projets n’offre pas cette case et ne réécrit jamais ce que le dépôt ignore. Votre fichier global d’exclusions git n’est pas lu : un chemin que lui seul ignore est donc bien parcouru.

### La barre d’état dit ce qui est vivant

À côté de la pastille des serveurs : le projet visé et sa chaîne d’outils, et la branche Git avec le nombre de fichiers modifiés. Tout cela se lit sur le disque ou dans des registres que le produit tient déjà — regarder ne coûte aucun processus. Tant que quelque chose que l’IDE vérifie a un problème, un compte **✕ 2 ⚠ 1** montre les erreurs et avertissements de chaque serveur de langage et de chaque outil ; cliquez dessus pour ouvrir Éléments à traiter.

### Le Plan de travail

C’est le port d’attache : projet courant, fichiers ouverts et récents, projets récents, et un lanceur pour chaque surface. Tant que quelque chose tourne, la section **EN COURS** ouvre la page — chaque commande que le produit a lancée pour vous, avec son adresse si elle en a annoncé une et depuis quelle heure elle tourne, plus chaque serveur qu’un module du rack fait tourner. Chaque ligne porte de vrais boutons **Ouvrir** et **Arrêter**, accessibles au clavier et au lecteur d’écran, si bien qu’une exécution peut être arrêtée sans abattre les autres. Tous les titres du Plan de travail sont de vrais boutons : Tab y arrive, Entrée ouvre. ⌘I atteint les mêmes exécutions : tapez « arrêter » et Entrée arrête exactement celle-là. Ce que vous avez arrêté vous-même se lit *arrêté* partout où son issue est rapportée, jamais comme un échec.

### Les raccourcis d’Emacs (et d’Eclipse, et d’IntelliJ)

Outils ▸ Options ▸ Raccourcis clavier (sous macOS, NMOX Studio ▸ Settings… ▸ Raccourcis clavier) change tout le profil : les déplacements et le couper-coller d’Emacs dans chaque éditeur, ou les jeux Eclipse et IDEA si c’est votre mémoire des doigts. Chaque raccourci NMOX (la famille ⌥⌘ des fenêtres, ⌘P Aller au fichier, ⌥⌘E pour Emmet, les accords de VS Code) est enregistré dans les cinq profils, si bien que changer de profil ne vous coûte jamais les raccourcis des studios. Une exception est voulue : dans le profil Eclipse, ⇧⌘E reste le *Switch to Editor* d’Eclipse, parce que quelqu’un qui a choisi Eclipse s’y attend.

**Le profil de raccourcis VS Code :** choisissez **VS Code** sous le même Raccourcis clavier ▸ Profile, ou tapez *Utiliser le profil de raccourcis VS Code* dans la Recherche rapide, et les accords propres à VS Code l’emportent partout où ce produit a l’action : F5 démarre ou fait continuer le débogage et ⌘P ouvre un fichier, tandis qu’un accord sans équivalent ici, ⌘B par exemple, reste sans action. Chaque action NMOX garde aussi un accord dans ce profil.

<a id="10-the-safety-nets-things-you-dont-have-to-do-anything-for"></a>
## 10. Les filets de sécurité (ce que vous n’avez rien à faire pour avoir)

### La résurrection de la session

Le rack photographie ce qui tourne toutes les quelques secondes. Un arrêt forcé, un plantage, un `kill -9` — au redémarrage, une bulle vous propose de relancer exactement la session perdue, en un clic.

### La garantie anti-orphelins

Quitter l’IDE tue tous les processus qu’il a lancés — serveurs de développement, interpréteurs, chaînes, surveillants —, TERM d’abord, KILL s’ils résistent, descendants compris.

### BLACKBOX et SONAR

Ajoutez **BLACKBOX** à votre rack et vous avez une boîte noire : chaque lancement et chaque sortie, avec les durées, les tendances et ce qui a changé depuis la dernière compilation au vert. Ce que vous avez arrêté vous-même se lit ARRÊTÉ — ni vert ni échec, et jamais ce qu’on demande à KVASIR d’expliquer. **SONAR** montre qui occupe vos ports, recoupé avec Docker, et tue d’un clic le squatteur du 3000.

### Des fichiers jamais écrasés

Les quatre fichiers de travail des studios (`.nmoxapi.json`, `.nmoxdb.json`, `.nmoxweb3.json`, `.nmoxinfra.json`) se rechargent quand vous les modifiez hors de l’IDE — mais si vous avez des changements non enregistrés, on vous demande ; rien n’est écrasé. Un fichier corrompu est mis de côté en `.bak` et signalé, jamais remplacé en silence.

### TypeScript sans compilation

Un projet dont l’entrée est `index.ts`, `main.ts` ou `src/index.ts` s’exécute depuis IGNITION avec le retrait de types de Node lui-même (`--experimental-strip-types`, dès Node 22.6 ; par défaut depuis 23.6 et 22.18 LTS). Le refus d’un Node plus ancien est traduit en la phrase qui nomme ce plancher.

### Votre langue

NMOX Studio parle quinze langues : English, Español, Français, Deutsch, Русский, Українська, Polski, Português (Brasil), Bahasa Indonesia, Filipino, Tiếng Việt, 简体中文, हिन्दी, עברית et العربية. Choisissez la vôtre dans **Options ▸ Général ▸ Langue** — chacune est écrite dans son propre nom, pour que vous trouviez toujours la vôtre. Le choix est inscrit dans vos réglages de lancement (`etc/nmoxstudio.conf`, sous forme d’argument `--locale`) et s’applique aussi à chaud. Ce qui change : les menus, les boîtes de dialogue, les infobulles, les barres d’état, l’accueil et les Options. Ce qui reste : le vocabulaire des façades du rack (GO, STOP, EXPLAIN — des étiquettes d’appareil, comme sur un synthétiseur), et les dialogues plus profonds de la plateforme, qui n’ont pas encore de traduction. Vous n’aurez peut-être jamais à choisir : une installation neuve parle déjà la langue de votre système, et depuis un pays que nous n’avons jamais nommé — Taïwan, Singapour, le Portugal et le Québec atterrissent dans leur langue et non en anglais, parce que les catalogues portent le nom d’une langue et jamais celui d’un pays.

### La vérification quotidienne des mises à jour

Discrète, une fois par jour : s’il existe une version plus récente, une notification vous mène au gestionnaire de modules, sur son onglet des mises à jour, où le centre de mise à jour installe les nouveaux modules sur place. Se coupe dans Options ▸ Général.

<a id="11-learning-spaces"></a>
## 11. Espaces d’apprentissage

### Vérifier votre travail

Certains espaces portent des points de contrôle : choisissez-en un et **Fichier ▸ Vérifier mon travail** vérifie vraiment les exercices — ce que disent les fichiers est contrôlé en Java pur, y compris les contrôles d’*absence*, qui sont la façon de vérifier « vous avez changé le titre » : le texte original de l’exemple doit avoir disparu. Ce que disent les commandes passe par la chaîne d’outils de l’espace lui-même. Chaque ✗ répond avec l’indice de l’espace, et en cas d’échec le rapport propose **Expliquer avec KVASIR…** : les points échoués et, pour un contrôle de fichier, votre propre fichier, plafonnés, sous un consentement qui dit exactement ce qui part. La réponse se lit comme celle d’un tuteur : quoi changer, puis relancez les contrôles.

### Vos propres tutoriels

Déposez un fichier `*.json` dans `~/.nmox/learn-catalog.d/` et il rejoint le sélecteur, avec le même schéma que ceux livrés ; un `slug` identique remplace celui de la maison. Vous enseignez ? Écrivez en construisant : faites de l’exercice un projet normal, et **Fichier ▸ Exporter comme espace d’apprentissage…** produit ce fichier pour vous — les fichiers d’exemple, votre `TUTORIAL.md`, le pilote d’exécution et vos points de contrôle —, validé contre l’analyseur du sélecteur avant d’être écrit, si bien que ce que vous remettez à vos élèves est exactement ce que leur sélecteur chargera.

### Le catalogue

*Nouvel espace d’apprentissage…* propose 93 tutoriels livrés — langages, cadres et bibliothèques. Chacun engendre un petit projet d’exemple, un tutoriel guidé et un rack déjà câblé avec un **vrai interpréteur** : vous tapez dans le rack et un interpréteur vivant répond. Le bouton ENGINE choisit parmi 37 interpréteurs ; s’il en manque un, le bouton INSTALL l’installe sur place en affichant l’avancement à l’écran. Les espaces vivent dans `~/.nmox/learn`, à l’écart de votre vrai travail.

### Premiers pas, sur l’accueil

Une quatrième colonne liste les six premiers gestes — ouvrir un projet, lancer quelque chose dans le rack, voir un serveur s’allumer, interroger KVASIR sur du code, essayer un espace d’apprentissage, pointer un agent vers l’IDE — et coche chacun à partir de registres que le produit tient déjà. Chaque ligne est une porte : un clic ouvre la fenêtre ou l’action. Une coche ne se décoche jamais ; la colonne disparaît quand les six sont faits, ou quand vous appuyez sur **Masquer cette liste**.

### Les trois réponses du menu Aide

**Nouveautés…** donne les notes de la version que vous exécutez, incluses dans la compilation ; au premier démarrage après une mise à jour, elles s’ouvrent seules sur ce que votre installation n’avait pas vu. **Signaler un problème…** compose un rapport avec votre environnement et les quarante dernières lignes du journal, déjà caviardées — votre dossier personnel devient `~`, votre identifiant `<user>`, tout ce qui ressemble à un secret `[redacted]` — ; vous l’éditez, puis **Ouvrir sur GitHub** préremplit un ticket que vous envoyez vous-même, ou vous le copiez. Le produit n’envoie jamais rien de lui-même. **Raccourcis clavier…** liste chaque raccourci NMOX de votre profil actif, lu sur le clavier en marche, de sorte qu’il ne peut pas dériver de ce que font les menus. **Poser une question…** ouvre la page des questions du projet dans votre navigateur ; l’application n’envoie rien.

<a id="12-when-somethings-wrong"></a>
## 12. Quand quelque chose ne va pas

### Le Docteur de l’environnement

Dans le menu Outils, il sonde en direct 66 outils externes — node, npm, docker, forge, composer, gopls… — et montre la version trouvée ainsi que la commande d’installation de ce qui manque.

### Des murs avec une porte

S’il manque un serveur de langage ou un outil, l’IDE vous dit quelle commande lancer, ou propose de la lancer ; jamais un échec sec. TypeScript 7 ne livre pas de tsserver, donc l’éditeur démarre le serveur de langage propre à TypeScript 7 (`tsc --lsp`) : le vôtre tout de suite, celui d’un projet dès que vous faites confiance au projet. TypeScript 5 et 6 sont servis comme avant. Si un port est pris, l’erreur nomme le processus qui s’y est installé, et SONAR le déloge.

### Un GO qui ne fait rien

Regardez son écran : les modules s’expliquent avec des mots, et l’infobulle du bouton GO montre la commande exacte qu’il lancerait, pour que vous puissiez l’essayer dans un terminal.

### L’application s’ouvre sur rien (macOS)

Ni fenêtre ni erreur, au premier lancement après l’installation : sur une version signée, cela ne devrait pas arriver. Si c’est le cas, la copie est endommagée ou a été modifiée après le téléchargement — vérifiez avec `codesign --verify --deep --strict "/Applications/NMOX Studio.app"` et retéléchargez si la commande échoue. Les journaux vivent sous `~/Library/Application Support/nmoxstudio/…/var/log/` si vous devez ouvrir un ticket.

<a id="appendix-the-files-nmox-studio-writes-and-what-to-commit"></a>
## Annexe : les fichiers que NMOX Studio écrit (et ceux à versionner)

Tout ce que l’IDE conserve d’un projet est un fichier JSON lisible à la racine du projet, conçu pour être partagé avec votre équipe.

| Fichier | Ce qu’il contient | Le versionner ? |
|---|---|---|
| `.nmoxapi.json` | Collections, requêtes, environnements et tests du Studio d’API | **Oui** — votre collègue reçoit tout votre plan de travail |
| `.nmoxdb.json` | Connexions, requêtes enregistrées et historique | **Oui** — les mots de passe n’y sont *jamais* (mais dans le trousseau) |
| `.nmoxweb3.json` | Réseaux et carnet d’adresses du Studio de contrats | **Oui** — les URL secrètes n’y sont *jamais* (mais dans le trousseau) |
| `.nmoxinfra.json` | La toile d’infrastructure : nœuds, câblage, propriétés | **Oui** — les jetons n’y sont *jamais* (mais dans le trousseau) |
| `.nmoxtasks.json` | Le Tableau des tâches : colonnes, cartes, limites | **Oui** — l’équipe partage un tableau ; ignorez-le pour le garder personnel |
| `.gas-snapshot` | Les références de gaz de Foundry (GOVERNOR y veille) | **Oui** — c’est ainsi que les régressions de gaz sont vues en revue |
| `.env` | Vos variables d’environnement | **Non** — c’est tout l’objet de `.env` |
| `*.bak` | Un fichier de travail illisible, gardé pour vous | Non — récupérez ce qu’il vous faut, puis supprimez |

Modifiez l’un des quatre fichiers `.nmox*.json` hors de l’IDE, ou tirez les changements d’un collègue, et le studio correspondant se recharge tout seul — sauf si vous avez des changements non enregistrés, auquel cas il demande d’abord.

Hors du projet : `~/NMOX` est le plan de travail par défaut, les expériences vivent dans `~/.nmox/experiments`, les espaces d’apprentissage dans `~/.nmox/learn`, et l’état de l’IDE lui-même — disposition des fenêtres, patches du rack, préférences — dans le dossier utilisateur de la plateforme.
