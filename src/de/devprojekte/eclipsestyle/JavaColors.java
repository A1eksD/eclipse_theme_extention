/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */
package de.devprojekte.eclipsestyle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.resource.StringConverter;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentExtension4;
import org.eclipse.jface.text.ITextOperationTarget;
import org.eclipse.jface.text.ITextPresentationListener;
import org.eclipse.jface.text.TextPresentation;
import org.eclipse.jface.text.TextViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * Colors for classes, methods, parameters, annotations, constants and numbers in every Java
 * file.
 *
 * Eclipse colors these only with its "semantic highlighting", which needs the file on the build
 * path of its project and resolved names. Files outside of a source folder (a Maven project
 * inside another project, a file opened from disk) and unresolved names stay in the plain text
 * color. This class looks at the text alone and colors only what is still plain, so everything
 * Eclipse knows better stays as it is. The colors are the ones of the Java preference page
 * (Syntax Coloring), so own changes there apply here as well.
 *
 * To disable: start Eclipse with -Dde.devprojekte.eclipsestyle.javacolors=false.
 */
final class JavaColors implements ITextPresentationListener {
    private static final String KEY = "de.devprojekte.eclipsestyle.javaColors";
    private static final boolean DEBUG = Boolean.getBoolean("de.devprojekte.eclipsestyle.debug");
    private static final String JDT = "org.eclipse.jdt.ui";
    /** Larger files keep Eclipse's own colors only. */
    private static final int MAX_LENGTH = 1_000_000;

    private static final Pattern WORD = Pattern.compile(
            "@\\s*[A-Za-z_$][\\w$]*(?:\\.[\\w$]+)*|[A-Za-z_$][\\w$]*|\\.?\\d(?:[\\w.]|(?<=[eEpP])[+-])*");
    private static final Pattern CONSTANT = Pattern.compile("[A-Z][A-Z0-9_$]+");
    private static final Pattern NOT_A_METHOD = Pattern.compile(
            "if|for|while|switch|catch|try|synchronized|return|new|throw|super|this|assert|do|else|case|yield|instanceof");
    /** The name of a parameter is the last word: "final List<String> names", "int... values". */
    private static final Pattern PARAMETER = Pattern.compile("[\\w$>\\]?.]\\s+([A-Za-z_$][\\w$]*)\\s*(?:\\[\\s*\\]\\s*)*$");

    private record Scope(int start, int end, Set<String> names) {
    }

    private final TextViewer viewer;
    private long stamp = Long.MIN_VALUE;
    private IDocument analyzed;
    private List<Scope> scopes = List.of();

    private JavaColors(TextViewer viewer) {
        this.viewer = viewer;
    }

    /** Call on the UI thread. */
    static void install(Display display) {
        display.addFilter(SWT.Paint, e -> {
            if (e.widget instanceof StyledText text && text.getData(KEY) == null) {
                try {
                    attach(text);
                } catch (RuntimeException | LinkageError ex) {
                    text.setData(KEY, Boolean.FALSE);
                    if (DEBUG) {
                        System.out.println("JAVACOLORS " + ex);
                    }
                }
            }
        });
    }

    private static void attach(StyledText text) {
        for (IWorkbenchWindow window : PlatformUI.getWorkbench().getWorkbenchWindows()) {
            if (window.getShell() != text.getShell()) {
                continue;
            }
            for (IWorkbenchPage page : window.getPages()) {
                for (IEditorReference reference : page.getEditorReferences()) {
                    IEditorPart editor = reference.getEditor(false);
                    if (editor == null || !reference.getId().startsWith("org.eclipse.jdt.ui.")
                            || !(editor.getAdapter(ITextOperationTarget.class) instanceof TextViewer viewer)
                            || viewer.getTextWidget() != text) {
                        continue;
                    }
                    if (reference.getId().endsWith("PropertiesFileEditor")) {
                        text.setData(KEY, Boolean.FALSE);
                        return;
                    }
                    text.setData(KEY, Boolean.TRUE);
                    viewer.addTextPresentationListener(new JavaColors(viewer));
                    text.getDisplay().asyncExec(() -> {
                        if (!text.isDisposed()) {
                            viewer.invalidateTextPresentation();
                        }
                    });
                    return;
                }
            }
        }
        // Not a Java editor (console, hover, other editor): look again only a few times, the
        // editor may not be registered yet at its first paint.
        Object tries = text.getData(KEY + ".tries");
        int n = tries instanceof Integer i ? i + 1 : 1;
        text.setData(KEY + ".tries", n);
        if (n > 5) {
            text.setData(KEY, Boolean.FALSE);
        }
    }

