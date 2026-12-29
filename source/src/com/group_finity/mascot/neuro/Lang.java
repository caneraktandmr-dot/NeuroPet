package com.group_finity.mascot.neuro;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Languages. Inside the program a line is always what stands in conf/neuro_lines.txt (Chinese as written in Taiwan) or what the small model made up. Only here it becomes
 * what is shown above the head (setting Language), the small translation under it (Subtitle, or "off") and what the voice says (VoiceLanguage: en or zh).
 * The words of the menus are Chinese in the program as well; see {@link #t}.
 */
public final class Lang {
    private static final Logger log = Logger.getLogger(Lang.class.getName());
    static final String[] ALL = {"en", "zh-TW", "zh-CN", "ja", "ko", "tr"};
    static final String[] NAMES = {"English", "繁體中文", "简体中文", "日本語", "한국어", "Türkçe"};
    /** Columns of conf/neuro_translations.tsv and ui.tsv after the Taiwan one. */
    private static final List<String> COLUMN = Arrays.asList("en", "ja", "ko", "zh-CN", "tr");

    private Lang() {}

    // ------------------------------------------------------------ what the user chose

    static boolean known(String l) { return Arrays.asList(ALL).contains(l); }
    static String text() { String v = NeuroCfg.get("Language"); return known(v) ? v : "en"; }
    static String voice() { String v = NeuroCfg.get("VoiceLanguage"); return v.startsWith("zh") ? "zh-TW" : v.equals("tr") ? "tr" : "en"; }
    /** The language of the small line, or null. */
    static String small() { String v = NeuroCfg.get("Subtitle"); return known(v) && !v.equals(text()) ? v : null; }
    /** The language of menus and settings; "auto" is the one of Windows. */
    static String menu() { String v = NeuroCfg.get("MenuLanguage"); return known(v) ? v : system(); }
    /** The language of Windows, or English when it is none of the five. */
    static String system() {
        Locale l = Locale.getDefault();
        String s = l.getLanguage(), c = l.getCountry() + " " + l.getScript();
        return s.equals("zh") ? c.contains("TW") || c.contains("HK") || c.contains("MO") || c.contains("Hant") ? "zh-TW" : "zh-CN" : known(s) ? s : "en";
    }

    static String name(String l) { int i = Arrays.asList(ALL).indexOf(l); return i < 0 ? l : NAMES[i]; }

    /** What the small model makes up can be shown in every language that is wanted. (Its Japanese and Korean are poor: there they only say what was translated by hand.) */
    static boolean free() { return Online.on() || easy(text()) && easy(voice()) && (small() == null || easy(small())); }
    private static boolean easy(String l) { return l.equals("en") || l.equals("tr") || l.startsWith("zh"); }

    // ------------------------------------------------------------ the lines

    private static volatile Map<String, String[]> lines = new HashMap<String, String[]>();       // "set TAB Chinese" and "TAB Chinese" -> {en, ja, ko, zh-CN}
    private static volatile List<String[]> pairs = new ArrayList<String[]>();                     // {set, Chinese, en, ja, ko, zh-CN}
    /** Translations of lines that were made up just now, or have the name of a window in them: "set TAB line" -> language -> text. */
    private static final Map<String, Map<String, String>> fresh = new LinkedHashMap<String, Map<String, String>>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Map<String, String>> e) { return size() > 200; }
    };

    /** The copy in the jar first, then the file of the user: what he changed there counts, and what is new in the jar is not missing. */
    public static synchronized void load() {
        Map<String, String[]> m = new HashMap<String, String[]>();
        List<String[]> l = new ArrayList<String[]>();
        try { read(Lang.class.getResourceAsStream("/neuro_translations.tsv"), m, l); } catch (Throwable t) { log.log(Level.WARNING, "translations", t); }
        try { read(Lang.class.getResourceAsStream("/neuro_more.tsv"), m, l); } catch (Throwable t) { log.log(Level.WARNING, "translations", t); }
        File f = new File("./conf/neuro_translations.tsv");
        if (f.isFile()) try { read(new FileInputStream(f), m, l); } catch (Throwable t) { log.log(Level.WARNING, "translations", t); }
        lines = m; pairs = l;
    }

    private static void read(InputStream in, Map<String, String[]> m, List<String[]> all) throws Exception {
        if (in == null) return;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String s;
            while ((s = r.readLine()) != null) {
                if (s.startsWith("\uFEFF")) s = s.substring(1);
                String[] p = s.split("\t", -1);
                if (s.startsWith("#") || p.length < 3) continue;
                String key = p[0].trim() + "\t" + p[1].trim();
                String[] v = m.get(key);
                if (v == null) {
                    m.put(key, v = new String[COLUMN.size()]);
                    if (!m.containsKey("\t" + p[1].trim())) m.put("\t" + p[1].trim(), v);
                    all.add(new String[]{p[0].trim(), p[1].trim(), null, null, null, null, null});
                }
                for (int i = 0; i < v.length && i + 2 < p.length; i++) if (!p[i + 2].trim().isEmpty()) v[i] = p[i + 2].trim();
            }
        }
        for (String[] a : all) { String[] v = m.get(a[0] + "\t" + a[1]); if (v != null) System.arraycopy(v, 0, a, 2, v.length); }
    }

    static int count() { return pairs.size(); }

    /** This line in that language; null when nobody has translated it. */
    static String in(String set, String line, String lang) {
        if (line == null) return null;
        if (lang.equals("zh")) lang = "zh-TW";
        line = line.trim();
        set = Brain.base(set);
        synchronized (fresh) {
            Map<String, String> f = fresh.get(set + "\t" + line);
            if (f != null && f.containsKey(lang)) return f.get(lang);
        }
        String[] v = lines.get(set + "\t" + line);
        if (v == null) v = lines.get("\t" + line);
        if (v != null) { String s = lang.equals("zh-TW") ? line : v[COLUMN.indexOf(lang)]; if (s != null) return s; }
        if (written(line, lang)) return line;
        if (!lang.equals("zh-CN")) return null;
        String tw = v != null ? line : in(set, line, "zh-TW");
        return tw == null ? null : T2S.convert(tw);
    }

    /** Remembers a translation of a line that is not in the table. */
    static void learn(String set, String line, String lang, String text) {
        if (line == null || text == null) return;
        if (lang.equals("zh")) lang = "zh-TW";
        String k = Brain.base(set) + "\t" + line.trim();
        synchronized (fresh) {
            Map<String, String> f = fresh.get(k);
            if (f == null) fresh.put(k, f = new HashMap<String, String>());
            f.put(lang, text);
        }
    }

    /** The big words above the head. */
    static String shown(String set, String line) { String s = in(set, line, text()); return Address.in(s != null ? s : line, s != null ? text() : written(line, "en") ? "en" : "zh-TW"); }
    /** The small ones under them, or null. */
    static String under(String set, String line) {
        String l = small(), s = l == null ? null : in(set, line, l);
        s = Address.in(s, l);
        return s == null || s.equals(shown(set, line)) ? null : s;
    }
    /** What the voice says. */
    static String spoken(String set, String line) {
        if (Lonely.VEDAL.equals(line)) { String e = in(set, line, "en"); if (e != null) return e; }               // everybody knows it in English
        String s = in(set, line, voice());
        return !Address.speakable(voice()) ? s != null ? s : line : Address.in(s != null ? s : line, s != null ? voice() : written(line, "en") ? "en" : "zh-TW");
    }

    /** 「你在用「{w}」對吧？」 with the name of the window, in every language. */
    static String fill(String set, String line, String w) {
        String done = line.replace("{w}", w);
        if (!done.equals(line)) for (String l : ALL) { String s = in(set, line, l); if (s != null) learn(set, done, l, s.replace("{w}", w)); }
        return done;
    }
    /** Several gaps ({x}, {t}), each with its own words in every language: gap("t", "en") is "at 3:30 PM". */
    static String fill(String set, String line, java.util.function.BiFunction<String, String, String> gap) {
        String done = gaps(line, "zh-TW", gap);
        if (!done.equals(line)) for (String l : ALL) { String s = in(set, line, l); if (s != null) learn(set, done, l, gaps(s, l, gap)); }
        return done;
    }
    private static String gaps(String s, String lang, java.util.function.BiFunction<String, String, String> gap) {
        Matcher m = Pattern.compile("\\{([a-z])\\}").matcher(s);
        StringBuilder b = new StringBuilder();
        int at = 0;
        boolean zh = lang.startsWith("zh");                            // 「晚上 9:00 我會叫你」: a space between Chinese and anything else
        while (m.find()) {
            String w = gap.apply(m.group(1), lang);
            b.append(s, at, m.start());
            if (zh && !w.isEmpty() && b.length() > 0 && HAN.matcher(b.substring(b.length() - 1)).matches() && w.substring(0, 1).matches("[A-Za-z0-9]")) b.append(' ');
            if ((lang.equals("en") || lang.equals("tr")) && !w.isEmpty() && b.toString().matches("(?s)(?:|.*[.!?]\\s+)\"?")) w = w.substring(0, 1).toUpperCase(lang.equals("tr") ? new Locale("tr", "TR") : Locale.ROOT) + w.substring(1);
            b.append(w);
            at = m.end();
            if (zh && !w.isEmpty() && at < s.length() && HAN.matcher(s.substring(at, at + 1)).matches() && w.substring(w.length() - 1).matches("[A-Za-z0-9]")) b.append(' ');
        }
        return b.append(s.substring(at)).toString();
    }
    /** The same with "this": what was recorded for it. */
    static String recorded(String set, String line) {
        String done = LineLibrary.recorded(line), s = done.equals(line) ? null : in(set, line, "en");
        if (s != null) learn(set, done, "en", recordedEnglish(s));
        return done;
    }
    static String recordedEnglish(String s) { return s.replaceAll("(^|[.!?] )\"?\\{w\\}\"?", "$1This").replaceAll("\"?\\{w\\}\"?", "this"); }

    // ------------------------------------------------------------ which language is that?

    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fff]"), KANA = Pattern.compile("[\\u3041-\\u30ff]"), HANGUL = Pattern.compile("[\\uac00-\\ud7a3\\u3131-\\u318e]"), LATIN = Pattern.compile("[A-Za-zçÇğĞıİöÖşŞüÜ]"), TR_CHAR = Pattern.compile("[çÇğĞıİöÖşŞüÜ]");
    static int count(Pattern p, String s) { int n = 0; Matcher m = p.matcher(s); while (m.find()) n++; return n; }
    static int han(String s) { return count(HAN, s); }

    /** The language somebody types in: zh, ja, ko or en. */
    static String typed(String s) { return KANA.matcher(s).find() ? "ja" : HANGUL.matcher(s).find() ? "ko" : HAN.matcher(s).find() ? "zh" : LATIN.matcher(s).find() ? "en" : "zh"; }

    /** Is this line already in that language? (「……」 is in every one.) */
    static boolean written(String s, String lang) {
        boolean han = HAN.matcher(s).find(), kana = KANA.matcher(s).find(), hangul = HANGUL.matcher(s).find();
        if (!han && !kana && !hangul) return lang.equals("en") ? !TR_CHAR.matcher(s).find() : lang.equals("tr") ? true : !LATIN.matcher(s).find();
        return lang.equals("ja") ? kana : lang.equals("ko") ? hangul && !kana : lang.equals("zh-TW") && han && !kana && !hangul;
    }

    /** How long a line is to read, in Chinese characters. */
    static int weight(String s) {
        if (s == null) return 0;
        double n = 0;
        for (char c : s.toCharArray()) n += c < 0x2E80 ? 0.4 : c >= 0x3041 && c <= 0x30ff ? 0.7 : c >= 0xac00 && c <= 0xd7a3 ? 0.8 : 1;
        return (int) Math.ceil(n);
    }
    /** What is shown of this line, big and small together. */
    static int weight(String set, String line) { return Math.max(weight(shown(set, line)), weight(under(set, line))); }

    // ------------------------------------------------------------ examples for the small model

    /** The k lines most like this one with their translation, the best one last: the small model translates like its examples. */
    static List<String[]> like(String set, String text, String from, String to, int k) {
        final int a = from.equals("zh-TW") ? 1 : COLUMN.indexOf(from) + 2, b = to.equals("zh-TW") ? 1 : COLUMN.indexOf(to) + 2;
        boolean latin = from.equals("en") || from.equals("tr");
        set = Brain.base(set);
        Set<String> q = grams(text, latin);
        List<Object[]> found = new ArrayList<Object[]>();
        for (String[] p : pairs) {
            if (p[a] == null || p[b] == null || p[0].equals("Tuteling") || p[1].contains("{") || p[1].length() < 5) continue;
            Set<String> g = grams(p[a], latin);
            if (g.isEmpty()) continue;
            int same = 0;
            for (String x : g) if (q.contains(x)) same++;
            found.add(new Object[]{same / Math.sqrt(q.size() + g.size() + 1) * (p[0].equals(set) ? 1.15 : 1), p[a], p[b]});
        }
        Collections.sort(found, (x, y) -> Double.compare((Double) y[0], (Double) x[0]));
        List<String[]> out = new ArrayList<String[]>();
        Set<String> seen = new HashSet<String>();
        for (Object[] f : found) if (out.size() < k && seen.add((String) f[1])) out.add(new String[]{(String) f[1], (String) f[2]});
        Collections.reverse(out);
        return out;
    }

    private static final Set<String> SMALL = new HashSet<String>(Arrays.asList("the a an is are it to of and in you i my your me that this on so".split(" ")));
    private static Set<String> grams(String s, boolean latin) {
        Set<String> r = new HashSet<String>();
        if (latin) { for (String w : s.toLowerCase(Locale.ROOT).split("[^a-zçğıöşü']+")) if (!w.isEmpty() && !SMALL.contains(w)) r.add(w); return r; }
        s = s.replaceAll("[^\\u3041-\\u30ff\\u4e00-\\u9fff\\uac00-\\ud7a3A-Za-z]", "");
        for (int i = 0; i + 1 < s.length(); i++) r.add(s.substring(i, i + 2));
        return r;
    }

    // ------------------------------------------------------------ menus and settings

    private static volatile Map<String, String[]> words = null;
    private static final List<Object[]> patterns = new ArrayList<Object[]>();                    // {Pattern, translations}: 「剩 {0} MB」

    private static Map<String, String[]> words() {
        if (words != null) return words;
        synchronized (patterns) {
            if (words != null) return words;
            Map<String, String[]> m = new HashMap<String, String[]>();
            List<String[]> all = new ArrayList<String[]>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(Lang.class.getResourceAsStream("/neuro_ui.tsv"), StandardCharsets.UTF_8))) {
                String s;
                while ((s = r.readLine()) != null) {
                    String[] p = s.split("\t", -1);
                    if (s.startsWith("#") || p.length < COLUMN.size() + 1) continue;
                    m.put(p[0], Arrays.copyOfRange(p, 1, 1 + COLUMN.size()));
                    if (p[0].contains("{0}")) all.add(p);
                }
            } catch (Throwable t) { log.log(Level.WARNING, "words of the menus", t); }
            Collections.sort(all, (a, b) -> b[0].replaceAll("\\{\\d\\}", "").length() - a[0].replaceAll("\\{\\d\\}", "").length());      // the most exact one first
            patterns.clear();
            for (String[] p : all) {
                StringBuilder re = new StringBuilder();
                Matcher k = Pattern.compile("\\{\\d\\}").matcher(p[0]);
                int at = 0;
                while (k.find()) { re.append(Pattern.quote(p[0].substring(at, k.start()))).append("(.*?)"); at = k.end(); }
                patterns.add(new Object[]{Pattern.compile(re.append(Pattern.quote(p[0].substring(at))).toString(), Pattern.DOTALL), Arrays.copyOfRange(p, 1, 1 + COLUMN.size())});
            }
            return words = m;
        }
    }

    /** Words of the menus and settings in the language of the user. What was put together («剩 300 MB») is found by its pattern, and its parts are translated too. Unknown words stay as they are. */
    public static String t(String s) { return t(s, menu()); }

    static String t(String s, String lang) {
        if (s == null || s.isEmpty() || lang.equals("zh-TW") || s.matches("(?s)[A-Za-z]:\\\\.*")) return s;      // where a file is stays as it is
        int c = COLUMN.indexOf(lang);
        if (c < 0) return s;
        String[] v = words().get(s);
        if (v != null && c < v.length && v[c] != null && !v[c].isEmpty()) return v[c];
        if (han(s) == 0) return s;
        for (Object[] p : patterns) {
            Matcher m = ((Pattern) p[0]).matcher(s);
            if (!m.matches()) continue;
            String[] pv = (String[]) p[1];
            String r = c < pv.length && pv[c] != null && !pv[c].isEmpty() ? pv[c] : pv[0];
            for (int i = m.groupCount(); i > 0; i--) r = r.replace("{" + (i - 1) + "}", t(m.group(i), lang));
            return r;
        }
        return lang.equals("zh-CN") ? T2S.convert(s) : s;
    }

    /** For the program this pet is based on: its own menus have files conf/language_*.properties. */
    public static String engine() { String m = menu(); return m.equals("en") ? "en-GB" : m.equals("ja") ? "ja-JP" : m.equals("ko") ? "ko-KR" : m; }

    /** After the choice was changed: menus follow, and an open talk box is made again. */
    static void changed() {
        try { com.group_finity.mascot.Main.getInstance().neuroLanguage(engine()); } catch (Throwable t) { log.log(Level.WARNING, "language", t); }
        javax.swing.SwingUtilities.invokeLater(() -> { try { TalkBox.renew(); } catch (Throwable t) { } });
    }
}
