# Undercover

Jeu Undercover complet pour Android, développé en Kotlin avec Jetpack Compose. Une partie se joue de 3 à 10 personnes sur le même appareil, en mode passe-et-joue et entièrement hors ligne.

## Fonctionnalités

- 12 thèmes et 240 paires de mots en français : animaux, cuisine, métiers, sports, cinéma, musique, villes du monde, technologie, nature, école, maison et véhicules.
- Choix libre des thèmes et personnalisation des noms des joueurs.
- Attribution aléatoire et secrète des mots civils et de l’Undercover.
- Révélation privée des mots, tours d’indices et votes secrets.
- Gestion des éliminations, des égalités et des manches supplémentaires.
- Dernière chance pour l’Undercover éliminé : retrouver le mot des civils parmi quatre propositions.
- Écran de victoire avec les deux mots et tous les rôles, puis revanche ou modification de la partie.

## Déroulé d’une partie

1. Tous les joueurs reçoivent le même mot, sauf l’Undercover qui reçoit un mot proche.
2. Chaque joueur donne un indice sans prononcer son mot.
3. Les joueurs votent secrètement pour le suspect de leur choix.
4. En cas d’égalité, une nouvelle manche commence sans élimination.
5. Si un civil est éliminé, la partie continue tant que les civils restent majoritaires.
6. Si l’Undercover est éliminé, il peut encore gagner en trouvant le mot des civils.

## Compilation

Prérequis : JDK 17 et Android SDK 35.

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

L’APK de débogage est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

## Structure

- `game/` : modèle d’état et moteur de règles indépendant d’Android.
- `data/WordRepository.kt` : thèmes et paires de mots.
- `ui/` : ViewModel et écrans Jetpack Compose.
- `app/src/test/` : tests unitaires des règles et du contenu des thèmes.
