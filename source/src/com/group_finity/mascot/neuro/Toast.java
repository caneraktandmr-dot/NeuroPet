package com.group_finity.mascot.neuro;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;

/**
 * Small cards in the bottom-right corner (above the taskbar); they never take the focus.
 * A notice goes away by itself; a card with buttons (see Reminders) stays until it is clicked.
 */
public final class Toast {
    /** The notice there is, and the cards that wait for a click, from the corner upwards. Only used on the event thread. */
    private static Toast notice = null;
    private java.awt.image.BufferedImage picture = null;
    private static final List<Toast> cards = new ArrayList<Toast>();

    /** The file that is dragged out of the card with its picture (always as a copy: it stays where it is), or null. */
    volatile File file = null;
    private volatile boolean dragging = false;
    /** Goes away by itself after a while, but not out of the user's hand. */
    void shutIn(long ms) { Brain.later(ms, () -> { if (dragging) shutIn(4000); else shut(); }); }
    static final class Carried implements java.awt.datatransfer.Transferable {
        final List<File> l; Carried(File f) { l = java.util.Collections.singletonList(f.getAbsoluteFile()); }
        @Override public java.awt.datatransfer.DataFlavor[] getTransferDataFlavors() { return new java.awt.datatransfer.DataFlavor[]{java.awt.datatransfer.DataFlavor.javaFileListFlavor}; }
        @Override public boolean isDataFlavorSupported(java.awt.datatransfer.DataFlavor d) { return d.equals(java.awt.datatransfer.DataFlavor.javaFileListFlavor); }
        @Override public Object getTransferData(java.awt.datatransfer.DataFlavor d) { return l; }
    }
    private void canBeDragged(final JLabel p) {
        p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        p.addMouseListener(new MouseAdapter() { });                          // a press on the picture is no click on the card
        java.awt.dnd.DragSource.getDefaultDragSource().createDefaultDragGestureRecognizer(p, java.awt.dnd.DnDConstants.ACTION_COPY, e -> {
            File f = file; if (f == null || !f.isFile()) return;
            try {
                dragging = true;
                e.startDrag(java.awt.dnd.DragSource.DefaultCopyDrop, new Carried(f), new java.awt.dnd.DragSourceAdapter() { @Override public void dragDropEnd(java.awt.dnd.DragSourceDropEvent x) { dragging = false; } });
            } catch (Throwable t) { dragging = false; }
        });
    }
    private JWindow w;
    private Timer life, anim;
    private boolean translucent;
    private volatile boolean gone = false;
    /** Which button a click beside the buttons counts as. */
    volatile int touch = 0;
    private int x, y;

    Toast() {}

    /** A notice for 5 seconds; a click closes it. */
    public static void show(final String avatar, final String title, final String text, final Color accent) {
        final Toast t = new Toast();
        SwingUtilities.invokeLater(() -> {
            try {
                if (notice != null) notice.dispose();
                notice = t;
                t.build(avatar, Lang.t(title), "<html><div style='width:230px'>" + Lang.t(text) + "</div></html>", null, accent, null, k -> t.shut());
                t.life = new Timer(5000, e -> t.shut());
                t.life.setRepeats(false);
                t.life.start();
            } catch (Throwable e) { }
        });
    }

    /** Stays until it is clicked: done gets the number of the button (0 for a click anywhere else). {@code text}: words of the user, shown as they are. */
    static Toast card(final String avatar, final String title, final String text, final String small, final Color accent, final String[] buttons, final IntConsumer done) { return card(avatar, title, text, small, accent, buttons, null, done); }
    /** {@code picture}: shown above the buttons, or null. */
    static Toast card(final String avatar, final String title, final String text, final String small, final Color accent, final String[] buttons, final java.awt.image.BufferedImage picture, final IntConsumer done) {
        final Toast t = new Toast();
        t.picture = picture;
        SwingUtilities.invokeLater(() -> {
            try {
                if (t.gone) return;
                cards.add(t);
                t.build(avatar, Lang.t(title), "<html><div style='width:230px'>" + TalkBox.esc(text).replace("\n", "<br>") + "</div></html>", small, accent, buttons, done);
            } catch (Throwable e) { }
        });
        return t;
    }

    private void build(String avatar, String title, String text, String small, final Color accent, String[] buttons, final IntConsumer done) {
        make(avatar, title, text, small, accent, buttons, done);
        fly();
    }