    // ------------------------------------------------------------ Coloring

    @Override
    public void applyTextPresentation(TextPresentation presentation) {
        IDocument document = viewer.getDocument();
        RGB plain = color("java_default");
        if (document == null || plain == null || document.getLength() > MAX_LENGTH) {
            return;
        }
        String text = document.get();
        List<int[]> ranges = new ArrayList<>();
        for (Iterator<StyleRange> it = presentation.getAllStyleRangeIterator(); it.hasNext();) {
            StyleRange r = it.next();
            if (r.foreground != null && r.foreground.getRGB().equals(plain) && r.start + r.length <= text.length()) {
                ranges.add(new int[] { r.start, r.start + r.length });
            }
        }
        if (DEBUG) {
            StringBuilder b = new StringBuilder();
            presentation.getAllStyleRangeIterator().forEachRemaining(o -> b.append(o.foreground == null ? "null " : o.foreground.getRGB() + " "));
            System.out.println("JAVACOLORS plain=" + plain + " ranges=" + ranges.size() + " " + b.substring(0, Math.min(300, b.length())));
        }
        if (ranges.isEmpty()) {
            return;
        }
        analyze(document, text);
        List<StyleRange> styles = new ArrayList<>();
        for (int[] range : ranges) {
            Matcher m = WORD.matcher(text).region(range[0], range[1]).useTransparentBounds(true);
            while (m.find()) {
                String key = role(text, m.start(), m.end(), m.group());
                RGB rgb = key == null || !enabled(key) ? null : color("semanticHighlighting." + key + ".color");
                if (rgb != null && !rgb.equals(plain)) {
                    boolean italic = bool("semanticHighlighting." + key + ".italic");
                    boolean bold = bool("semanticHighlighting." + key + ".bold");
                    styles.add(new StyleRange(m.start(), m.end() - m.start(), new Color(rgb), null,
                            (italic ? SWT.ITALIC : SWT.NORMAL) | (bold ? SWT.BOLD : SWT.NORMAL)));
                }
            }
        }
        if (!styles.isEmpty()) {
            presentation.mergeStyleRanges(styles.toArray(StyleRange[]::new));
        }
    }

    /** The semantic highlighting this word belongs to, or null for plain text. */
    private String role(String text, int start, int end, String word) {
        char first = word.charAt(0);
        if (first == '@') {
            return "annotation";
        }
        if (first == '.' || Character.isDigit(first)) {
            return "number";
        }
        int before = skipBack(text, start);
        int after = skip(text, end);
        char previous = before < 0 ? 0 : text.charAt(before);
        char next = after >= text.length() ? 0 : text.charAt(after);
        if (previous == '@') {
            return "annotation"; // Eclipse colors the @ on its own
        }
        boolean upper = Character.isUpperCase(first);
        if (next == '(') {
            return NOT_A_METHOD.matcher(word).matches() ? null : "method"; // also constructors, as Eclipse does
        }
        if (previous == ':' && before > 0 && text.charAt(before - 1) == ':') {
            return "method"; // User::getName
        }
        if (upper) {
            boolean declares = Character.isJavaIdentifierStart(next) || next == '<' || next == '.' || next == ':'
                    || next == '[' || next == '>' || next == '&';
            return CONSTANT.matcher(word).matches() && (word.indexOf('_') >= 0 || !declares && !afterTypeKeyword(text, before))
                    ? "staticFinalField" : "class";
        }
        if (previous != '.') {
            for (Scope scope : scopes) {
                if (start >= scope.start && start < scope.end && scope.names.contains(word)) {
                    return "parameterVariable";
                }
            }
        }
        return null;
    }

    /** "class URL", "extends DTO", "new UUID[0]": a type even though it is all upper case. */
    private static boolean afterTypeKeyword(String text, int before) {
        int from = before + 1;
        while (from > 0 && Character.isJavaIdentifierPart(text.charAt(from - 1))) {
            from--;
        }
        return switch (text.substring(from, before + 1)) {
            case "class", "interface", "enum", "record", "extends", "implements", "new", "throws", "instanceof", "import" -> true;
            default -> false;
        };
    }

