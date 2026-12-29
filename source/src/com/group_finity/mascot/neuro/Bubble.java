package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JComponent;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Speech text over a mascot's head.
 * <ul>
 *   <li>caption: the stream-subtitle look — white rounded text, dark outline and soft shadow, no box, centred lines;</li>
 *   <li>bubble: a speech bubble whose fill / opacity / border / text colours come from the settings.</li>
 * </ul>
 * The text sits just above the top of the character's visible pixels (not the transparent image frame), stays inside the
 * screen's work area, and types itself out over the length of the voice line.
 */
public final class Bubble {
    private static final Logger log = Logger.getLogger(Bubble.class.getName());

    // ------------------------------------------------------------------ style

    /** Everything that decides how the text looks; read from the settings or from an unsaved settings form. */
    public static final class Style {
        boolean caption;
        Font latin, cjk, dialog;
        int maxW, gap, outline;
        boolean shadow, typewriter;
        Color text, outlineC, bg, border;
        /** Two of them at once: the outline goes over into this colour. Else null. */
        Color outlineD;

        static Style current() { return from(NeuroCfg::get); }

        public static Style from(Function<String, String> cfg) {
            Style s = new Style();
            registerFonts();
            int size = clamp(parseInt(cfg.apply("BubbleFontSize"), 16), 10, 40);
            s.caption = !"bubble".equalsIgnoreCase(cfg.apply("BubbleStyle"));
            s.latin = resolve(cfg.apply("BubbleLatinFont"), size + 2, 'A');
            if (("tr".equals(cfg.apply("Language")) || "tr".equals(cfg.apply("Subtitle"))) && s.latin != null && !s.latin.canDisplay('\u011f')) {
                Font trFont = new Font("Segoe UI", Font.BOLD, size + 1);
                if (!trFont.getFamily().equals(Font.DIALOG) && trFont.canDisplay('\u011f')) s.latin = trFont;
            }
            s.cjk = resolve(cfg.apply("BubbleCjkFont"), size, '中');
            s.dialog = new Font(Font.DIALOG, Font.BOLD, size);
            s.maxW = clamp(parseInt(cfg.apply("BubbleMaxWidth"), 260), 120, 600);
            s.gap = clamp(parseInt(cfg.apply("BubbleGap"), 2), -40, 80);
            s.outline = clamp(parseInt(cfg.apply("CaptionOutlineWidth"), 3), 0, 8);
            s.shadow = !"false".equalsIgnoreCase(cfg.apply("CaptionShadow"));
            s.typewriter = !"false".equalsIgnoreCase(cfg.apply("BubbleTypewriter"));
            s.text = col(cfg.apply(s.caption ? "CaptionTextColor" : "BubbleTextColor"), s.caption ? Color.WHITE : new Color(42, 30, 60));
            s.outlineC = col(cfg.apply("CaptionOutlineColor"), new Color(27, 16, 36));
            Color bg = col(cfg.apply("BubbleBgColor"), Color.WHITE);
            int a = clamp(parseInt(cfg.apply("BubbleBgAlpha"), 94), 0, 100);
            s.bg = new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), Math.round(a * 2.55f));
            s.border = col(cfg.apply("BubbleBorderColor"), new Color(224, 74, 174));
            return s;
        }

        /** The words in the colour of whoever says them: Neuro pink, Evil red, Vedal green. {@code sets}: whose words, one or two of them. */
        Style of(Function<String, String> cfg, String... sets) {
            if ("false".equalsIgnoreCase(cfg.apply("CaptionByRole")) || sets.length == 0 || sets[0] == null) return this;
            outlineC = border = role(cfg, sets[0]);
            outlineD = sets.length > 1 ? role(cfg, sets[1]) : null;
            return this;
        }
        static Color role(Function<String, String> cfg, String set) {
            String b = Brain.base(set);
            return "Eviling".equals(b) ? col(cfg.apply("CaptionColorEviling"), new Color(179, 18, 46)) : "Tuteling".equals(b) ? col(cfg.apply("CaptionColorTuteling"), new Color(46, 139, 87)) : col(cfg.apply("CaptionColorNeuron"), new Color(216, 70, 140));
        }

        /** For the small translation under the words. (Below 12 points nobody can read a Chinese character that Windows enlarges.) */
        Style small() {
            Style s = new Style();
            int size = Math.max(12, Math.round((cjk != null ? cjk : dialog).getSize2D() * 0.8f));
            s.caption = caption; s.maxW = maxW; s.gap = gap; s.shadow = shadow; s.typewriter = typewriter; s.bg = bg; s.border = border; s.outlineC = outlineC; s.outlineD = outlineD;
            s.latin = latin == null ? null : latin.deriveFont(size + 1f);
            s.cjk = cjk == null ? null : cjk.deriveFont((float) size);
            s.dialog = dialog.deriveFont((float) size);
            s.outline = outline == 0 ? 0 : Math.max(2, Math.round(outline * 0.8f));
            s.text = caption ? mix(text, outlineC, 0.1) : mix(text, bg, 0.25);
            return s;
        }

        int pad() { return caption ? outline + 4 : 11; }
        int tail() { return caption ? 0 : 9; }

        Font fontFor(int cp) {
            boolean latinish = cp < 0x2E80 && !(cp >= 0x2000 && cp <= 0x206F && cp != 0x2026 && cp != 0x2014);
            if (latinish && latin != null && latin.canDisplay(cp)) return latin;
            if (cjk != null && cjk.canDisplay(cp)) return cjk;
            if (latin != null && latin.canDisplay(cp)) return latin;
            return dialog;
        }
    }

    static int parseInt(String s, int d) { try { return (int) Math.round(Double.parseDouble(s.trim())); } catch (Exception e) { return d; } }
    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private static Color mix(Color a, Color b, double k) {
        return new Color((int) (a.getRed() * (1 - k) + b.getRed() * k), (int) (a.getGreen() * (1 - k) + b.getGreen() * k), (int) (a.getBlue() * (1 - k) + b.getBlue() * k));
    }
    static Color col(String v, Color fb) {
        try { if (v != null && !v.trim().isEmpty()) return Color.decode(v.trim().startsWith("#") ? v.trim() : "#" + v.trim()); } catch (Exception e) { }
        return fb;
    }

    // ------------------------------------------------------------------ fonts

    private static boolean fontsRegistered = false;
    /** Bundled fonts by every name they answer to (localized family, English family, face names). */
    private static final Map<String, Font> bundled = new java.util.HashMap<String, Font>();
    private static final List<String> bundledNames = new ArrayList<String>();

    /** Registers the bundled fonts in ./fonts once. */
    static synchronized void registerFonts() {
        if (fontsRegistered) return;
        fontsRegistered = true;
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        File[] files = new File("./fonts").listFiles();
        if (files != null) for (File f : files) {
            String n = f.getName().toLowerCase();
            if (!n.endsWith(".ttf") && !n.endsWith(".otf")) continue;
            try {
                Font font = Font.createFont(Font.TRUETYPE_FONT, f);
                ge.registerFont(font);
                String en = font.getFamily(java.util.Locale.ENGLISH);
                bundledNames.add(en);
                for (String k : new String[]{font.getFamily(), en, font.getFontName(), font.getFontName(java.util.Locale.ENGLISH),
                        f.getName().replaceAll("\\.(otf|ttf)$", "")})
                    if (k != null) bundled.put(k.toLowerCase(), font);
            } catch (Throwable t) { log.log(Level.WARNING, "font " + f, t); }
        }
        // the shipped file is "GenSenRounded2TW-H" whose English family name is "GenSenRounded2 TW H"; also accept the old spelling
        Font gs = bundled.get("gensenrounded2tw-h");
        if (gs != null) { bundled.put("gensenrounded2 tw h", gs); bundled.put("gensenrounded2 tw heavy", gs); }
    }

    /** English family names of the fonts shipped in ./fonts (for the settings window). */
    public static synchronized List<String> bundledFamilies() { registerFonts(); return new ArrayList<String>(bundledNames); }

    /** Kept for callers that only want the fonts refreshed after the settings change. */
    public static void loadFonts() { registerFonts(); }

    static Font resolve(String family, int size, char probe) {
        if (family != null && !family.isEmpty()) {
            Font b;
            synchronized (Bubble.class) { b = bundled.get(family.trim().toLowerCase()); }
            if (b != null && b.canDisplay(probe)) return b.deriveFont(Font.PLAIN, (float) size);
            Font f = new Font(family, Font.PLAIN, size);
            if (!f.getFamily().equals(Font.DIALOG) && f.canDisplay(probe)) return f;
            for (Font g : GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()) {
                if (g.getFontName().equalsIgnoreCase(family) || g.getFamily().equalsIgnoreCase(family)) return g.deriveFont(Font.PLAIN, (float) size);
            }
        }
        return null;
    }

    public static Font latinFont() { return Style.current().latin; }
    public static Font cjkFont() { return Style.current().cjk; }

    // ------------------------------------------------------------------ layout

    static final class Run { final String s; final Font f; Run(String s, Font f) { this.s = s; this.f = f; } }

    static final class Layout {
        final List<List<Run>> lines = new ArrayList<List<Run>>();
        final List<Integer> widths = new ArrayList<Integer>(), heights = new ArrayList<Integer>(), ascents = new ArrayList<Integer>();
        int textW, textH, chars;
        /** 「、」 and 「。」 belong at the lower left (Japan, mainland China); the font has them in the middle, as in Taiwan. */
        boolean low;
        /** The small translation, with its own style; or null. {@code space}: between the words and the translation. */
        Layout under;
        Style style;
        int space;
        int allW() { return under == null ? textW : Math.max(textW, under.textW); }
        int allH() { return under == null ? textH : textH + space + under.textH; }
    }

    interface FontMetricsSource { int width(Font f, String s); }

    private static final String CLOSERS = "，。！？、」』）》】〉…!?,.:;：；～~ー々っゃゅょぁぃぅぇぉッャュョァィゥェォ”’)]%°", OPENERS = "「『（《【〈“‘([";

    /** Part of a word that is not divided: Latin and Korean ones. */
    private static boolean wordy(int cp) { return cp < 0x2E80 && !Character.isWhitespace(cp) && OPENERS.indexOf(cp) < 0 || cp >= 0xAC00 && cp <= 0xD7A3; }
    private static boolean hiragana(int cp) { return cp >= 0x3041 && cp <= 0x309f; }

    /** May a line end between these two characters? {@code ja}: Japanese is divided before a word, not in the middle of its ending. */
    private static boolean mayBreak(int a, int b, boolean ja) {
        if (a == ' ') return true;
        if (b == ' ' || CLOSERS.indexOf(b) >= 0 || OPENERS.indexOf(a) >= 0 || wordy(a) && wordy(b)) return false;
        return !ja || CLOSERS.indexOf(a) >= 0 && a != 'ー' && "っゃゅょッャュョ々".indexOf(a) < 0 || hiragana(a) && !hiragana(b);
    }

    /** Divides text into lines of at most maxW and these into pieces of the same font. Words stay whole, closing punctuation stays with what it closes. */
    static List<List<Run>> wrap(String text, Style st, FontMetricsSource fm) {
        List<List<Run>> l = nice(text, st, st.maxW, fm);
        if (l.size() < 2 || width(l, fm) > st.maxW * 0.3) return l;
        for (int w = st.maxW * 19 / 20; w > st.maxW / 2; w -= Math.max(2, st.maxW / 20)) {       // one or two characters alone in the last line: all of them a bit narrower
            List<List<Run>> n = nice(text, st, w, fm);
            if (n.size() > l.size()) break;
            l = n;
            if (width(l, fm) > w * 0.5) break;
        }
        return l;
    }
    /** Lines end after a comma or a full stop, when that does not need more of them. */
    private static List<List<Run>> nice(String text, Style st, int maxW, FontMetricsSource fm) {
        List<List<Run>> l = wrap(text, st, maxW, false, fm), p = l.size() < 2 ? l : wrap(text, st, maxW, true, fm);
        return p.size() == l.size() ? p : l;
    }
    private static int width(List<List<Run>> l, FontMetricsSource fm) { int w = 0; for (Run r : l.get(l.size() - 1)) w += fm.width(r.f, r.s); return w; }

    private static List<List<Run>> wrap(String text, Style st, int maxW, boolean comma, FontMetricsSource fm) {
        List<List<Run>> out = new ArrayList<List<Run>>();
        boolean ja = text.codePoints().anyMatch(c -> hiragana(c) || c >= 0x30a1 && c <= 0x30fa);
        for (String part : text.split("\n")) {
            int[] c = part.codePoints().toArray();
            int from = 0;
            while (from < c.length) {
                if (c[from] == ' ' && from > 0) { from++; continue; }                   // no line begins with a space
                int to = from, good = -1, w = 0;
                Font f = null;
                StringBuilder run = new StringBuilder();
                int done = 0;                                                            // width of the pieces before this one
                while (to < c.length) {
                    Font g = st.fontFor(c[to]);
                    if (g != f) { done = w; run.setLength(0); f = g; }
                    run.appendCodePoint(c[to]);
                    w = done + fm.width(f, run.toString());
                    if (w > maxW && to > from && c[to] != ' ' && CLOSERS.indexOf(c[to]) < 0) break;
                    to++;
                    if (to < c.length && mayBreak(c[to - 1], c[to], ja)) good = to;
                }
                if (to < c.length) {
                    if (good > from && (!ja || good - from > (to - from) / 3)) to = good;
                    else if (ja) while (to - 1 > from && !mayBreak(c[to - 1], c[to], false)) to--;
                    if (comma) for (int k = to; k > from + (to - from) / 2; k--) if ("，。！？、…；：,.!?".indexOf(c[k - 1]) >= 0 && mayBreak(c[k - 1], c[k], ja)) { to = k; break; }
                }
                List<Run> line = new ArrayList<Run>();
                int end = to;
                while (end > from && c[end - 1] == ' ') end--;
                for (int i = from, k; i < end; i = k) {
                    Font g = st.fontFor(c[i]);
                    for (k = i + 1; k < end && st.fontFor(c[k]) == g; k++) { }
                    line.add(new Run(new String(c, i, k - i), g));
                }
                if (!line.isEmpty()) out.add(line);
                from = to;
            }
        }
        return out;
    }

    /** The words and, smaller, their translation (or null) under them. */
    static Layout layout(String text, String small, Style st) {
        Layout L = layout(text, st);
        L.low = low(text, Lang.text());
        if (small != null && !small.trim().isEmpty()) {
            Style s = st.small(); L.under = layout(small, s); L.under.style = s; L.under.low = low(small, Lang.small());
            int last = L.lines.size() - 1;                               // the characters reach down to the very end of their line, Latin letters do not
            if (last >= 0) L.space = Math.max(0, Math.round(st.cjk.getSize2D() * 0.32f) - (L.heights.get(last) - L.ascents.get(last)));
        }
        return L;
    }

    private static boolean low(String text, String lang) { String l = Lang.typed(text); return l.equals("ja") || l.equals("zh") && "zh-CN".equals(lang); }

    static Layout layout(String text, Style st) {
        BufferedImage scratch = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        final Graphics2D sg = scratch.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        Layout L = new Layout();
        try {
            L.lines.addAll(wrap(text, st, (f, s) -> sg.getFontMetrics(f).stringWidth(s)));
            for (List<Run> l : L.lines) {
                int lw = 0, lh = 0, asc = 0;
                for (Run r : l) { FontMetrics m = sg.getFontMetrics(r.f); lw += m.stringWidth(r.s); lh = Math.max(lh, m.getAscent() + m.getDescent()); asc = Math.max(asc, m.getAscent()); L.chars += r.s.codePointCount(0, r.s.length()); }
                if (lh == 0) { FontMetrics m = sg.getFontMetrics(st.dialog); lh = m.getAscent() + m.getDescent(); asc = m.getAscent(); }
                L.widths.add(lw); L.heights.add(lh); L.ascents.add(asc);
                L.textW = Math.max(L.textW, lw); L.textH += lh;
            }
        } finally { sg.dispose(); }
        return L;
    }

    // ------------------------------------------------------------------ painting (shared by the window and the settings preview)

    /** Paints the text block into a w x h area; tailX is where the bubble tail points (bubble style only). */
    static void paint(Graphics2D g, Style st, Layout L, int w, int h, int tailX, boolean tailDown, int reveal) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        int pad = st.pad(), tail = st.tail();
        int top = (!st.caption && !tailDown) ? tail : 0;
        if (!st.caption) {
            Shape s = bubbleShape(w, h, tail, tailX, tailDown);
            g.setColor(new Color(0, 0, 0, 40));
            g.fill(AffineTransform.getTranslateInstance(0, 2).createTransformedShape(s));
            g.setColor(st.bg);
            g.fill(s);
            g.setColor(st.border);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
        }
        int y = words(g, st, L, w, top + pad, reveal);
        if (L.under != null) words(g, L.under.style, L.under, w, y + L.space, reveal < 0 ? -1 : (int) Math.ceil(L.under.chars * (double) reveal / Math.max(1, L.chars)));
    }

    /** One block of centred lines from y downwards; returns where it ends. {@code reveal}: how many characters are there already, or -1. */
    private static int words(Graphics2D g, Style st, Layout L, int w, int y, int reveal) {
        FontRenderContext frc = g.getFontRenderContext();
        int left = reveal < 0 ? Integer.MAX_VALUE : reveal, end = y + L.textH;
        for (int li = 0; li < L.lines.size() && left > 0; li++) {
            List<Run> l = L.lines.get(li);
            int x = (w - L.widths.get(li)) / 2;          // every line centred, like the stream subtitles
            int base = y + L.ascents.get(li);
            for (Run r : l) {
                if (left <= 0) break;
                int n = r.s.codePointCount(0, r.s.length());
                String part = n <= left ? r.s : r.s.substring(0, r.s.offsetByCodePoints(0, left));
                left -= Math.min(n, left);
                GlyphVector gv = r.f.createGlyphVector(frc, part);
                if (L.low && r.f == st.cjk) for (int i = 0; i < part.length() && gv.getNumGlyphs() == part.length(); i++) {
                    if ("、。，．".indexOf(part.charAt(i)) < 0) continue;
                    java.awt.geom.Point2D p = gv.getGlyphPosition(i);
                    java.awt.geom.Rectangle2D b = gv.getGlyphOutline(i).getBounds2D();
                    gv.setGlyphPosition(i, new java.awt.geom.Point2D.Double(p.getX() * 2 - b.getX() + r.f.getSize2D() * 0.07, p.getY() + r.f.getSize2D() * 0.07 - b.getMaxY()));
                }
                Shape glyphs = gv.getOutline(x, base);
                if (st.caption) {
                    if (st.shadow) {
                        g.setColor(new Color(0, 0, 0, 90));
                        Shape sh = AffineTransform.getTranslateInstance(1.2, 2.2).createTransformedShape(glyphs);
                        if (st.outline > 0) { g.setStroke(new BasicStroke(st.outline * 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(sh); }
                        g.fill(sh);
                    }
                    if (st.outline > 0) {
                        if (st.outlineD == null) g.setColor(st.outlineC);
                        else { float a = (w - L.widths.get(li)) / 2f, b = L.widths.get(li); g.setPaint(new java.awt.GradientPaint(a + b * 0.35f, 0, st.outlineC, a + b * 0.65f + 1, 0, st.outlineD)); }
                        g.setStroke(new BasicStroke(st.outline * 2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        g.draw(glyphs);
                    }
                }
                g.setColor(st.text);
                g.fill(glyphs);
                x += g.getFontMetrics(r.f).stringWidth(r.s);
            }
            y += L.heights.get(li);
        }
        return end;
    }

    static Shape bubbleShape(int w, int h, int tail, int tailX, boolean tailDown) {
        int bodyTop = tailDown ? 1 : tail, bodyH = h - tail - 3;
        Area a = new Area(new RoundRectangle2D.Double(1, bodyTop, w - 3, bodyH, 20, 20));
        int tx = clamp(tailX, 16, w - 16);
        Path2D p = new Path2D.Double();
        if (tailDown) { int yb = bodyTop + bodyH - 1; p.moveTo(tx - 7, yb); p.lineTo(tx + 7, yb); p.lineTo(tx, h - 2); }
        else { p.moveTo(tx - 7, bodyTop + 1); p.lineTo(tx + 7, bodyTop + 1); p.lineTo(tx, 1); }
        p.closePath();
        a.add(new Area(p));
        return a;
    }

    /** Renders a preview for the settings window. */
    public static BufferedImage preview(String text, Style st, Color backdrop) { return preview(text, null, st); }

    static BufferedImage preview(String text, String small, Style st) {
        Layout L = layout(text, small, st);
        int pad = st.pad(), w = Math.max(60, L.allW() + pad * 2 + 4), h = L.allH() + pad * 2 + st.tail();
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        try { paint(g, st, L, w, h, w / 2, true, -1); } finally { g.dispose(); }
        return img;
    }

    // ------------------------------------------------------------------ where the character's head is

    private static final Map<Object, Rectangle> opaqueCache = new WeakHashMap<Object, Rectangle>();
    private static Field managedField;

    /** Visible (non-transparent) part of the mascot's current frame, in screen coordinates. */
    static Rectangle visibleBounds(Mascot m) {
        Rectangle b = Smooth.bounds(m);
        try {
            Object ni = m.getImage().getImage();
            Rectangle rel;
            synchronized (opaqueCache) { rel = opaqueCache.get(ni); }
            if (rel == null) {
                BufferedImage bi = managed(ni);
                rel = bi == null ? null : opaque(bi);
                if (rel == null) rel = new Rectangle(0, 0, b.width, b.height);
                synchronized (opaqueCache) { opaqueCache.put(ni, rel); }
            }
            double sx = bi(ni) > 0 ? (double) b.width / bi(ni) : 1.0;
            double sy = bh(ni) > 0 ? (double) b.height / bh(ni) : 1.0;
            int hat = Wear.above(m, rel.y);                       // the hat stands out above the head
            return new Rectangle(b.x + (int) Math.round(rel.x * sx), b.y + (int) Math.round(rel.y * sy) - hat,
                Math.max(1, (int) Math.round(rel.width * sx)), Math.max(1, (int) Math.round(rel.height * sy)) + hat);
        } catch (Throwable t) { return b; }
    }

    private static int bi(Object ni) { try { return ((java.awt.Image) ni).getWidth(null); } catch (Throwable t) { return -1; } }
    private static int bh(Object ni) { try { return ((java.awt.Image) ni).getHeight(null); } catch (Throwable t) { return -1; } }

    static BufferedImage managed(Object ni) {
        try {
            if (ni instanceof BufferedImage) return (BufferedImage) ni;
            if (managedField == null || managedField.getDeclaringClass() != ni.getClass()) {
                Field f = null;
                for (Class<?> c = ni.getClass(); c != null && f == null; c = c.getSuperclass())
                    for (Field x : c.getDeclaredFields()) if (BufferedImage.class.isAssignableFrom(x.getType())) { f = x; break; }
                if (f == null) return null;
                f.setAccessible(true);
                managedField = f;
            }
            return (BufferedImage) managedField.get(ni);
        } catch (Throwable t) { return null; }
    }

    /** Bounding box of pixels with alpha > 40 (top = head). The horizontal centre is taken from the top quarter, i.e. the head. */
    static Rectangle opaque(BufferedImage bi) {
        int w = bi.getWidth(), h = bi.getHeight(), top = -1, bottom = -1, minX = w, maxX = -1;
        for (int y = 0; y < h; y++) {
            int cnt = 0;
            for (int x = 0; x < w; x++) if ((bi.getRGB(x, y) >>> 24) > 40) { cnt++; if (x < minX) minX = x; if (x > maxX) maxX = x; }
            if (cnt >= 2) { if (top < 0) top = y; bottom = y; }
        }
        if (top < 0) return null;
        int headEnd = top + Math.max(4, (bottom - top) / 4), hMin = w, hMax = -1;
        for (int y = top; y <= headEnd; y++) for (int x = 0; x < w; x++) if ((bi.getRGB(x, y) >>> 24) > 40) { if (x < hMin) hMin = x; if (x > hMax) hMax = x; }
        int cx = hMax >= hMin ? (hMin + hMax) / 2 : (minX + maxX) / 2;
        int half = Math.max(maxX - cx, cx - minX);
        return new Rectangle(cx - half, top, half * 2 + 1, bottom - top + 1);   // centred on the head
    }

    /** Work area (screen minus taskbar) of the screen that contains p. */
    static Rectangle workArea(Point p) {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsConfiguration best = null;
        for (GraphicsDevice d : ge.getScreenDevices()) {
            GraphicsConfiguration gc = d.getDefaultConfiguration();
            if (gc.getBounds().contains(p)) { best = gc; break; }
        }
        if (best == null) best = ge.getDefaultScreenDevice().getDefaultConfiguration();
        Rectangle r = new Rectangle(best.getBounds());
        try {
            Insets in = Toolkit.getDefaultToolkit().getScreenInsets(best);
            r.x += in.left; r.y += in.top; r.width -= in.left + in.right; r.height -= in.top + in.bottom;
        } catch (Throwable t) { }
        return r;
    }

    // ------------------------------------------------------------------ the window

    private static final List<Bubble> visible = new java.util.concurrent.CopyOnWriteArrayList<Bubble>();

    private final JWindow win;
    private final Canvas canvas;
    private final Runnable onClick;
    private final boolean translucent;
    private WeakReference<Mascot> owner = new WeakReference<Mascot>(null);
    private boolean owned = false;
    /** For the words of a song: whose they are, and how wide a line may be. */
    volatile String[] whose; int wide;
    /** For the voices behind: smaller, and always right over this one while that is there. */
    Bubble over;
    private volatile boolean dead = false;
    private Style style;
    private Layout lay;
    private int w = 60, h = 40, tailX = 30;
    private boolean tailDown = true;
    private long revealStart, revealMs;
    private final Timer revealTimer;

    public Bubble(Runnable onClick) {
        this.onClick = onClick;
        win = new JWindow();
        win.setAlwaysOnTop(true);
        win.setFocusableWindowState(false);
        try { win.setType(Window.Type.UTILITY); } catch (Throwable t) { }
        GraphicsDevice gd = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        translucent = gd.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        if (translucent) win.setBackground(new Color(0, 0, 0, 0));
        if (mockUnseen) win.setOpacity(0f);
        canvas = new Canvas();
        canvas.setOpaque(false);
        win.setContentPane(canvas);
        canvas.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { if (Bubble.this.onClick != null) Bubble.this.onClick.run(); }
        });
        revealTimer = new Timer(35, e -> {
            canvas.repaint();
            if (System.currentTimeMillis() - revealStart >= revealMs) ((Timer) e.getSource()).stop();
        });
    }

    /** Old entry point (no mascot known): shows above the given bounds. */
    public void show(final String text, final Rectangle mascotBounds) { show(text, null, mascotBounds, 0); }

    /**
     * Shows text above the mascot. speakMs = how long the voice line lasts (0 = unknown); the text types itself out over
     * that time when 「逐字出現」 is on.
     */
    public void show(final String text, final Mascot m, final Rectangle fallbackBounds, final long speakMs) { show(text, null, m, fallbackBounds, speakMs); }

    /** {@code small}: the translation under it, or null. */
    void show(final String text, final String small, final Mascot m, final Rectangle fallbackBounds, final long speakMs) {
        SwingUtilities.invokeLater(() -> {
            try {
                if (dead || m != null && Brain.left(m)) return;   // it has gone while this was waiting
                owner = new WeakReference<Mascot>(m);
                owned = m != null;
                style = Style.current().of(NeuroCfg::get, whose != null ? whose : m != null ? new String[]{m.getImageSet()} : new String[0]);
                if (over != null) style = style.small();
                if (wide > 0) style.maxW = Math.max(style.maxW, wide);
                if (!translucent) style.caption = false;          // captions need per-pixel transparency
                lay = layout(text, small, style);
                int pad = style.pad();
                w = Math.max(48, lay.allW() + pad * 2 + 4);
                h = lay.allH() + pad * 2 + style.tail();
                win.setSize(w, h);
                long natural = 250 + Lang.weight(text) * 75L;      // ≈13 字／秒 when there is no voice
                revealMs = !style.typewriter ? 0 : whose != null ? speakMs : Math.max(300, Math.min(speakMs > 0 ? (long) (speakMs * 0.9) : natural, 9000));
                revealStart = System.currentTimeMillis();
                visible.remove(this);
                visible.add(this);
                place(m != null ? null : fallbackBounds);
                if (!translucent) { try { win.setShape(bubbleShape(w, h, style.tail(), tailX, tailDown)); } catch (Throwable t) { } }
                canvas.repaint();
                if (!win.isVisible()) win.setVisible(true);
                if (revealMs > 0) revealTimer.restart(); else revealTimer.stop();
            } catch (Throwable t) {
                log.log(Level.FINE, "bubble show", t);
            }
        });
    }

    int revealCount() {
        if (lay == null) return 0;
        if (revealMs <= 0) return -1;
        long el = System.currentTimeMillis() - revealStart;
        if (el >= revealMs) return -1;
        return (int) Math.max(1, Math.ceil(lay.chars * (double) el / revealMs));
    }

    /** Positions the text just above the head (or below the feet if there is no room), inside the work area. */
    void place(Rectangle fallback) {
        if (style == null) return;
        Mascot m = owner.get();
        Rectangle vis = m != null ? visibleBounds(m) : fallback;
        if (vis == null) return;
        Mascot hat = m == null ? null : HeadSeat.above(m);                                          // the turtle on her head
        if (hat != null) { int top = Math.min(vis.y, visibleBounds(hat).y); vis = new Rectangle(vis.x, top, vis.width, vis.y + vis.height - top); }
        int headX = vis.x + vis.width / 2;
        Rectangle wa = workArea(new Point(headX, vis.y + Math.min(vis.height, 40)));
        int gap = style.gap;
        // above the head by default; the caption overlaps the hair a little so it reads as "on" the character
        int yAbove = vis.y - h - gap + (style.caption ? Math.min(6, vis.height / 10) : 0);
        int yBelow = vis.y + vis.height + gap;
        boolean above = yAbove >= wa.y || yBelow + h > wa.y + wa.height;
        int y = above ? yAbove : yBelow;
        int x = headX - w / 2;
        // keep clear of bubbles that are already up: move up (or down) by their height, at most twice
        Rectangle me = new Rectangle(x, y, w, h);
        if (over != null && over.win.isVisible()) { Rectangle r = over.win.getBounds(); int in = style.caption ? style.pad() : -2; me.x = r.x + (r.width - w) / 2; me.y = r.y - h + in >= wa.y ? r.y - h + in : r.y + r.height - in; }
        else for (int k = 0; k < 2; k++) {
            boolean moved = false;
            for (Bubble o : visible) {
                if (o == this || o.over == this || !o.win.isVisible() || visible.indexOf(o) > visible.indexOf(this)) continue;
                Rectangle r = o.win.getBounds();
                if (r.intersects(me)) { me.y = above ? r.y - h - 2 : r.y + r.height + 2; moved = true; }
            }
            if (!moved) break;
        }
        x = clamp(me.x, wa.x, wa.x + wa.width - w);
        y = clamp(me.y, wa.y, wa.y + wa.height - h);
        boolean down = above;
        int tx = headX - x;
        boolean tail = !style.caption && (down != tailDown || tx != tailX), reshape = tail && !translucent;
        tailDown = down;
        tailX = tx;
        if (reshape) { try { win.setShape(bubbleShape(w, h, style.tail(), tailX, tailDown)); } catch (Throwable t) { } }
        if (win.getX() != x || win.getY() != y) win.setLocation(x, y);
        if (tail) canvas.repaint();
    }

    private final java.util.concurrent.atomic.AtomicBoolean placing = new java.util.concurrent.atomic.AtomicBoolean();

    /** Called from the animation loop: keep following the character. */
    public void follow(final Mascot m) {
        if (!win.isVisible() || !placing.compareAndSet(false, true)) return;
        SwingUtilities.invokeLater(() -> { placing.set(false); try { place(null); } catch (Throwable t) { } });
    }

    /** Old signature, kept for callers that only know the bounds. */
    public void follow(final Rectangle mb) {
        if (!win.isVisible()) return;
        SwingUtilities.invokeLater(() -> { try { if (owner.get() != null) place(null); else place(mb); } catch (Throwable t) { } });
    }

    public void hide() {
        visible.remove(this);
        SwingUtilities.invokeLater(() -> { try { revealTimer.stop(); win.setVisible(false); } catch (Throwable t) { } });
    }

    public boolean isShowing() { return win.isVisible(); }

    /** Once a second: takes away the words of anybody who is not there any more. */
    static void sweep() {
        for (Bubble b : visible) {
            Mascot m = b.owner.get();
            if (b.owned && (m == null || Brain.left(m))) b.dispose();
        }
    }

    /** Test hook: the words are there, but so transparent that nobody sees them. */
    static volatile boolean mockUnseen = false;
    /** Test hook: how many are on the screen. */
    static int showing() { int n = 0; for (Bubble b : visible) if (b.win.isVisible()) n++; return n; }

    /** Test hook: where the words of a song are, the ones in front first. */
    static Rectangle[] where() { List<Rectangle> l = new ArrayList<Rectangle>(); for (Bubble b : visible) if (b.whose != null && b.win.isVisible()) l.add(b.over == null ? 0 : l.size(), b.win.getBounds()); return l.toArray(new Rectangle[0]); }

    public void dispose() {
        dead = true;
        visible.remove(this);
        SwingUtilities.invokeLater(() -> { try { revealTimer.stop(); win.dispose(); } catch (Throwable t) { } });
    }

    final class Canvas extends JComponent {
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            try {
                if (translucent) { g.setComposite(AlphaComposite.Clear); g.fillRect(0, 0, getWidth(), getHeight()); g.setComposite(AlphaComposite.SrcOver); }
                if (style != null && lay != null) Bubble.paint(g, style, lay, w, h, tailX, tailDown, revealCount());
            } finally { g.dispose(); }
        }
    }
}
