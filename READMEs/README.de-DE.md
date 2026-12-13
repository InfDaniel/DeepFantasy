<p align="center"><img src="../docs/assets/icon.png" width="80" alt="DeepFantasy" /></p>
<h1 align="center">DeepFantasy</h1>
<p align="center"><strong>Erschaffe eine Welt. Werde eine Figur darin. Entdecke, was als Nächstes geschieht.</strong></p>

<p align="center"><a href="../README.md">English</a> · <a href="README.zh-CN.md">简体中文</a> · <a href="README.zh-TW.md">繁體中文</a> · <a href="README.ja-JP.md">日本語</a> · <a href="README.ko-KR.md">한국어</a> · <a href="README.es-ES.md">Español</a> · <a href="README.tr-TR.md">Türkçe</a> · <a href="README.ru-RU.md">Русский</a> · <a href="README.fr-FR.md">Français</a> · <a href="README.de-DE.md">Deutsch</a></p>

<p align="center"><strong>0.0.1 · Windows x64 · Android 12+ · 10 languages</strong></p>

<p align="center"><strong><a href="../dist/DeepFantasy-0.0.1.msi?raw=true">Windows herunterladen (MSI)</a> · <a href="../dist/DeepFantasy-0.0.1-debug.apk?raw=true">Android-Testversion (APK)</a></strong> · <a href="../dist/SHA256SUMS.txt">SHA-256</a></p>

<p align="center"><a href="../README.md#build-and-verify">Aus dem Quellcode bauen</a> · <a href="../docs/KNOWN_ISSUES.md">Bekannte Probleme</a></p>

<p align="center"><img src="../docs/assets/create-de.png" alt="DeepFantasy" width="800" /></p>


<p align="center">DeepFantasy ist ein Arbeitsbereich für KI-gestützte interaktive Geschichten unter Windows und Android. Erlebe Alltagserzählungen, historische Abenteuer, Zukunftsvisionen oder eigene Welten. Alle teilen dieselbe Welt und erstellen ihre Figuren unabhängig voneinander.</p>

## Funktionen

- Vier Einstiege auf einer Seite: KI-Erstellung, TXT/Markdown-Import, selbst geschriebener Hintergrund und gespeicherte Welten.
- Ausführliche Welten mit Alltag, Geschichte, Regeln, Gruppeninteressen und spielbarem Einstieg. Jede Anfrage zieht neue Anregungen. Frühere Welten und Entwürfe werden nur lokal auf Ähnlichkeit geprüft.
- Bearbeitbare Figuren mit Namen, Vergangenheit, Anlass der Anwesenheit und Eigenschaften – selbst geschrieben oder zufällig mit KI erstellt.
- Solo oder lokaler Netzwerkraum für bis zu vier Personen, private Perspektiven und gemeinsame Startbereitschaft.
- Verlauf zum Zurückblättern, Lesemodus, Schrift- und Abstandsoptionen, Bibliothek und Export zugänglicher Abschnitte.

## Erste Schritte

1. Lade oben die Windows-MSI oder die Android-Test-APK herunter. Prüfe die SHA-256-Prüfsumme und öffne die Datei zur Installation.
2. Wähle unter Einstellungen → Modellverbindungen Anbieter, API-Typ, Basis-URL und Modell. Trage bei Bedarf einen Schlüssel ein und prüfe die Verbindung. Die Prüfung sendet eine Testeingabe. JSON-Ausgabe ist erforderlich, für Mehrspielerkonflikte auch Werkzeugaufrufe.
3. Öffne Neue Geschichte und wähle Sprache, Weltquelle, Personenzahl und optionales Zuglimit.
4. Lies die Weltbeschreibung, schreibe oder generiere deine Figur und bestätige sie. Andere können im selben lokalen Netz über eine Einladung beitreten. Die Spielleitung beginnt, sobald alle Anwesenden bereit sind.
5. Beschreibe eine Handlung oder zögere kurz, damit sich die Szene entwickelt. Später kannst du über die Bibliothek weiterspielen.

## Welten, Sprachen und Daten


KI-Erstellung und Fortsetzung benötigen ein verbundenes Modell. Die Veröffentlichung enthält keinen Offline-Antwortgenerator. Beim ersten Start erscheint eine Anleitung mit vier Schritten. Wähle bei Bedarf einen Geschichtentyp und eine Stimmung. Titel, Hintergrund und Einstieg lassen sich bearbeiten und mit denselben Vorgaben neu erzeugen.


Der erzeugte Hintergrund soll 700–1000 Wörter umfassen, mindestens 550, dazu ein eigener Einstieg. Hintergrundtexte sind auf 12 KB UTF-8 begrenzt. PDF/EPUB-Import ist noch nicht verfügbar. Ziele bleiben den Spielenden überlassen. Die Qualität hängt vom Modell ab; Fehler werden angezeigt und nicht durch vorgefertigte Texte ersetzt.


Oberfläche und Geschichte haben getrennte Sprachen: vereinfachtes und traditionelles Chinesisch, Englisch, Japanisch, Koreanisch, Spanisch, Türkisch, Russisch, Französisch und Deutsch. Ein Sprachwechsel übersetzt bestehende Inhalte nicht nachträglich.


Spielstände bleiben lokal. Cloud-Modelle erhalten die benötigten Weltinformationen, Figuren, Handlungen und freigegebenen Verlaufstexte. Gäste sehen diesen Umfang vor dem Beitritt. Zugangsdaten werden unter Windows mit DPAPI und unter Android mit Keystore geschützt. Ein neues Standardmodell gilt für neue Geschichten.


## Aktualisierung und Build


Schließe die Anwendung, behalte den Datenordner und installiere die neue MSI. Die Migration erhält vorhandene Welten. Alte Offline-Beispielgeschichten bleiben lesbar; verbinde für KI-Fortsetzungen ein Modell und beginne eine neue Geschichte in der gespeicherten Welt. Lösche keine Spielstände wegen wiederholter Generierung.


Erforderlich sind JDK 21, WiX 3 für MSI sowie Android SDK Platform 35 und Build Tools 35.0.0. Setze JAVA_HOME und ANDROID_HOME; vorbereitete Werkzeuge in .tools werden berücksichtigt. Die erste Auflösung der Abhängigkeiten benötigt Netzwerkzugang. Die Debug-APK dient Tests, die Release-APK muss vom Herausgeber signiert werden. Die MSI besitzt derzeit keine Authenticode-Signatur.


## Projektstand


Die Anwendung wird weiterentwickelt. Netzwerkerkennung, Android-Hosting im Hintergrund, Hostwechsel, später Beitritt, KI-gesteuerte Figuren und vollständige Wiederherstellung sind noch nicht abgeschlossen. Lange mehrsprachige Kampagnen und gemischte Geräte brauchen weitere Tests. Beiträge und sprachliche Korrekturen sind willkommen.


```powershell
.\build.ps1
.\build.ps1 -DesktopOnly
.\verify-build.ps1 -LaunchDesktop
```

[README — build & architecture](../README.md#build-and-verify) · [CONTRIBUTING](../CONTRIBUTING.md) · [CHANGELOG](../CHANGELOG.md)

[World prompts](../domain/src/main/kotlin/story/domain/RandomStories.kt) · [Localized prompts](../domain/src/main/resources/prompts) · [Interface catalogs](../domain/src/main/resources/i18n)
