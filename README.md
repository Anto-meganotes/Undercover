# Undercover

Jeu Undercover complet pour Android, développé en Kotlin avec Jetpack Compose. Une partie se joue de 3 à 10 personnes sur le même appareil, en mode passe-et-joue et entièrement hors ligne.

## Fonctionnalités

- 12 thèmes et 240 paires de mots en français : animaux, cuisine, métiers, sports, cinéma, musique, villes du monde, technologie, nature, école, maison et véhicules.
- Choix libre des thèmes et personnalisation des noms des joueurs, limités à 24 caractères.
- Attribution aléatoire des mots et de l’Undercover, avec affichage du thème pendant la manche.
- Révélation privée des mots, tours d’indices et votes secrets.
- Masquage automatique des écrans privés en arrière-plan et protection contre les captures d’écran.
- Sauvegarde de la configuration et de la partie dans le `SavedStateHandle` pour survivre à la recréation du processus.
- Confirmation avant de quitter une partie en cours.
- Protection contre les actions obsolètes et les doubles validations.
- Gestion des éliminations, des égalités et des manches supplémentaires.
- Dernière chance pour l’Undercover éliminé : retrouver le mot des civils parmi quatre propositions.
- Écran de victoire avec les deux mots et tous les rôles.
- Revanche avec une nouvelle paire de mots et un autre Undercover, puis modification de la partie.

## Déroulé d’une partie

1. Tous les joueurs reçoivent le même mot, sauf l’Undercover qui reçoit un mot proche.
2. Chaque joueur donne un indice sans prononcer son mot.
3. Les joueurs votent secrètement pour le suspect de leur choix.
4. En cas d’égalité, une nouvelle manche commence sans élimination.
5. Si un civil est éliminé, la partie continue tant que les civils restent majoritaires.
6. Si l’Undercover est éliminé, il peut encore gagner en trouvant le mot des civils.

## Compilation et tests

Prérequis : JDK 17 et Android SDK 35.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Les tests couvrent les règles du jeu, la sérialisation de l’état, la restauration du ViewModel, le masquage des écrans privés, les actions obsolètes, les revanches et le contenu des thèmes.

L’APK de débogage est généré dans `app/build/outputs/apk/debug/app-debug.apk`. Les APK release sont générés dans `app/build/outputs/apk/release/` : `app-release.apk` avec une signature configurée, ou `app-release-unsigned.apk` sans signature.

## Signature de la variante release

La configuration de signature lit quatre valeurs depuis les variables d’environnement ou depuis `local.properties`, qui est ignoré par Git :

```properties
UNDERCOVER_STORE_FILE=/chemin/vers/le/keystore.jks
UNDERCOVER_STORE_PASSWORD=mot-de-passe-du-keystore
UNDERCOVER_KEY_ALIAS=alias-de-la-cle
UNDERCOVER_KEY_PASSWORD=mot-de-passe-de-la-cle
```

Ne commit jamais ces identifiants. Sans ces quatre valeurs, `assembleRelease` vérifie la compilation mais produit un APK non signé. Avec celles-ci, la variante release utilise automatiquement le keystore fourni.

## Structure

- `game/` : modèle d’état sérialisable et moteur de règles indépendant d’Android.
- `data/WordRepository.kt` : thèmes et paires de mots.
- `ui/` : ViewModel avec sauvegarde d’état et écrans Jetpack Compose.
- `app/src/test/` : tests unitaires des règles, de la persistance et du contenu des thèmes.
