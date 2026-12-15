/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Color;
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
 * Panels as rounded "islands" like in the new IntelliJ UI.
 *
 * Each view (Package Explorer, editor, console ...) sits as its own card with
 * rounded corners on the window background, with a small gap to its
 * neighbors and to the window edge.
 *
 * Gaps: Eclipse arranges the panels with its SashLayout. Its fields sashWidth
 * (gap between panels) and margin* (outer margin) are not public and are set
 * via reflection. If a field is missing in another Eclipse version, everything
 * simply stays as it is.
 *
 * Rounded corners: The content of each card is restricted to a small inset
 * (INSET) so that it never reaches into the corners. (Otherwise Eclipse extends
 * it past the bottom edge; the Eclipse renderer ignores the CTabFolder's
 * marginWidth/marginHeight, measured.) After the card is drawn, the plugin
 * paints over the corners themselves with the color behind them, anti-aliased
 * via an alpha channel. Deliberately without Core Animation layers: with
 * layers, macOS draws the accent color's background images mirrored or offset
 * depending on the layer (tested), and that changes during interaction.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.rounded=false.
 */
final class RoundedPanels {

    /** Gap between the cards and to the window edge, in points. */
    static final int GAP = 6;
    /** Corner radius of the cards, in points. */
    static final int RADIUS = 10;
    /**
     * Inset of the content from the card edge, in points. With 3, the corner of the
     * content still lies just inside the arc at radius 10 (distance to the
     * center sqrt(7^2 + 7^2) < 10).
     */
    static final int INSET = 3;

    private static final String SASH_LAYOUT = "org.eclipse.e4.ui.workbench.renderers.swt.SashLayout";
    private static final String CSS_CLASS_KEY = "org.eclipse.e4.ui.css.CssClassName";
    private static final String PAINT_KEY = "de.devprojekte.eclipsestyle.roundedPaint";
    /** Marks the small masks over the bottom corners (see mask). */
    static final String MASK_KEY = "de.devprojekte.eclipsestyle.cornerMask";

    /** Where the colors for the corners come from; the accent color replaces this. */
    interface Backdrop {
        /** Color of the area behind the cards at a window point (in points). */
        RGB gap(Shell shell, double x, double y);

        /** Color of the card itself at a window point, or null if it is a solid color. */
        RGB card(CTabFolder folder, double x, double y);

        /** Paints the card's content (gradient) before the corners are drawn over it. */
        default void paint(CTabFolder folder, GC gc) {
        }
    }

    private static final RGB GAP_COLOR = Theme.bar();
    /** Thin outline of a minimized view shown as a popup, so it stands out from the editor below it. */
    private static final RGB POPUP_OUTLINE = Theme.dark() ? new RGB(0x3C, 0x3F, 0x44) : new RGB(0xC9, 0xCC, 0xD6);
    /** Layout Eclipse gives the container of a minimized view shown as a popup (with a resize border). */
    private static final String TRIM_PANE_LAYOUT = "TrimPaneLayout";
    private static final String POPUP_CLEAR_KEY = "de.devprojekte.eclipsestyle.popupClear";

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

    /** Counter so that the corner images are recreated when the colors change. */
    private static int backdropVersion;

    /** Prepared corner images per card. */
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
        // New or rearranged panels: collect briefly, then apply once.
        // timerExec with the same Runnable only postpones the scheduled run.
        Listener schedule = event -> {
            if (event.widget instanceof Composite && !display.isDisposed()) {
                display.timerExec(60, run);
            }
        };
        display.addFilter(SWT.Show, schedule);
        display.addFilter(SWT.Resize, schedule);
        // Eclipse repositions the content on tab switches and resizes: restrict it immediately.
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

