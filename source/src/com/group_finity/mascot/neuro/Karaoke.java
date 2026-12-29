package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/**
 * Songs from the site of the fans (neurokaraoke.com, twinskaraoke.com): looking for one, and fetching the one that was chosen, into the folder "songs". Only what everybody can ask there
 * without an account (its search, the words, the file), and only when the user asks for it; a song that is here already is not fetched again.
 */
final class Karaoke {
    private Karaoke() {}
    private static final Logger log = Logger.getLogger(Karaoke.class.getName());
    // properties: for the tests
    private static final String API = System.getProperty("neuro.karaokeApi", "https://api.neurokaraoke.com"), FILES = System.getProperty("neuro.karaokeFiles", "https://storage.neurokaraoke.com"),
        UPLOADS = System.getProperty("neuro.karaokeFiles", "https://idk.neurokaraoke.com");
    static final int PAGE = 25;

    static boolean on() { return NeuroCfg.on("Karaoke"); }

    // ------------------------------------------------------------ what is there

    static final class Hit {
        String id, title, path; int seconds; boolean words; String date = "";
        final List<String> covers = new ArrayList<String>(), by = new ArrayList<String>();
        /** 「Neuro & Evil」 */
        String singers() { return String.join(" & ", covers); }
        boolean sung(String set) { String n = "Eviling".equals(set) ? "Evil" : "Neuron".equals(set) ? "Neuro" : "Vedal"; for (String c : covers) if (c.toLowerCase(Locale.ROOT).startsWith(n.toLowerCase(Locale.ROOT))) return true; return false; }
        String length() { return seconds <= 0 ? "" : seconds / 60 + ":" + String.format("%02d", seconds % 60); }
        String url() { String p = path.startsWith("/") ? path.substring(1) : path; return (p.startsWith("uploads/") ? UPLOADS : FILES) + "/" + address(p); }
    }
    /** The name of a file as it stands in an address: without this "#" and "?" cut it off, and letters like 夜 or ’ arrive as something else. What is written that way already stays. */
    static String address(String p) {
        boolean done = p.matches("(?s)(?:[^%]|%[0-9a-fA-F]{2})*") && p.contains("%");
        StringBuilder b = new StringBuilder();
        for (byte x : p.getBytes(StandardCharsets.UTF_8)) { char c = (char) (x & 255); if (c < 128 && (Character.isLetterOrDigit(c) || "-._~/!$&'()*+,;=:@".indexOf(c) >= 0 || c == '%' && done)) b.append(c); else b.append(String.format("%%%02X", (int) c)); }
        return b.toString();
    }
    /** {@code here}: songs that were found, too, but need no site: they are here already. {@code got}: how many the site has sent. */
    static final class Found { final List<Hit> hits = new ArrayList<Hit>(); final List<Songs.Song> here = new ArrayList<Songs.Song>(); int all, got; }

    static Found search(String words, int page) throws IOException {
        words = words == null ? "" : words.trim();
        Map<String, Object> m = Json.map(Json.read(Net.text(API + "/api/songs", "{\"search\":" + (words.isEmpty() ? "null" : Http.q(words)) + ",\"page\":" + page + ",\"pageSize\":" + PAGE + ",\"sortBy\":\"KaraokeDate\",\"sortDesc\":true}")));
        Found f = new Found();
        f.all = (int) Json.number(m.get("totalCount"));
        for (Object o : Json.list(m.get("items"))) {
            Map<String, Object> x = Json.map(o);
            Hit h = new Hit();
            h.id = Json.text(x.get("id")); h.title = Json.text(x.get("title")); h.path = Json.text(x.get("absolutePath"));
            if (h.id == null || !h.id.matches("[0-9a-zA-Z-]{8,64}") || h.title == null || h.path == null || h.path.contains("..") || h.path.contains("://")) continue;
            h.seconds = (int) Json.number(x.get("duration"));
            h.words = Boolean.TRUE.equals(x.get("hasLyrics"));
            String d = Json.text(x.get("streamDate"));
            if (d != null && d.length() >= 10) h.date = d.substring(0, 10);
            for (Object c : Json.list(x.get("coverArtists"))) if (Json.text(c) != null) h.covers.add(Json.text(c));
            for (Object c : Json.list(x.get("originalArtists"))) if (Json.text(c) != null) h.by.add(Json.text(c));
            f.got++;
            Songs.Song own = own(h);
            if (own == null) f.hits.add(h); else if (!f.here.contains(own)) f.here.add(own);
        }
        return f;
    }

    // ------------------------------------------------------------ fetching one

