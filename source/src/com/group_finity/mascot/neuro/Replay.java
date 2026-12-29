package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import com.group_finity.mascot.image.MascotImage;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.awt.image.IndexColorModel;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/**
 * 「錄下剛剛 10 秒」: what they have just done as a GIF without a background (photos/*.gif). Never anything of the screen: only which picture was where is remembered while they are drawn (nothing else is kept, and only for a
 * short time); the GIF is put together from their own picture files. What they said is left out, there may be the title of a window in it.
 */
final class Replay {
    private Replay() {}
    private static final Logger log = Logger.getLogger(Replay.class.getName());
    static final long SECONDS = 10, KEEP_MS = 80000;
    private static final int FRAME = 50, WIDE = 330, HIGH = 235, EDGE = 6;       // milliseconds of one picture; the largest view, in pixels of the picture files
    private static final double BIG = 2;                                       // the GIF is twice the size of the files
    static volatile boolean noCards = false; static volatile File last = null; static volatile Consumer<String> told = null;
    private static void tell(String s) { log.fine(s); Consumer<String> c = told; if (c != null) c.accept(s); }

    private static final class Seen { long t; String picture; boolean right, covered; float x, y, alpha; }      // x, y: where the picture has its corner; picture null: not there
    private static final class Crumb { float x, y, size; double angle; int bites; }
    private static final Map<Mascot, ArrayDeque<Seen>> tracks = new IdentityHashMap<Mascot, ArrayDeque<Seen>>();      // lock: tracks
    private static final ArrayDeque<Object[]> cookies = new ArrayDeque<Object[]>();                                 // {time, Crumb[]}; lock: tracks
    private static volatile long marked = 0, cleaned = 0, crumbed = 0;

    static boolean on() { return NeuroCfg.on("Replay"); }
    /** The menu or the talk box opens: what was before that is meant. */
    static void mark() { marked = System.currentTimeMillis(); }

    // ------------------------------------------------------------ remembering

    /** From the drawing thread, for everything that is new on the screen. */
    static void saw(Mascot m, MascotImage img, boolean right, double x, double y, int alpha) {
        if (!on()) return;
        Seen s = new Seen(); s.t = System.currentTimeMillis();
        if (img != null) { s.picture = Petting.name(img); if (s.picture.isEmpty()) return; s.right = right; s.x = (float) x; s.y = (float) y; s.alpha = alpha / 255f; s.covered = Wear.covered(m); }
        synchronized (tracks) {
            ArrayDeque<Seen> d = tracks.get(m); if (d == null) { if (img == null) return; tracks.put(m, d = new ArrayDeque<Seen>()); }
            d.addLast(s);
            while (d.size() > 1) { Iterator<Seen> i = d.iterator(); i.next(); if (i.next().t > s.t - KEEP_MS) break; d.pollFirst(); }      // the last one before that time stays: she has been standing there
            if (s.t - cleaned > 20000) { cleaned = s.t; for (Iterator<ArrayDeque<Seen>> i = tracks.values().iterator(); i.hasNext(); ) { Seen z = i.next().peekLast(); if (z == null || z.picture == null && z.t < s.t - KEEP_MS) i.remove(); } }
        }
    }
    static void gone(Mascot m) { saw(m, null, false, 0, 0, 0); }
    /** The cookies that lie or fly about. */
    static void crumbs(List<Cookie.Piece> l) {
        if (!on()) return;
        long t0 = System.currentTimeMillis(); if (!l.isEmpty() && t0 - crumbed < (l.size() > 60 ? 500 : 45)) return; crumbed = t0;
        List<Crumb> c = new ArrayList<Crumb>(); for (Cookie.Piece p : l) if (p.owner == null || "Tuteling".equals(Brain.base(p.owner.getImageSet()))) { Crumb k = new Crumb(); k.x = (float) p.x; k.y = (float) p.y; k.bites = p.bites; k.angle = p.angle; k.size = (float) Cookie.width(p); c.add(k); }
        long t = System.currentTimeMillis();
        synchronized (tracks) { Object[] z = cookies.peekLast(); if (z != null && c.isEmpty() && ((Crumb[]) z[1]).length == 0) return; cookies.addLast(new Object[]{t, c.toArray(new Crumb[0])}); while (cookies.size() > 1 && (Long) cookies.peekFirst()[0] < t - KEEP_MS) cookies.pollFirst(); }
    }

