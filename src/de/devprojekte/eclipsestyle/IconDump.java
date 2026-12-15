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
import java.io.PrintWriter;
import java.util.HashSet;
import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;

/** Debug only (-Dde.devprojekte.eclipsestyle.dumpicons=DIR): writes every visible icon and its id. */
final class IconDump {

    private IconDump() {
    }

    /**
     * Debug only (-Dde.devprojekte.eclipsestyle.demo=fastview): minimizes the stack
     * of the given view and shows it again as a popup over the editor, the way a
     * click on its icon in the side bar does. For screenshots without clicking.
     */
    static void demo(Display display, String view) {
        System.out.println("DEMO scheduled " + view);
        if (view.startsWith("dialog:")) {
            // dialog:<command id>: opens a dialog, prints its bounds, and checks the hand cursor
            // of its buttons. Prints "DEMO shown" once it is painted.
            String command = view.substring(7);
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                display.timerExec(2500, () -> {
                    for (Shell shell : display.getShells()) {
                        if (shell.isVisible() && shell.getParent() != null) {
                            System.out.println("DEMO dialog '" + shell.getText() + "' at " + shell.getBounds());
                            report(shell);
                            shot(shell);
                        }
                    }
                    System.out.println("DEMO shown dialog");
                });
                try {
                    org.eclipse.ui.handlers.IHandlerService handlers = org.eclipse.ui.PlatformUI.getWorkbench()
                            .getService(org.eclipse.ui.handlers.IHandlerService.class);
                    handlers.executeCommand(command, null);
                } catch (Exception ex) {
                    System.out.println("DEMO command failed " + ex);
                }
            });
            return;
        }
        if (view.startsWith("editorpopup:") || view.startsWith("editorrestore:")) {
            // Maximize the stack of a view, so the editor area is minimized, then show
            // the editor area from its side bar icon (an editor popup over the view).
            // editorrestore: afterwards restore the normal layout again.
            boolean restore = view.startsWith("editorrestore:");
            String v = view.substring(view.indexOf(':') + 1);
            display.timerExec(10000, () -> {
                for (Shell shell : display.getShells()) {
                    restoreAll(shell);
                }
            });
            display.timerExec(12000, () -> {
                for (Shell shell : display.getShells()) {
                    ToolItem max = find(shell, v, "Maximize");
                    if (max == null) {
                        max = find(shell, v, "Maximieren");
                    }
                    if (max != null) {
                        max.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                        System.out.println("DEMO maximized " + v);
                    }
                }
            });
            display.timerExec(15000, () -> {
                for (Shell shell : display.getShells()) {
                    ToolItem trim = findTipIn(shell, "Editor");
                    if (trim == null) {
                        trim = findTipIn(shell, "Shared");
                    }
                    if (trim != null) {
                        showTrimStack(trim);
                        display.timerExec(1500, () -> {
                            if (!restore) {
                                shot(shell);
                                System.out.println("DEMO shown editor popup");
                                return;
                            }
                            restoreAll(shell);
                            display.timerExec(2000, () -> System.out.println("DEMO shown restored"));
                        });
                        return;
                    }
                }
                System.out.println("DEMO shown none");
            });
            return;
        }
        if (view.startsWith("tab:")) {
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(13000, () -> {
                for (Shell shell : display.getShells()) {
                    org.eclipse.swt.custom.CTabItem tab = findTab(shell, view.substring(4));
                    if (tab != null) {
                        org.eclipse.swt.custom.CTabFolder f = tab.getParent();
                        org.eclipse.swt.graphics.Rectangle r = tab.getBounds();
                        org.eclipse.swt.widgets.Event move = new org.eclipse.swt.widgets.Event();
                        move.x = r.x + r.width / 2;
                        move.y = r.y + r.height / 2;
                        f.notifyListeners(SWT.MouseMove, move);
                        boolean onTab = f.getCursor() == display.getSystemCursor(SWT.CURSOR_HAND);
                        move.x = r.x + 2;
                        move.y = f.getSize().y - 5;
                        f.notifyListeners(SWT.MouseMove, move);
                        boolean below = f.getCursor() == display.getSystemCursor(SWT.CURSOR_HAND);
                        System.out.println("DEMO shown tab hand=" + onTab + " belowTabs=" + below);
                        return;
                    }
                }
                System.out.println("DEMO shown no tab");
            });
            return;
        }
        if (view.startsWith("hover:") || view.startsWith("press:")) {
            // -Dde.devprojekte.eclipsestyle.demo=hover:Run  (or press:Run): hover over or press
            // the toolbar button whose tooltip starts with the text, for screenshots.
            String tip = view.substring(6);
            boolean press = view.startsWith("press:");
            display.timerExec(10000, () -> {
                for (Shell shell : display.getShells()) {
                    restoreAll(shell);
                }
            });
            display.timerExec(13000, () -> {
                for (Shell shell : display.getShells()) {
                    ToolItem item = findTipIn(shell, tip);
                    if (item != null) {
                        org.eclipse.swt.graphics.Rectangle r = item.getBounds();
                        org.eclipse.swt.widgets.Event move = new org.eclipse.swt.widgets.Event();
                        move.x = r.x + r.width / 2;
                        move.y = r.y + r.height / 2;
                        item.getParent().notifyListeners(SWT.MouseMove, move);
                        if (press) {
                            org.eclipse.swt.widgets.Event down = new org.eclipse.swt.widgets.Event();
                            down.x = move.x;
                            down.y = move.y;
                            down.button = 1;
                            item.getParent().notifyListeners(SWT.MouseDown, down);
                        }
                        caretToStart(shell);
                        System.out.println("DEMO shown " + view + " at " + r);
                        return;
                    }
                }
                System.out.println("DEMO no item " + tip);
            });
            return;
        }
        display.timerExec(10000, () -> {
            for (Shell shell : display.getShells()) {
                restoreAll(shell);
            }
        });
        display.timerExec(13000, () -> {
            for (Shell shell : display.getShells()) {
                ToolItem min = find(shell, view, "Minimize");
                if (min == null) {
                    min = find(shell, view, "Minimieren");
                }
                if (min == null) {
                    ToolItem trim = findTip(shell, view);
                    if (trim != null) {
                        for (Shell sh : display.getShells()) {
                            selectFirst(sh);
                        }
                        showTrimStack(trim);
                        System.out.println("DEMO shown " + view);
                        return;
                    }
                }
                if (min != null) {
                    min.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                    System.out.println("DEMO minimized " + view);
                    display.timerExec(2500, () -> {
                        ToolItem trim = findTip(shell, view);
                        if (trim != null) {
                            trim.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                            System.out.println("DEMO shown " + view);
                        }
                    });
                    return;
                }
            }
        });
    }

    private static void listTips(Composite parent, String path) {
        for (Control c : parent.getChildren()) {
            if (c instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    System.out.println("DEMO tip " + path + "/" + parent.getClass().getSimpleName() + " ["
                            + item.getToolTipText() + "] text=" + item.getText() + " vis=" + bar.isVisible());
                }
            } else if (c instanceof Composite k) {
                listTips(k, path + "/" + c.getClass().getSimpleName());
            }
        }
    }

    /** Calls TrimStack.showStack(true) of the trim item's stack (the same as clicking it). */
    private static void showTrimStack(ToolItem item) {
        for (int type : new int[] { SWT.Selection, SWT.MouseDown, SWT.MouseUp }) {
            for (org.eclipse.swt.widgets.Listener l : (type == SWT.Selection ? item.getListeners(type)
                    : item.getParent().getListeners(type))) {
                Object target = l instanceof org.eclipse.swt.widgets.TypedListener t ? t.getEventListener() : l;
                for (java.lang.reflect.Field f : target.getClass().getDeclaredFields()) {
                    if (f.getType().getName().endsWith("TrimStack")) {
                        try {
                            f.setAccessible(true);
                            Object stack = f.get(target);
                            stack.getClass().getMethod("showStack", boolean.class).invoke(stack, true);
                            return;
                        } catch (ReflectiveOperationException | RuntimeException e) {
                            System.out.println("DEMO showStack failed " + e);
                        }
                    }
                }
            }
        }
        System.out.println("DEMO no TrimStack found");
    }

    private static org.eclipse.swt.custom.CTabItem findTab(Composite parent, String text) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.custom.CTabFolder f) {
                for (org.eclipse.swt.custom.CTabItem item : f.getItems()) {
                    if (item.getText().startsWith(text) && item.isShowing()) {
                        return item;
                    }
                }
            }
            if (c instanceof Composite k) {
                org.eclipse.swt.custom.CTabItem found = findTab(k, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Lets the shell draw itself into a PNG (works while the screen is locked). */
    static void shot(Shell shell) {
        String out = System.getProperty("de.devprojekte.eclipsestyle.shot");
        if (out == null) {
            return;
        }
        org.eclipse.swt.graphics.Point size = shell.getSize();
        org.eclipse.swt.graphics.Image image = new org.eclipse.swt.graphics.Image(shell.getDisplay(), size.x, size.y);
        org.eclipse.swt.graphics.GC gc = new org.eclipse.swt.graphics.GC(image);
        try {
            shell.print(gc);
        } finally {
            gc.dispose();
        }
        org.eclipse.swt.graphics.ImageLoader loader = new org.eclipse.swt.graphics.ImageLoader();
        loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData(200) };
        loader.save(out, SWT.IMAGE_PNG);
        image.dispose();
        System.out.println("DEMO shot " + out);
    }

    /** Hover each button (synthetic MouseEnter) and print whether it got the hand cursor. */
    private static void report(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.widgets.Button b && b.isVisible()) {
                org.eclipse.swt.widgets.Event enter = new org.eclipse.swt.widgets.Event();
                b.notifyListeners(SWT.MouseEnter, enter);
                System.out.println("DEMO button '" + b.getText() + "' enabled=" + b.isEnabled()
                        + " hand=" + (b.getCursor() == b.getDisplay().getSystemCursor(SWT.CURSOR_HAND)));
            }
            if (c instanceof org.eclipse.swt.widgets.TabFolder t) {
                System.out.println("DEMO tabfolder client=" + t.getClientArea() + " size=" + t.getSize()
                        + " children=" + t.getChildren().length);
            }
            if (c instanceof Composite k) {
                report(k);
            }
        }
    }

    /** Prints the editor area's structure (debug). */
    private static void dumpArea(Composite parent) {
        for (Control c : parent.getChildren()) {
            Object id = c.getData("org.eclipse.e4.ui.css.id");
            Object cls = c.getData("org.eclipse.e4.ui.css.CssClassName");
            if (c instanceof org.eclipse.swt.custom.CTabFolder f && cls instanceof String k && k.contains("MArea")) {
                System.out.println("DEMO area id=" + id + " cls=" + k + " bounds=" + f.getBounds() + " client=" + f.getClientArea()
                        + " tabH=" + f.getTabHeight() + " items=" + f.getItemCount() + " min=" + f.getMinimizeVisible()
                        + " max=" + f.getMaximizeVisible() + " topRight=" + f.getTopRight() + " border=" + f.getBorderVisible()
                        + " layout=" + f.getLayout());
                for (Control k2 : f.getChildren()) {
                    System.out.println("DEMO   child " + k2.getClass().getName() + " " + k2.getBounds()
                            + " cls=" + k2.getData("org.eclipse.e4.ui.css.CssClassName") + " vis=" + k2.isVisible());
                }
            }
            if (c instanceof Composite k) {
                dumpArea(k);
            }
        }
    }

    /** Puts the caret of every visible editor on line 2 (a line with text). */
    private static void caretToStart(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.custom.StyledText t && t.isVisible() && t.getLineCount() > 1) {
                t.setCaretOffset(t.getOffsetAtLine(1) + 4);
                t.redraw();
            } else if (c instanceof Composite k) {
                caretToStart(k);
            }
        }
    }

    /** Selects the first row of every visible tree, to show the selection. */
    private static void selectFirst(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.widgets.Tree t && t.getItemCount() > 0) {
                org.eclipse.swt.widgets.TreeItem first = t.getItem(0);
                first.setExpanded(true);
                t.setSelection(first.getItemCount() > 4 ? first.getItem(4) : first);
                System.out.println("DEMO selected in tree");
            } else if (c instanceof Composite k) {
                selectFirst(k);
            }
        }
    }

    /** Eclipse maximizes its welcome pages at startup; undo that first. */
    private static void restoreAll(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof CTabFolder f && f.isVisible()) {
                ToolItem restore = findTipIn(f, "Restore");
                if (restore == null) {
                    restore = findTipIn(f, "Wiederherstellen");
                }
                if (restore != null) {
                    restore.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                    System.out.println("DEMO restored");
                    return;
                }
            }
            if (c instanceof Composite k) {
                restoreAll(k);
            }
        }
    }

    /** The ToolItem with this tooltip in the stack that shows the view. */
    private static ToolItem find(Composite parent, String view, String tip) {
        for (Control c : parent.getChildren()) {
            if (c instanceof CTabFolder f && f.isVisible()) {
                for (CTabItem item : f.getItems()) {
                    if (view.equals(item.getText())) {
                        ToolItem hit = findTipIn(f, tip);
                        if (hit != null) {
                            return hit;
                        }
                    }
                }
            }
            if (c instanceof Composite k) {
                ToolItem hit = find(k, view, tip);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    private static ToolItem findTipIn(Composite parent, String tip) {
        for (Control c : parent.getChildren()) {
            if (c instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    if (item.getToolTipText() != null && item.getToolTipText().startsWith(tip)) {
                        return item;
                    }
                }
            } else if (c instanceof Composite k) {
                ToolItem hit = findTipIn(k, tip);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    /** A trim ToolItem (minimized stack) whose tooltip is the view name. */
    private static ToolItem findTip(Composite parent, String view) {
        for (Control c : parent.getChildren()) {
            if (c instanceof ToolBar bar && !(bar.getParent() instanceof CTabFolder)) {
                for (ToolItem item : bar.getItems()) {
                    if (item.getToolTipText() != null && item.getToolTipText().startsWith(view)) {
                        return item;
                    }
                }
            } else if (c instanceof Composite k) {
                ToolItem hit = findTip(k, view);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    static void schedule(Display display, String dir) {
        display.timerExec(12000, () -> {
            dump(display, new File(dir));
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.dumpdialogs")) {
                dialogs(display, new File(dir), 0);
            }
        });
    }

    private static final String[] DIALOGS = { "org.eclipse.ui.perspectives.showPerspective",
            "org.eclipse.ui.views.showView", "org.eclipse.ui.newWizard" };

    /** Opens the dialogs that list perspectives, views and wizards, dumps their rows, closes them. */
    private static void dialogs(Display display, File dir, int i) {
        if (i >= DIALOGS.length) {
            System.out.println("ICONDUMP dialogs done");
            return;
        }
        display.timerExec(2000, () -> {
            display.timerExec(2500, () -> {
                Shell shell = display.getActiveShell();
                if (shell != null) {
                    expand(shell);
                }
            });
            display.timerExec(5000, () -> {
                Shell shell = display.getActiveShell();
                System.out.println("ICONDUMP dialog open " + DIALOGS[i]);
                if (shell != null) {
                    File sub = new File(dir, "dialog" + i);
                    sub.mkdirs();
                    try (PrintWriter out = new PrintWriter(new File(sub, "icons.txt"), "UTF-8")) {
                        walk(shell, sub, out, new HashSet<>(), new int[] { 0 });
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });
            display.timerExec(9000, () -> {
                Shell shell = display.getActiveShell();
                if (shell != null && shell.getParent() != null) {
                    shell.close();
                }
            });
            try {
                org.eclipse.ui.handlers.IHandlerService handlers = org.eclipse.ui.PlatformUI.getWorkbench()
                        .getService(org.eclipse.ui.handlers.IHandlerService.class);
                handlers.executeCommand(DIALOGS[i], null);
            } catch (Exception e) {
                e.printStackTrace();
            }
            dialogs(display, dir, i + 1);
        });
    }

    private static void dump(Display display, File dir) {
        dir.mkdirs();
        try (PrintWriter out = new PrintWriter(new File(dir, "icons.txt"), "UTF-8")) {
            Set<String> seen = new HashSet<>();
            int[] n = { 0 };
            for (Shell shell : display.getShells()) {
                walk(shell, dir, out, seen, n);
                org.eclipse.swt.widgets.Menu bar = shell.getMenuBar();
                if (bar != null) {
                    for (org.eclipse.swt.widgets.MenuItem top : bar.getItems()) {
                        menu(top.getMenu(), top.getText(), dir, out, seen, n);
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        System.out.println("ICONDUMP done " + dir);
    }

    private static void walk(Control c, File dir, PrintWriter out, Set<String> seen, int[] n) {
        if (c instanceof ToolBar bar) {
            for (ToolItem item : bar.getItems()) {
                Object data = item.getData();
                String id = describe(data);
                save(item.getImage(), "tool", id + " | " + item.getToolTipText(), dir, out, seen, n);
            }
        }
        if (c instanceof CTabFolder folder) {
            for (CTabItem item : folder.getItems()) {
                Object part = item.getData("modelElement");
                if (part == null) {
                    part = item.getData();
                }
                save(item.getImage(), "tab", describe(part) + " | " + item.getText(), dir, out, seen, n);
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Table table) {
            for (org.eclipse.swt.widgets.TableItem item : table.getItems()) {
                save(item.getImage(), "row", describe(item.getData()) + " | " + item.getText(), dir, out, seen, n);
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Tree tree) {
            for (org.eclipse.swt.widgets.TreeItem item : tree.getItems()) {
                save(item.getImage(), "row", describe(item.getData()) + " | " + item.getText(), dir, out, seen, n);
                if (item.getExpanded()) {
                    for (org.eclipse.swt.widgets.TreeItem child : item.getItems()) {
                        save(child.getImage(), "row", describe(child.getData()) + " | " + child.getText(), dir, out,
                                seen, n);
                    }
                }
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                walk(child, dir, out, seen, n);
            }
        }
    }

    private static void menu(org.eclipse.swt.widgets.Menu menu, String path, File dir, PrintWriter out,
            Set<String> seen, int[] n) {
        if (menu == null || path.split(">").length > 2) {
            return;
        }
        menu.notifyListeners(SWT.Show, new org.eclipse.swt.widgets.Event());
        for (org.eclipse.swt.widgets.MenuItem item : menu.getItems()) {
            if (item.getImage() != null) {
                save(item.getImage(), "menu", describe(item.getData()) + " | " + path + ">" + item.getText(), dir, out,
                        seen, n);
            }
            menu(item.getMenu(), path + ">" + item.getText(), dir, out, seen, n);
        }
        menu.notifyListeners(SWT.Hide, new org.eclipse.swt.widgets.Event());
    }

    private static void expand(Control c) {
        if (c instanceof org.eclipse.swt.widgets.Tree tree) {
            for (org.eclipse.swt.widgets.TreeItem item : tree.getItems()) {
                org.eclipse.swt.widgets.Event e = new org.eclipse.swt.widgets.Event();
                e.item = item;
                tree.notifyListeners(SWT.Expand, e);
                item.setExpanded(true);
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                expand(child);
            }
        }
    }

    private static String describe(Object data) {
        if (data == null) {
            return "null";
        }
        String s = data.getClass().getSimpleName();
        for (String m : new String[] { "getElementId", "getId" }) {
            try {
                Object v = data.getClass().getMethod(m).invoke(data);
                s += " " + v;
                break;
            } catch (ReflectiveOperationException | RuntimeException e) {
                // next
            }
        }
        for (String m : new String[] { "getCommand", "getIconURI" }) {
            try {
                Object v = data.getClass().getMethod(m).invoke(data);
                if (v != null) {
                    try {
                        v = v.getClass().getMethod("getElementId").invoke(v);
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        // keep
                    }
                }
                s += " " + m + "=" + v;
            } catch (ReflectiveOperationException | RuntimeException e) {
                // next
            }
        }
        return s;
    }

    private static void save(Image image, String kind, String text, File dir, PrintWriter out, Set<String> seen,
            int[] n) {
        if (!seen.add(kind + text)) {
            return;
        }
        String file = "-";
        if (image != null && !image.isDisposed()) {
            file = String.format("%03d.png", n[0]++);
            ImageLoader loader = new ImageLoader();
            loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData(200) };
            loader.save(new File(dir, file).getPath(), SWT.IMAGE_PNG);
        }
        out.println(file + " " + kind + " " + text);
    }
}
