package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Main;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.swing.SwingUtilities;

/**
 * New versions without going back to the website: asks now and then whether there is one, and only when somebody presses "update" it is fetched, put in place (Swap) and the pet started again.
 * What is new stands in a small list (made by tools_src/pack/push.py) that is signed; without the right signature nothing happens, wherever the list came from.
 * Nothing is sent but the question for that list.
 */
final class Updater {
    private static final Logger log = Logger.getLogger(Updater.class.getName());
    /** The list: first where it is quick in China, then where it is always. Both are asked, the newer one counts. */
    private static final String FROM = "https://modelscope.cn/models/weiwei1129/NeuroPet/resolve/master/update.txt https://github.com/weiwei1129/NeuroPet/releases/latest/download/update.txt";
    private static final String HEAD = "NeuroPet update 1";
    static final long FIRST_MS = 90000, EVERY_MS = 12 * 3600000L, LATER_MS = 24 * 3600000L;
    /** Test hooks: another key; what to do instead of closing the pet. */
    static volatile String mockKey = null;
    static volatile Runnable mockExit = null;
    static volatile boolean noCards = false;
    /** How the last update went ("ok", "failed"), once told. */
    static volatile String last = null;

    private Updater() {}

    static final class Info {
        String version, needs = "", name, sha, urls; long bytes;
        final Map<String, List<String>> notes = new LinkedHashMap<String, List<String>>();
        String text;
        /** What is new, in the language of the menus. */
        List<String> notes() { for (String l : new String[]{Lang.menu(), "en", "zh-TW"}) if (notes.containsKey(l)) return notes.get(l); return new ArrayList<String>(); }
    }

    /** What there is, 0..100 while it is being fetched (-1 otherwise), and what went wrong the last time. */
    static volatile Info found = null;
    static volatile int percent = -1;
    static volatile String wrong = null;
    static volatile boolean asking = false;
    private static volatile boolean stop = false;
    private static Toast card = null;
    private static RandomAccessFile open;

    // ------------------------------------------------------------ versions

