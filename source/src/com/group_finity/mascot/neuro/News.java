package com.group_finity.mascot.neuro;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * The board with what is new: once after every update, however it was made, until somebody closes it; and any time from the settings.
 * The texts are in the program itself (src/news.tsv, made from lines/news.txt). Somebody who has just installed the pet is not told what is different from before.
 */
final class News {
    private static final Logger log = Logger.getLogger(News.class.getName());
    private static final int WIDE = 400;
    private static JDialog open = null;                              // on the thread of the windows

    private News() {}

    static final class Item { final boolean fix; final String title, text; Item(boolean f, String a, String b) { fix = f; title = a; text = b; } }

    /** What is new in this version, in the language of the menus; nothing when the list is about another version. */
    static List<Item> items(String lang) {
        Map<String, Map<String, Item>> all = new LinkedHashMap<String, Map<String, Item>>(); String about = "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(News.class.getResourceAsStream("/news.tsv"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] c = l.split("\t", -1);
                if (c[0].equals("version")) about = c[1];
                else if (c.length > 3) all.computeIfAbsent(c[0], k -> new LinkedHashMap<String, Item>()).put(c[2], new Item(c[1].equals("fix"), c[3], c.length > 4 ? c[4] : ""));
            }
        } catch (Exception e) { log.log(Level.FINE, "news", e); }
        List<Item> l = new ArrayList<Item>();
        if (about.equals(Updater.version())) for (Map<String, Item> m : all.values()) { Item i = m.containsKey(lang) ? m.get(lang) : m.get("en"); if (i != null) l.add(i); }
        return l;
    }

    /** Is there something to tell? A new pet only notes which version it is. */
    static boolean due() {
        if (Updater.version().isEmpty() || Updater.version().equals(NeuroCfg.get("NewsSeen"))) return false;
        if (!NeuroCfg.on("LanguageChosen")) { seen(); return false; }
        return !items(Lang.menu()).isEmpty();
    }
    static void seen() { NeuroCfg.setAndStore("NewsSeen", Updater.version()); }

    /** After the start: waits until nobody plays or wants to be left alone. Not on the thread of the windows. */
    static void afterStart() throws InterruptedException {
        if (Updater.noCards || !due()) return;
        Thread.sleep(4000);
        while (Brain.quiet() || Brain.busy() || Desktop.foregroundFullscreen()) Thread.sleep(3000);
        if (due()) show();
    }

    static void show() {
        SwingUtilities.invokeLater(() -> {
            try {
                if (open != null) { open.toFront(); return; }
                final JDialog d = open = make();
                d.addWindowListener(new java.awt.event.WindowAdapter() { @Override public void windowClosed(java.awt.event.WindowEvent e) { if (open == d) open = null; seen(); } });
                d.setAutoRequestFocus(false); d.setAlwaysOnTop(true);                                  // in front of the others, but what the user is typing stays where it is
                d.setVisible(true);
            } catch (Throwable t) { open = null; log.log(Level.WARNING, "news", t); }
        });
    }

    /** The window, not on the screen yet. */
    static JDialog make() {
        final JDialog d = new JDialog((java.awt.Frame) null, Lang.t("Neuro 桌寵"), false);
        d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JPanel head = new JPanel(new BorderLayout(12, 0)); head.setBackground(NeuroSettings.SIDE); head.setBorder(new EmptyBorder(14, 20, 14, 20));
        JPanel faces = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0)); faces.setOpaque(false);
        for (String f : new String[]{"avatar_neuro_chick", "avatar_evil_wink"}) { UiArt.Avatar a = new UiArt.Avatar(f, 48, NeuroSettings.ACCENT); if (a.present()) faces.add(a); }
        head.add(faces, BorderLayout.WEST);
        JPanel name = new JPanel(); name.setOpaque(false); name.setLayout(new BoxLayout(name, BoxLayout.Y_AXIS));
        name.add(Box.createVerticalGlue()); name.add(label(Lang.t("這版更新了什麼"), Font.BOLD, 17, Color.WHITE, 0)); name.add(Box.createVerticalStrut(2));
        name.add(label("v" + Updater.version(), Font.PLAIN, 12, new Color(0x9C, 0x90, 0xB2), 0)); name.add(Box.createVerticalGlue());
        head.add(name, BorderLayout.CENTER);

        JPanel body = new JPanel(); body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS)); body.setBackground(Color.WHITE); body.setBorder(new EmptyBorder(14, 22, 12, 22));
        int part = -1;
        for (Item i : items(Lang.menu())) {
            int k = i.fix ? 1 : 0;
            if (k != part) { if (part >= 0) body.add(Box.createVerticalStrut(8)); body.add(label(Lang.t(i.fix ? "改好的" : "新功能"), Font.BOLD, 13, NeuroSettings.ACCENT, 0)); body.add(Box.createVerticalStrut(6)); part = k; }
            if (i.fix) { body.add(label("・" + i.title, Font.PLAIN, 13, NeuroSettings.TEXT, WIDE)); body.add(Box.createVerticalStrut(4)); }
            else { body.add(label(i.title, Font.BOLD, 14, NeuroSettings.TEXT, WIDE)); body.add(Box.createVerticalStrut(1)); body.add(label(i.text, Font.PLAIN, 12.5f, NeuroSettings.MUTED, WIDE)); body.add(Box.createVerticalStrut(9)); }
        }
        JScrollPane s = Light.scroll(new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER), Color.WHITE); s.setBorder(BorderFactory.createEmptyBorder()); s.setViewportBorder(null); s.getVerticalScrollBar().setUnitIncrement(16);

        JButton ok = NeuroSettings.flatButton("知道了", true); ok.addActionListener(e -> d.dispose());
        JPanel foot = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 10)); foot.setBackground(Color.WHITE); foot.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, NeuroSettings.LINE)); foot.add(ok);
        JPanel all = new JPanel(new BorderLayout()); all.add(head, BorderLayout.NORTH); all.add(s, BorderLayout.CENTER); all.add(foot, BorderLayout.SOUTH);
        d.setContentPane(all); d.getRootPane().setDefaultButton(ok); d.pack();
        Rectangle r = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds(); int most = (int) (r.height * 0.9);
        if (d.getHeight() > most) d.setSize(d.getWidth() + 18, most);                                  // a low screen: the list scrolls
        d.setResizable(false); d.setLocation(r.x + (r.width - d.getWidth()) / 2, r.y + (r.height - d.getHeight()) / 2);
        return d;
    }

    /** {@code wide} > 0: goes on in the next line there, and is exactly as high as that takes. */
    private static JLabel label(String text, int style, float size, Color c, int wide) {
        JLabel l = new JLabel(wide > 0 ? "<html>" + TalkBox.esc(text) + "</html>" : text); l.setFont(NeuroSettings.ui(style, size)); l.setForeground(c); l.setAlignmentX(Component.LEFT_ALIGNMENT); if (wide <= 0) l.setBorder(new EmptyBorder(0, 0, 0, 24));      // (room: a screen that is scaled draws letters a little wider than it says)
        if (wide > 0) { javax.swing.text.View v = (javax.swing.text.View) l.getClientProperty(javax.swing.plaf.basic.BasicHTML.propertyKey); if (v != null) { v.setSize(wide, 0); Dimension d = new Dimension(wide, (int) Math.ceil(v.getPreferredSpan(javax.swing.text.View.Y_AXIS))); l.setPreferredSize(d); l.setMinimumSize(d); l.setMaximumSize(d); } }
        return l;
    }
}
