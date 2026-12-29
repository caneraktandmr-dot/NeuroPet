package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * The right-click menu of a mascot: one small panel that never grows. On top how she feels, below it squares with a picture for what is used most;
 * a square with more behind it turns the page inside the same panel, and a long page scrolls. The entries are the JMenuItems of NeuroUi; here they are only shown.
 */
final class MenuPanel extends JPanel {
    static final int COLS = 4, TILE_W = 74, TILE_H = 64, ROW = 33, PAD = 6;
    private static final Color SOFT = new Color(0x2A, 0x23, 0x3A);
    private final Runnable close;
    private final JPanel stage = new JPanel(new BorderLayout());
    private final List<Page> back = new ArrayList<Page>();
    private final Page home;
    private Page now;

    /** What one page shows: squares (home) or lines. */
    static final class Page {
        final String title; final List<JComponent> tiles = new ArrayList<JComponent>(), rows = new ArrayList<JComponent>();
        Page(String title) { this.title = title; }
    }

    private MenuPanel(Runnable close, Page home) {
        super(new BorderLayout());
        this.close = close; this.home = home;
        putClientProperty("neuro.keep", Boolean.TRUE);
        setBackground(NeuroMenus.BG); stage.setBackground(NeuroMenus.BG);
        int lines = (home.tiles.size() + COLS - 1) / COLS;
        stage.setPreferredSize(new Dimension(COLS * TILE_W + 2 * PAD, lines * TILE_H + ROW + 2 * PAD + 10));
        add(stage, BorderLayout.CENTER);
    }

    // ------------------------------------------------------------------ putting it together