    /** Which file belongs to which song of the site. */
    private static File index() { return new File(Songs.dir, "karaoke.tsv"); }
    private static synchronized Map<String, String> known() {
        Map<String, String> m = new LinkedHashMap<String, String>();
        try { if (index().isFile()) for (String l : Files.readAllLines(index().toPath(), StandardCharsets.UTF_8)) { String[] p = l.split("\t"); if (p.length > 1 && new File(Songs.dir, p[1]).isFile()) m.put(p[0], p[1]); } }
        catch (IOException e) { log.log(Level.INFO, "karaoke.tsv", e); }
        return m;
    }
    private static synchronized void note(String id, String name) throws IOException {
        Map<String, String> m = known();
        m.put(id, name);
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        Files.write(index().toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
    }
    /** The song when it is here already, or null. */
    static File have(Hit h) { String n = known().get(h.id); return n == null ? null : new File(Songs.dir, n); }

    private static final Pattern OTHER = Pattern.compile("(?i)remix|acoustic|instrumental|piano|cover|slowed|nightcore|unplugged|medley");
    /** From a concert ("Temporary Stream Audio" is what the site calls these): another recording, not the same song once more. */
    private static final Pattern CONCERT = Pattern.compile("(?i)stream audio|[(\\[][^)\\]]*\\b(?:live|concert)\\b[^)\\]]*[)\\]]");
    /**
     * The same song when it is here without the site: one that came along with the pet (with better words and a better mouth) or that the user has put there. Null: there is none.
     * The same name and the same singers; many songs share a name, so it must be as long, or be one of their own.
     */
    static Songs.Song own(Hit h) {
        if (OTHER.matcher(h.title).find()) return null;
        java.util.Collection<String> fetched = known().values();
        for (Songs.Song s : Songs.all()) {
            if (fetched.contains(s.file.getName()) || s.who.isEmpty() || !same(s.title, h.title) || OTHER.matcher(s.title).find() || CONCERT.matcher(s.title).find() != CONCERT.matcher(h.title).find()) continue;
            boolean theirs = CONCERT.matcher(h.title).find();
            for (String b : h.by) theirs |= b.toLowerCase(Locale.ROOT).matches(".*\\b(?:neuro|evil|vedal)\\b.*");
            boolean sure = h.seconds > 0 && s.length() > 0 && Math.abs(s.length() - h.seconds) <= 2;
            if (s.who.contains("Neuron") != h.sung("Neuron") || s.who.contains("Eviling") != h.sung("Eviling") || s.turtle() != h.sung("Tuteling")) {
                if (!(theirs && sure && (s.who.contains("Neuron") && h.sung("Neuron") || s.who.contains("Eviling") && h.sung("Eviling")))) continue;      // the site has left somebody out
            }
            if (theirs || h.seconds <= 0 || s.length() <= 0 || Math.abs(s.length() - h.seconds) <= 12) return s;
        }
        return null;
    }

    /** Where the songs are, as Windows calls it, in lines of at most so many letters. */
    static String where(int letters) {
        StringBuilder b = new StringBuilder(); int n = 0;
        for (String p : folder().split("(?<=\\\\)")) { if (n > 0 && n + p.length() > letters) { b.append("<br>"); n = 0; } b.append(TalkBox.esc(p)); n += p.length(); }
        return b.toString();
    }
    static String folder() { try { return Songs.dir.getCanonicalPath(); } catch (IOException e) { return Songs.dir.getAbsolutePath(); } }
    static JButton opener() {
        JButton b = NeuroSettings.flatButton("打開資料夾", false);
        b.addActionListener(e -> { try { Songs.dir.mkdirs(); java.awt.Desktop.getDesktop().open(new File(folder())); } catch (Throwable t) { log.log(Level.WARNING, "folder of the songs", t); } });
        return b;
    }

    /** It has been sung. When the user wants that, a song that was fetched here is deleted again, with what belongs to it; never one that the user has put there. */
    static void over(File song) {
        if (!NeuroCfg.on("KaraokeDelete") || !known().containsValue(song.getName()) || !new File(Songs.dir, song.getName()).equals(song)) return;
        if (Playlist.keeps(song.getName())) return;
        String base = song.getPath().substring(0, song.getPath().lastIndexOf('.'));
        List<File> l = new ArrayList<File>();
        for (String x : Lang.ALL) l.add(new File(base + "." + x + ".lrc"));
        l.add(new File(base + ".lrc")); l.add(new File(base + ".sing"));
        try {
            for (int i = 0; !Files.deleteIfExists(song.toPath()) && song.exists() && i < 5; i++) Thread.sleep(200);
            for (File f : l) Files.deleteIfExists(f.toPath());
            Verse.forget(song);
            log.info("deleted after singing: " + song.getName());
        } catch (Exception e) { log.log(Level.WARNING, "could not delete " + song, e); }
    }

    static String name(Hit h) {
        String who = h.singers(), t = (who.isEmpty() ? "" : who + " - ") + h.title;
        StringBuilder b = new StringBuilder();
        for (char c : t.toCharArray()) { int i = "\\/:*?\"<>|".indexOf(c); b.append(i >= 0 ? "＼／：＊？＂＜＞｜".charAt(i) : c < ' ' ? ' ' : c); }
        t = b.toString().replaceAll("\\s+", " ").trim();
        if (t.length() > 100) t = t.substring(0, 100).trim();
        return t.replaceAll("[. ]+$", "");
    }

    private static volatile boolean fetching = false, enough = false;
    static boolean busy() { return fetching; }
    static void cancel() { enough = true; }

    /** Tells how far it is: 0..100, then words like 「聽一遍，找拍子」. */
    interface Step { void at(int percent, String what); }

    /** The song in the folder "songs", with its words and its beats. Not on the event thread. */
    /** What was fetched since the pet was started: by the name of the file. */
    private static final Map<String, Hit> from = java.util.Collections.synchronizedMap(new java.util.HashMap<String, Hit>());
    static Hit from(File f) { return from.get(f.getName()); }
    static File fetch(Hit h, final Step step) throws IOException { File f = get(h, step); if (own(h) == null) from.put(f.getName(), h); return f; }
    private static File get(Hit h, final Step step) throws IOException {
        Songs.Song own = own(h);
        if (own != null) return own.file;
        File there = have(h);
        if (there != null) return there;
        synchronized (Karaoke.class) { if (fetching) throw new IOException("busy"); fetching = true; enough = false; }
        try {
            if (!Songs.dir.isDirectory() && !Songs.dir.mkdirs()) throw new IOException("no folder");
            if (Songs.dir.getUsableSpace() < 200000000L) throw new IOException("硬碟空間不夠");
            String base = name(h);
            String end = h.path.toLowerCase(Locale.ROOT).matches(".*\\.(wma|wav|m4a)") ? h.path.substring(h.path.lastIndexOf('.')).toLowerCase(Locale.ROOT) : ".mp3";
            for (int k = 2; new File(Songs.dir, base + end).exists(); k++) base = name(h) + " (" + k + ")";
            File song = new File(Songs.dir, base + end), words = new File(Songs.dir, base + ".lrc"), wait = new File(Songs.dir, base + end + ".new");
            step.at(0, null);
            if (h.words) try { String l = lrc(Net.text(API + "/api/songs/" + h.id + "/lyrics")); if (l != null) Files.write(words.toPath(), l.getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { log.log(Level.INFO, "words of a song", e); }
            Net.file(h.url(), wait, null, 80000000L, (got, all) -> { step.at(all <= 0 ? 50 : (int) (got * 100 / all), null); return !enough; });
            try (java.io.InputStream in = Files.newInputStream(wait.toPath())) { int a = in.read(), b = in.read(); if (a == '<' || a == '{' || a < 0 || b < 0) { in.close(); wait.delete(); throw new IOException("that is no song"); } }
            step.at(100, "聽一遍，找拍子和嘴型…");
            Files.move(wait.toPath(), song.toPath());                                                               // from here on it is among the songs
            Score.write(song, 0, Songs.named(song).turtle());
            note(h.id, song.getName());
            Verse.want(song);
            return song;
        } finally { fetching = false; }
    }

    /** [{time:"00:00:05.37",text}] as an ordinary .lrc; null: nothing in it. */
    static String lrc(String json) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (Object o : Json.list(Json.read(json))) {
            Map<String, Object> m = Json.map(o);
            Object t = m.get("time");
            double s;
            if (t instanceof Double) s = (Double) t;
            else { Matcher k = Pattern.compile("(?:(\\d+):)?(\\d+):(\\d+(?:\\.\\d+)?)").matcher(String.valueOf(t)); if (!k.matches()) continue; s = (k.group(1) == null ? 0 : Integer.parseInt(k.group(1)) * 3600) + Integer.parseInt(k.group(2)) * 60 + Double.parseDouble(k.group(3)); }
            Object x = m.get("text");
            String w = x instanceof String ? ((String) x).replaceAll("\\s+", " ").replaceAll("^[♪♫🎵\\s]+$", "").trim() : "";
            b.append(String.format(Locale.ROOT, "[%02d:%05.2f]", (int) (s / 60), s % 60)).append(w).append('\n');
            if (!w.isEmpty()) n++;
        }
        return n == 0 ? null : b.toString();
    }

    private static final String WORDS = System.getProperty("neuro.wordsApi", System.getProperty("neuro.karaokeApi", "https://lrclib.net"));
    /** A song without words: the open collection lrclib.net may have them with their times. Only the title and who sings it are asked for; the length must fit, else the times would not. */
    static void words(File song, double seconds) {
        String n = song.getName().substring(0, song.getName().lastIndexOf('.'));
        File to = new File(song.getPath().substring(0, song.getPath().lastIndexOf('.')) + ".lrc");
        int cut = n.indexOf(" - ");
        if (!on() || to.exists() || cut < 1) return;
        String who = n.substring(0, cut), title = n.substring(cut + 3).replaceAll("\\s*[(（][^)）]*[)）]", "").trim();
        if (title.isEmpty()) return;
        List<String> by = new ArrayList<String>();
        if (who.contains("Neuro")) by.add("Neuro-sama");
        if (who.contains("Evil")) by.add("Evil Neuro");
        if (by.isEmpty()) by.add(who);
        String best = null; double off = 2.5;
        for (String a : by) try {
            for (Object o : Json.list(Json.read(Net.text(WORDS + "/api/search?track_name=" + java.net.URLEncoder.encode(title, "UTF-8") + "&artist_name=" + java.net.URLEncoder.encode(a, "UTF-8"))))) {
                Map<String, Object> m = Json.map(o);
                String t = Json.text(m.get("trackName")), l = Json.text(m.get("syncedLyrics"));
                double d = Math.abs(Json.number(m.get("duration")) - seconds);
                if (t == null || l == null || l.length() > 60000 || d >= off || !same(t, title)) continue;
                best = l; off = d;
            }
        } catch (Exception e) { log.log(Level.INFO, "words of a song", e); }
        if (best == null) return;
        StringBuilder b = new StringBuilder("[re:words: lrclib.net]\n"); int k = 0;
        for (String l : best.split("\r?\n")) if (l.matches("\\s*\\[\\d+:[\\d.:]+\\].*")) { b.append(l.trim()).append('\n'); k++; }
        if (k > 3) try { Files.write(to.toPath(), b.toString().getBytes(StandardCharsets.UTF_8)); log.info("words found: " + song.getName()); } catch (IOException e) { log.log(Level.INFO, "words of a song", e); }
    }
    private static final java.util.Set<String> sought = new java.util.HashSet<String>();
    /** The same for a song that has its beats already but no words; once, in the background, she sings meanwhile. */
    static void seek(final File song, final double seconds) {
        if (!on() || seconds < 20 || new File(song.getPath().substring(0, song.getPath().lastIndexOf('.')) + ".lrc").exists()) return;
        synchronized (sought) { if (!sought.add(song.getPath())) return; }
        Thread t = new Thread(() -> { words(song, seconds); if (new File(song.getPath().substring(0, song.getPath().lastIndexOf('.')) + ".lrc").isFile()) Lyrics.version++; }, "NeuroWords");
        t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start();
    }
    /** "Crazy Fuckin' Robot Body" is "Crazy Fucking Robot Body (Live)". */
    static boolean same(String a, String b) { return plain(a).replaceAll("ing\\b", "in").equals(plain(b).replaceAll("ing\\b", "in")); }

    static String why(Throwable e) {
        log.log(Level.INFO, "karaoke", e);
        String m = e.getMessage();
        return e instanceof Net.Stopped ? "取消了" : m != null && Lang.han(m) > 0 ? m : m != null && m.startsWith("answer 4") ? "網站說沒有這首歌，或現在不給抓" : "連不上網站，檢查網路後再試一次";
    }

    // ------------------------------------------------------------ asked for by name: 「唱 Bad Apple」

    private static final Pattern[] ASKS = {
        Pattern.compile("(?:唱|點播|點|播放|來)(?:一下|一?首|個)?\\s*(?:歌\\s*)?[「《『\"]?(.+?)[」》』\"]?\\s*(?:給我(?:聽|們聽)?|來聽(?:聽|看)?|吧|好嗎|好不好|嗎|啦|啊|喔|拜託|謝謝|[。！!？?～~])*$"),
        Pattern.compile("(?i)\\b(?:sing|play)\\s+(?:me\\s+|us\\s+)?(?:the song\\s+)?[\"“]?(.+?)[\"”]?\\s*(?:for (?:me|us)|please|now|[.!?~])*$"),
        Pattern.compile("^(?:.*[、,，]\\s*)?[「『]?(.+?)[」』]?\\s*(?:を)?\\s*(?:歌|うた)(?:って|え|おう|ってくれ).*$"),
        Pattern.compile("^(?:.*[,，]\\s*)?[\"“]?(.+?)[\"”]?\\s*(?:을|를)?\\s*(?:불러|틀어|들려).*$")};
    private static final Pattern NOTHING = Pattern.compile("(?i)(?:一|兩|幾|這|那|別|另外|隨便|給|再|次|遍|們|你|妳|我|他|她|的|首|個|點|些|支|段|歌|曲|聽|唱|好|會|想|喜歡|最|什麼|甚麼|新|別的|合|一起|大家|吧|嗎|啊|來|下|\\s)+|"
        + "(?:a|an|the|any|some|me|us|you|your|my|our|new|other|another|one|two|song|songs|something|anything|along|together|again|it|that|this|favou?rite|best|with|for|now|please|karaoke|music|\\s)+|(?:何か|なにか|一曲|曲|歌|うた|好きな|の|\\s)+|(?:노래|한|곡|하나|아무거나|좋아하는|\\s)+");

    /** The name of the song in 「唱 Bad Apple 給我聽」; null: any song will do. */
    static String wished(String text) {
        String s = text.trim();
        for (Pattern p : ASKS) {
            Matcher m = p.matcher(s);
            if (!m.find()) continue;
            String t = m.group(1).trim();
            t = t.replaceAll("^(?:Neuro|Evil|Tutel)\\b\\s*", "").trim();
            if (t.length() < 2 && Lang.han(t) == 0 || t.length() > 60 || NOTHING.matcher(t).matches()) return null;
            return t;
        }
        return null;
    }

    private static String plain(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("\\([^)]*\\)", " ").replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }

    /** The best one of them: the same name, sung by the one who was asked. Null: none of them is it for certain. */
    static Hit best(List<Hit> l, String name, String set) {
        Hit b = null; int top = 0;
        String n = plain(name);
        for (Hit h : l) {
            String t = plain(h.title);
            int p = t.equals(n) ? 10 : (" " + t + " ").contains(" " + n + " ") && n.length() >= 4 ? 5 : 0;
            if (p > 0 && set != null && h.sung(set)) p += 3;
            if (p > top) { top = p; b = h; }
        }
        return b;
    }

    /** Looks for it, and they sing it; when it is not certain which one is meant the window opens with what was found. */
    static void ask(final String name, final Mascot asked, final Mascot near) {
        final String set = asked == null ? null : Brain.base(asked.getImageSet());
        Toast.show(NeuroUi.face(near), "從 Karaoke 網站點歌", "正在找「" + TalkBox.esc(name) + "」…", NeuroSettings.ACCENT);
        Thread t = new Thread(() -> {
            try {
                Found f0 = search(name, 0);
                for (Songs.Song s : f0.here) if (plain(s.title).equals(plain(name)) && (set == null || s.by(set))) { sing(s.file, asked, near); return; }
                Hit h = best(f0.hits, name, set);
                if (h == null || busy()) { open(near, name); return; }
                File f = fetch(h, (p, w) -> { });
                sing(f, asked, near);
            } catch (Throwable e) { Toast.show(NeuroUi.face(near), "從 Karaoke 網站點歌", why(e), NeuroSettings.ACCENT); }
        }, "NeuroKaraoke");
        t.setDaemon(true);
        t.start();
    }

    static void sing(File f, Mascot asked, Mascot near) {
        for (Songs.Song s : Songs.all()) if (s.file.getName().equals(f.getName())) { Brain.sing(s, asked != null && s.by(Brain.base(asked.getImageSet())) ? asked : null, near); return; }
    }

    // ------------------------------------------------------------ the window

    static Window window;
    /** The pages of the window. */
    static final int SITE = 0, HERE = 1, QUEUE = 2, LISTS = 3;
    static void open(final Mascot near, final String words) { open(near, words, on() ? SITE : HERE); }
    static void open(final Mascot near, final String words, final int page) {
        SwingUtilities.invokeLater(() -> {
            try {
                if (window != null) window.d.dispose();
                window = new Window(near);
                window.d.setVisible(true);
                window.d.toFront();
                if (words != null) window.field.setText(words);
                window.turn(page);
            } catch (Throwable t) { log.log(Level.WARNING, "karaoke window", t); }
        });
    }

    /** Shows in the window (when there is one) how far the song is. */
    static Step step(final String title) {
        return (p, what) -> SwingUtilities.invokeLater(() -> { Window w = window; if (w == null) return; w.percent = p; w.halt.setVisible(what == null); w.say(what != null ? what : "正在抓「" + title + "」 " + p + "%"); w.bar.repaint(); });
    }
    /** Nothing is fetched any more. */
    static void fetched() { SwingUtilities.invokeLater(() -> { Window w = window; if (w == null || busy()) return; w.percent = -1; w.halt.setVisible(false); w.say(" "); w.bar.repaint(); for (Window.Row r : w.rows) r.renew(); }); }

    /** A small round button with a sign: + more, up, down, x away, > sing, . . . others. */
    static JButton sign(final char what, String tip, final Runnable does) {
        final JButton b = new JButton() {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Light.smooth(g0);
                boolean over = getModel().isRollover() && isEnabled();
                int w = getWidth(), h = getHeight(), x = w / 2, y = h / 2;
                if (over) { g.setColor(new Color(0xEC, 0xE6, 0xF3)); g.fillOval(1, 1, w - 3, h - 3); }
                g.setColor(!isEnabled() ? new Color(0xD5, 0xCD, 0xE0) : over || isSelected() ? NeuroSettings.ACCENT_DARK : NeuroSettings.MUTED);
                g.setStroke(new java.awt.BasicStroke(1.8f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                if (what == '+') { g.drawLine(x - 5, y, x + 5, y); g.drawLine(x, y - 5, x, y + 5); }
                else if (what == 'x') { g.drawLine(x - 4, y - 4, x + 4, y + 4); g.drawLine(x - 4, y + 4, x + 4, y - 4); }
                else if (what == 'r' || what == '1') {                             // round and round; with a small 1: this song only
                    java.awt.geom.AffineTransform was = g.getTransform();
                    for (int k = 0; k < 2; k++) {
                        java.awt.geom.Path2D q = new java.awt.geom.Path2D.Double(); q.moveTo(x - 7, y); q.lineTo(x - 7, y - 1); q.quadTo(x - 7, y - 4.5, x - 3.5, y - 4.5); q.lineTo(x + 6.5, y - 4.5); q.moveTo(x + 4, y - 7.2); q.lineTo(x + 6.8, y - 4.5); q.lineTo(x + 4, y - 1.8);
                        g.draw(q); g.rotate(Math.PI, x, y);
                    }
                    g.setTransform(was);
                    if (what == '1') { g.fillOval(x + 2, y, 11, 11); g.setColor(Color.WHITE); g.setFont(NeuroSettings.ui(Font.BOLD, 9)); g.drawString("1", x + 7.5f - g.getFontMetrics().stringWidth("1") / 2f, y + 9f); }
                }
                else if (what == 's') for (int k = -1; k < 2; k += 2) {
                    java.awt.geom.Path2D q = new java.awt.geom.Path2D.Double(); q.moveTo(x - 7, y - 4.5 * k); q.curveTo(x - 1, y - 4.5 * k, x - 1, y + 4.5 * k, x + 6, y + 4.5 * k); q.moveTo(x + 4, y + 4.5 * k - 2.6); q.lineTo(x + 6.8, y + 4.5 * k); q.lineTo(x + 4, y + 4.5 * k + 2.6); g.draw(q);
                }
                else if (what == 'u') g.drawPolyline(new int[]{x - 5, x, x + 5}, new int[]{y + 2, y - 3, y + 2}, 3);
                else if (what == 'd') g.drawPolyline(new int[]{x - 5, x, x + 5}, new int[]{y - 2, y + 3, y - 2}, 3);
                else for (int k = -1; k < 2; k++) g.fillOval(x + k * 6 - 2, y - 2, 4, 4);
                g.dispose();
            }
        };
        b.setContentAreaFilled(false); b.setBorderPainted(false); b.setFocusPainted(false); b.setRolloverEnabled(true);
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        Dimension d = new Dimension(28, 28); b.setPreferredSize(d); b.setMinimumSize(d); b.setMaximumSize(d);
        b.setToolTipText(Lang.t(tip));
        b.addActionListener(e -> does.run());
        return b;
    }

    static final class Window {
        final JDialog d;
        final JTextField field = new JTextField(24);
        final JLabel status = new JLabel(" ");
        final JPanel list = new JPanel();
        final JScrollPane scroll;
        final JButton more = NeuroSettings.flatButton("更多", false), halt = NeuroSettings.flatButton("取消", false);
        final List<Row> rows = new ArrayList<Row>();
        private final Mascot near;
        /** The page that is seen; the pages other than the site: what is on them, and what is above it. */
        int tab = SITE; private boolean looked = false; private String opened = null;
        final JPanel other = new JPanel(), tools = new JPanel(new BorderLayout(8, 0)); private final JPanel holder, over = new JPanel(new BorderLayout()), find; private final JLabel hint; private final Tabs tabs; private final JPanel home;
        private final JTextField pick = new JTextField(20);
        private String found = " ";
        private int page = 0, asked = 0, got = 0; private String words = "";
        private final java.util.Set<String> here = new java.util.LinkedHashSet<String>();
        private volatile int percent = -1;
        private final JComponent bar = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                if (percent < 0) return;
                Graphics2D g = Light.smooth(g0);
                g.setColor(Light.GROOVE); g.fillRoundRect(0, 0, getWidth(), 5, 5, 5);
                g.setColor(NeuroSettings.ACCENT); g.fillRoundRect(0, 0, Math.max(5, getWidth() * percent / 100), 5, 5, 5);
                g.dispose();
            }
        };

        Window(Mascot near) {
            this.near = near;
            d = new JDialog((java.awt.Frame) null, Lang.t("點歌"), false);
            d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
            Playlist.shown = () -> SwingUtilities.invokeLater(() -> { if (window == this || window == null) refresh(); });
            JLabel title = new JLabel(Lang.t("點歌"));
            title.setFont(NeuroSettings.ui(Font.BOLD, 17)); title.setForeground(NeuroSettings.TEXT);
            hint = new JLabel(" ");
            hint.setFont(NeuroSettings.ui(Font.PLAIN, 12)); hint.setForeground(NeuroSettings.MUTED);
            JPanel text = new JPanel(new BorderLayout(0, 3)); text.setOpaque(false);
            text.add(title, BorderLayout.NORTH); text.add(hint, BorderLayout.CENTER);
            JPanel head = new JPanel(new BorderLayout(12, 0)); head.setOpaque(false);
            head.add(new UiArt.Avatar("avatar_neuro", 50, NeuroSettings.ACCENT), BorderLayout.WEST); head.add(text, BorderLayout.CENTER);

            field.setFont(NeuroSettings.ui(Font.PLAIN, 14));
            Light.field(field);
            field.setBorder(Light.edge(7, 10, 7, 10));
            field.setToolTipText(Lang.t("歌名或原唱；空著就是最新的"));
            JButton go = NeuroSettings.flatButton("搜尋", true);
            go.addActionListener(e -> look(false));
            field.addActionListener(e -> look(false));
            find = new JPanel(new BorderLayout(8, 0)); find.setOpaque(false);
            find.add(field, BorderLayout.CENTER); find.add(go, BorderLayout.EAST);

            list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
            list.setBackground(Color.WHITE);
            list.setBorder(new EmptyBorder(4, 6, 6, 6));
            other.setLayout(new BoxLayout(other, BoxLayout.Y_AXIS));
            other.setBackground(Color.WHITE);
            other.setBorder(new EmptyBorder(4, 6, 6, 6));
            holder = new NeuroSettings.TrackWidth();
            holder.setBackground(Color.WHITE);
            holder.add(list, BorderLayout.NORTH);
            scroll = Light.scroll(new JScrollPane(holder), Color.WHITE);
            scroll.setBorder(BorderFactory.createLineBorder(new Color(0xE4, 0xDC, 0xEE), 1, true));
            scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            scroll.setPreferredSize(new Dimension(470, 380));
            more.addActionListener(e -> look(true));
            halt.addActionListener(e -> cancel());

            status.setFont(NeuroSettings.ui(Font.PLAIN, 12)); status.setForeground(NeuroSettings.MUTED);
            bar.setPreferredSize(new Dimension(10, 6));
            halt.setVisible(false);
            JPanel low = new JPanel(new BorderLayout(8, 4)); low.setOpaque(false);
            low.add(bar, BorderLayout.NORTH); low.add(status, BorderLayout.CENTER); low.add(halt, BorderLayout.EAST);
            low.setPreferredSize(new Dimension(10, 44));
            JLabel place = new JLabel("<html><b>" + Lang.t(NeuroCfg.on("KaraokeDelete") ? "歌暫時存在這裡，唱完就刪掉（設定可以改）" : "歌存在這裡，不會自動刪掉（設定可以改）") + "</b><br>" + where(52) + "</html>");
            place.setFont(NeuroSettings.ui(Font.PLAIN, 11.5f)); place.setForeground(NeuroSettings.MUTED);
            home = new JPanel(new BorderLayout(8, 0)); home.setOpaque(false);
            JPanel right = new JPanel(new java.awt.GridBagLayout()); right.setOpaque(false); right.add(opener());
            home.add(place, BorderLayout.CENTER); home.add(right, BorderLayout.EAST);
            JPanel foot = new JPanel(new BorderLayout(0, 6)); foot.setOpaque(false);
            foot.add(home, BorderLayout.NORTH); foot.add(low, BorderLayout.SOUTH);

            JPanel p = new JPanel(new BorderLayout(0, 10));
            p.setBackground(NeuroSettings.BG);
            p.setBorder(new EmptyBorder(14, 16, 10, 16));
            JPanel top = new JPanel(new BorderLayout(0, 12)); top.setOpaque(false);
            tabs = new Tabs();
            Light.field(pick); pick.setFont(NeuroSettings.ui(Font.PLAIN, 14)); pick.setBorder(Light.edge(7, 10, 7, 10)); pick.setToolTipText(Lang.t("打幾個字就只留下符合的"));
            pick.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { fill(); }
                @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { fill(); }
                @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { }
            });
            over.setOpaque(false); tools.setOpaque(false); over.add(find, BorderLayout.CENTER);
            over.setPreferredSize(new Dimension(10, find.getPreferredSize().height));
            top.add(head, BorderLayout.NORTH); top.add(tabs, BorderLayout.CENTER); top.add(over, BorderLayout.SOUTH);
            p.add(top, BorderLayout.NORTH); p.add(scroll, BorderLayout.CENTER); p.add(foot, BorderLayout.SOUTH);
            d.setContentPane(p);
            d.pack();
            d.setMinimumSize(new Dimension(d.getWidth(), 380));
            d.setLocationRelativeTo(null);
            tell();
        }