    /** The colors behind the cards have changed: redraw the corners. */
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
            if (child instanceof CTabFolder area && isArea(area)) {
                flatten(area);
            }
            if (child instanceof CTabFolder folder && isCard(folder)) {
                round(folder);
                Composite host = popupHost(folder);
                if (host != null) {
                    // The popup's container has a resize border around the card that Eclipse
                    // fills with the window color: a square frame over the editor. With the
                    // editor area as popup, the area and its sash lie in between and add their
                    // margin in the same color. All transparent, the card below shows through
                    // and only the rounded card remains.
                    for (Composite c = folder.getParent(); c != null; c = c.getParent()) {
                        if (c.getBackgroundImage() != clear(c.getDisplay())) {
                            c.setBackgroundImage(clear(c.getDisplay()));
                            c.setData(POPUP_CLEAR_KEY, Boolean.TRUE);
                        }
                        if (c == host) {
                            break;
                        }
                    }
                } else {
                    // Back in the normal layout (popup closed, view restored): undo the above.
                    for (Composite c = folder.getParent(); c != null && !(c instanceof Shell); c = c.getParent()) {
                        if (c.getData(POPUP_CLEAR_KEY) != null) {
                            c.setData(POPUP_CLEAR_KEY, null);
                            c.setBackgroundImage(null);
                            c.redraw();
                        }
                    }
                }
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

    private static final String FLAT_KEY = "de.devprojekte.eclipsestyle.flatArea";

    /** The editor area: a tab folder of its own (CSS class MArea) around the editor stacks. */
    private static boolean isArea(CTabFolder folder) {
        Object cls = folder.getData(CSS_CLASS_KEY);
        return cls instanceof String c && c.contains("MArea");
    }

    /**
     * The editor area has an empty header (8 pt) and a border; everything in it would sit
     * 11 pt lower than the cards next to it. Its content gets the whole area, so all cards
     * start at the same height. Eclipse sets the bounds again on every layout: the
     * listeners put them back right away.
     */
    private static void flatten(CTabFolder area) {
        for (Control content : area.getChildren()) {
            if (content instanceof Composite && !(content instanceof org.eclipse.swt.widgets.ToolBar)
                    && content.getData(FLAT_KEY) == null) {
                content.setData(FLAT_KEY, Boolean.TRUE);
                Listener fix = e -> fill(area, content);
                content.addListener(SWT.Resize, fix);
                content.addListener(SWT.Move, fix);
                area.addListener(SWT.Resize, fix);
            }
            if (content.getData(FLAT_KEY) != null) {
                fill(area, content);
            }
        }
    }

    private static void fill(CTabFolder area, Control content) {
        if (area.isDisposed() || content.isDisposed() || !content.isVisible()) {
            return;
        }
        Point size = area.getSize();
        Rectangle wanted = new Rectangle(0, 0, size.x, size.y);
        if (!content.getBounds().equals(wanted)) {
            content.setBounds(wanted);
        }
    }

    /** true if the control is a rounded card that draws its own corners. */
    static boolean isCard(Control control) {
        return control instanceof CTabFolder folder && control.getData(PAINT_KEY) != null && isCard(folder);
    }

    /**
     * View and editor stacks. The editor area (MArea) itself is not a card: with
     * split editors, each editor stack thus becomes its own card, and the area in
     * between shows the window background, as everywhere else.
     */
    private static boolean isCard(CTabFolder folder) {
        Object cls = folder.getData(CSS_CLASS_KEY);
        String c = cls instanceof String s ? s : "";
        return c.contains("MPartStack");
    }

    /**
     * A minimized view shown over the editor after a click on its icon in the side bar.
     * Eclipse moves the stack into a container with TrimPaneLayout for that time.
     */
    static boolean isPopup(CTabFolder folder) {
        return popupHost(folder) != null;
    }

    /**
     * The container with TrimPaneLayout that holds a popup, or null. A view stack sits
     * directly in it; a minimized editor area adds the area and its sash in between.
     */
    private static Composite popupHost(CTabFolder folder) {
        for (Composite c = folder.getParent(); c != null && !(c instanceof Shell); c = c.getParent()) {
            Layout layout = c.getLayout();
            if (layout != null && layout.getClass().getName().endsWith(TRIM_PANE_LAYOUT)) {
                return c;
            }
        }
        return null;
    }

    /** Gaps in the SashLayout; outer margin only on the outermost one, otherwise it would double. */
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
            // different Eclipse version: gaps stay as they are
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

    /** Restrict the content and paint over the corners after the card is drawn. */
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
            // At the bottom the content (tree, editor, web page ...) reaches into the corners.
            // It is a separate control that the card cannot paint over. Two small
            // transparent masks on top of it round its corners as well.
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

    /** Transparent image: otherwise CSS gives Canvas areas an opaque color. */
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

    /** Move the tab content into the area within the inset. */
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
        boolean popup = isPopup(folder);
        String key = size + "|" + origin + "|" + backdropVersion + "|" + maximized + "|" + popup;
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
        if (popup) {
            Color outline = new Color(POPUP_OUTLINE);
            gc.setAntialias(SWT.ON);
            gc.setLineWidth(1);
            gc.setForeground(outline);
            gc.drawRoundRectangle(0, 0, size.x - 1, size.y - 1, 2 * r, 2 * r);
        }
    }