    // ------------------------------------------------------------ the film

    static boolean take(final Mascot near) {
        long now = System.currentTimeMillis(); final long end = now - marked < 60000 ? marked : now; marked = 0;
        final Map<Mascot, List<Seen>> all = new IdentityHashMap<Mascot, List<Seen>>(); final List<Object[]> bits;
        synchronized (tracks) { for (Map.Entry<Mascot, ArrayDeque<Seen>> e : tracks.entrySet()) all.put(e.getKey(), new ArrayList<Seen>(e.getValue())); bits = new ArrayList<Object[]>(cookies); }
        final Mascot who = near != null && all.containsKey(near) ? near : all.isEmpty() ? null : all.keySet().iterator().next();
        if (who == null) { tell("nothing"); if (!noCards) Toast.show(NeuroUi.face(near), "錄不到", Lang.t("開著「流暢動作」才錄得到：設定 → 桌寵基本"), NeuroSettings.ACCENT); return false; }
        Thread t = new Thread(() -> {
            try {
                long t0 = System.currentTimeMillis(); File f = file(); BufferedImage first = make(all, bits, who, end, f); if (first == null) { tell("nothing"); return; }
                last = f; Diary.count("photo"); tell("saved " + f.length() / 1024 + " KB in " + (System.currentTimeMillis() - t0) + " ms");
                Brain.later(0, () -> { if (!noCards) Photo.done(first, f, near, "錄好了", "背景是透明的，沒有拍到你的桌面，也沒有字幕"); Brain.sayCategory(near != null ? near : who, "replay.done", true); });
            } catch (Throwable x) { log.log(Level.WARNING, "gif", x); }
        }, "Neuro-Gif");
        t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start();
        return true;
    }
    /** By word: what has just been, not what was before some menu. */
    static void command(Mascot m) { marked = 0; take(m); }
    private static File file() {
        Photo.folder.mkdirs(); String n = new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date()); File f = new File(Photo.folder, n + ".gif");
        for (int i = 2; f.exists(); i++) f = new File(Photo.folder, n + "_" + i + ".gif"); return f;
    }
    private static Seen at(List<Seen> l, long t) { Seen r = null; for (Seen s : l) { if (s.t > t) break; r = s; } return r == null || r.picture == null ? null : r; }

    private static final Map<String, BufferedImage> files = new HashMap<String, BufferedImage>();            // lock: the class
    private static BufferedImage picture(String name) {
        BufferedImage i = files.get(name); if (i != null) return i;
        try { BufferedImage f = ImageIO.read(new File("img/" + name + ".png")); i = new BufferedImage(f.getWidth(), f.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D g = i.createGraphics(); g.drawImage(f, 0, 0, null); g.dispose(); } catch (Exception e) { i = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB_PRE); }
        files.put(name, i); return i;
    }

    static synchronized BufferedImage make(Map<Mascot, List<Seen>> all, List<Object[]> bits, Mascot who, long end, File out) throws Exception {
        final double s = Songs.scaling(); int n = (int) (SECONDS * 1000 / FRAME); long begin = end - SECONDS * 1000; files.clear();
        // from when on there was anything to see
        List<Seen> hers = all.get(who); while (n > 20 && at(hers, begin) == null) { begin += FRAME; n--; }
        // who belongs in it: everybody who has come near her
        Map<Mascot, Rectangle> area = new IdentityHashMap<Mascot, Rectangle>(); List<Mascot> cast = new ArrayList<Mascot>();
        for (Map.Entry<Mascot, List<Seen>> e : all.entrySet()) { Rectangle r = null; for (int i = 0; i < n; i++) { Seen k = at(e.getValue(), begin + i * FRAME); if (k == null) continue; Rectangle b = box(k, s); if (r == null) r = b; else r.add(b); } if (r != null) area.put(e.getKey(), r); }
        if (!area.containsKey(who)) return null; cast.add(who); Rectangle view = new Rectangle(area.get(who));
        for (boolean more = true; more; ) { more = false; for (Map.Entry<Mascot, Rectangle> e : area.entrySet()) { if (cast.contains(e.getKey())) continue; Rectangle r = new Rectangle(e.getValue()); r.grow(24, 40); if (view.intersects(r)) { cast.add(e.getKey()); view.add(e.getValue()); more = true; } } }
        cast.sort((a, b) -> (a.getImageSet().equals("Tuteling") ? 1 : 0) - (b.getImageSet().equals("Tuteling") ? 1 : 0));       // the turtle in front: it may sit on a head
        view.grow(EDGE, EDGE); boolean follows = view.width > WIDE || view.height > HIGH; int W = Math.min(WIDE, view.width), H = Math.min(HIGH, view.height); double cx = view.x, cy = view.y;
        if (follows) { Seen k = at(hers, begin); Rectangle b = box(k, s); cx = clamp(b.getCenterX() - W / 2.0, view.x, view.x + view.width - W); cy = clamp(b.getCenterY() - H / 2.0, view.y, view.y + view.height - H); }
        int w = (int) (W * BIG), h = (int) (H * BIG); String wear = Wear.now(); int[][] frames = new int[n][];
        for (int i = 0; i < n; i++) {
            long t = begin + i * FRAME; Seen me = at(hers, t);
            if (follows && me != null) {                                        // she stays in the middle half; the picture goes along softly
                Rectangle b = box(me, s); double mx = b.getCenterX() - W / 2.0, my = b.getCenterY() - H / 2.0, a = W / 5.0, c = H / 6.0; cx += (clamp(cx, mx - a, mx + a) - cx) * 0.4; cy += (clamp(cy, my - c, my + c) - cy) * 0.4;
                cx = clamp(cx, view.x, view.x + view.width - W); cy = clamp(cy, view.y, view.y + view.height - H);
            }
            BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D g = im.createGraphics(); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            Object[] now = null; for (Object[] b : bits) { if ((Long) b[0] > t) break; now = b; }
            for (Mascot m : cast) {
                Seen k = at(all.get(m), t); if (k == null || k.alpha < 0.05) continue; BufferedImage p = picture(k.picture); double x = (k.x / s - cx) * BIG, y = (k.y / s - cy) * BIG, pw = p.getWidth() * BIG, ph = p.getHeight() * BIG;
                if (k.alpha < 1) g.setComposite(java.awt.AlphaComposite.SrcOver.derive(Math.min(1, k.alpha)));
                if (k.right) g.drawImage(p, (int) Math.round(x + pw), (int) Math.round(y), (int) -pw, (int) ph, null); else g.drawImage(p, (int) Math.round(x), (int) Math.round(y), (int) pw, (int) ph, null);
                if (!k.covered) Wear.draw(g, k.picture, k.right, pw, BIG, Math.round(x), Math.round(y), wear);
                g.setComposite(java.awt.AlphaComposite.SrcOver);
            }
            if (now != null) for (Crumb c : (Crumb[]) now[1]) { double cw = c.size / s * BIG; BufferedImage sp = Cookie.sprite(c.bites, c.angle, (int) Math.round(cw)); g.drawImage(sp, (int) Math.round((c.x / s - cx) * BIG - sp.getWidth() / 2.0), (int) Math.round((c.y / s - cy) * BIG - sp.getHeight() / 2.0), null); }
            g.dispose(); int[] px = ((DataBufferInt) im.getRaster().getDataBuffer()).getData();
            for (int q = 0; q < px.length; q++) { int a = px[q] >>> 24; if (a < 120) px[q] = 0; else if (a == 255) px[q] |= 0xFF000000; else px[q] = 0xFF000000 | Math.min(255, (px[q] >> 16 & 255) * 255 / a) << 16 | Math.min(255, (px[q] >> 8 & 255) * 255 / a) << 8 | Math.min(255, (px[q] & 255) * 255 / a); }
            frames[i] = px; Thread.sleep(2);
        }
        write(frames, w, h, out); files.clear();
        BufferedImage first = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); first.setRGB(0, 0, w, h, frames[n * 2 / 3], 0, w); return first;
    }
    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
    /** Where she is, in pixels of the files; a little more on top for a hat. */
    private static Rectangle box(Seen k, double s) { BufferedImage p = picture(k.picture); int up = Wear.now().isEmpty() ? 0 : 24; return new Rectangle((int) Math.floor(k.x / s), (int) Math.floor(k.y / s) - up, p.getWidth() + 1, p.getHeight() + 1 + up); }

    // ------------------------------------------------------------ the file

    /** 255 colours for all of them (the median cut), and one for nothing. */
    private static int[] colours(int[][] frames) {
        Map<Integer, int[]> count = new HashMap<Integer, int[]>();
        for (int i = 0; i < frames.length; i += Math.max(1, frames.length / 40)) for (int p : frames[i]) if (p != 0) { int k = p >> 3 & 0x1F1F1F; int[] c = count.get(k); if (c == null) count.put(k, c = new int[4]); c[0]++; c[1] += p >> 16 & 255; c[2] += p >> 8 & 255; c[3] += p & 255; }
        List<int[]> all = new ArrayList<int[]>(); for (int[] c : count.values()) all.add(new int[]{c[1] / c[0], c[2] / c[0], c[3] / c[0], (int) Math.ceil(Math.pow(c[0], 0.6))});
        List<List<int[]>> boxes = new ArrayList<List<int[]>>(); if (!all.isEmpty()) boxes.add(all);
        while (boxes.size() < 255) {
            int best = -1, axis = 0; double most = 0;
            for (int b = 0; b < boxes.size(); b++) { if (boxes.get(b).size() < 2) continue; double sum = 0; int[] lo = {255, 255, 255}, hi = {0, 0, 0}; for (int[] c : boxes.get(b)) { sum += c[3]; for (int k = 0; k < 3; k++) { lo[k] = Math.min(lo[k], c[k]); hi[k] = Math.max(hi[k], c[k]); } } for (int k = 0; k < 3; k++) { double v = (hi[k] - lo[k]) * Math.sqrt(sum); if (v > most) { most = v; best = b; axis = k; } } }
            if (best < 0) break;
            final int ax = axis; List<int[]> b = boxes.remove(best); b.sort((p, q) -> p[ax] - q[ax]); double sum = 0, half = 0; for (int[] c : b) sum += c[3]; int cut = 1; for (int i = 0; i < b.size() - 1; i++) { half += b.get(i)[3]; cut = i + 1; if (half * 2 >= sum) break; }
            boxes.add(new ArrayList<int[]>(b.subList(0, cut))); boxes.add(new ArrayList<int[]>(b.subList(cut, b.size())));
        }
        int[] r = new int[256]; for (int i = 0; i < boxes.size(); i++) { long[] m = new long[4]; for (int[] c : boxes.get(i)) { for (int k = 0; k < 3; k++) m[k] += (long) c[k] * c[3]; m[3] += c[3]; } r[i + 1] = 0xFF000000 | (int) (m[0] / m[3]) << 16 | (int) (m[1] / m[3]) << 8 | (int) (m[2] / m[3]); }
        for (int i = boxes.size() + 1; i < 256; i++) r[i] = 0xFF000000;
        return r;
    }
    private static void write(int[][] frames, int w, int h, File out) throws Exception {
        int[] pal = colours(frames); byte[] r = new byte[256], g = new byte[256], b = new byte[256]; for (int i = 0; i < 256; i++) { r[i] = (byte) (pal[i] >> 16); g[i] = (byte) (pal[i] >> 8); b[i] = (byte) pal[i]; }
        IndexColorModel cm = new IndexColorModel(8, 256, r, g, b, 0); int[] near = new int[1 << 18]; Arrays.fill(near, -1);
        File part = new File(out.getPath() + ".part"); part.delete(); ImageWriter iw = ImageIO.getImageWritersByFormatName("gif").next();
        try (ImageOutputStream os = ImageIO.createImageOutputStream(part)) {
            iw.setOutput(os); iw.prepareWriteSequence(null);
            for (int i = 0; i < frames.length; ) {
                int same = 1; while (i + same < frames.length && same < 60 && Arrays.equals(frames[i], frames[i + same])) same++;
                int[] px = frames[i]; int x0 = w, y0 = h, x1 = -1, y1 = -1; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (px[y * w + x] != 0) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y; }
                if (x1 < 0) x0 = y0 = x1 = y1 = 0; if (i == 0) { x0 = y0 = 0; x1 = w - 1; y1 = h - 1; }       // the first one says how large it is
                BufferedImage im = new BufferedImage(x1 - x0 + 1, y1 - y0 + 1, BufferedImage.TYPE_BYTE_INDEXED, cm); byte[] d = ((DataBufferByte) im.getRaster().getDataBuffer()).getData(); int o = 0;
                for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) { int p = px[y * w + x]; if (p != 0) { int k = (p >> 18 & 63) << 12 | (p >> 10 & 63) << 6 | p >> 2 & 63, v = near[k]; if (v < 0) { long best = Long.MAX_VALUE; for (int q = 1; q < 256; q++) { int dr = (pal[q] >> 16 & 255) - (p >> 16 & 255), dg = (pal[q] >> 8 & 255) - (p >> 8 & 255), db = (pal[q] & 255) - (p & 255); long e = 3L * dr * dr + 6L * dg * dg + 2L * db * db; if (e < best) { best = e; v = q; } } near[k] = v; } d[o] = (byte) v; } o++; }
                IIOMetadata md = iw.getDefaultImageMetadata(new ImageTypeSpecifier(im), null); String fmt = md.getNativeMetadataFormatName(); IIOMetadataNode root = (IIOMetadataNode) md.getAsTree(fmt);
                IIOMetadataNode id = node(root, "ImageDescriptor"); id.setAttribute("imageLeftPosition", "" + x0); id.setAttribute("imageTopPosition", "" + y0);
                IIOMetadataNode gc = node(root, "GraphicControlExtension"); gc.setAttribute("disposalMethod", "restoreToBackgroundColor"); gc.setAttribute("userInputFlag", "FALSE"); gc.setAttribute("transparentColorFlag", "TRUE"); gc.setAttribute("transparentColorIndex", "0"); gc.setAttribute("delayTime", "" + same * FRAME / 10);
                if (i == 0) { IIOMetadataNode ap = node(root, "ApplicationExtensions"), a = new IIOMetadataNode("ApplicationExtension"); a.setAttribute("applicationID", "NETSCAPE"); a.setAttribute("authenticationCode", "2.0"); a.setUserObject(new byte[]{1, 0, 0}); ap.appendChild(a); }
                md.setFromTree(fmt, root); iw.writeToSequence(new IIOImage(im, null, md), null); i += same;
            }
            iw.endWriteSequence();
        } finally { iw.dispose(); }
        java.nio.file.Files.move(part.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
    private static IIOMetadataNode node(IIOMetadataNode root, String name) { for (int i = 0; i < root.getLength(); i++) if (root.item(i).getNodeName().equalsIgnoreCase(name)) return (IIOMetadataNode) root.item(i); IIOMetadataNode n = new IIOMetadataNode(name); root.appendChild(n); return n; }

    // ------------------------------------------------------------ by word

    private static final Pattern WISH = Pattern.compile("(?:錄|存|截|做)(?:下來?|成|個|一個)?.{0,4}(?:剛剛|剛才|動圖|gif)|(?:剛剛|剛才).{0,8}(?:錄|存)下來|\\b(?:record|save|clip|gif) (?:that|this|the last)|\\b(?:make|save).{0,12}\\bgif\\b|(?:さっきの|今の).{0,6}(?:録画|gif|ＧＩＦ)|(?:방금|아까).{0,8}(?:녹화|gif|움짤)", Pattern.CASE_INSENSITIVE), NOT = Pattern.compile("不要|別|不用|怎麼|為什麼|don'?t|how|why", Pattern.CASE_INSENSITIVE);
    static boolean wish(String text) { if (text == null || text.length() > 40 || !on()) return false; String s = S2T.convert(When.half(text)); return WISH.matcher(s).find() && !NOT.matcher(s).find(); }
}
