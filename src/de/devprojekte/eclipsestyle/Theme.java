/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package de.devprojekte.eclipsestyle;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;

/**
 * Which Eclipse theme is active: the built-in "Dark" or "Light" theme. The plugin
 * styles both; every class takes its colors from here.
 *
 * The theme is read once at startup. Eclipse itself asks for a restart after a
 * theme change, so that is enough.
 */
final class Theme {
    static final String DARK_ID = "org.eclipse.e4.ui.css.theme.e4_dark";
    static final String LIGHT_ID = "org.eclipse.e4.ui.css.theme.e4_default";

    private static final String ID = Platform.getPreferencesService()
            .getString("org.eclipse.e4.ui.css.swt.theme", "themeid", "", null);

    private Theme() {
    }

    /** True for the dark theme (also when no theme was chosen yet and macOS is dark). */
    static boolean dark() {
        return ID.isEmpty() ? Display.isSystemDarkTheme() : ID.contains("dark");
    }

    /** Dark or Light: the two themes the plugin has colors for. Other themes stay untouched. */
    static boolean supported() {
        return ID.isEmpty() || ID.contains("dark") || ID.equals(LIGHT_ID);
    }

    /** Window background: bars and the gaps between the panels. */
    static RGB bar() {
        return dark() ? new RGB(0x1A, 0x1A, 0x1A) : new RGB(0xEB, 0xEC, 0xF0);
    }

    /** Is this color dark (relative luminance below 35 %)? */
    static boolean isDark(RGB rgb) {
        return (0.2126 * rgb.red + 0.7152 * rgb.green + 0.0722 * rgb.blue) / 255.0 < 0.35;
    }
}