        // ------------------------------------------------ the pages

        /** The names of the pages; the one that is seen has a line below. */
        final class Tabs extends JComponent {
            final int[] page = on() ? new int[]{SITE, HERE, QUEUE, LISTS} : new int[]{HERE, QUEUE, LISTS};
            private final int[] left = new int[page.length + 1];
            private int over = -1;
            Tabs() {
                setPreferredSize(new Dimension(10, 32));
                setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                java.awt.event.MouseAdapter a = new java.awt.event.MouseAdapter() {
                    private int at(java.awt.event.MouseEvent e) { for (int i = 0; i < page.length; i++) if (e.getX() >= left[i] && e.getX() < left[i + 1]) return i; return -1; }
                    @Override public void mousePressed(java.awt.event.MouseEvent e) { int i = at(e); if (i >= 0) turn(page[i]); }
                    @Override public void mouseMoved(java.awt.event.MouseEvent e) { int i = at(e); if (i != Tabs.this.over) { Tabs.this.over = i; repaint(); } }
                    @Override public void mouseExited(java.awt.event.MouseEvent e) { Tabs.this.over = -1; repaint(); }
                };
                addMouseListener(a); addMouseMotionListener(a);
            }
            private String name(int p) { int n = p == QUEUE ? Playlist.queue().size() : 0; return Lang.t(p == SITE ? "網站找歌" : p == HERE ? "已經有的" : p == QUEUE ? "播放清單" : "歌單") + (n > 0 ? " " + n : ""); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Light.smooth(g0);
                int x = 0, h = getHeight();
                g.setColor(NeuroSettings.LINE); g.fillRect(0, h - 1, getWidth(), 1);
                for (int i = 0; i < page.length; i++) {
                    boolean on = page[i] == tab;
                    g.setFont(NeuroSettings.ui(on ? Font.BOLD : Font.PLAIN, 14));
                    String s = name(page[i]); int w = g.getFontMetrics(NeuroSettings.ui(Font.BOLD, 14)).stringWidth(s);
                    left[i] = x;
                    g.setColor(on ? NeuroSettings.ACCENT_DARK : i == over ? NeuroSettings.TEXT : NeuroSettings.MUTED);
                    g.drawString(s, x + 2, h - 12);
                    if (on) { g.setColor(NeuroSettings.ACCENT); g.fillRoundRect(x, h - 4, w + 4, 3, 3, 3); }
                    x += w + 26;
                }
                left[page.length] = x;
                g.dispose();
            }
        }

