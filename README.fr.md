# Pilote

App Android qui laisse Claude utiliser ton téléphone. Tu lui demandes un truc, il lit l'écran, ouvre les applis, touche et écrit à ta place.

Tout tourne sur le téléphone : pas de PC, pas de root, pas de compte Pilote.

Projet perso, sans lien avec Anthropic.

## À lire avant

**Le lien de Pilote donne le contrôle du téléphone à celui qui l'a.** Ne le partage pas, ne le montre pas dans une capture ou une vidéo. S'il fuite, touche « Changer le code secret » dans l'app.

- Pilote ne fait rien tant que tu n'as pas touché Démarrer.
- Une liste d'applis protégées (à remplir avec ta banque, tes mots de passe) reste invisible et intouchable pour Claude.
- Ce que Claude lit à l'écran part dans ta conversation Claude.

## Installer

Il faut Android 8 ou plus, et Android 11 ou plus pour les captures d'écran.

1. Télécharge `pilote.apk` dans les [Releases](../../releases/latest) et installe-le.
2. Ouvre Pilote, touche « Activer l'accessibilité ». Si Android refuse : infos de l'appli, trois points en haut, « Autoriser les paramètres restreints ».
3. Choisis « Lien rapide », touche Démarrer, copie le lien.
4. Dans Claude : Personnaliser, Connecteurs, Ajouter un connecteur personnalisé, colle le lien.

Le plan gratuit de Claude permet un connecteur personnalisé, donc ça marche aussi.

Play Protect peut prévenir que l'app vient d'un développeur inconnu : elle n'est pas sur le Play Store. Le code est ici si tu veux vérifier ou la compiler toi-même.

### Garder le même lien

Le lien rapide change à chaque démarrage. Pour un lien fixe, crée un compte ngrok gratuit, colle la clé SSH de Pilote sur https://dashboard.ngrok.com/ssh-keys, puis écris ton domaine dans l'app.

### Avec Claude Code, sur le même Wi-Fi

    claude mcp add --transport http pilote http://IP:8765/CODE/mcp

## Ce que Claude peut faire

| Outil | Rôle |
|---|---|
| `phone_observe` | Lire l'écran en texte, avec une capture si besoin |
| `phone_act` | Enchaîner plusieurs gestes : toucher, écrire, défiler, ouvrir une appli, attendre |
| `phone_apps` | Lister les applis installées |

## Compiler

    ./build.sh

Sur Debian ou Ubuntu, sans Android Studio. Les paquets sont listés en haut du script. Le script crée ta propre clé de signature au premier lancement : garde-la pour toi, et désinstalle la version officielle avant d'installer la tienne.

## Le code

- `src/.../core/` : serveur MCP, HTTP, tunnel SSH
- `PilotService` : accessibilité, gestes, captures, garde-fous
- `Screen` : transforme l'écran en texte
- `lib/jsch-src` : JSch 0.1.55, modifié pour les signatures RSA SHA-2
- `stubs/` : signatures Android récentes, pour compiler seulement

## Licence

MIT. JSch garde sa licence BSD, dans `lib/JSCH-LICENSE.txt`.