    private static String own;
    static synchronized String version() { if (own == null) own = resource("/neuro_version.txt"); return own; }
    private static String resource(String name) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Updater.class.getResourceAsStream(name), StandardCharsets.UTF_8))) { return r.readLine().trim(); } catch (Exception e) { return ""; }
    }
    /** 2026.12.28-2 is newer than 2026.12.28. */
    static int compare(String a, String b) {
        String[] x = a.split("[.-]"), y = b.split("[.-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) { int p = i < x.length ? number(x[i]) : 0, q = i < y.length ? number(y[i]) : 0; if (p != q) return p < q ? -1 : 1; }
        return 0;
    }
    private static int number(String s) { try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; } }

    // ------------------------------------------------------------ the list

    /** Reads it; throws when it is not signed by the maker of the pet. */
    static Info read(String text) throws Exception {
        text = text.replace("\r", "");
        int at = text.lastIndexOf("\nsig\t");
        if (!text.startsWith(HEAD + "\n") || at < 0) throw new IOException("not a list of a version");
        String body = text.substring(0, at + 1), sig = text.substring(at + 5).trim();
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(mockKey != null ? mockKey : resource("/neuro_update_key.txt")))));
        s.update(body.getBytes(StandardCharsets.UTF_8));
        if (!s.verify(Base64.getDecoder().decode(sig))) throw new IOException("wrong signature");
        Info i = new Info(); i.text = text;
        for (String l : body.split("\n")) {
            String[] c = l.split("\t");
            if (c[0].equals("version")) i.version = c[1];
            else if (c[0].equals("needs")) i.needs = c[1];
            else if (c[0].equals("file")) { i.name = c[1]; i.bytes = Long.parseLong(c[2]); i.sha = c[3]; i.urls = c[4]; }
            else if (c[0].equals("note")) i.notes.computeIfAbsent(c[1], k -> new ArrayList<String>()).add(c[2]);
        }
        if (i.version == null || i.name == null || !i.name.matches("[A-Za-z0-9_.-]+\\.zip") || !i.sha.matches("[0-9a-f]{64}")) throw new IOException("the list is not complete");
        return i;
    }

    private static String from() { return System.getProperty("neuro.updateFrom", FROM).trim(); }

    /** The newest list of all places, or null when there is nothing newer than this one. */
    static Info ask() throws IOException {
        Info best = null; IOException last = null; boolean any = false;
        for (String url : from().split("\\s+")) {
            if (url.isEmpty()) continue;
            try { Info i = read(Net.text(url)); any = true; if (best == null || compare(i.version, best.version) > 0) best = i; }
            catch (Exception e) { log.info("update list " + url + ": " + e); last = e instanceof IOException ? (IOException) e : new IOException(e); }
        }
        if (!any && last != null) throw last;
        return best != null && compare(best.version, version()) > 0 ? best : null;
    }
    /** Too old for this file: some of what it takes for granted is missing. */
    static boolean tooOld(Info i) { return !i.needs.isEmpty() && compare(version(), i.needs) < 0; }

    // ------------------------------------------------------------ now and then

    static void start() {
        Thread t = new Thread(() -> {
            try { hold(); after(); } catch (Throwable e) { log.log(Level.WARNING, "after an update", e); }
            if (from().isEmpty() || version().isEmpty()) return;
            try { News.afterStart(); } catch (Throwable e) { log.log(Level.WARNING, "what is new", e); }
            long next = System.currentTimeMillis() + FIRST_MS;
            while (true) {
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
                if (System.currentTimeMillis() < next || !NeuroCfg.on("UpdateCheck") || Brain.busy() || Brain.quiet() || percent >= 0) continue;
                next = System.currentTimeMillis() + EVERY_MS;
                try { Info i = ask(); found = i; if (i != null && !i.version.equals(NeuroCfg.get("UpdateSkip"))) { offer(i); next = System.currentTimeMillis() + LATER_MS; } } catch (Throwable e) { log.info("no answer about a new version: " + e); }
            }
        }, "NeuroUpdate");
        t.setDaemon(true); t.setPriority(Thread.MIN_PRIORITY); t.start();
    }

    /** Swap waits until this is free: then the pet is closed. */
    private static synchronized void hold() throws IOException {
        if (open != null) return;
        File d = Own.file("update"); if (!d.isDirectory()) return;
        open = new RandomAccessFile(new File(d, "open.lock"), "rw"); if (open.getChannel().tryLock(0, 1, true) == null) log.info("update/open.lock is taken");
    }

    /** The first start after an update: tells how it went and puts the new files away (the old ones stay in update/old). */
    static String after() throws IOException {
        File f = Own.file("update/done.txt"); if (!f.isFile()) return null;
        String[] c = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\t"); f.delete();
        Swap.clear(Own.file("update/files")); Own.file("update/swap.jar").delete();
        boolean ok = c[0].equals("ok") && compare(version(), c[1]) >= 0;
        String text = ok ? "v" + version() : "已經換回原來的版本，照樣可以用。之後可以在設定裡再試一次";
        if (ok) try { List<String> n = read(new String(Files.readAllBytes(Own.file("update/info.txt").toPath()), StandardCharsets.UTF_8)).notes(); if (!n.isEmpty()) text = "v" + version() + "<br>・" + esc(n, 4); } catch (Exception e) { }
        log.info("update " + String.join(" ", c));
        if (!noCards && !(ok && News.due())) Toast.show("avatar_neuro_chick", ok ? "更新好了" : "這次沒有更新成功", text, NeuroSettings.ACCENT);
        return last = ok ? "ok" : "failed";
    }
    private static String esc(List<String> n, int most) { StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(most, n.size()); i++) b.append(i == 0 ? "" : "<br>・").append(TalkBox.esc(n.get(i))); return b.toString(); }

    // ------------------------------------------------------------ asking and doing

    private static String size(long bytes) { return String.format(java.util.Locale.ROOT, "%.1f MB", Math.max(0.1, bytes / 1e6)); }

    static void offer(final Info i) {
        SwingUtilities.invokeLater(() -> {
            if (card != null) card.shut();
            if (noCards) return;
            List<String> n = i.notes(); StringBuilder b = new StringBuilder("v" + i.version); for (int k = 0; k < Math.min(3, n.size()); k++) b.append("\n・").append(n.get(k));
            boolean old = tooOld(i);
            card = Toast.card("avatar_neuro_chick", old ? "有新版本，但這一版太舊了，要重新下載整個桌寵" : "有新版本了", b.toString(), old ? null : size(i.bytes) + " · " + Lang.t("更新完會自動重開，設定和記憶都會留著"), NeuroSettings.ACCENT,
                old ? new String[]{"好", "跳過這一版"} : new String[]{"現在更新", "之後再說", "跳過這一版"}, k -> {
                    Toast c = card; card = null; if (c != null) c.shut();
                    if (old) { if (k == 1) NeuroCfg.setAndStore("UpdateSkip", i.version); return; }
                    if (k == 0) install(i, null); else if (k == 2) NeuroCfg.setAndStore("UpdateSkip", i.version);
                });
            card.touch = old ? 0 : 1;                                                                 // only the button itself starts it
        });
    }

    static void cancel() { stop = true; }

    /** Fetches it, checks it, and hands over to Swap. {@code changed}: whenever there is something new to show. */
    static void install(final Info i, final Runnable changed) {
        synchronized (Updater.class) { if (percent >= 0) return; percent = 0; wrong = null; stop = false; }
        final Runnable tell = changed == null ? () -> { } : () -> SwingUtilities.invokeLater(changed);
        if (changed == null && !noCards) Toast.show("avatar_neuro_chick", "正在下載更新", "下載好會自動重開，這段時間照樣可以玩", NeuroSettings.ACCENT);
        Thread t = new Thread(() -> {
            try {
                if (tooOld(i)) throw new IOException("too old for this file");
                File d = Own.file("update"), zip = new File(d, i.name), files = new File(d, "files");
                if (!d.isDirectory() && !d.mkdirs()) throw new IOException("no folder " + d);
                hold();
                if (d.getUsableSpace() < i.bytes * 5 + 50000000L) throw new Said("硬碟空間不夠");
                tell.run();
                final int[] shown = {-1};
                Net.file(i.urls, zip, i.sha, i.bytes + 1000, (n, all) -> { int p = (int) (n * 90 / i.bytes); if (p != shown[0]) { shown[0] = percent = p; tell.run(); } return !stop; });
                Swap.clear(files);
                unzip(zip, files);
                zip.delete();
                Files.write(new File(d, "info.txt").toPath(), i.text.getBytes(StandardCharsets.UTF_8));
                percent = 97; tell.run();
                Files.copy(Own.file(Swap.JAR).toPath(), new File(d, "swap.jar").toPath(), StandardCopyOption.REPLACE_EXISTING);
                List<String> c = new ArrayList<String>(Arrays.asList(System.getProperty("java.home") + "\\bin\\" + "javaw.exe", "-Xmx128m", "-Dfile.encoding=UTF-8", "-cp", "update/swap.jar", Swap.class.getName(), i.version));
                if (!noCards) c.add(Lang.t("正在換成新版本，馬上就好…"));
                new ProcessBuilder(c).directory(Own.file(".")).redirectErrorStream(true).redirectOutput(new File(d, "swap_start.log")).start();
                percent = 100; tell.run();
                if (mockExit != null) mockExit.run(); else Main.getInstance().exit();
            } catch (Throwable e) {
                log.log(Level.WARNING, "update", e);
                percent = -1;
                wrong = e instanceof Net.Stopped ? null : e instanceof Said || e instanceof Net.Broken ? e.getMessage() : "沒有下載成功，等一下再試";
                tell.run();
                if (changed == null && wrong != null && !noCards) Toast.show("avatar_evil_pout", "這次沒有更新成功", wrong, new java.awt.Color(0xE0, 0x5A, 0x6A));
            }
        }, "NeuroUpdateGet");
        t.setDaemon(true); t.start();
    }
    private static final class Said extends IOException { Said(String s) { super(s); } }

    /** In the settings: looks now, and updates. */
    static final class Row extends javax.swing.JPanel {
        private final javax.swing.JButton b = NeuroSettings.flatButton("檢查更新", true);
        private final javax.swing.JLabel says = new javax.swing.JLabel(" ");
        private String told = null;
        Row() {
            super(new java.awt.BorderLayout(0, 4)); setOpaque(false);
            says.setFont(NeuroSettings.ui(java.awt.Font.PLAIN, 12)); says.setForeground(NeuroSettings.MUTED); says.setHorizontalAlignment(javax.swing.JLabel.RIGHT);
            javax.swing.JPanel r = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 0)); r.setOpaque(false); r.add(b);
            add(r, java.awt.BorderLayout.NORTH); add(says, java.awt.BorderLayout.CENTER);
            b.addActionListener(e -> press()); look();
            setPreferredSize(new java.awt.Dimension(230, 58));
        }
        private void press() {
            if (percent >= 0) { cancel(); return; }
            final Info i = found;
            if (i != null && !tooOld(i)) { install(i, this::look); look(); return; }
            told = "正在看有沒有新版本…"; b.setEnabled(false); look();
            Thread t = new Thread(() -> {
                String r;
                try { found = ask(); r = found == null ? "已經是最新的了" : null; } catch (Throwable e) { log.info("no answer about a new version: " + e); r = "連不上，等一下再試"; }
                final String s = r; SwingUtilities.invokeLater(() -> { told = s; b.setEnabled(true); look(); });
            }, "NeuroUpdateAsk");
            t.setDaemon(true); t.start();
        }
        private void look() {
            Info i = found; int p = percent;
            b.setText(Lang.t(p >= 0 ? "取消" : i != null && !tooOld(i) ? "現在更新" : "檢查更新"));
            String s = p >= 97 ? "馬上重開…" : p >= 0 ? p + "%" : wrong != null ? wrong : told != null ? told : i == null ? " " : tooOld(i) ? "這一版太舊，要重新下載整個桌寵" : "";
            says.setText(s.isEmpty() ? "v" + i.version + " · " + Updater.size(i.bytes) : Lang.t(s));
            if (i != null && p < 0) { List<String> n = i.notes(); StringBuilder h = new StringBuilder("<html>v" + i.version); for (String x : n) h.append("<br>・").append(TalkBox.esc(x)); says.setToolTipText(h.toString()); }
        }
    }

    /** What belongs to the user, and what is running while the files are changed: never touched, whatever is in the file. */
    private static final List<String> NEVER = Arrays.asList("conf/settings.properties", "conf/reminders.tsv", "conf/memory.txt", "conf/api_key", "conf/songlists.tsv", "conf/songcounts.tsv", "conf/diary.tsv", "conf/cookies.tsv", "photos/", "jre/", "update/", "ai/", "voice_engine/", "ear/");
    static void unzip(File zip, File to) throws IOException {
        int n = 0;
        try (ZipInputStream in = new ZipInputStream(new java.io.BufferedInputStream(Files.newInputStream(zip.toPath()), 1 << 18))) {
            byte[] b = new byte[1 << 16];
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                String name = e.getName().replace('\\', '/');
                if (e.isDirectory() || !name.startsWith("NeuroPet/")) continue;                      // (outside of it is only the text for doing it by hand)
                name = name.substring(9); String low = name.toLowerCase(java.util.Locale.ROOT);
                if (name.isEmpty() || name.contains("..") || name.contains(":") || name.startsWith("/")) throw new IOException("not a file of the pet: " + name);
                for (String p : NEVER) if (low.startsWith(p)) throw new IOException("not to be changed: " + name);
                File f = new File(to, name);
                if (!f.toPath().normalize().startsWith(to.toPath().normalize())) throw new IOException("not a file of the pet: " + name);
                if (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs()) throw new IOException("no folder " + f.getParentFile());
                try (OutputStream o = Files.newOutputStream(f.toPath())) { for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k); }
                n++;
            }
        }
        if (n == 0) throw new IOException("nothing in it");
    }
}
