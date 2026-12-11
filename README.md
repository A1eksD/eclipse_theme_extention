# Darker Material – Eclipse im Stil von IntelliJ

Ein Eclipse-Plugin, das Eclipse optisch an IntelliJ mit dem Theme **Material Darker** annähert.
Es ist keine 1:1-Kopie, sondern eine Annäherung mit denselben Farben und derselben Stimmung.

## So funktioniert es

Das Plugin ist **kein eigenes Theme**, sondern ein **Zusatz zum eingebauten Dark-Theme** von Eclipse.

Der Grund: Viele Plugins hängen ihre dunklen Farben nur an genau dieses Theme, z. B. JDT, Debug, EGit,
m2e und die SAP ABAP Development Tools (allein in deiner Installation 35 Stück).
Ein eigenes Theme würde all das verlieren, und z. B. der ABAP-Editor hätte helle Farben auf dunklem Grund.
Als Zusatz bleibt alles erhalten, und unsere Farben kommen obendrauf.

Die Farben stehen ohne `@import` in einer CSS-Datei, die `build.sh` aus `css/` erzeugt.
Dazu kommen zwei kleine Java-Klassen: eine für die **Akzentfarbe** (CSS kann weder Zufallsfarben
noch einen Verlauf über mehrere Bereiche) und eine für **Buttons, Checkboxen und Eingabefelder**
(die zeichnet macOS selbst, CSS kommt da nicht ran).

### Akzentfarbe (wie die Projektfarbe in IntelliJ)

Bei jedem Start wählt das Plugin eine **zufällige Farbe**. Sie liegt voll auf der oberen Leiste über der
linken Seitenleiste und läuft nach rechts weich in die normale Leistenfarbe aus. Von dort fließt sie in die
**linke Seitenleiste** (Tab-Zeile, Toolbar, Baum) und verblasst nach unten weich in den Sidebar-Ton.
Der Verlauf wird für das ganze Fenster in einem Stück berechnet, deshalb gibt es keine Kanten zwischen
Leiste, Tabs und Baum. Er passt sich an, wenn du Seitenleiste oder Fenster in der Größe änderst.

Abschalten, ohne das Theme zu verlieren:
- nur die Akzentfarbe: Eclipse mit `-vmargs -Dde.devprojekte.eclipsestyle.glow=false` starten;
- Akzentfarbe, flache Buttons/Felder **und** Icons: *Settings > General > Startup and Shutdown* →
  „Darker Material Theme“ abwählen.

Der Code steht in `src/de/devprojekte/eclipsestyle/AccentGlow.java`; Sättigung und Helligkeit der Farbe
stehen im Konstruktor von `Painter`.

### Buttons, Checkboxen, Eingabefelder (wie IntelliJ Material)

| Element | macOS-Standard | Mit dem Plugin |
|---|---|---|
| Buttons | graue, gewölbte Mac-Buttons | flach, 30 pt hoch, `#2A2A2A`, Beschriftung **fett in Großbuchstaben**, grau `#727272` |
| Buttons beim Überfahren | – | Schrift sofort weiß, die Fläche blendet kurz danach weich auf `#3A3A3A` |
| Standard-Button (OK, Finish) | blau | etwas heller `#323232`, weiße Schrift |
| Eingabefelder | Kasten mit Rahmen | Fläche wie der Hintergrund, dünner runder Rahmen `#3F3F3F`, im Fokus 2 pt orange |
| Checkboxen, Radios | systemblau | orange, Rahmen `#616161` |
| Auswahllisten (Combo) | grauer Mac-Knopf | wie Eingabefelder: runder Rahmen, Pfeil rechts |
| Fokus | blauer Ring | oranger Rahmen |

Technik: SWT schickt auf macOS das Paint-Ereignis erst, nachdem das native Element gezeichnet ist.
Das Plugin malt dann flach darüber. Bedienung, Tastatur und Bedienungshilfen bleiben die nativen.
Gemalt wird nur auf dunklem Hintergrund und nur unter macOS. Mehrzeilige Checkboxen,
Checkboxen mit Bild, Suchfelder, mehrzeilige Felder und editierbare Combos bleiben nativ.

Damit die höheren Buttons nichts quetschen, wird ein Dialog beim Öffnen bei Bedarf etwas höher.

Abschalten: Eclipse mit `-vmargs -Dde.devprojekte.eclipsestyle.controls=false` starten.
Code: `src/de/devprojekte/eclipsestyle/MaterialControls.java`.

### Schrift Noto Sans

