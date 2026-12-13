<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>Créez un monde. Incarnez un personnage. Découvrez la suite.</strong></p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12+ · 10 languages</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">Télécharger pour Windows (MSI)</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">Version de test Android (APK)</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="../README.md#build-and-verify">Compiler les sources</a> · <a href="../docs/KNOWN_ISSUES.md">Problèmes connus</a></p>

<p align="center"><img src="../docs/assets/create-fr.png" alt="DeepFantasy" width="800" /></p>


<p align="center">DeepFantasy est un espace de fiction interactive assistée par IA pour Windows et Android. Créez des récits du quotidien, des aventures historiques, des futurs imaginaires ou vos propres univers. Les joueurs partagent un monde et créent leurs personnages séparément.</p>

## Fonctionnalités

- Quatre sources sur l’écran de création : IA, import TXT/Markdown, rédaction personnelle ou monde enregistré.
- Des mondes détaillés : quotidien, histoire, règles, intérêts des groupes et ouverture avec des actions possibles. Chaque génération renouvelle les sources d’inspiration. La comparaison avec les mondes et brouillons récents se fait uniquement sur l’appareil.
- Des personnages modifiables, écrits ou générés avec l’IA, comprenant identité, passé, présence dans la scène et traits de caractère.
- Jeu solo ou salle sur réseau local jusqu’à quatre joueurs, avec points de vue privés et confirmation des personnages avant le début.
- Historique défilant, lecture concentrée, taille du texte, interligne, bibliothèque et export des passages autorisés.

## Démarrage

1. Téléchargez le MSI Windows ou l’APK Android de test en haut de cette page. Vérifiez la somme SHA-256, puis ouvrez le fichier pour lancer l’installation.
2. Dans Paramètres → Connexions aux modèles, choisissez le fournisseur, le type d’API, l’URL et le modèle. Ajoutez la clé si nécessaire et vérifiez la connexion. Le test envoie une entrée d’exemple. Le modèle doit produire du JSON et, pour les conflits multijoueurs, appeler des outils.
3. Ouvrez Nouveau récit. Choisissez la langue, la source du monde, le nombre de joueurs et une durée de tour facultative.
4. Lisez le contexte dans le salon, écrivez votre personnage ou générez-le avec l’IA, puis confirmez. Invitez vos amis sur le même réseau local ; l’hôte démarre lorsque tous les joueurs présents sont prêts.
5. Décrivez une action ou hésitez pour laisser évoluer la scène. Retrouvez votre partie dans la bibliothèque.

## Mondes, langues et données


Un modèle connecté est nécessaire pour créer avec l’IA et poursuivre le récit. Aucun générateur de réponses hors ligne n’est inclus dans la version distribuée. Un guide en quatre étapes s’ouvre au premier lancement. Choisissez éventuellement un type de récit et une ambiance, puis relisez et modifiez le titre, le cadre et l’ouverture. Vous pouvez relancer la génération avec les mêmes préférences.


Le contexte généré vise 700–1000 mots, au moins 550, avec une ouverture séparée. Les textes sont limités à 12 Ko en UTF-8. Les imports PDF/EPUB ne sont pas encore disponibles. Chaque joueur conserve le choix de ses objectifs. La qualité dépend du modèle choisi ; un échec est signalé sans substitution par un texte préécrit.


L’interface et le récit ont des langues indépendantes : chinois simplifié et traditionnel, anglais, japonais, coréen, espagnol, turc, russe, français et allemand. Les textes existants ne sont pas retraduits lors d’un changement de langue.


Les sauvegardes restent locales. Un modèle cloud reçoit le monde, les personnages, actions et passages autorisés nécessaires à la partie. Les invités consultent cette portée avant de rejoindre. Les identifiants sont protégés par DPAPI sous Windows et Keystore sous Android. Une nouvelle connexion par défaut concerne les nouveaux récits.


## Mise à jour et compilation


Fermez l’application, conservez le dossier de données et installez le nouveau MSI. La migration conserve les mondes existants. Les anciens récits liés aux exemples hors ligne restent lisibles ; pour continuer avec l’IA, connectez un modèle et créez un nouveau récit dans le monde enregistré. N’effacez pas les sauvegardes pour résoudre les répétitions.


La compilation nécessite JDK 21, WiX 3 pour le MSI et Android SDK Platform 35 / Build Tools 35.0.0 pour Android. Configurez JAVA_HOME et ANDROID_HOME ; le script peut utiliser les outils préparés dans .tools. Les dépendances initiales nécessitent le réseau. L’APK debug est destiné aux essais ; l’APK release nécessite la signature de l’éditeur. Le MSI n’a pas encore de signature Authenticode.


## État du projet


Le projet est en développement. Découverte réseau, hébergement Android en arrière-plan, transfert d’hôte, arrivée en cours de partie, personnages contrôlés par IA et restauration complète restent à améliorer. Les longues campagnes multilingues et les parties entre appareils nécessitent davantage de tests. Les contributions et corrections linguistiques sont les bienvenues.


```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

[README — build & architecture](../README.md#build-and-verify) · [CONTRIBUTING](../CONTRIBUTING.md) · [CHANGELOG](../CHANGELOG.md)

[World prompts](../domain/src/main/kotlin/story/domain/RandomStories.kt) · [Localized prompts](../domain/src/main/resources/prompts) · [Interface catalogs](../domain/src/main/resources/i18n)