    /** @param acts what she can be told to do; @param more, @param away lines for the pages 「更多」 and 「關閉」; @param pause */
    static void fill(final JPopupMenu popup, final Mascot m, List<JMenuItem> acts, List<JMenuItem> more, List<JMenuItem> away, JMenuItem pause) {
        final String who = Brain.base(m.getImageSet());
        final Runnable close = () -> { MenuSelectionManager.defaultManager().clearSelectedPath(); popup.setVisible(false); };
        final Page home = new Page(null);
        final MenuPanel[] me = new MenuPanel[1];
        home.tiles.add(new Tile("說話", '\uE8BD', "打字給牠，例如「我在幹嘛？」「陪我聊天」；視窗裡也可以改成對大家說", () -> { close.run(); TalkBox.open(who, m); }));
        if (!Songs.all().isEmpty() || Karaoke.on()) home.tiles.add(tile(me, "唱歌", '\uE8D6', NeuroUi.songs(m, who)));
        if (NeuroCfg.on("Cookies")) home.tiles.add(tile(me, "餅乾", COOKIE, NeuroUi.cookies(m)));
        home.tiles.add(tile(me, "猜拳", '\uE7FC', NeuroUi.game(m, who)));
        home.tiles.add(tile(me, "跳舞", '\uE805', NeuroUi.dances(m)));
        home.tiles.add(tile(me, "拍照", '\uE722', NeuroUi.photo(m)));
        home.tiles.add(tile(me, "專心", '\uE916', NeuroUi.focus(m)));
        if (NeuroCfg.on("Reminders")) home.tiles.add(tile(me, "提醒", '\uEA8F', NeuroUi.later(m, who)));
        JMenu act = new JMenu("叫牠做…"); for (boolean can : new boolean[]{true, false}) for (JMenuItem i : acts) if (i.isEnabled() == can) act.add(i);     // what she cannot do just now comes last
        home.tiles.add(tile(me, "叫牠做…", '\uE76E', act));
        home.tiles.add(new Tile("閉嘴", '\uE74F', "馬上停止講話和語音，之後安靜一下子（點一下字幕也可以）", () -> { close.run(); Brain.shutUpAll(); }));
        home.tiles.add(new Tile("設定", '\uE713', null, () -> { close.run(); NeuroUi.showSettings(); }));
        JMenu rest = new JMenu("更多"); for (JMenuItem i : more) rest.add(i);
        home.tiles.add(tile(me, "更多", '\uE712', rest));
        JMenu bye = new JMenu("關閉"); for (JMenuItem i : away) bye.add(i);
        JPanel foot = new JPanel(new GridLayout(1, 2, 6, 0)); foot.setOpaque(false);
        Row p = new Row(pause, () -> { close.run(); pause.doClick(0); }), x = new Row(bye, () -> me[0].open(bye)); p.boxed = x.boxed = true;
        foot.add(p); foot.add(x);
        home.rows.add(foot);
        me[0] = new MenuPanel(close, home);
        me[0].show(home);
        popup.add(me[0]);
        NeuroMenus.prepareMascotPopup(popup, m);
        popup.registerKeyboardAction(e -> { if (!me[0].goBack()) close.run(); }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    private static Tile tile(MenuPanel[] me, String name, char icon, JMenu menu) { return new Tile(name, icon, menu.getToolTipText(), () -> me[0].open(menu)); }

    // ------------------------------------------------------------------ pages

    void open(JMenu menu) {
        Page p = new Page(menu.getText());
        for (Component c : menu.getMenuComponents()) {
            if (c instanceof JMenu) { final JMenu sub = (JMenu) c; p.rows.add(new Row(sub, () -> open(sub))); }
            else if (c instanceof JCheckBoxMenuItem) { final JCheckBoxMenuItem i = (JCheckBoxMenuItem) c; Row[] r = {null}; r[0] = new Row(i, () -> { i.doClick(0); r[0].repaint(); }); p.rows.add(r[0]); }
            else if (c instanceof JMenuItem) { final JMenuItem i = (JMenuItem) c; p.rows.add(new Row(i, () -> { close.run(); i.doClick(0); })); }
            else if (c instanceof JComponent) p.rows.add((JComponent) c);
        }
        if (now != null) back.add(now);
        show(p);
    }

    boolean goBack() {
        if (back.isEmpty()) return false;
        show(back.remove(back.size() - 1));
        return true;
    }

    private void show(Page p) {
        now = p;
        stage.removeAll();
        if (p == home) {
            JPanel in = new JPanel(new BorderLayout(0, 4)); in.setOpaque(false); in.setBorder(new EmptyBorder(PAD, PAD, PAD, PAD));
            JPanel g = new JPanel(new GridLayout(0, COLS)); g.setOpaque(false); for (JComponent t : p.tiles) g.add(t);
            in.add(g, BorderLayout.CENTER);
            for (JComponent r : p.rows) in.add(r, BorderLayout.SOUTH);
            stage.add(in, BorderLayout.CENTER);
        } else {
            JMenuItem b = new JMenuItem(p.title);
            Row head = new Row(b, this::goBack); head.head = true;
            // short names stand two in a line when there are many
            FontMetrics f = getFontMetrics(NeuroMenus.font()); int most = 0; boolean plain = true;
            for (JComponent r : p.rows) { if (r instanceof Row) most = Math.max(most, f.stringWidth(((Row) r).text())); else plain = false; }
            int wide = COLS * TILE_W, cols = plain && p.rows.size() > 7 && most + 26 <= wide / 2 ? 2 : 1;
            JPanel l = new JPanel(cols == 2 ? new GridLayout(0, 2) : new Lines()) ; l.setBackground(NeuroMenus.BG); for (JComponent r : p.rows) l.add(r);
            JPanel top = new Up(); top.add(l, BorderLayout.NORTH);
            JScrollPane s = new JScrollPane(top, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            Light.scroll(s, NeuroMenus.BG);      // the look drew a black frame round the list
            s.getVerticalScrollBar().setUnitIncrement(ROW);
            JPanel in = new JPanel(new BorderLayout(0, 2)); in.setOpaque(false); in.setBorder(new EmptyBorder(PAD, PAD, PAD, PAD));
            in.add(head, BorderLayout.NORTH); in.add(s, BorderLayout.CENTER);
            stage.add(in, BorderLayout.CENTER);
        }
        stage.revalidate(); stage.repaint();
    }

    /** As wide as the window over it: only up and down is scrolled. */
    private static final class Up extends JPanel implements javax.swing.Scrollable {
        Up() { super(new BorderLayout()); setBackground(NeuroMenus.BG); }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return ROW; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return Math.max(ROW, r.height - ROW); }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }
    /** One under the other, each as high as it likes. */
    private static final class Lines extends javax.swing.BoxLayout { Lines() { super(null, Y_AXIS); } 
        @Override public Dimension preferredLayoutSize(java.awt.Container c) { int h = 0; for (Component x : c.getComponents()) h += x.getPreferredSize().height; return new Dimension(COLS * TILE_W - 10, h); }
        @Override public Dimension minimumLayoutSize(java.awt.Container c) { return preferredLayoutSize(c); }
        @Override public Dimension maximumLayoutSize(java.awt.Container c) { return new Dimension(Integer.MAX_VALUE, preferredLayoutSize(c).height); }
        @Override public void layoutContainer(java.awt.Container c) { int y = 0; for (Component x : c.getComponents()) { int h = x.getPreferredSize().height; x.setBounds(0, y, c.getWidth(), h); y += h; } }
        @Override public float getLayoutAlignmentX(java.awt.Container c) { return 0; }
        @Override public float getLayoutAlignmentY(java.awt.Container c) { return 0; }
        @Override public void invalidateLayout(java.awt.Container c) { }
        @Override public void addLayoutComponent(String s, Component c) { }
        @Override public void addLayoutComponent(Component c, Object o) { }
        @Override public void removeLayoutComponent(Component c) { }
    }

    // ------------------------------------------------------------------ the parts

    /** Something to press. */
    abstract static class Press extends JComponent {
        boolean over, down; final Runnable run;
        Press(Runnable run, String tip) {
            this.run = run;
            if (tip != null) setToolTipText("<html><div style='width:210px'>" + Lang.t(tip) + "</div></html>");
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { over = down = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { down = true; repaint(); }
                @Override public void mouseReleased(MouseEvent e) { boolean go = down && contains(e.getPoint()) && able(); down = false; repaint(); if (go) SwingUtilities.invokeLater(Press.this.run); }
            });
        }
        boolean able() { return true; }
        abstract String text();
        static Graphics2D smooth(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            return g;
        }
        /** As much of it as there is room for. */
        static String fit(String s, FontMetrics f, int w) {
            if (f.stringWidth(s) <= w) return s;
            int n = s.length(); while (n > 1 && f.stringWidth(s.substring(0, n) + "…") > w) n--;
            return s.substring(0, n) + "…";
        }
    }

    static final char COOKIE = 1;
    private static final Font ICONS = icons();
    /** The picture font of Windows (10 and later); without it a square shows the first letter of its name. */
    private static Font icons() {
        try {
            for (String n : new String[]{"Segoe MDL2 Assets", "Segoe Fluent Icons"}) if (Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()).contains(n)) return new Font(n, Font.PLAIN, 22);
        } catch (Throwable t) { }
        return null;
    }

