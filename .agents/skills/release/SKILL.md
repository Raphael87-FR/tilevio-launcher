---
name: release
description: Préparer une version de Tilevio Launcher, vérifier son APK signé et publier ou compléter sa release GitHub sur demande. Utiliser pour /release, un changement de version ou une release manquante sur un tag existant.
---

# Release Tilevio

Lire `docs/release.md`. Travailler sur `Raphael87-FR/tilevio-launcher`. Suivre séparément la version Android, le commit, le tag distant et la release GitHub avec son APK. Une PR fusionnée est déjà fermée. Une ancienne mention de tests en attente dans sa description ne la rouvre pas.

## Identifier le travail restant

- Vérifier `git status -sb`, `app/build.gradle.kts`, les tags locaux et distants, `gh release list` et `gh release view vX.Y.Z`. Distinguer une absence confirmée d’une erreur réseau ou de droits. Vérifier la PR associée avec `gh pr view` si nécessaire.
- Pour une nouvelle version, demander X.Y.Z si elle manque. Mettre à jour `versionName` et incrémenter `versionCode` une seule fois. Lancer les tests et builds du guide, vérifier les signatures et conserver l’APK signé avec son SHA-256 et la révision source.
- Pour une version déjà préparée, reprendre l’APK validé sans bump ni reconstruction. Vérifier sa provenance et comparer le contenu Git en cas de commit de fusion. Si le binaire manque ou diverge, le signaler avant toute substitution.
- Respecter les consignes Git du dépôt. Aucun commit, push ou changement de branche implicite. Ne jamais déplacer un tag. Si le tag distant manque, utiliser le SHA complet validé déjà présent sur GitHub comme cible de la release.

## Vérifier et livrer

1. Vérifier le manifeste de l’APK avec `aapt dump badging` (dev.tilevio.launcher, version et code attendus). Vérifier avec `apksigner` et comparer l’empreinte SHA-256 du certificat à celle de l’APK GitHub précédent. Arrêter en cas de divergence. Copier le fichier sous `tilevio-X.Y.Z.apk` dans un dossier temporaire.
2. Préparer les nouveautés en anglais depuis les changements visibles depuis la version précédente, avec les instructions d’installation du guide.
3. Raphaël gère les essais TV. Son feu vert de publication suffit, sans redemander les résultats. Respecter tout échec connu non résolu. Si seule la préparation est demandée, donner le chemin de l’APK et indiquer que la publication reste à faire.
4. Si la publication est demandée, suivre le guide. Réutiliser un brouillon ou compléter une release sans APK avec `gh release upload`. Si le fichier est déjà présent, comparer son contenu. Ne jamais écraser un fichier différent. Après une erreur, relire l’état distant avant de réessayer. Aucun envoi sur Google Play.
5. Contrôler le tag distant, le statut publié, les notes et la pièce jointe. Télécharger l’APK dans un autre dossier et le comparer avec `cmp`. Donner le lien GitHub et le résultat. Un tag seul ne termine pas la publication.
