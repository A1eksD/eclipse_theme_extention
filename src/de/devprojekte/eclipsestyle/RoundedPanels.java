/*
 * Copyright (c) 2026 DevProjekte und Mitwirkende
 *
 * Dieses Programm und die begleitenden Materialien stehen unter der
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Layout;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * Bereiche als abgerundete "Inseln" wie im neuen IntelliJ-UI.
 *
 * Jede Ansicht (Package Explorer, Editor, Konsole ...) liegt als eigene Karte
 * mit runden Ecken auf der dunklen Fensterflaeche, mit kleinem Abstand zu den
 * Nachbarn und zum Fensterrand.
 *
 * Abstaende: Eclipse ordnet die Bereiche mit seinem SashLayout an. Dessen
 * Felder sashWidth (Abstand zwischen Bereichen) und margin* (Rand aussen) sind
 * nicht oeffentlich und werden per Reflection gesetzt. Fehlt das Feld in einer
 * anderen Eclipse-Version, bleibt einfach alles, wie es ist.
 *
 * Runde Ecken: Der Inhalt jeder Karte wird auf einen kleinen Innenabstand (INSET)
 * begrenzt, damit er nie in die Ecken reicht. (Eclipse legt ihn sonst bis ueber
 * den unteren Rand; marginWidth/marginHeight der CTabFolder beachtet der
 * Eclipse-Renderer nicht, gemessen.) Die Ecken selbst uebermalt das Plugin nach
 * dem Zeichnen der Karte mit der Farbe dahinter, kantengeglaettet ueber einen
 * Alphakanal. Bewusst ohne Core-Animation-Ebenen: Mit Ebenen zeichnet macOS die
 * Hintergrundbilder der Akzentfarbe je nach Ebene gespiegelt oder versetzt
 * (ausprobiert), und das aendert sich beim Bedienen.
 *
 * Abschalten: Eclipse mit -Dde.devprojekte.eclipsestyle.rounded=false starten.
 */
final class RoundedPanels {

    /** Abstand zwischen den Karten und zum Fensterrand, in Punkten. */
    static final int GAP = 6;
    /** Eckenradius der Karten, in Punkten. */
    static final int RADIUS = 10;
    /**
     * Innenabstand des Inhalts zum Kartenrand, in Punkten. Mit 3 liegt die Ecke des
     * Inhalts bei Radius 10 gerade noch innerhalb des Bogens (Abstand zum
     * Mittelpunkt sqrt(7^2 + 7^2) < 10).
     */
    static final int INSET = 3;

    private static final String SASH_LAYOUT = "org.eclipse.e4.ui.workbench.renderers.swt.SashLayout";
    private static final String CSS_CLASS_KEY = "org.eclipse.e4.ui.css.CssClassName";
    private static final String PAINT_KEY = "de.devprojekte.eclipsestyle.roundedPaint";
    /** Markiert die kleinen Masken ueber den unteren Ecken (siehe mask). */
    static final String MASK_KEY = "de.devprojekte.eclipsestyle.cornerMask";

    /** Woher die Farben fuer die Ecken kommen; die Akzentfarbe ersetzt das. */
    interface Backdrop {
        /** Farbe der Flaeche hinter den Karten an einem Fensterpunkt (Punkte). */
        RGB gap(Shell shell, double x, double y);

        /** Farbe der Karte selbst an einem Fensterpunkt, oder null, wenn sie einfarbig ist. */
        RGB card(CTabFolder folder, double x, double y);

        /** Zeichnet den Inhalt der Karte (Verlauf), bevor die Ecken darueber kommen. */
        default void paint(CTabFolder folder, GC gc) {
        }
    }

    private static final RGB GAP_COLOR = new RGB(0x1A, 0x1A, 0x1A);

    static volatile Backdrop backdrop = new Backdrop() {
        @Override
        public RGB gap(Shell shell, double x, double y) {
            return GAP_COLOR;
        }

        @Override
        public RGB card(CTabFolder folder, double x, double y) {
            return null;
        }
    };

    /** Zaehler, damit die Eckbilder neu entstehen, wenn sich die Farben aendern. */
    private static int backdropVersion;

    /** Fertige Eckbilder je Karte. */
    private static final Map<CTabFolder, Corners> CACHE = new WeakHashMap<>();

