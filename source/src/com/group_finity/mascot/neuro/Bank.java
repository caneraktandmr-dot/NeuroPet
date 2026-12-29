package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * The cookie accounts: what is won at paper, scissors, stone and what is stolen goes from one to the other (conf/cookies.tsv, only on this PC). What the user takes from Evil she wants back:
 * she comes for it now and then, and who refuses pays interest. A cookie that is given back is booked back.
 */
final class Bank {
    private Bank() {}
    private static final Logger log = Logger.getLogger(Bank.class.getName());
    static final String YOU = "you", DEBT = "debt";
    static final String[] ALL = {YOU, "Neuron", "Eviling", "Tuteling"};
    /** Test hooks. */
    static File file = new File("./conf/cookies.tsv");
    static volatile long GAP_MS = 25 * 60000L, AFTER_MS = 6 * 60000L, WAIT_MS = 30000;
    static volatile double chance = 1 / 240.0;
    static volatile boolean noCards = false;
    static volatile Consumer<String> told = null;
    private static void tell(String s) { log.fine(s); Consumer<String> c = told; if (c != null) c.accept(s); }

    private static Map<String, Integer> of = null;                         // lock: the class
    private static volatile long last = 0, stolen = 0;
    private static volatile boolean asking = false;
    private static volatile Toast card = null;

    static boolean on() { return Cookie.on() && NeuroCfg.on("CookieBank"); }

    // ------------------------------------------------------------ the book

