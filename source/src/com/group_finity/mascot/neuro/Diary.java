package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * 「今天的日記」 and 「認識第幾天」: how often they were petted today, how many cookies, who won ... Only numbers are kept (conf/diary.tsv, only on this PC), never what was said, the name of a file or a song.
 * On the 7th, 30th, 100th ... day they celebrate, once.
 */
final class Diary {
    private Diary() {}
    private static final Logger log = Logger.getLogger(Diary.class.getName());
    /** Test hooks. */
    static File file = new File("./conf/diary.tsv");
    static volatile boolean noCards = false;
    static volatile Consumer<String> told = null;
    private static void tell(String s) { log.fine(s); Consumer<String> c = told; if (c != null) c.accept(s); }

    static boolean on() { return NeuroCfg.on("Diary"); }

    // ------------------------------------------------------------ the numbers

    private static Map<String, Map<String, Integer>> days = null;          // "2026-12-29" -> pat, cookie ...; lock: the class
    static String party = ""; private static String first = null;                         // the first day; the last one that was celebrated
    private static boolean fresh = false; private static long saved = 0;
    private static String key(Calendar c) { return new SimpleDateFormat("yyyy-MM-dd").format(c.getTime()); }

    private static void load() {
        if (days != null) return;
        days = new TreeMap<String, Map<String, Integer>>(); first = null; party = "";
        try {
            if (file.isFile()) for (String x : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String[] p = x.split("\t"); if (x.startsWith("#") || p.length < 2) continue;
                if (p[0].equals("first") && day(p[1]) != null) first = p[1];
                else if (p[0].equals("party")) party = p[1];
                else if (day(p[0]) != null) { Map<String, Integer> m = new LinkedHashMap<String, Integer>(); for (String s : p[1].split(" ")) { int i = s.indexOf('='); if (i > 0) try { m.put(s.substring(0, i), Math.max(0, Integer.parseInt(s.substring(i + 1)))); } catch (NumberFormatException e) { } } days.put(p[0], m); }
            }
        } catch (Exception e) { log.log(Level.WARNING, "diary", e); }
        if (first == null) { first = key(began()); fresh = true; }
    }
    /** Since when they are on this PC: their folder was made that day. */
    private static Calendar began() {
        Calendar c = Days.now();
        try { long t = Files.readAttributes(new File("./conf").toPath(), BasicFileAttributes.class).creationTime().toMillis(); if (t < c.getTimeInMillis() && t > new SimpleDateFormat("yyyy").parse("2025").getTime()) c.setTimeInMillis(t); } catch (Exception e) { log.log(Level.FINE, "began", e); }
        return c;
    }
    private static Calendar day(String s) { try { SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd"); f.setLenient(false); Calendar c = Calendar.getInstance(); c.setTime(f.parse(s)); return c; } catch (Exception e) { return null; } }
    static synchronized void save() {
        if (days == null || !fresh) return;
        fresh = false; saved = System.currentTimeMillis();
        StringBuilder b = new StringBuilder("# their diary: how often what happened on which day, only numbers and only on this PC; written by the pet, can be deleted\nfirst\t" + first + "\n"); if (!party.isEmpty()) b.append("party\t").append(party).append('\n');
        int skip = days.size() - 800;
        for (Map.Entry<String, Map<String, Integer>> d : days.entrySet()) { if (skip-- > 0 || d.getValue().isEmpty()) continue; b.append(d.getKey()).append('\t'); String z = ""; for (Map.Entry<String, Integer> e : d.getValue().entrySet()) { b.append(z).append(e.getKey()).append('=').append(e.getValue()); z = " "; } b.append('\n'); }
        try {
            File n = new File(file.getPath() + ".new"); if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.write(n.toPath(), b.toString().getBytes(StandardCharsets.UTF_8)); Files.move(n.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { log.log(Level.WARNING, "diary", e); }
    }
    static synchronized void again() { days = null; saved = 0; last = 0; }
    /** Something has happened: pat, cookie, steal, win, lose, talk, song, photo, file, min. */
    static synchronized void count(String what) {
        if (!on()) return;
        load(); String k = key(Days.now()); Map<String, Integer> m = days.get(k); if (m == null) days.put(k, m = new LinkedHashMap<String, Integer>());
        Integer n = m.get(what); m.put(what, n == null ? 1 : n + 1); fresh = true;
    }
    static synchronized int today(String what) { load(); Map<String, Integer> m = days.get(key(Days.now())); Integer n = m == null ? null : m.get(what); return n == null ? 0 : n; }

    // ------------------------------------------------------------ how long they know each other

    static synchronized String since() { load(); return first; }
    /** 1 on the first day. */
    static synchronized int nth(Calendar c) {
        load(); Calendar a = day(first), b = day(key(c)); if (a == null || b == null) return 1;
        return (int) Math.max(1, Math.round((b.getTimeInMillis() - a.getTimeInMillis()) / 86400000.0) + 1);
    }
    static int nth() { return nth(Days.now()); }
    static boolean milestone(int n) { return n == 7 || n == 30 || n == 50 || n == 100 || n == 200 || n == 300 || n == 500 || n > 0 && (n % 365 == 0 || n % 1000 == 0); }
    /** For what they wear on that day. */
    static boolean feast(Calendar c) { return on() && milestone(nth(c)); }
    static synchronized void met(Calendar c) { load(); first = key(c); fresh = true; save(); }

    private static long last = 0;
    /** Once in a second. */
    static void tick(long now) {
        if (!on()) return;
        long idle = Desktop.idleMillis();
        if (now - last >= 60000 || now < last) { boolean one = last > 0; last = now; if (one && idle < 5 * 60000L && !Desktop.locked()) count("min"); }
        if (fresh && now - saved > 60000) save();
        int n = nth(); if (!milestone(n) || idle > 30000) return;
        synchronized (Diary.class) { if (party.equals(key(Days.now()))) return; }
        if (Brain.quiet() || Brain.gameMode() || Brain.floorTaken() || Desktop.foregroundFullscreen() || Desktop.locked() || Bank.asking() || !Roles.possible()) return;
        celebrate(n);
    }
    /** One says it, the other one says something too, there is a card, and they dance. */
    static boolean celebrate(final int n) {
        final Mascot a = Brain.first("Neuron") != null && (Brain.rnd.nextBoolean() || Brain.first("Eviling") == null) ? Brain.first("Neuron") : Brain.first("Eviling");
        if (a == null || Brain.left(a) || a.isDragging()) return false;
        final Mascot sis = Brain.first(Brain.base(a.getImageSet()).equals("Neuron") ? "Eviling" : "Neuron"), b = sis != null && !sis.isDragging() ? sis : Brain.other(a);
        synchronized (Diary.class) { load(); party = key(Days.now()); fresh = true; save(); }
        tell("day " + n + " " + Brain.base(a.getImageSet()));
        Brain.actSoon(a, 5, "ChaseMouse"); if (b != null) Brain.actSoon(b, 8, "ChaseMouse");
        Brain.later(2200, () -> {
            Brain.sayCategory(a, n == 7 ? "days.week" : n == 30 ? "days.month" : n == 100 ? "days.hundred" : n == 365 ? "days.year" : "days.any", true);
            card(a, true, null);
            if (b == null) Brain.afterSpeaking(a, 1500, () -> Brain.danceAll());         // the dance only when all is said: it has words of its own
            else Brain.afterSpeaking(a, 900, () -> Brain.inTurn(b, 20, () -> { Brain.sayCategory(b, "days.re", false); Brain.afterSpeaking(b, 1500, () -> Brain.danceAll()); }));
        });
        return true;
    }

    // ------------------------------------------------------------ the page of today

    /** What there is most to say about. */
    static String topic() {
        int steal = today("steal"), games = today("win") + today("lose"), song = today("song"), cookie = today("cookie"), pat = today("pat"), talk = today("talk"), min = today("min");
        if (steal >= 2) return "steal"; if (games >= 3) return "rps"; if (song >= 3) return "song"; if (cookie >= 4) return "cookie"; if (pat >= 8) return "pat"; if (talk >= 8) return "talk"; if (min >= 360) return "long";
        return pat + cookie + games + song + talk == 0 ? "quiet" : "plain";
    }
    static void show(Mascot near) {
        Mascot a = Roles.girl(near) ? near : Brain.first("Neuron") != null ? Brain.first("Neuron") : Brain.first("Eviling"); if (a == null) return;
        String set = Brain.base(a.getImageSet()), line = LineLibrary.pick(set, "diary." + topic());
        tell("page " + topic() + " " + set); card(a, false, line); save();
        if (line != null) Brain.say(a, line, false, true);
    }
    private static volatile Toast card = null;
    private static void card(final Mascot who, final boolean feast, String line) {
        try {
            String set = Brain.base(who.getImageSet()), text = line == null ? null : Lang.in(set, line, Lang.menu()); if (text == null) text = line;
            BufferedImage im = feast ? big(nth()) : page(set, text);
            Photo.folder.mkdirs(); File f = new File(Photo.folder, (feast ? "days_" : "diary_") + key(Days.now()) + ".png"); ImageIO.write(im, "png", f); last(f); tell("card " + im.getWidth() + "x" + im.getHeight());
            if (noCards) return;
            Toast was = card; card = null; if (was != null) was.shut();
            card = Photo.done(im, f, who, feast ? "第 {n} 天" : "今天的日記", "圖可以直接拖到聊天視窗裡", 300, 30000);
        } catch (Throwable t) { log.log(Level.WARNING, "diary", t); }
    }
    static volatile File lastFile = null; private static void last(File f) { lastFile = f; }

    private static final Color PAPER = new Color(0xFF, 0xFA, 0xF0), INK = new Color(0x5A, 0x3A, 0x48), LINE = new Color(0xEE, 0xDD, 0xCE), RED = new Color(0xC9, 0x46, 0x58), SOFT = new Color(0xA0, 0x82, 0x8A);
    private static final int W = 360;
    private static Font font(int style, float size) { return NeuroMenus.font().deriveFont(style, size); }
    private static String date(Calendar c) {
        java.util.Locale l = Lang.menu().equals("tr") ? new java.util.Locale("tr", "TR") : java.util.Locale.forLanguageTag(Lang.menu()); String p = Lang.menu().equals("en") ? "EEEE, MMMM d" : Lang.menu().equals("tr") ? "d MMMM EEEE" : Lang.menu().equals("ko") ? "M월 d일 (E)" : Lang.menu().equals("ja") ? "M月d日（E）" : "M 月 d 日　EEEE";
        return new SimpleDateFormat(p, l).format(c.getTime());
    }
    /** The rows of the page: only what has happened, five at the most. */
    static List<String[]> rows() {
        List<String[]> l = new ArrayList<String[]>(); int min = today("min");
        if (min > 0) l.add(new String[]{"一起待了", min < 60 ? Lang.t("{n} 分鐘").replace("{n}", "" + min) : Lang.t("{h} 小時 {n} 分").replace("{h}", "" + min / 60).replace("{n}", "" + min % 60)});
        row(l, "摸摸頭", "pat", "{n} 次"); row(l, "吃掉的餅乾", "cookie", "{n} 塊"); row(l, "被你偷走的餅乾", "steal", "{n} 塊");
        if (today("win") + today("lose") > 0) l.add(new String[]{"猜拳", Lang.t("{w} 勝 {l} 敗").replace("{w}", "" + today("win")).replace("{l}", "" + today("lose"))});
        row(l, "說了話", "talk", "{n} 句"); row(l, "唱歌", "song", "{n} 首"); row(l, "拍照", "photo", "{n} 張"); row(l, "收到的檔案", "file", "{n} 個");
        return l.size() > 6 ? new ArrayList<String[]>(l.subList(0, 6)) : l;
    }
    private static void row(List<String[]> l, String name, String what, String unit) { int n = today(what); if (n > 0) l.add(new String[]{name, Lang.t(unit).replace("{n}", "" + n)}); }

    private static BufferedImage sheet(int h, java.util.function.Consumer<Graphics2D> paint) {
        int k = 3, e = 8; BufferedImage o = new BufferedImage((W + 2 * e) * k, (h + 2 * e) * k, BufferedImage.TYPE_INT_ARGB); Graphics2D g = o.createGraphics(); UiArt.quality(g);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.scale(k, k); g.translate(e, e); g.setColor(PAPER); g.fillRoundRect(0, 0, W, h, 26, 26); g.setColor(new Color(0x92, 0x3A, 0x4E)); g.setStroke(new BasicStroke(2.2f)); g.drawRoundRect(0, 0, W, h, 26, 26);
        paint.accept(g); g.dispose(); return o;
    }
    private static List<String> wrap(String s, FontMetrics f, int w) {
        List<String> l = new ArrayList<String>(); StringBuilder b = new StringBuilder();
        for (String p : s.split("(?<=[\\s\\u3000-\\u9fff\\uac00-\\ud7a3\\uff00-\\uffef…])(?![，。！？、：；…」』）])")) { if (b.length() > 0 && f.stringWidth((b + p).trim()) > w) { l.add(b.toString().trim()); b.setLength(0); } b.append(p); }
        if (b.length() > 0) l.add(b.toString().trim()); return l;
    }
    /** Who is there now, side by side, feet on y, h high. */
    private static void girls(Graphics2D g, int y, int h, int mid, int apart) {
        List<String> l = new ArrayList<String>(); for (String w : new String[]{"Neuron", "Eviling"}) if (Brain.first(w) != null) l.add(w); if (l.isEmpty()) l.add("Neuron");
        for (int i = 0; i < l.size(); i++) { BufferedImage p = Photo.pose(l.get(i), Brain.rnd.nextInt(3)); double k = h / (double) p.getHeight(); int w = (int) Math.round(p.getWidth() * k), x = l.size() == 1 ? mid : mid + (i == 0 ? -apart : apart); if (i == 0) g.drawImage(p, x - w / 2, y - h, w, h, null); else g.drawImage(p, x + w / 2, y - h, -w, h, null); }
    }
    static BufferedImage page(String set, String line) {
        final List<String[]> r = rows(); final Font f = font(Font.PLAIN, 15.5f); FontMetrics m = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics().getFontMetrics(f);
        final List<String> say = line == null ? new ArrayList<String>() : wrap(line, m, W - 76); final int top = 78, rh = 34, sy = top + Math.max(1, r.size()) * rh + 20, sh = say.isEmpty() ? 0 : say.size() * 23 + 22, h = sy + sh + 178;
        return sheet(h, g -> {
            g.setColor(INK); g.setFont(font(Font.BOLD, 20f)); g.drawString(date(Days.now()), 24, 42);
            String n = Lang.t("第 {n} 天").replace("{n}", "" + nth()); g.setFont(font(Font.BOLD, 14f)); int nw = g.getFontMetrics().stringWidth(n) + 22; g.setColor(RED); g.fillRoundRect(W - 22 - nw, 22, nw, 28, 28, 28); g.setColor(Color.WHITE); g.drawString(n, W - 22 - nw + 11, 41);
            g.setStroke(new BasicStroke(1.4f)); g.setColor(LINE); g.drawLine(22, 62, W - 22, 62);
            if (r.isEmpty()) { g.setColor(SOFT); g.setFont(f); g.drawString(Lang.t("今天才剛開始"), 26, top + 22); }
            for (int i = 0; i < r.size(); i++) { int y = top + i * rh; g.setFont(f); g.setColor(INK); g.drawString(Lang.t(r.get(i)[0]), 26, y + 22); g.setFont(font(Font.BOLD, 16.5f)); g.setColor(RED); String v = r.get(i)[1]; g.drawString(v, W - 26 - g.getFontMetrics().stringWidth(v), y + 22); g.setColor(LINE); g.drawLine(22, y + rh, W - 22, y + rh); }
            if (sh > 0) { g.setColor(new Color(0xFB, 0xE9, 0xE4)); g.fillRoundRect(22, sy, W - 44, sh, 20, 20); int tx = set.equals("Eviling") && Brain.first("Neuron") != null ? W / 2 + 62 : Brain.first("Eviling") != null ? W / 2 - 62 : W / 2; g.fillPolygon(new int[]{tx - 9, tx + 9, tx}, new int[]{sy + sh - 1, sy + sh - 1, sy + sh + 11}, 3); g.setFont(f); g.setColor(INK); for (int i = 0; i < say.size(); i++) g.drawString(say.get(i), 38, sy + 28 + i * 23); }
            girls(g, h - 14, 156, W / 2, 62);
        });
    }
    static BufferedImage big(final int n) {
        final int h = 330;
        return sheet(h, g -> {
            String s = Lang.t("第 {n} 天").replace("{n}", "" + n); g.setFont(font(Font.BOLD, 46f)); g.setColor(RED); g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2, 72);
            Calendar c = day(since()); String t = Lang.t("從 {d} 開始").replace("{d}", new SimpleDateFormat("yyyy/M/d").format(c == null ? new Date() : c.getTime())); g.setFont(font(Font.PLAIN, 15f)); g.setColor(SOFT); g.drawString(t, (W - g.getFontMetrics().stringWidth(t)) / 2, 100);
            girls(g, h - 14, 204, W / 2, 78);
        });
    }

    // ------------------------------------------------------------ by word

    private static final Pattern PAGE = Pattern.compile("(?:今天|今日|你們?|妳們?|牠們|她們)的?(?:小)?日記|(?:看|寫|給我看|打開)(?:一下)?(?:小)?日記|\\b(?:today'?s|your|show(?: me)? the) diary|(?:今日の|きょうの)日記|日記(?:見せて|を見せて)|(?:오늘의? ?)?일기 ?(?:보여|써)", Pattern.CASE_INSENSITIVE),
        LONG = Pattern.compile("(?:我們|咱們|你們?|妳們?).{0,6}(?:認識|在一起|相處|陪(?:了)?我|來(?:了)?).{0,4}(?:幾天|多久|第幾天|多少天)|(?:今天|現在)?是?(?:我們)?(?:認識|在一起)的?第幾天|\\bhow (?:long|many days) have (?:we|you|i)\\b.{0,24}(?:together|known|been here|been with|know)|(?:出会って|一緒にいて|知り合って).{0,6}(?:何日|どのくらい|どれくらい)|(?:만난 ?지|함께한 ?지).{0,6}(?:며칠|얼마)", Pattern.CASE_INSENSITIVE),
        MET = Pattern.compile("我們?(?:是)?(?:在)?(?:(\\d{4}) ?[年/-] ?)?(\\d{1,2}) ?[月/-] ?(\\d{1,2}) ?(?:日|號)?(?:那天)?(?:開始)?(?:認識|在一起|相遇)|\\bwe met on (?:(\\d{4})-)?(\\d{1,2})[/-](\\d{1,2})", Pattern.CASE_INSENSITIVE);
    /** "page", "long", "met" or null. */
    static String wish(String text) {
        if (text == null || text.length() > 40 || !on()) return null;
        String s = S2T.convert(When.half(text)); return meeting(s) != null ? "met" : LONG.matcher(s).find() ? "long" : PAGE.matcher(s).find() ? "page" : null;
    }
    private static Calendar meeting(String s) {
        Matcher m = MET.matcher(s); if (!m.find()) return null; int o = m.group(2) != null ? 0 : 3; Calendar now = Days.now();
        String y = m.group(1 + o); int year = y == null ? now.get(Calendar.YEAR) : Integer.parseInt(y); Calendar c = day(String.format("%04d-%02d-%02d", year, Integer.parseInt(m.group(2 + o)), Integer.parseInt(m.group(3 + o))));
        if (c != null && y == null && c.after(now)) c.add(Calendar.YEAR, -1);
        return c == null || c.after(now) ? null : c;
    }
    static void command(Intent in, Mascot m) {
        String w = wish(in.text); if (w == null) return;
        if (w.equals("page")) { show(m); return; }
        if (w.equals("met")) { met(meeting(S2T.convert(When.half(in.text)))); tell("since " + since()); }
        tell("nth " + nth()); if (!noCards) Toast.show(NeuroUi.face(m), Lang.t("第 {n} 天").replace("{n}", "" + nth()), Lang.t("從 {d} 開始").replace("{d}", since().replace('-', '/')), NeuroSettings.ACCENT);
        Brain.sayCategory(m, "days.tell", true);
    }
}
