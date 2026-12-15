/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import java.io.File;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.jface.resource.FontRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

/**
 * Noto Sans as the UI font (views, trees, tabs, dialogs, buttons).
 *
 * The font ships with the plugin (fonts/Noto_Sans, SIL Open Font License 1.1)
 * and is loaded only for this Eclipse process, not installed system-wide.
 * Editors, console and terminal keep their (monospace) font.
 *
 * Procedure: load the font, switch the JFace fonts (dialogs, headers, trees,
 * tabs) to Noto Sans, then set every control using the macOS system font to
 * Noto Sans of the same size: existing ones immediately, new ones on first
 * paint. Re-applying CSS is not enough, because Eclipse does not reset the
 * fonts of existing controls when doing so.
 */
final class NotoSans {
    static final String FAMILY = "Noto Sans";

    private static final String DIR = "fonts/Noto_Sans/static/";
    private static final String[] FILES = { "NotoSans-Regular.ttf", "NotoSans-Italic.ttf",
            "NotoSans-Medium.ttf", "NotoSans-SemiBold.ttf", "NotoSans-Bold.ttf", "NotoSans-BoldItalic.ttf" };

    /** JFace and workbench fonts used by the UI (not the editor font). */
    private static final String[] KEYS = { JFaceResources.DEFAULT_FONT, JFaceResources.DIALOG_FONT,
            JFaceResources.BANNER_FONT, JFaceResources.HEADER_FONT,
            "org.eclipse.ui.workbench.TAB_TEXT_FONT", "org.eclipse.ui.workbench.TREE_TABLE_FONT",
            "org.eclipse.ui.workbench.VIEW_MESSAGE_TEXT_FONT" };

