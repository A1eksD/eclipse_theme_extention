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
        if (view.startsWith("extfile:")) {
            // extfile:<dir>|<absolute file>: opens a file outside the workspace like File > Open File
            String[] parts = view.substring(8).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(12000, () -> {
                try {
                    org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                    page.closeAllEditors(false);
                    Object store = rcall(rcall(cls("org.eclipse.core.filesystem", "org.eclipse.core.filesystem.EFS"), "getLocalFileSystem"),
                            "getStore", new File(parts[1]).toURI());
                    Class<?> storeType = cls("org.eclipse.core.filesystem", "org.eclipse.core.filesystem.IFileStore");
                    Object editor = cls("org.eclipse.ui.ide", "org.eclipse.ui.ide.IDE")
                            .getMethod("openEditorOnFileStore", org.eclipse.ui.IWorkbenchPage.class, storeType).invoke(null, page, store);
                    System.out.println("EDITOR external " + ((org.eclipse.ui.IEditorPart) editor).getSite().getId());
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                System.out.println("DEMO shown extfile");
            });
            return;
        }
        if (view.startsWith("files:")) {
            // files:<dir>|<project>/<folder>: refreshes the folder, opens its files, reveals them
            // in the Package Explorer and takes a picture of the window (file icons in tree and tabs)
            String[] parts = view.substring(6).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(12000, () -> {
                try {
                    Object root = rcall(rcall(cls("org.eclipse.core.resources", "org.eclipse.core.resources.ResourcesPlugin"),
                            "getWorkspace"), "getRoot");
                    Object folder = rcall(root, "getFolder", new org.eclipse.core.runtime.Path(parts[1]));
                    rcall(rcall(folder, "getProject"), "refreshLocal", 2, null); // DEPTH_INFINITE
                    org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                    page.setPerspective(org.eclipse.ui.PlatformUI.getWorkbench().getPerspectiveRegistry()
                            .findPerspectiveWithId("org.eclipse.jdt.ui.JavaPerspective"));
                    Class<?> ide = cls("org.eclipse.ui.ide", "org.eclipse.ui.ide.IDE");
                    Class<?> fileType = cls("org.eclipse.core.resources", "org.eclipse.core.resources.IFile");
                    Object[] members = (Object[]) rcall(folder, "members");
                    page.closeAllEditors(false);
                    String first = System.getProperty("de.devprojekte.eclipsestyle.first", "");
                    Object last = null;
                    for (Object r : members) {
                        if (fileType.isInstance(r) && !String.valueOf(rcall(r, "getName")).endsWith(".xml")) {
                            Object editor = ide.getMethod("openEditor", org.eclipse.ui.IWorkbenchPage.class, fileType, boolean.class)
                                    .invoke(null, page, r, false);
                            System.out.println("EDITOR " + rcall(r, "getName") + " " + ((org.eclipse.ui.IEditorPart) editor).getSite().getId());
                            if (String.valueOf(rcall(r, "getName")).equals(first)) {
                                last = editor;
                            }
                        }
                    }
                    if (last != null) {
                        page.activate((org.eclipse.ui.IEditorPart) last);
                    }
                    if (last == null) {
                        org.eclipse.ui.IViewPart explorer = page.showView("org.eclipse.jdt.ui.PackageExplorer");
                        ((org.eclipse.ui.part.ISetSelectionTarget) explorer)
                                .selectReveal(new org.eclipse.jface.viewers.StructuredSelection(members));
                    } else {
                        page.setPartState(page.getReference((org.eclipse.ui.IEditorPart) last), org.eclipse.ui.IWorkbenchPage.STATE_MAXIMIZED);
                        org.eclipse.ui.IEditorPart shown = (org.eclipse.ui.IEditorPart) last;
                        display.timerExec(3000, () -> {
                            Control text = shown.getAdapter(Control.class);
                            if (text instanceof org.eclipse.swt.custom.StyledText st) {
                                for (org.eclipse.swt.custom.StyleRange r : st.getStyleRanges()) {
                                    if (r.start > 6000) {
                                        break;
                                    }
                                    org.eclipse.swt.graphics.RGB c = r.foreground == null ? null : r.foreground.getRGB();
                                    System.out.println("STYLE '" + st.getText(r.start, r.start + r.length - 1).replace("\n", "\\n") + "' "
                                            + (c == null ? "default" : String.format("#%02x%02x%02x", c.red, c.green, c.blue))
                                            + ((r.fontStyle & SWT.ITALIC) != 0 ? " italic" : ""));
                                }
                            }
                        });
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                display.timerExec(4000, () -> {
                    Shell shell = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                    shotTo(shell, new File(d, "f.png").getPath());
                    tabColors(shell);
                    System.out.println("DEMO shown files");
                });
            });
            return;
        }
        if (view.startsWith("stddlg:")) {
            // stddlg:<dir>: JFace standard dialogs (message with "remember" box, question, input,
            // error with details, list selection), checked for cut-off text
            File d = new File(view.substring(7));
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try (PrintWriter out = new PrintWriter(new java.io.FileWriter(new File(d, "old.txt")))) {
                    Shell parent = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                    String text = "Open the Java perspective?\n\nThis perspective is designed to support Java development. It offers a Package Explorer, a Type Hierarchy, and Java-specific navigation actions.";
                    java.util.List<org.eclipse.jface.window.Window> dialogs = new java.util.ArrayList<>();
                    dialogs.add(new org.eclipse.jface.dialogs.MessageDialogWithToggle(parent, "Open Associated Perspective?", null, text,
                            org.eclipse.jface.dialogs.MessageDialog.QUESTION, new String[] { "Open Perspective", "No" }, 0,
                            "Remember my decision", true));
                    dialogs.add(new org.eclipse.jface.dialogs.MessageDialog(parent, "Confirm Delete", null,
                            "Are you sure you want to delete project 'abc' from the workspace?", org.eclipse.jface.dialogs.MessageDialog.CONFIRM,
                            0, "Delete", "Cancel"));
                    dialogs.add(new org.eclipse.jface.dialogs.MessageDialog(parent, "Save Resource", null,
                            "'Main.java' has been modified. Save changes?", org.eclipse.jface.dialogs.MessageDialog.QUESTION_WITH_CANCEL,
                            0, "Save", "Don't Save", "Cancel"));
                    dialogs.add(new org.eclipse.jface.dialogs.InputDialog(parent, "Rename Resource", "New name:", "Main.java", null));
                    dialogs.add(new org.eclipse.jface.dialogs.ErrorDialog(parent, "Problem Occurred", "Building workspace has encountered a problem.",
                            new org.eclipse.core.runtime.MultiStatus("x", 0, new org.eclipse.core.runtime.IStatus[] {
                                    new org.eclipse.core.runtime.Status(org.eclipse.core.runtime.IStatus.ERROR, "x", "Errors occurred during the build.") },
                                    "Errors running builder 'Java Builder' on project 'abc'.", null),
                            org.eclipse.core.runtime.IStatus.ERROR));
                    dialogs.add(new org.eclipse.ui.dialogs.ListSelectionDialog(parent, new String[] { "abc", "dbgtest" },
                            org.eclipse.jface.viewers.ArrayContentProvider.getInstance(), new org.eclipse.jface.viewers.LabelProvider(),
                            "Select the projects to close:"));
                    dialogs.add(new org.eclipse.jface.dialogs.MessageDialogWithToggle(parent, "Confirm Exit", null, "Exit Eclipse IDE?",
                            org.eclipse.jface.dialogs.MessageDialog.QUESTION, new String[] { "Exit", "Cancel" }, 0,
                            "Always exit without prompt", false));
                    for (int i = 0; i < dialogs.size(); i++) {
                        org.eclipse.jface.window.Window dialog = dialogs.get(i);
                        dialog.setBlockOnOpen(false);
                        dialog.open();
                        if (dialog instanceof org.eclipse.jface.dialogs.ErrorDialog err) {
                            java.lang.reflect.Method toggle = org.eclipse.jface.dialogs.ErrorDialog.class.getDeclaredMethod("toggleDetailsArea");
                            toggle.setAccessible(true);
                            toggle.invoke(err);
                        }
                        long until = System.currentTimeMillis() + 1500;
                        while (System.currentTimeMillis() < until) {
                            if (!display.readAndDispatch()) {
                                Thread.sleep(20);
                            }
                        }
                        Shell shell = dialog.getShell();
                        out.println("= " + i + " " + shell.getText() + " " + shell.getBounds());
                        clips(shell, "std " + shell.getText(), out);
                        shotTo(shell, new File(d, String.format("t%02d.png", i)).getPath());
                        if (Boolean.getBoolean("de.devprojekte.eclipsestyle.hold")) {
                            System.out.println("HOLD " + i + " " + shell.getBounds());
                            long hold = System.currentTimeMillis() + 4000;
                            while (System.currentTimeMillis() < hold) {
                                if (!display.readAndDispatch()) {
                                    Thread.sleep(20);
                                }
                            }
                        }
                        dialog.close();
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                System.out.println("DEMO shown stddlg");
            });
            return;
        }
        if (view.startsWith("debug:")) {
            // debug:<dir>: Java project dbgtest (on disk already) in the workspace, a breakpoint in
            // Main, a debug launch; once suspended the debug views are listed and shot.
            File d = new File(view.substring(6));
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                    Object ws = rcall(cls("org.eclipse.core.resources", "org.eclipse.core.resources.ResourcesPlugin"), "getWorkspace");
                    Object project = rcall(rcall(ws, "getRoot"), "getProject", "dbgtest");
                    if (!(Boolean) rcall(project, "exists")) {
                        rcall(project, "create", (Object) null);
                    }
                    rcall(project, "open", (Object) null);
                    rcall(project, "build", 6, null); // full build
                    Object file = rcall(project, "getFile", "src/Main.java");
                    rcall(cls("org.eclipse.jdt.debug", "org.eclipse.jdt.debug.core.JDIDebugModel"), "createLineBreakpoint",
                            file, "Main", 10, -1, -1, 0, true, null);
                    Object debug = rcall(cls("org.eclipse.debug.core", "org.eclipse.debug.core.DebugPlugin"), "getDefault");
                    Object expressions = rcall(debug, "getExpressionManager");
                    rcall(expressions, "addExpression", rcall(expressions, "newWatchExpression", "count * 2"));
                    Object manager = rcall(debug, "getLaunchManager");
                    Object type = rcall(manager, "getLaunchConfigurationType", "org.eclipse.jdt.launching.localJavaApplication");
                    Object config = rcall(type, "newInstance", null, "dbgtest");
                    rcall(config, "setAttribute", "org.eclipse.jdt.launching.PROJECT_ATTR", "dbgtest");
                    rcall(config, "setAttribute", "org.eclipse.jdt.launching.MAIN_TYPE", "Main");
                    Object launch = rcall(config, "launch", "debug", null);
                    debugViews(display, launch, 0, d, out, new int[] { 0 });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.startsWith("wizdeep:")) {
            // wizdeep:<dir>|wizardId:pages,...: opens each new wizard and walks <pages> pages with Next
            String[] parts = view.substring(8).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                    wizDeep(display, parts[1].split(","), 0, d, out, new int[] { 0 });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.startsWith("props:")) {
            // props:<dir>|<project>: every property page of a project on its own
            String[] parts = view.substring(6).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                    Object root = org.eclipse.core.runtime.Platform.getBundle("org.eclipse.core.resources")
                            .loadClass("org.eclipse.core.resources.ResourcesPlugin").getMethod("getWorkspace").invoke(null);
                    root = root.getClass().getMethod("getRoot").invoke(root);
                    Object project = root.getClass().getMethod("getProject", String.class).invoke(root, parts[1]);
                    org.eclipse.core.runtime.IAdaptable element = (org.eclipse.core.runtime.IAdaptable) project;
                    Shell parent = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                    org.eclipse.jface.preference.PreferenceDialog all = org.eclipse.ui.dialogs.PreferencesUtil
                            .createPropertyDialogOn(parent, element, null, null, null);
                    java.util.List<String> ids = new java.util.ArrayList<>();
                    for (org.eclipse.jface.preference.IPreferenceNode node : all.getPreferenceManager()
                            .getElements(org.eclipse.jface.preference.PreferenceManager.PRE_ORDER)) {
                        ids.add(node.getId());
                    }
                    all.close();
                    out.println("pages " + ids.size());
                    propPages(display, parent, element, ids, 0, d, out, new int[] { 0 });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.equals("newproj")) {
            // newproj: File > New > Project..., then opens every category of its tree (crash test)
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(9000, () -> {
                display.timerExec(3000, () -> {
                    for (Shell s : display.getShells()) {
                        System.out.println("DEMO shell '" + s.getText() + "'");
                        expandAll(s);
                    }
                    System.out.println("DEMO shown newproj");
                    for (int k = 1; k <= 20; k++) { // redraw and resize the dialog again and again
                        int step = k;
                        display.timerExec(300 * k, () -> {
                            for (Shell s : display.getShells()) {
                                if (s.getText().startsWith("New")) {
                                    org.eclipse.swt.graphics.Point size = s.getSize();
                                    s.setSize(size.x + (step % 2 == 0 ? 7 : -7), size.y);
                                    s.redraw(0, 0, size.x, size.y, true);
                                    s.update();
                                }
                            }
                            if (step == 20) {
                                System.out.println("DEMO newproj survived");
                            }
                        });
                    }
                });
                try {
                    Object action = org.eclipse.core.runtime.Platform.getBundle("org.eclipse.ui.ide")
                            .loadClass("org.eclipse.ui.actions.NewProjectAction")
                            .getConstructor(org.eclipse.ui.IWorkbenchWindow.class)
                            .newInstance(org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow());
                    ((org.eclipse.jface.action.IAction) action).run();
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    System.out.println("DEMO newproj failed " + ex);
                }
            });
            return;
        }
        if (view.startsWith("newwiz:")) {
            // newwiz:<dir>: New dialog with all categories open, then the first page of every
            // project wizard; lists all images that are still Eclipse's own.
            File d = new File(view.substring(7));
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                java.util.Set<Shell> before = new java.util.HashSet<>(java.util.Arrays.asList(display.getShells()));
                display.timerExec(3000, () -> {
                    for (Shell sh : display.getShells()) {
                        if (!before.contains(sh) && sh.isVisible()) {
                            try {
                                newWizard(display, sh, d);
                            } catch (Exception ex) {
                                ex.printStackTrace();
                            }
                            return;
                        }
                    }
                    System.out.println("DEMO shown (no dialog)");
                });
                try {
                    org.eclipse.ui.PlatformUI.getWorkbench().getService(org.eclipse.ui.handlers.IHandlerService.class)
                            .executeCommand("org.eclipse.ui.newWizard", null);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.startsWith("prefs:")) {
            // prefs:<dir>: opens every preference page on its own, lists its links and old images.
            File d = new File(view.substring(6));
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                    java.util.List<org.eclipse.jface.preference.IPreferenceNode> nodes = org.eclipse.ui.PlatformUI.getWorkbench()
                            .getPreferenceManager().getElements(org.eclipse.jface.preference.PreferenceManager.PRE_ORDER);
                    String only = System.getProperty("de.devprojekte.eclipsestyle.pages");
                    if (only != null) { // only the pages whose id contains one of these words
                        nodes = nodes.stream().filter(node -> java.util.Arrays.stream(only.split(","))
                                .anyMatch(w -> node.getId().toLowerCase().contains(w))).toList();
                    }
                    prefPages(display, nodes, 0, d, out, new int[] { 0 });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.startsWith("move:")) {
            // move:<command>: opens the dialog, then moves it (as a drag does) and resizes it,
            // so the shell script can capture the screen meanwhile.
            String command = view.substring(5);
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                java.util.Set<Shell> before = new java.util.HashSet<>(java.util.Arrays.asList(display.getShells()));
                display.timerExec(3000, () -> {
                    for (Shell sh : display.getShells()) {
                        if (!before.contains(sh) && sh.isVisible()) {
                            moveSteps(sh, 0);
                            return;
                        }
                    }
                    System.out.println("DEMO shown (no dialog)");
                });
                try {
                    org.eclipse.ui.PlatformUI.getWorkbench().getService(org.eclipse.ui.handlers.IHandlerService.class)
                            .executeCommand(command, null);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.startsWith("dlgold:")) {
            // dlgold:<dir>|cmd,cmd,...: opens each dialog, lists its images that are still Eclipse's
            // own (tabs, toolbars, buttons, labels, first rows), prints it and closes it.
            String[] parts = view.substring(7).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                    dlgOld(display, parts[1].split(","), 0, d, out, new int[] { 0 });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            });
            return;
        }
        if (view.startsWith("sqlpersp:")) {
            // sqlpersp:<dir>|<project>/<folder>/<file.sql>: Database Development perspective with the file
            String[] parts = view.substring(9).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(12000, () -> {
                try {
                    org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                    page.setPerspective(org.eclipse.ui.PlatformUI.getWorkbench().getPerspectiveRegistry()
                            .findPerspectiveWithId("org.eclipse.datatools.sqltools.sqleditor.perspectives.EditorPerspective"));
                    page.resetPerspective();
                    Object root = rcall(rcall(cls("org.eclipse.core.resources", "org.eclipse.core.resources.ResourcesPlugin"),
                            "getWorkspace"), "getRoot");
                    Object file = rcall(root, "getFile", new org.eclipse.core.runtime.Path(parts[1]));
                    rcall(rcall(file, "getProject"), "refreshLocal", 2, null);
                    page.closeAllEditors(false);
                    Object editor = cls("org.eclipse.ui.ide", "org.eclipse.ui.ide.IDE")
                            .getMethod("openEditor", org.eclipse.ui.IWorkbenchPage.class,
                                    cls("org.eclipse.core.resources", "org.eclipse.core.resources.IFile"), boolean.class)
                            .invoke(null, page, file, true);
                    System.out.println("EDITOR " + ((org.eclipse.ui.IEditorPart) editor).getSite().getId());
                    page.showView("org.eclipse.datatools.sqltools.result.resultView");
                    display.timerExec(5000, () -> {
                        Shell shell = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                        ModernIcons.scanNow(shell);
                        shotTo(shell, new File(d, "p.png").getPath());
                        Control text = ((org.eclipse.ui.IEditorPart) editor).getAdapter(Control.class);
                        if (text instanceof org.eclipse.swt.custom.StyledText st) {
                            for (org.eclipse.swt.custom.StyleRange r : st.getStyleRanges()) {
                                org.eclipse.swt.graphics.RGB c = r.foreground == null ? null : r.foreground.getRGB();
                                System.out.println("STYLE '" + st.getText(r.start, r.start + r.length - 1).replace("\n", "\\n") + "' " + c + " " + r.fontStyle);
                            }
                            System.out.println("STYLE base " + st.getForeground().getRGB() + " on " + st.getBackground().getRGB());
                        }
                        tree(shell, 0);
                        try {
                            PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                            int[] n = { 0 };
                            oldControls(shell, "window", d, out, n);
                            if (text != null && text.getMenu() != null) {
                                oldMenu(text.getMenu(), "sql editor menu", d, out, n, 0);
                            }
                            for (org.eclipse.ui.IViewReference ref : page.getViewReferences()) {
                                org.eclipse.swt.custom.CTabFolder stack = stackOf(shell, ref.getId());
                                if (stack != null) {
                                    contextMenus(stack, "view " + ref.getId(), d, out, n);
                                }
                            }
                            out.close();
                        } catch (Exception | LinkageError ex) {
                            ex.printStackTrace();
                        }
                        System.out.println("DEMO shown files");
                    });
                } catch (Exception ex) {
                    ex.printStackTrace();
                    System.out.println("DEMO shown files");
                }
            });
            return;
        }
        if (view.startsWith("views:")) {
            // views:<dir>[|from|to]: opens every registered view in turn and lists the images that
            // are still Eclipse's own (tab, toolbar, view menu, context menu), then the main menus.
            String[] parts = view.substring(6).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(10000, () -> System.out.println("DEMO restored"));
            display.timerExec(12000, () -> {
                try {
                    PrintWriter out = new PrintWriter(new File(d, "old.txt"), "UTF-8");
                    org.eclipse.ui.views.IViewDescriptor[] all = org.eclipse.ui.PlatformUI.getWorkbench().getViewRegistry()
                            .getViews();
                    String only = System.getProperty("de.devprojekte.eclipsestyle.viewfilter");
                    if (only != null) {
                        all = java.util.Arrays.stream(all).filter(v -> v.getId().contains(only))
                                .toArray(org.eclipse.ui.views.IViewDescriptor[]::new);
                    }
                    int from = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
                    int to = parts.length > 2 ? Math.min(all.length, Integer.parseInt(parts[2])) : all.length;
                    out.println("views " + all.length);
                    sweepViews(display, all, from, to, d, out, new int[] { 0 });
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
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
        if (view.startsWith("viewtree:")) {
            // viewtree:<dir>|<view id>: opens a view, prints its control tree (class, border,
            // bounds, tab renderer) and takes a picture of the window
            String[] parts = view.substring(9).split("\\|");
            File d = new File(parts[0]);
            d.mkdirs();
            display.timerExec(12000, () -> {
                try {
                    org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
                    org.eclipse.ui.IViewPart part = page.showView(parts[1]);
                    page.setPartState(page.getReference(part), org.eclipse.ui.IWorkbenchPage.STATE_MAXIMIZED);
                    display.timerExec(3000, () -> {
                        Control top = part.getAdapter(Control.class);
                        Control c = top;
                        if (c == null) {
                            try {
                                Object widget = rcall(rcall(part.getSite(), "getModel"), "getWidget");
                                c = widget instanceof Control w ? w : null;
                            } catch (Exception ex) {
                                c = null;
                            }
                        }
                        Control from = c;
                        for (int i = 0; i < 4 && from != null && from.getParent() != null; i++) {
                            from = from.getParent();
                        }
                        tree(from, 0);
                        Shell shell = page.getWorkbenchWindow().getShell();
                        shotTo(shell, new File(d, "v.png").getPath());
                        System.out.println("DEMO shown viewtree");
                    });
                } catch (Exception ex) {
                    ex.printStackTrace();
                    System.out.println("DEMO shown viewtree");
                }
            });
            return;
        }
        if (view.equals("menubar")) {
            // menubar: fills the menus of the menu bar (as opening them would) and prints the
            // brightness of each entry's icon: light icons belong on dark menus and vice versa
            display.timerExec(14000, () -> {
                Shell shell = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                org.eclipse.swt.widgets.Menu bar = shell.getMenuBar();
                for (org.eclipse.swt.widgets.MenuItem top : bar.getItems()) {
                    org.eclipse.swt.widgets.Menu menu = top.getMenu();
                    if (menu == null) {
                        continue;
                    }
                    menu.notifyListeners(SWT.Show, new org.eclipse.swt.widgets.Event());
                    for (org.eclipse.swt.widgets.MenuItem item : menu.getItems()) {
                        Image image = item.getImage();
                        if (image == null) {
                            continue;
                        }
                        org.eclipse.swt.graphics.ImageData data = image.getImageData(100);
                        long sum = 0;
                        int count = 0;
                        for (int y = 0; y < data.height; y++) {
                            for (int x = 0; x < data.width; x++) {
                                if (data.getAlpha(x, y) > 128) {
                                    org.eclipse.swt.graphics.RGB c = data.palette.getRGB(data.getPixel(x, y));
                                    sum += (c.red * 299 + c.green * 587 + c.blue * 114) / 1000;
                                    count++;
                                }
                            }
                        }
                        System.out.println("MENUICON " + top.getText().replace("&", "") + " > " + item.getText().replace("&", "").split("\t")[0]
                                + " lum=" + (count == 0 ? -1 : sum / count));
                    }
                    menu.notifyListeners(SWT.Hide, new org.eclipse.swt.widgets.Event());
                }
                System.out.println("DEMO shown menubar");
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
            print(shell, gc, image);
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
            print(shell, gc, image);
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

    private static org.eclipse.swt.widgets.Tree firstTree(Control c) {
        if (c instanceof org.eclipse.swt.widgets.Tree t && t.isVisible()) {
            return t;
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                org.eclipse.swt.widgets.Tree t = firstTree(child);
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    private static org.eclipse.swt.widgets.Button button(Control c, String label) {
        if (c instanceof org.eclipse.swt.widgets.Button b && b.getText().replace("&", "").contains(label)) {
            return b;
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                org.eclipse.swt.widgets.Button b = button(child, label);
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }

    private static void expandAll(org.eclipse.swt.widgets.Tree tree, org.eclipse.swt.widgets.TreeItem[] items, int depth) {
        for (org.eclipse.swt.widgets.TreeItem item : items) {
            if (item.getItemCount() > 0 && depth < 3) {
                org.eclipse.swt.widgets.Event e = new org.eclipse.swt.widgets.Event();
                e.item = item;
                tree.notifyListeners(SWT.Expand, e);
                item.setExpanded(true);
                expandAll(tree, item.getItems(), depth + 1);
            }
        }
    }

    private static void rowsDeep(org.eclipse.swt.widgets.TreeItem[] items, String where, File dir, PrintWriter out, int[] n,
            java.util.List<org.eclipse.swt.widgets.TreeItem> projects) {
        for (org.eclipse.swt.widgets.TreeItem item : items) {
            old(item.getImage(), where + " row " + item.getText(), item.getData(), dir, out, n);
            if (item.getItemCount() == 0 && item.getText().contains("Project")) {
                projects.add(item);
            }
            rowsDeep(item.getItems(), where + " > " + item.getText(), dir, out, n, projects);
        }
    }

    private static void newWizard(Display display, Shell shell, File dir) throws Exception {
        PrintWriter out = new PrintWriter(new File(dir, "old.txt"), "UTF-8");
        int[] n = { 0 };
        org.eclipse.swt.widgets.Tree tree = firstTree(shell);
        expandAll(tree, tree.getItems(), 0);
        display.timerExec(800, () -> expandAll(tree, tree.getItems(), 0));
        display.timerExec(2000, () -> {
            ModernIcons.scanNow(shell);
            display.timerExec(800, () -> {
                java.util.List<org.eclipse.swt.widgets.TreeItem> projects = new java.util.ArrayList<>();
                rowsDeep(tree.getItems(), "new", dir, out, n, projects);
                oldControls(shell, "new", dir, out, n);
                shotTo(shell, new File(dir, "w00.png").getPath());
                out.println("= tree, " + projects.size() + " project wizards");
                out.flush();
                wizardPages(display, shell, tree, projects, 0, dir, out, n);
            });
        });
    }

    private static void wizardPages(Display display, Shell shell, org.eclipse.swt.widgets.Tree tree,
            java.util.List<org.eclipse.swt.widgets.TreeItem> projects, int i, File dir, PrintWriter out, int[] n) {
        if (i >= projects.size() || shell.isDisposed()) {
            out.close();
            if (!shell.isDisposed()) {
                shell.close();
            }
            System.out.println("DEMO shown newwiz");
            return;
        }
        org.eclipse.swt.widgets.TreeItem item = projects.get(i);
        String name = item.isDisposed() ? "?" : item.getText();
        try {
            tree.setSelection(item);
            org.eclipse.swt.widgets.Event e = new org.eclipse.swt.widgets.Event();
            e.item = item;
            tree.notifyListeners(SWT.Selection, e);
            org.eclipse.swt.widgets.Button next = button(shell, "Next");
            if (next == null || !next.isEnabled()) {
                out.println("- no next for " + name);
                wizardPages(display, shell, tree, projects, i + 1, dir, out, n);
                return;
            }
            next.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
        } catch (RuntimeException ex) {
            out.println("- failed " + name + " " + ex);
            wizardPages(display, shell, tree, projects, i + 1, dir, out, n);
            return;
        }
        display.timerExec(2500, () -> {
            if (shell.isDisposed()) {
                return;
            }
            ModernIcons.scanNow(shell);
            display.timerExec(700, () -> {
                if (shell.isDisposed()) {
                    return;
                }
                oldControls(shell, "wiz " + name, dir, out, n);
                oldRows(shell, "wiz " + name, dir, out, n);
                clips(shell, "wiz " + name, out);
                shotTo(shell, new File(dir, String.format("w%02d.png", i + 1)).getPath());
                out.println("= " + (i + 1) + " " + name + " | " + shell.getText());
                out.flush();
                org.eclipse.swt.widgets.Button back = button(shell, "Back");
                if (back != null && back.isEnabled()) {
                    back.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                }
                display.timerExec(1200, () -> wizardPages(display, shell, tree, projects, i + 1, dir, out, n));
            });
        });
    }

    private static void wizDeep(Display display, String[] specs, int i, File dir, PrintWriter out, int[] n) {
        if (i >= specs.length) {
            out.close();
            System.out.println("DEMO shown wizdeep");
            return;
        }
        String id = specs[i].split(":")[0];
        int pages = Integer.parseInt(specs[i].split(":")[1]);
        org.eclipse.jface.wizard.WizardDialog dialog;
        try {
            org.eclipse.ui.wizards.IWizardDescriptor desc = org.eclipse.ui.PlatformUI.getWorkbench()
                    .getNewWizardRegistry().findWizard(id);
            org.eclipse.ui.IWorkbenchWizard wizard = desc.createWizard();
            wizard.init(org.eclipse.ui.PlatformUI.getWorkbench(), org.eclipse.jface.viewers.StructuredSelection.EMPTY);
            dialog = new org.eclipse.jface.wizard.WizardDialog(
                    org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), wizard);
            dialog.setBlockOnOpen(false);
            dialog.open();
        } catch (Exception | LinkageError ex) {
            out.println("- wizard failed " + id + " " + ex);
            wizDeep(display, specs, i + 1, dir, out, n);
            return;
        }
        wizStep(display, dialog, id, 0, pages, specs, i, dir, out, n);
    }

    private static void wizStep(Display display, org.eclipse.jface.wizard.WizardDialog dialog, String id, int page,
            int pages, String[] specs, int i, File dir, PrintWriter out, int[] n) {
        display.timerExec(2500, () -> {
            Shell shell = dialog.getShell();
            if (shell == null || shell.isDisposed()) {
                wizDeep(display, specs, i + 1, dir, out, n);
                return;
            }
            ModernIcons.scanNow(shell);
            display.timerExec(700, () -> {
                if (shell.isDisposed()) {
                    wizDeep(display, specs, i + 1, dir, out, n);
                    return;
                }
                String name = id.substring(id.lastIndexOf('.') + 1) + "#" + page;
                out.println("= " + name + " | " + dialog.getCurrentPage().getName());
                oldControls(shell, "wiz " + name, dir, out, n);
                oldRows(shell, "wiz " + name, dir, out, n);
                clips(shell, "wiz " + name, out);
                shotTo(shell, new File(dir, String.format("x%02d-%d.png", i, page)).getPath());
                out.flush();
                org.eclipse.swt.widgets.Button next = button(shell, "Next");
                if (page + 1 < pages && next != null && !next.isEnabled()) {
                    fillName(shell); // a name so that Next opens (nothing is created without Finish)
                }
                org.eclipse.swt.widgets.Button simple = button(shell, "simple project");
                if (simple != null && !simple.getSelection()) { // Maven: no archetype page (would go online)
                    simple.setSelection(true);
                    simple.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                }
                if (page + 1 < pages && next != null && next.isEnabled()) {
                    next.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                    wizStep(display, dialog, id, page + 1, pages, specs, i, dir, out, n);
                } else {
                    org.eclipse.swt.widgets.Button cancel = button(shell, "Cancel");
                    if (cancel != null) { // lets the wizard remove what it prepared (JDT: the new project)
                        cancel.notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
                    }
                    if (!shell.isDisposed()) {
                        dialog.close();
                    }
                    display.timerExec(500, () -> wizDeep(display, specs, i + 1, dir, out, n));
                }
            });
        });
    }

    private static final String[] DEBUG_VIEWS = { "org.eclipse.debug.ui.DebugView", "org.eclipse.debug.ui.VariableView",
            "org.eclipse.debug.ui.BreakpointView", "org.eclipse.debug.ui.ExpressionView", "org.eclipse.ui.console.ConsoleView",
            "org.eclipse.jdt.debug.ui.DisplayView" };

    /** Waits for the launch to stop at the breakpoint (up to 20 s), then lists the debug views. */
    private static void debugViews(Display display, Object launch, int tries, File dir, PrintWriter out, int[] n) {
        boolean suspended = false;
        try {
            Object target = rcall(launch, "getDebugTarget");
            if (target != null) {
                for (Object thread : (Object[]) rcall(target, "getThreads")) {
                    suspended |= (Boolean) rcall(thread, "isSuspended");
                }
            }
        } catch (Exception ex) {
            out.println("- launch " + ex);
        }
        if (!suspended && tries < 40) {
            display.timerExec(500, () -> debugViews(display, launch, tries + 1, dir, out, n));
            return;
        }
        out.println("suspended " + suspended);
        debugView(display, launch, 0, dir, out, n);
    }

    private static void debugView(Display display, Object launch, int i, File dir, PrintWriter out, int[] n) {
        if (i >= DEBUG_VIEWS.length) {
            try {
                rcall(launch, "terminate");
            } catch (Exception ex) {
                // ends with Eclipse
            }
            Shell main = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
            ModernIcons.scanNow(main);
            out.println("= dbg main window");
            oldControls(main, "dbg main", dir, out, n);
            out.close();
            System.out.println("DEMO shown debug");
            return;
        }
        String id = DEBUG_VIEWS[i];
        try {
            org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            org.eclipse.ui.IViewPart part = page.showView(id);
            if (id.endsWith("DebugView") || id.endsWith("VariableView")) {
                display.timerExec(1500, () -> expandViewTree(part));
            }
        } catch (Exception ex) {
            out.println("- view " + id + " " + ex);
        }
        display.timerExec(3000, () -> {
            try {
                Shell shell = org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
                org.eclipse.swt.custom.CTabFolder stack = stackOf(shell, id);
                if (stack != null) {
                    ModernIcons.scanNow(stack);
                    String where = "dbg " + id.substring(id.lastIndexOf('.') + 1);
                    out.println("= " + where);
                    oldControls(stack, where, dir, out, n);
                    oldRows(stack, where, dir, out, n);
                }
                shotTo(shell, new File(dir, String.format("g%02d.png", i)).getPath());
                out.flush();
            } catch (Exception ex) {
                out.println("- dump " + id + " " + ex);
            }
            debugView(display, launch, i + 1, dir, out, n);
        });
    }

    private static void expandViewTree(org.eclipse.ui.IViewPart part) {
        Object viewer = part.getAdapter(org.eclipse.jface.viewers.Viewer.class);
        if (viewer == null) {
            try {
                viewer = rcall(part, "getViewer");
            } catch (Exception ex) {
                return;
            }
        }
        if (viewer instanceof org.eclipse.jface.viewers.AbstractTreeViewer tree) {
            tree.expandToLevel(3);
        }
    }

    private static Class<?> cls(String bundle, String name) throws ClassNotFoundException {
        return org.eclipse.core.runtime.Platform.getBundle(bundle).loadClass(name);
    }

    /** Calls a public method by name and number of arguments (static when target is a Class). */
    private static Object rcall(Object target, String name, Object... args) throws Exception {
        Class<?> c = target instanceof Class<?> k ? k : target.getClass();
        for (java.lang.reflect.Method m : c.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) {
                Class<?>[] types = m.getParameterTypes();
                boolean fits = true;
                for (int k = 0; k < types.length && fits; k++) {
                    fits = args[k] == null ? !types[k].isPrimitive() : box(types[k]).isInstance(args[k]);
                }
                if (fits) {
                    m.setAccessible(true);
                    return m.invoke(target instanceof Class<?> ? null : target, args);
                }
            }
        }
        throw new NoSuchMethodException(c.getName() + "." + name + "/" + args.length);
    }

    private static Class<?> box(Class<?> t) {
        return t == int.class ? Integer.class : t == boolean.class ? Boolean.class : t == long.class ? Long.class : t;
    }

    /**
     * Texts that are cut off: a label, button or link smaller than it needs (by height; by width
     * only for buttons), or a control that reaches past the bottom of its parent.
     */
    static void clips(Control c, String where, PrintWriter out) {
        if (!c.isVisible()) {
            return;
        }
        String text = c instanceof org.eclipse.swt.widgets.Button b ? b.getText()
                : c instanceof org.eclipse.swt.widgets.Label l ? l.getText()
                : c instanceof org.eclipse.swt.widgets.Link l ? l.getText()
                : c instanceof org.eclipse.swt.custom.CLabel l ? l.getText() : null;
        org.eclipse.swt.graphics.Rectangle b = c.getBounds();
        if (text != null && !text.isBlank() && b.width > 0 && b.height > 0) {
            boolean wrap = (c.getStyle() & SWT.WRAP) != 0 || c instanceof org.eclipse.swt.widgets.Link;
            org.eclipse.swt.graphics.Point want = c.computeSize(wrap ? b.width : SWT.DEFAULT, SWT.DEFAULT);
            boolean low = b.height < want.y - 1;
            boolean narrow = c instanceof org.eclipse.swt.widgets.Button && b.width < want.x - 2;
            if (low || narrow) {
                out.println("CLIP " + where + " " + c.getClass().getSimpleName() + " '" + text.replace("\n", " ").trim()
                        + "' is " + b.width + "x" + b.height + " needs " + want.x + "x" + want.y);
            }
        }
        Composite parent = c.getParent();
        if (parent != null && !(parent instanceof org.eclipse.swt.custom.ScrolledComposite) && !(c instanceof Shell)
                && text != null && !text.isBlank()) {
            org.eclipse.swt.graphics.Rectangle area = parent.getClientArea();
            if (b.y < area.height && b.y + b.height > area.height + 1) {
                out.println("CLIP " + where + " " + c.getClass().getSimpleName() + " '" + text.replace("\n", " ").trim()
                        + "' ends at " + (b.y + b.height) + " in a parent of " + area.height);
            }
        }
        if (c instanceof Composite k && !(c instanceof org.eclipse.swt.widgets.Table)
                && !(c instanceof org.eclipse.swt.widgets.Tree)) {
            for (Control child : k.getChildren()) {
                clips(child, where, out);
            }
        }
    }

    static void tree(Control c, int depth) {
        if (c == null || depth > 24) {
            return;
        }
        String extra = "";
        if (c instanceof org.eclipse.swt.custom.CTabFolder f) {
            extra = " renderer=" + f.getRenderer().getClass().getSimpleName() + " borderVisible=" + f.getBorderVisible()
                    + " css=" + f.getData("org.eclipse.e4.ui.css.CssClassName") + " model=" + (f.getData("modelElement") != null)
                    + " items=" + java.util.Arrays.stream(f.getItems()).map(i -> i.getText()).toList();
        }
        if (c instanceof org.eclipse.swt.custom.ViewForm v) {
            extra = " viewform";
        }
        if (c instanceof org.eclipse.swt.widgets.Text t) {
            extra = " text='" + t.getMessage() + "'";
        }
        if (c instanceof org.eclipse.swt.widgets.Label l) {
            extra = " text='" + l.getText() + "' pref=" + l.computeSize(-1, -1) + " bg=" + l.getBackground().getRGB();
        }
        if (c.getLayoutData() != null) {
            extra += " data=" + c.getLayoutData();
        }
        if (c instanceof Composite k && k.getLayout() != null) {
            extra += " layout=" + k.getLayout();
        }
        System.out.println("TREE " + "  ".repeat(depth) + c.getClass().getName() + " " + c.getBounds()
                + ((c.getStyle() & SWT.BORDER) != 0 ? " BORDER" : "") + extra);
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                tree(child, depth + 1);
            }
        }
    }

    /** Prints every CTabItem with the strongest color of its image (which icon it shows). */
    static void tabColors(Control c) {
        if (c instanceof org.eclipse.swt.custom.CTabFolder f) {
            for (org.eclipse.swt.custom.CTabItem item : f.getItems()) {
                Image image = item.getImage();
                String color = "none";
                if (image != null) {
                    org.eclipse.swt.graphics.ImageData data = image.getImageData(200);
                    int best = -1;
                    for (int y = 0; y < data.height; y++) {
                        for (int x = 0; x < data.width; x++) {
                            if (data.getAlpha(x, y) < 200) {
                                continue;
                            }
                            org.eclipse.swt.graphics.RGB rgb = data.palette.getRGB(data.getPixel(x, y));
                            int sat = Math.max(rgb.red, Math.max(rgb.green, rgb.blue)) - Math.min(rgb.red, Math.min(rgb.green, rgb.blue));
                            if (sat > best) {
                                best = sat;
                                color = String.format("#%02x%02x%02x", rgb.red, rgb.green, rgb.blue);
                            }
                        }
                    }
                }
                System.out.println("TAB '" + item.getText() + "' " + color + " art=" + FolderIcons.artFor(item.getText()));
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                tabColors(child);
            }
        }
    }

    /** Prints bounds, preferred size and font of a control tree (clipping check). */
    static void sizes(Control c, int depth) {
        org.eclipse.swt.graphics.Point want = c.computeSize(SWT.DEFAULT, SWT.DEFAULT);
        System.out.println("SIZE " + "  ".repeat(depth) + c.getClass().getSimpleName() + " " + c.getBounds() + " want=" + want
                + " font=" + c.getFont().getFontData()[0].getName() + "/" + c.getFont().getFontData()[0].getHeight()
                + (c instanceof org.eclipse.swt.widgets.Button b ? " '" + b.getText() + "'" : "")
                + (c instanceof org.eclipse.swt.widgets.Label l ? " '" + l.getText().replace("\n", " ").substring(0, Math.min(20, l.getText().length())) + "'" : ""));
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                sizes(child, depth + 1);
            }
        }
    }

    private static boolean fillName(Control c) {
        if (c instanceof org.eclipse.swt.widgets.Text t && t.isVisible() && t.getEditable() && t.getText().isEmpty()) {
            t.setText("themetest");
            return true;
        }
        if (c instanceof org.eclipse.swt.widgets.Composite comp) {
            for (Control child : comp.getChildren()) {
                if (fillName(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void propPages(Display display, Shell parent, org.eclipse.core.runtime.IAdaptable element,
            java.util.List<String> ids, int i, File dir, PrintWriter out, int[] n) {
        if (i >= ids.size()) {
            out.close();
            System.out.println("DEMO shown props");
            return;
        }
        String id = ids.get(i);
        org.eclipse.jface.preference.PreferenceDialog dialog = null;
        try {
            dialog = org.eclipse.ui.dialogs.PreferencesUtil.createPropertyDialogOn(parent, element, id, new String[] { id }, null);
            dialog.setBlockOnOpen(false);
            dialog.open();
        } catch (RuntimeException ex) {
            out.println("- page failed " + id + " " + ex);
        }
        org.eclipse.jface.preference.PreferenceDialog shown = dialog;
        display.timerExec(900, () -> {
            if (shown != null && shown.getShell() != null && !shown.getShell().isDisposed()) {
                ModernIcons.scanNow(shown.getShell());
                display.timerExec(400, () -> {
                    Shell shell = shown.getShell();
                    if (shell != null && !shell.isDisposed()) {
                        out.println("= " + i + " " + id + " " + shell.getText());
                        oldControls(shell, "prop " + id.substring(id.lastIndexOf('.') + 1), dir, out, n);
                        clips(shell, "prop " + id.substring(id.lastIndexOf('.') + 1), out);
                        oldRows(shell, "prop " + id.substring(id.lastIndexOf('.') + 1), dir, out, n);
                        shotTo(shell, new File(dir, String.format("q%03d.png", i)).getPath());
                        out.flush();
                        shown.close();
                    }
                    display.timerExec(200, () -> propPages(display, parent, element, ids, i + 1, dir, out, n));
                });
            } else {
                propPages(display, parent, element, ids, i + 1, dir, out, n);
            }
        });
    }

    private static void prefPages(Display display, java.util.List<org.eclipse.jface.preference.IPreferenceNode> nodes, int i,
            File dir, PrintWriter out, int[] n) {
        if (i >= nodes.size()) {
            out.close();
            System.out.println("DEMO shown prefs");
            return;
        }
        String id = nodes.get(i).getId();
        org.eclipse.jface.preference.PreferenceDialog dialog = null;
        try {
            dialog = org.eclipse.ui.dialogs.PreferencesUtil.createPreferenceDialogOn(
                    org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), id, new String[] { id }, null);
            dialog.setBlockOnOpen(false);
            dialog.open();
        } catch (RuntimeException ex) {
            out.println("- page failed " + id + " " + ex);
        }
        org.eclipse.jface.preference.PreferenceDialog shown = dialog;
        display.timerExec(700, () -> {
            if (shown != null && shown.getShell() != null && !shown.getShell().isDisposed()) {
                ModernIcons.scanNow(shown.getShell());
                display.timerExec(300, () -> {
                    Shell shell = shown.getShell();
                    if (shell != null && !shell.isDisposed()) {
                        out.println("= " + i + " " + id + " " + shell.getText());
                        oldControls(shell, "pref " + id.substring(id.lastIndexOf('.') + 1), dir, out, n);
                        clips(shell, "pref " + id.substring(id.lastIndexOf('.') + 1), out);
                        shotTo(shell, new File(dir, String.format("p%03d.png", i)).getPath());
                        out.flush();
                        shown.close();
                    }
                    display.timerExec(200, () -> prefPages(display, nodes, i + 1, dir, out, n));
                });
            } else {
                prefPages(display, nodes, i + 1, dir, out, n);
            }
        });
    }

    private static void moveSteps(Shell shell, int step) {
        if (shell.isDisposed()) {
            return;
        }
        org.eclipse.swt.graphics.Rectangle b = shell.getBounds();
        if (step == 0) {
            shell.setLocation(120, 120);
            System.out.println("DEMO moving " + b.width + " " + b.height);
            if (Boolean.getBoolean("de.devprojekte.eclipsestyle.hold")) {
                shell.getDisplay().timerExec(40000, () -> System.out.println("DEMO shown held"));
                return;
            }
        } else if (step <= 60) {
            shell.setLocation(b.x + (step <= 30 ? 12 : -12), b.y + (step <= 30 ? 6 : -6));
        } else if (step <= 100) {
            shell.setSize(b.width + (step <= 80 ? 14 : -14), b.height + (step <= 80 ? 8 : -8));
        } else {
            System.out.println("DEMO shown moved");
            return;
        }
        shell.getDisplay().timerExec(60, () -> moveSteps(shell, step + 1));
    }

    private static void dlgOld(Display display, String[] commands, int i, File dir, PrintWriter out, int[] n) {
        if (i >= commands.length) {
            out.close();
            System.out.println("DEMO shown dialogs");
            return;
        }
        java.util.Set<Shell> before = new java.util.HashSet<>(java.util.Arrays.asList(display.getShells()));
        display.timerExec(3500, () -> {
            Shell dialog = null;
            for (Shell sh : display.getShells()) {
                if (!before.contains(sh) && sh.isVisible()) {
                    dialog = sh;
                }
            }
            if (dialog == null) {
                out.println("- no dialog for " + commands[i]);
                dlgOld(display, commands, i + 1, dir, out, n);
                return;
            }
            Shell shell = dialog;
            ModernIcons.scanNow(shell);
            display.timerExec(1000, () -> {
                if (!shell.isDisposed()) {
                    String where = "dlg " + commands[i].substring(commands[i].lastIndexOf('.') + 1);
                    oldControls(shell, where, dir, out, n);
                    oldRows(shell, where, dir, out, n);
                    clips(shell, where, out);
                    shotTo(shell, new File(dir, String.format("d%02d.png", i)).getPath());
                    out.println("= " + i + " " + commands[i] + " " + shell.getText());
                    out.flush();
                    shell.close();
                }
                display.timerExec(800, () -> dlgOld(display, commands, i + 1, dir, out, n));
            });
        });
        try {
            org.eclipse.ui.PlatformUI.getWorkbench().getService(org.eclipse.ui.handlers.IHandlerService.class)
                    .executeCommand(commands[i], null);
        } catch (Exception ex) {
            out.println("- command failed " + commands[i] + " " + ex);
        }
    }

    private static void oldRows(Control c, String where, File dir, PrintWriter out, int[] n) {
        if (!c.isVisible()) {
            return;
        }
        if (c instanceof org.eclipse.swt.widgets.Table table) {
            for (int i = 0; i < Math.min(table.getItemCount(), 40); i++) {
                org.eclipse.swt.widgets.TableItem item = table.getItem(i);
                old(item.getImage(), where + " row " + item.getText(), item.getData(), dir, out, n);
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Tree tree) {
            for (org.eclipse.swt.widgets.TreeItem item : tree.getItems()) {
                old(item.getImage(), where + " row " + item.getText(), item.getData(), dir, out, n);
                if (item.getExpanded()) {
                    for (org.eclipse.swt.widgets.TreeItem child : item.getItems()) {
                        old(child.getImage(), where + " row   " + child.getText(), child.getData(), dir, out, n);
                    }
                }
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                oldRows(child, where, dir, out, n);
            }
        }
    }

    private static void sweepViews(Display display, org.eclipse.ui.views.IViewDescriptor[] all, int i, int to, File dir,
            PrintWriter out, int[] n) {
        if (i >= to) {
            org.eclipse.ui.IWorkbenchWindow window = org.eclipse.ui.PlatformUI.getWorkbench().getWorkbenchWindows()[0];
            org.eclipse.swt.widgets.Menu bar = window.getShell().getMenuBar();
            for (org.eclipse.swt.widgets.MenuItem top : bar.getItems()) {
                oldMenu(top.getMenu(), "main " + top.getText(), dir, out, n, 0);
            }
            oldControls(window.getShell(), "window", dir, out, n);
            out.close();
            System.out.println("DEMO shown views");
            return;
        }
        org.eclipse.ui.views.IViewDescriptor desc = all[i];
        org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
        org.eclipse.ui.IViewPart part = null;
        boolean wasOpen = page.findViewReference(desc.getId()) != null;
        System.out.println("DEMO view " + i + " " + desc.getId());
        try {
            part = page.showView(desc.getId());
        } catch (Exception | LinkageError ex) {
            out.println("- view failed " + desc.getId() + " " + ex);
        }
        org.eclipse.ui.IViewPart shown = part;
        display.timerExec(1200, () -> {
            if (shown != null && Integer.getInteger("de.devprojekte.eclipsestyle.dumpdelay", 0) > 0) {
                org.eclipse.swt.custom.CTabFolder early = stackOf(shown.getSite().getShell(), desc.getId());
                ModernIcons.scanNow(early);
            }
        });
        display.timerExec(1200 + Integer.getInteger("de.devprojekte.eclipsestyle.dumpdelay", 0), () -> {
            if (shown != null) {
                String where = "view " + desc.getId();
                try {
                    org.eclipse.swt.custom.CTabFolder stack = stackOf(shown.getSite().getShell(), desc.getId());
                    if (stack != null) {
                        ModernIcons.scanNow(stack);
                        oldControls(stack, where, dir, out, n);
                        contextMenus(stack, where, dir, out, n);
                    }
                    Object mm = shown.getViewSite().getActionBars().getMenuManager();
                    if (mm instanceof org.eclipse.jface.action.MenuManager m) {
                        oldMenu(m.createContextMenu(shown.getSite().getShell()), where + " menu", dir, out, n, 0);
                    }
                } catch (Exception | LinkageError ex) {
                    out.println("- dump failed " + desc.getId() + " " + ex);
                }
                if (!wasOpen) {
                    try {
                        page.hideView(shown);
                    } catch (Exception ex) {
                        // keep
                    }
                }
            }
            out.flush();
            sweepViews(display, all, i + 1, to, dir, out, n);
        });
    }

    private static void expandAll(org.eclipse.swt.widgets.Control c) {
        if (c instanceof org.eclipse.swt.widgets.Tree tree) {
            for (org.eclipse.swt.widgets.TreeItem item : tree.getItems()) {
                org.eclipse.swt.widgets.Event e = new org.eclipse.swt.widgets.Event();
                e.item = item;
                tree.notifyListeners(SWT.Expand, e);
                item.setExpanded(true);
            }
        } else if (c instanceof org.eclipse.swt.widgets.Composite comp) {
            for (org.eclipse.swt.widgets.Control child : comp.getChildren()) {
                expandAll(child);
            }
        }
    }

    /** The view stack whose selected tab is the view with this id. */
    private static org.eclipse.swt.custom.CTabFolder stackOf(Composite parent, String id) {
        for (Control c : parent.getChildren()) {
            if (c instanceof org.eclipse.swt.custom.CTabFolder f && f.getSelection() != null) {
                Object model = f.getSelection().getData("modelElement");
                try {
                    if (model != null && id.equals(model.getClass().getMethod("getElementId").invoke(model))) {
                        return f;
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // next
                }
            }
            if (c instanceof Composite k) {
                org.eclipse.swt.custom.CTabFolder f = stackOf(k, id);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private static void contextMenus(Control c, String where, File dir, PrintWriter out, int[] n) {
        if (c.getMenu() != null && c.getData("de.devprojekte.eclipsestyle.ctxDumped") == null) {
            c.setData("de.devprojekte.eclipsestyle.ctxDumped", Boolean.TRUE);
            oldMenu(c.getMenu(), where + " context " + c.getClass().getSimpleName(), dir, out, n, 0);
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                contextMenus(child, where, dir, out, n);
            }
        }
    }

    private static void old(Image image, String what, Object data, File dir, PrintWriter out, int[] n) {
        if (image == null || image.isDisposed() || ModernIcons.isModern(image)) {
            return;
        }
        String file = String.format("o%03d.png", n[0]++);
        ImageLoader loader = new ImageLoader();
        loader.data = new org.eclipse.swt.graphics.ImageData[] { image.getImageData(200) };
        loader.save(new File(dir, file).getPath(), SWT.IMAGE_PNG);
        out.println(file + " " + what + " | " + (data == null ? null : data.getClass().getName()) + " | "
                + (data == null ? "" : ModernIcons.keys(data)) + " | " + known(image));
    }

    /** Which shared image this is (JFace dialog images, workbench shared images), for the map. */
    private static String known(Image image) {
        for (String key : new String[] { "dialog_messasge_info_image", "dialog_messasge_warning_image",
                "dialog_message_error_image", "dialog_info_imageg", "dialog_warning_image", "dialog_error_image" }) {
            if (org.eclipse.jface.resource.JFaceResources.getImage(key) == image) {
                return "JFACE:" + key;
            }
        }
        org.eclipse.ui.ISharedImages shared = org.eclipse.ui.PlatformUI.getWorkbench().getSharedImages();
        for (java.lang.reflect.Field f : org.eclipse.ui.ISharedImages.class.getFields()) {
            try {
                if (f.getType() == String.class && shared.getImage((String) f.get(null)) == image) {
                    return "SHARED:" + f.get(null);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // next
            }
        }
        org.eclipse.swt.graphics.Rectangle b = image.getBounds();
        return "size=" + b.width + "x" + b.height + " pixels:" + ModernIcons.pixelKey(image);
    }

    private static void oldMenu(org.eclipse.swt.widgets.Menu menu, String path, File dir, PrintWriter out, int[] n,
            int depth) {
        if (menu == null || depth > 2) {
            return;
        }
        try {
            menu.notifyListeners(SWT.Show, new org.eclipse.swt.widgets.Event());
        } catch (RuntimeException e) {
            out.println("- menu failed " + path + " " + e);
            return;
        }
        for (org.eclipse.swt.widgets.MenuItem item : menu.getItems()) {
            old(item.getImage(), path + " > " + item.getText(), item.getData(), dir, out, n);
            oldMenu(item.getMenu(), path + " > " + item.getText(), dir, out, n, depth + 1);
        }
        try {
            menu.notifyListeners(SWT.Hide, new org.eclipse.swt.widgets.Event());
        } catch (RuntimeException e) {
            // ignore
        }
    }

    /** Tabs and toolbar buttons (not tree or table contents) that still show Eclipse's image. */
    private static void oldControls(Control c, String where, File dir, PrintWriter out, int[] n) {
        if (!c.isVisible()) {
            return;
        }
        if (c instanceof org.eclipse.swt.custom.CTabFolder f) {
            for (org.eclipse.swt.custom.CTabItem item : f.getItems()) {
                Object model = item.getData("modelElement");
                old(item.getImage(), where + " tab " + item.getText(), model != null ? model : item.getData(), dir, out, n);
            }
        }
        if (c instanceof ToolBar bar) {
            for (ToolItem item : bar.getItems()) {
                old(item.getImage(), where + " tool " + item.getToolTipText(), item.getData(), dir, out, n);
                if (!item.isEnabled() && item.getDisabledImage() != null) {
                    old(item.getDisabledImage(), where + " tool(disabled) " + item.getToolTipText(), item.getData(), dir, out, n);
                }
            }
        }
        if (c instanceof org.eclipse.swt.widgets.Button b) {
            old(b.getImage(), where + " button " + b.getText() + " tip=" + b.getToolTipText(), b.getData(), dir, out, n);
        }
        if (c instanceof org.eclipse.swt.widgets.Label l) {
            old(l.getImage(), where + " label tip=" + l.getToolTipText() + " next='" + ModernIcons.besideText(l) + "'",
                    l.getData(), dir, out, n);
        }
        if (c instanceof org.eclipse.swt.custom.CLabel l) {
            old(l.getImage(), where + " clabel " + l.getText(), l.getData(), dir, out, n);
        }
        String cls = c.getClass().getSimpleName();
        if (c instanceof org.eclipse.swt.widgets.Link l) {
            Control[] sib = c.getParent().getChildren();
            int at = java.util.Arrays.asList(sib).indexOf(c);
            String prev = at > 0 && sib[at - 1] instanceof org.eclipse.swt.widgets.Label pl && pl.getImage() != null ? " AFTER-IMAGE" : "";
            out.println("LINK " + where + " '" + l.getText().replace('\n', ' ') + "'" + prev + " fg=" + l.getLinkForeground());
        } else if (cls.contains("Hyperlink") || cls.equals("FormText")) {
            Object text = null;
            Object img = null;
            try {
                text = c.getClass().getMethod("getText").invoke(c);
                img = cls.equals("ImageHyperlink") ? c.getClass().getMethod("getImage").invoke(c) : null;
            } catch (ReflectiveOperationException | RuntimeException e) {
                // no text
            }
            out.println("HLINK " + cls + " " + where + " '" + text + "' fg=" + c.getForeground().getRGB() + (img != null ? " IMAGE" : ""));
            if (img instanceof org.eclipse.swt.graphics.Image im) {
                old(im, where + " imagelink " + text, c.getData(), dir, out, n);
            }
        }
        if (c instanceof Composite k) {
            for (Control child : k.getChildren()) {
                oldControls(child, where, dir, out, n);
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
                + (data == null ? "" : ModernIcons.keys(data)) + " | " + known(image));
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

    /** Control.print leaves the picture of a window empty in Eclipse 4.38 and older: copy the window instead. */
    private static void print(Shell shell, org.eclipse.swt.graphics.GC gc, Image image) {
        if (SWT.getVersion() > 4971) {
            shell.print(gc);
            return;
        }
        org.eclipse.swt.graphics.GC window = new org.eclipse.swt.graphics.GC(shell);
        try {
            window.copyArea(image, 0, 0);
        } finally {
            window.dispose();
        }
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
