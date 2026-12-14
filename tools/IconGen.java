/*
 * Copyright (c) 2026 DevProjekte and contributors
 *
 * This program and the accompanying materials are made available under the
 * Eclipse Public License 2.0: https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.function.Consumer;

import javax.imageio.ImageIO;

/**
 * Draws all icons of the plugin (folders, files, ABAP objects) in the style of
 * the dark IntelliJ UI: flat shapes, thin light outline, sparing use of color.
 * Original designs, no copied graphics; only the JDK is used.
 *
 * Usage (build.sh does not run this automatically, the PNGs are in the repo):
 *   java tools/IconGen.java icons              dark theme
 *   java tools/IconGen.java icons/light light  light theme
 *
 * Grid: 16 x 16 units. Lines sit on half units so they are sharp at
 * 16 px (1 px wide) and at @2x = 32 px (2 px wide). The shapes use almost
 * the whole area so the icons look bold next to the text (as large as in
 * IntelliJ).
 */
public class IconGen {
    // Base colors as in the dark IntelliJ icons; light() swaps in the light set.
    static Color STROKE = new Color(0xCED0D6);
    static Color FILL = new Color(0x43454A);
    static Color DIM = new Color(0x6F737A);
    /** Panel background: cut-out behind badges. */
    static Color DARK = new Color(0x2B2D30);
    /** Letter on a colored square (TS); JS always uses a dark letter on yellow. */
    static Color INK = new Color(0x2B2D30);
    static final Color INK_ON_YELLOW = new Color(0x2B2D30);
    // Accents per type
    static Color BLUE = new Color(0x548AF7);
    static Color BLUE_FILL = new Color(0x25324D);
    static Color GREEN = new Color(0x5FB865);
    static Color GREEN_FILL = new Color(0x253627);
    static Color ORANGE = new Color(0xE08855);
    static Color AMBER = new Color(0xD9A343);
    static Color YELLOW = new Color(0xE5C07B);
    static Color RED = new Color(0xE06C75);
    static Color PURPLE = new Color(0xB07FE0);
    static Color PURPLE_FILL = new Color(0x3A2D4D);
    static Color TEAL = new Color(0x4FB5A5);
    static Color TEAL_FILL = new Color(0x1F3A36);

    /** Colors for the Light theme: dark outlines, pale fills, as in IntelliJ's light icons. */
    static void light() {
        STROKE = new Color(0x6C707E);
        FILL = new Color(0xEBECF0);
        DIM = new Color(0xA8ADBD);
        DARK = new Color(0xFFFFFF);
        INK = new Color(0xFFFFFF);
        BLUE = new Color(0x3574F0);
        BLUE_FILL = new Color(0xE7EFFD);
        GREEN = new Color(0x208A3C);
        GREEN_FILL = new Color(0xE3F4E6);
        ORANGE = new Color(0xD9601A);
        AMBER = new Color(0xC27D04);
        YELLOW = new Color(0xF2B53A);
        RED = new Color(0xDB3B4B);
        PURPLE = new Color(0x834DF0);
        PURPLE_FILL = new Color(0xEFE8FD);
        TEAL = new Color(0x0E8A7E);
        TEAL_FILL = new Color(0xE0F3F1);
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args.length > 0 ? args[0] : "icons");
        if (args.length > 1 && args[1].equals("light")) {
            light();
        }
        dir.mkdirs();

        // ---------- Folders
        icon(dir, "folder", g -> folder(g, STROKE, FILL));
        icon(dir, "folder_closed_project", g -> folder(g, DIM, FILL));
        icon(dir, "folder_source", g -> folder(g, BLUE, BLUE_FILL));
        icon(dir, "folder_test", g -> folder(g, GREEN, GREEN_FILL));
        icon(dir, "project", g -> {
            folder(g, STROKE, FILL);
            badge(g, BLUE);
        });
        icon(dir, "package", g -> {
            folder(g, STROKE, FILL);
            dot(g, STROKE, true);
        });
        icon(dir, "package_empty", g -> {
            folder(g, DIM, FILL);
            dot(g, DIM, false);
        });
        icon(dir, "function_group", g -> {
            folder(g, PURPLE, PURPLE_FILL);
            letterF(g, PURPLE, 6.5, 7.5);
        });
        icon(dir, "library", IconGen::library);
        icon(dir, "jar", IconGen::jar);

