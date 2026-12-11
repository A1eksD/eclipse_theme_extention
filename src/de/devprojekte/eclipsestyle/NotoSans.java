/*
 * Copyright (c) 2026 DevProjekte und Mitwirkende
 *
 * Dieses Programm und die begleitenden Materialien stehen unter der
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
 * Noto Sans als Schrift der Oberflaeche (Views, Baeume, Tabs, Dialoge, Buttons).
 *
 * Die Schrift liegt im Plugin (fonts/Noto_Sans, SIL Open Font License 1.1) und
 * wird nur fuer diesen Eclipse-Prozess geladen, nicht im System installiert.
 * Editoren, Konsole und Terminal behalten ihre (Monospace-)Schrift.
 *
 * Ablauf: Schrift laden, die Schriften von JFace (Dialoge, Ueberschriften,
 * Baeume, Tabs) auf Noto Sans umstellen, dann jedes Element mit der
 * macOS-Systemschrift auf Noto Sans gleicher Groesse setzen: die vorhandenen
 * sofort, neue beim ersten Zeichnen. Ein CSS-Neuanwenden reicht nicht, Eclipse
 * setzt Schriften bestehender Elemente dabei nicht neu.
 */
final class NotoSans {
    static final String FAMILY = "Noto Sans";

    private static final String DIR = "fonts/Noto_Sans/static/";
    private static final String[] FILES = { "NotoSans-Regular.ttf", "NotoSans-Italic.ttf",
            "NotoSans-Medium.ttf", "NotoSans-SemiBold.ttf", "NotoSans-Bold.ttf", "NotoSans-BoldItalic.ttf" };

    /** Schriften von JFace und der Workbench, die die Oberflaeche nutzt (nicht die Editor-Schrift). */
    private static final String[] KEYS = { JFaceResources.DEFAULT_FONT, JFaceResources.DIALOG_FONT,
            JFaceResources.BANNER_FONT, JFaceResources.HEADER_FONT,
            "org.eclipse.ui.workbench.TAB_TEXT_FONT", "org.eclipse.ui.workbench.TREE_TABLE_FONT",
            "org.eclipse.ui.workbench.VIEW_MESSAGE_TEXT_FONT" };

    /** Im UI-Thread aufrufen, vor den anderen Teilen (aendert Groessen und Layout). */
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
        // Bestehende Elemente umstellen, neue beim ersten Zeichnen.
        NotoSans fonts = new NotoSans(display);
        for (Shell shell : display.getShells()) {
            fonts.applyTree(shell);
            shell.layout(true, true);
        }
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof Control c && c.getData(DONE_KEY) == null) {
                if (fonts.apply(c)) {
                    c.requestLayout();
                }
            }
        });
        if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
            debugFonts(display.getShells(), 0);
        }
    }

    private static final String DONE_KEY = "de.devprojekte.eclipsestyle.font";
    private final Display display;
    /** Noto-Schrift je Groesse und Stil; lebt so lange wie Eclipse. */
    private final Map<String, Font> cache = new HashMap<>();

    private NotoSans(Display display) {
        this.display = display;
    }

    private void applyTree(Control control) {
        apply(control);
        if (control instanceof Composite composite) {
            for (Control child : composite.getChildren()) {
                applyTree(child);
            }
        }
    }

    /**
     * Ersetzt die macOS-Systemschrift eines Elements durch Noto Sans gleicher Groesse.
     * Editoren und Terminals (StyledText und andere Canvas) bleiben unberuehrt, ebenso
     * Elemente, denen ein Plugin bewusst eine andere Schrift gegeben hat.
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
        if (!data.getName().startsWith(".")) { // ".AppleSystemUIFont" = Systemschrift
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
                // Aus dem JAR in den Cache von Eclipse entpacken; loadFont braucht einen Dateipfad.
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
        // getFontList ist in Eclipse schon zwischengespeichert und kennt die neue Schrift nicht;
        // deshalb pruefen, ob eine erzeugte Schrift wirklich Noto Sans ist.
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
