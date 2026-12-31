# DECAPUS Famille — Application Android enfant

Petite application Android qui enveloppe le site web [DECAPUS Famille](https://decapus-famille.vercel.app)
et y ajoute ce que le web seul ne peut pas faire de maniere fiable :
**la localisation en arriere-plan**, le **verrouillage d'ecran a distance**
et le **blocage d'applications**, meme quand l'application est fermee ou le
telephone verrouille.

## Comment ca marche

1. Au premier lancement, l'enfant entre le code d'association a 6 chiffres
   (le meme que pour la version web).
2. L'app affiche ensuite le site DECAPUS Famille dans une vue integree
   (WebView) — memes fonctionnalites : SOS, recherche securisee, carte.
3. En parallele, un **service de localisation en arriere-plan** (Android)
   continue d'envoyer la position au serveur toutes les ~15 secondes, meme
   app fermee — via une notification permanente et transparente, visible en
   permanence par l'enfant.
4. Le meme service interroge aussi le serveur toutes les ~15 secondes pour
   savoir si un parent a demande un **verrouillage d'ecran** (via
   l'administrateur de l'appareil) ou si des **applications sont a bloquer**
   (via le service d'accessibilite, qui ramene l'enfant a l'ecran d'accueil
   des qu'une app bloquee s'ouvre).
5. A l'installation, l'app demande successivement 4 autorisations : la
   localisation, la localisation en arriere-plan, l'administrateur de
   l'appareil et le service d'accessibilite. Chacune ouvre un ecran systeme ;
   l'app reprend automatiquement la suite quand l'enfant revient dedans.

## Recuperer l'APK compile

Chaque modification poussee sur `main` declenche une compilation automatique
(GitHub Actions). Pour recuperer l'APK :

1. Va dans l'onglet **Actions** de ce depot.
2. Ouvre le dernier run de "Build APK" (coche verte).
3. En bas de la page, telecharge l'artefact **decapus-famille-enfant-apk**
   (fichier .zip contenant `app-debug.apk`).
4. Transfere `app-debug.apk` sur le telephone de l'enfant (par email, lien
   Drive, cable USB...) et installe-le (autoriser "Sources inconnues"/
   "Installer des applications inconnues" si demande par Android).

## Important apres l'installation

Pour que la localisation fonctionne vraiment en arriere-plan sur Android :

- Lors de la demande de permission de localisation, choisir
  **"Autoriser tout le temps"** (pas seulement "Uniquement lors de
  l'utilisation de l'app").
- Accepter la demande de **desactivation de l'optimisation de batterie**
  pour cette application (sinon Android peut arreter le service au bout
  d'un moment, surtout sur Xiaomi/Huawei/Oppo qui sont plus agressifs).
