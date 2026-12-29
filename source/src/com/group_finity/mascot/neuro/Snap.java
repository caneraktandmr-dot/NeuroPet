package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * 「跟截圖合照」: they are put on a picture of the user (a game, say) as stickers, with a white edge and a soft shadow, so that they look right on any picture. The picture comes from the clipboard, from a file the user
 * picks, or is dropped on the window. The file of the user is only read; the result is a new one in photos/. Nothing is sent anywhere, and no screenshot is made by the program.
 */
final class Snap {
    private static final Logger log = Logger.getLogger(Snap.class.getName());
    static volatile Consumer<String> told = null; static volatile File last = null; static volatile boolean noCards = false;
    private static void tell(String s) { log.fine(s); Consumer<String> c = told; if (c != null) c.accept(s); }
    private static final String[] WHO = {"Neuron", "Eviling", "Tuteling"};
    private static final int LARGEST = 4096;
    private static Snap open = null;                                          // only on the event thread

    /** One of them on the picture. x, y: the middle of the feet, high: from the feet to the top of the pose, all in pixels of the picture. */
    static final class Sticker {
        final String who; int pose; boolean flip; double x, y, high; private BufferedImage im; private String made;
        Sticker(String who, int pose, boolean flip, double x, double y, double high) { this.who = who; this.pose = pose; this.flip = flip; this.x = x; this.y = y; this.high = high; }
        /** As it is stuck on, k times the size in the picture; the feet are at the bottom in the middle, edge() above the lower side. */
        synchronized BufferedImage image(double k) {
            String key = pose + " " + flip + " " + Math.round(high * k) + " " + Wear.now(); if (im != null && key.equals(made)) return im;
            made = key; return im = sticker(Photo.pose(who, pose), flip, Math.max(24, high * k));
        }
        static double edge(double high) { return Math.max(2, high * 0.022); }
        Rectangle box(double k) { BufferedImage i = image(k); double e = 3 * edge(high * k); return new Rectangle((int) Math.round(x * k - i.getWidth() / 2.0), (int) Math.round(y * k + e - i.getHeight()), i.getWidth(), i.getHeight()); }
        boolean hit(double px, double py, double k) { Rectangle r = box(k); int a = (int) (px * k) - r.x, b = (int) (py * k) - r.y; return a >= 0 && b >= 0 && a < r.width && b < r.height && im.getRGB(a, b) >>> 24 > 120; }
    }
    /** The pose in the wanted size with a white edge round it and a soft shadow. */
    static BufferedImage sticker(BufferedImage p, boolean flip, double high) {
        double k = high / p.getHeight(), r = Sticker.edge(high); int m = (int) Math.ceil(3 * r), w = (int) Math.ceil(p.getWidth() * k), h = (int) Math.ceil(p.getHeight() * k);
        BufferedImage s = p; while (s.getHeight() > 2 * h) { BufferedImage o = new BufferedImage(s.getWidth() / 2, s.getHeight() / 2, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D g = o.createGraphics(); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); g.drawImage(s, 0, 0, o.getWidth(), o.getHeight(), null); g.dispose(); s = o; }
        int W = w + 2 * m, H = h + 2 * m; BufferedImage fig = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB_PRE); Graphics2D g = fig.createGraphics(); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (flip) g.drawImage(s, m + w, m, -w, h, null); else g.drawImage(s, m, m, w, h, null); g.dispose();
        int[] f = ((DataBufferInt) fig.getRaster().getDataBuffer()).getData(); float[] d = far(f, W, H);
        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB_PRE); int[] o = ((DataBufferInt) out.getRaster().getDataBuffer()).getData(); int sy = (int) Math.round(r * 0.7);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = y * W + x; double white = Math.max(0, Math.min(1, r + 0.5 - d[i])), q = y >= sy ? d[i - sy * W] : 1e9, t = Math.max(0, Math.min(1, 1 - (q - r * 0.6) / (r * 1.5))), dark = 0.34 * t * t * (3 - 2 * t);
            double a = white + (1 - white) * dark; int al = (int) Math.round(a * 255), wh = (int) Math.round(white * 255); int under = al << 24 | wh << 16 | wh << 8 | wh, c = f[i], ca = 255 - (c >>> 24), v = 0;
            for (int sh = 0; sh < 32; sh += 8) v |= Math.min(255, (c >>> sh & 255) + ((under >>> sh & 255) * ca + 127) / 255) << sh; o[i] = v;
        }
        return out;
    }
    /** How far every point is from the figure (two sweeps, about right). */
    private static float[] far(int[] f, int W, int H) {
        float[] d = new float[W * H]; for (int i = 0; i < d.length; i++) { int a = f[i] >>> 24; d[i] = a > 127 ? 0 : a > 8 ? 1 - a / 255f : 1e6f; }
        // nearest point, carried along
        int[] n = new int[W * H]; for (int i = 0; i < n.length; i++) n[i] = d[i] < 1e6f ? i : -1;
        for (int pass = 0; pass < 2; pass++) for (int yy = 0; yy < H; yy++) { int y = pass == 0 ? yy : H - 1 - yy; for (int dir = 0; dir < 2; dir++) for (int xx = 0; xx < W; xx++) { int x = dir == 0 ? xx : W - 1 - xx, i = y * W + x; for (int q = 0; q < 4; q++) { int dx = q == 0 ? dir == 0 ? -1 : 1 : q - 2, dy = q == 0 ? 0 : pass == 0 ? -1 : 1; int X = x + dx, Y = y + dy; if (X < 0 || Y < 0 || X >= W || Y >= H) continue; int c = n[Y * W + X]; if (c < 0) continue; float e = (float) Math.hypot(x - c % W, y - c / W) + d[c] * (d[c] < 1.01f ? 1 : 0); if (e < d[i] && i != c && n[i] != i) { d[i] = e; n[i] = c; } } } }
        return d;
    }

    // ------------------------------------------------------------ the picture

    private BufferedImage back = null; final List<Sticker> all = new ArrayList<Sticker>(); private Sticker held = null;
    private JDialog d; private final Mascot near; private final Desk desk = new Desk();
    private Snap(Mascot near) { this.near = near; }

    static BufferedImage rgb(Image i) {
        int w = i.getWidth(null), h = i.getHeight(null); if (w <= 0 || h <= 0) return null; double k = Math.min(1, (double) LARGEST / Math.max(w, h)); w = (int) (w * k); h = (int) (h * k);
        BufferedImage o = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB); Graphics2D g = o.createGraphics(); g.setColor(Color.WHITE); g.fillRect(0, 0, w, h); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC); g.drawImage(i, 0, 0, w, h, null); g.dispose(); return o;
    }
    void picture(BufferedImage im) {
        boolean first = all.isEmpty(); double was = back == null ? 1 : back.getHeight(); int ow = back == null ? 1 : back.getWidth(); back = im; int W = im.getWidth(), H = im.getHeight();
        if (first) begin(); else for (Sticker s : all) { s.x = s.x / ow * W; s.y = s.y / was * H; s.high = s.high / was * H; }
        tell("picture " + W + "x" + H); desk.repaint();
    }
    /** Those who are there now, at the lower corners; the turtle between them. */
    private void begin() {
        int W = back.getWidth(), H = back.getHeight(); double high = Math.min(H * 0.46, W * 0.34), y = H - high * 0.05;
        if (Brain.first("Neuron") != null || Brain.first("Eviling") == null) all.add(new Sticker("Neuron", 0, false, W * 0.17, y, high));
        if (Brain.first("Eviling") != null) all.add(new Sticker("Eviling", 0, true, W * 0.83, y, high));
        held = all.get(0);
    }
    private void add(String who) { if (back == null) return; int W = back.getWidth(), H = back.getHeight(); double high = all.isEmpty() ? Math.min(H * 0.46, W * 0.34) : all.get(0).high; held = new Sticker(who, Brain.rnd.nextInt(3), false, W * (0.35 + 0.3 * Brain.rnd.nextDouble()), H - high * 0.05, high); all.add(held); desk.repaint(); }
    /** The whole thing in the size of the picture. */
    BufferedImage finished() {
        BufferedImage o = new BufferedImage(back.getWidth(), back.getHeight(), BufferedImage.TYPE_INT_RGB); Graphics2D g = o.createGraphics(); g.drawImage(back, 0, 0, null);
        for (Sticker s : all) { Sticker c = new Sticker(s.who, s.pose, s.flip, s.x, s.y, s.high); Rectangle r = c.box(1); g.drawImage(c.image(1), r.x, r.y, null); }
        g.dispose(); return o;
    }
    void keep() {
        if (back == null) return;
        try {
            BufferedImage im = finished(); File f = Photo.file(); ImageIO.write(im, "png", f); last = f; Diary.count("photo"); tell("kept " + im.getWidth() + "x" + im.getHeight());
            if (!noCards) Photo.done(im, f, near, "拍好了", "你原本的截圖沒有被改");
            if (near != null) Brain.sayCategory(near, "snap.done", true);
        } catch (Exception e) { log.log(Level.WARNING, "keep", e); }
    }
    private static BufferedImage clip() {
        try { Transferable t = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null); if (t == null) return null;
            if (t.isDataFlavorSupported(DataFlavor.imageFlavor)) return rgb((Image) t.getTransferData(DataFlavor.imageFlavor));
            if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return file(((File) ((List<?>) t.getTransferData(DataFlavor.javaFileListFlavor)).get(0)));
        } catch (Throwable e) { log.log(Level.FINE, "clipboard", e); }
        return null;
    }
    private static BufferedImage file(File f) { try { BufferedImage i = f.isFile() ? ImageIO.read(f) : null; return i == null ? null : rgb(i); } catch (Throwable e) { log.log(Level.FINE, "picture", e); return null; } }

    // ------------------------------------------------------------ the window

    static void open(final Mascot near) {
        tell("opens"); if (near != null) Brain.sayCategory(near, "snap.open", true);
        if (GraphicsEnvironment.isHeadless() || noCards) return;
        final BufferedImage first = clip();
        SwingUtilities.invokeLater(() -> { try { if (open != null) open.d.dispose(); open = new Snap(near); open.build(); if (first != null) open.picture(first); } catch (Throwable t) { log.log(Level.WARNING, "snap", t); } });
    }
    /** Everything inside of the window; for the tests too. */
    JPanel inside() {
        JPanel p = new JPanel(new BorderLayout(0, 0)); p.setBackground(NeuroSettings.SIDE);
        p.add(desk, BorderLayout.CENTER);
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0)); bar.setBackground(NeuroSettings.SIDE); bar.setBorder(new EmptyBorder(10, 10, 12, 10));
        bar.add(new Press("換一張圖…", false, this::choose));
        for (final String w : WHO) bar.add(new Press("＋ " + NeuroUi.nice(w), false, () -> add(w)));
        bar.add(new Press("換姿勢", false, () -> { if (held != null) { held.pose = (held.pose + 1) % 3; desk.repaint(); } }));
        bar.add(new Press("翻面", false, () -> { if (held != null) { held.flip = !held.flip; desk.repaint(); } }));
        bar.add(new Press("拿掉", false, this::away));
        bar.add(new Press("存成圖片", true, this::keep));
        p.add(bar, BorderLayout.SOUTH); return p;
    }
    private void away() { if (held != null) { all.remove(held); held = all.isEmpty() ? null : all.get(all.size() - 1); desk.repaint(); } }
    private void build() {
        d = new JDialog((java.awt.Frame) null, Lang.t("跟截圖合照"), false); d.setContentPane(inside());
        Rectangle s = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds(); d.setSize(Math.min(1180, (int) (s.width * 0.8)), Math.min(760, (int) (s.height * 0.84))); d.setLocationRelativeTo(null);
        key(KeyStroke.getKeyStroke(KeyEvent.VK_V, KeyEvent.CTRL_DOWN_MASK), () -> { BufferedImage i = clip(); if (i != null) picture(i); }); key(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), this::away); key(KeyStroke.getKeyStroke(KeyEvent.VK_S, KeyEvent.CTRL_DOWN_MASK), this::keep); key(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), () -> d.dispose());
        new DropTarget(desk, DnDConstants.ACTION_COPY, new DropTargetAdapter() { @Override public void drop(DropTargetDropEvent e) {
            try { if (!e.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) { e.rejectDrop(); return; } e.acceptDrop(DnDConstants.ACTION_COPY); File f = (File) ((List<?>) e.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)).get(0); e.dropComplete(true); BufferedImage i = file(f); if (i != null) picture(i); } catch (Throwable t) { log.log(Level.FINE, "drop", t); }
        } }, true);
        d.setVisible(true);
    }
    private void key(KeyStroke k, final Runnable r) { d.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(k, k); d.getRootPane().getActionMap().put(k, new AbstractAction() { @Override public void actionPerformed(ActionEvent e) { r.run(); } }); }
    private void choose() {
        java.awt.FileDialog f = new java.awt.FileDialog(d, Lang.t("換一張圖…"), java.awt.FileDialog.LOAD); f.setFile("*.png;*.jpg;*.jpeg;*.bmp;*.gif"); f.setVisible(true);
        if (f.getFile() != null) { BufferedImage i = file(new File(f.getDirectory(), f.getFile())); if (i != null) picture(i); }
    }

    private final class Desk extends JComponent {
        private double k = 1, ox, oy, dx, dy;
        Desk() {
            setPreferredSize(new Dimension(1000, 600)); MouseAdapter a = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (back == null) { choose(); return; }
                    double x = (e.getX() - ox) / k, y = (e.getY() - oy) / k; Sticker s = null; for (Sticker q : all) if (q.hit(x, y, k)) s = q;
                    held = s; if (s != null) { all.remove(s); all.add(s); dx = s.x - x; dy = s.y - y; if (SwingUtilities.isRightMouseButton(e)) s.flip = !s.flip; else if (e.getClickCount() == 2) s.pose = (s.pose + 1) % 3; } repaint();
                }
                @Override public void mouseDragged(MouseEvent e) { if (held == null || back == null) return; held.x = Math.max(0, Math.min(back.getWidth(), (e.getX() - ox) / k + dx)); held.y = Math.max(held.high * 0.2, Math.min(back.getHeight() + held.high * 0.8, (e.getY() - oy) / k + dy)); repaint(); }
                @Override public void mouseWheelMoved(MouseWheelEvent e) { if (held == null || back == null) return; held.high = Math.max(back.getHeight() * 0.08, Math.min(back.getHeight() * 1.4, held.high * Math.pow(0.94, e.getPreciseWheelRotation()))); repaint(); }
            }; addMouseListener(a); addMouseMotionListener(a); addMouseWheelListener(a); setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); UiArt.quality(g); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); g.setColor(new Color(0x1E, 0x18, 0x2B)); g.fillRect(0, 0, getWidth(), getHeight());
            if (back == null) {
                String[] l = {Lang.t("按 Win＋Shift＋S 截圖，再按 Ctrl＋V 貼上"), Lang.t("也可以把圖片拖進來，或點這裡選一張")}; int y = getHeight() / 2 - 8; for (int i = 0; i < 2; i++) { g.setFont(NeuroSettings.ui(i == 0 ? Font.BOLD : Font.PLAIN, i == 0 ? 18 : 14)); g.setColor(i == 0 ? Color.WHITE : new Color(0xB4, 0xA8, 0xC8)); g.drawString(l[i], (getWidth() - g.getFontMetrics().stringWidth(l[i])) / 2, y + i * 32); } g.dispose(); return;
            }
            int pad = 14; String tip = Lang.t("拖曳移動・滾輪放大縮小・點兩下換姿勢・按右鍵翻面"); int foot = 26;
            k = Math.min((getWidth() - 2.0 * pad) / back.getWidth(), (getHeight() - 2.0 * pad - foot) / back.getHeight()); int w = (int) (back.getWidth() * k), h = (int) (back.getHeight() * k); ox = (getWidth() - w) / 2; oy = pad + (getHeight() - 2 * pad - foot - h) / 2;
            g.drawImage(back, (int) ox, (int) oy, w, h, null); Graphics2D c = (Graphics2D) g.create(); c.clipRect((int) ox, (int) oy, w, h); c.translate((int) ox, (int) oy);
            for (Sticker s : all) { Rectangle r = s.box(k); c.drawImage(s.image(k), r.x, r.y, null); } c.dispose();
            g.setFont(NeuroSettings.ui(Font.PLAIN, 12.5f)); g.setColor(new Color(0xB4, 0xA8, 0xC8)); g.drawString(tip, (getWidth() - g.getFontMetrics().stringWidth(tip)) / 2, getHeight() - 12); g.dispose();
        }
    }
    private static final class Press extends JComponent {
        final String text; final boolean main; boolean over;
        Press(String t, boolean main, final Runnable r) {
            text = Lang.t(t); this.main = main; setFont(NeuroSettings.ui(Font.BOLD, 13)); setPreferredSize(new Dimension(getFontMetrics(getFont()).stringWidth(text) + 26, 32)); setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() { @Override public void mouseEntered(MouseEvent e) { over = true; repaint(); } @Override public void mouseExited(MouseEvent e) { over = false; repaint(); } @Override public void mousePressed(MouseEvent e) { r.run(); } });
        }
        @Override protected void paintComponent(Graphics g0) { Graphics2D g = (Graphics2D) g0.create(); UiArt.quality(g); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); g.setColor(main ? over ? NeuroSettings.ACCENT_DARK : NeuroSettings.ACCENT : over ? new Color(0x4A, 0x3B, 0x66) : new Color(0x34, 0x2A, 0x48)); g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12); g.setFont(getFont()); g.setColor(main ? Color.WHITE : NeuroSettings.SIDE_TEXT); g.drawString(text, 13, getHeight() / 2 + g.getFontMetrics().getAscent() / 2 - 2); g.dispose(); }
    }
    /** For the tests: without a window. */
    static Snap quiet2(Mascot near) { return new Snap(near); }
    static Snap quiet(Mascot near, BufferedImage im) { Snap s = new Snap(near); s.picture(im); return s; }

    // ------------------------------------------------------------ by word

    private static final Pattern WISH = Pattern.compile("(?:跟|和|到|在|用|幫).{0,8}(?:截圖|畫面|遊戲圖|這張圖|這張照片)(?:上|裡)?.{0,4}(?:合照|拍照|貼|合成)|截圖合照|貼(?:到|在).{0,4}(?:截圖|畫面|圖片?)(?:上|裡)?|\\b(?:photo|picture|pose|selfie).{0,12}(?:with|in|on) (?:my|a|the|this) (?:screenshot|game)|スクショ.{0,6}(?:一緒|写真|合成|貼)|(?:스크린샷|스샷).{0,8}(?:같이|합성|사진|붙)", Pattern.CASE_INSENSITIVE);
    static boolean wish(String text) { if (text == null || text.length() > 40) return false; String s = S2T.convert(When.half(text)); return WISH.matcher(s).find() && !s.matches(".*(?:不要|別|怎麼).*"); }
}
