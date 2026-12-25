# AppletRunner

**AppletRunner** est un outil Java en ligne de commande permettant d'exécuter des applets Java héritées (`java.applet.Applet` et `javax.swing.JApplet`), y compris sur **JRE 26+** où le package `java.applet` a été définitivement supprimé (JEP 504) et où le `SecurityManager` a été désactivé (JEP 486).

## Fonctionnalités principales

- **Compatible JRE 21, 25 et 26+** : réécriture bytecode à la volée (ASM) redirigeant `java.applet.*`, `javax.swing.JApplet` et `java.beans.AppletInitializer` vers une couche de compatibilité embarquée — aucune option JVM particulière (`--patch-module`, agent, etc.) n'est requise.
- **Chargement local ou réseau** : analyse des pages HTML locales (`fichier.html`, `file://...`) ou distantes (`http://...`, `https://...`) supportant les balises `<applet>`, `<object>`, `<embed>` et `<param>`.
- **Archives JAR ou classes éclatées** : exécution aussi bien depuis des archives `.jar` (`archive="..."`) que depuis des fichiers `.class` éclatés sur disque ou serveur HTTP/HTTPS via un `ClassLoader` réseau dédié.
- **Mode direct (URL `.jar`, fichier `.jar` ou `.class`)** : possibilité de passer directement une URL pointant sur un `.jar` (`https://.../mon-applet.jar`, détection automatique de la classe d'applet via ASM) ou un fichier `.jar`/`.class` via `--code`, `--archive` et `--codebase`.
- **Gestion des dimensions** : ouverture automatique d'une fenêtre Swing dimensionnée selon les attributs HTML `width`/`height`, ou affichage d'une popup Swing professionnelle permettant à l'utilisateur de choisir la taille (avec préréglages) si elle n'est pas précisée.
- **Contrôle de sécurité sans `SecurityManager`** : interception par instrumentation bytecode des opérations sensibles (accès fichiers, commandes système, réseau hors origine, propriétés système sensibles, presse-papiers, `Robot`, `System.exit`, contournement par réflexion) :
  - **Mode interactif (par défaut)** : popup Swing professionnelle détaillant l'action, la cible et la classe appelante (*Refuser*, *Autoriser une fois*, *Toujours autoriser cette catégorie*, *Tout autoriser*, *Arrêter l'applet*).
  - **`--trust`** : fait confiance à l'applet et désactive les alertes de sécurité.
  - **`--notrust`** : arrête immédiatement l'application dès la première opération sensible détectée (code retour `2`) en affichant le détail exact de la demande bloquante.
- **Applets signées (y compris certificats expirés)** : vérification cryptographique intégrale des archives JAR ; si l'applet est signée (même avec un certificat expiré), une popup Swing affiche l'ensemble des détails X.509 (sujet, émetteur, validité, algorithme, clé publique, empreintes SHA-256 / SHA-1, chaîne de certificats) et propose d'accorder ou non la confiance pour les actions sensibles.
- **Logs configurables** : tracés en console par défaut (Log4j 2 / SLF4J), surchargeables par options CLI ou fichier XML Log4j 2 externe.
- **Interface bilingue FR/EN** : s'adapte automatiquement à la locale système (surchargeable via `--lang fr|en`).

---

## Prérequis et compilation

- **JDK 21+** (testé avec JDK 21 et JDK 25, conçu pour JRE 26+)
- **Maven 3.9+**

```bash
mvn clean package
```

Cette commande exécute la suite de tests automatisés et génère le JAR exécutable autonome :

```text
target/appletRunner.jar
```

---

## Utilisation

### 1. Depuis une page HTML locale ou distante

```bash
# Page HTML locale (JAR ou .class éclatés)
java -jar target/appletRunner.jar /chemin/vers/page.html

# Page HTML distante sur HTTP/HTTPS
java -jar target/appletRunner.jar https://exemple.org/applets/demo.html
```

Si la page HTML ne précise pas `width` ou `height` (ou utilise un pourcentage), une boîte de dialogue Swing invite l'utilisateur à définir la taille souhaitée. Si la page contient plusieurs applets, un sélecteur s'ouvre (sauf si `--applet-index` ou `--applet-name` est fourni).

### 2. URL directe vers un fichier `.jar` (ou `.jar` local)

```bash
# URL pointant directement sur une applet JAR (détection automatique de la classe Applet/JApplet)
java -jar target/appletRunner.jar https://exemple.org/applets/demo.jar

# Fichier JAR local (avec ou sans dimensions précisées ; sinon popup Swing de dimensions)
java -jar target/appletRunner.jar /chemin/vers/demo.jar --width 800 --height 600

# URL JAR en précisant la classe principale (si le JAR contient plusieurs applets)
java -jar target/appletRunner.jar --code com.exemple.MonApplet https://exemple.org/applets/demo.jar
```

