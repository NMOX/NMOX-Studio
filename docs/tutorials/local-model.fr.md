# Tutoriel : Un modèle sur votre propre ordinateur

<!-- languages -->
[English](local-model.md) · [Español](local-model.es.md) · **Français** · [Deutsch](local-model.de.md) · [Русский](local-model.ru.md) · [Українська](local-model.uk.md) · [Polski](local-model.pl.md) · [Português (Brasil)](local-model.pt.md) · [Bahasa Indonesia](local-model.id.md) · [Filipino](local-model.tl.md) · [Tiếng Việt](local-model.vi.md) · [简体中文](local-model.zh.md) · [हिन्दी](local-model.hi.md) · [עברית](local-model.he.md) · [العربية](local-model.ar.md)
<!-- /languages -->

KVASIR peut répondre avec un modèle qui tourne sur cet ordinateur. Votre code reste
ici, sans compte et sans clé. L’étape la plus longue est le téléchargement.

## 1. Lancez un serveur avec un modèle

Ollama est le chemin le plus court. Installez-le depuis <https://ollama.com/download>,
puis tapez dans un terminal :

```bash
ollama pull qwen2.5-coder:7b
```

```bash
ollama ls
```

**Vous voyez :** le nom du modèle dans la première colonne. Il vous le faudra
exactement tel quel. Celui-ci est un téléchargement de 4,7 Go ; tout autre modèle de
la bibliothèque d’Ollama capable de converser convient aussi.

| Serveur | Comment le lancer | Adresse pour KVASIR |
|---|---|---|
| Ollama | son application, ou `ollama serve` | `http://localhost:11434/v1` |
| llama.cpp | `llama-server -hf bartowski/SmolLM2-135M-Instruct-GGUF:Q4_K_M --port 8080` | `http://localhost:8080/v1` |
| LM Studio | l’interrupteur **Start server** de son onglet **Developer** | `http://localhost:1234/v1` |

La ligne de llama.cpp télécharge un très petit modèle. Il montre que la connexion
fonctionne et n’aide pas à coder.

## 2. Dites-le à KVASIR

1. Sélectionnez quelques lignes de code, faites un clic droit et choisissez **Demander à KVASIR à propos de la sélection…**. Rien n’est encore réglé, et KVASIR le dit. Appuyez sur **Configurer KVASIR…**. Si KVASIR utilise déjà une autre IA, appuyez plutôt sur **Clé d’API…** dans la page de réglages **Rack et cloud**.
2. Choisissez **Your own model (OpenAI-compatible)** et saisissez l’adresse du tableau. Sous **Modèle pour Rapide**, saisissez le nom de la première étape.
3. Appuyez sur **Tester la connexion**.
4. Appuyez sur OK.

**Vous voyez :** *Le serveur à l’adresse localhost:11434 a répondu en tant que modèle qwen2.5-coder:7b.*

## 3. Posez une question

Saisissez une question sur les lignes sélectionnées. La première fois, KVASIR dit ce
qu’il envoie et à quelle adresse, et demande votre accord. La réponse arrive ensuite, et vous pouvez continuer.

Quand une exécution échoue, l’appareil KVASIR du rack répond avec le même modèle :
appuyez sur **EXPLAIN**.

## Si aucune réponse ne vient

| Ce que vous voyez | Ce que cela veut dire |
|---|---|
| *Rien n’écoute à l’adresse localhost:11434. Votre serveur de modèles est-il lancé ?* | Le serveur n’est pas lancé, ou il écoute sur un autre port. |
| Le serveur ne connaît pas le modèle | Le nom n’est pas celui que le serveur affiche. |
| Réponse trop longue après **Tester la connexion** | Le test attend 30 secondes, et un grand modèle peut mettre plus de temps à se charger. Appuyez sur OK et posez votre question : une question attend cinq minutes. |
| Rien pendant longtemps | La première réponse charge le modèle. KVASIR attend cinq minutes. |

Chaque nuit, les tests du produit demandent une réponse à un vrai Ollama et à un vrai
serveur llama.cpp. LM Studio décrit la même interface dans sa documentation ; KVASIR n’a
pas encore été essayé avec lui.
