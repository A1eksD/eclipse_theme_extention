/*
 * Copyright (c) 2026 DevProjekte und Mitwirkende
 *
 * Dieses Programm und die begleitenden Materialien stehen unter der
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import java.io.StringReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.eclipse.core.runtime.Platform;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CCombo;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.DateTime;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * Akzentfarbe wie die Projektfarbe in IntelliJ.
 *
 * Beim Start wird eine zufaellige Farbe gewaehlt. Sie liegt voll auf der
 * oberen Leiste ueber der linken Seitenleiste, laeuft nach rechts in die
 * normale Leistenfarbe aus und fliesst in der linken Seitenleiste von oben
 * nach unten weich in den Sidebar-Ton.
 *
 * Technik: Jedes Steuerelement in diesen Bereichen bekommt als
 * Hintergrundbild genau seinen Ausschnitt aus EINEM Verlauf, der in
 * Fensterkoordinaten berechnet wird. Dadurch gibt es keine Kanten zwischen
 * Leiste, Tab-Zeile und Baum. ToolBars und ToolItems werden durchsichtig
 * gemacht, damit der Verlauf dahinter durchscheint. Die Tab-Zeile der
 * Seitenleiste zeichnet Eclipse selbst; sie bekommt die Farbe ueber eine zur
 * Laufzeit erzeugte CSS-Regel.
 *
 * Die Eigenheiten von macOS (wann ein Hintergrundbild gezeichnet wird) sind
 * ausprobiert und an den jeweiligen Stellen kommentiert.
 *
 * Abschalten: Eclipse mit -Dde.devprojekte.eclipsestyle.glow=false starten.
 */
public final class AccentGlow implements IStartup {