Die Oberfläche (Views, Bäume, Tabs, Dialoge, Buttons, Felder) nutzt **Noto Sans**. Die Schrift liegt im
Plugin (`fonts/Noto_Sans`, SIL Open Font License 1.1) und wird nur für Eclipse geladen, nicht im System
installiert. Editoren, Konsole und Terminal behalten ihre Schrift mit gleich breiten Zeichen.
Ins Plugin kommen nur die sechs benötigten Schnitte (Regular, Italic, Medium, SemiBold, Bold, BoldItalic).

Abschalten: `-vmargs -Dde.devprojekte.eclipsestyle.font=false`.
Code: `src/de/devprojekte/eclipsestyle/NotoSans.java`.

### Icons wie in IntelliJ

Ordner, Dateien und ABAP-Objekte bekommen eigene flache Icons im Stil der dunklen IntelliJ-Icons.
Sie sind selbst gezeichnet (keine kopierten Grafiken, keine fremden Pakete) und füllen das 16-px-Feld
fast ganz aus. Bäume und Tabellen in Views nutzen dazu eine größere Schrift (13 px statt der kleinen
macOS-Schrift von Eclipse).

**Ordner:**

| Element | Icon |
|---|---|
| Ordner, Klassenordner, ABAP-Ordner und virtuelle Ordner | grauer Ordner |
| Quellordner (`src`) | blauer Ordner |
| Testquellordner | grüner Ordner |
| Projekt | Ordner mit blauem Modul-Quadrat |
| Java- und ABAP-Pakete | Ordner mit Punkt (leere Pakete: blass) |
| Bibliothek (JRE System Library) | Bücher |
| JAR | Archiv mit Reißverschluss |

**Dateien** (nur das farbige Zeichen des Formats, ohne Blatt; nach Dateiendung):

| Endungen | Zeichen |
|---|---|
| `.java` / `.class` | blauer / grauer Kreis mit „C“ |
| `.xml`, `.xsd`, `.wsdl` … / `.html`, `.jsp` | orange `< >` / rotes `</>` |
| `.json` / `.yml`, `.yaml` | gelbe `{ }` / rote Zeilen |
| `.properties`, `.ini`, `.toml`, `.env` … | grünes Schlüssel-Wert-Zeichen |
| `.md` | blaues „M“ |
| `.css`, `.scss`, `.less` | lila `#` |
| `.js` / `.ts` | gelbes „JS“- / blaues „TS“-Quadrat |
| `.sh`, `.bat`, `.ps1` … | grüne Eingabeaufforderung `>_` |
| `.png`, `.svg`, `.jpg` … | Bild |
| `.csv`, `.xlsx` / `.sql` | grüne Tabelle / blaue Datenbank |
| `.gitignore`, `.gitattributes` | oranger Zweig |
| `.txt`, `.log` | Blatt mit grauen Zeilen |

**ABAP-Objekte:** Klasse (blauer Kreis „C“), Interface (grüner Kreis „I“), Programm (lila `>_`),
Include, Funktionsgruppe (lila Ordner „F“), Funktionsbaustein (lila Kreis „F“), CDS-View und
Metadaten-Erweiterung (türkiser Zylinder), Service-Definition/-Binding (Zylinder mit blauem Quadrat),
Behavior Definition (Blitz), Tabelle und Tabellentyp (blaues Raster), Domäne und Typgruppe („T“),
Nachrichtenklasse (Sprechblase).

Eclipse holt diese Icons aus vielen Plugins (JDT, IDE, SAP ADT) und baut daraus eigene Bilder mit
Markierungen. Das Plugin erkennt die Originale deshalb an ihren Pixeln. Es vergleicht mit den Originaldateien
der Plugins und ersetzt das Bild an Ort und Stelle. Markierungen wie Fehler, Warnung, Git oder das Java-„J“
bleiben erhalten.

Das allgemeine Datei-Icon teilen sich alle Dateitypen. Dort entscheidet die Dateiendung im Namen, welches
Icon der Eintrag bekommt (Liste `EXTENSIONS` in `FolderIcons.java`). Dasselbe gilt für Dateien, denen
macOS das Icon eines externen Programms gibt (z. B. Word bei `.md`), dann allerdings ohne Markierungen.

- Die Icons liegen in `icons/` und werden mit `java tools/IconGen.java icons` neu gezeichnet.
- Welches Original durch welches Icon ersetzt wird, steht in `FolderIcons.java` in der Liste `BASES`.
- Abschalten: `-vmargs -Dde.devprojekte.eclipsestyle.icons=false`.
- Mit `-Dde.devprojekte.eclipsestyle.debug=true` stehen die Treffer in der Konsole. Vorher/Nachher-Bilder
  landen im Temp-Ordner unter `eclipsestyle-icons/`.

## Was angepasst wird

