package com.group_finity.mascot.neuro;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Pre-rendered voice clips: voice/manifest.tsv (Chinese) and voice/en/manifest.tsv (English) map "set<TAB>text<TAB>relative file". */
public final class VoiceClips {
    private static final Logger log = Logger.getLogger(VoiceClips.class.getName());
    public static final String DIR = "./voice";
    private static Map<String, String> map = new HashMap<String, String>();

    private VoiceClips() {}

    static String norm(String text) { return text == null ? "" : text.trim(); }

    public static synchronized void load() {
        Map<String, String> m = new HashMap<String, String>();
        read("", m);
        read("en/", m);
        read("tr/", m);
        map = m;
    }

    /** The folder of the recordings of these words: English and Turkish ones are kept apart. */
    static String folder(String words) { return "tr".equals(Lang.voice()) ? "tr/" : Lang.written(words, "en") ? "en/" : ""; }

    private static void read(String folder, Map<String, String> m) {
        File f = new File(DIR, folder + "manifest.tsv");
        if (f.exists()) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.startsWith("\uFEFF")) line = line.substring(1);
                    String[] p = line.split("\t");
                    if (p.length >= 3) m.put(p[0].trim() + "\t" + norm(p[1]), folder + p[2].trim());
                }
            } catch (Throwable t) { log.log(Level.WARNING, "voice manifest", t); }
        }
    }

    /** Clip file for this set + the words that are spoken, or null. Weuron uses Neuron's voice. */
    public static synchronized File find(String set, String text) {
        if ("Weuron".equals(set)) set = "Neuron";
        String rel = map.get(set + "\t" + norm(text));
        if (rel == null) return null;
        File f = new File(DIR, rel);
        if (f.exists()) return f;
        if (rel.endsWith(".wav")) { f = new File(DIR, rel.substring(0, rel.length() - 4) + ".m4a"); if (f.exists()) return f; }      // the package has them small; what is recorded here is wav
        return null;
    }

    public static synchronized int count() { return map.size(); }

    /** How many there are in this language ("en", or Chinese). */
    static synchronized int count(String lang) { int n = 0; for (String f : map.values()) if (f.startsWith("en/") == lang.equals("en")) n++; return n; }

    /** A new recording for the library. */
    static synchronized void add(String set, String text, byte[] wav) {
        try {
            String folder = folder(text), rel = set + "/" + ClipTool.fileName(set, norm(text)) + ".wav";
            File f = new File(DIR, folder + rel);
            f.getParentFile().mkdirs();
            java.nio.file.Files.write(f.toPath(), wav);
            if (!(folder + rel).equals(map.get(set + "\t" + norm(text)))) java.nio.file.Files.write(new File(DIR, folder + "manifest.tsv").toPath(), (set + "\t" + norm(text) + "\t" + rel + "\n").getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
            map.put(set + "\t" + norm(text), folder + rel);
            log.info("recorded a new line for " + set);
        } catch (Throwable t) { log.log(Level.WARNING, "new recording", t); }
    }
}
