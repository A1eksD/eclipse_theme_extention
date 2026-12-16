/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package de.devprojekte.eclipsestyle;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabFolderRenderer;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;

/**
 * Tabs in dialogs (Search, Run Configurations, Installation Details ...) in the style
 * of the rest: instead of square boxes, a flat strip with icon and text per tab, the
 * selected tab as a rounded pill and a soft hover.
 *
 * Dialogs use two kinds of tabs:
 * - Eclipse's own CTabFolder (Search, Run Configurations): drawn by a renderer.
 * - The native macOS TabFolder (Installation Details, Java Build Path): it stays and
 *   keeps doing the work (pages, keyboard, layout); the plugin removes the box around
 *   its content and lays a drawn strip over its tabs. A click on the strip selects the
 *   tab the same way a click on the native tab does.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.tabs=false.
 */
final class ModernTabs {
    private static final String KEY = "de.devprojekte.eclipsestyle.modernTabs";
    private static final boolean DARK = Theme.dark();
    /** Space left and right of icon and text inside a tab, between tabs, and corner diameter. */
    private static final int PAD = 14;
    private static final int SPACING = 4;
    private static final int ARC = 10;
    /** Space inside a CTabFolder tab: Eclipse sizes these tabs, the pill fills them. */
    private static final int ITEM_PAD = 12;
    /** Space between the strip and the page of a native TabFolder. */
    private static final int GAP = 6;
    /** Room above and below the text inside a pill, and around the pill in the strip. */
    private static final int PILL_V = 16;
    private static final int STRIP_V = 24;
    /** Space between two pills of a CTabFolder (half on each side). */
    private static final int INSET = 3;
    private static final RGB SELECTED = DARK ? new RGB(0x2F, 0x43, 0x6E) : new RGB(0xD4, 0xE2, 0xFC);
    private static final RGB HOVER = DARK ? new RGB(0x36, 0x38, 0x3D) : new RGB(0xE1, 0xE3, 0xE8);
    private static final RGB LINE = DARK ? new RGB(0x3C, 0x3F, 0x44) : new RGB(0xD0, 0xD3, 0xD9);

    private final TabFolder folder;
    private final Canvas strip;
    private final Cursor hand;
    private int hot = -1;