    /** Call on the UI thread, before the other parts (changes sizes and layout). */
    static void install(Display display) {
        boolean ok = load(display);
        if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
            System.out.println("FONT loaded=" + ok);
        }
        if (!ok) {
            return;
        }
        FontRegistry registry = JFaceResources.getFontRegistry();
        for (String key : KEYS) {
            if (!registry.hasValueFor(key)) {
                continue;
            }
            FontData[] old = registry.getFontData(key);
            FontData[] noto = new FontData[old.length];
            for (int i = 0; i < old.length; i++) {
                noto[i] = new FontData(FAMILY, old[i].getHeight(), old[i].getStyle());
            }
            registry.put(key, noto);
        }
        // Switch existing controls now, new ones on first paint.
        NotoSans fonts = new NotoSans(display);
        for (Shell shell : display.getShells()) {
            fonts.applyTree(shell);
            shell.layout(true, true);
        }
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof Control c && !c.isDisposed() && fonts.seen.put(c.getShell(), Boolean.TRUE) == null) {
                fonts.fit(c.getShell()); // first paint of a dialog: its fonts may have changed after it was sized
            }
            if (e.widget instanceof Control c && c.getData(DONE_KEY) == null) {
                if (fonts.apply(c)) {
                    c.requestLayout();
                    fonts.fit(c.getShell());
                }
            }
        });
        if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
            debugFonts(display.getShells(), 0);
        }
    }

    private static final String DONE_KEY = "de.devprojekte.eclipsestyle.font";
    private final Display display;
    /** Noto font per size and style; lives as long as Eclipse. */
    private final Map<String, Font> cache = new HashMap<>();

    private NotoSans(Display display) {
        this.display = display;
    }

    /** Dialogs already checked once on their first paint. */
    private final Map<Shell, Boolean> seen = new java.util.WeakHashMap<>();

    /** Dialogs waiting for fit (one check per burst of font changes). */
    private final java.util.Set<Shell> fitting = new java.util.HashSet<>();

    /**
     * Noto Sans is a little taller than the macOS system font. A dialog has computed its size
     * before its controls are switched (on their first paint), so the last line of text could be
     * cut off (e.g. "Remember my decision" in "Open Associated Perspective?"). Once its controls
     * are switched, a dialog grows by what it lacks now, if that is only the few pixels the font
     * explains; larger differences (a list that would like more rows) stay as they are.
     */
    private void fit(Shell shell) {
        if (shell == null || shell.getParent() == null || !fitting.add(shell)) {
            return; // main windows keep their size
        }
        display.timerExec(30, () -> {
            fitting.remove(shell);
            // not getMaximized(): macOS reports a dialog at its natural size as "zoomed"
            if (shell.isDisposed() || !shell.isVisible()) {
                return;
            }
            org.eclipse.swt.graphics.Rectangle bounds = shell.getBounds();
            int want = shell.computeSize(shell.getClientArea().width, SWT.DEFAULT, true).y;
            int lack = want - bounds.height;
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                System.out.println("FIT '" + shell.getText() + "' " + bounds.height + " -> " + want);
            }
            if (lack <= 0 || lack > MAX_GROWTH) {
                return;
            }
            org.eclipse.swt.graphics.Rectangle screen = shell.getMonitor().getClientArea();
            int height = Math.min(bounds.height + lack, screen.y + screen.height - bounds.y);
            if (height > bounds.height) {
                shell.setSize(bounds.width, height);
                shell.layout(true, true);
            }
        });
    }

    /** The most a dialog grows for the font: a few pixels per line of text. */
    private static final int MAX_GROWTH = 48;

    private void applyTree(Control control) {
        apply(control);
        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                applyTree(child);
            }
        }
    }

    /**
     * Replaces a control's macOS system font with Noto Sans of the same size.
     * Editors and terminals (StyledText and other Canvas) are left untouched, as are
     * controls that a plugin deliberately gave a different font.
     */
    private boolean apply(Control control) {
        control.setData(DONE_KEY, Boolean.TRUE);
        if (control instanceof Canvas && !(control instanceof CTabFolder) && !(control instanceof CLabel)) {
            return false;
        }
        Font font = control.getFont();
        if (font == null || font.isDisposed()) {
            return false;
        }
        FontData data = font.getFontData()[0];
        if (!data.getName().startsWith(".")) { // ".AppleSystemUIFont" = system font
            return false;
        }
        String key = data.getHeight() + "/" + data.getStyle();
        Font noto = cache.computeIfAbsent(key,
                k -> new Font(display, new FontData(FAMILY, data.getHeight(), data.getStyle())));
        control.setFont(noto);
        return true;
    }

    private static void debugFonts(Control[] controls, int depth) {
        for (Control c : controls) {
            if (c instanceof org.eclipse.swt.widgets.Tree || c instanceof CTabFolder
                    || c instanceof org.eclipse.swt.widgets.Label) {
                System.out.println("FONT " + c.getClass().getSimpleName() + " " + c.getFont().getFontData()[0]);
            }
            if (c instanceof Composite comp && depth < 30) {
                debugFonts(comp.getChildren(), depth + 1);
            }
        }
    }

    private static boolean load(Display display) {
        Bundle own = FrameworkUtil.getBundle(NotoSans.class);
        boolean loaded = false;
        for (String file : FILES) {
            URL entry = own.getEntry(DIR + file);
            if (entry == null) {
                continue;
            }
            try {
                // Extract from the JAR into the Eclipse cache; loadFont needs a file path.
                File local = new File(FileLocator.toFileURL(entry).getPath());
                boolean ok = display.loadFont(local.getAbsolutePath());
                loaded |= ok;
                if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                    System.out.println("FONT " + local + " exists=" + local.exists() + " ok=" + ok);
                }
            } catch (java.io.IOException | RuntimeException e) {
                if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                    e.printStackTrace();
                }
            }
        }
        // getFontList is already cached in Eclipse and does not know the new font;
        // so check whether a created font really is Noto Sans.
        if (!loaded) {
            return false;
        }
        org.eclipse.swt.graphics.Font probe = new org.eclipse.swt.graphics.Font(display, FAMILY, 12, SWT.NORMAL);
        try {
            return FAMILY.equals(probe.getFontData()[0].getName());
        } finally {
            probe.dispose();
        }
    }
}