| Bereich | Ergebnis |
|---|---|
| Seitenleisten und Views | eigener, leicht hellerer Ton `#262826` wie die Claude-Sidebar, Tabs und Inhalt ohne Rahmen |
| Obere Leiste + linke Seitenleiste | **zufällige Akzentfarbe** bei jedem Start, weicher Verlauf |
| Buttons, Checkboxen, Felder, Dialoge | flach im Material-Stil, Fokus und Auswahl orange |
| Ordner-, Datei- und ABAP-Icons | eigene flache Icons wie IntelliJ, Quellordner blau, Tests grün; Baumschrift 13 px |
| Editor | `#212121`, Toolbar und Statusleiste `#1A1A1A` |
| Tabs | aktiver Tab mit **oranger Akzentlinie** (`#FF9800`) |
| Java-Editor | Keywords lila und kursiv, Typen gelb, Interfaces gelb und kursiv, Methoden blau, Parameter orange, Strings grün |
| **ABAP-Editor** | Keywords lila, Strings grün, Zahlen orange, Kommentare grau |
| **CDS-Editor** | Keywords und Annotationen lila, Typen gelb, Strings grün |
| Content Assist, Hover, Javadoc | dunkle Popups `#2A2A2A` |
| `.properties`-Dateien | passende Farben |

### Farbpalette

| Rolle | Farbe |
|---|---|
| Hintergrund Editor | `#212121` |
| Seitenleisten | `#262826`, Hover `#303230` |
| Rahmen, Leisten | `#1A1A1A` |
| Popups, Eingabefelder, Buttons | `#2A2A2A`, Hover `#323232` |
| Auswahl | `#404040` |
| Text | `#EEFFFF` (Editor), `#B0BEC5` (UI) |
| Akzent | `#FF9800` |
| Keywords | `#C792EA` |
| Typen | `#FFCB6B` |
| Methoden | `#82AAFF` |
| Parameter, Zahlen, Konstanten | `#F78C6C` |
| Strings | `#C3E88D` |
| Operatoren | `#89DDFF` |
| Kommentare | `#616161` |

## Projektstruktur

```
eclipse_style_extention/
├── META-INF/MANIFEST.MF      Bundle-Beschreibung (ID: de.devprojekte.eclipsestyle)
├── plugin.xml                hängt unser CSS an das eingebaute Dark-Theme
├── build.properties          für PDE: was ins Plugin gehört
├── build.sh                  erzeugt theme/, kompiliert src/, baut das JAR, installiert es auf Wunsch
├── src/de/devprojekte/eclipsestyle/
│   ├── AccentGlow.java       zufällige Akzentfarbe mit Verlauf (läuft beim Start)
│   ├── MaterialControls.java flache Buttons, Checkboxen, Felder im Material-Stil
│   ├── NotoSans.java         lädt Noto Sans und setzt sie als Schrift der Oberfläche
│   └── FolderIcons.java      tauscht Ordner-, Datei- und ABAP-Icons gegen die aus icons/
├── fonts/Noto_Sans/          Schrift Noto Sans mit Lizenz (OFL.txt)
├── icons/                    eigene Icons im IntelliJ-Stil (16 px und @2x), erzeugt von tools/IconGen.java
├── tools/
│   ├── merge_prefs.py        lässt unsere Farben gegen JDT, SAP ADT & Co. gewinnen
│   ├── CssCheck.java         prüft das CSS mit dem Parser deiner Eclipse
│   └── IconGen.java          zeichnet die Icons in icons/
├── .project, .classpath      damit Eclipse den Ordner als Plug-in-Projekt importieren kann
├── css/                      ← QUELLEN: hier wird bearbeitet
│   ├── darker-ui.css         Farben der Oberfläche
│   └── darker-editor.css     Editorfarben: Java, ABAP, CDS, allgemeiner Texteditor
└── theme/
    └── darker-material.css   ← ERGEBNIS von build.sh, nicht von Hand ändern
```

## Lokal testen (macOS)

1. Bauen und in Eclipse installieren:

   ```bash
   ./build.sh install
   ```

   Das kopiert das JAR nach `/Applications/Eclipse.app/Contents/Eclipse/dropins/`.
   Liegt Eclipse woanders: `ECLIPSE_DROPINS=/pfad/zu/dropins ./build.sh install`.

2. Eclipse komplett beenden (⌘Q) und mit `-clean` neu starten:

   ```bash
   /Applications/Eclipse.app/Contents/MacOS/eclipse -clean -consoleLog -data ~/eclipse-theme-test
   ```

3. Unter **Eclipse > Settings… > General > Appearance** muss als Theme **Dark** bzw. **Dunkel** gewählt sein.