        void turn(int page) {
            tab = page == SITE && !on() ? HERE : page;
            holder.removeAll();
            holder.add(tab == SITE ? list : other, BorderLayout.NORTH);
            over.removeAll(); over.add(tab == SITE ? find : tools, BorderLayout.CENTER);
            home.setVisible(tab == SITE || tab == HERE);
            if (!busy()) status.setText(tab == SITE ? found : " ");
            tell();
            fill();
            holder.revalidate(); holder.repaint(); over.revalidate(); over.repaint(); tabs.repaint();
            SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
            if (tab == SITE && !looked) { looked = true; look(false); }
        }
        private void tell() {
            String s = tab == SITE ? "歌和歌詞來自粉絲做的 neurokaraoke.com。只有搜尋和點歌的時候才會連過去，抓下來的歌自己聽就好，不要再散布。" : tab == HERE ? "已經在這台電腦裡的歌，點「唱」馬上唱，點「＋」放進播放清單或歌單。"
                : tab == QUEUE ? "照順序一首接一首唱。說「別唱了」會停在這一首，「下一首」就跳過。" : "把喜歡的歌存成一份，想聽的時候整份一起唱。";
            hint.setText("<html><div style='width:300px'>" + Lang.t(s) + "</div></html>");
            hint.setVerticalAlignment(JLabel.TOP); hint.setPreferredSize(new Dimension(400, 50));                 // as high on every page: nothing jumps
        }
        /** Something in the lists has changed. */
        void refresh() { tabs.repaint(); fill(); }