Lorsqu'une URL (ou un chemin local) pointe directement sur une archive `.jar` (y compris une URL sans extension `.jar` renvoyant un flux `application/java-archive` ou binaire JAR), AppletRunner inspecte automatiquement le JAR via ASM pour trouver les classes héritant de `Applet` ou `JApplet` (directement ou indirectement). Si plusieurs applets sont présentes dans l'archive, le sélecteur graphique s'ouvre (sauf si `--code`, `--applet-index` ou `--applet-name` est fourni). Les vérifications de signature/certificat et la popup de dimensions fonctionnent de la même manière qu'avec une page HTML.

### 3. Mode direct avancé (sans page HTML)

```bash
# Applet dans un ou plusieurs JARs
java -jar target/appletRunner.jar --code com.exemple.MonApplet --archive app.jar,lib.jar --width 800 --height 600

# Applet sous forme de fichiers .class éclatés (répertoire local ou URL HTTP)
java -jar target/appletRunner.jar --code com.exemple.MonApplet --codebase /chemin/vers/classes
java -jar target/appletRunner.jar --code com.exemple.MonApplet --codebase https://exemple.org/classes/ --param theme=dark
```

### 4. Modes de sécurité

```bash
# Mode interactif par défaut : validation utilisateur par popup Swing à chaque action sensible
java -jar target/appletRunner.jar page.html

# Mode confiance : aucune alerte de sécurité
java -jar target/appletRunner.jar --trust page.html

# Mode strict sans confiance : arrêt immédiat dès la première opération sensible (code sortie 2)
java -jar target/appletRunner.jar --notrust page.html
```

---

## Référence des options CLI

| Option | Description |
| --- | --- |
| `<page-html-ou-url-ou-jar>` | Page HTML locale (`page.html`, `file://...`), URL réseau (`http://...`, `https://...`), ou URL/chemin direct vers un `.jar` |
| `--trust` | Accorde la confiance à l'applet et désactive les alertes de sécurité |
| `--notrust` | Arrête immédiatement l'application à la première opération sensible en affichant la demande bloquante |
| `--width <px>` | Force la largeur de la zone d'affichage de l'applet (en pixels) |
| `--height <px>` | Force la hauteur de la zone d'affichage de l'applet (en pixels) |
| `--code <classe>` | Mode direct : nom complet de la classe principale de l'applet |
| `--archive <jars>` | Mode direct : archives JAR séparées par des virgules |
| `--codebase <url-ou-dossier>` | Mode direct : répertoire local ou URL racine des classes et ressources |
| `--param <cle=valeur>` | Ajoute ou surcharge un paramètre accessible via `getParameter(...)` (répétable) |
| `--applet-index <n>` | Sélectionne la n-ième applet (index à partir de 0) si la page HTML en contient plusieurs |
| `--applet-name <nom>` | Sélectionne une applet par son attribut HTML `name` |
| `--log-level <niveau>` | Niveau de log : `TRACE`, `DEBUG`, `INFO` (défaut), `WARN`, `ERROR` |
| `--log-file <chemin>` | Écrit également les logs dans le fichier indiqué |
| `--log-config <chemin>` | Remplace complètement la configuration Log4j 2 par un fichier XML personnalisé |
| `--lang <fr\|en>` | Force la langue de l'interface (`fr` ou `en`, par défaut la locale système) |
| `-h`, `--help` | Affiche l'aide |
| `-V`, `--version` | Affiche la version |

### Codes de sortie

| Code | Signification |
| --- | --- |
| `0` | Exécution terminée normalement (ou `--help` / `--version`) |
| `1` | Erreur d'arguments CLI, de chargement HTML/réseau ou d'instanciation |
| `2` | Exécution bloquée par `--notrust` (ou arrêt demandé depuis une alerte de sécurité) |
| `3` | Lancement annulé par l'utilisateur (dialogue de dimensions, sélecteur ou refus de certificat) |

---

## Opérations sensibles contrôlées

En mode interactif ou `--notrust`, AppletRunner intercepte les catégories suivantes :

- **Système de fichiers** : lecture (`FileInputStream`, `FileReader`, `Files.read*`, `File.list*`, `exists`, etc.), écriture/création (`FileOutputStream`, `FileWriter`, `Files.write*`, `mkdir*`, `renameTo`), suppression (`File.delete`, `Files.delete*`).
- **Réseau externe** : connexions `Socket`, `URL.openConnection`/`openStream`, `HttpClient`, `SocketChannel` vers un hôte différent du `codeBase` d'origine, ainsi que toute ouverture de `ServerSocket` ou `DatagramSocket`. Les connexions vers l'hôte d'origine de l'applet restent autorisées selon le modèle sandbox historique.
- **Processus & commandes système** : `Runtime.exec`, `ProcessBuilder.start`, `Desktop.open`/`browse`/`edit`/`mail`, `AppletContext.showDocument`.
- **Bibliothèques natives** : `System.load`, `System.loadLibrary`, `Runtime.load*`.
- **Propriétés système & environnement** : `System.getenv`, `System.getProperties`, `System.setProperty`, et `System.getProperty` en dehors de la liste blanche applet standard (`java.version`, `os.name`, `file.separator`, etc.).
- **Contrôle JVM & UI sensible** : `System.exit`, `Runtime.halt`, `java.awt.Robot`, `Toolkit.getSystemClipboard`.
- **Anti-contournement** : `AccessibleObject.setAccessible(true)`, création de `URLClassLoader`, et invocations réflexives (`Method.invoke`, `Constructor.newInstance`) ciblant les APIs sensibles.

