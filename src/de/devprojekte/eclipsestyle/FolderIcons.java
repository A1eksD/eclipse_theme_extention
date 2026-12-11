/*
 * Copyright (c) 2026 DevProjekte und Mitwirkende
 *
 * Dieses Programm und die begleitenden Materialien stehen unter der
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package de.devprojekte.eclipsestyle;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageDataProvider;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Item;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;

/**
 * Ordner-, Paket- und Projekt-Icons im Stil von IntelliJ (dunkel, flach, Kontur).
 *
 * Eclipse holt diese Icons aus vielen Plugins (JDT, IDE, SAP ADT) und baut
 * daraus oft eigene Bilder mit Markierungen (Fehler, Warnung, Git). Ein
 * zentrales Austauschen der Dateien gibt es nicht. Deshalb geht das Plugin so vor:
 *
 * 1. Fuer jedes Bild, das in einem Baum oder einer Tabelle auftaucht, wird
 *    einmal geprueft, ob es eines der bekannten Ordner-Icons ist (Pixelvergleich
 *    mit dem Original aus dem jeweiligen Plugin, tolerant gegen Markierungen).
 * 2. Wenn ja, bekommt genau dieses Bildobjekt neue Pixel: unser Icon, und
 *    ueberall dort, wo das Original eine Markierung traegt, bleibt diese stehen.
 *
 * Weil das Bildobjekt selbst geaendert wird (nicht der Baumeintrag), zeigen
 * alle Stellen, die es verwenden, sofort das neue Icon. Nichts wird
 * freigegeben, was Eclipse noch braucht.
 */
final class FolderIcons {
    /** Ab diesem Anteil unveraenderter Pixel gilt ein Bild als das Original (mit Markierung). */
    private static final double MATCH = 0.5;
    private static final int TOLERANCE = 24;
    /** Grosszuegiger beim Uebernehmen von Markierungen, damit keine Kantenreste bleiben. */
    private static final int KEEP_TOLERANCE = 48;
    private static final boolean DEBUG = Boolean.getBoolean("de.devprojekte.eclipsestyle.debug");

    /** Original im Fremd-Plugin und unser Ersatz. */
    private record Base(String bundle, String path, String art) {
    }

    /** Platzhalter-Ziel fuer das allgemeine Datei-Icon. */
    private static final String GENERIC = "*";