    private record Corners(String key, Image topLeft, Image topRight, Image bottomLeft, Image bottomRight,
            Image maskLeft, Image maskRight) {
        void dispose() {
            for (Image image : new Image[] { topLeft, topRight, bottomLeft, bottomRight, maskLeft, maskRight }) {
                if (image != null && !image.isDisposed()) {
                    image.dispose();
                }
            }
        }
    }

    private RoundedPanels() {
    }

    static void install(Display display) {
        Runnable run = () -> apply(display);
        // Neue oder neu angeordnete Bereiche: kurz sammeln, dann einmal anwenden.
        // timerExec mit demselben Runnable verschiebt den Termin nur.
        Listener schedule = event -> {
            if (event.widget instanceof Composite && !display.isDisposed()) {
                display.timerExec(60, run);
            }
        };
        display.addFilter(SWT.Show, schedule);
        display.addFilter(SWT.Resize, schedule);
        // Eclipse setzt den Inhalt beim Tab-Wechsel und Groessenwechsel neu: sofort begrenzen.
        Listener fit = event -> {
            if (event.widget instanceof Control control && control.getParent() instanceof CTabFolder folder
                    && folder.getData(PAINT_KEY) != null) {
                fit(folder);
            }
        };
        display.addFilter(SWT.Resize, fit);
        display.addFilter(SWT.Move, fit);
        apply(display);
    }

    /** Die Farben hinter den Karten haben sich geaendert: Ecken neu zeichnen. */
    static void backdropChanged(Shell shell) {
        backdropVersion++;
        redrawCards(shell);
    }

    private static void redrawCards(Composite parent) {
        for (Control child : parent.getChildren()) {
            if (child instanceof CTabFolder folder && folder.getData(PAINT_KEY) != null) {
                folder.redraw();
            }
            if (child instanceof Composite composite) {
                redrawCards(composite);
            }
        }
    }

    private static void apply(Display display) {
        if (display.isDisposed()) {
            return;
        }
        for (IWorkbenchWindow window : PlatformUI.getWorkbench().getWorkbenchWindows()) {
            Shell shell = window.getShell();
            if (shell != null && !shell.isDisposed()) {
                walk(shell, false);
            }
        }
    }

    private static void walk(Composite parent, boolean insideSash) {
        for (Control child : parent.getChildren()) {
            if (child.isDisposed()) {
                continue;
            }
            if (child instanceof CTabFolder folder && isCard(folder)) {
                round(folder);
            }
            if (child instanceof Composite composite) {
                Layout layout = composite.getLayout();
                boolean sash = layout != null && SASH_LAYOUT.equals(layout.getClass().getName());
                if (sash) {
                    spread(composite, layout, !insideSash);
                }
                walk(composite, insideSash || sash);
            }
        }
    }

    /** true, wenn die Flaeche eine runde Karte ist, die ihre Ecken selbst zeichnet. */
    static boolean isCard(Control control) {
        return control instanceof CTabFolder folder && control.getData(PAINT_KEY) != null && isCard(folder);
    }

    /**
     * Ansichts- und Editor-Stapel. Der Editorbereich (MArea) selbst ist keine Karte:
     * Bei geteilten Editoren wird so jeder Editor-Stapel eine eigene Karte, und die
     * Flaeche dazwischen zeigt wie ueberall den Hintergrund des Fensters.
     */
    private static boolean isCard(CTabFolder folder) {
        Object cls = folder.getData(CSS_CLASS_KEY);
        String c = cls instanceof String s ? s : "";
        return c.contains("MPartStack");
    }