---

## Applets signées et certificats expirés

Lorsqu'une applet est distribuée sous forme de JAR signé :
1. AppletRunner vérifie cryptographiquement l'intégrité des empreintes et de la signature de chaque entrée du JAR.
2. Même si le certificat X.509 est **expiré**, la signature reste vérifiée sur le plan cryptographique et une popup dédiée présente :
   - Le statut exact (valide, **certificat expiré**, pas encore valide, auto-signé ou autorité reconnue JVM, ou signature altérée/invalide) ;
   - Les informations du sujet et de l'émetteur ;
   - Les dates de validité, le numéro de série, l'algorithme de signature, la taille de clé publique, les empreintes **SHA-256** et **SHA-1**, ainsi que la chaîne complète de certificats.
3. L'utilisateur peut alors choisir :
   - **Faire confiance** (autorise les actions sensibles pour la session) ;
   - **Exécuter en mode restreint** (conserve la validation interactive à chaque action sensible) ;
   - **Refuser et quitter**.

Si la signature cryptographique est altérée (JAR modifié), le bouton de confiance est désactivé et un avertissement critique rouge s'affiche.

---

## Personnalisation des logs

Par défaut, les logs sont envoyés en console au niveau `INFO`. Trois méthodes de surcharge sont disponibles :

```bash
# 1. Augmenter la verbosité en console
java -jar target/appletRunner.jar --log-level DEBUG page.html

# 2. Ajouter une sortie fichier en plus de la console
java -jar target/appletRunner.jar --log-file applet.log page.html

# 3. Fournir son propre fichier log4j2.xml (via CLI ou propriété JVM standard)
java -jar target/appletRunner.jar --log-config /chemin/log4j2-custom.xml page.html
java -Dlog4j2.configurationFile=/chemin/log4j2-custom.xml -jar target/appletRunner.jar page.html
```

---

## Fonctionnement technique (compatibilité JRE 26+ et APIs JDK 1.0–25)

1. **Aucune référence à `java.applet.*` dans le runner** : `appletRunner` ne dépend jamais de `java.applet` ni de `javax.swing.JApplet`.
2. **Remapping bytecode ASM** : à chaque chargement de classe via `AppletClassLoader`, `AppletBytecodeTransformer` remappe à la volée les APIs supprimées ou encapsulées depuis JDK 1.0 :
   - **API Applet (supprimée en JDK 26, JEP 504)** : `java.applet.*`, `javax.swing.JApplet`, `java.beans.AppletInitializer`, `RepaintManager.addDirtyRegion(Applet, ...)` ;
   - **Audio historique (JDK 1.0–16)** : `sun.audio.*` (`AudioPlayer`, `AudioStream`, `AudioData`, `AudioDataStream`, `ContinuousAudioDataStream`, `AudioStreamSequence`, `NativeAudioStream`) adossé à `javax.sound.sampled` avec conversion PCM automatique pour les fichiers `.au` ;
   - **Encodage / Image / LiveConnect / JAXB** : `sun.misc.BASE64Encoder` / `BASE64Decoder`, `com.sun.image.codec.jpeg.*` (adossé à `ImageIO`), `netscape.javascript.JSObject` / `JSException`, `javax.xml.bind.DatatypeConverter`, `java.lang.Compiler` ;
   - **Méthodes `Thread` / `System` / `Runtime` supprimées ou bloquées** : `Thread.stop()`, `Thread.suspend()`, `Thread.resume()`, `Thread.destroy()`, `Thread.countStackFrames()`, `Runtime.runFinalizersOnExit`, `System.runFinalizersOnExit`, `System.setSecurityManager`.
3. **Instrumentation sécurité ASM** : dans la même passe, les appels de méthodes et constructeurs sensibles sont redirigés vers `SecurityInterceptor`, qui consulte `SecurityGate` / `SecurityPolicy` avant d'exécuter l'API JDK réelle.

---

## Licence

Copyright 2026 Glenn Sanson

Ce projet est distribué sous licence **Apache License, Version 2.0**.
Consultez les fichiers [LICENSE](LICENSE), [NOTICE](NOTICE) et [THIRD-PARTY-LICENSES.txt](THIRD-PARTY-LICENSES.txt) (également embarqués dans `META-INF/` de `target/appletRunner.jar`) pour les textes complets et attributions des dépendances tierces :

| Dépendance runtime embarquée | Version | Licence |
| --- | --- | --- |
| `org.ow2.asm:asm`, `asm-commons`, `asm-tree` | `9.9.1` | BSD-3-Clause |
| `org.slf4j:slf4j-api` | `2.0.16` | MIT |
| `org.apache.logging.log4j:log4j-api`, `log4j-core`, `log4j-slf4j2-impl` | `2.25.3` | Apache License 2.0 |
