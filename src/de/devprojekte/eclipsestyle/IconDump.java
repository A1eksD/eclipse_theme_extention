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
import org.eclipse.swt.graphics.Rectangle;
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
        if (view.startsWith("dialogs:")) {
            // dialogs:<dir>|<command>,<command>,...: opens each dialog in turn, prints it to
            // <dir>/NN.png, lists its tab folders and closes it again.
            String[] parts = view.substring(8).split("\\|");
            String[] commands = parts[1].split(",");
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    runAs(display, parts[0]);
                } catch (RuntimeException ex) {
                    System.out.println("DEMO runas failed " + ex);
                }
                sweep(display, parts[0], commands, 0);
            });
            return;
        }
        if (view.startsWith("imgs:")) {
            // imgs:<dir>|<command>: opens a dialog, shows each of its tabs in turn and dumps
            // every image in it (tabs, rows, buttons, labels, toolbar buttons) with its keys.
            String[] parts = view.substring(5).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                display.timerExec(3000, () -> {
                    Shell dialog = null;
                    for (Shell sh : display.getShells()) {
                        if (sh.getParent() != null && sh.isVisible()) {
                            dialog = sh;
                        }
                    }
                    if (dialog == null) {
                        System.out.println("DEMO no dialog");
                        return;
                    }
                    try {
                        PrintWriter out = new PrintWriter(new File(d, "imgs.txt"), "UTF-8");
                        // optional 3rd part: first tab to show (skips pages that fail without a project)
                        imgTabs(display, dialog, d, out, new int[] { 0 }, parts.length > 2 ? Integer.parseInt(parts[2]) : 0);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                });
                try {
                    org.eclipse.ui.PlatformUI.getWorkbench().getService(org.eclipse.ui.handlers.IHandlerService.class)
                            .executeCommand(parts[1], null);
                } catch (Exception ex) {
                    System.out.println("DEMO command failed " + ex);
                }
            });
            return;
        }
        if (view.startsWith("menus:")) {
            // menus:<dir>: dumps the view menus of all open views and the drop-down menus of
            // the toolbar buttons, with the keys ModernIcons looks up and the icon shown.
            String dir = view.substring(6);
            display.timerExec(10000, () -> {
                for (Shell shell : display.getShells()) {
                    restoreAll(shell);
                }
                try {
                    org.eclipse.ui.PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage()
                            .showView("org.eclipse.debug.ui.DebugView");
                } catch (Exception ex) {
                    System.out.println("DEMO debug view failed " + ex);
                }
                System.out.println("DEMO restored");
            });
            display.timerExec(14000, () -> {
                File d = new File(dir);
                d.mkdirs();
                try (PrintWriter out = new PrintWriter(new File(d, "menus.txt"), "UTF-8")) {
                    int[] n = { 0 };
                    org.eclipse.ui.IWorkbenchWindow window = org.eclipse.ui.PlatformUI.getWorkbench()
                            .getWorkbenchWindows()[0];
                    for (org.eclipse.ui.IViewReference ref : window.getActivePage().getViewReferences()) {
                        org.eclipse.ui.IViewPart part = ref.getView(false);
                        if (part == null) {
                            continue;
                        }
                        Object mm = part.getViewSite().getActionBars().getMenuManager();
                        if (mm instanceof org.eclipse.jface.action.MenuManager m) {
                            org.eclipse.swt.widgets.Menu menu = m.createContextMenu(window.getShell());
                            dumpMenu(menu, ref.getId(), d, out, n, 0);
                        }
                    }
                    dropDowns(window.getShell(), d, out, n);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                System.out.println("DEMO shown menus");
            });
            return;
        }
        if (view.startsWith("audit:")) {
            // audit:<dir>: restore the layout, open a local terminal, then dump every visible icon.
            String dir = view.substring(6);
            display.timerExec(10000, () -> {
                for (Shell shell : display.getShells()) {
                    restoreAll(shell);
                }
                System.out.println("DEMO restored");
                try {
                    org.eclipse.ui.handlers.IHandlerService handlers = org.eclipse.ui.PlatformUI.getWorkbench()
                            .getService(org.eclipse.ui.handlers.IHandlerService.class);
                    handlers.executeCommand("org.eclipse.terminal.connector.local.command.launch", null);
                } catch (Exception ex) {
                    System.out.println("DEMO terminal failed " + ex);
                }
            });
            display.timerExec(17000, () -> {
                for (Shell shell : display.getShells()) {
                    innerTabs(shell);
                }
                dump(display, new File(dir));
                try {
                    Object node = Class.forName("org.eclipse.core.runtime.preferences.InstanceScope").getField("INSTANCE")
                            .get(null);
                    node = node.getClass().getMethod("getNode", String.class).invoke(node, "org.eclipse.terminal.control");
                    java.lang.reflect.Method get = node.getClass().getMethod("get", String.class, String.class);
                    System.out.println("DEMO terminal GREEN=" + get.invoke(node, "GREEN", null) + " BRIGHT_GREEN="
                            + get.invoke(node, "BRIGHT_GREEN", null));
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    System.out.println("DEMO terminal prefs failed " + ex);
                }
                System.out.println("DEMO shown audit");
            });
            return;
        }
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
        if (view.startsWith("toggle:")) {
            // toggle:<tip>|<hover tip>: switches the toggle button on (as a click would) and
            // hovers another button, to compare "on" and hover in one screenshot.
            String[] tips = view.substring(7).split("\\|");
            display.timerExec(10000, () -> {
                for (Shell shell : display.getShells()) {
                    restoreAll(shell);
                }
                System.out.println("DEMO restored");
            });
            display.timerExec(13000, () -> {
                for (Shell shell : display.getShells()) {
                    listToggles(shell);
                    ToolItem item = findTipIn(shell, tips[0]);
                    if (item == null) {
                        continue;
                    }
                    if (!item.getSelection()) {
                        item.setSelection(true);
                        item.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                    }
                    display.timerExec(800, () -> {
                        ToolItem other = tips.length > 1 ? findTipIn(shell, tips[1]) : null;
                        if (other != null) {
                            org.eclipse.swt.graphics.Rectangle r = other.getBounds();
                            org.eclipse.swt.widgets.Event move = new org.eclipse.swt.widgets.Event();
                            move.x = r.x + r.width / 2;
                            move.y = r.y + r.height / 2;
                            other.getParent().notifyListeners(SWT.MouseMove, move);
                        }
                        System.out.println("DEMO shown toggle " + item.getBounds() + " bg=" + item.getBackground()
                                + " on=" + item.getSelection());
                    });
                    return;
                }
                System.out.println("DEMO no item " + tips[0]);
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

    private static void listToggles(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    if ((item.getStyle() & (SWT.CHECK | SWT.RADIO)) != 0) {
                        System.out.println("DEMO toggle " + item.getToolTipText() + " on=" + item.getSelection()
                                + " bounds=" + item.getBounds());
                    }
                }
            }
            if (c instanceof Composite k) {
                listToggles(k);
            }
        }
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
    private static void sweep(Display display, String dir, String[] commands, int i) {
        if (i >= commands.length) {
            System.out.println("DEMO shown sweep");
            return;
        }
        Shell main = display.getShells()[0];
        display.timerExec(3000, () -> {
            for (Shell shell : display.getShells()) {
                if (shell.isVisible() && shell.getParent() != null && !shell.isDisposed()) {
                    System.out.println("DEMO ready " + i + " title=" + shell.getText());
                }
            }
        });
        display.timerExec(6000, () -> {
            boolean found = false;
            for (Shell shell : display.getShells()) {
                if (shell.isVisible() && shell.getParent() != null && !shell.isDisposed()) {
                    found = true;
                    String file = String.format("%s/%02d.png", dir, i);
                    System.out.println("DEMO sweep " + i + " " + commands[i] + " '" + shell.getText() + "' "
                            + shell.getBounds() + " -> " + file);
                    shotTo(shell, file);
                    borders(shell, "  ");
                    shell.close();
                }
            }
            if (!found) {
                System.out.println("DEMO sweep " + i + " " + commands[i] + " no dialog");
            }
            display.timerExec(1500, () -> sweep(display, dir, commands, i + 1));
        });
        try {
            main.forceActive();
            org.eclipse.ui.handlers.IHandlerService handlers = org.eclipse.ui.PlatformUI.getWorkbench()
                    .getService(org.eclipse.ui.handlers.IHandlerService.class);
            handlers.executeCommand(commands[i], null);
        } catch (Exception ex) {
            System.out.println("DEMO sweep " + i + " " + commands[i] + " failed " + ex);
        }
    }

    /** Prints every control with a border (and what draws it). */
    private static void borders(Composite parent, String indent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof ToolBar bar) {
                for (ToolItem item : bar.getItems()) {
                    System.out.println("DEMO tool " + describe(item.getData()) + " | " + item.getToolTipText());
                }
            }
            if (c instanceof org.eclipse.swt.widgets.Tree tree) {
                for (org.eclipse.swt.widgets.TreeItem item : tree.getItems()) {
                    row(item.getData(), item.getText(), item.getImage() != null);
                    if (item.getExpanded()) {
                        for (org.eclipse.swt.widgets.TreeItem child : item.getItems()) {
                            row(child.getData(), "  " + child.getText(), child.getImage() != null);
                        }
                    }
                }
            }
            if (c instanceof org.eclipse.swt.widgets.Table table) {
                for (int i = 0; i < Math.min(table.getItemCount(), 30); i++) {
                    org.eclipse.swt.widgets.TableItem item = table.getItem(i);
                    row(item.getData(), item.getText(), item.getImage() != null);
                }
            }
            if (c instanceof org.eclipse.swt.widgets.Label label && label.getImage() != null) {
                Control[] siblings = label.getParent().getChildren();
                int at = java.util.Arrays.asList(siblings).indexOf(label);
                String next = at + 1 < siblings.length && siblings[at + 1] instanceof org.eclipse.swt.widgets.Label l
                        ? l.getText() : "?";
                System.out.println("DEMO label image next='" + next + "'");
            }
            if ((c.getStyle() & SWT.BORDER) != 0 && c.isVisible()) {
                Object sv = null;
                try {
                    sv = AccentGlow.OwnBackground.field(c, "scrollView");
                } catch (Exception e) {
                    // none
                }
                System.out.println("DEMO border " + c.getClass().getName() + " " + c.getBounds() + " scrollView="
                        + (sv != null) + " rounded=" + (c.getData("de.devprojekte.eclipsestyle.roundedFrame") != null)
                        + " parent=" + c.getParent().getClass().getSimpleName());
            }
            if (c instanceof Composite k) {
                borders(k, indent);
            }
        }
    }

    private static Object firstRow(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.widgets.Tree t && t.isVisible() && t.getItemCount() > 0
                    && t.getItem(0).getText().equals("abc")) {
                return t.getItem(0).getData();
            }
            if (c instanceof Composite k) {
                Object o = firstRow(k);
                if (o != null) {
                    return o;
                }
            }
        }
        return null;
    }

    private static void row(Object data, String text, boolean image) {
        String id = null;
        if (data != null) {
            for (String m : new String[] { "getIdentifier", "getId" }) {
                try {
                    id = String.valueOf(data.getClass().getMethod(m).invoke(data));
                    break;
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // next
                }
            }
        }
        System.out.println("DEMO row " + (data == null ? null : data.getClass().getName()) + " id=" + id + " image="
                + image + " | " + text);
    }

    /** Lists the entries of Run > Run As (and Debug As) with what is behind them. */
    private static void runAs(Display display, String dir) {
        org.eclipse.swt.widgets.Menu bar = org.eclipse.ui.PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell()
                .getMenuBar();
        int[] n = { 0 };
        try {
            org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getWorkbenchWindows()[0]
                    .getActivePage();
            org.eclipse.ui.IViewPart view = page.showView("org.eclipse.jdt.ui.PackageExplorer");
            Object project = firstRow(org.eclipse.ui.PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell());
            if (project != null) {
                view.getSite().getSelectionProvider()
                        .setSelection(new org.eclipse.jface.viewers.StructuredSelection(project));
                System.out.println("DEMO runas selected " + project);
            }
        } catch (Exception e) {
            System.out.println("DEMO runas select failed " + e);
        }
        for (org.eclipse.swt.widgets.MenuItem top : bar.getItems()) {
            if (!top.getText().replace("&", "").equals("Run") || top.getMenu() == null) {
                continue;
            }
            top.getMenu().notifyListeners(SWT.Show, new org.eclipse.swt.widgets.Event());
            for (org.eclipse.swt.widgets.MenuItem item : top.getMenu().getItems()) {
                if (item.getMenu() != null && item.getText().contains(" As")) {
                    item.getMenu().notifyListeners(SWT.Show, new org.eclipse.swt.widgets.Event());
                    for (org.eclipse.swt.widgets.MenuItem sub : item.getMenu().getItems()) {
                        Object d = sub.getData();
                        Object action = null;
                        try {
                            action = d == null ? null : d.getClass().getMethod("getAction").invoke(d);
                        } catch (ReflectiveOperationException | RuntimeException e) {
                            // none
                        }
                        String extra = "";
                        if (action != null) {
                            extra = " action=" + action.getClass().getName();
                            for (String m : new String[] { "getId", "getActionDefinitionId" }) {
                                try {
                                    extra += " " + m + "=" + action.getClass().getMethod(m).invoke(action);
                                } catch (ReflectiveOperationException | RuntimeException e) {
                                    // next
                                }
                            }
                            Object shortcut = null;
                            try {
                                java.lang.reflect.Field f = action.getClass().getDeclaredField("fShortcut");
                                f.setAccessible(true);
                                shortcut = f.get(action);
                                extra += " shortcut=" + shortcut.getClass().getMethod("getId").invoke(shortcut);
                            } catch (ReflectiveOperationException | RuntimeException e) {
                                // none
                            }
                        }
                        String file = "-";
                        if (sub.getImage() != null) {
                            file = String.format("runas%02d.png", n[0]++);
                            ImageLoader loader = new ImageLoader();
                            loader.data = new org.eclipse.swt.graphics.ImageData[] { sub.getImage().getImageData(200) };
                            loader.save(new File(dir, file).getPath(), SWT.IMAGE_PNG);
                        }
                        System.out.println("DEMO runas " + file + " " + item.getText() + " > " + sub.getText() + " data="
                                + (d == null ? null : d.getClass().getSimpleName()) + extra);
                    }
                }
            }
        }
    }

    private static void shotTo(Shell shell, String out) {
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
    }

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

    /** Prints the tabs of tab folders that are not part stacks (e.g. terminal sessions). */
    private static void innerTabs(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof CTabFolder f) {
                System.out.println("DEMO folder class=" + f.getData("org.eclipse.e4.ui.css.CssClassName") + " model="
                        + (f.getData("modelElement") != null) + " border=" + ((f.getStyle() & SWT.BORDER) != 0)
                        + " borderVisible=" + f.getBorderVisible() + " bounds=" + f.getBounds() + " parent="
                        + f.getParent().getClass().getSimpleName() + " renderer=" + f.getRenderer().getClass().getSimpleName()
                        + " items=" + f.getItemCount() + (f.getItemCount() > 0 ? " first=" + f.getItem(0).getText() : ""));
                for (Control ch : f.getChildren()) {
                    System.out.println("DEMO   child " + ch.getClass().getName() + " " + ch.getBounds() + " border="
                            + ((ch.getStyle() & SWT.BORDER) != 0));
                }
            }
            if (c instanceof CTabFolder f && f.getData("modelElement") == null
                    && !(f.getData("org.eclipse.e4.ui.css.CssClassName") instanceof String k && k.contains("MPartStack"))) {
                if (f.getItemCount() > 0 && f.getShell().getParent() == null) {
                    // Hover the close button of the first tab (Terminal session) for the screenshot.
                    CTabItem first = f.getItem(0);
                    Rectangle b = first.getBounds();
                    org.eclipse.swt.widgets.Event move = new org.eclipse.swt.widgets.Event();
                    move.x = b.x + b.width - 12 - 3 - 12;
                    move.y = b.y + b.height / 2;
                    f.notifyListeners(SWT.MouseMove, move);
                    System.out.println("DEMO hover close at " + move.x + "," + move.y + " item " + b);
                }
                for (CTabItem item : f.getItems()) {
                    StringBuilder keys = new StringBuilder();
                    System.out.println("DEMO inner tab '" + item.getText() + "' tip=" + item.getToolTipText()
                            + " data=" + (item.getData() == null ? null : item.getData().getClass().getName())
                            + " folder=" + f.getClass().getName() + " parent=" + f.getParent().getClass().getName()
                            + " image=" + (item.getImage() != null));
                }
            }
            if (c instanceof Composite k) {
                innerTabs(k);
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

    private static org.eclipse.swt.custom.CTabFolder firstFolder(Composite parent) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.custom.CTabFolder f && f.getItemCount() > 1) {
                return f;
            }
            if (c instanceof Composite k) {
                org.eclipse.swt.custom.CTabFolder f = firstFolder(k);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    /** Shows tab i of the dialog's tab folder, dumps all images after a moment, then the next tab. */
    private static void imgTabs(Display display, Shell dialog, File dir, PrintWriter out, int[] n, int i) {
        if (dialog.isDisposed()) {
            out.close();
            return;
        }
        org.eclipse.swt.custom.CTabFolder folder = firstFolder(dialog);
        if (folder != null && i < folder.getItemCount()) {
            folder.setSelection(i);
            org.eclipse.swt.widgets.Event e = new org.eclipse.swt.widgets.Event();
            e.item = folder.getItem(i);
            try {
                folder.notifyListeners(SWT.Selection, e);
            } catch (RuntimeException ex) {
                out.println("=== tab " + i + " failed " + ex);
            }
        }
        display.timerExec(2000, () -> {
            if (dialog.isDisposed()) {
                out.close();
                return;
            }
            out.println("=== tab " + i + " " + (folder != null && i < folder.getItemCount() ? folder.getItem(i).getText() : ""));
            imgWalk(dialog, dir, out, n);
            out.flush();
            shotTo(dialog, new File(dir, "tab" + i + ".png").getPath());
            if (folder != null && i + 1 < folder.getItemCount()) {
                imgTabs(display, dialog, dir, out, n, i + 1);
            } else {
                shotTo(dialog, new File(dir, "dialog.png").getPath());
                out.close();
                System.out.println("DEMO shown imgs");
            }
        });
    }

    private static void img(Image image, String what, Object data, File dir, PrintWriter out, int[] n) {
        if (image == null || image.isDisposed()) {
            return;
        }
        String file = String.format("i%03d.png", n[0]++);
        ImageLoader loader = new ImageLoader();
        loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData(200) };
        loader.save(new File(dir, file).getPath(), SWT.IMAGE_PNG);
        out.println(file + " " + what + " | " + (data == null ? null : data.getClass().getName()) + " | "
                + (data == null ? "" : ModernIcons.keys(data)));
    }

    private static void imgWalk(Control c, File dir, PrintWriter out, int[] n) {
        if (!c.isVisible()) {
            return;
        }
        if (c instanceof org.eclipse.swt.custom.CTabFolder f) {
            for (org.eclipse.swt.custom.CTabItem item : f.getItems()) {
                img(item.getImage(), "ctab " + item.getText(), item.getData(), dir, out, n);
            }
        }
        if (c instanceof ToolBar bar) {
            for (ToolItem item : bar.getItems()) {
                img(item.getImage(), "tool " + item.getToolTipText(), item.getData(), dir, out, n);
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Table table) {
            for (int i = 0; i < Math.min(table.getItemCount(), 5); i++) {
                org.eclipse.swt.widgets.TableItem item = table.getItem(i);
                img(item.getImage(), "row " + item.getText(), item.getData(), dir, out, n);
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Tree tree) {
            for (int i = 0; i < Math.min(tree.getItemCount(), 5); i++) {
                org.eclipse.swt.widgets.TreeItem item = tree.getItem(i);
                img(item.getImage(), "trow " + item.getText(), item.getData(), dir, out, n);
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Button b) {
            img(b.getImage(), "button '" + b.getText() + "' tip=" + b.getToolTipText(), b.getData(), dir, out, n);
        }
        if (c instanceof org.eclipse.swt.widgets.Label l) {
            img(l.getImage(), "label tip=" + l.getToolTipText(), l.getData(), dir, out, n);
        }
        if (c instanceof org.eclipse.swt.custom.CLabel l) {
            img(l.getImage(), "clabel '" + l.getText() + "'", l.getData(), dir, out, n);
        }
        if (!(c instanceof org.eclipse.swt.widgets.Button || c instanceof org.eclipse.swt.widgets.Label
                || c instanceof org.eclipse.swt.custom.CLabel)) {
            try {
                Object image = c.getClass().getMethod("getImage").invoke(c);
                if (image instanceof Image i) {
                    img(i, "other " + c.getClass().getName(), c.getData(), dir, out, n);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // no image
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                imgWalk(child, dir, out, n);
            }
        }
    }

    private static void dumpMenu(org.eclipse.swt.widgets.Menu menu, String path, File dir, PrintWriter out, int[] n,
            int depth) {
        if (menu == null || depth > 3) {
            return;
        }
        menu.notifyListeners(SWT.Show, new org.eclipse.swt.widgets.Event());
        for (org.eclipse.swt.widgets.MenuItem item : menu.getItems()) {
            String file = "-";
            if (item.getImage() != null) {
                file = String.format("m%03d.png", n[0]++);
                ImageLoader loader = new ImageLoader();
                loader.data = new org.eclipse.swt.graphics.ImageData[] { item.getImage().getImageData(200) };
                loader.save(new File(dir, file).getPath(), SWT.IMAGE_PNG);
            }
            Object data = item.getData();
            String extra = "";
            Object action = null;
            try {
                action = data == null ? null : data.getClass().getMethod("getAction").invoke(data);
            } catch (ReflectiveOperationException | RuntimeException e) {
                // none
            }
            if (action != null) {
                extra = " action=" + action.getClass().getName();
                for (Class<?> k = action.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
                    for (java.lang.reflect.Field f : k.getDeclaredFields()) {
                        if (f.getType() == String.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                            try {
                                f.setAccessible(true);
                                extra += " " + f.getName() + "=" + f.get(action);
                            } catch (ReflectiveOperationException | RuntimeException e) {
                                // skip
                            }
                        }
                    }
                }
            }
            out.println(file + " " + path + " > " + item.getText() + " | " + (data == null ? null : data.getClass().getName())
                    + extra + " | " + (data == null ? "" : ModernIcons.keys(data)));
            dumpMenu(item.getMenu(), path + " > " + item.getText(), dir, out, n, depth + 1);
        }
    }

    private static void dropDowns(Control c, File dir, PrintWriter out, int[] n) {
        if (c instanceof ToolBar bar) {
            for (ToolItem item : bar.getItems()) {
                if ((item.getStyle() & SWT.DROP_DOWN) == 0) {
                    continue;
                }
                Object data = item.getData();
                org.eclipse.swt.widgets.Menu menu = null;
                try {
                    Object action = data.getClass().getMethod("getAction").invoke(data);
                    org.eclipse.jface.action.IMenuCreator creator = ((org.eclipse.jface.action.IAction) action)
                            .getMenuCreator();
                    menu = creator.getMenu(bar);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    out.println("- drop failed " + e);
                }
                if (menu == null) {
                    // E4 tool items open their menu on SWT.Selection with detail ARROW; skip
                    out.println("- drop " + item.getToolTipText() + " | " + (data == null ? null : data.getClass().getName())
                            + " (no menu creator)");
                    continue;
                }
                dumpMenu(menu, "drop " + item.getToolTipText(), dir, out, n, 0);
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                dropDowns(child, dir, out, n);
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
