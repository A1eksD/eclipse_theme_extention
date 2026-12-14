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
import org.eclipse.swt.graphics.GC;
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
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.rounded"))) {
                RoundedPanels.install(display);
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
        /** Layout der Behaelter, deren Flaeche zwischen den Bereichen sichtbar ist. */
        private static final String SASH_LAYOUT = "org.eclipse.e4.ui.workbench.renderers.swt.SashLayout";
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
        /** Etwas hellere Akzentfarbe fuer die Seitenleiste, damit sie sich als Karte abhebt. */
        private final RGB cardTint;
        /** Zweite Farbe fuer die Ecke unten rechts, passend zur ersten. */
        private final RGB tint2;
        private final Set<String> styledStackIds = new HashSet<>();
        /** Selbst gezeichnete Flaechen und ihr Verlaufsbild (siehe paintArea). */
        private final Map<Control, Area> areas = new IdentityHashMap<>();
        /** Steuerelemente mit durchsichtigem Hintergrund (siehe glassChildren). */
        private final Set<Control> glassed = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        private Image glass;
        private final Set<Control> tinted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        private final Runnable refresh = this::refresh;
        private boolean refreshing;

        /** Verlauf je Fenster, fuer die runden Ecken (RoundedPanels). */
        private record Colors(List<Field> top, List<Field> both, List<CTabFolder> sidebar, String key) {
        }

        private final Map<Shell, Colors> colors = new java.util.WeakHashMap<>();

        /** Verlaufsbild einer Flaeche, ab Zeile fromY; key verhindert doppeltes Rechnen. */
        private record Area(Image image, String key, int fromY) {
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
            this.cardTint = new RGB(hue, 0.46f, 0.41f);
            this.tintHot = new RGB(hue, 0.42f, 0.48f);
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
            RoundedPanels.backdrop = new RoundedPanels.Backdrop() {
                @Override
                public RGB gap(Shell shell, double x, double y) {
                    Colors c = colors.get(shell);
                    return c == null ? BAR_BASE : colorAt(BAR_BASE, c.both(), x, y);
                }

                @Override
                public RGB card(CTabFolder folder, double x, double y) {
                    Colors c = colors.get(folder.getShell());
                    return c == null || !c.sidebar().contains(folder) ? null : colorAt(SIDEBAR_BASE, c.top(), x, y);
                }

                @Override
                public void paint(CTabFolder folder, GC gc) {
                    drawArea(folder, gc);
                }
            };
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
                for (var it = glassed.iterator(); it.hasNext();) {
                    Control control = it.next();
                    if (control.isDisposed()) {
                        it.remove();
                    } else if (!wanted.contains(control)) {
                        it.remove();
                        if (control.getBackgroundImage() == glass) {
                            control.setBackgroundImage(null);
                        }
                        if (control instanceof CLabel label) {
                            label.setBackground((Image) null);
                        }
                        restyle(control);
                    }
                }
                for (var it = areas.entrySet().iterator(); it.hasNext();) {
                    var entry = it.next();
                    Control control = entry.getKey();
                    if (control.isDisposed() || !wanted.contains(control)) {
                        entry.getValue().image().dispose();
                        it.remove();
                        if (!control.isDisposed()) {
                            control.redraw();
                        }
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
            List<Composite> gaps = new ArrayList<>();
            Control[] editorArea = new Control[1];
            collect(shell, topBars, bottomBars, viewStacks, gaps, editorArea);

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
            List<Field> top = List.of(field);
            // Seitenleiste: derselbe Verlauf, nur etwas heller, damit ihre runden Ecken
            // auch oben vor der Leiste zu sehen sind.
            List<Field> card = List.of(new Field(field.fullX(), field.fadeWidth(), field.fullY(), field.fadeHeight(), 1,
                    cardTint));
            List<Field> bottom = List.of(corner);
            List<Field> both = List.of(field, corner);

            for (Control bar : bottomBars) {
                paintArea(shell, bar, bottom, BAR_BASE, 0, wanted);
                glassChildren(shell, bar, bottom, wanted);
            }
            for (Control bar : topBars) {
                paintArea(shell, bar, top, BAR_BASE, 0, wanted);
                glassChildren(shell, bar, top, wanted);
            }
            // Flaechen zwischen den abgerundeten Bereichen (RoundedPanels): beide Farben,
            // damit der Verlauf von der Leiste ohne dunkle Fuge in die Seitenleiste laeuft.
            for (Composite gap : gaps) {
                paintArea(shell, gap, both, BAR_BASE, 0, wanted);
            }
            for (CTabFolder stack : left) {
                styleStackHeader(stack);
                // Die Tab-Zeile zeichnet Eclipse (Farbe per CSS), darunter das Plugin.
                paintArea(shell, stack, card, SIDEBAR_BASE, stack.getTabHeight(), wanted);
                glassChildren(shell, stack, card, wanted);
            }
            // Die runden Ecken der Karten zeigen dieselben Farben wie die Flaeche dahinter.
            String colorKey = both + "|" + left;
            Colors previous = colors.get(shell);
            if (previous == null || !previous.key().equals(colorKey)) {
                colors.put(shell, new Colors(card, both, List.copyOf(left), colorKey));
                RoundedPanels.backdropChanged(shell);
            }
        }

        /** Sucht obere Leiste, View-Stapel und Editorbereich. */
        private void collect(Composite parent, List<Control> topBars, List<Control> bottomBars,
                List<CTabFolder> viewStacks, List<Composite> gaps, Control[] editorArea) {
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
                    if (composite.getLayout() != null
                            && SASH_LAYOUT.equals(composite.getLayout().getClass().getName())) {
                        gaps.add(composite);
                    }
                    collect(composite, topBars, bottomBars, viewStacks, gaps, editorArea);
                }
            }
        }

        private static final String AREA_PAINT_KEY = "de.devprojekte.eclipsestyle.areaPaint";

        /**
         * Malt den Verlauf direkt in das Paint-Ereignis einer Flaeche (Leiste, Abstand,
         * Seitenleiste), ab Zeile fromY. Alles darin wird durchsichtig (glassChildren).
         *
         * Warum nicht einfach ein Hintergrundbild: macOS richtet ein Hintergrundbild
         * an der naechsten Flaeche mit eigener Core-Animation-Ebene aus, und welche das
         * ist, entscheidet macOS selbst (gemessen: mal das Fenster, mal der Tab-Stapel).
         * Dann erschien der Verlauf je nach Fenster verschoben oder umgekehrt. Selbst
         * gezeichnet liegt er immer genau richtig.
         */
        private void paintArea(Shell shell, Control control, List<Field> fields, RGB base, int fromY,
                Set<Control> wanted) {
            Point size = control.getSize();
            if (control.isDisposed() || !control.isVisible() || size.x <= 0 || size.y - fromY <= 0) {
                return;
            }
            wanted.add(control);
            if (control.getBackgroundImage() != null) {
                control.setBackgroundImage(null);
            }
            Rectangle r = toShell(shell, control);
            String key = r + "|" + fromY + "|" + base + "|" + fields;
            Area previous = areas.get(control);
            if (previous != null && previous.key().equals(key)) {
                return;
            }
            Image image = gradientImage(r.x, r.y + fromY, size.x, size.y - fromY, base, fields);
            areas.put(control, new Area(image, key, fromY));
            if (previous != null) {
                previous.image().dispose();
            }
            boolean card = control instanceof CTabFolder && RoundedPanels.isCard(control);
            if (!card && control.getData(AREA_PAINT_KEY) == null) {
                // Runde Karten rufen paintArea selbst vor ihren Ecken auf (siehe install).
                control.setData(AREA_PAINT_KEY, Boolean.TRUE);
                control.addListener(SWT.Paint, e -> drawArea(control, e.gc));
            }
            control.redraw();
        }

        private void drawArea(Control control, GC gc) {
            Area current = areas.get(control);
            if (current != null && !current.image().isDisposed()) {
                gc.drawImage(current.image(), 0, current.fromY());
            }
        }

        /**
         * Alles in einer selbst gezeichneten Flaeche wird durchsichtig, damit der
         * Verlauf dahinter durchscheint: Behaelter und Beschriftungen bekommen ein
         * leeres (durchsichtiges) Hintergrundbild statt ihrer CSS-Farbe, Baeume,
         * Tabellen und Toolbars zeichnen gar keinen Hintergrund.
         */
        private void glassChildren(Shell shell, Control parent, List<Field> fields, Set<Control> wanted) {
            if (!(parent instanceof Composite composite)) {
                return;
            }
            for (Control child : composite.getChildren()) {
                if (child.isDisposed() || !child.isVisible() || isInput(child)
                        || child.getData(RoundedPanels.MASK_KEY) != null) {
                    continue;
                }
                if (child instanceof ToolBar || child instanceof Tree || child instanceof Table) {
                    makeClear(child);
                    wanted.add(child);
                    tinted.add(child);
                    continue;
                }
                wanted.add(child);
                glassed.add(child);
                if (child.getBackgroundImage() != glass()) {
                    // macOS (ausprobiert): Behaelter zeichnen ihr Hintergrundbild nur mit eigener Farbe.
                    if (!OwnBackground.hasOwnBackground(child)) {
                        child.setBackground(new org.eclipse.swt.graphics.Color(BAR_BASE));
                    }
                    child.setBackgroundImage(glass());
                    child.redraw();
                }
                if (child instanceof CLabel label) {
                    labelGradient(shell, label, fields, wanted);
                }
                glassChildren(shell, child, fields, wanted);
            }
        }

        /**
         * CLabel (z. B. "Writable", "1 : 1 : 0" in der Statuszeile) fuellt vor seinem
         * Hintergrundbild immer die Hintergrundfarbe; durchsichtig geht dort nicht. Er
         * bekommt deshalb seinen Ausschnitt des Verlaufs, den er mit GC zeichnet (exakt).
         * CSS loescht dieses Bild bei jedem neuen Text: dann sofort wieder setzen.
         */
        private void labelGradient(Shell shell, CLabel label, List<Field> fields, Set<Control> wanted) {
            Point size = label.getSize();
            if (size.x <= 0 || size.y <= 0) {
                return;
            }
            Rectangle r = toShell(shell, label);
            String key = r + "|" + fields;
            Area previous = areas.get(label);
            if (previous == null || !previous.key().equals(key)) {
                areas.put(label, new Area(gradientImage(r.x, r.y, size.x, size.y, BAR_BASE, fields), key, 0));
                if (previous != null) {
                    previous.image().dispose();
                }
            }
            label.setBackground(areas.get(label).image());
            if (label.getData(GUARD_KEY) == null) {
                label.setData(GUARD_KEY, Boolean.TRUE);
                label.addListener(SWT.Paint, e -> {
                    Area current = areas.get(label);
                    if (current != null && glassed.contains(label) && labelImage(label) != current.image()) {
                        display.asyncExec(() -> {
                            Area now = areas.get(label);
                            if (!label.isDisposed() && now != null && glassed.contains(label)) {
                                label.setBackground(now.image());
                            }
                        });
                    }
                });
            }
        }

        private static Object labelImage(CLabel label) {
            try {
                return OwnBackground.field(label, "backgroundImage");
            } catch (IllegalAccessException | RuntimeException e) {
                return null;
            }
        }

        /** Ein durchsichtiges Bild: als Hintergrund gezeichnet, zeichnet es nichts. */
        private Image glass() {
            if (glass == null || glass.isDisposed()) {
                glass = new Image(display, (int zoom) -> {
                    ImageData data = new ImageData(4, 4, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
                    data.alphaData = new byte[16];
                    return data;
                });
            }
            return glass;
        }

        private static boolean isInput(Control c) {
            return c instanceof Text || c instanceof Combo || c instanceof CCombo || c instanceof Spinner
                    || c instanceof DateTime || c instanceof StyledText;
        }

        /** Bild des Verlaufs fuer die Flaeche ab (sx, sy) im Fenster, Groesse in Punkten. */
        private Image gradientImage(int sx, int sy, int width, int height, RGB base, List<Field> fields) {
            return new Image(display, (int zoom) -> {
                double scale = zoom / 100.0;
                int w = Math.max(1, (int) Math.round(width * scale));
                int h = Math.max(1, (int) Math.round(height * scale));
                ImageData data = new ImageData(w, h, 24, new PaletteData(0xFF0000, 0xFF00, 0xFF));
                int count = fields.size();
                double[][] fx = new double[count][w];
                for (int i = 0; i < count; i++) {
                    for (int x = 0; x < w; x++) {
                        fx[i][x] = fields.get(i).fx(sx + x / scale);
                    }
                }
                double[] fy = new double[count];
                int[] row = new int[w];
                for (int y = 0; y < h; y++) {
                    double wy = sy + y / scale;
                    for (int i = 0; i < count; i++) {
                        fy[i] = fields.get(i).fy(wy);
                    }
                    for (int x = 0; x < w; x++) {
                        // Grundfarbe, dann jede Akzentfarbe mit ihrer Staerke darueber.
                        double r = base.red;
                        double g = base.green;
                        double b = base.blue;
                        for (int i = 0; i < count; i++) {
                            double k = fx[i][x] * fy[i];
                            if (k > 0) {
                                RGB t = fields.get(i).tint();
                                r += (t.red - r) * k;
                                g += (t.green - g) * k;
                                b += (t.blue - b) * k;
                            }
                        }
                        // Kleines Rauschen gegen sichtbare Stufen im dunklen Verlauf.
                        double n = (((x * 7 + y * 13) & 15) / 16.0) - 0.5;
                        row[x] = (clamp(r + n) << 16) | (clamp(g + n) << 8) | clamp(b + n);
                    }
                    data.setPixels(0, y, w, row, 0);
                }
                return data;
            });
        }

        /** Farbe des Verlaufs an einem Fensterpunkt (ohne Rauschen), fuer die runden Ecken. */
        private static RGB colorAt(RGB base, List<Field> fields, double x, double y) {
            double r = base.red;
            double g = base.green;
            double b = base.blue;
            for (Field f : fields) {
                double k = f.fx(x) * f.fy(y);
                if (k > 0) {
                    r += (f.tint().red - r) * k;
                    g += (f.tint().green - g) * k;
                    b += (f.tint().blue - b) * k;
                }
            }
            return new RGB(clamp(r), clamp(g), clamp(b));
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
            String t = hex(cardTint);
            String sel = "#" + id + ", #" + id + ".active, #" + id + ".active.noFocus";
            String css = sel + " {\n"
                    + "  swt-unselected-tabs-color: " + t + ";\n"
                    + "  swt-selected-tab-fill: " + t + ";\n"
                    + "  swt-tab-outline: " + t + ";\n"
                    + "  swt-outer-keyline-color: " + t + ";\n"
                    + "  swt-inner-keyline-color: " + t + ";\n"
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