        // ---------- Classes and objects (circle with letter as in IntelliJ)
        icon(dir, "java", g -> circleLetter(g, BLUE, BLUE_FILL, 'C'));
        icon(dir, "classfile", g -> circleLetter(g, DIM, FILL, 'C'));
        icon(dir, "abap_class", g -> circleLetter(g, BLUE, BLUE_FILL, 'C'));
        icon(dir, "abap_interface", g -> circleLetter(g, GREEN, GREEN_FILL, 'I'));
        icon(dir, "function", g -> circleLetter(g, PURPLE, PURPLE_FILL, 'F'));

        // ---------- Files: only the colored symbol of the format, large and without a page.
        // Only plain text files (and ABAP includes) remain a page with lines.
        icon(dir, "file_text", g -> {
            page(g);
            lines(g, DIM, 3);
        });
        icon(dir, "file_xml", g -> glyph(g, 8.5, 10.75, () -> chevrons(g, ORANGE, false)));
        icon(dir, "file_html", g -> glyph(g, 8.5, 10.75, () -> chevrons(g, RED, true)));
        icon(dir, "file_json", g -> glyph(g, 8.5, 10.75, () -> braces(g, AMBER)));
        icon(dir, "file_yaml", g -> glyph(g, 8.5, 10.75, () -> yaml(g, RED)));
        icon(dir, "file_properties", g -> glyph(g, 8.25, 10.75, () -> keyValue(g, GREEN)));
        icon(dir, "file_markdown", g -> glyph(g, 8.5, 10.75, () -> letterM(g, BLUE)));
        icon(dir, "file_css", g -> glyph(g, 8.25, 10.75, () -> hash(g, PURPLE)));
        icon(dir, "file_js", g -> letterSquare(g, YELLOW, INK_ON_YELLOW, 'J'));
        icon(dir, "file_ts", g -> letterSquare(g, BLUE, INK, 'T'));
        icon(dir, "file_shell", g -> glyph(g, 8.5, 10.5, () -> prompt(g, GREEN)));
        icon(dir, "file_git", g -> glyph(g, 9.0, 10.5, () -> branch(g, ORANGE)));
        icon(dir, "file_image", g -> picture(g, TEAL));
        icon(dir, "file_table", g -> glyph(g, 8.5, 11.0, () -> grid(g, GREEN, 9.5)));
        icon(dir, "file_sql", g -> cylinder(g, BLUE, BLUE_FILL, 2.5, 1.5, 11.0, 13.0));