    private static final List<Base> BASES = List.of(
            // Eclipse allgemein
            new Base("org.eclipse.ui", "icons/full/obj16/fldr_obj", "folder"),
            new Base("org.eclipse.ui.ide", "icons/full/obj16/prj_obj", "project"),
            new Base("org.eclipse.ui.ide", "icons/full/obj16/cprj_obj", "folder_closed_project"),
            // Java
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/packagefolder_obj", "folder_source"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/packagefolder_test_obj", "folder_test"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/packagefolder_testsources_obj", "folder_test"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/package_obj", "package"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/logical_package_obj", "package"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/empty_pack_obj", "package_empty"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/empty_logical_package_obj", "package_empty"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/empty_pack_fldr_obj", "folder"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/cf_obj", "folder"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/cf_src_obj", "folder"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/library_obj", "library"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/library_test_obj", "library"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/jar_obj", "jar"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/jar_l_obj", "jar"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/jar_lsrc_obj", "jar"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/jar_l_test_obj", "jar"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/jar_lsrc_test_obj", "jar"),
            // SAP ABAP Development Tools
            new Base("com.sap.adt.projectexplorer.ui", "icons/obj/fldr_obj", "folder"),
            new Base("com.sap.adt.projectexplorer.ui", "icons/obj/virtual_folder", "folder"),
            new Base("com.sap.adt.projectexplorer.ui", "icons/obj/package_obj", "package"),
            new Base("com.sap.adt.projectexplorer.ui", "icons/obj/empty_pack_obj", "package_empty"),
            new Base("com.sap.adt.packages.ui", "icons/obj/package_obj", "package"),
            new Base("com.sap.adt.objectset.ui", "icons/obj/package_obj", "package"),
            new Base("com.sap.adt.bopf.businessobject.ui", "icons/obj/fldr_obj", "folder"),
            new Base("com.sap.adt.cds.servicebinding.ui", "icons/obj/fldr_obj", "folder"),
            new Base("com.sap.adt.objectgenerator.ui", "icons/obj/fldr_obj", "folder"),
            // Dateien mit eindeutigem Icon (Markierungen bleiben erhalten)
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/jcu_obj", "java"),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/classf_obj", "classfile"),
            // Allgemeines Datei-Icon: hier entscheidet die Dateiendung (siehe EXTENSIONS)
            new Base("org.eclipse.ui", "icons/full/obj16/file_obj", GENERIC),
            new Base("org.eclipse.ui.editors", "icons/full/obj16/file_obj", GENERIC),
            new Base("org.eclipse.jdt.ui", "icons/full/obj16/file_obj", GENERIC),
            new Base("org.eclipse.ui.genericeditor", "icons/full/obj16/generic_editor", GENERIC),
            new Base("org.eclipse.wildwebdeveloper.xml", "icons/xmlEditorIcon", GENERIC),
            new Base("org.eclipse.ant.ui", "icons/full/obj16/ant_buildfile", "file_xml"),
            // ABAP-Objekte
            new Base("com.sap.adt.tools.core.ui", "icons/obj/class_obj", "abap_class"),
            new Base("com.sap.adt.oo.ui", "icons/obj/class_pool_obj", "abap_class"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/int_obj", "abap_interface"),
            new Base("com.sap.adt.enhs.badi.ui", "icons/obj/int_obj", "abap_interface"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/prog_obj", "abap_program"),
            new Base("com.sap.adt.programs.ui", "icons/obj/prog_obj", "abap_program"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/include", "abap_include"),
            new Base("com.sap.adt.programs.ui", "icons/obj/include", "abap_include"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/finclude", "abap_include"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/fugr_obj", "function_group"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/func_obj", "function"),
            new Base("com.sap.adt.cds.base.ddl.ui", "icons/obj/ddl_obj", "cds"),
            new Base("com.sap.adt.cds.ddl.ui", "icons/obj/ddl_obj", "cds"),
            new Base("com.sap.adt.ddic.ui", "icons/obj/ddl_obj", "cds"),
            new Base("com.sap.adt.cds.ddl.ui", "icons/obj/viewDefinition", "cds"),
            new Base("com.sap.adt.ddic.ui", "icons/obj/viewDefinition", "cds"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/viewDefinition", "cds"),
            new Base("com.sap.adt.cds.ddlx.ui", "icons/obj/ddlx_obj", "cds"),
            new Base("com.sap.adt.cds.ddla.ui", "icons/obj/ddla_obj", "cds"),
            new Base("com.sap.adt.cds.srvd.ui", "icons/obj/srvd_obj", "cds_service"),
            new Base("com.sap.adt.cds.servicebinding.ui", "icons/obj/srvb_obj", "cds_service"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/behavior_definition_obj", "behavior"),
            new Base("com.sap.adt.ddic.table.ui", "icons/obj/database_table", "table"),
            new Base("com.sap.adt.ddic.ui", "icons/obj/database_table", "table"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/Table", "table"),
            new Base("com.sap.adt.ddic.ui", "icons/obj/table_type_obj", "table"),
            new Base("com.sap.adt.ddic.ui", "icons/obj/domain", "type"),
            new Base("com.sap.adt.tools.core.ui", "icons/obj/typegroup", "type"),
            new Base("com.sap.adt.messageclass.ui", "icons/obj/messageclass", "message"));

    /** Dateiendung -> Icon, fuer Dateien mit dem allgemeinen Datei-Icon. */
    private static final Map<String, String> EXTENSIONS = new HashMap<>();

    static {
        ext("file_text", "txt", "text", "log", "out");
        ext("file_xml", "xml", "xsd", "xsl", "xslt", "wsdl", "xmi", "fxml", "xhtml", "plist", "exsd");
        ext("file_html", "html", "htm", "jsp", "vue");
        ext("file_json", "json", "jsonc", "json5");
        ext("file_yaml", "yml", "yaml");
        ext("file_properties", "properties", "ini", "cfg", "conf", "env", "toml", "mf", "prefs");
        ext("file_markdown", "md", "markdown");
        ext("file_css", "css", "scss", "sass", "less");
        ext("file_js", "js", "mjs", "cjs", "jsx");
        ext("file_ts", "ts", "tsx");
        ext("file_shell", "sh", "bash", "zsh", "bat", "cmd", "ps1", "command");
        ext("file_image", "png", "jpg", "jpeg", "gif", "svg", "ico", "bmp", "webp");
        ext("file_table", "csv", "tsv", "xls", "xlsx");
        ext("file_sql", "sql", "ddl");
        ext("java", "java");
        ext("classfile", "class");
        ext("abap_program", "abap");
        ext("jar", "jar", "war", "zip");
    }

    private static void ext(String art, String... extensions) {
        for (String e : extensions) {
            EXTENSIONS.put(e, art);
        }
    }

    private final Display display;
    /** Geladene Originale: Pfad -> {100%, 200%}. */
    private final List<Loaded> bases = new ArrayList<>();
    private final Map<String, ImageData[]> art = new HashMap<>();
    /** Schon gepruefte Bilder (Identitaet); schwach, damit nichts festgehalten wird. */
    private final Map<Image, Boolean> seen = new WeakHashMap<>();
    /** Bilder, die das allgemeine Datei-Icon zeigen, mit ihrem Original. */
    private final Map<Image, Loaded> generic = new WeakHashMap<>();
    /** Bilder, die zu keinem bekannten Original passen. */
    private final Map<Image, Boolean> foreign = new WeakHashMap<>();
    /** Von uns erzeugte Datei-Icons; werden nie erneut geprueft. */
    private final Map<Image, Boolean> own = new WeakHashMap<>();
    /** Unsere Datei-Icons pro allgemeinem Bild und Endung (Markierungen eingerechnet). */
    private final Map<Image, Map<String, Image>> perExtension = new WeakHashMap<>();
    private final Set<Control> pending = java.util.Collections.newSetFromMap(new WeakHashMap<>());

    private record Loaded(Base base, ImageData x1, ImageData x2) {
    }

    private FolderIcons(Display display) {
        this.display = display;
    }

    /** Im UI-Thread aufrufen. */
    static void install(Display display) {
        FolderIcons icons = new FolderIcons(display);
        if (!icons.load() || !Transplant.available()) {
            return;
        }
        display.addFilter(SWT.Paint, icons::onPaint);
        for (org.eclipse.swt.widgets.Shell shell : display.getShells()) {
            icons.scanAll(shell);
        }
    }

    private boolean load() {
        Bundle own = FrameworkUtil.getBundle(FolderIcons.class);
        for (Base base : BASES) {
            Bundle bundle = Platform.getBundle(base.bundle());
            if (bundle == null) {
                continue; // z. B. ohne SAP-Tools installiert
            }
            URL png = bundle.getEntry(base.path() + ".png");
            if (png != null) {
                // Wie Eclipse laden (JFace nimmt ggf. die SVG daneben), damit die Pixel exakt passen.
                ImageDescriptor descriptor = ImageDescriptor.createFromURL(png);
                ImageData viaJFace = safe(() -> descriptor.getImageData(100));
                if (viaJFace != null) {
                    bases.add(new Loaded(base, viaJFace, safe(() -> descriptor.getImageData(200))));
                }
            }
            // Viele Plugins laden inzwischen die SVG; deren Raster weicht leicht von der PNG ab.
            URL svg = bundle.getEntry(base.path() + ".svg");
            if (svg != null) {
                ImageDescriptor fromSvg = ImageDescriptor.createFromURL(svg);
                ImageData svg1 = safe(() -> fromSvg.getImageData(100));
                if (svg1 != null) {
                    bases.add(new Loaded(base, svg1, safe(() -> fromSvg.getImageData(200))));
                }
            }
            ImageData raw = read(bundle, base.path() + ".png");
            if (raw != null) {
                bases.add(new Loaded(base, raw, read(bundle, base.path() + "@2x.png")));
            }
            if (!GENERIC.equals(base.art())) {
                loadArt(own, base.art());
            }
        }
        for (String name : EXTENSIONS.values()) {
            loadArt(own, name);
        }
        art.values().removeIf(a -> a[0] == null);
        return !bases.isEmpty() && !art.isEmpty();
    }

    private void loadArt(Bundle own, String name) {
        art.computeIfAbsent(name, n -> new ImageData[] {
                read(own, "icons/" + n + ".png"), read(own, "icons/" + n + "@2x.png") });
    }

    private static ImageData safe(java.util.function.Supplier<ImageData> loader) {
        try {
            return loader.get();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static ImageData read(Bundle bundle, String path) {
        URL url = bundle.getEntry(path);
        if (url == null) {
            return null;
        }
        try (InputStream in = url.openStream()) {
            return new ImageData(in);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------ Finden

    /** Beim Zeichnen eines Baums/einer Tabelle kurz danach dessen Eintraege pruefen. */
    private void onPaint(Event event) {
        // Auch Tab-Leisten: Editor-Tabs zeigen das Icon der geoeffneten Datei.
        if ((event.widget instanceof Tree || event.widget instanceof Table || event.widget instanceof CTabFolder)
                && pending.add((Control) event.widget)) {
            Control control = (Control) event.widget;
            display.timerExec(120, () -> {
                pending.remove(control);
                if (!control.isDisposed()) {
                    scan(control);
                }
            });
        }
    }

    private void scanAll(Control control) {
        if (control instanceof Tree || control instanceof Table || control instanceof CTabFolder) {
            scan(control);
        } else if (control instanceof org.eclipse.swt.widgets.Composite composite) {
            for (Control child : composite.getChildren()) {
                scanAll(child);
            }
        }
    }

    private void scan(Control control) {
        boolean changed = false;
        int[] budget = { 3000 };
        if (control instanceof Tree tree) {
            for (TreeItem item : tree.getItems()) {
                changed |= scanTree(item, budget);
            }
        } else if (control instanceof CTabFolder folder) {
            for (CTabItem item : folder.getItems()) {
                changed |= check(item);
                changed |= byExtension(item);
            }
        } else if (control instanceof Table table) {
            int top = table.getTopIndex();
            int end = Math.min(table.getItemCount(), top + 200);
            for (int i = top; i < end; i++) {
                TableItem item = table.getItem(i);
                changed |= check(item);
                changed |= byExtension(item);
            }
        }
        if (changed) {
            control.redraw();
        }
    }

    private boolean scanTree(TreeItem item, int[] budget) {
        if (--budget[0] < 0) {
            return false;
        }
        boolean changed = check(item);
        changed |= byExtension(item);
        if (item.getExpanded()) {
            for (TreeItem child : item.getItems()) {
                changed |= scanTree(child, budget);
            }
        }
        return changed;
    }

    private boolean check(Item item) {
        Image image = item.getImage();
        if (image == null || image.isDisposed() || seen.containsKey(image)) {
            return false;
        }
        seen.put(image, Boolean.TRUE);
        ImageData data;
        try {
            data = image.getImageData(100);
        } catch (RuntimeException e) {
            return false;
        }
        // Auch bei 200 % vergleichen: manche Icons weichen nur in der kleinen Stufe vom Original ab.
        ImageData data2 = safeData(image, 200);
        Loaded best = null;
        double bestScore = 0;
        for (Loaded base : bases) {
            double score = match(data, base.x1());
            if (data2 != null && base.x2() != null && score < 0.95) {
                score = Math.max(score, match(data2, base.x2()));
            }
            if (score > bestScore) {
                bestScore = score;
                best = base;
            }
        }
        if (DEBUG && (bestScore > 0.3 || artFor(item.getText()) != null)) {
            System.out.printf("ICONS %-40s %.2f %s%n", item.getText(), bestScore,
                    best == null ? "-" : best.base().bundle() + "/" + best.base().path());
        }
        if (best == null || bestScore < MATCH) {
            if (!own.containsKey(image)) {
                foreign.put(image, Boolean.TRUE);
            }
            return false;
        }
        if (GENERIC.equals(best.base().art())) {
            generic.put(image, best); // wird pro Eintrag nach Dateiendung ersetzt
            return false;
        }
        replace(image, best);
        return true;
    }

    /**
     * Fuer Eintraege mit dem allgemeinen Datei-Icon: Icon nach Dateiendung setzen.
     * Das allgemeine Bild teilen sich alle Dateitypen, deshalb wird hier (anders als
     * oben) nicht das Bild selbst geaendert, sondern nur der Eintrag. Laedt Eclipse
     * den Eintrag neu, setzt der naechste Durchlauf das Icon wieder.
     */
    private boolean byExtension(Item item) {
        Image image = item.getImage();
        if (image == null || own.containsKey(image)) {
            return false;
        }
        Loaded base = generic.get(image);
        // Fremde Bilder (z. B. das Programm-Icon von macOS fuer "Mit System-Editor
        // oeffnen") nur bei Dateien ersetzen: Blatt im Baum mit bekannter Endung.
        boolean file = base != null || foreign.containsKey(image) && isLeaf(item);
        if (!file) {
            return false;
        }
        String name = artFor(label(item));
        if (name == null || !art.containsKey(name)) {
            return false;
        }
        Image ours = perExtension.computeIfAbsent(image, k -> new HashMap<>())
                .computeIfAbsent(name, n -> base != null ? create(image, base, n) : plain(n));
        if (ours == null) {
            return false;
        }
        own.put(ours, Boolean.TRUE);
        if (item instanceof CTabItem t) {
            t.setImage(ours);
        } else if (item instanceof TreeItem t) {
            t.setImage(ours);
        } else if (item instanceof TableItem t) {
            t.setImage(ours);
        }
        return true;
    }

    /** Beschriftung; bei gekuerzten Editor-Tabs ("Langer Na...") der Dateiname aus dem Tooltip. */
    private static String label(Item item) {
        if (item instanceof CTabItem tab) {
            String tip = tab.getToolTipText();
            if (tip != null && !tip.isBlank()) {
                String path = tip.strip().split("\\R", 2)[0];
                int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
                return path.substring(slash + 1);
            }
        }
        return item.getText();
    }

    private static boolean isLeaf(Item item) {
        return item instanceof TreeItem t ? t.getItemCount() == 0 : true;
    }

    /** Unser Icon ohne Markierungen (fuer fremde Originale ohne Vergleichsbild). */
    private Image plain(String name) {
        ImageData[] ours = art.get(name);
        if (ours == null) {
            return null;
        }
        return new Image(display, (ImageDataProvider) zoom -> zoom == 100 ? ours[0] : zoom == 200 ? ours[1] : null);
    }

    /** Icon-Name zur Beschriftung eines Eintrags, z. B. "> pom.xml [main]" -> file_xml. */
    static String artFor(String label) {
        String name = label.strip();
        if (name.indexOf('(') >= 0) {
            return null;
        }
        while (name.startsWith(">") || name.startsWith("*")) {
            name = name.substring(1).strip();
        }
        int space = name.indexOf(' ');
        if (space > 0) {
            name = name.substring(0, space);
        }
        name = name.toLowerCase(java.util.Locale.ROOT);
        if (name.startsWith(".git")) {
            return "file_git";
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        return EXTENSIONS.get(name.substring(dot + 1));
    }

    // ------------------------------------------------------------ Ersetzen

    private void replace(Image image, Loaded base) {
        Image ours = create(image, base, base.base().art());
        if (ours != null) {
            Transplant.into(image, ours);
        }
    }

    /** Neues Bild: unser Icon plus die Markierungen, die das Original-Bild traegt. */
    private Image create(Image image, Loaded base, String name) {
        ImageData[] ours = art.get(name);
        if (ours == null) {
            return null;
        }
        // Pro Zoomstufe: unser Icon, plus alles, worin das Bild vom Original abweicht (Markierungen).
        ImageData now1 = image.getImageData(100);
        ImageData now2 = safeData(image, 200);
        // Markierungen nur aus einer Stufe uebernehmen, die wirklich zum Original passt;
        // sonst blieben Reste des Originals stehen.
        ImageData new1 = match(now1, base.x1()) >= MATCH ? merge(now1, base.x1(), ours[0]) : ours[0];
        ImageData new2 = now2 == null || ours[1] == null ? null
                : base.x2() != null && match(now2, base.x2()) >= MATCH ? merge(now2, base.x2(), ours[1]) : ours[1];
        ImageDataProvider provider = zoom -> {
            if (zoom == 100) {
                return new1;
            }
            if (zoom == 200 && new2 != null) {
                return new2;
            }
            return null;
        };
        if (DEBUG) {
            dump(name, now2 != null ? now2 : now1, new2 != null ? new2 : new1);
        }
        return new Image(display, provider);
    }

    /** Nur mit -Dde.devprojekte.eclipsestyle.debug=true: vorher/nachher als PNG ablegen. */
    private static void dump(String name, ImageData before, ImageData after) {
        java.io.File dir = new java.io.File(System.getProperty("java.io.tmpdir"), "eclipsestyle-icons");
        dir.mkdirs();
        int n = dir.list() == null ? 0 : dir.list().length;
        for (Object[] pair : new Object[][] { { "a", before }, { "b", after } }) {
            org.eclipse.swt.graphics.ImageLoader loader = new org.eclipse.swt.graphics.ImageLoader();
            loader.data = new ImageData[] { (ImageData) pair[1] };
            loader.save(new java.io.File(dir, n + "_" + name + "_" + pair[0] + ".png").getPath(), SWT.IMAGE_PNG);
        }
    }

    private static ImageData safeData(Image image, int zoom) {
        try {
            return image.getImageData(zoom);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Anteil der sichtbaren Original-Pixel, die im Bild (fast) gleich sind. */
    private static double match(ImageData image, ImageData base) {
        if (image.width != base.width || image.height != base.height) {
            return 0;
        }
        int total = 0;
        int same = 0;
        for (int y = 0; y < base.height; y++) {
            for (int x = 0; x < base.width; x++) {
                if (base.getAlpha(x, y) < TOLERANCE && image.getAlpha(x, y) < TOLERANCE) {
                    continue;
                }
                total++;
                if (close(image, base, x, y)) {
                    same++;
                }
            }
        }
        return total == 0 ? 0 : (double) same / total;
    }

    private static ImageData merge(ImageData image, ImageData base, ImageData ours) {
        if (image == null || ours == null || image.width != ours.width || image.height != ours.height
                || base.width != image.width || base.height != image.height) {
            return ours;
        }
        ImageData result = (ImageData) ours.clone();
        if (result.alphaData == null && result.getTransparencyType() != SWT.TRANSPARENCY_ALPHA) {
            return result;
        }
        // Abweichungen = Markierungen (Fehler, Git, ...). Einzelne Pixel sind nur Kantenreste
        // des alten Icons und fliegen raus.
        boolean[][] diff = new boolean[image.width][image.height];
        for (int y = 0; y < image.height; y++) {
            for (int x = 0; x < image.width; x++) {
                diff[x][y] = image.getAlpha(x, y) > 60 && !close(image, base, x, y, KEEP_TOLERANCE);
            }
        }
        for (int y = 0; y < image.height; y++) {
            for (int x = 0; x < image.width; x++) {
                if (diff[x][y] && neighbours(diff, x, y) >= 2) {
                    RGB rgb = image.palette.getRGB(image.getPixel(x, y));
                    result.setPixel(x, y, result.palette.getPixel(rgb));
                    result.setAlpha(x, y, image.getAlpha(x, y));
                }
            }
        }
        return result;
    }

    private static int neighbours(boolean[][] diff, int x, int y) {
        int n = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                int nx = x + dx;
                int ny = y + dy;
                if ((dx != 0 || dy != 0) && nx >= 0 && ny >= 0 && nx < diff.length && ny < diff[0].length
                        && diff[nx][ny]) {
                    n++;
                }
            }
        }
        return n;
    }

    private static boolean close(ImageData a, ImageData b, int x, int y) {
        return close(a, b, x, y, TOLERANCE);
    }

    private static boolean close(ImageData a, ImageData b, int x, int y, int tolerance) {
        int alphaA = a.getAlpha(x, y);
        int alphaB = b.getAlpha(x, y);
        if (Math.abs(alphaA - alphaB) > tolerance) {
            return false;
        }
        if (alphaA < tolerance) {
            return true;
        }
        RGB ra = a.palette.getRGB(a.getPixel(x, y));
        RGB rb = b.palette.getRGB(b.getPixel(x, y));
        return Math.abs(ra.red - rb.red) < tolerance && Math.abs(ra.green - rb.green) < tolerance
                && Math.abs(ra.blue - rb.blue) < tolerance;
    }

    /**
     * Gibt einem bestehenden Bildobjekt den Inhalt eines anderen. SWT bietet das nicht
     * an; die Felder werden per Reflection uebernommen (auf macOS ausprobiert). Das
     * Spenderbild gibt seinen nativen Inhalt ab und wird danach nicht mehr benutzt.
     */
    static final class Transplant {
        private static final String[] FIELDS = { "handle", "width", "height", "type", "imageFileNameProvider",
                "imageDataProvider", "imageGcDrawer", "styleFlag", "alphaInfo_100", "alphaInfo_200",
                "cachedImageAtSize" };

        static boolean available() {
            return "cocoa".equals(SWT.getPlatform()) && field("handle") != null;
        }

        static void into(Image target, Image donor) {
            try {
                Object oldHandle = field("handle").get(target);
                for (String name : FIELDS) {
                    Field f = field(name);
                    if (f != null) {
                        f.set(target, f.get(donor));
                    }
                }
                field("handle").set(donor, null); // gehoert jetzt dem Ziel
                if (oldHandle != null) {
                    oldHandle.getClass().getMethod("release").invoke(oldHandle);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                if (DEBUG) {
                    e.printStackTrace();
                }
            }
        }

        private static Field field(String name) {
            try {
                Field f = Image.class.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException | RuntimeException e) {
                return null;
            }
        }
    }
}
