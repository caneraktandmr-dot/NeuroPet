package com.group_finity.mascot.neuro;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The voice for lines that were never recorded: what the small model makes up, or a line with the name of a window in it. Setting "VoiceBackend":
 *   cpu     tts/server.py of this pet: the two voices of the installed NeoTTS on the processor (about 1.4 GB of memory while it runs).
 *           It is started when it is needed and ends when nobody needed it for a while, when the PC gets busy or short of memory, and together with the pet.
 *   neotts  the NeoTTS program itself, as long as it is open (graphics card)
 *   off     such lines are only shown
 * A line gets its voice first and is shown then, so that both start together.
 */
public final class LiveVoice {
    private static final Logger log = Logger.getLogger(LiveVoice.class.getName());
    static final int PORT = Integer.getInteger("neuro.voicePort", 18601);     // (tests use another one)
    static final long NEED_MB = 2300, LOW_MB = 700;                     // free memory to start with; below the second it gives its own back
    static final long RETRY_MS = 5 * 60000L;
    private static volatile Process server = null;
    private static volatile boolean up = false, starting = false;
    private static volatile long failedAt = 0, busySince = 0, lowSince = 0;
    private static volatile String trouble = "";
    private static final AtomicInteger waiting = new AtomicInteger();   // lines the user is waiting for
    private static final ExecutorService maker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "NeuroVoice"); t.setDaemon(true); return t; });
    private static final Map<String, byte[]> made = new LinkedHashMap<String, byte[]>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 12; }
    };
    /** Test hook: makes the voices instead of a server ("set<TAB>text" -> wav, or null when it fails); mockUp = whether that one is ready. */
    public static volatile java.util.function.Function<String, byte[]> mock = null;
    public static volatile boolean mockUp = true;
    /** Test hook: free memory in MB. */
    public static volatile long mockFree = -1;

    private LiveVoice() {}

    static boolean cpu() { return "cpu".equalsIgnoreCase(NeuroCfg.get("VoiceBackend")); }

    /** Lines without a recording are meant to have a voice too. (If not, they are just shown: the user chose that.) */
    static boolean wanted() { return NeuroCfg.on("Voice") && !"off".equalsIgnoreCase(NeuroCfg.get("VoiceBackend")) && !missing(); }

    private static volatile long lookedAt = 0;
    private static volatile boolean gone = false;

    /** The light package without the voice: new lines are text only, and nobody waits for it. */
    static boolean missing() {
        if (mock != null || !cpu()) return false;
        long now = System.currentTimeMillis();
        if (lookedAt == 0 || now - lookedAt > 10000) { gone = !installed(); lookedAt = now; }
        return gone;
    }

    /** Would a new line get its voice within a few seconds? If not, the server is started, and until it is there they say recorded lines. */
    static boolean can(String set) {
        if (!wanted() || "Tuteling".equals(set)) return true;
        if (ready()) return true;
        warmUp();
        return false;
    }

    static boolean ready() {
        if (mock != null) return mockUp;
        if (!cpu()) return NeoTts.healthy();
        Process p = server;
        return up && p != null && p.isAlive();
    }

    // ------------------------------------------------------------ one line

    private static String key(String set, String text) { return Brain.base(set) + "\t" + text.trim(); }

    /** The voice that was made for exactly this line, or null. */
    static byte[] of(String set, String text) { return ofWords(set, Lang.spoken(set, text)); }
    private static byte[] ofWords(String set, String words) { synchronized (made) { return made.get(key(set, words)); } }

    /**
     * Makes the voice for a line and waits for it (never on the event thread or the timer).
     * True when it can be said now: it has a voice, or is not meant to have one. {@code wait}: how long the server may take to get ready first.
     * {@code asked}: the user waits for exactly this line, so it is made even when the PC has just become busy.
     * {@code still}: asked while the server gets ready; false when there is no point in waiting any longer.
     */
    static boolean prepare(final String set, final String line, final boolean asked, long wait, long limit, java.util.function.BooleanSupplier still) {
        if (!wanted() || "Tuteling".equals(set) || line == null || line.trim().isEmpty()) return true;
        String text = Lang.spoken(set, line);                          // from here on: the words that are spoken
        if (NeuroCfg.on("ClipVoice") && VoiceClips.find(set, text) != null || ofWords(set, text) != null) return true;
        if (text.matches("(?s).*[\\u3041-\\u30ff\\uac00-\\ud7a3].*")) return false;       // the voices know English and Chinese only
        if (asked) waiting.incrementAndGet();
        try { return make(set, text, asked, wait, limit, still); } finally { if (asked) waiting.decrementAndGet(); }
    }

    static boolean prepare(String set, String text, boolean asked, long wait, long limit) { return prepare(set, text, asked, wait, limit, () -> true); }

    /** A voice that was made earlier and is needed now (see Reminders). */
    static void keep(String set, String words, byte[] wav) { synchronized (made) { made.put(key(set, words), wav); } }

    /** The recording of these very words (Chinese or English), for ClipTool. */
    static byte[] render(String set, String words) { return ofWords(set, words) != null || make(set, words, true, 90000, 60000, () -> true) ? ofWords(set, words) : null; }

    /** For the talk box, after an answer without a voice: why it cannot be heard, or null when it was not meant to be. */
    static String silentBecause() {
        if (!wanted()) return null;
        return Brain.gameMode() ? "遊戲模式開著，這句只有文字" : !trouble.isEmpty() ? "這句沒有聲音：" + trouble : "這句的聲音沒做好，先只有文字";
    }

    private static boolean tooBusy(boolean asked) { return asked ? Brain.gameMode() : Brain.busy(); }

    private static boolean make(final String set, final String text, final boolean asked, long wait, long limit, java.util.function.BooleanSupplier still) {
        if (tooBusy(asked)) return false;
        if (!ready()) {
            warmUp(asked && wait > 0);
            long end = System.currentTimeMillis() + wait;
            while (!ready()) {
                if (System.currentTimeMillis() >= end || !still.getAsBoolean() || tooBusy(asked) || failedAt != 0 && mock == null && cpu()) return false;
                try { Thread.sleep(100); } catch (InterruptedException e) { return false; }
            }
        }
        final long began = System.currentTimeMillis();
        Future<byte[]> f = maker.submit(() -> {
            if (!asked && System.currentTimeMillis() - began > 5000) return null;        // the ones before took too long, the moment is over
            byte[] wav = voice(set, text);
            if (wav != null) synchronized (made) { made.put(key(set, text), wav); }
            return wav;
        });
        try {
            while (!f.isDone() && System.currentTimeMillis() - began < limit) {
                if (!asked && Brain.answering()) return false;         // the user has just typed something: that goes first
                try { f.get(100, TimeUnit.MILLISECONDS); } catch (java.util.concurrent.TimeoutException e) { }
            }
            return f.isDone() && f.get() != null;
        } catch (Exception e) { return false; }
    }

    /** A library line that was never recorded (added by the user): records it for the next time, when the voice is there anyway. */
    static void record(final String set, String line) {
        final String text = Lang.spoken(set, line);
        if (!wanted() || !cpu() || !ready() || !NeuroCfg.on("ClipVoice") || "Tuteling".equals(set) || Brain.busy() || VoiceClips.find(set, text) != null) return;
        maker.submit(() -> {
            if (VoiceClips.find(set, text) != null) return;
            byte[] wav = voice(set, text);
            if (wav != null) VoiceClips.add(Brain.base(set), text, wav);
        });
    }

    private static byte[] voice(String set, String text) {
        Perf.own(true);
        try { return mock != null ? mock.apply(key(set, text)) : cpu() ? ask(set, text) : NeoTts.synth(set, text); } finally { Perf.own(false); }
    }

    private static byte[] ask(String set, String text) {
        String voice = "Eviling".equals(Brain.base(set)) ? "evil" : "neuro";
        String lang = Lang.voice();
        String spoken = "tr".equals(lang) ? text : Aloud.words(text);
        try {
            Http.Resp r = Http.request("POST", url("/v1/audio/speech"), "{\"input\":" + Http.q(spoken) + ",\"voice\":" + Http.q(voice) + ",\"lang\":" + Http.q(lang) + "}", 1000, 30000);
            if (r.code == 200 && r.body.length > 100) return r.body;
            log.warning("voice: " + r.code + " " + r.text());
        } catch (Throwable t) { log.log(Level.WARNING, "voice", t); }
        return null;
    }

    static long millis(byte[] wav) {
        try {
            javax.sound.sampled.AudioFileFormat f = javax.sound.sampled.AudioSystem.getAudioFileFormat(new ByteArrayInputStream(wav));
            return f.getFrameLength() > 0 ? (long) (f.getFrameLength() * 1000.0 / f.getFormat().getFrameRate()) : 0;
        } catch (Throwable t) { return 0; }
    }

    // ------------------------------------------------------------ the server

    static String url(String path) { return "http://127.0.0.1:" + PORT + path; }
    /** ./voice_engine came with the pet; otherwise the folder of the NeoTTS that is installed. */
    private static String root() {
        String r = (bundled() ? Own.file("voice_engine").getPath() : NeuroCfg.get("NeoTtsFolder")).replace('\\', '/');
        return r.endsWith("/") ? r.substring(0, r.length() - 1) : r;
    }
    static boolean bundled() { return Own.file("voice_engine/cpu_voice/bert.onnx").isFile(); }
    private static File python() { return new File(root() + (bundled() ? "/python/python.exe" : "/neo-tts/.venv/Scripts/python.exe")); }
    private static File script() { return new File("./tts/server.py"); }

    /** Everything it needs is there. */
    static boolean installed() { return python().isFile() && script().isFile() && new File(root() + "/cpu_voice/bert.onnx").isFile(); }

    static long freeMB() {
        if (mockFree >= 0) return mockFree;
        try { return ((com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean()).getFreePhysicalMemorySize() >> 20; } catch (Throwable t) { return Long.MAX_VALUE; }
    }

    /** Starts the server if it is wanted, possible and not running yet. Returns at once (the disk may be asleep). */
    static void warmUp() { warmUp(false); }

    static void warmUp(boolean asked) {
        if (mock != null || starting || !cpu() || !wanted() || tooBusy(asked)) return;
        Process p = server;
        if (p != null && p.isAlive() || failedAt != 0 && System.currentTimeMillis() - failedAt < RETRY_MS) return;
        synchronized (LiveVoice.class) {
            if (starting) return;
            starting = true;
            failedAt = 0;
        }
        Thread t = new Thread(() -> { Perf.own(true); try { start(); } finally { Perf.own(false); starting = false; } }, "NeuroVoiceStart");
        t.setDaemon(true);
        t.start();
    }

    private static void start() {
        up = false;
        if (!installed()) { fail("還沒裝即時語音"); return; }
        if (freeMB() < NEED_MB) { fail("記憶體不夠（剩 " + freeMB() + " MB）"); return; }
        Process p;
        try {                                                          // -I: whatever else is set up for Python on this PC does not matter; pycache_prefix: nothing is written into the folder of NeoTTS (the voice that comes with the pet has its files ready: -B, write none)
            String pid = ManagementFactory.getRuntimeMXBean().getName().split("@")[0];
            ProcessBuilder b = new ProcessBuilder(python().getPath(), "-I", "-u", bundled() ? "-B" : "-Xpycache_prefix=" + root() + "/cpu_voice/pycache", script().getPath(), "--port", "" + PORT, "--parent", pid, "--idle", NeuroCfg.get("NeoTtsIdleMinutes"));
            b.environment().put("NEOTTS_ROOT", root() + "/neo-tts");
            b.environment().put("CPU_VOICE_DATA", root() + "/cpu_voice");
            b.redirectErrorStream(true).redirectOutput(new File("./tts/server.log"));
            p = server = b.start();
            trouble = "";
            log.info("voice server started");
        } catch (Throwable t) { log.log(Level.WARNING, "voice server", t); fail("沒辦法啟動：" + t.getMessage()); return; }
        long began = System.currentTimeMillis();
        while (p.isAlive() && System.currentTimeMillis() - began < 180000) {
            try {
                Http.Resp r = Http.request("GET", url("/health"), null, 300, 1000);
                if (r.code == 200 && p == server && p.isAlive()) { up = true; log.info("voice server ready after " + (System.currentTimeMillis() - began) / 1000 + " s"); return; }
            } catch (Throwable t) { }
            try { Thread.sleep(300); } catch (InterruptedException e) { return; }
        }
        if (p == server) { stop(); fail("沒有準備好，原因在 tts/server.log"); }
    }

    /** Its files have just been put there, or taken away. */
    static void again() { failedAt = 0; trouble = ""; lookedAt = 0; }

    private static void fail(String why) {
        failedAt = System.currentTimeMillis();
        if (!why.equals(trouble)) log.warning("voice server: " + why);
        trouble = why;
    }

    /** Called every second. It ends by itself when it was not needed for a while; here only what is about the rest of the PC. */
    static void check(boolean busy) {
        Process p = server;
        if (p == null) return;
        if (!p.isAlive()) { up = false; server = null; return; }
        long now = System.currentTimeMillis();
        busySince = !busy ? 0 : busySince == 0 ? now : busySince;
        lowSince = freeMB() >= LOW_MB ? 0 : lowSince == 0 ? now : lowSince;
        if (!cpu() || !wanted() || Brain.gameMode() || waiting.get() == 0 && busySince != 0 && now - busySince > 20000 || lowSince != 0 && now - lowSince > 10000) {
            boolean low = lowSince != 0;
            stop();
            if (low) fail("記憶體不夠，先關掉了");
        }
    }

    static synchronized void stop() {
        final Process p = server;
        server = null;
        up = false;
        busySince = lowSince = 0;
        if (p == null || !p.isAlive()) return;
        Thread t = new Thread(() -> {
            try { Http.request("POST", url("/v1/system/prepare-exit"), "{}", 300, 1500); } catch (Throwable e) { }
            try { if (!p.waitFor(3, TimeUnit.SECONDS)) p.destroy(); } catch (Throwable e) { p.destroy(); }
        }, "NeuroVoiceStop");
        t.setDaemon(true);
        t.start();
        log.info("voice server stopped");
    }

    /** For the settings page. */
    static String status() {
        if (!NeuroCfg.on("Voice")) return "語音關著";
        if (missing()) return "還沒裝即時語音";
        if (!wanted()) return "臨時想的話只顯示文字";
        if (!cpu()) return NeoTts.healthy() ? "NeoTTS 開著，可以用" : "NeoTTS 沒開，所以牠們只說錄好的台詞";
        if (ready()) return "準備好了";
        if (starting) return "正在準備（十幾秒，剛打開時半分鐘左右）";
        return trouble.isEmpty() ? "還沒開，牠們要用時會自己開" : trouble;
    }
}