4. Prüfen, ob das Plugin geladen ist: **Help > About Eclipse IDE > Installation Details > Plug-ins**
   und nach `de.devprojekte` suchen.

Nach jeder Änderung in `css/`: `./build.sh install` ausführen und Eclipse mit `-clean` neu starten.

`build.sh` prüft das CSS vorher mit dem CSS-Parser **deiner installierten Eclipse** (`tools/CssCheck.java`).
Kann Eclipse die Datei nicht lesen, bricht der Build ab und installiert nichts. So kann ein Fehler im CSS
Eclipse nicht mehr am Starten hindern. Andere Eclipse-Installation: `ECLIPSE_HOME=/pfad/zu/Eclipse ./build.sh install`.

### Farben greifen nicht?

Eclipse speichert Editorfarben beim ersten Start im Workspace und überschreibt sie danach
nur bei einem **Theme-Wechsel**. Nach jedem Update, das Editorfarben ändert, deshalb einmal:

1. **Settings > General > Appearance > Theme** auf **Light** stellen, *Apply*.
2. Wieder auf **Dark** stellen, *Apply and Close*, Eclipse neu starten.

Bleiben danach einzelne Farben alt, hast du sie früher selbst geändert:

Eclipse übernimmt Theme-Farben nur für Einstellungen, die du nicht selbst geändert hast.
- Java: **Settings > Java > Editor > Syntax Coloring** → **Restore Defaults**.
- ABAP und CDS: Die Farben liegen unter **Settings > General > Appearance > Colors and Fonts**
  in den ABAP- bzw. CDS-Kategorien. Dort einzelne Einträge markieren und **Reset** klicken.

### Schrift JetBrains Mono

```bash
brew install --cask font-jetbrains-mono
```

Dann unter **Settings > General > Appearance > Colors and Fonts > Basic > Text Font** einstellen.
Die Schrift wird bewusst nicht vom Plugin gesetzt: Ohne installierte Schrift fiele macOS auf eine
Schrift mit unterschiedlich breiten Zeichen zurück.

### Deinstallieren

```bash
rm /Applications/Eclipse.app/Contents/Eclipse/dropins/de.devprojekte.eclipsestyle_*.jar
```

Danach Eclipse mit `-clean` neu starten. Es gilt wieder das normale Dark-Theme.

## Bekannte Grenzen

- **Native Widgets.** Scrollbars, Baum-Auswahlfarben, Spinner, Ausklappmenüs von Combos und die
  Titelleiste zeichnet macOS selbst. Die lassen sich nicht ändern. Buttons, Checkboxen und Felder
  übermalt das Plugin (siehe oben); unter Windows und Linux bleiben sie im Stil des Systems.
- **Reihenfolge.** Setzen zwei Plugins dieselbe Farbe, gewinnt bei Eclipse das zufällig später
  geladene. `tools/merge_prefs.py` liest beim Bauen die Dark-Styles deiner Eclipse-Installation und
  erzeugt für jede Überschneidung einen stärker gewichteten Block. Kommt ein neues Plugin dazu,
  einfach `./build.sh install` erneut ausführen.
- **Akzentfarbe.** Die macOS-Titelleiste selbst bleibt grau, die Farbe beginnt in der Toolbar-Zeile darunter.
  Nach einem Theme-Wechsel im laufenden Eclipse fehlt die Farbe in der Tab-Zeile bis zum nächsten Start.
  Eingabefelder bleiben bewusst einfarbig.
- **Icons.** Beim ersten Aufklappen sieht man die alten Icons für einen Sekundenbruchteil. Ersetzt werden
  nur Icons aus der Liste in `FolderIcons.java`. Die ABAP-Ordner, -Pakete und -Objekte sind eingetragen, aber nur
  gegen die Dateien geprüft, nicht in einem echten ABAP-Projekt. Fehlt dort etwas, hilft die Debug-Ausgabe
  beim Ergänzen. Nur macOS.
- **Layout.** Das Plugin ändert Farben und Tabs, aber nicht den Aufbau von Eclipse
  (Perspektiven, Menüs, Toolbar-Icons).

## Lizenz und Marken

Das Plugin steht unter der **Eclipse Public License 2.0** (EPL-2.0), siehe [LICENSE](LICENSE).

Vorbilder, Lizenzen und Markenhinweise stehen in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
Kurz: Alle Icons sind eigene Zeichnungen (`tools/IconGen.java`), es sind keine Dateien von JetBrains,
Eclipse oder SAP enthalten. JetBrains und IntelliJ sind Marken der JetBrains s.r.o.; SAP und ABAP sind
Marken der SAP SE. Dieses Projekt ist mit keiner der Firmen verbunden.
# eclipse_theme_extention
