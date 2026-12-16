# Vignette

Widget Android (12 ou plus récent) qui fait défiler les photos d'un dossier du téléphone.

- Cinq photos en fondu, une toutes les 6 secondes.
- Un nouveau tirage environ toutes les 30 minutes, ou en touchant le bouton du widget.
- La date en bas de la photo, ou « Il y a 3 ans » pour une photo prise le même jour.
- Un appui sur la photo l'ouvre en plein écran.
- Aucune permission, pas d'accès à Internet : seul le dossier choisi est lu.

## Obtenir l'APK avec GitHub

1. Mettre le contenu de ce dossier à la racine d'un dépôt GitHub, sur la branche `main` (le dossier `.github` compris).
2. L'onglet **Actions** compile l'application.
3. L'APK `Vignette.apk` apparaît dans **Releases**.

Chaque compilation est signée avec une nouvelle clé de test. Pour installer une version plus récente, désinstaller d'abord l'ancienne.

## Obtenir l'APK avec un ordinateur

Ouvrir le dossier dans Android Studio, puis **Build > Build APK(s)**.

## Installer

1. Ouvrir `Vignette.apk` sur le téléphone et autoriser l'installation depuis cette source.
2. Ouvrir Vignette, toucher **Choisir le dossier**, par exemple `DCIM/Camera`.
3. Toucher **Ajouter le widget**.
