package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Songs one after another: the queue ("播放清單") that is sung now, and lists with a name ("歌單") the user keeps. Songs that are here and songs of the site can be mixed;
 * one from the site is fetched when its turn comes, the next one already while the one before is sung. Kept in conf/songlists.tsv.
 */
final class Playlist {
    private Playlist() {}
    private static final Logger log = Logger.getLogger(Playlist.class.getName());
    /** Test hook. */
    static File file = new File("./conf/songlists.tsv");
    static long PAUSE_MS = 1200;

    /** One song: a file of the folder, or one of the site (then the file is there only once it has been fetched). */
    static final class Item {
        final String file; final Karaoke.Hit hit;
        private Item(String file, Karaoke.Hit hit) { this.file = file; this.hit = hit; }
        static Item of(Songs.Song s) { return new Item(s.file.getName(), null); }
        static Item of(Karaoke.Hit h) { Songs.Song own = Karaoke.own(h); return own != null ? of(own) : new Item(null, h); }
        /** Null: it must be fetched first, or it is gone. */
        Songs.Song song() {
            File there = hit == null ? null : Karaoke.have(hit);
            String n = there != null ? there.getName() : file;
            if (n != null) for (Songs.Song s : Songs.all()) if (s.file.getName().equals(n)) return s;
            return null;
        }
        String title() { return hit != null ? hit.title : Songs.named(new File(file)).title; }
        /** 「Neuro & Evil」 */
        String who() { if (hit != null) return hit.singers(); int i = file.indexOf(" - "); return i > 0 ? file.substring(0, i) : ""; }
        boolean sung(String set) { if (hit != null) return hit.sung(set); Songs.Song s = Songs.named(new File(file)); return "Tuteling".equals(set) ? s.turtle() : s.who.contains(set); }
        int seconds() { if (hit != null) return hit.seconds; Songs.Song s = song(); return s == null || !s.scored() ? 0 : (int) s.length(); }
        boolean same(Item o) { return hit != null ? o.hit != null && hit.id.equals(o.hit.id) : file.equals(o.file); }
        String line() {
            if (hit == null) return "file\t" + plain(file);
            return "site\t" + plain(hit.id) + "\t" + plain(hit.title) + "\t" + plain(hit.path) + "\t" + hit.seconds + "\t" + (hit.words ? 1 : 0) + "\t" + plain(String.join("|", hit.covers)) + "\t" + plain(String.join("|", hit.by));
        }
        static Item read(String[] p) {
            if (p[0].equals("file") && p.length > 1 && !p[1].isEmpty() && p[1].lastIndexOf('.') > 0) return new Item(p[1], null);
            if (!p[0].equals("site") || p.length < 6 || !p[1].matches("[0-9a-zA-Z-]{8,64}") || p[3].contains("..") || p[3].contains("://")) return null;
            Karaoke.Hit h = new Karaoke.Hit();
            h.id = p[1]; h.title = p[2]; h.path = p[3];
            try { h.seconds = Integer.parseInt(p[4]); } catch (NumberFormatException e) { }
            h.words = p[5].equals("1");
            if (p.length > 6 && !p[6].isEmpty()) h.covers.addAll(Arrays.asList(p[6].split("\\|")));
            if (p.length > 7 && !p[7].isEmpty()) h.by.addAll(Arrays.asList(p[7].split("\\|")));
            return new Item(null, h);
        }
    }
    private static String plain(String s) { return s == null ? "" : s.replaceAll("[\\t\\r\\n]+", " "); }

    // ------------------------------------------------------------ what is kept

    private static Map<String, List<Item>> lists = null;
    private static final List<Item> queue = new ArrayList<Item>();
    /** Which one of the queue is sung, or was the last one; -1: none yet. */
    private static int at = -1;
    private static boolean going = false;
    /** What comes after a song: the next one and then nothing (OFF), the whole list again (ALL), or the same one again (ONE: only for now, it is not kept). */
    static final int OFF = 0, ALL = 1, ONE = 2;
    private static int mode = OFF;
    /** In any order: every song once before one comes again. The list itself stays as the user has put it. */
    private static boolean random = false;
    private static final java.util.Set<Item> round = Collections.newSetFromMap(new java.util.IdentityHashMap<Item, Boolean>());
    private static Item drawn = null, current = null;                                               // the one that will be next at random; the one that is sung
    private static final java.util.Random dice = new java.util.Random();
    private static int turn = 0, failed = 0;
    /** What shows them: told after every change. */
    static volatile Runnable shown = null;