        // ---------- ABAP objects
        icon(dir, "abap_program", g -> glyph(g, 8.5, 10.5, () -> prompt(g, PURPLE)));
        icon(dir, "abap_include", g -> {
            page(g);
            lines(g, PURPLE, 2);
        });
        icon(dir, "cds", g -> cylinder(g, TEAL, TEAL_FILL, 2.5, 1.5, 11.0, 13.0));
        icon(dir, "cds_service", g -> {
            cylinder(g, TEAL, TEAL_FILL, 1.5, 1.5, 9.0, 11.0);
            badge(g, BLUE);
        });
        icon(dir, "behavior", g -> glyph(g, 8.5, 11.0, () -> lightning(g, AMBER)));
        icon(dir, "type", g -> glyph(g, 8.5, 11.0, () -> letterT(g, GREEN)));
        icon(dir, "table", g -> tableIcon(g, BLUE, BLUE_FILL));
        icon(dir, "message", g -> bubble(g, AMBER));
    }

    interface Painter extends Consumer<Graphics2D> {
    }

    static void icon(File dir, String name, Painter p) throws Exception {
        for (int scale = 1; scale <= 2; scale++) {
            BufferedImage img = new BufferedImage(16 * scale, 16 * scale, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.scale(scale, scale);
            g.setStroke(thin());
            p.accept(g);
            g.dispose();
            ImageIO.write(img, "png", new File(dir, name + (scale == 2 ? "@2x" : "") + ".png"));
        }
    }

    /** Magnification currently applied by glyph(); strokes keep the same width. */
    static double zoom = 1;

    static BasicStroke thin() {
        return new BasicStroke((float) (1 / zoom), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    static BasicStroke bold() {
        return new BasicStroke((float) (1.75 / zoom), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    /**
     * Draws a format symbol (designed around cx/cy in the lower part of the area)
     * magnified into the center of the whole area.
     */
    static void glyph(Graphics2D g, double cx, double cy, Runnable draw) {
        java.awt.geom.AffineTransform before = g.getTransform();
        zoom = 1.7;
        g.translate(8, 8);
        g.scale(zoom, zoom);
        g.translate(-cx, -cy);
        try {
            draw.run();
        } finally {
            zoom = 1;
            g.setTransform(before);
            g.setStroke(thin());
        }
    }

    static void fillDraw(Graphics2D g, Shape s, Color fill, Color stroke) {
        g.setColor(fill);
        g.fill(s);
        g.setColor(stroke);
        g.setStroke(thin());
        g.draw(s);
    }

    static void line(Graphics2D g, double x1, double y1, double x2, double y2) {
        g.draw(new Line2D.Double(x1, y1, x2, y2));
    }

    static void poly(Graphics2D g, double... xy) {
        Path2D p = new Path2D.Double();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) {
            p.lineTo(xy[i], xy[i + 1]);
        }
        g.draw(p);
    }

    // ------------------------------------------------------------ Folders

    /** Folder covering almost the whole area: tab at top left, body 15 x 11. */
    static void folder(Graphics2D g, Color stroke, Color fill) {
        Path2D p = new Path2D.Double();
        p.moveTo(0.5, 3.0);
        p.quadTo(0.5, 1.5, 2.0, 1.5);
        p.lineTo(5.4, 1.5);
        p.quadTo(6.0, 1.5, 6.4, 1.9);
        p.lineTo(7.6, 3.1);
        p.quadTo(8.0, 3.5, 8.6, 3.5);
        p.lineTo(14.0, 3.5);
        p.quadTo(15.5, 3.5, 15.5, 5.0);
        p.lineTo(15.5, 13.0);
        p.quadTo(15.5, 14.5, 14.0, 14.5);
        p.lineTo(2.0, 14.5);
        p.quadTo(0.5, 14.5, 0.5, 13.0);
        p.closePath();
        fillDraw(g, p, fill, stroke);
        line(g, 0.5, 5.5, 15.5, 5.5);
    }

    /** Small square at bottom right as on IntelliJ modules. */
    static void badge(Graphics2D g, Color c) {
        g.setColor(DARK);
        g.fill(new RoundRectangle2D.Double(9, 9, 7, 7, 2.5, 2.5));
        g.setColor(c);
        g.fill(new RoundRectangle2D.Double(10, 10, 5.5, 5.5, 2, 2));
    }

    /** Dot in the center: package. */
    static void dot(Graphics2D g, Color c, boolean filled) {
        g.setColor(c);
        if (filled) {
            g.fill(new Ellipse2D.Double(5.5, 7.5, 5, 5));
        } else {
            g.draw(new Ellipse2D.Double(6.0, 8.0, 4.0, 4.0));
        }
    }

    /** Library: three book spines, the right one tilted. */
    static void library(Graphics2D g) {
        RoundRectangle2D a = new RoundRectangle2D.Double(1.5, 1.5, 3.5, 13, 1.2, 1.2);
        RoundRectangle2D b = new RoundRectangle2D.Double(6.0, 1.5, 3.5, 13, 1.2, 1.2);
        fillDraw(g, a, FILL, STROKE);
        fillDraw(g, b, FILL, STROKE);
        Graphics2D r = (Graphics2D) g.create();
        r.rotate(Math.toRadians(-18), 12.8, 14.5);
        fillDraw(r, new RoundRectangle2D.Double(11.0, 2.0, 3.5, 12.5, 1.2, 1.2), FILL, STROKE);
        r.dispose();
        g.setColor(STROKE);
        line(g, 2.5, 4.5, 4.0, 4.5);
        line(g, 7.0, 4.5, 8.5, 4.5);
    }

    /** Archive (JAR): box with a zipper. */
    static void jar(Graphics2D g) {
        fillDraw(g, new RoundRectangle2D.Double(1.5, 1.5, 13, 13, 3.5, 3.5), FILL, STROKE);
        g.setColor(ORANGE);
        for (int i = 0; i < 4; i++) {
            double y = 2.5 + i * 2;
            line(g, i % 2 == 0 ? 7.5 : 8.5, y, i % 2 == 0 ? 8.5 : 9.5, y);
        }
        g.fill(new RoundRectangle2D.Double(6.5, 10, 3.5, 3, 1, 1));
    }

    // ------------------------------------------------------------ Circles with letter

    static void circleLetter(Graphics2D g, Color stroke, Color fill, char letter) {
        fillDraw(g, new Ellipse2D.Double(0.5, 0.5, 15, 15), fill, stroke);
        g.setColor(stroke);
        g.setStroke(bold());
        switch (letter) {
            case 'C' -> g.draw(new Arc2D.Double(4.75, 4.25, 7.0, 7.5, 45, 270, Arc2D.OPEN));
            case 'I' -> {
                line(g, 8, 4.25, 8, 11.75);
                line(g, 6, 4.25, 10, 4.25);
                line(g, 6, 11.75, 10, 11.75);
            }
            case 'F' -> letterF(g, stroke, 5.5, 4.25);
            default -> {
            }
        }
        g.setStroke(thin());
    }

    static void letterF(Graphics2D g, Color c, double x, double y) {
        g.setColor(c);
        g.setStroke(bold());
        poly(g, x + 4.5, y, x, y, x, y + 7.5);
        line(g, x, y + 3.5, x + 3.5, y + 3.5);
        g.setStroke(thin());
    }

    // ------------------------------------------------------------ Files

    /** Page with dog-ear, 12 x 15. */
    static void page(Graphics2D g) {
        Path2D p = new Path2D.Double();
        p.moveTo(2.5, 2.0);
        p.quadTo(2.5, 0.5, 4.0, 0.5);
        p.lineTo(9.5, 0.5);
        p.lineTo(14.5, 5.5);
        p.lineTo(14.5, 14.0);
        p.quadTo(14.5, 15.5, 13.0, 15.5);
        p.lineTo(4.0, 15.5);
        p.quadTo(2.5, 15.5, 2.5, 14.0);
        p.closePath();
        fillDraw(g, p, FILL, STROKE);
        poly(g, 9.5, 0.5, 9.5, 5.5, 14.5, 5.5);
    }

    static void lines(Graphics2D g, Color c, int count) {
        g.setColor(c);
        g.setStroke(bold());
        double[] widths = { 7, 5, 6 };
        for (int i = 0; i < count; i++) {
            double y = 8.5 + i * 2.5;
            line(g, 5.0, y, 5.0 + widths[i % 3], y);
        }
        g.setStroke(thin());
    }

    /** &lt;&gt; or &lt;/&gt; */
    static void chevrons(Graphics2D g, Color c, boolean slash) {
        g.setColor(c);
        g.setStroke(bold());
        poly(g, 6.5, 8.0, 4.5, 10.75, 6.5, 13.5);
        poly(g, 10.5, 8.0, 12.5, 10.75, 10.5, 13.5);
        if (slash) {
            line(g, 9.25, 8.0, 7.75, 13.5);
        }
        g.setStroke(thin());
    }

    static void braces(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        Path2D l = new Path2D.Double();
        l.moveTo(7.0, 7.5);
        l.quadTo(5.5, 7.5, 5.5, 9.0);
        l.quadTo(5.5, 10.5, 4.5, 10.75);
        l.quadTo(5.5, 11.0, 5.5, 12.5);
        l.quadTo(5.5, 14.0, 7.0, 14.0);
        g.draw(l);
        Path2D r = new Path2D.Double();
        r.moveTo(10.0, 7.5);
        r.quadTo(11.5, 7.5, 11.5, 9.0);
        r.quadTo(11.5, 10.5, 12.5, 10.75);
        r.quadTo(11.5, 11.0, 11.5, 12.5);
        r.quadTo(11.5, 14.0, 10.0, 14.0);
        g.draw(r);
        g.setStroke(thin());
    }

    static void yaml(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        line(g, 5.0, 8.0, 9.0, 8.0);
        line(g, 7.0, 10.75, 12.0, 10.75);
        line(g, 7.0, 13.5, 11.0, 13.5);
        g.setStroke(thin());
    }

    static void keyValue(Graphics2D g, Color c) {
        g.setColor(c);
        g.fill(new Ellipse2D.Double(4.5, 9.0, 3, 3));
        g.setStroke(bold());
        line(g, 9.0, 9.5, 12.0, 9.5);
        line(g, 9.0, 12.0, 12.0, 12.0);
        g.setStroke(thin());
    }

    static void letterM(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        poly(g, 4.75, 13.5, 4.75, 8.0, 8.5, 11.5, 12.25, 8.0, 12.25, 13.5);
        g.setStroke(thin());
    }

    static void hash(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        line(g, 7.0, 7.5, 6.0, 14.0);
        line(g, 11.0, 7.5, 10.0, 14.0);
        line(g, 4.5, 9.5, 12.5, 9.5);
        line(g, 4.0, 12.0, 12.0, 12.0);
        g.setStroke(thin());
    }

    /** Colored square over the whole area with "JS" or "TS". */
    static void letterSquare(Graphics2D g, Color c, Color ink, char first) {
        g.setColor(c);
        g.fill(new RoundRectangle2D.Double(1, 1, 14, 14, 4, 4));
        g.setColor(ink);
        g.setStroke(bold());
        if (first == 'T') {
            line(g, 3.25, 5.5, 7.25, 5.5);
            line(g, 5.25, 5.5, 5.25, 12.0);
        } else {
            Path2D j = new Path2D.Double();
            j.moveTo(6.5, 5.25);
            j.lineTo(6.5, 10.25);
            j.quadTo(6.5, 12.0, 4.75, 12.0);
            j.lineTo(3.75, 12.0);
            g.draw(j);
        }
        Path2D z = new Path2D.Double();
        z.moveTo(12.5, 6.0);
        z.quadTo(11.75, 5.25, 10.75, 5.25);
        z.quadTo(9.0, 5.25, 9.0, 6.85);
        z.quadTo(9.0, 8.1, 10.75, 8.6);
        z.quadTo(12.6, 9.1, 12.6, 10.4);
        z.quadTo(12.6, 12.0, 10.75, 12.0);
        z.quadTo(9.5, 12.0, 8.75, 11.25);
        g.draw(z);
        g.setStroke(thin());
    }

    static void prompt(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        poly(g, 5.0, 8.0, 7.75, 10.5, 5.0, 13.0);
        line(g, 9.0, 13.0, 12.0, 13.0);
        g.setStroke(thin());
    }

    static void branch(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        line(g, 6.0, 8.0, 6.0, 14.0);
        Path2D p = new Path2D.Double();
        p.moveTo(11.0, 9.0);
        p.quadTo(11.0, 12.0, 6.0, 12.0);
        g.draw(p);
        g.setStroke(thin());
        g.fill(new Ellipse2D.Double(9.5, 7.0, 3, 3));
    }

    static void picture(Graphics2D g, Color c) {
        RoundRectangle2D frame = new RoundRectangle2D.Double(1.5, 2.5, 13, 11, 3, 3);
        g.setColor(c);
        g.draw(frame);
        java.awt.Shape clip = g.getClip();
        g.clip(frame);
        g.fill(new Ellipse2D.Double(9.5, 4.5, 3, 3));
        Path2D m = new Path2D.Double();
        m.moveTo(1.5, 13.5);
        m.lineTo(6.0, 7.5);
        m.lineTo(9.5, 11.5);
        m.lineTo(11.0, 10.0);
        m.lineTo(14.5, 13.5);
        m.closePath();
        g.fill(m);
        g.setClip(clip);
    }

    static void grid(Graphics2D g, Color c, double top) {
        g.setColor(c);
        Rectangle2D r = new Rectangle2D.Double(4.5, top - 1.5, 8, 6);
        g.draw(r);
        line(g, 4.5, top + 1.5, 12.5, top + 1.5);
        line(g, 8.5, top - 1.5, 8.5, top + 4.5);
    }

    /** Database cylinder (CDS, SQL). */
    static void cylinder(Graphics2D g, Color stroke, Color fill, double x, double y, double w, double h) {
        double e = w * 0.35;
        Path2D body = new Path2D.Double();
        body.moveTo(x, y + e / 2);
        body.lineTo(x, y + h - e / 2);
        body.append(new Arc2D.Double(x, y + h - e, w, e, 180, 180, Arc2D.OPEN), true);
        body.lineTo(x + w, y + e / 2);
        g.setColor(fill);
        g.fill(new Rectangle2D.Double(x, y + e / 2, w, h - e));
        g.fill(new Ellipse2D.Double(x, y + h - e, w, e));
        g.setColor(stroke);
        g.draw(body);
        fillDraw(g, new Ellipse2D.Double(x, y, w, e), fill, stroke);
    }

    static void lightning(Graphics2D g, Color c) {
        g.setColor(c);
        Path2D p = new Path2D.Double();
        p.moveTo(9.5, 7.0);
        p.lineTo(5.5, 11.5);
        p.lineTo(8.25, 11.5);
        p.lineTo(7.0, 15.0);
        p.lineTo(11.5, 10.0);
        p.lineTo(8.75, 10.0);
        p.closePath();
        g.fill(p);
    }

    static void tableIcon(Graphics2D g, Color stroke, Color fill) {
        RoundRectangle2D r = new RoundRectangle2D.Double(0.5, 1.5, 15, 13, 3, 3);
        fillDraw(g, r, fill, stroke);
        g.setColor(stroke);
        line(g, 0.5, 5.5, 15.5, 5.5);
        line(g, 0.5, 10.0, 15.5, 10.0);
        line(g, 6.5, 5.5, 6.5, 14.5);
    }

    static void letterT(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(bold());
        line(g, 5.0, 8.0, 12.0, 8.0);
        line(g, 8.5, 8.0, 8.5, 14.0);
        g.setStroke(thin());
    }

    static void bubble(Graphics2D g, Color c) {
        Path2D p = new Path2D.Double();
        p.append(new RoundRectangle2D.Double(0.5, 1.5, 15, 10.5, 4, 4), false);
        fillDraw(g, p, FILL, STROKE);
        Path2D tail = new Path2D.Double();
        tail.moveTo(4.0, 12.0);
        tail.lineTo(3.5, 15.0);
        tail.lineTo(7.5, 12.0);
        g.setColor(FILL);
        g.fill(tail);
        g.setColor(STROKE);
        g.draw(tail);
        g.setColor(c);
        g.setStroke(bold());
        line(g, 4.0, 5.0, 12.0, 5.0);
        line(g, 4.0, 8.5, 9.5, 8.5);
        g.setStroke(thin());
    }
}
