#!/usr/bin/env python3
# Copyright (c) 2026 DevProjekte und Mitwirkende
#
# Dieses Programm und die begleitenden Materialien stehen unter der
# Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
#
# SPDX-License-Identifier: EPL-2.0

"""
Sorgt dafuer, dass unsere Editorfarben gegen die Dark-Styles anderer Plugins gewinnen.

Hintergrund
-----------
Eclipse setzt Editorfarben ueber CSS-Bloecke wie

    IEclipsePreferences#org-eclipse-jdt-ui:org-eclipse-jdt-ui { preferences: 'java_keyword=...' }

Der Teil nach dem Doppelpunkt ("Pseudo") ist pro Plugin verschieden. Jeder Pseudo wird
einzeln angewendet, und wer zuletzt angewendet wird, gewinnt. Diese Reihenfolge ist zufaellig.

Loesung
-------
Fuer jeden Block eines anderen Plugins, der dieselben Keys setzt wie wir, erzeugen wir
einen Block mit DEMSELBEN Pseudo, aber hoeherer Gewichtung (doppelte ID: 211 statt 111).
Innerhalb eines Pseudos gewinnt damit immer unser Block, egal in welcher Reihenfolge
Eclipse die Dateien laedt. Unser Block enthaelt alle Keys des Original-Blocks:
fuer unsere Keys mit unseren Farben, fuer alle anderen mit dem Originalwert,
damit nichts verloren geht.

Aufruf (von build.sh):  python3 tools/merge_prefs.py <theme.css> <eclipse-plugins-ordner>
Haengt den erzeugten Abschnitt an <theme.css> an.
"""
import re
import sys
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

OWN_PSEUDO = "de-devprojekte-eclipsestyle"
OWN_BUNDLE = "de.devprojekte.eclipsestyle"
DARK_THEME = "org.eclipse.e4.ui.css.theme.e4_dark"
THEME_POINT = "org.eclipse.e4.ui.css.swt.theme"

BLOCK = re.compile(r"IEclipsePreferences#([A-Za-z0-9_-]+):([A-Za-z0-9_-]+)\s*\{(.*?)\}", re.S)
ENTRY = re.compile(r"'([^'=]+)=([^']*)'")
COMMENT = re.compile(r"/\*.*?\*/", re.S)


def pref_blocks(css):
    """Liefert [(knoten, pseudo, {key: value})] in Dateireihenfolge."""
    css = COMMENT.sub("", css)
    result = []
    for node, pseudo, body in BLOCK.findall(css):
        entries = {}
        for key, value in ENTRY.findall(body):
            entries[key.strip()] = value.strip()
        result.append((node, pseudo, entries))
    return result


def dark_stylesheets(plugins_dir):
    """Liest alle Stylesheets, die Plugins an das eingebaute Dark-Theme haengen."""
    for entry in sorted(Path(plugins_dir).iterdir()):
        if entry.name.startswith(OWN_BUNDLE):
            continue
        try:
            if entry.suffix == ".jar":
                with zipfile.ZipFile(entry) as jar:
                    if "plugin.xml" not in jar.namelist():
                        continue
                    xml = jar.read("plugin.xml")
                    read = lambda uri, jar=jar: jar.read(uri).decode("utf-8", "replace")
                    yield from _sheets(entry.name, xml, read)
            elif entry.is_dir() and (entry / "plugin.xml").is_file():
                xml = (entry / "plugin.xml").read_bytes()
                read = lambda uri, d=entry: (d / uri).read_text("utf-8", "replace")
                yield from _sheets(entry.name, xml, read)
        except (zipfile.BadZipFile, OSError, KeyError, ET.ParseError):
            continue


def _sheets(name, xml, read):
    root = ET.fromstring(xml)
    for ext in root.iter("extension"):
        if ext.get("point") != THEME_POINT:
            continue
        for sheet in ext.iter("stylesheet"):
            refs = [t.get("refid") for t in sheet.iter("themeid")]
            if DARK_THEME in refs and sheet.get("uri"):
                try:
                    yield name, sheet.get("uri"), read(sheet.get("uri"))
                except (KeyError, OSError):
                    pass


def main(theme_css, plugins_dir):
    path = Path(theme_css)
    css = path.read_text("utf-8")

    # Unsere Werte pro Preference-Knoten
    ours = {}
    for node, pseudo, entries in pref_blocks(css):
        if pseudo == OWN_PSEUDO:
            ours.setdefault(node, {}).update(entries)

    # Bloecke der anderen Plugins pro (Knoten, Pseudo); spaetere Dateien ueberschreiben Werte
    theirs = {}
    for plugin, uri, sheet in dark_stylesheets(plugins_dir):
        for node, pseudo, entries in pref_blocks(sheet):
            if node in ours and pseudo != OWN_PSEUDO:
                block = theirs.setdefault((node, pseudo), {"plugins": set(), "entries": {}})
                block["plugins"].add(plugin)
                block["entries"].update(entries)

    out = [
        "",
        "",
        "/* ==========================================================================",
        " * GENERIERT von tools/merge_prefs.py aus den Dark-Styles dieser Eclipse-Installation.",
        " * Doppelte ID = hoehere Gewichtung: unsere Farben gewinnen gegen das jeweilige Plugin.",
        " * ========================================================================== */",
    ]
    report = []
    for (node, pseudo), block in sorted(theirs.items()):
        mine = ours[node]
        overlap = [k for k in block["entries"] if k in mine]
        if not overlap:
            continue
        out.append("")
        out.append(f"/* {pseudo}: {len(overlap)} von {len(block['entries'])} Keys mit unseren Farben */")
        out.append(f"IEclipsePreferences#{node}#{node}:{pseudo} {{")
        out.append("    preferences:")
        for key, value in block["entries"].items():
            out.append(f"        '{key}={mine.get(key, value)}'")
        out.append("}")
        report.append(f"  {node:28s} gegen {pseudo:40s} {len(overlap):3d} Keys")

    path.write_text(css.rstrip() + "\n" + "\n".join(out) + "\n", "utf-8")
    print("Vorrang gegen andere Plugins erzeugt:")
    print("\n".join(report) if report else "  (keine Ueberschneidungen gefunden)")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
