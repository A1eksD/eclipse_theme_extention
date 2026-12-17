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
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;

/**
 * Eclipse Data Tools (SQL): its views have fixed sizes that are too small for their own texts.
 * The query field and the columns of SQL Results grow to fit, and in the bar above the SQL editor
 * the Type list gives way so that the connection status is readable. The colors are in css/.
 */
final class SqlTools {

    private static final String KEY = "de.devprojekte.eclipsestyle.sqltools";
    private static final String RESULTS = "org.eclipse.datatools.sqltools.result.resultView";
    private static final String CONNECTION = "ConnectionInfoComposite2";

    private SqlTools() {
    }

    static void install(Display display) {
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof Tree tree && tree.getData(KEY) == null && tree.getHeaderVisible()) {
                tree.setData(KEY, Boolean.TRUE);
                if (tree.getParent().getParent() != null && RESULTS.equals(partId(tree))) {
                    display.asyncExec(() -> results(tree));
                }
            } else if (e.widget instanceof Group group && group.getData(KEY) == null) {
                group.setData(KEY, Boolean.TRUE);
                if (CONNECTION.equals(group.getParent().getClass().getSimpleName())) {
                    display.asyncExec(() -> connection(group));
                }
            }
        });
    }

    private static void results(Tree tree) {
        if (tree.isDisposed()) {
            return;
        }
        for (Control sibling : tree.getParent().getChildren()) {
            if (sibling instanceof Text text && text.getLayoutData() instanceof GridData data) {
                // heightHint is without the border; a little air so that g, p, y are not cut off
                data.heightHint = text.computeSize(SWT.DEFAULT, SWT.DEFAULT).y - text.computeTrim(0, 0, 0, 0).height + 2;
                text.requestLayout();
            }
        }
        GC gc = new GC(tree);
        try {
            gc.setFont(tree.getFont());
            for (TreeColumn column : tree.getColumns()) {
                int want = gc.textExtent(column.getText()).x + 20;
                if (column.getResizable() && column.getWidth() > 0 && column.getWidth() < want) {
                    column.setWidth(want);
                }
            }
        } finally {
            gc.dispose();
        }
    }

    /** The Type list asks for the width of its longest entry and squeezes the status text. */
    private static void connection(Group group) {
        if (group.isDisposed()) {
            return;
        }
        for (Control child : group.getChildren()) {
            if (child instanceof Combo combo && combo.getLayoutData() instanceof GridData data) {
                if (data.widthHint == SWT.DEFAULT) {
                    data.widthHint = 140; // still takes its share of any free width
                    group.layout(true);
                }
                return; // only the first list
            }
        }
    }

    private static String partId(Control control) {
        for (Composite c = control.getParent(); c != null; c = c.getParent()) {
            Object model = c.getData("modelElement");
            if (model != null) {
                try {
                    return (String) model.getClass().getMethod("getElementId").invoke(model);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return null;
                }
            }
        }
        return null;
    }
}
