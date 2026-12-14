/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.e4.ui.css.core.impl.dom.CSSStyleSheetImpl;
import org.eclipse.e4.ui.css.core.impl.parser.CssParser;

/**
 * Checks a CSS file with exactly the CSS parser of the installed Eclipse.
 * Called by build.sh so that a syntax error never again prevents Eclipse
 * from starting.
 */
public class CssCheck {
    public static void main(String[] args) throws Exception {
        String css = Files.readString(Path.of(args[0]));
        CSSStyleSheetImpl sheet = CssParser.parseStyleSheet(css);
        System.out.println("CSS check OK: " + sheet.getRules().size() + " rules in " + args[0]);
    }
}