    private static void load() {
        if (of != null) return;
        of = new LinkedHashMap<String, Integer>();
        if (!file.isFile()) return;
        try {
            for (String x : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String[] p = x.split("\t");
                if (x.startsWith("#") || p.length != 2) continue;
                try { of.put(p[0], Math.max(-9999, Math.min(9999, Integer.parseInt(p[1].trim())))); } catch (NumberFormatException e) { }
            }
        } catch (Exception e) { log.log(Level.WARNING, "cookies", e); }
    }
    private static void save() {
        StringBuilder b = new StringBuilder("# who has how many cookies (only on this PC); written by the pet, can be deleted\n");
        for (Map.Entry<String, Integer> e : of.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        try {
            File n = new File(file.getPath() + ".new");
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.write(n.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(n.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { log.log(Level.WARNING, "cookies", e); }
    }
    static synchronized void again() { of = null; last = stolen = 0; asking = false; }
    static synchronized int has(String who) { load(); Integer n = of.get(who); return n == null ? 0 : n; }
    static int owed() { return has(DEBT); }
    private static void add(String who, int n) { of.put(who, Math.max(-9999, Math.min(9999, has(who) + n))); }

    private static String key(Mascot m) { return m == null ? YOU : Brain.base(m.getImageSet()); }
    /** n of them go from one to the other; null: the user. */
    static void moves(Mascot from, Mascot to, int n) { moves(key(from), key(to), n); }
    static synchronized void moves(String from, String to, int n) {
        if (!on() || n == 0 || from.equals(to)) return;
        load(); add(from, -n); add(to, n);
        // what the user has taken from Evil, she wants back; a game was a fair one
        save(); tell("book " + from + " " + to + " " + n);
    }
    /** Taken out of her hands by the user, or back in hers again (n = -1). */
    static synchronized void theft(Mascot victim, int n) {
        if (n > 0) Diary.count("steal");
        if (!on()) return;
        String v = key(victim);
        load(); add(v, -n); add(YOU, n);
        if (v.equals("Eviling")) { of.put(DEBT, Math.max(0, has(DEBT) + n)); if (n > 0) stolen = System.currentTimeMillis(); }
        save(); tell("theft " + v + " " + n);
    }
    private static synchronized void interest() { load(); of.put(DEBT, Math.min(99, has(DEBT) + 1)); save(); }

    // ------------------------------------------------------------ who is the richest

    private static final List<String> TIE = Arrays.asList("Eviling", "Neuron", "Tuteling", YOU);
    static List<String> ranking() {
        List<String> l = new ArrayList<String>(TIE);
        java.util.Collections.sort(l, (a, b) -> has(b) - has(a));
        return l;
    }
    static void show(final Mascot near) {
        final List<String> l = ranking(); final int owed = owed();
        if (!noCards) {
            Toast was = card; card = null; if (was != null) was.shut();
            final Toast[] t = new Toast[1];
            String note = owed > 0 ? Lang.t("你欠 Evil {n} 塊").replace("{n}", "" + owed) : Lang.t("猜拳贏的、偷來的都算在裡面");
            t[0] = Toast.card(NeuroUi.face(near), "誰最有錢", note, null, NeuroSettings.ACCENT, owed > 0 ? new String[]{"還給 Evil", "好"} : new String[]{"好"}, picture(l), b -> { t[0].shut(); if (owed > 0 && b == 0) pay(); });
            card = t[0];
            Brain.later(25000, () -> t[0].shut());
        }
        tell("shows " + l + " owed " + owed);
        final String rich = l.get(0); final int n = has(rich);
        final boolean even = n == has(l.get(l.size() - 1));                    // all four the same
        Mascot m = even ? null : Brain.first(rich);
        if (m == null) m = Roles.girl(near) ? near : Brain.first("Eviling") != null ? Brain.first("Eviling") : Brain.first("Neuron");
        if (m == null) return;
        Brain.sayCategory(m, even ? "bank.even" : rich.equals(YOU) ? "bank.you" : rich.equals(key(m)) ? "bank.rich" : "bank.turtle", true);
    }
    /** Four lines: the place, a face, the name, how many. */
    static BufferedImage picture(List<String> l) {
        int k = 1, W = 236, row = 34, H = l.size() * row; BufferedImage big = new BufferedImage(W * k, H * k, BufferedImage.TYPE_INT_ARGB); Graphics2D g = big.createGraphics(); UiArt.quality(g);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); g.scale(k, k);
        Font f = NeuroMenus.font(); int most = 1; for (String w : l) most = Math.max(most, Math.abs(has(w)));
        BufferedImage cookie = Cookie.sprite(0, 0, 18 * k);
        for (int i = 0; i < l.size(); i++) {
            String w = l.get(i); int y = i * row, n = has(w); boolean first = i == 0 && n > 0 && n > has(l.get(1));
            if (first) { g.setColor(new Color(255, 214, 120, 38)); g.fillRoundRect(0, y + 1, W, row - 3, 10, 10); }
            java.awt.Image face = w.equals(YOU) ? null : UiArt.face(w);
            if (face != null) { java.awt.Shape c0 = g.getClip(); g.setColor(new Color(0xE6, 0xEE, 0xE2)); g.fillOval(8, y + 4, 25, 25); g.clip(new java.awt.geom.Ellipse2D.Double(8, y + 4, 25, 25)); g.drawImage(face, 8, y + 4, 25, 25, null); g.setClip(c0); }
            else { g.setColor(new Color(0x6B, 0x5F, 0x86)); g.fillOval(8, y + 4, 25, 25); g.setColor(Color.WHITE); g.setFont(f.deriveFont(Font.BOLD, 13f)); String s = Lang.t("你"); if (s.length() > 2) s = s.substring(0, 1); g.drawString(s, 20.5f - g.getFontMetrics().stringWidth(s) / 2f, y + 21f); }
            g.setColor(new Color(0xF2, 0xEE, 0xFA)); g.setFont(f.deriveFont(first ? Font.BOLD : Font.PLAIN, 13.5f)); g.drawString(w.equals(YOU) ? Lang.t("你") : NeuroUi.nice(w), 42, y + 21);
            g.drawImage(cookie, W - 74, y + 8, 18, 18, null);
            g.setFont(f.deriveFont(Font.BOLD, 14f)); g.setColor(n < 0 ? new Color(0xFF, 0x8A, 0x8A) : first ? new Color(0xFF, 0xD6, 0x78) : new Color(0xF2, 0xEE, 0xFA)); String s = "" + n; g.drawString(s, W - 12 - g.getFontMetrics().stringWidth(s), y + 21);
        }
        g.dispose(); return big;
    }

    // ------------------------------------------------------------ Evil wants hers back

    /** Once in a second. */
    static void tick(long now) {
        if (asking || !on() || owed() <= 0 || now - last < GAP_MS || now - stolen < AFTER_MS || Brain.rnd.nextDouble() >= chance) return;
        if (Brain.quiet() || Brain.gameMode() || Brain.floorTaken() || Desktop.foregroundFullscreen() || Desktop.locked() || Desktop.idleMillis() > 60000 || Cookie.count() > 0 || !Roles.possible()) return;
        collect();
    }
    /** She comes and asks for them. False: she cannot just now. */
    static boolean collect() {
        final Mascot e = Brain.first("Eviling");
        if (e == null || Brain.left(e) || e.isDragging() || !Brain.onFloor(e) || owed() <= 0) return false;
        last = System.currentTimeMillis(); asking = true;
        tell("comes for " + owed());
        Brain.actSoon(e, 6, "ChaseMouse");
        Brain.later(1500, () -> {
            Brain.sayCategory(e, owed() >= 5 ? "bank.big" : "bank.ask", true);
            if (noCards) return;
            Toast was = card; card = null; if (was != null) was.shut();
            final Toast[] t = new Toast[1];
            t[0] = Toast.card(NeuroUi.face(e), "Evil 來討債", Lang.t("你欠她 {n} 塊餅乾").replace("{n}", "" + owed()), Lang.t("不還的話，她會加一塊利息"), NeuroSettings.ACCENT, new String[]{"還她", "不還"}, b -> { t[0].shut(); answer(b == 0); });
            card = t[0];
        });
        Brain.later(1500 + WAIT_MS, () -> { if (!asking) return; asking = false; Toast c = card; card = null; if (c != null) c.shut(); tell("no answer"); Brain.sayCategory(e, "bank.later", false); });
        return true;
    }
    static boolean asking() { return asking; }
    static void answer(boolean pays) {
        if (!asking) return;
        asking = false;
        if (pays) { pay(); return; }
        interest(); tell("refused, now " + owed());
        Mascot e = Brain.first("Eviling"); if (e == null) return;
        Brain.Life l = Brain.life(e); l.mood = Math.max(0, l.mood - 5);
        Brain.sayCategory(e, "bank.no", true);
    }
    /** All of them, out of the user's hand to her. */
    static void pay() {
        final Mascot e = Brain.first("Eviling"); final int n; asking = false; last = System.currentTimeMillis();
        synchronized (Bank.class) { n = owed(); if (n <= 0) { if (e != null) Brain.sayCategory(e, "bank.none", true); return; } add(YOU, -n); add("Eviling", n); of.put(DEBT, 0); save(); }
        tell("paid " + n);
        if (e == null) return;
        final List<Cookie.Piece> l = new ArrayList<Cookie.Piece>(); for (int i = 0; i < Math.min(5, n); i++) l.add(Cookie.atMouse());
        Brain.later(700, () -> Cookie.toHer(l, e));
        Brain.Life li = Brain.life(e); li.mood = Math.min(100, li.mood + 8); li.affinity = Math.min(100, li.affinity + 1);
        Brain.sayCategory(e, "bank.paid", true);
    }

    // ------------------------------------------------------------ by word

    private static final String C = "(?:餅乾|曲奇|cookies?)";
    private static final Pattern RICH = Pattern.compile("誰(?:最|比較)(?:有錢|富)|誰的?" + C + "(?:最|比較)多|" + C + "(?:存款|帳本|帳戶|排行|排名)|(?:我|你|妳|大家)們?(?:有|存了?)(?:幾|多少)(?:塊|個|片)?" + C
        + "|我欠.{0,8}(?:幾|多少)|\\bwho(?:'s| is| has).{0,12}(?:rich|most cookies)|\\bcookie (?:bank|account|ranking)|\\bhow many cookies (?:do|does)\\b|\\bhow much do i owe|誰(?:が)?一番(?:お金持ち|金持ち)|だれが一番(?:お)?金持ち|クッキー(?:貯金|ランキング)|누가 (?:제일|가장) 부자|쿠키 (?:통장|순위)", Pattern.CASE_INSENSITIVE),
        PAY = Pattern.compile("(?:還|賠)(?:你|妳|她|evil|給你|給她)?.{0,4}" + C + "|" + C + ".{0,3}(?:還你|還妳|還她|還給)|(?:我)?(?:要|來)?還債|\\b(?:pay|give) (?:you|her|evil)?.{0,4}back.{0,12}cookie|\\bpay (?:my|the) debt|クッキー(?:を)?返す|쿠키 (?:갚을|돌려)", Pattern.CASE_INSENSITIVE);
    /** "rich", "pay" or null. */
    static String wish(String text) {
        if (text == null || text.length() > 40 || !on()) return null;
        String s = S2T.convert(text).toLowerCase(java.util.Locale.ROOT);
        return RICH.matcher(s).find() ? "rich" : PAY.matcher(s).find() && owed() > 0 ? "pay" : null;
    }
    static void command(Intent in, Mascot m) { if ("pay".equals(wish(in.text))) pay(); else show(m); }
}