    static final class Tile extends Press {
        final String name; final char icon;
        Tile(String name, char icon, String tip, Runnable run) { super(run, tip); String n = Lang.t(name).replaceAll("(…|\\.\\.\\.)$", ""); this.name = n.substring(0, 1).toUpperCase() + n.substring(1); this.icon = icon; setPreferredSize(new Dimension(TILE_W, TILE_H)); }
        @Override String text() { return name; }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0); int w = getWidth(), h = getHeight();
            if (over) { g.setColor(down ? new Color(0x4A, 0x39, 0x6A) : NeuroMenus.HOVER); g.fill(new RoundRectangle2D.Double(2, 2, w - 4, h - 4, 12, 12)); }
            g.setColor(over ? Color.WHITE : new Color(0xF3, 0xB4, 0xD6));
            if (icon == COOKIE) cookie(g, w / 2.0, 23);
            else if (ICONS != null && ICONS.canDisplay(icon)) { g.setFont(ICONS); g.drawString(String.valueOf(icon), (w - g.getFontMetrics().charWidth(icon)) / 2, 34); }
            else { g.setFont(NeuroSettings.ui(Font.BOLD, 18)); String s = name.substring(0, 1); g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, 31); }
            float size = 12; g.setFont(NeuroSettings.ui(Font.PLAIN, size));
            while (size > 9.5f && g.getFontMetrics().stringWidth(name) > w - 6) g.setFont(NeuroSettings.ui(Font.PLAIN, size -= .5f));
            int cut = g.getFontMetrics().stringWidth(name) > w - 4 ? name.lastIndexOf(' ') : -1; String s = fit(cut > 0 ? name.substring(cut + 1) : name, g.getFontMetrics(), w - 4);
            if (cut > 0) { String t = fit(name.substring(0, cut), g.getFontMetrics(), w - 4); g.setColor(over ? Color.WHITE : NeuroMenus.TEXT); g.drawString(t, (w - g.getFontMetrics().stringWidth(t)) / 2, h - 16); }
            g.setColor(over ? Color.WHITE : NeuroMenus.TEXT); g.drawString(s, (w - g.getFontMetrics().stringWidth(s)) / 2, h - (cut > 0 ? 5 : 11));
            g.dispose();
        }
        /** Drawn like the pictures of the font: a round one with a bite and three crumbs of chocolate. */
        private static void cookie(Graphics2D g, double x, double y) {
            Area a = new Area(new Ellipse2D.Double(x - 10.5, y - 10.5, 21, 21));
            a.subtract(new Area(new Ellipse2D.Double(x + 3.5, y - 13.5, 11, 11)));
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)); g.draw(a);
            for (double[] c : new double[][]{{-4, -3.5}, {-2.5, 4.5}, {4, 2.5}}) g.fill(new Ellipse2D.Double(x + c[0] - 1.6, y + c[1] - 1.6, 3.2, 3.2));
        }
    }

    static final class Row extends Press {
        final JMenuItem item; boolean head, boxed;
        Row(JMenuItem item, Runnable run) { super(run, item.getToolTipText()); this.item = item; setPreferredSize(new Dimension(120, ROW)); setMinimumSize(new Dimension(20, ROW)); if (!item.isEnabled()) setCursor(Cursor.getDefaultCursor()); }
        @Override boolean able() { return item.isEnabled(); }
        @Override String text() { String s = Lang.t(item.getText()); return s == null || s.isEmpty() ? "" : s.substring(0, 1).toUpperCase() + s.substring(1); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = smooth(g0); int w = getWidth(), h = getHeight(), x = 10, end = w - 8;
            boolean lit = over && able(), danger = Boolean.TRUE.equals(item.getClientProperty(NeuroMenus.DANGER_KEY));
            if (lit || boxed) { g.setColor(lit ? down ? new Color(0x4A, 0x39, 0x6A) : NeuroMenus.HOVER : SOFT); g.fill(new RoundRectangle2D.Double(1, 1, w - 2, h - 2, 10, 10)); }
            Color c = !able() ? NeuroMenus.DISABLED : danger ? NeuroMenus.DANGER : lit || head ? Color.WHITE : NeuroMenus.TEXT;
            g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (head) { g.setColor(lit ? Color.WHITE : NeuroSettings.ACCENT); int y = h / 2; g.drawPolyline(new int[]{x + 5, x, x + 5}, new int[]{y - 5, y, y + 5}, 3); x += 16; }
            if (item instanceof JMenu && !boxed) { g.setColor(lit ? Color.WHITE : NeuroMenus.MUTED); int y = h / 2; g.drawPolyline(new int[]{end - 5, end, end - 5}, new int[]{y - 4, y, y + 4}, 3); end -= 14; }
            if (item instanceof JCheckBoxMenuItem) {                              // a small switch at the right end
                boolean on = item.isSelected(); int sw = 30, sh = 16, sy = (h - sh) / 2, sx = end - sw;
                g.setColor(on ? NeuroSettings.ACCENT : new Color(0x4A, 0x40, 0x60)); g.fill(new RoundRectangle2D.Double(sx, sy, sw, sh, sh, sh));
                g.setColor(Color.WHITE); g.fill(new Ellipse2D.Double(on ? sx + sw - sh + 2 : sx + 2, sy + 2, sh - 4, sh - 4)); end = sx - 8;
            }
            g.setColor(c); g.setFont(head ? NeuroSettings.ui(Font.BOLD, 13.5f) : NeuroMenus.font()); FontMetrics f = g.getFontMetrics(); String s = fit(text(), f, end - x);
            g.drawString(s, boxed ? Math.max(6, (w - f.stringWidth(s)) / 2) : x, (h - f.getHeight()) / 2 + f.getAscent());
            g.dispose();
        }
        @Override public String getToolTipText(MouseEvent e) { String t = super.getToolTipText(e); return t != null ? t : getFontMetrics(NeuroMenus.font()).stringWidth(text()) > getWidth() - 20 ? text() : null; }
    }
}