    private ModernTabs(TabFolder folder) {
        this.folder = folder;
        this.hand = folder.getDisplay().getSystemCursor(SWT.CURSOR_HAND);
        noBorder(folder);
        strip = new Canvas(folder, SWT.NO_FOCUS | SWT.DOUBLE_BUFFERED);
        strip.addListener(SWT.Paint, this::paint);
        strip.addListener(SWT.MouseMove, e -> hover(at(e.x, e.y)));
        strip.addListener(SWT.MouseExit, e -> hover(-1));
        strip.addListener(SWT.MouseDown, e -> {
            int index = at(e.x, e.y);
            if (e.button == 1 && index >= 0) {
                select(index);
            }
        });
        folder.addListener(SWT.Resize, e -> place());
        folder.addListener(SWT.Selection, e -> place());
        place();
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        if (!"cocoa".equals(SWT.getPlatform())) {
            return; // only tested on macOS
        }
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof CTabFolder folder && isOurs(folder)) {
                // Also after the CSS engine has set its own renderer or color again.
                if (!(folder.getRenderer() instanceof Renderer)) {
                    folder.setRenderer(new Renderer(folder));
                    tall(folder);
                    if (folder.getBorderVisible()) {
                        folder.setBorderVisible(false); // the old square frame around the page
                    }
                    folder.redraw();
                    if (folder.getData(KEY) == null) {
                        folder.setData(KEY, Boolean.TRUE);
                        if (folder.getShell().getParent() != null) {
                            fitTabs(folder); // only dialogs; the workbench window keeps its size
                        }
                    }
                }
                // The folder's own color shows behind the overflow button (») and at the edges.
                Color dialog = folder.getParent().getBackground();
                if (!dialog.equals(folder.getBackground())) {
                    folder.setBackground(dialog);
                }
                return;
            }
            if (e.widget instanceof TabFolder folder) {
                modernize(folder);
                return;
            }
            if (e.widget instanceof org.eclipse.swt.widgets.Composite sap && sap.getData(KEY) == null
                    && SAP_TABS.equals(sap.getClass().getName())) {
                sap.setData(KEY, Boolean.TRUE);
                sapTabs(sap);
            }
        });
        // A native TabFolder in a view (e.g. the ABAP debugger's Tables view) may never get a
        // paint event; every one is laid out, though. Views restored at startup already exist.
        display.addFilter(SWT.Resize, e -> {
            if (e.widget instanceof TabFolder folder) {
                modernize(folder);
            }
        });
        for (org.eclipse.swt.widgets.Shell shell : display.getShells()) {
            existing(shell);
        }

    }

    /** SAP's own tab folder (e.g. Table Data / Columns in the ABAP debugger's Tables view). */
    private static final String SAP_TABS = "com.sap.ui.controls.swt.composites.tabs.TabFolder";

    /**
     * SAP's tab folder draws classic tabs and a square frame around its page. The frame lies on
     * the edge of the rounded view card, whose corners cut it off. Its colors can be set: the
     * frame, shadow and highlight get the color behind it (so it disappears), the selected tab
     * the pill color, the texts the theme's.
     */
    private static void sapTabs(org.eclipse.swt.widgets.Composite folder) {
        RGB behind = folder.getParent().getBackground().getRGB();
        RGB text = folder.getParent().getForeground().getRGB();
        try {
            set(folder, "setBorderColor", behind);
            set(folder, "setShadowColor", behind);
            set(folder, "setHighlightColor", behind);
            set(folder, "setGradientStartColor", SELECTED);
            set(folder, "setGradientEndColor", SELECTED);
            set(folder, "setSeparatorColor", LINE);
            set(folder, "setTextColor", text);
            set(folder, "setSelectedTextColor", text);
            folder.redraw();
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                System.out.println("SAPTABS styled in " + folder.getParent().getClass().getName());
            }
            int header = (Integer) folder.getClass().getMethod("getHeaderHeight").invoke(folder);
            for (Control sibling : folder.getParent().getChildren()) {
                if (sibling != folder && sibling instanceof org.eclipse.swt.widgets.Composite row) {
                    fitHeader(row, header);
                    row.addListener(SWT.Resize, e -> fitHeader(row, header));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                e.printStackTrace();
            }
        }
    }

    /**
     * A row that SAP lays over the tab strip (e.g. the "Enter Table Name" field) was sized for the
     * smaller macOS font: it grows to its own height, as far as the strip allows.
     */
    private static void fitHeader(org.eclipse.swt.widgets.Composite row, int header) {
        if (row.isDisposed() || !row.isVisible()) {
            return;
        }
        Rectangle b = row.getBounds();
        if (b.y > header || b.height <= 0) {
            return; // not in the strip
        }
        int room = header - b.y;
        // SAP fixes the height of the field and label (heightHint 14, measured with the macOS font)
        for (Control child : row.getChildren()) {
            if (child.getLayoutData() instanceof org.eclipse.swt.layout.GridData data && data.heightHint > 0) {
                int need = Math.min(child.computeSize(SWT.DEFAULT, SWT.DEFAULT).y, room);
                if (need > data.heightHint) {
                    data.heightHint = need;
                }
            }
        }
        int want = Math.min(row.computeSize(b.width, SWT.DEFAULT, true).y, room);
        if (want > b.height) {
            row.setSize(b.width, want);
            row.layout(true);
        }
    }

    private static void set(Object target, String method, RGB value) throws ReflectiveOperationException {
        target.getClass().getMethod(method, RGB.class).invoke(target, value);
    }

    private static void existing(Control control) {
        if (control instanceof TabFolder folder) {
            modernize(folder);
        }
        if (control instanceof org.eclipse.swt.widgets.Composite composite) {
            for (Control child : composite.getChildren()) {
                existing(child);
            }
        }
    }

    private static void modernize(TabFolder folder) {
        if (folder.getData(KEY) != null || folder.isDisposed()) {
            return;
        }
        folder.setData(KEY, Boolean.TRUE);
        try {
            new ModernTabs(folder);
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                System.out.println("TABS modern " + folder.getItemCount() + " in " + folder.getShell().getText());
            }
        } catch (RuntimeException ex) {
            // keep the native tabs
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.debug")) {
                ex.printStackTrace();
            }
        }
    }

    /**
     * The dialog computed its size with Eclipse's narrower tabs. If not all tabs fit now,
     * make the dialog wider once (within the screen), instead of hiding tabs behind ».
     */
    private static void fitTabs(CTabFolder folder) {
        int need = folder.computeSize(SWT.DEFAULT, SWT.DEFAULT).x;
        int have = folder.getSize().x;
        if (need <= have || have <= 0) {
            return;
        }
        org.eclipse.swt.widgets.Shell shell = folder.getShell();
        Rectangle bounds = shell.getBounds();
        Rectangle screen = shell.getMonitor().getClientArea();
        int width = Math.min(bounds.width + need - have, screen.width);
        int x = Math.max(screen.x, Math.min(bounds.x - (width - bounds.width) / 2, screen.x + screen.width - width));
        shell.setBounds(x, bounds.y, width, bounds.height);
        shell.layout(true, true);
    }

    /**
     * Eclipse's own tab folder (CTabFolder) in a dialog, e.g. the Search dialog or Run
     * Configurations, or inside a view or editor (the sessions of the Terminal view, the
     * pages of a multi-page editor). View and editor stacks and the editor area are not:
     * they are the rounded cards.
     */
    private static boolean isOurs(CTabFolder folder) {
        Object cls = folder.getData("org.eclipse.e4.ui.css.CssClassName");
        if (cls instanceof String c && (c.contains("MPartStack") || c.contains("MArea"))) {
            return false;
        }
        if (folder.getShell().getParent() != null) {
            return true;
        }
        return folder.getData("modelElement") == null;
    }

    /**
     * Draws the tabs of a CTabFolder in a dialog: flat header in the dialog color, the
     * selected tab as a rounded pill, a soft pill under the mouse, a thin line below.
     * Everything else (page, chevron, close buttons) stays Eclipse's own drawing.
     */
    static final class Renderer extends CTabFolderRenderer {
        private final CTabFolder folder;

        Renderer(CTabFolder folder) {
            super(folder);
            this.folder = folder;
        }

        @Override
        protected Point computeSize(int part, int state, GC gc, int wHint, int hHint) {
            Point size = super.computeSize(part, state, gc, wHint, hHint);
            if (part >= 0 && part < folder.getItemCount() && wHint == SWT.DEFAULT) {
                // Exactly what drawItem needs: pill margins, icon, text, close button.
                CTabItem item = folder.getItem(part);
                int width = 2 * INSET + 2 * ITEM_PAD;
                Image image = item.getImage();
                if (image != null && !image.isDisposed()) {
                    width += image.getBounds().width + 6;
                }
                Font font = gc.getFont();
                gc.setFont(item.getFont() != null ? item.getFont() : folder.getFont());
                width += gc.textExtent(item.getText(), SWT.DRAW_MNEMONIC).x;
                gc.setFont(font);
                boolean selected = (state & SWT.SELECTED) != 0;
                if (item.getShowClose() && (selected || folder.getUnselectedCloseVisible())) {
                    width += 20;
                }
                size.x = width;
            }
            return size;
        }

        @Override
        protected void draw(int part, int state, Rectangle bounds, GC gc) {
            Display display = folder.getDisplay();
            if (part == PART_HEADER) {
                // Only the strip with the tabs; the page below keeps its own drawing.
                Rectangle client = folder.getClientArea();
                Point size = folder.getSize();
                boolean bottom = folder.getTabPosition() == SWT.BOTTOM;
                int top = bottom ? client.y + client.height : 0;
                int height = bottom ? size.y - top : client.y;
                gc.setBackground(folder.getParent().getBackground());
                gc.fillRectangle(0, top, size.x, height);
                gc.setForeground(new Color(display, LINE));
                int y = bottom ? top : height - 1;
                gc.drawLine(0, y, size.x, y);
                return;
            }
            if (part == PART_BODY) {
                // The page without the old square frame around it.
                gc.setBackground(folder.getParent().getBackground());
                gc.fillRectangle(bounds);
                return;
            }
            if (part >= 0 && part < folder.getItemCount()) {
                drawItem(folder.getItem(part), state, bounds, gc);
                return;
            }
            super.draw(part, state, bounds, gc);
        }

        private void drawItem(CTabItem item, int state, Rectangle bounds, GC gc) {
            Display display = folder.getDisplay();
            gc.setAntialias(SWT.ON);
            gc.setTextAntialias(SWT.ON);
            boolean selected = (state & SWT.SELECTED) != 0;
            boolean hot = (state & SWT.HOT) != 0;
            int pillHeight = Math.min(bounds.height - 6, gc.getFontMetrics().getHeight() + PILL_V);
            Rectangle pill = new Rectangle(bounds.x + INSET, bounds.y + (bounds.height - pillHeight) / 2,
                    bounds.width - 2 * INSET, pillHeight);
            if (selected || hot) {
                gc.setBackground(new Color(display, selected ? SELECTED : HOVER));
                gc.fillRoundRectangle(pill.x, pill.y, pill.width, pill.height, ARC, ARC);
            }
            int x = pill.x + ITEM_PAD;
            Image image = item.getImage();
            if (image != null && !image.isDisposed()) {
                Rectangle ib = image.getBounds();
                gc.drawImage(image, x, pill.y + (pill.height - ib.height) / 2);
                x += ib.width + 6;
            }
            gc.setFont(item.getFont() != null ? item.getFont() : folder.getFont());
            String text = item.getText();
            Point extent = gc.textExtent(text, SWT.DRAW_MNEMONIC);
            int right = pill.x + pill.width - ITEM_PAD;
            boolean close = item.getShowClose() && (selected || folder.getUnselectedCloseVisible());
            if (close) {
                right -= 20;
                drawClose(item, new Rectangle(right + 4, pill.y + (pill.height - 16) / 2, 16, 16), selected, gc);
            } else {
                closeRect(item, new Rectangle(0, 0, 0, 0));
            }
            if (extent.x > right - x) {
                text = shorten(gc, text, right - x);
            }
            gc.setClipping(pill.x, pill.y, Math.max(0, right - pill.x), pill.height);
            gc.setForeground(folder.getForeground());
            gc.drawText(text, x, pill.y + (pill.height - extent.y) / 2, SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT);
            gc.setClipping((Rectangle) null);
        }
    }

    /**
     * The close button of a tab (e.g. a Terminal session): a thin X, with a soft round
     * background under the mouse. CTabFolder clicks it where closeRect says, which its
     * own drawing would have set.
     */
    private static void drawClose(CTabItem item, Rectangle r, boolean selected, GC gc) {
        closeRect(item, r);
        Display display = item.getDisplay();
        int state = CLOSE_STATE == null ? SWT.NONE : intField(item);
        if (state == SWT.HOT || state == SWT.SELECTED) {
            RGB base = selected ? SELECTED : HOVER;
            float k = DARK ? (state == SWT.SELECTED ? 1.45f : 1.25f) : (state == SWT.SELECTED ? 0.86f : 0.92f);
            RGB rgb = new RGB(Math.min(255, Math.round(base.red * k)), Math.min(255, Math.round(base.green * k)),
                    Math.min(255, Math.round(base.blue * k)));
            gc.setBackground(new Color(display, rgb));
            gc.fillRoundRectangle(r.x, r.y, r.width, r.height, 6, 6);
        }
        gc.setForeground(item.getParent().getForeground());
        gc.setLineWidth(1);
        gc.setLineCap(SWT.CAP_ROUND);
        int c = 4;
        gc.drawLine(r.x + c, r.y + c, r.x + r.width - c, r.y + r.height - c);
        gc.drawLine(r.x + r.width - c, r.y + c, r.x + c, r.y + r.height - c);
    }

    private static final java.lang.reflect.Field CLOSE_RECT = field("closeRect");
    private static final java.lang.reflect.Field CLOSE_STATE = field("closeImageState");

    private static java.lang.reflect.Field field(String name) {
        try {
            java.lang.reflect.Field f = CTabItem.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static void closeRect(CTabItem item, Rectangle r) {
        try {
            if (CLOSE_RECT != null && CLOSE_RECT.get(item) instanceof Rectangle rect) {
                rect.x = r.x;
                rect.y = r.y;
                rect.width = r.width;
                rect.height = r.height;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // the button stays where Eclipse put it
        }
    }

    private static int intField(CTabItem item) {
        try {
            return CLOSE_STATE.getInt(item);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return SWT.NONE;
        }
    }

    /** Makes the tab row of a dialog CTabFolder high enough for the larger pills. */
    private static void tall(CTabFolder folder) {
        GC gc = new GC(folder);
        try {
            gc.setFont(folder.getFont());
            int height = gc.getFontMetrics().getHeight() + STRIP_V;
            if (folder.getTabHeight() < height) {
                folder.setTabHeight(height);
            }
        } finally {
            gc.dispose();
        }
    }

    /** Cuts the text to the width and adds "…" (the tab folder had to make the tabs narrower). */
    private static String shorten(GC gc, String text, int width) {
        String plain = text.replace("&&", "\u0000").replace("&", "").replace("\u0000", "&");
        for (int n = plain.length() - 1; n > 0; n--) {
            String s = plain.substring(0, n).stripTrailing() + "\u2026";
            if (gc.textExtent(s, 0).x <= width) {
                return s.replace("&", "&&");
            }
        }
        return "";
    }

    /**
     * The strip at the top, the page of the selected tab below it. The native tabs are
     * off, so SWT gives the page the whole folder; move it down under the strip.
     */
    private void place() {
        if (strip.isDisposed()) {
            return;
        }
        Rectangle client = folder.getClientArea();
        int height = stripHeight();
        strip.setBounds(client.x, client.y, client.width, height);
        strip.moveAbove(null);
        for (TabItem item : folder.getSelection()) {
            Control page = item.getControl();
            if (page != null && !page.isDisposed()) {
                Rectangle wanted = new Rectangle(client.x, client.y + height + GAP, client.width,
                        Math.max(0, client.height - height - GAP));
                if (!page.getBounds().equals(wanted)) {
                    page.setBounds(wanted);
                }
            }
        }
        strip.redraw();
    }

    private int stripHeight() {
        GC gc = new GC(folder);
        try {
            gc.setFont(folder.getFont());
            return gc.getFontMetrics().getHeight() + STRIP_V;
        } finally {
            gc.dispose();
        }
    }

    private void select(int index) {
        if (index == folder.getSelectionIndex()) {
            return;
        }
        TabItem item = folder.getItem(index);
        folder.setSelection(index);
        Event event = new Event();
        event.item = item;
        folder.notifyListeners(SWT.Selection, event);
        folder.forceFocus();
        strip.redraw();
    }

    private void hover(int index) {
        if (index != hot) {
            hot = index;
            strip.setCursor(index >= 0 && index != folder.getSelectionIndex() ? hand : null);
            strip.redraw();
        }
    }

    /** Bounds of each tab in the strip, left aligned. */
    private Rectangle[] layout(GC gc) {
        TabItem[] items = folder.getItems();
        Rectangle[] bounds = new Rectangle[items.length];
        Point size = strip.getSize();
        int height = Math.min(size.y - 6, gc.getFontMetrics().getHeight() + PILL_V);
        int y = (size.y - height) / 2;
        int x = 2;
        for (int i = 0; i < items.length; i++) {
            Image image = items[i].getImage();
            int w = PAD + gc.textExtent(items[i].getText(), SWT.DRAW_MNEMONIC).x + PAD;
            if (image != null && !image.isDisposed()) {
                w += image.getBounds().width + 6;
            }
            bounds[i] = new Rectangle(x, y, w, height);
            x += w + SPACING;
        }
        return bounds;
    }

    private int at(int x, int y) {
        GC gc = new GC(strip);
        try {
            gc.setFont(folder.getFont());
            Rectangle[] bounds = layout(gc);
            for (int i = 0; i < bounds.length; i++) {
                if (bounds[i].contains(x, y)) {
                    return i;
                }
            }
            return -1;
        } finally {
            gc.dispose();
        }
    }

    private void paint(Event e) {
        GC gc = e.gc;
        Point size = strip.getSize();
        Display display = strip.getDisplay();
        Color background = folder.getParent().getBackground();
        gc.setBackground(background);
        gc.fillRectangle(0, 0, size.x, size.y);
        gc.setFont(folder.getFont());
        gc.setAntialias(SWT.ON);
        gc.setTextAntialias(SWT.ON);
        Rectangle[] bounds = layout(gc);
        TabItem[] items = folder.getItems();
        int selected = folder.getSelectionIndex();
        Color foreground = folder.getForeground();
        for (int i = 0; i < items.length; i++) {
            Rectangle r = bounds[i];
            if (i == selected || i == hot) {
                gc.setBackground(new Color(display, i == selected ? SELECTED : HOVER));
                gc.fillRoundRectangle(r.x, r.y, r.width, r.height, ARC, ARC);
            }
            int x = r.x + PAD;
            Image image = items[i].getImage();
            if (image != null && !image.isDisposed()) {
                Rectangle ib = image.getBounds();
                gc.drawImage(image, x, r.y + (r.height - ib.height) / 2);
                x += ib.width + 6;
            }
            Point text = gc.textExtent(items[i].getText(), SWT.DRAW_MNEMONIC);
            gc.setForeground(foreground);
            gc.drawText(items[i].getText(), x, r.y + (r.height - text.y) / 2,
                    SWT.DRAW_MNEMONIC | SWT.DRAW_TRANSPARENT);
        }
        // A thin line separates the tabs from the page, now that the box around it is gone.
        gc.setForeground(new Color(display, LINE));
        gc.drawLine(0, size.y - 1, size.x, size.y - 1);
    }

    /** No native tabs and no box around the page (NSTabView type NSNoTabsNoBorder). */
    private static void noBorder(TabFolder folder) {
        try {
            Object view = AccentGlow.OwnBackground.field(folder, "view");
            if (view == null) {
                return;
            }
            long id = view.getClass().getField("id").getLong(view);
            Class<?> os = Class.forName("org.eclipse.swt.internal.cocoa.OS");
            long sel = (long) os.getMethod("sel_registerName", String.class).invoke(null, "setTabViewType:");
            os.getMethod("objc_msgSend", long.class, long.class, long.class).invoke(null, id, sel, 6L);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // then the box stays
        }
    }
}