    private static Corners build(CTabFolder folder, Shell shell, Point origin, Point size, String key) {
        int r = RADIUS;
        Display display = folder.getDisplay();
        Backdrop b = backdrop;
        if (isPopup(folder)) {
            // A popup lies over other cards (mostly the editor): behind its corners is
            // that card's color, not the window background.
            Backdrop window = b;
            List<CTabFolder> below = new ArrayList<>();
            collectCards(shell, folder, below);
            b = new Backdrop() {
                @Override
                public RGB gap(Shell s, double x, double y) {
                    for (CTabFolder card : below) {
                        Point at = card.getDisplay().map(card, s, 0, 0);
                        Point sz = card.getSize();
                        if (x >= at.x && y >= at.y && x < at.x + sz.x && y < at.y + sz.y) {
                            return bodyColor(card);
                        }
                    }
                    return window.gap(s, x, y);
                }

                @Override
                public RGB card(CTabFolder f, double x, double y) {
                    return window.card(f, x, y);
                }
            };
        }
        boolean filled = b.card(folder, origin.x + INSET, origin.y + size.y / 2.0) != null;
        Image tl = corner(display, b, shell, folder, origin, 0, 0, r, r, r, filled, false);
        Image tr = corner(display, b, shell, folder, origin, size.x - r, 0, 0, r, r, filled, false);
        Image bl = corner(display, b, shell, folder, origin, 0, size.y - r, r, 0, r, filled, false);
        Image br = corner(display, b, shell, folder, origin, size.x - r, size.y - r, 0, 0, r, filled, false);
        Image ml = corner(display, b, shell, folder, origin, 0, size.y - r, r, 0, r, filled, true);
        Image mr = corner(display, b, shell, folder, origin, size.x - r, size.y - r, 0, 0, r, filled, true);
        // The masks lie above the card, so they also carry the popup outline at the bottom corners.
        return new Corners(key, tl, tr, bl, br, ml, mr);
    }

    /**
     * Corner image of size r x r at (px, py) in the card. (cx, cy) is the circle
     * center in the corner image. Outside the arc: the color behind, anti-aliased;
     * inside: card edge (if filled) or transparent.
     * As a mask (mask): additionally a ring in the card color up to the arc of the
     * content (radius r - INSET, same center); transparent only inside that.
     */
    private static Image corner(Display display, Backdrop b, Shell shell, CTabFolder folder, Point origin,
            int px, int py, int cx, int cy, int r, boolean filled, boolean mask) {
        RGB plain = bodyColor(folder);
        double innerR = r - INSET;
        boolean outlined = mask && isPopup(folder);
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
                    // Fraction of the pixel outside the arc (0 inside, 1 outside).
                    double outside = Math.max(0, Math.min(1, (dist - r) * scale + 0.5));
                    double wx = origin.x + px + lx;
                    double wy = origin.y + py + ly;
                    RGB back = b.gap(shell, wx, wy);
                    RGB inner = filled ? b.card(folder, wx, wy) : null;
                    RGB c;
                    double a;
                    if (mask) {
                        // Card color in the ring, the color behind outside, transparent inside.
                        RGB ring = inner != null ? inner : plain;
                        double inside = Math.max(0, Math.min(1, (innerR - dist) * scale + 0.5));
                        if (outlined) {
                            // 1 pt outline just inside the arc, as drawn along the straight edges.
                            double line = Math.max(0, Math.min(1, (dist - (r - 1)) * scale + 0.5)) - outside;
                            ring = mix(ring, POPUP_OUTLINE, outside >= 1 ? 0 : line / (1 - outside));
                        }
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

    /** Visible cards of the window except the given one. */
    private static void collectCards(Composite parent, CTabFolder except, List<CTabFolder> out) {
        for (Control child : parent.getChildren()) {
            if (!child.isVisible()) {
                continue;
            }
            if (child instanceof CTabFolder folder && folder != except && isCard(folder)) {
                out.add(folder);
            }
            if (child instanceof Composite composite && child != except) {
                collectCards(composite, except, out);
            }
        }
    }

    /**
     * Color Eclipse uses to fill the area below the tabs (CSS swt-selected-tab-fill).
     * getBackground() returns a different color there (measured), so read it from the renderer.
     */
    static RGB bodyColor(CTabFolder folder) {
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
                    // continue with the superclass
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // different Eclipse version: use the background color
        }
        return folder.getBackground().getRGB();
    }

    private static RGB mix(RGB a, RGB b, double t) {
        return new RGB((int) Math.round(a.red + (b.red - a.red) * t), (int) Math.round(a.green + (b.green - a.green) * t),
                (int) Math.round(a.blue + (b.blue - a.blue) * t));
    }
}
