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

    static void schedule(Display display, String dir) {
        display.timerExec(12000, () -> dump(display, new File(dir)));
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
