/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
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
 * Accent color like the project color in IntelliJ.
 *
 * A random color is picked at startup. It sits at full strength on the top
 * bar above the left sidebar, fades out to the right into the normal bar
 * color and runs through the gaps between the panels. The panels themselves,
 * the left sidebar included, keep the plain sidebar tone.
 *
 * Technique: every control in these areas gets, as its background image,
 * exactly its own slice of ONE gradient computed in window coordinates. This
 * avoids edges between bar and gaps. ToolBars and ToolItems are made
 * transparent so the gradient behind them shows through.
 *
 * The macOS quirks (when a background image gets drawn) were tested and are
 * commented where they apply.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.glow=false.
 */
public final class AccentGlow implements IStartup {

    @Override
    public void earlyStartup() {
        Display display = PlatformUI.getWorkbench().getDisplay();
        display.asyncExec(() -> {
            if (!Theme.supported()) {
                return;
            }
            // First: re-applies the CSS, which must happen before the gradient.
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.font"))) {
                NotoSans.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.controls"))) {
                MaterialControls.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.icons"))) {
                FolderIcons.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.toolicons"))) {
                ModernIcons.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.rounded"))) {
                RoundedPanels.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.selection"))) {
                RoundedSelection.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.hover"))) {
                ToolbarHover.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.tabs"))) {
                ModernTabs.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.caretline"))) {
                RoundedCaretLine.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.dialogs"))) {
                DialogStyle.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.sql"))) {
                SqlTools.install(display);
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.javacolors"))) {
                try {
                    JavaColors.install(display);
                } catch (LinkageError e) {
                    // an Eclipse without text editors
                }
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.frames"))) {
                RoundedFrames.install(display);
            }
            if (System.getProperty("de.devprojekte.eclipsestyle.demo") != null) {
                IconDump.demo(display, System.getProperty("de.devprojekte.eclipsestyle.demo"));
            }
            if (System.getProperty("de.devprojekte.eclipsestyle.dumpicons") != null) {
                IconDump.schedule(display, System.getProperty("de.devprojekte.eclipsestyle.dumpicons"));
            }
            if (!"false".equalsIgnoreCase(System.getProperty("de.devprojekte.eclipsestyle.glow"))) {
                new Painter(display).install();
            }
        });
    }

    /** Runs entirely on the UI thread. */
    static final class Painter {
        private static final String CSS_ID_KEY = "org.eclipse.e4.ui.css.id";
        private static final String CSS_CLASS_KEY = "org.eclipse.e4.ui.css.CssClassName";
        private static final String CSS_ENGINE_KEY = "org.eclipse.e4.ui.css.core.engine";
        private static final String MAIN_TOOLBAR_ID = "org-eclipse-ui-main-toolbar";
        /** Layout of the containers whose surface is visible between the areas. */
        private static final String SASH_LAYOUT = "org.eclipse.e4.ui.workbench.renderers.swt.SashLayout";
        /** Bottom bar (status line) and right trim bar: this is where the second color goes. */
        private static final String STATUS_TRIM_ID = "org-eclipse-ui-trim-status";
        private static final String RIGHT_TRIM_ID = "org-eclipse-ui-trim-vertical2";
        /** Left side bar with minimized views: gets the same gradient as the gaps, so no hard edge. */
        private static final String LEFT_TRIM_ID = "org-eclipse-ui-trim-vertical1";
        private static final String EDITOR_AREA_ID = "org-eclipse-ui-editorss";

        /** Base color from css/darker-ui.css (dark) or the generated light CSS: top bar. */
        private static final RGB BAR_BASE = Theme.bar();

        private final Display display;
        private final RGB tint;
        /** Second color for the bottom-right corner, matching the first. */
        private final RGB tint2;
        /** Self-painted areas and their gradient image (see paintArea). */
        private final Map<Control, Area> areas = new IdentityHashMap<>();
        /** Controls with a transparent background (see glassChildren). */
        private final Set<Control> glassed = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        private Image glass;
        private final Set<Control> tinted = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        private final Runnable refresh = this::refresh;
        private boolean refreshing;

        /** Gradient per window, for the rounded corners (RoundedPanels). */
        private record Colors(List<Field> both, String key) {
        }

        private final Map<Shell, Colors> colors = new java.util.WeakHashMap<>();

        /** Gradient image of an area, starting at row fromY; key avoids recomputing. */
        private record Area(Image image, String key, int fromY) {
        }

        /**
         * The gradient in window coordinates: strength 1 = full accent color.
         * dir = 1: full at top left, fades out to the right and downward.
         * dir = -1: mirrored, full at bottom right, fades out to the left and upward.
         */
        private record Field(int fullX, int fadeWidth, int fullY, int fadeHeight, int dir, RGB tint) {
            double fx(double x) {
                return ease(dir * (x - fullX) / fadeWidth);
            }

            double fy(double y) {
                return ease(dir * (y - fullY) / fadeHeight);
            }

            /** 1 before the start, then smoothly (cosine) down to 0. */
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
            // Random hue, fixed saturation and brightness, so every color looks
            // calm and text stays readable: deep tones on the dark theme, pastel
            // tones on the light theme.
            float hue = new Random().nextFloat() * 360f;
            boolean dark = Theme.dark();
            this.tint = dark ? new RGB(hue, 0.50f, 0.36f) : new RGB(hue, 0.30f, 0.93f);
            // Second color as in the Slack themes: not the same one but a
            // neighboring hue (45 degrees further on the color wheel), a bit stronger.
            // That way both match: purple -> pink, blue -> violet, green -> turquoise.
            this.tint2 = dark ? new RGB((hue + 45f) % 360f, 0.55f, 0.38f)
                    : new RGB((hue + 45f) % 360f, 0.34f, 0.92f);
        }

        void install() {
            if (!Theme.supported()) {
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
            // CSS recolors on focus changes; refresh the gradient afterwards.
            display.addFilter(SWT.FocusIn, schedule);
            RoundedPanels.backdrop = new RoundedPanels.Backdrop() {
                @Override
                public RGB gap(Shell shell, double x, double y) {
                    Colors c = colors.get(shell);
                    return c == null ? BAR_BASE : colorAt(BAR_BASE, c.both(), x, y);
                }

                @Override
                public RGB card(CTabFolder folder, double x, double y) {
                    return null; // all cards keep their own plain color
                }

                @Override
                public void paint(CTabFolder folder, GC gc) {
                    drawArea(folder, gc);
                }
            };
            refresh();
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
                        it.remove(); // before restyle: otherwise the paint guard kicks in
                        OwnBackground.nativeClear(control, false);
                        restyle(control);
                    }
                }
                // Reset controls that are no longer inside the area.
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
            List<Control> sideBars = new ArrayList<>();
            List<CTabFolder> viewStacks = new ArrayList<>();
            List<Composite> gaps = new ArrayList<>();
            Control[] editorArea = new Control[1];
            areaStacks.clear();
            collect(shell, topBars, bottomBars, sideBars, viewStacks, gaps, editorArea);

            int editorLeft = editorArea[0] != null && editorArea[0].isVisible()
                    ? toShell(shell, editorArea[0]).x
                    : area.width * 2 / 5;

            // Left sidebar: the view stacks at the far left, left of the editor.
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
            // Bottom-right corner: full at the right edge and on the status line, fading out
            // smoothly to the left over just over a third of the width and upward over
            // just over a third of the height.
            Field corner = new Field(area.width - Math.max(60, area.width / 12), Math.max(240, area.width * 32 / 100),
                    area.height - Math.max(60, area.height / 8), Math.max(220, area.height * 38 / 100), -1, tint2);
            List<Field> top = List.of(field);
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
            // Areas between the rounded panels (RoundedPanels): both colors, so the
            // gradient runs from the bar into the gaps without a dark seam.
            for (Composite gap : gaps) {
                paintArea(shell, gap, both, BAR_BASE, 0, wanted);
                if (gap instanceof CTabFolder) {
                    // The editor area's own minimize/maximize buttons: no box on the gradient.
                    for (Control child : gap.getChildren()) {
                        if (child instanceof ToolBar && child.isVisible()) {
                            makeClear(child);
                            wanted.add(child);
                            tinted.add(child);
                        }
                    }
                }
            }
            // Left side bar (minimized views): continues the gradient of the top bar and
            // the gaps, otherwise it shows as a plain strip with a hard corner.
            for (Control bar : sideBars) {
                paintArea(shell, bar, both, BAR_BASE, 0, wanted);
                glassChildren(shell, bar, both, wanted);
            }
            // The left sidebar is a card like all others: plain sidebar tone, no gradient.
            // The toolbars in the cards (minimize/maximize, view toolbar) would otherwise
            // show darker boxes on the card: make them transparent.
            List<CTabFolder> cards = new ArrayList<>(viewStacks);
            cards.addAll(areaStacks); // editors and views placed in the editor area
            for (CTabFolder stack : cards) {
                clearToolBars(stack, wanted, 0);
                RGB body = RoundedPanels.bodyColor(stack);
                for (Control child : stack.getChildren()) {
                    if (cssClass(child).contains("ToolbarComposite")) {
                        cardBackground(child, body);
                    }
                }
            }
            // The cards' rounded corners show the same colors as the area behind them.
            String colorKey = both.toString();
            Colors previous = colors.get(shell);
            if (previous == null || !previous.key().equals(colorKey)) {
                colors.put(shell, new Colors(both, colorKey));
                RoundedPanels.backdropChanged(shell);
            }
        }

        /** Stacks inside the editor area (editors, views dragged there), found by collect. */
        private final List<CTabFolder> areaStacks = new ArrayList<>();

        /** Finds the top bar, view stacks and editor area. */
        private void collect(Composite parent, List<Control> topBars, List<Control> bottomBars,
                List<Control> sideBars, List<CTabFolder> viewStacks, List<Composite> gaps, Control[] editorArea) {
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
                if (LEFT_TRIM_ID.equals(id)) {
                    sideBars.add(child);
                    continue;
                }
                if (EDITOR_AREA_ID.equals(id)) {
                    editorArea[0] = child;
                    // The editor area is a container of its own (CSS: card color). With several
                    // stacks in it (split editors, a view dragged next to the editor) it shows
                    // between them and around them: paint it like the gaps, so the cards' corners
                    // match what is behind them. Not while it floats as a popup: there it is
                    // transparent (RoundedPanels).
                    if (child instanceof Composite composite && !inPopup(composite)) {
                        gaps.add(composite);
                        collect(composite, topBars, bottomBars, sideBars, viewStacks, gaps, editorArea);
                    } else {
                        forgetArea(child);
                    }
                    continue;
                }
                if (child instanceof CTabFolder folder && cssClass(child).contains("MPartStack")) {
                    (cssClass(child).contains("EditorStack") ? areaStacks : viewStacks).add(folder);
                    continue;
                }
                if (child instanceof Composite composite && !(child instanceof CTabFolder)) {
                    if (composite.getLayout() != null
                            && SASH_LAYOUT.equals(composite.getLayout().getClass().getName())) {
                        gaps.add(composite);
                    }
                    collect(composite, topBars, bottomBars, sideBars, viewStacks, gaps, editorArea);
                }
            }
        }

        private static final String AREA_PAINT_KEY = "de.devprojekte.eclipsestyle.areaPaint";

        /** true inside a minimized stack shown as a popup (container with TrimPaneLayout). */
        private static boolean inPopup(Control control) {
            for (Composite c = control.getParent(); c != null && !(c instanceof Shell); c = c.getParent()) {
                if (c.getLayout() != null && c.getLayout().getClass().getName().endsWith("TrimPaneLayout")) {
                    return true;
                }
            }
            return false;
        }

        /** Stops painting the gradient in a control (e.g. the editor area while it is a popup). */
        private void forgetArea(Control control) {
            Area previous = areas.remove(control);
            if (previous != null) {
                previous.image().dispose();
                control.redraw();
            }
        }

        /**
         * Paints the gradient directly in the paint event of an area (bar, gap,
         * sidebar), starting at row fromY. Everything inside becomes transparent
         * (glassChildren).
         *
         * Why not just a background image: macOS aligns a background image to the
         * nearest surface with its own Core Animation layer, and macOS decides which
         * one that is (measured: sometimes the window, sometimes the tab stack). The
         * gradient then appeared shifted or flipped depending on the window. Painted
         * by hand, it is always exactly in place.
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
                // Rounded cards call paintArea themselves before their corners (see install).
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
         * Everything inside a self-painted area becomes transparent so the gradient
         * behind it shows through: containers and labels get an empty (transparent)
         * background image instead of their CSS color; trees, tables and toolbars
         * draw no background at all.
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
                    // macOS (tested): containers only draw their background image if they have their own color.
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

        private static final String CARD_BG_KEY = "de.devprojekte.eclipsestyle.cardBackground";

        /**
         * The view toolbar sits in a container that the dark theme colors #1A1A1A, a dark box
         * on the card. It gets the card color; CSS sets it back on focus changes, so a paint
         * guard sets it again.
         */
        private void cardBackground(Control control, RGB rgb) {
            control.setData(CARD_BG_KEY, rgb);
            if (!rgb.equals(control.getBackground().getRGB())) {
                control.setBackground(new org.eclipse.swt.graphics.Color(rgb));
            }
            if (control.getData(GUARD_KEY + ".card") == null) {
                control.setData(GUARD_KEY + ".card", Boolean.TRUE);
                control.addListener(SWT.Paint, e -> {
                    Object want = control.getData(CARD_BG_KEY);
                    if (want instanceof RGB w && !w.equals(control.getBackground().getRGB())) {
                        display.asyncExec(() -> {
                            if (!control.isDisposed() && control.getData(CARD_BG_KEY) instanceof RGB again) {
                                control.setBackground(new org.eclipse.swt.graphics.Color(again));
                            }
                        });
                    }
                });
            }
        }

        /** Makes the toolbars of a view stack transparent (tab row and view toolbar, not the view content). */
        private void clearToolBars(Composite parent, Set<Control> wanted, int level) {
            for (Control child : parent.getChildren()) {
                if (child.isDisposed() || !child.isVisible()) {
                    continue;
                }
                if (child instanceof ToolBar) {
                    makeClear(child);
                    wanted.add(child);
                    tinted.add(child);
                } else if (child instanceof Composite composite && !(child instanceof Tree)
                        && !(child instanceof Table) && level < 3) {
                    clearToolBars(composite, wanted, level + 1);
                }
            }
        }

        /**
         * CLabel (e.g. "Writable", "1 : 1 : 0" in the status line) always fills the
         * background color before its background image; transparency does not work
         * there. So it gets its slice of the gradient, which it draws with GC (exact).
         * CSS clears this image on every new text: then set it again right away.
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

        /** A transparent image: drawn as a background, it draws nothing. */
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

        /** Gradient image for the area starting at (sx, sy) in the window, size in points. */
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
                        // Base color, then each accent color on top with its strength.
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
                        // Slight noise against visible banding in the dark gradient.
                        double n = (((x * 7 + y * 13) & 15) / 16.0) - 0.5;
                        row[x] = (clamp(r + n) << 16) | (clamp(g + n) << 8) | clamp(b + n);
                    }
                    data.setPixels(0, y, w, row, 0);
                }
                return data;
            });
        }

        /** Gradient color at a window point (without noise), for the rounded corners. */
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

        /** The CSS engine also colors individual ToolItems; on macOS that produces dark boxes. */
        private static boolean clearItems(Control control) {
            boolean changed = false;
            if (control instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    if (OwnBackground.hasOwnBackground(item) && item.getData(ToolbarHover.CHECKED_KEY) == null) {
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
                    if (OwnBackground.hasOwnBackground(item) && item.getData(ToolbarHover.CHECKED_KEY) == null) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static int clamp(double v) {
            return Math.max(0, Math.min(255, (int) Math.round(v)));
        }

        /** Lets the CSS engine give the control back its normal colors. */
        private void restyle(Control control) {
            Object engine = display.getData(CSS_ENGINE_KEY);
            if (engine == null) {
                return;
            }
            try {
                engine.getClass().getMethod("applyStyles", Object.class, boolean.class)
                        .invoke(engine, control, Boolean.FALSE);
            } catch (ReflectiveOperationException | RuntimeException e) {
                // then the system color stays until CSS repaints next time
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

    /** Small reflection helpers for things SWT does not expose publicly. */
    static final class OwnBackground {
        /** true if the control has its own background color set (e.g. via CSS). */
        static boolean hasOwnBackground(Object control) {
            try {
                Object value = field(control, "background");
                return value != null && !(value instanceof Integer i && i == -1);
            } catch (IllegalAccessException | RuntimeException e) {
                return false;
            }
        }

        /**
         * Makes a tree/table transparent on macOS (true) or lets it draw its own
         * background again (false). Uses reflection so the plugin loads on all platforms.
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
                // then the tree stays a solid color
            }
        }

        static Object field(Object target, String name) throws IllegalAccessException {
            for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
                try {
                    java.lang.reflect.Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(target);
                } catch (NoSuchFieldException e) {
                    // keep searching in the superclass
                }
            }
            return null;
        }
    }
}