    @Override
    public void earlyStartup() {
        Display display = PlatformUI.getWorkbench().getDisplay();
        display.asyncExec(() -> {
            if (!Painter.isDarkTheme()) {
                return;
            }
            // Zuerst: wendet das CSS neu an, das muss vor dem Verlauf passieren.
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.font"))) {
                NotoSans.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.controls"))) {
                MaterialControls.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.icons"))) {
                FolderIcons.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.glow"))) {
                new Painter(display).install();
            }
        });
    }

    /** Laeuft vollstaendig im UI-Thread. */
    static final class Painter {
        private static final String CSS_ID_KEY = "org.eclipse.e4.ui.css.id";
        private static final String CSS_CLASS_KEY = "org.eclipse.e4.ui.css.CssClassName";
        private static final String CSS_ENGINE_KEY = "org.eclipse.e4.ui.css.core.engine";
        private static final String MAIN_TOOLBAR_ID = "org-eclipse-ui-main-toolbar";
        /** Untere Leiste (Statuszeile) und rechte Randleiste: dort liegt die zweite Farbe. */
        private static final String STATUS_TRIM_ID = "org-eclipse-ui-trim-status";
        private static final String RIGHT_TRIM_ID = "org-eclipse-ui-trim-vertical2";
        private static final String EDITOR_AREA_ID = "org-eclipse-ui-editorss";

        /** Ausgangsfarben aus css/darker-ui.css: obere Leiste und Seitenleiste. */
        private static final RGB BAR_BASE = new RGB(0x1A, 0x1A, 0x1A);
        private static final RGB SIDEBAR_BASE = new RGB(0x26, 0x28, 0x26);

        private final Display display;
        private final RGB tint;
        private final RGB tintHot;
        /** Zweite Farbe fuer die Ecke unten rechts, passend zur ersten. */
        private final RGB tint2;
        private final Set<String> styledStackIds = new HashSet<>();
        private final Map<Control, Applied> applied = new IdentityHashMap<>();
        private final Set<Control> tinted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        private final Runnable refresh = this::refresh;
        private boolean refreshing;

        /** Was ein Steuerelement zuletzt bekommen hat, damit nichts doppelt gerechnet wird. */
        private record Applied(Image image, String key) {
        }

        /**
         * Der Verlauf in Fensterkoordinaten: Staerke 1 = volle Akzentfarbe.
         * dir = 1: voll oben links, laeuft nach rechts und unten aus.
         * dir = -1: gespiegelt, voll unten rechts, laeuft nach links und oben aus.
         */
        private record Field(int fullX, int fadeWidth, int fullY, int fadeHeight, int dir, RGB tint) {
            double fx(double x) {
                return ease(dir * (x - fullX) / fadeWidth);
            }

            double fy(double y) {
                return ease(dir * (y - fullY) / fadeHeight);
            }

            /** 1 vor dem Start, dann weich (Kosinus) auf 0. */
            private static double ease(double s) {
                if (s <= 0) {
                    return 1;
                }
                if (s >= 1) {
                    return 0;
                }
                return 0.5 * (1 + Math.cos(Math.PI * s));
            }
        }

        Painter(Display display) {
            this.display = display;
            // Zufaelliger Farbton, Saettigung und Helligkeit fest, damit jede Farbe
            // auf dem dunklen Theme ruhig wirkt und Text gut lesbar bleibt.
            float hue = new Random().nextFloat() * 360f;
            this.tint = new RGB(hue, 0.50f, 0.36f);
            this.tintHot = new RGB(hue, 0.45f, 0.44f);
            // Zweite Farbe wie bei den Slack-Themes: nicht dieselbe, sondern ein
            // Nachbarton (45 Grad weiter auf dem Farbkreis), etwas kraeftiger.
            // So passen beide zusammen: Lila -> Pink, Blau -> Violett, Gruen -> Tuerkis.
            this.tint2 = new RGB((hue + 45f) % 360f, 0.55f, 0.38f);
        }

        void install() {
            if (!isDarkTheme()) {
                return;
            }
            Listener schedule = event -> {
                if (!refreshing && event.widget instanceof Control) {
                    display.timerExec(80, refresh);
                }
            };
            display.addFilter(SWT.Resize, schedule);
            display.addFilter(SWT.Show, schedule);
            display.addFilter(SWT.Move, schedule);
            // CSS faerbt bei Fokuswechseln neu ein; danach den Verlauf erneuern.
            display.addFilter(SWT.FocusIn, schedule);
            refresh();
        }

        static boolean isDarkTheme() {
            String themeId = Platform.getPreferencesService()
                    .getString("org.eclipse.e4.ui.css.swt.theme", "themeid", "", null);
            return themeId.contains("dark");
        }

        private void refresh() {
            if (display.isDisposed()) {
                return;
            }
            refreshing = true;
            try {
                Set<Control> wanted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
                for (IWorkbenchWindow window : PlatformUI.getWorkbench().getWorkbenchWindows()) {
                    Shell shell = window.getShell();
                    if (shell != null && !shell.isDisposed() && shell.isVisible()) {
                        paintWindow(shell, wanted);
                    }
                }
                for (var it = tinted.iterator(); it.hasNext();) {
                    Control control = it.next();
                    if (control.isDisposed()) {
                        it.remove();
                    } else if (!wanted.contains(control)) {
                        it.remove(); // vor restyle: sonst greift der Paint-Waechter
                        OwnBackground.nativeClear(control, false);
                        restyle(control);
                    }
                }
                // Steuerelemente, die nicht mehr im Bereich liegen, zuruecksetzen.
                for (var it = applied.entrySet().iterator(); it.hasNext();) {
                    var entry = it.next();
                    Control control = entry.getKey();
                    if (control.isDisposed()) {
                        entry.getValue().image().dispose();
                        it.remove();
                    } else if (!wanted.contains(control)) {
                        if (control.getBackgroundImage() == entry.getValue().image()) {
                            control.setBackgroundImage(null);
                            restyle(control);
                        }
                        entry.getValue().image().dispose();
                        it.remove();
                    }
                }
            } finally {
                refreshing = false;
            }
        }

        private void paintWindow(Shell shell, Set<Control> wanted) {
            Rectangle area = shell.getClientArea();
            if (area.width <= 0 || area.height <= 0) {
                return;
            }
            List<Control> topBars = new ArrayList<>();
            List<Control> bottomBars = new ArrayList<>();
            List<CTabFolder> viewStacks = new ArrayList<>();
            Control[] editorArea = new Control[1];
            collect(shell, topBars, bottomBars, viewStacks, editorArea);

            int editorLeft = editorArea[0] != null && editorArea[0].isVisible()
                    ? toShell(shell, editorArea[0]).x
                    : area.width * 2 / 5;

            // Linke Seitenleiste: die View-Stapel ganz links, links vom Editor.
            int minX = Integer.MAX_VALUE;
            for (CTabFolder stack : viewStacks) {
                minX = Math.min(minX, toShell(shell, stack).x);
            }
            List<CTabFolder> left = new ArrayList<>();
            int sidebarRight = 0;
            int headerBottom = Integer.MAX_VALUE;
            for (CTabFolder stack : viewStacks) {
                Rectangle r = toShell(shell, stack);
                if (r.x <= minX + 2 && r.x + r.width <= editorLeft + 2) {
                    left.add(stack);
                    sidebarRight = Math.max(sidebarRight, r.x + r.width);
                    headerBottom = Math.min(headerBottom, r.y + stack.getTabHeight() + 4);
                }
            }

            int trimBottom = 0;
            for (Control bar : topBars) {
                Rectangle r = toShell(shell, bar);
                trimBottom = Math.max(trimBottom, r.y + r.height);
            }
            if (left.isEmpty()) {
                sidebarRight = area.width / 5;
                headerBottom = trimBottom;
            }

            Field field = new Field(sidebarRight, Math.max(220, area.width * 35 / 100), headerBottom,
                    Math.max(260, (area.height - headerBottom) * 55 / 100), 1, tint);
            // Ecke unten rechts: voll am rechten Rand und auf der Statuszeile, nach links
            // ueber gut ein Drittel der Breite und nach oben ueber gut ein Drittel der Hoehe weich aus.
            Field corner = new Field(area.width - Math.max(60, area.width / 12), Math.max(240, area.width * 32 / 100),
                    area.height - Math.max(60, area.height / 8), Math.max(220, area.height * 38 / 100), -1, tint2);
            for (Control bar : bottomBars) {
                paintTree(shell, bar, corner, BAR_BASE, wanted);
            }

            for (Control bar : topBars) {
                paintTree(shell, bar, field, BAR_BASE, wanted);
            }
            for (CTabFolder stack : left) {
                styleStackHeader(stack);
                for (Control child : stack.getChildren()) {
                    paintTree(shell, child, field, SIDEBAR_BASE, wanted);
                }
            }
        }

        /** Sucht obere Leiste, View-Stapel und Editorbereich. */
        private void collect(Composite parent, List<Control> topBars, List<Control> bottomBars,
                List<CTabFolder> viewStacks, Control[] editorArea) {
            for (Control child : parent.getChildren()) {
                if (!child.isVisible()) {
                    continue;
                }
                String id = cssId(child);
                if (MAIN_TOOLBAR_ID.equals(id)) {
                    topBars.add(child);
                    continue;
                }
                if (STATUS_TRIM_ID.equals(id) || RIGHT_TRIM_ID.equals(id)) {
                    bottomBars.add(child);
                    continue;
                }
                if (EDITOR_AREA_ID.equals(id)) {
                    editorArea[0] = child;
                    continue; // Editor-Stapel nicht als Seitenleiste werten
                }
                if (child instanceof CTabFolder folder && cssClass(child).contains("MPartStack")
                        && !cssClass(child).contains("EditorStack")) {
                    viewStacks.add(folder);
                    continue;
                }
                if (child instanceof Composite composite && !(child instanceof CTabFolder)) {
                    collect(composite, topBars, bottomBars, viewStacks, editorArea);
                }
            }
        }

        /** Gibt dem Steuerelement und allen Kindern ihren Ausschnitt des Verlaufs. */
        private void paintTree(Shell shell, Control control, Field field, RGB fallback, Set<Control> wanted) {
            if (control.isDisposed() || !control.isVisible() || isInput(control)) {
                return;
            }
            Point size = control.getSize();
            if (control instanceof ToolBar || control instanceof Tree || control instanceof Table) {
                // Diese Elemente bekommen kein eigenes Bild, sondern werden durchsichtig:
                // Der Verlauf des Behaelters dahinter scheint durch und bleibt stehen, auch
                // wenn der Baum aufgeklappt oder gescrollt wird. (Ein eigenes Bild im Baum
                // wuerde auf macOS mit dem Inhalt mitwandern.)
                makeClear(control);
                wanted.add(control);
                tinted.add(control);
                return;
            }
            if (size.x > 0 && size.y > 0) {
                Rectangle r = toShell(shell, control);
                RGB base = fallback;
                // macOS (ausprobiert): Behaelter zeichnen ihr Hintergrundbild nur mit eigener Farbe.
                if (!OwnBackground.hasOwnBackground(control)) {
                    control.setBackground(baseColor(fallback));
                }
                // Durchsichtige Baeume/Tabellen zeigen das Bild ihres Behaelters auf macOS um die
                // Hoehe der Titelleiste versetzt (ausprobiert). Das Bild wird deshalb um diese
                // Hoehe laenger und unterhalb des Baumanfangs entsprechend verschoben, damit der
                // Verlauf innen und aussen genau aneinander passt und nichts umbricht.
                int treeTop = -1;
                if (control instanceof Composite composite) {
                    for (Control child : composite.getChildren()) {
                        if (child.isVisible() && (child instanceof Tree || child instanceof Table)) {
                            int top = child.getLocation().y;
                            treeTop = treeTop < 0 ? top : Math.min(treeTop, top);
                        }
                    }
                }
                int shift = treeTop >= 0 ? titleBarOffset(shell) : 0;
                String key = r.x + "," + r.y + "," + size.x + "," + size.y + "|" + treeTop + "," + shift
                        + "|" + base + "|" + field;
                Applied previous = applied.get(control);
                wanted.add(control);
                if (previous == null || !previous.key().equals(key)
                        || control.getBackgroundImage() != previous.image()) {
                    Image image = gradientImage(r.x, r.y, size.x, size.y, treeTop, shift, base, field);
                    control.setBackgroundImage(image);
                    control.redraw(); // macOS zeichnet sonst erst beim naechsten Hover neu
                    if (previous != null) {
                        previous.image().dispose();
                    }
                    applied.put(control, new Applied(image, key));
                }
                // CLabel (z. B. "Writable", "Insert" in der Statuszeile) zeichnet nur sein
                // eigenes Hintergrundbild, nicht das von Control; und CSS loescht es bei jeder
                // neuen Farbe. Deshalb bei jedem Durchlauf erneut setzen.
                if (control instanceof CLabel label) {
                    label.setBackground(applied.get(control).image());
                }
            }
            if (control instanceof Composite composite) {
                for (Control child : composite.getChildren()) {
                    paintTree(shell, child, field, fallback, wanted);
                }
            }
        }


        private static boolean isInput(Control c) {
            return c instanceof Text || c instanceof Combo || c instanceof CCombo || c instanceof Spinner
                    || c instanceof DateTime || c instanceof StyledText;
        }

        private org.eclipse.swt.graphics.Color baseColor(RGB rgb) {
            return new org.eclipse.swt.graphics.Color(rgb);
        }

        /** Abstand vom oberen Fensterrand bis zum Inhalt (Titelleiste); nur auf macOS relevant. */
        private int titleBarOffset(Shell shell) {
            if (!"cocoa".equals(SWT.getPlatform())) {
                return 0;
            }
            return Math.max(0, display.map(shell, null, 0, 0).y - shell.getLocation().y);
        }

        /**
         * Bild fuer ein Steuerelement an (sx, sy) im Fenster. Ab Zeile treeTop + shift
         * (falls treeTop >= 0) gilt der Verlauf um shift weiter oben: dort liest der
         * durchsichtige Baum das Bild.
         */
        private Image gradientImage(int sx, int sy, int width, int height, int treeTop, int shift,
                RGB base, Field field) {
            RGB t = field.tint();
            return new Image(display, (int zoom) -> {
                double scale = zoom / 100.0;
                int w = Math.max(1, (int) Math.round(width * scale));
                int h = Math.max(1, (int) Math.round((height + shift) * scale));
                ImageData data = new ImageData(w, h, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
                double[] fx = new double[w];
                for (int x = 0; x < w; x++) {
                    fx[x] = field.fx(sx + x / scale);
                }
                int[] row = new int[w];
                for (int y = 0; y < h; y++) {
                    double py = y / scale;
                    if (treeTop >= 0 && py >= treeTop + shift) {
                        py -= shift;
                    }
                    double fy = field.fy(sy + py);
                    for (int x = 0; x < w; x++) {
                        double k = fx[x] * fy;
                        // Kleines Rauschen gegen sichtbare Stufen im dunklen Verlauf.
                        double n = (((x * 7 + y * 13) & 15) / 16.0) - 0.5;
                        int r = clamp(base.red + (t.red - base.red) * k + n);
                        int g = clamp(base.green + (t.green - base.green) * k + n);
                        int b = clamp(base.blue + (t.blue - base.blue) * k + n);
                        row[x] = (r << 16) | (g << 8) | b;
                    }
                    data.setPixels(0, y, w, row, 0);
                }
                return data;
            });
        }

        private static final String GUARD_KEY = "de.devprojekte.eclipsestyle.clearGuard";

        private void makeClear(Control control) {
            if (control.getBackgroundImage() != null) {
                control.setBackgroundImage(null);
            }
            if (OwnBackground.hasOwnBackground(control) | clearItems(control)) {
                control.setBackground(null);
                control.redraw();
            }
            if (control instanceof Tree || control instanceof Table) {
                OwnBackground.nativeClear(control, true);
            }
            if (control.getData(GUARD_KEY) == null) {
                control.setData(GUARD_KEY, Boolean.TRUE);
                control.addListener(SWT.Paint, e -> {
                    if (tinted.contains(control) && (OwnBackground.hasOwnBackground(control) || hasItemBackground(control))) {
                        display.asyncExec(() -> {
                            if (!control.isDisposed() && tinted.contains(control)) {
                                makeClear(control);
                            }
                        });
                    }
                });
            }
        }

        /** Die CSS-Engine faerbt auch einzelne ToolItems; auf macOS ergibt das dunkle Kaestchen. */
        private static boolean clearItems(Control control) {
            boolean changed = false;
            if (control instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    if (OwnBackground.hasOwnBackground(item)) {
                        item.setBackground(null);
                        changed = true;
                    }
                }
            }
            return changed;
        }

        private static boolean hasItemBackground(Control control) {
            if (control instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    if (OwnBackground.hasOwnBackground(item)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static int clamp(double v) {
            return Math.max(0, Math.min(255, (int) Math.round(v)));
        }

        /**
         * Die Tab-Zeile zeichnet Eclipse selbst und setzt ihre Farben bei jedem
         * Fokuswechsel neu aus CSS. Deshalb kommt die Akzentfarbe hier als CSS-Regel
         * fuer genau diesen Stapel in die CSS-Engine (ID schlaegt jede Klassenregel).
         */
        private void styleStackHeader(CTabFolder stack) {
            String id = cssId(stack);
            if (id == null || !id.matches("[A-Za-z0-9_-]+") || styledStackIds.contains(id)) {
                return;
            }
            Object engine = display.getData(CSS_ENGINE_KEY);
            if (engine == null) {
                return;
            }
            String t = hex(tint);
            String b = hex(SIDEBAR_BASE);
            String sel = "#" + id + ", #" + id + ".active, #" + id + ".active.noFocus";
            String css = sel + " {\n"
                    + "  swt-unselected-tabs-color: " + t + ";\n"
                    + "  swt-selected-tab-fill: " + t + ";\n"
                    + "  swt-tab-outline: " + b + ";\n"
                    + "  swt-outer-keyline-color: " + b + ";\n"
                    + "  swt-inner-keyline-color: " + b + ";\n"
                    + "  swt-unselected-hot-tab-color-background: " + hex(tintHot) + ";\n"
                    + "}\n";
            try {
                Method parse = engine.getClass().getMethod("parseStyleSheet", java.io.Reader.class);
                parse.invoke(engine, new StringReader(css));
                Method apply = engine.getClass().getMethod("applyStyles", Object.class, boolean.class);
                apply.invoke(engine, stack, Boolean.FALSE);
                styledStackIds.add(id);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Platform.getLog(AccentGlow.class).warn("Akzentfarbe fuer Tab-Zeile nicht gesetzt: " + e);
                styledStackIds.add(id); // nicht bei jedem Refresh erneut versuchen
            }
        }

        /** Laesst die CSS-Engine dem Element seine normalen Farben zurueckgeben. */
        private void restyle(Control control) {
            Object engine = display.getData(CSS_ENGINE_KEY);
            if (engine == null) {
                return;
            }
            try {
                engine.getClass().getMethod("applyStyles", Object.class, boolean.class)
                        .invoke(engine, control, Boolean.FALSE);
            } catch (ReflectiveOperationException | RuntimeException e) {
                // dann bleibt die Systemfarbe bis zum naechsten Neuzeichnen durch CSS
            }
        }

        private static String hex(RGB c) {
            return String.format("#%02X%02X%02X", c.red, c.green, c.blue);
        }

        private Rectangle toShell(Shell shell, Control control) {
            Point p = display.map(control, shell, 0, 0);
            Point s = control.getSize();
            return new Rectangle(p.x, p.y, s.x, s.y);
        }

        private static String cssId(Control c) {
            Object id = c.getData(CSS_ID_KEY);
            return id instanceof String s ? s : null;
        }

        private static String cssClass(Control c) {
            Object cls = c.getData(CSS_CLASS_KEY);
            return cls instanceof String s ? s : "";
        }
    }

    /** Kleine Reflection-Helfer fuer Dinge, die SWT nicht oeffentlich anbietet. */
    static final class OwnBackground {
        /** true, wenn dem Element eine eigene Hintergrundfarbe gesetzt wurde (z. B. per CSS). */
        static boolean hasOwnBackground(Object control) {
            try {
                Object value = field(control, "background");
                return value != null && !(value instanceof Integer i && i == -1);
            } catch (IllegalAccessException | RuntimeException e) {
                return false;
            }
        }

        /**
         * Baum/Tabelle auf macOS durchsichtig machen (true) oder wieder selbst zeichnen
         * lassen (false). Ueber Reflection, damit das Plugin auf allen Systemen laedt.
         */
        static void nativeClear(Control control, boolean clear) {
            if (!"cocoa".equals(SWT.getPlatform()) || !(control instanceof Tree || control instanceof Table)) {
                return;
            }
            try {
                Object view = field(control, "view");
                Object scrollView = field(control, "scrollView");
                if (scrollView != null) {
                    scrollView.getClass().getMethod("setDrawsBackground", boolean.class).invoke(scrollView, !clear);
                }
                if (clear && view != null) {
                    Class<?> nsColor = Class.forName("org.eclipse.swt.internal.cocoa.NSColor", true,
                            Control.class.getClassLoader());
                    Object transparent = nsColor.getMethod("clearColor").invoke(null);
                    view.getClass().getMethod("setBackgroundColor", nsColor).invoke(view, transparent);
                }
                control.redraw();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                // dann bleibt der Baum einfarbig
            }
        }

        static Object field(Object target, String name) throws IllegalAccessException {
            for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(target);
                } catch (NoSuchFieldException e) {
                    // weiter in der Oberklasse suchen
                }
            }
            return null;
        }
    }
}