    private static int skip(String text, int i) {
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int skipBack(String text, int start) {
        int i = start - 1;
        while (i >= 0 && Character.isWhitespace(text.charAt(i))) {
            i--;
        }
        return i;
    }

    // ------------------------------------------------------------ Parameters

    /** Finds the methods with their parameters: from the opening parenthesis to the end of the body. */
    private void analyze(IDocument document, String original) {
        long now = document instanceof IDocumentExtension4 d ? d.getModificationStamp() : System.nanoTime();
        if (analyzed == document && stamp == now) {
            return;
        }
        analyzed = document;
        stamp = now;
        String text = blank(original);
        List<Scope> found = new ArrayList<>();
        for (int open = text.indexOf('('); open >= 0; open = text.indexOf('(', open + 1)) {
            int nameEnd = skipBack(text, open) + 1;
            int nameStart = nameEnd;
            while (nameStart > 0 && Character.isJavaIdentifierPart(text.charAt(nameStart - 1))) {
                nameStart--;
            }
            if (nameStart == nameEnd || NOT_A_METHOD.matcher(text.substring(nameStart, nameEnd)).matches()) {
                continue;
            }
            int before = skipBack(text, nameStart);
            if (before >= 0 && (text.charAt(before) == '.' || text.charAt(before) == '@')) {
                continue;
            }
            int close = matching(text, open, '(', ')');
            if (close < 0) {
                continue;
            }
            int body = skip(text, close + 1);
            if (text.startsWith("throws", body)) {
                while (body < text.length() && text.charAt(body) != '{' && text.charAt(body) != ';') {
                    body++;
                }
            }
            char c = body < text.length() ? text.charAt(body) : 0;
            boolean header = c == '{' || text.startsWith("implements", body)
                    || c == ';' && before >= 0 && (Character.isJavaIdentifierPart(text.charAt(before))
                            || text.charAt(before) == '>' || text.charAt(before) == ']');
            if (!header) {
                continue;
            }
            Set<String> names = names(text.substring(open + 1, close));
            if (names.isEmpty()) {
                continue;
            }
            int end = c == '{' ? matching(text, body, '{', '}') : close;
            found.add(new Scope(open, end < 0 ? text.length() : end, names));
        }
        scopes = found;
    }

    private static Set<String> names(String parameters) {
        Set<String> names = new HashSet<>();
        int depth = 0;
        int from = 0;
        for (int i = 0; i <= parameters.length(); i++) {
            char c = i < parameters.length() ? parameters.charAt(i) : ',';
            if (c == '<' || c == '(' || c == '{') {
                depth++;
            } else if (c == '>' || c == ')' || c == '}') {
                depth--;
            } else if (c == ',' && (depth == 0 || i == parameters.length())) {
                Matcher m = PARAMETER.matcher(parameters.substring(from, i));
                if (!m.find()) {
                    return Set.of(); // a call, not a declaration
                }
                names.add(m.group(1));
                from = i + 1;
            }
        }
        return names;
    }

    private static int matching(String text, int at, char open, char close) {
        int depth = 0;
        for (int i = at; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == open) {
                depth++;
            } else if (c == close && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /** The text with comments, strings and characters replaced by spaces (same length). */
    private static String blank(String text) {
        char[] out = text.toCharArray();
        int i = 0;
        while (i < out.length) {
            int end = i;
            if (text.startsWith("//", i)) {
                end = text.indexOf('\n', i);
            } else if (text.startsWith("/*", i)) {
                end = text.indexOf("*/", i + 2);
                end = end < 0 ? end : end + 2;
            } else if (text.startsWith("\"\"\"", i)) {
                end = text.indexOf("\"\"\"", i + 3);
                end = end < 0 ? end : end + 3;
            } else if (out[i] == '"' || out[i] == '\'') {
                char quote = out[i];
                end = i + 1;
                while (end < out.length && text.charAt(end) != quote && text.charAt(end) != '\n') {
                    end += text.charAt(end) == '\\' ? 2 : 1;
                }
                end++;
            } else {
                i++;
                continue;
            }
            end = end < 0 ? out.length : Math.min(end, out.length);
            for (; i < end; i++) {
                if (out[i] != '\n') {
                    out[i] = ' ';
                }
            }
        }
        return new String(out);
    }

    // ------------------------------------------------------------ Preferences of the Java editor

    private static String preference(String key) {
        return Platform.getPreferencesService().getString(JDT, key, "", null);
    }

    private static RGB color(String key) {
        String value = preference(key);
        return value.isEmpty() ? null : StringConverter.asRGB(value, null);
    }

    private static boolean bool(String key) {
        return Boolean.parseBoolean(preference(key));
    }

    private static boolean enabled(String key) {
        return bool("semanticHighlighting." + key + ".enabled");
    }
}