    private static void load() {
        if (lists != null) return;
        lists = new LinkedHashMap<String, List<Item>>();
        if (!file.isFile()) return;
        try {
            List<Item> l = null;
            for (String x : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                String[] p = x.split("\t", -1);
                if (p[0].equals("list") && p.length > 1) lists.put(p[1], l = new ArrayList<Item>());
                else if (p[0].equals("queue")) { l = queue; mode = p.length > 1 && p[1].equals("loop") ? ALL : OFF; random = p.length > 2 && p[2].equals("random"); }
                else if (l != null) { Item i = Item.read(p); if (i != null) l.add(i); }
            }
        } catch (IOException e) { log.log(Level.WARNING, "song lists", e); }
    }
    private static void save() {
        StringBuilder b = new StringBuilder("# the lists of songs, written by the pet\n");
        for (Map.Entry<String, List<Item>> e : lists.entrySet()) { b.append("list\t").append(plain(e.getKey())).append('\n'); for (Item i : e.getValue()) b.append(i.line()).append('\n'); }
        b.append("queue\t").append(mode == ALL ? "loop" : "").append(random ? "\trandom" : "").append('\n'); for (Item i : queue) b.append(i.line()).append('\n');
        try {
            File n = new File(file.getPath() + ".new");
            if (file.getParentFile() != null) file.getParentFile().mkdirs();
            Files.write(n.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(n.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { log.log(Level.WARNING, "song lists", e); }
    }
    private static void changed(boolean kept) { if (kept) save(); Runnable r = shown; if (r != null) r.run(); }
    /** Test hook: forgets everything and reads the file again. */
    static synchronized void again() { lists = null; queue.clear(); at = -1; mode = OFF; random = going = false; forget(); turn++; load(); }
    private static void forget() { round.clear(); drawn = null; }

    static synchronized List<String> names() { load(); return new ArrayList<String>(lists.keySet()); }
    static synchronized List<Item> songs(String name) { load(); List<Item> l = lists.get(name); return l == null ? new ArrayList<Item>() : new ArrayList<Item>(l); }
    static synchronized List<Item> queue() { load(); return new ArrayList<Item>(queue); }
    static synchronized int at() { return at; }
    static synchronized boolean going() { return going; }
    static synchronized int mode() { load(); return mode; }
    static synchronized void mode(int m) { load(); mode = m; changed(true); }
    static void loop(boolean on) { mode(on ? ALL : OFF); }
    static synchronized boolean random() { load(); return random; }
    static synchronized void random(boolean on) { load(); if (random == on) return; random = on; forget(); if (going && current != null) round.add(current); changed(true); }

    /** The number of the one that follows, or -1. {@code around}: after the last one it begins again. */
    private static int follow(boolean around) {
        if (queue.isEmpty()) return -1;
        if (!random) return at + 1 < queue.size() ? at + 1 : around ? 0 : -1;
        if (drawn != null && place(drawn) >= 0 && (around || !round.contains(drawn))) return place(drawn);
        List<Item> can = new ArrayList<Item>();
        for (Item i : queue) if (!round.contains(i)) can.add(i);
        if (can.isEmpty()) { if (!around) return -1; for (Item i : queue) if (i != current) can.add(i); if (can.isEmpty()) can.addAll(queue); }
        drawn = can.get(dice.nextInt(can.size()));
        return place(drawn);
    }
    private static int place(Item i) { for (int k = 0; k < queue.size(); k++) if (queue.get(k) == i) return k; return -1; }
    /** The song that is sung now again and again; one that was asked for alone comes into the queue for that. False: nobody sings. */
    static synchronized boolean repeat() {
        load();
        Songs.Song s = Songs.current();
        if (s == null) return false;
        Songs.Song o = going && at >= 0 && at < queue.size() ? queue.get(at).song() : null;
        if (o == null || !o.file.equals(s.file)) { Item i = Item.of(s); at = Math.min(queue.size(), Math.max(-1, at) + 1); queue.add(at, i); current = i; round.add(i); going = true; failed = 0; turn++; }
        mode(ONE);
        return true;
    }

    /** A new list; the name it really got, or null when there is no name. */
    static synchronized String create(String name, List<Item> with) {
        load();
        String n = plain(name).trim(), free;
        if (n.isEmpty()) return null;
        if (n.length() > 40) n = n.substring(0, 40).trim();
        free = n;
        for (int k = 2; lists.containsKey(free); k++) free = n + " " + k;
        lists.put(free, new ArrayList<Item>(with));
        changed(true);
        return free;
    }
    static synchronized void delete(String name) { load(); if (lists.remove(name) != null) changed(true); }
    static synchronized void rename(String name, String to) {
        load();
        String n = plain(to).trim();
        if (n.isEmpty() || n.equals(name) || lists.containsKey(n) || !lists.containsKey(name)) return;
        Map<String, List<Item>> m = new LinkedHashMap<String, List<Item>>();
        for (Map.Entry<String, List<Item>> e : lists.entrySet()) m.put(e.getKey().equals(name) ? n : e.getKey(), e.getValue());
        lists = m;
        changed(true);
    }
    /** Into the list with this name (null: the queue). False: it is in it already. */
    static synchronized boolean add(String name, Item i) {
        load();
        List<Item> l = name == null ? queue : lists.get(name);
        if (l == null) return false;
        if (name != null) for (Item o : l) if (o.same(i)) return false;
        l.add(i);
        changed(true);
        return true;
    }
    static synchronized void remove(String name, int i) {
        load();
        List<Item> l = name == null ? queue : lists.get(name);
        if (l == null || i < 0 || i >= l.size()) return;
        l.remove(i);
        if (name == null && i <= at) at--;                                                          // the one that is sung goes on; after it comes the one that is there now
        changed(true);
    }
    static synchronized void move(String name, int i, int by) {
        load();
        List<Item> l = name == null ? queue : lists.get(name);
        int to = i + by;
        if (l == null || i < 0 || to < 0 || i >= l.size() || to >= l.size()) return;
        l.add(to, l.remove(i));
        if (name == null) at = at == i ? to : i < at && to >= at ? at - 1 : i > at && to <= at ? at + 1 : at;
        changed(true);
    }
    /** Another order for those that are still to come (all of them when nothing is sung). */
    static synchronized void mix() { load(); Collections.shuffle(queue.subList(going ? Math.min(queue.size(), at + 1) : 0, queue.size())); if (!going) at = -1; changed(true); }
    static synchronized void clear() { load(); queue.clear(); forget(); at = -1; going = false; if (mode == ONE) mode = OFF; turn++; changed(true); }
    /** A song from the site that is in a list stays here, also when the others are taken away after singing. */
    static synchronized boolean keeps(String fileName) {
        load();
        List<List<Item>> all = new ArrayList<List<Item>>(lists.values()); all.add(queue);
        for (List<Item> l : all) for (Item i : l) { File f = i.hit == null ? null : Karaoke.have(i.hit); if (f != null && f.getName().equals(fileName)) return true; }
        return false;
    }

    // ------------------------------------------------------------ singing them

    /** This list, from its beginning. */
    static void sing(String name, Mascot near) {
        synchronized (Playlist.class) { load(); List<Item> l = lists.get(name); if (l == null || l.isEmpty()) return; }
        sing(songs(name), near);
    }
    /** These, instead of what was waiting. */
    static void sing(List<Item> l, Mascot near) {
        if (l.isEmpty()) return;
        int first;
        synchronized (Playlist.class) { load(); queue.clear(); queue.addAll(l); forget(); at = -1; if (mode == ONE) mode = OFF; first = Math.max(0, follow(true)); changed(true); }
        play(first, near);
    }
    /** Goes on where it was (or begins). */
    static void go(Mascot near) { int i; synchronized (Playlist.class) { load(); if (queue.isEmpty()) return; i = at < 0 || at >= queue.size() ? Math.max(0, follow(true)) : at; } play(i, near); }
    /** The next one. False: there is none. */
    static boolean next(Mascot near) {
        int i;
        synchronized (Playlist.class) { load(); i = follow(mode != OFF); if (i < 0) return false; }
        play(i, near);
        return true;
    }
    /** Somebody said it is enough: it stays at this song. */
    static synchronized void pause() { if (!going) return; going = false; turn++; changed(false); }

    static void play(final int i, final Mascot near) { synchronized (Playlist.class) { failed = 0; } start(i, near, true); }

    private static void start(final int i, final Mascot near, final boolean asked) {
        final Item it; final int mine;
        synchronized (Playlist.class) {
            load();
            if (i < 0 || i >= queue.size()) return;
            it = current = queue.get(i); at = i; going = true; mine = ++turn; drawn = null;
            if (round.containsAll(queue)) round.clear();
            round.add(it);
            changed(false);
        }
        Thread t = new Thread(() -> {
            String no = null;
            try {
                Songs.Song s = it.song();
                if (s == null && it.hit != null) { fetch(it, mine); s = it.song(); }
                synchronized (Playlist.class) { if (mine != turn) return; }
                if (s == null) no = "找不到「" + it.title() + "」";
                else if (!Songs.any(s)) no = "會唱「" + it.title() + "」的不在";
                else {
                    synchronized (Playlist.class) { if (mine != turn) return; }
                    if (asked || mode() != ONE) Favourites.chose(s);                 // all night the same one: chosen once
                    Brain.sing(s, null, near, !asked);                                              // without the lock: it needs others
                    ahead(mine);
                    return;
                }
            } catch (Throwable e) { log.log(Level.INFO, "a song of the list", e); no = Karaoke.why(e); }
            boolean enough;
            synchronized (Playlist.class) { if (mine != turn) return; enough = ++failed >= Math.min(3, queue.size()) || mode == ONE; if (enough) { going = false; turn++; changed(false); } }
            Toast.show(NeuroUi.face(near), "播放清單", no, NeuroSettings.ACCENT);
            if (!enough) step(mine);
        }, "NeuroPlaylist");
        t.setDaemon(true);
        t.start();
    }

    private static void fetch(Item it, int mine) throws Exception {
        if (!Karaoke.on()) throw new IOException("從網站點歌是關掉的");
        for (int k = 0; Karaoke.busy() && k < 600; k++) { synchronized (Playlist.class) { if (mine != turn) return; } Thread.sleep(200); }
        if (it.song() == null) Karaoke.fetch(it.hit, Karaoke.step(it.hit.title));
        Karaoke.fetched();
    }
    /** The next one is fetched while this one is sung: no waiting between them. */
    private static void ahead(int mine) {
        Item n;
        synchronized (Playlist.class) { if (mine != turn || mode == ONE) return; int i = follow(mode != OFF); if (i < 0) return; n = queue.get(i); }
        if (n.hit == null || n.song() != null || !Karaoke.on()) return;
        try { Thread.sleep(4000); fetch(n, mine); } catch (Throwable e) { log.log(Level.INFO, "the next song", e); }                  // its turn will tell
    }

    private static void step(int mine) {
        int i;
        synchronized (Playlist.class) {
            if (mine != turn || !going) return;
            i = mode == ONE && at >= 0 && at < queue.size() && queue.get(at) == current ? at : follow(mode != OFF);
            if (i < 0) { going = false; at = -1; forget(); changed(false); return; }
        }
        start(i, null, false);
    }
    /** Will another one follow? */
    static synchronized boolean more() { return going && follow(mode != OFF) >= 0; }
    /** A song is over. {@code through}: it was sung to its end (or can not be played at all); otherwise something else came up, and the list waits. */
    static void over(boolean through, boolean broken) {
        final int mine;
        synchronized (Playlist.class) {
            if (!going) return;
            if (!through || broken && (++failed >= Math.min(3, queue.size()) || mode == ONE)) { pause(); return; }
            if (!broken) failed = 0;
            mine = turn;
        }
        Brain.later(PAUSE_MS, () -> step(mine));
    }

    // ------------------------------------------------------------ by word

    private static final Pattern NEXT = Pattern.compile("^(?:請|幫我|再|就)*(?:換|唱|放|播|來|跳到?|切)*下一?首(?:歌|曲)?[吧啊呀啦嘛喔謝]*$|^(?:換|切)一?首(?:歌|曲)?[吧啊呀啦嘛喔]*$|^(?:跳過|不要|換掉)這首(?:歌)?[吧啊呀啦嘛喔]*$"
        + "|^(?:please )?(?:(?:play|sing|skip to|go to) )?(?:the )?next (?:song|one|track)(?: please)?$|^skip(?: (?:this|the|it))?(?: song| one| track)?(?: please)?$|^次の(?:曲|歌)(?:に|へ|を)?.{0,8}$|^다음 ?(?:곡|노래).{0,8}$");
    static final Pattern LIST = Pattern.compile("歌單|播放清單|播放列表|\\bplay ?list|プレイリスト|재생 ?목록|플레이 ?리스트"), PLAY = Pattern.compile("唱|播(?!放清單|放列表)|放(?!清單|列表)|\\bsing|\\bplay\\b|\\bstart|開始|流し|歌って|再生|かけ|불러|틀어|재생");
    private static String low(String text) { return S2T.convert(When.half(text)).toLowerCase(Locale.ROOT).replaceAll("[!?.,~。！？，～、]+", " ").trim(); }

    private static final String ON = "^(?:請|幫我|幫忙|開啟|打開|開|改成|設成|我要|please )*", END = "(?: ?please)?[吧啊呀啦嘛喔謝]*$";
    private static final Pattern STOP = Pattern.compile("^(?:請|幫我)*(?:取消|關掉|關閉|停止|不要|別)(?:單曲|歌單|清單|播放清單)?(?:循環|重複)(?:播放)?了?" + END + "|^(?:stop (?:repeating|looping)(?: (?:this|the|it).{0,12})?|(?:repeat|loop) off|turn off (?:repeat|loop)(?:ing)?)" + END + "|^リピート(?:を)?(?:やめて|オフ|解除).{0,6}$|^반복 ?(?:꺼|취소|그만).{0,4}$"),
        ORDER = Pattern.compile("^(?:請|幫我)*(?:取消|關掉|關閉|停止|不要|別)(?:隨機|亂序)(?:播放|播|唱)?了?" + END + "|^(?:stop shuffling|shuffle off|turn off shuffle)" + END + "|^シャッフル(?:を)?(?:やめて|オフ|解除).{0,6}$|^(?:셔플|랜덤 ?재생) ?(?:꺼|취소|그만).{0,4}$"),
        SAME = Pattern.compile(ON + "(?:單曲(?:循環|重複)(?:播放)?|(?:一直|重複|循環)(?:播放|唱|播|放)(?:這|同)一?首(?:歌|曲)?|(?:這|同)一?首(?:歌|曲)?(?:一直|重複|循環)(?:播放|唱|播|放)?)" + END
            + "|^(?:please )?(?:(?:repeat|loop) (?:this|the|it|one)(?: (?:song|one|track))?|put (?:this|it)(?: song)? on (?:repeat|loop))" + END + "|^(?:(?:この曲|この歌)(?:を)?|[1一]曲)リピート.{0,6}$|^(?:한 ?곡|이 ?(?:곡|노래)) ?반복.{0,4}$"),
        WHOLE = Pattern.compile(ON + "(?:(?:歌單|播放清單|清單|播放列表|列表|全部|整份)(?:循環|重複)(?:播放)?|循環播放(?:歌單|播放清單|清單|全部)?)" + END + "|^(?:please )?(?:repeat|loop) (?:all|everything|(?:my |the )?(?:play ?list|queue|list))" + END + "|^(?:全曲|プレイリスト(?:を)?)リピート.{0,6}$|^전체 ?반복.{0,4}$"),
        MIXED = Pattern.compile(ON + "(?:歌單|播放清單|清單)?(?:隨機|亂序)(?:播放|播|唱)(?:歌單|播放清單|清單)?" + END + "|^(?:please )?(?:shuffle(?: (?:all|(?:my |the )?(?:play ?list|queue|list|songs)))?|(?:turn on|play on) shuffle)" + END + "|^シャッフル(?:再生)?.{0,6}$|^(?:셔플|랜덤 ?재생).{0,4}$");
    /** 「單曲循環」, 「隨機播放」, "stop repeating": only when there is something it can be about. */
    private static String manner(String s) {
        boolean some = Songs.on() || going() || !queue().isEmpty();
        if (STOP.matcher(s).find()) return mode() != OFF ? "off" : null;
        if (ORDER.matcher(s).find()) return random() ? "order" : null;
        return !some ? null : SAME.matcher(s).find() ? "same" : WHOLE.matcher(s).find() ? "whole" : MIXED.matcher(s).find() && !queue().isEmpty() ? "mixed" : null;
    }
    /** What the button and the words do, and how it is called. */
    static String called() { return mode() == ONE ? "單曲循環" : mode() == ALL ? "歌單循環" : "不循環"; }

    /** 「下一首」, 「唱歌單 睡前」, 「play my playlist」: does it mean us? "next", "queue", "open", "=name", what manner() says, or null. */
    static String wish(String text) {
        if (text == null || text.length() > 80) return null;
        String s = low(text);
        String how = manner(s); if (how != null) return how;
        if (NEXT.matcher(s).find()) return Songs.on() || going() ? "next" : null;
        if (!LIST.matcher(s).find()) return null;
        String best = null;
        for (String n : names()) { String q = low(n); if (!q.isEmpty() && s.contains(q) && (best == null || n.length() > best.length())) best = n; }
        if (!PLAY.matcher(s).find()) return s.replaceAll("歌單|播放清單|播放列表|play ?list|プレイリスト|재생 ?목록|플레이 ?리스트|打開|開啟|開|的|我|幫|一下|看|給|吧|\\b(?:my|the|show|open|me|please)\\b|を|開いて|見せて|보여 ?줘|열어 ?줘?", "").trim().isEmpty() ? "open" : null;
        if (best != null) return "=" + best;
        return queue().isEmpty() ? "open" : "queue";
    }
    /** Does it. False: it was not meant for us. */
    static boolean command(String text, Mascot near) {
        String w = wish(text);
        if (w == null) return false;
        if (w.equals("same") || w.equals("whole") || w.equals("off") || w.equals("mixed") || w.equals("order")) {
            if (w.equals("same")) { if (!repeat()) mode(ONE); } else if (w.equals("whole")) mode(ALL); else if (w.equals("off")) mode(OFF); else random(w.equals("mixed"));
            Toast.show(NeuroUi.face(near), "播放清單", w.equals("mixed") ? "隨機播放：開" : w.equals("order") ? "隨機播放：關" : called(), NeuroSettings.ACCENT);
            if (!Songs.on() && !going() && !w.equals("off") && !w.equals("order")) go(near);
            return true;
        }
        if (w.startsWith("=") && low(text).matches(".*(?:隨機|亂序|shuffle|シャッフル|셔플|랜덤).*")) random(true);
        if (w.equals("next")) { if (!next(near)) Brain.sing(null, null, near); }
        else if (w.equals("queue")) go(near);
        else if (w.equals("open") || songs(w.substring(1)).isEmpty()) Karaoke.open(near, null, w.equals("open") && !names().isEmpty() ? Karaoke.LISTS : w.equals("open") ? Karaoke.QUEUE : Karaoke.LISTS);
        else sing(w.substring(1), near);
        return true;
    }
}