    /** Abstaende im SashLayout; Rand aussen nur beim aeussersten, sonst doppelt. */
    private static void spread(Composite host, Layout layout, boolean outermost) {
        try {
            boolean changed = setInt(layout, "sashWidth", GAP);
            if (outermost) {
                changed |= setInt(layout, "marginLeft", GAP);
                changed |= setInt(layout, "marginRight", GAP);
                changed |= setInt(layout, "marginTop", GAP);
                changed |= setInt(layout, "marginBottom", GAP);
            }
            if (changed) {
                host.layout(true);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // andere Eclipse-Version: Abstaende bleiben wie sie sind
        }
    }

    private static boolean setInt(Object target, String name, int value) throws ReflectiveOperationException {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        if (f.getInt(target) == value) {
            return false;
        }
        f.setInt(target, value);
        return true;
    }

    /** Inhalt begrenzen und die Ecken nach dem Zeichnen der Karte uebermalen. */
    private static void round(CTabFolder folder) {
        if (folder.getData(PAINT_KEY) == null) {
            folder.setData(PAINT_KEY, Boolean.TRUE);
            folder.addListener(SWT.Paint, e -> paintCorners(folder, e.gc));
            folder.addListener(SWT.Resize, e -> fit(folder));
            folder.addListener(SWT.Dispose, e -> {
                Corners gone = CACHE.remove(folder);
                if (gone != null) {
                    gone.dispose();
                }
            });
            // Unten reicht der Inhalt (Baum, Editor, Webseite ...) bis an die Ecken. Er ist
            // ein eigenes Steuerelement, ueber das die Karte nicht malen kann. Zwei kleine,
            // durchsichtige Masken darueber runden auch seine Ecken ab.
            mask(folder, true);
            mask(folder, false);
            folder.redraw();
        }
        fit(folder);
    }

    private static void mask(CTabFolder folder, boolean left) {
        Canvas mask = new Canvas(folder, SWT.NO_BACKGROUND | SWT.NO_FOCUS);
        mask.setData(MASK_KEY, left ? "left" : "right");
        mask.setBackgroundImage(clear(folder.getDisplay()));
        mask.addListener(SWT.Paint, e -> {
            Corners corners = CACHE.get(folder);
            Image image = corners == null ? null : left ? corners.maskLeft() : corners.maskRight();
            if (image != null && !image.isDisposed()) {
                e.gc.drawImage(image, 0, 0);
            }
        });
    }

    private static Image clearImage;

    /** Durchsichtiges Bild: CSS gibt Canvas-Flaechen sonst eine deckende Farbe. */
    private static Image clear(Display display) {
        if (clearImage == null || clearImage.isDisposed()) {
            clearImage = new Image(display, (int zoom) -> {
                ImageData data = new ImageData(4, 4, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
                data.alphaData = new byte[16];
                return data;
            });
        }
        return clearImage;
    }

    /** Inhalt der Tabs in den Bereich innerhalb des Innenabstands schieben. */
    private static void fit(CTabFolder folder) {
        if (folder.isDisposed()) {
            return;
        }
        Point size = folder.getSize();
        Rectangle inner = new Rectangle(INSET, INSET, size.x - 2 * INSET, size.y - 2 * INSET);
        if (inner.width <= 0 || inner.height <= 0) {
            return;
        }
        for (Control child : folder.getChildren()) {
            Object side = child.getData(MASK_KEY);
            if (side != null) {
                Rectangle at = new Rectangle("left".equals(side) ? 0 : size.x - RADIUS, size.y - RADIUS, RADIUS, RADIUS);
                if (!child.getBounds().equals(at)) {
                    child.setBounds(at);
                    child.redraw();
                }
                child.moveAbove(null);
            }
        }
        for (CTabItem item : folder.getItems()) {
            Control control = item.getControl();
            if (control == null || control.isDisposed() || control.getParent() != folder) {
                continue;
            }
            Rectangle bounds = control.getBounds();
            Rectangle wanted = bounds.intersection(inner);
            if (wanted.width > 0 && wanted.height > 0 && !wanted.equals(bounds)) {
                control.setBounds(wanted);
            }
        }
    }

    private static void paintCorners(CTabFolder folder, GC gc) {
        backdrop.paint(folder, gc);
        Point size = folder.getSize();
        int r = RADIUS;
        if (size.x < 2 * r || size.y < 2 * r) {
            return;
        }
        Shell shell = folder.getShell();
        Point origin = folder.getDisplay().map(folder, shell, 0, 0);
        boolean maximized = folder.getMaximized() || folder.getMinimized();
        String key = size + "|" + origin + "|" + backdropVersion + "|" + maximized;
        Corners corners = CACHE.get(folder);
        if (corners == null || !corners.key().equals(key)) {
            if (corners != null) {
                corners.dispose();
            }
            corners = build(folder, shell, origin, size, key);
            CACHE.put(folder, corners);
            for (Control child : folder.getChildren()) {
                if (child.getData(MASK_KEY) != null) {
                    child.redraw();
                }
            }
        }
        gc.drawImage(corners.topLeft(), 0, 0);
        gc.drawImage(corners.topRight(), size.x - r, 0);
        gc.drawImage(corners.bottomLeft(), 0, size.y - r);
        gc.drawImage(corners.bottomRight(), size.x - r, size.y - r);
    }

    private static Corners build(CTabFolder folder, Shell shell, Point origin, Point size, String key) {
        int r = RADIUS;
        Display display = folder.getDisplay();
        Backdrop b = backdrop;
        boolean filled = b.card(folder, origin.x + INSET, origin.y + size.y / 2.0) != null;
        Image tl = corner(display, b, shell, folder, origin, 0, 0, r, r, r, filled, false);
        Image tr = corner(display, b, shell, folder, origin, size.x - r, 0, 0, r, r, filled, false);
        Image bl = corner(display, b, shell, folder, origin, 0, size.y - r, r, 0, r, filled, false);
        Image br = corner(display, b, shell, folder, origin, size.x - r, size.y - r, 0, 0, r, filled, false);
        Image ml = corner(display, b, shell, folder, origin, 0, size.y - r, r, 0, r, filled, true);
        Image mr = corner(display, b, shell, folder, origin, size.x - r, size.y - r, 0, 0, r, filled, true);
        return new Corners(key, tl, tr, bl, br, ml, mr);
    }

    /**
     * Eckbild der Groesse r x r an (px, py) in der Karte. (cx, cy) ist der
     * Kreismittelpunkt im Eckbild. Ausserhalb des Bogens: Farbe dahinter,
     * kantengeglaettet; innerhalb: Kartenrand (falls filled) oder durchsichtig.
     * Als Maske (mask): dazu ein Ring in der Kartenfarbe bis zum Bogen des Inhalts
     * (Radius r - INSET, gleicher Mittelpunkt); erst innerhalb davon durchsichtig.
     */
    private static Image corner(Display display, Backdrop b, Shell shell, CTabFolder folder, Point origin,
            int px, int py, int cx, int cy, int r, boolean filled, boolean mask) {
        RGB plain = bodyColor(folder);
        double innerR = r - INSET;
        return new Image(display, (int zoom) -> {
            double scale = zoom / 100.0;
            int n = Math.max(1, (int) Math.round(r * scale));
            ImageData data = new ImageData(n, n, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
            byte[] alpha = new byte[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    double lx = (x + 0.5) / scale;
                    double ly = (y + 0.5) / scale;
                    double dist = Math.hypot(lx - cx, ly - cy);
                    // Anteil des Pixels ausserhalb des Bogens (0 innen, 1 aussen).
                    double outside = Math.max(0, Math.min(1, (dist - r) * scale + 0.5));
                    double wx = origin.x + px + lx;
                    double wy = origin.y + py + ly;
                    RGB back = b.gap(shell, wx, wy);
                    RGB inner = filled ? b.card(folder, wx, wy) : null;
                    RGB c;
                    double a;
                    if (mask) {
                        // Kartenfarbe im Ring, aussen die Farbe dahinter, innen durchsichtig.
                        RGB ring = inner != null ? inner : plain;
                        double inside = Math.max(0, Math.min(1, (innerR - dist) * scale + 0.5));
                        c = mix(ring, back, outside);
                        a = outside > 0 ? 1 : 1 - inside;
                    } else if (inner != null) {
                        c = mix(inner, back, outside);
                        a = 1;
                    } else {
                        c = back;
                        a = outside;
                    }
                    data.setPixel(x, y, (c.red << 16) | (c.green << 8) | c.blue);
                    alpha[y * n + x] = (byte) Math.round(a * 255);
                }
            }
            data.alphaData = alpha;
            return data;
        });
    }

    /**
     * Farbe, mit der Eclipse die Flaeche unter den Tabs fuellt (CSS swt-selected-tab-fill).
     * getBackground() liefert dort eine andere Farbe (gemessen), deshalb aus dem Renderer.
     */
    private static RGB bodyColor(CTabFolder folder) {
        try {
            Object renderer = folder.getRenderer();
            for (Class<?> c = renderer.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField("selectedTabFillColors");
                    f.setAccessible(true);
                    if (f.get(renderer) instanceof org.eclipse.swt.graphics.Color[] colors && colors.length > 0
                            && colors[colors.length - 1] != null) {
                        return colors[colors.length - 1].getRGB();
                    }
                    break;
                } catch (NoSuchFieldException e) {
                    // weiter in der Oberklasse
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // andere Eclipse-Version: Hintergrundfarbe nehmen
        }
        return folder.getBackground().getRGB();
    }

    private static RGB mix(RGB a, RGB b, double t) {
        return new RGB((int) Math.round(a.red + (b.red - a.red) * t), (int) Math.round(a.green + (b.green - a.green) * t),
                (int) Math.round(a.blue + (b.blue - a.blue) * t));
    }
}
