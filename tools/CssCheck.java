/*
 * Copyright (c) 2026 DevProjekte und Mitwirkende
 *
 * Dieses Programm und die begleitenden Materialien stehen unter der
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.e4.ui.css.core.impl.dom.CSSStyleSheetImpl;
import org.eclipse.e4.ui.css.core.impl.parser.CssParser;

/**
 * Prueft eine CSS-Datei mit genau dem CSS-Parser der installierten Eclipse.
 * Wird von build.sh aufgerufen, damit ein Syntaxfehler nie wieder Eclipse
 * am Starten hindert.
 */
public class CssCheck {
    public static void main(String[] args) throws Exception {
        String css = Files.readString(Path.of(args[0]));
        CSSStyleSheetImpl sheet = CssParser.parseStyleSheet(css);
        System.out.println("CSS-Pruefung OK: " + sheet.getRules().size() + " Regeln in " + args[0]);
    }
}
