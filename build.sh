#!/bin/sh
# Copyright (c) 2026 DevProjekte und Mitwirkende
#
# Dieses Programm und die begleitenden Materialien stehen unter der
# Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
#
# SPDX-License-Identifier: EPL-2.0

# 1. Fuegt die CSS-Quellen aus css/ zu EINER Datei zusammen: theme/darker-material.css
#    (ohne @import). Sie wird an das eingebaute Dark-Theme von Eclipse angehaengt.
# 2. Kompiliert den Java-Teil aus src/ (zufaellige Akzentfarbe beim Start).
# 3. Packt das Plugin als JAR nach dist/.
# Optional: ./build.sh install  -> kopiert das JAR zusaetzlich nach Eclipse/dropins.
set -e
cd "$(dirname "$0")"

OUT_CSS=theme/darker-material.css
mkdir -p theme
{
  echo "/* =========================================================================="
  echo " * Darker Material – Zusatz zum eingebauten Eclipse-Dark-Theme"
  echo " * GENERIERT von build.sh – hier nicht bearbeiten, sondern in css/."
  echo " * ========================================================================== */"
  for f in css/darker-ui.css css/darker-editor.css; do
    printf '\n\n/* ---------- %s ---------- */\n\n' "$f"
    cat "$f"
  done
} > "$OUT_CSS"

if grep -q '@import' "$OUT_CSS"; then
  echo "FEHLER: $OUT_CSS enthaelt ein @import" >&2
  exit 1
fi
echo "CSS zusammengefuegt: $OUT_CSS"

ECLIPSE_HOME="${ECLIPSE_HOME:-/Applications/Eclipse.app/Contents/Eclipse}"

# Vorrang gegen die Dark-Styles anderer Plugins (JDT, SAP ADT …) erzeugen.
if [ -d "$ECLIPSE_HOME/plugins" ]; then
  python3 -I tools/merge_prefs.py "$OUT_CSS" "$ECLIPSE_HOME/plugins"
else
  echo "WARNUNG: Keine Eclipse unter $ECLIPSE_HOME – Farben koennen gegen andere Plugins verlieren." >&2
fi

# Pruefung mit dem CSS-Parser der installierten Eclipse. Ein Syntaxfehler
# wuerde sonst Eclipse beim Start abbrechen lassen.
CSS_CORE=$(ls "$ECLIPSE_HOME"/plugins/org.eclipse.e4.ui.css.core_*.jar 2>/dev/null | tail -1)
if [ -n "$CSS_CORE" ]; then
  java -cp "$CSS_CORE" tools/CssCheck.java "$OUT_CSS" || {
    echo "FEHLER: Eclipse kann $OUT_CSS nicht lesen. Nichts gebaut oder installiert." >&2
    exit 1
  }
else
  echo "WARNUNG: Keine Eclipse unter $ECLIPSE_HOME gefunden, CSS-Pruefung uebersprungen." >&2
fi

# Java-Teil (Akzentfarbe) gegen die Klassen der installierten Eclipse kompilieren.
rm -rf bin && mkdir -p bin
CP=""
for b in org.eclipse.swt org.eclipse.swt.cocoa.macosx.aarch64 org.eclipse.swt.cocoa.macosx.x86_64 \
         org.eclipse.swt.gtk.linux.x86_64 org.eclipse.swt.win32.win32.x86_64 \
         org.eclipse.ui.workbench org.eclipse.jface org.eclipse.core.commands org.eclipse.equinox.common org.eclipse.core.runtime \
         org.eclipse.equinox.preferences org.eclipse.core.jobs org.eclipse.osgi \
         org.eclipse.e4.ui.css.swt.theme org.eclipse.e4.ui.css.core; do
  J=$(ls -d "$ECLIPSE_HOME"/plugins/${b}_[0-9]* 2>/dev/null | tail -1)
  [ -n "$J" ] && CP="$CP:$J"
done
javac --release 17 -nowarn -encoding UTF-8 -cp "${CP#:}" -d bin $(find src -name '*.java')
echo "Java kompiliert: bin/"

VERSION=$(sed -n 's/^Bundle-Version: *//p' META-INF/MANIFEST.MF | tr -d '\r')
NAME="de.devprojekte.eclipsestyle_${VERSION}.jar"
mkdir -p dist
rm -f dist/*.jar
jar --create --file "dist/$NAME" --manifest META-INF/MANIFEST.MF plugin.xml LICENSE THIRD-PARTY-NOTICES.md theme icons \
  fonts/Noto_Sans/OFL.txt \
  fonts/Noto_Sans/static/NotoSans-Regular.ttf fonts/Noto_Sans/static/NotoSans-Italic.ttf \
  fonts/Noto_Sans/static/NotoSans-Medium.ttf fonts/Noto_Sans/static/NotoSans-SemiBold.ttf \
  fonts/Noto_Sans/static/NotoSans-Bold.ttf fonts/Noto_Sans/static/NotoSans-BoldItalic.ttf -C bin .
echo "Gebaut: dist/$NAME"

if [ "$1" = install ]; then
  DROPINS="${ECLIPSE_DROPINS:-$ECLIPSE_HOME/dropins}"
  rm -f "$DROPINS"/de.devprojekte.eclipsestyle_*.jar
  cp "dist/$NAME" "$DROPINS/"
  echo "Installiert: $DROPINS/$NAME"
  echo "Jetzt Eclipse mit -clean neu starten."
fi