    /** The window with everything in it, not on the screen yet. */
    JWindow make(String avatar, String title, String text, String small, final Color accent, String[] buttons, final IntConsumer done) {
        w = new JWindow();
        w.setAlwaysOnTop(true);
        w.setFocusableWindowState(false);
        try { w.setType(Window.Type.UTILITY); } catch (Throwable t) { }
        translucent = w.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(java.awt.GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        if (translucent) w.setBackground(new Color(0, 0, 0, 0));
        JPanel card = new JPanel(new BorderLayout(12, 0)) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create();
                UiArt.quality(g);
                g.setColor(new Color(0, 0, 0, 50));
                g.fill(new RoundRectangle2D.Double(2, 4, getWidth() - 4, getHeight() - 5, 20, 20));
                g.setColor(NeuroSettings.SIDE);
                g.fill(new RoundRectangle2D.Double(0, 0, getWidth() - 4, getHeight() - 6, 20, 20));
                g.setColor(accent);
                g.fillRoundRect(0, 14, 4, getHeight() - 34, 4, 4);
                g.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(12, 14, 16, 18));
        boolean ask = buttons != null;
        UiArt.Avatar av = new UiArt.Avatar(avatar, 52, accent);
        if (av.present()) {
            if (ask) { JPanel p = new JPanel(new BorderLayout()); p.setOpaque(false); p.add(av, BorderLayout.NORTH); card.add(p, BorderLayout.WEST); }
            else card.add(av, BorderLayout.WEST);
        }
        JLabel t = new JLabel(title);
        t.setFont(NeuroSettings.ui(Font.BOLD, ask ? 12.5f : 14));
        t.setForeground(ask ? new Color(0xF2, 0x8F, 0xD0) : Color.WHITE);
        JLabel s = new JLabel(text);
        s.setFont(ask ? NeuroSettings.ui(Font.BOLD, 15) : NeuroSettings.ui(Font.PLAIN, 12));
        s.setForeground(ask ? Color.WHITE : new Color(0xCF, 0xC6, 0xDE));
        s.setBorder(new EmptyBorder(3, 0, 0, 0));
        JPanel txt = new JPanel(new BorderLayout());
        txt.setOpaque(false);
        txt.add(t, BorderLayout.NORTH);
        txt.add(s, BorderLayout.CENTER);
        if (ask) {
            JPanel below = new JPanel(new BorderLayout(0, 8));
            below.setOpaque(false);
            below.setBorder(new EmptyBorder(3, 0, 0, 0));
            JLabel m = new JLabel(small == null ? " " : small);
            m.setFont(NeuroSettings.ui(Font.PLAIN, 11.5f));
            m.setForeground(new Color(0x9C, 0x90, 0xB2));
            if (picture != null) { JLabel p = new JLabel(new javax.swing.ImageIcon(picture)); p.setHorizontalAlignment(JLabel.LEFT); try { canBeDragged(p); } catch (Throwable x) { } below.add(p, BorderLayout.NORTH); } else
            below.add(m, BorderLayout.NORTH);
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            row.setOpaque(false);
            for (int i = 0; i < buttons.length; i++) { row.add(new Press(Lang.t(buttons[i]), i == 0 ? accent : null, i, done)); row.add(javax.swing.Box.createHorizontalStrut(8)); }
            below.add(row, BorderLayout.CENTER);
            txt.add(below, BorderLayout.SOUTH);
        }
        card.add(txt, BorderLayout.CENTER);
        card.addMouseListener(new MouseAdapter() { @Override public void mousePressed(MouseEvent e) { done.accept(touch); } });
        w.setContentPane(card);
        w.pack();
        return w;
    }

    private void fly() {
        place(this);
        w.setLocation(x, y + 30);
        if (translucent) w.setOpacity(0f);
        w.setVisible(true);
        final long start = System.currentTimeMillis();
        anim = new Timer(15, e -> {
            if (w == null) { ((Timer) e.getSource()).stop(); return; }
            float p = Math.min(1f, (System.currentTimeMillis() - start) / 220f), ease = 1 - (1 - p) * (1 - p);
            w.setLocation(x, y + Math.round(30 * (1 - ease)));
            if (translucent) w.setOpacity(ease);
            if (p >= 1f) ((Timer) e.getSource()).stop();
        });
        anim.start();
    }

    /** Where everybody stands: the oldest card in the corner, the others above it, the notice on top. {@code fresh} is still on its way in. */
    private static void place(Toast fresh) {
        Rectangle wa = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        List<Toast> all = new ArrayList<Toast>(cards);
        if (notice != null) all.add(notice);
        int floor = wa.y + wa.height - 12, right = wa.x + wa.width - 16, bottom = floor, wide = 0;
        for (Toast t : all) {
            if (t.w == null) continue;
            int h = t.w.getHeight();
            if (bottom - h < wa.y + 8 && bottom < floor) { right -= wide + 10; bottom = floor; wide = 0; }       // no room above: a new column
            t.x = right - t.w.getWidth(); t.y = bottom - h;
            wide = Math.max(wide, t.w.getWidth());
            bottom -= h + 6;
            if (t != fresh && (t.anim == null || !t.anim.isRunning())) t.w.setLocation(t.x, t.y);
        }
    }

    private void dispose() {
        gone = true;
        if (life != null) life.stop();
        if (anim != null) anim.stop();
        if (w != null) w.dispose();
        w = null;
        cards.remove(this);
        if (notice == this) notice = null;
    }

    /** Takes it away. */
    void shut() { gone = true; SwingUtilities.invokeLater(() -> { dispose(); place(null); }); }

    /** A small button on the dark card. */
    private static final class Press extends JComponent {
        private final String text; private final Color fill; private boolean hover;
        Press(String text, Color fill, final int number, final IntConsumer done) {
            this.text = text; this.fill = fill;
            setFont(NeuroSettings.ui(Font.BOLD, 12));
            setPreferredSize(new Dimension(getFontMetrics(getFont()).stringWidth(text) + 24, 28));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mousePressed(MouseEvent e) { done.accept(number); }
            });
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            UiArt.quality(g);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color c = fill != null ? hover ? NeuroSettings.ACCENT_DARK : fill : hover ? new Color(0x4A, 0x3B, 0x66) : new Color(0x34, 0x2A, 0x48);
            g.setColor(c);
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g.setFont(getFont());
            g.setColor(fill != null ? Color.WHITE : NeuroSettings.SIDE_TEXT);
            g.drawString(text, 12, getHeight() / 2 + g.getFontMetrics().getAscent() / 2 - 2);
            g.dispose();
        }
    }
}