        private JLabel empty(String s) {
            JLabel l = new JLabel("<html><div style='width:300px'>" + TalkBox.esc(Lang.t(s)) + "</div></html>");
            l.setFont(NeuroSettings.ui(Font.PLAIN, 14)); l.setForeground(NeuroSettings.MUTED); l.setBorder(new EmptyBorder(18, 16, 18, 16)); l.setAlignmentX(0f);
            return l;
        }
        private JPanel tool(JComponent... l) { JPanel p = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0)); p.setOpaque(false); for (JComponent c : l) { p.add(c); p.add(Box.createHorizontalStrut(8)); } return p; }
        private JButton button(String s, boolean first, Runnable r) { JButton b = NeuroSettings.flatButton(s, first); b.addActionListener(e -> r.run()); return b; }

        /** Draws the page that is seen (not the one of the site) anew. */
        void fill() {
            if (tab == SITE) return;
            int down = scroll.getVerticalScrollBar().getValue();
            boolean typing = pick.isFocusOwner();
            other.removeAll();
            if (!(tab == HERE && typing)) tools.removeAll();
            if (tab == HERE) {
                if (!typing) tools.add(pick, BorderLayout.CENTER);
                String w = plain(pick.getText());
                int n = 0;
                for (Songs.Song s : Songs.all()) if (w.isEmpty() || plain(s.shown() + " " + s.file.getName()).contains(w)) { other.add(new Line(Playlist.Item.of(s), null, -1, false)); n++; }
                if (n == 0) other.add(empty(w.isEmpty() ? "這裡還沒有歌" : "沒有符合的歌"));
            } else if (tab == QUEUE) {
                List<Playlist.Item> l = Playlist.queue(); int at = Playlist.at(); boolean going = Playlist.going();
                JButton go = button(going ? "停下來" : at > 0 && at < l.size() ? "接著唱" : "開始唱", true, () -> { if (Playlist.going()) Songs.stop(); else Playlist.go(who()); }), next = button("下一首", false, () -> Playlist.next(who()));
                go.setEnabled(!l.isEmpty()); next.setEnabled(going && Playlist.more());
                final JButton[] more = new JButton[1];
                more[0] = sign('.', "其他", () -> {
                    JPopupMenu p = new JPopupMenu();
                    item(p, "打亂順序", () -> Playlist.mix());
                    item(p, "存成歌單…", () -> { String n = ask("歌單的名字", ""); if (n != null && Playlist.create(n, Playlist.queue()) != null) say("存好了"); });
                    p.addSeparator();
                    item(p, "全部拿掉", () -> { boolean was = Playlist.going(); Playlist.clear(); if (was) Songs.stop(); });
                    p.show(more[0], 0, more[0].getHeight());
                });
                more[0].setEnabled(!l.isEmpty());
                final int m = Playlist.mode(); final boolean r = Playlist.random();
                JButton turn = sign(m == Playlist.ONE ? '1' : 'r', Playlist.called(), () -> { int to = m == Playlist.OFF ? Playlist.ALL : m == Playlist.ALL ? Playlist.ONE : Playlist.OFF; if (to != Playlist.ONE || !Playlist.repeat()) Playlist.mode(to); say(Playlist.called()); }),
                    any = sign('s', r ? "隨機播放：開" : "隨機播放：關", () -> { Playlist.random(!r); say(Playlist.random() ? "隨機播放：開" : "隨機播放：關"); });
                turn.setSelected(m != Playlist.OFF); any.setSelected(r);
                tools.add(tool(go, next, turn, any), BorderLayout.WEST); tools.add(more[0], BorderLayout.EAST);
                for (int i = 0; i < l.size(); i++) other.add(new Line(l.get(i), "", i, going && i == at));
                if (l.isEmpty()) other.add(empty("還沒有歌。在「網站找歌」或「已經有的」點歌旁邊的「＋」，就會排到這裡。"));
            } else {
                List<String> names = Playlist.names();
                if (opened != null && !names.contains(opened)) opened = null;
                if (opened == null) {
                    tools.add(tool(button("新歌單", true, () -> { String n = ask("歌單的名字", ""); if (n != null) { String made = Playlist.create(n, new ArrayList<Playlist.Item>()); if (made != null) { opened = made; fill(); } } })), BorderLayout.WEST);
                    final boolean often = Favourites.enough();
                    if (often) other.add(new Often());
                    for (String n : names) other.add(new Book(n));
                    if (names.isEmpty() && !often) other.add(empty("還沒有歌單。按「新歌單」，或在歌旁邊點「＋」再選「新歌單…」。"));
                } else {
                    final String n = opened;
                    List<Playlist.Item> l = Playlist.songs(n);
                    JButton all = button("唱這份", true, () -> { Playlist.sing(n, who()); turn(QUEUE); }); all.setEnabled(!l.isEmpty());
                    JLabel t = new JLabel(n); t.setFont(NeuroSettings.ui(Font.BOLD, 14, TalkBox.script(n))); t.setForeground(NeuroSettings.TEXT);
                    JPanel left = new JPanel(new BorderLayout(10, 0)); left.setOpaque(false);
                    left.add(button("返回", false, () -> { opened = null; fill(); }), BorderLayout.WEST); left.add(t, BorderLayout.CENTER);
                    tools.add(left, BorderLayout.CENTER); tools.add(all, BorderLayout.EAST);
                    for (int i = 0; i < l.size(); i++) other.add(new Line(l.get(i), n, i, false));
                    if (l.isEmpty()) other.add(empty("這份歌單還是空的。在歌旁邊點「＋」就能放進來。"));
                }
            }
            tools.revalidate(); tools.repaint(); other.revalidate(); other.repaint(); holder.revalidate();
            SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(down));
        }

        private Mascot who() { return near != null && !Brain.left(near) ? near : null; }
        private void item(JPopupMenu p, String s, Runnable r) { JMenuItem i = new JMenuItem(Lang.t(s)); i.setFont(NeuroSettings.ui(Font.PLAIN, 13)); i.addActionListener(e -> r.run()); p.add(i); }

        /** Asks for a name. Null: never mind. */
        String ask(String what, String old) {
            final JDialog q = new JDialog(d, Lang.t(what), true); final String[] r = {null};
            JLabel l = new JLabel(Lang.t(what)); l.setFont(NeuroSettings.ui(Font.BOLD, 14)); l.setForeground(NeuroSettings.TEXT);
            JTextField f = new JTextField(old, 20); f.setFont(NeuroSettings.ui(Font.PLAIN, 14)); Light.field(f); f.setBorder(Light.edge(7, 10, 7, 10)); f.selectAll();
            Runnable ok = () -> { if (!f.getText().trim().isEmpty()) r[0] = f.getText().trim(); q.dispose(); };
            f.addActionListener(e -> ok.run());
            JPanel b = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0)); b.setOpaque(false); b.add(button("取消", false, q::dispose)); b.add(button("好", true, ok));
            JPanel p = new JPanel(new BorderLayout(0, 10)); p.setBackground(NeuroSettings.BG); p.setBorder(new EmptyBorder(14, 16, 12, 10));
            p.add(l, BorderLayout.NORTH); p.add(f, BorderLayout.CENTER); p.add(b, BorderLayout.SOUTH);
            q.setContentPane(p); q.pack(); q.setResizable(false); q.setLocationRelativeTo(d); q.setVisible(true);
            return r[0];
        }
        /** The menu behind "+": where the song shall go. */
        void plus(final Playlist.Item i, JComponent at) {
            JPopupMenu p = new JPopupMenu();
            item(p, "加到播放清單", () -> { Playlist.add(null, i); say("「" + i.title() + "」排進播放清單了"); });
            p.addSeparator();
            for (final String n : Playlist.names()) { JMenuItem m = new JMenuItem(n); m.setFont(NeuroSettings.ui(Font.PLAIN, 13, TalkBox.script(n))); m.addActionListener(e -> say(Playlist.add(n, i) ? "放進「" + n + "」了" : "「" + n + "」裡已經有這首")); p.add(m); }
            item(p, "新歌單…", () -> { String n = ask("歌單的名字", ""); String made = n == null ? null : Playlist.create(n, java.util.Collections.singletonList(i)); if (made != null) say("放進「" + made + "」了"); });
            p.show(at, 0, at.getHeight());
        }

        /** The colours of those who sing it, at the left side of a row. */
        private void stripe(Graphics2D g, java.util.function.Predicate<String> sung, int high) {
            List<Color> c = new ArrayList<Color>();
            for (String s : new String[]{"Neuron", "Eviling", "Tuteling"}) if (sung.test(s)) c.add(Color.decode(NeuroCfg.get("CaptionColor" + s)));
            if (c.isEmpty()) c.add(new Color(0xC9, 0xC0, 0xD6));
            int top = 9, tall = high - 19;
            for (int i = 0; i < c.size(); i++) { g.setColor(c.get(i)); g.fillRoundRect(4, top + tall * i / c.size(), 4, tall / c.size() - (i + 1 < c.size() ? 1 : 0), 4, 4); }
        }
        private javax.swing.border.Border edge() { return BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xF0, 0xEA, 0xF5)), new EmptyBorder(7, 16, 7, 2)); }
        private JPanel words(String title, String below, int wide) {
            JLabel t = new JLabel("<html><div style='width:" + wide + "px'><b>" + TalkBox.esc(title) + "</b></div></html>"), s = new JLabel("<html><div style='width:" + wide + "px'>" + TalkBox.esc(below) + "</div></html>");
            t.setFont(NeuroSettings.ui(Font.BOLD, 13.5f, TalkBox.script(title))); t.setForeground(NeuroSettings.TEXT);
            s.setFont(NeuroSettings.ui(Font.PLAIN, 11.5f)); s.setForeground(NeuroSettings.MUTED);
            JPanel mid = new JPanel(new BorderLayout(0, 2)); mid.setOpaque(false); mid.add(t, BorderLayout.NORTH); mid.add(s, BorderLayout.CENTER);
            return mid;
        }
        private JPanel right(JComponent... l) { JPanel in = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 2, 0)); in.setOpaque(false); for (JComponent c : l) in.add(c); JPanel p = new JPanel(new java.awt.GridBagLayout()); p.setOpaque(false); p.add(in); return p; }

        /** A song in one of the pages that are not the site's. {@code where}: null: those that are here, "": the queue, else the name of the list. */
        final class Line extends JPanel {
            final Playlist.Item item; private final boolean now;
            Line(final Playlist.Item it, final String where, final int i, boolean now) {
                super(new BorderLayout(6, 0));
                item = it; this.now = now;
                setOpaque(false); setAlignmentX(0f); setBorder(edge());
                List<String> l = new ArrayList<String>();
                if (now) l.add(Lang.t("正在唱"));
                if (!it.who().isEmpty()) l.add(it.who());
                if (it.seconds() > 0) l.add(it.seconds() / 60 + ":" + String.format("%02d", it.seconds() % 60));
                if (it.song() == null) l.add(Lang.t(it.hit == null ? "檔案不見了" : "唱到時才抓"));
                JButton sing = NeuroSettings.flatButton("唱", where == null); sing.setBorder(new EmptyBorder(6, 13, 6, 13));
                if (where == null) {
                    sing.addActionListener(e -> { Songs.Song s = it.song(); if (s != null) Brain.sing(s, null, who()); });
                    final JButton[] b = new JButton[1]; b[0] = sign('+', "放進播放清單或歌單", () -> plus(it, b[0]));
                    add(words(it.title(), String.join("  ·  ", l), 232), BorderLayout.CENTER); add(right(b[0], sing), BorderLayout.EAST);
                } else {
                    final String list = where.isEmpty() ? null : where;
                    int n = list == null ? Playlist.queue().size() : Playlist.songs(list).size();
                    sing.addActionListener(e -> { if (list == null) Playlist.play(i, who()); else { Playlist.add(null, it); Playlist.play(Playlist.queue().size() - 1, who()); } });
                    JButton up = sign('u', "往前移", () -> Playlist.move(list, i, -1)), down = sign('d', "往後移", () -> Playlist.move(list, i, 1)), off = sign('x', "拿掉", () -> Playlist.remove(list, i));
                    up.setEnabled(i > 0); down.setEnabled(i < n - 1);
                    add(words(it.title(), String.join("  ·  ", l), 190), BorderLayout.CENTER); add(right(up, down, off, sing), BorderLayout.EAST);
                }
            }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = Light.smooth(g0);
                if (now) { g.setColor(new Color(0xFC, 0xEE, 0xF7)); g.fillRoundRect(0, 1, getWidth(), getHeight() - 3, 10, 10); }
                stripe(g, item::sung, getHeight());
                g.dispose();
            }
        }
        /** What the user asks for most: made by itself, can only be sung or kept as a list. */
        final class Often extends JPanel {
            Often() {
                super(new BorderLayout(6, 0));
                setOpaque(false); setAlignmentX(0f); setBorder(edge());
                final List<Playlist.Item> l = Favourites.top();
                List<String> t = new ArrayList<String>(); for (Playlist.Item i : l) if (t.size() < 3) t.add(i.title());
                JButton sing = button("唱這份", true, () -> { Playlist.sing(l, who()); turn(QUEUE); }); sing.setBorder(new EmptyBorder(6, 13, 6, 13));
                final JButton[] more = new JButton[1];
                more[0] = sign('.', "其他", () -> {
                    JPopupMenu p = new JPopupMenu();
                    item(p, "存成歌單…", () -> { String n = ask("歌單的名字", Lang.t("你最常點的")); if (n != null && Playlist.create(n, l) != null) { say("存好了"); fill(); } });
                    item(p, "忘掉我點過什麼", () -> { Favourites.forget(); fill(); });
                    p.show(more[0], 0, more[0].getHeight());
                });
                add(words(Lang.t("你最常點的"), Lang.t(l.size() + " 首") + "  ·  " + String.join(Lang.menu().startsWith("zh") ? "、" : ", ", t), 210), BorderLayout.CENTER);
                add(right(more[0], sing), BorderLayout.EAST);
            }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        }
        /** One of the lists: its name, how many, and what can be done with it. A click opens it. */
        final class Book extends JPanel {
            Book(final String n) {
                super(new BorderLayout(6, 0));
                setOpaque(false); setAlignmentX(0f); setBorder(edge());
                final List<Playlist.Item> l = Playlist.songs(n);
                int sec = 0; for (Playlist.Item i : l) sec += i.seconds();
                JButton sing = button("唱這份", true, () -> { Playlist.sing(n, who()); turn(QUEUE); }); sing.setBorder(new EmptyBorder(6, 13, 6, 13)); sing.setEnabled(!l.isEmpty());
                final JButton[] more = new JButton[1];
                more[0] = sign('.', "其他", () -> {
                    JPopupMenu p = new JPopupMenu();
                    item(p, "打開來改", () -> { opened = n; fill(); });
                    item(p, "接在播放清單後面", () -> { for (Playlist.Item i : l) Playlist.add(null, i); say("排進播放清單了"); });
                    item(p, "改名字…", () -> { String to = ask("歌單的名字", n); if (to != null) Playlist.rename(n, to); });
                    p.addSeparator();
                    item(p, "刪掉這份歌單", () -> { if (l.isEmpty() || sure("要刪掉歌單「" + n + "」嗎？歌本身不會刪。")) Playlist.delete(n); });
                    p.show(more[0], 0, more[0].getHeight());
                });
                add(words(n, Lang.t(l.size() + " 首") + (sec > 0 ? "  ·  " + sec / 60 + ":" + String.format("%02d", sec % 60) : ""), 210), BorderLayout.CENTER);
                add(right(more[0], sing), BorderLayout.EAST);
                setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                addMouseListener(new java.awt.event.MouseAdapter() { @Override public void mousePressed(java.awt.event.MouseEvent e) { if (SwingUtilities.isLeftMouseButton(e)) { opened = n; fill(); } } });
            }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        }
        private boolean sure(String what) {
            final JDialog q = new JDialog(d, Lang.t("歌單"), true); final boolean[] r = {false};
            JLabel l = new JLabel("<html><div style='width:240px'>" + TalkBox.esc(Lang.t(what)) + "</div></html>"); l.setFont(NeuroSettings.ui(Font.PLAIN, 14)); l.setForeground(NeuroSettings.TEXT);
            JPanel b = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0)); b.setOpaque(false); b.add(button("取消", false, q::dispose)); b.add(button("刪掉", true, () -> { r[0] = true; q.dispose(); }));
            JPanel p = new JPanel(new BorderLayout(0, 12)); p.setBackground(NeuroSettings.BG); p.setBorder(new EmptyBorder(14, 16, 12, 10)); p.add(l, BorderLayout.CENTER); p.add(b, BorderLayout.SOUTH);
            q.setContentPane(p); q.pack(); q.setResizable(false); q.setLocationRelativeTo(d); q.setVisible(true);
            return r[0];
        }

        private void say(String s) { status.setText("<html><div style='width:270px'>" + TalkBox.esc(Lang.t(s)) + "</div></html>"); }

        /** Asks the site. {@code next}: the following page of the same. */
        void look(boolean next) {
            if (next) page++; else { page = 0; words = field.getText().trim(); }
            final int mine = ++asked, p = page;
            final String w = words;
            if (!busy()) say("正在問網站…");
            Thread t = new Thread(() -> {
                Found f = null; String no = null;
                try { f = search(w, p); } catch (Throwable e) { no = why(e); }
                final Found found = f; final String wrong = no;
                SwingUtilities.invokeLater(() -> { if (mine == asked) show(found, wrong, next); });
            }, "NeuroKaraoke");
            t.setDaemon(true);
            t.start();
        }

        void show(Found f, String wrong, boolean next) {
            if (f == null) { if (next) page--; if (!busy()) say(wrong); return; }
            if (!next) { list.removeAll(); rows.clear(); here.clear(); got = 0; } else list.remove(more);
            got += f.got;
            for (Songs.Song s : f.here) here.add(s.title);
            for (Hit h : f.hits) { Row r = new Row(h); rows.add(r); list.add(r); }
            if (got < f.all && f.got > 0) { more.setAlignmentX(0f); list.add(Box.createVerticalStrut(6)); list.add(more); }
            String already = here.isEmpty() ? null : "「" + (here.size() < 3 ? String.join("」「", here) : here.iterator().next() + "」…「" + new ArrayList<String>(here).get(here.size() - 1)) + "」已經在桌寵裡，右鍵選單就能點，這裡不再列出";
            if (rows.isEmpty() && already != null) {                                                                // an empty list would look as if it had not been found
                JLabel l = new JLabel("<html><div style='width:300px'>" + TalkBox.esc(Lang.t(already)) + "</div></html>");
                l.setFont(NeuroSettings.ui(Font.PLAIN, 14)); l.setForeground(NeuroSettings.TEXT); l.setBorder(new EmptyBorder(18, 16, 18, 16)); l.setAlignmentX(0f);
                list.add(l);
            }
            list.revalidate(); list.repaint();
            if (!next) SwingUtilities.invokeLater(() -> scroll.getVerticalScrollBar().setValue(0));
            if (!busy()) say(f.all == 0 ? "找不到，換個寫法試試（多半是英文或日文歌名）" : words.isEmpty() ? "最新的在最上面，網站上一共有 " + f.all + " 首" : rows.isEmpty() ? " " : already == null ? "找到 " + f.all + " 首" : already);
            found = status.getText();
        }

        void take(final Hit h) {
            if (busy()) { say("一次抓一首，等這首好了再點"); return; }
            Thread t = new Thread(() -> {
                String end;
                try {
                    File f = fetch(h, step(h.title));
                    end = "抓好了，牠們準備上台";
                    sing(f, null, who());
                } catch (Throwable e) { end = why(e); }
                final String s = end;
                SwingUtilities.invokeLater(() -> { percent = -1; halt.setVisible(false); say(s); bar.repaint(); for (Row r : rows) r.renew(); });
            }, "NeuroKaraoke");
            t.setDaemon(true);
            t.start();
        }

        /** One song: who sings it (in their colours), its name, whose it is, and a button. */
        final class Row extends JPanel {
            final Hit h; final JButton sing;
            private final JLabel small = new JLabel();
            Row(Hit h) {
                super(new BorderLayout(6, 0));
                this.h = h;
                setOpaque(false);
                setAlignmentX(0f);
                setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xF0, 0xEA, 0xF5)), new EmptyBorder(7, 16, 7, 2)));
                JLabel t = new JLabel(TalkBox.esc(h.title));
                t.setText("<html><div style='width:232px'><b>" + TalkBox.esc(h.title) + "</b></div></html>");
                t.setFont(NeuroSettings.ui(Font.BOLD, 13.5f, TalkBox.script(h.title))); t.setForeground(NeuroSettings.TEXT);
                small.setFont(NeuroSettings.ui(Font.PLAIN, 11.5f)); small.setForeground(NeuroSettings.MUTED);
                JPanel mid = new JPanel(new BorderLayout(0, 2)); mid.setOpaque(false);
                mid.add(t, BorderLayout.NORTH); mid.add(small, BorderLayout.CENTER);
                sing = NeuroSettings.flatButton("唱", true);
                sing.addActionListener(e -> take(h));
                sing.setBorder(new EmptyBorder(6, 13, 6, 13));
                final JButton[] b = new JButton[1]; b[0] = sign('+', "放進播放清單或歌單", () -> plus(Playlist.Item.of(h), b[0]));
                add(mid, BorderLayout.CENTER); add(right(b[0], sing), BorderLayout.EAST);
                renew();
            }
            void renew() {
                List<String> l = new ArrayList<String>();
                if (!h.covers.isEmpty()) l.add(h.singers());
                if (!h.by.isEmpty()) l.add(Lang.t("原唱") + " " + String.join(", ", h.by));
                if (!h.length().isEmpty()) l.add(h.length());
                if (!h.words) l.add(Lang.t("沒有歌詞"));
                if (have(h) != null) l.add(Lang.t("已經抓好了"));
                small.setText("<html><div style='width:232px'>" + TalkBox.esc(String.join("  ·  ", l)) + "</div></html>");
            }
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
            @Override protected void paintComponent(Graphics g0) {
                super.paintComponent(g0);
                Graphics2D g = Light.smooth(g0);
                stripe(g, h::sung, getHeight());
                g.dispose();
            }
        }
    }
}
