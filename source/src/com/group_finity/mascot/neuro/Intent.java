package com.group_finity.mascot.neuro;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the user asked for in 「跟牠們說話」. Keyword parser + optional LLM parser. */
public final class Intent {
    public String type = "unknown";   // quiet, unquiet, come, play, hug, throw, sit, dance, sleep, transform, untransform, look, doing, talk (Neuro and Evil with each other), chat, unknown
    public String who = "all";        // all, Neuron, Eviling, Tuteling
    public String partner = null;     // Neuron, Eviling, Tuteling or null
    public int minutes = 0;
    public String source = "keyword";
    public String text = "";
    /** What was answered, and by whom (filled in by Brain after the reply). */
    public String reply = null, replier = null;
    /** What is left to do: getting the voice for the answer, then saying it. It runs what it is given at the moment she begins to speak: the talk box shows the answer then, not before. */
    java.util.function.Consumer<Runnable> then = null;
    /** The answer has no voice at all (it could not be made). */
    volatile boolean silent = false;
    /** When it was asked. */
    long at = 0;
    /** What is to be done with reminders (type "remind"). */
    Reminders.Request remind = null;
    /** What is to be remembered or told (type "memo"). */
    Memory.Request memo = null;
    /** For the talk box: a list, or the exact time that was understood. */
    String note = null;
    /** No need to ask the small model what is meant. */
    boolean sure = false;

    static final String[] TYPES = {"quiet", "unquiet", "come", "play", "hug", "throw", "sit", "dance", "sing", "unsing", "sleep", "transform", "untransform", "look", "doing", "chat", "unknown"};

    @Override public String toString() { return type + "(who=" + who + (partner != null ? ",partner=" + partner : "") + (minutes > 0 ? ",min=" + minutes : "") + ",via=" + source + ")"; }

    static final Pattern NEURO = Pattern.compile("neuro|妞若|牛肉|紐若|nwero|魔女|weuron|ニューロ|ネウロ|뉴로", Pattern.CASE_INSENSITIVE);
    static final Pattern EVIL = Pattern.compile("evil|艾薇|邪惡|壞妹妹|妹妹|イーブル|イビル|エヴィル|이블", Pattern.CASE_INSENSITIVE);
    static final Pattern TUTEL = Pattern.compile("tutel|烏龜|小龜|龜龜|圖托|vedal|turtle|かめ|カメ|亀|거북|투텔", Pattern.CASE_INSENSITIVE);
    static final Pattern ALL = Pattern.compile("大家|你們|妳們|牠們|全部|所有|你们|它们|\\b(?:everyone|everybody|all of you|you all|y'all|you guys|both of you|guys|girls)\\b|みんな|全員|ふたり|二人|모두|다들|얘들아|너희|전부|둘\\s?다", Pattern.CASE_INSENSITIVE);

    private static final Pattern LATIN = Pattern.compile("(?<![A-Za-z0-9_.@/-])[A-Za-z]{4,7}(?![A-Za-z0-9_@/])");
    /** Other words that are only one letter away from a name. */
    private static final java.util.Set<String> WORDS = new java.util.HashSet<String>(java.util.Arrays.asList("neuron", "euro", "euros", "evils", "eval", "evie", "emil", "tutee"));
    /** 「neruo」, 「nuero」, 「evli」, 「tutle」 -> the name that is meant: one letter wrong, missing, too many, or two of them the wrong way round. The first letter must be right. */
    static String names(String s) {
        if (s == null) return null;
        Matcher m = LATIN.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String w = m.group(), l = w.toLowerCase(Locale.ROOT), r = w;
            for (String n : new String[]{"Neuro", "Evil", "Tutel"}) if (!l.equalsIgnoreCase(n) && l.charAt(0) == Character.toLowerCase(n.charAt(0)) && !WORDS.contains(l) && near(l, n.toLowerCase(Locale.ROOT))) r = n;
            m.appendReplacement(b, r);
        }
        return m.appendTail(b).toString();
    }
    private static boolean near(String a, String b) {
        int i = 0, x = a.length(), y = b.length();
        while (i < x && i < y && a.charAt(i) == b.charAt(i)) i++;
        while (x > i && y > i && a.charAt(x - 1) == b.charAt(y - 1)) { x--; y--; }
        String p = a.substring(i, x), q = b.substring(i, y);
        return p.length() <= 1 && q.length() <= 1 || p.length() == 2 && q.length() == 2 && p.charAt(0) == q.charAt(1) && p.charAt(1) == q.charAt(0);
    }
    /** What the user typed, with the names put right; not where it is about how somebody is called, or a song. */
    static String meant(String raw) {
        String s = names(raw);
        return s == null || s.equals(raw) || Memory.read(raw) != null || Songs.wished(raw) != null ? raw : s;
    }

    static String setAt(String s, int from, int to) {
        int best = Integer.MAX_VALUE; String set = null;
        for (Object[] p : new Object[][]{{NEURO, "Neuron"}, {EVIL, "Eviling"}, {TUTEL, "Tuteling"}}) {
            Matcher m = ((Pattern) p[0]).matcher(s);
            while (m.find()) { if (m.start() >= from && m.start() < to && m.start() < best) { best = m.start(); set = (String) p[1]; } }
        }
        return set;
    }

    private static final String NAME = "(?:neuro|nwero|weuron|妞若|牛肉|紐若|evil|艾薇|tutel|turtle|vedal|烏龜|小龜|龜龜|ニューロ|ネウロ|イーブル|イビル|かめ|カメ|뉴로|이블|거북이?|투텔)(?:ちゃん|さん|醬)?";
    /** She is called: 「neuro，你…」, 「Evil 妳喜歡…」, 「hey Neuro!」, 「早安 Neuro」, 「…, Evil?」, 「이블아」. Not 「neuro 是不是很可愛」. */
    private static final Pattern CALLED = Pattern.compile("^(?:hey|hi|hello|yo|ok|okay|so|oh|嗨|嘿|欸|誒|喂|哈囉|ねえ|ねぇ|야)?[,，、\\s]*(" + NAME + ")(?:\\s*(?:[,，、:：!！?？~～。.…]|$|你|妳|您|あなた|(?:you|are you|do you|did you|can you|could you|will you|would you|have you|what|why|how|where|when|who|tell me|say|please)\\b)|(?:아|야)(?:[\\s,!?~]|$))"
        + "|(?:[,，、]\\s*|^(?:hey|hi|hello|good ?(?:morning|night|evening)|thanks|thank you|sorry|i love you|love you|bye|嗨|你好|妳好|哈囉|早安?|午安|晚安|謝謝|對不起|抱歉|掰掰|我愛你|おはよう|おやすみ|ありがとう|안녕|잘\\s?자|고마워)\\s*)(" + NAME + ")(?:아|야)?[\\s!！?？~～。.…]*$", Pattern.CASE_INSENSITIVE),
        TO_YOU = Pattern.compile("你|妳|您|\\b(?:you|your|u)\\b|あなた|きみ|君|너|네가|니가", Pattern.CASE_INSENSITIVE);

    /** Is this one spoken to in the text, and not only spoken about? */
    static boolean called(String text, String set) {
        Matcher m = CALLED.matcher(text.trim());
        while (m.find()) { String n = m.group(1) != null ? m.group(1) : m.group(2); if (set.equals(setAt(n, 0, n.length()))) return true; }
        return false;
    }

    /**
     * Who answers. {@code to}: the one chosen in the talk box, null or "all" for everyone. Whoever is told to do something does it, and whoever is called answers;
     * but in 「neuro 是不是很可愛」 said to Evil, Neuro is only what the talk is about: Evil answers. 「你喜歡 Neuro 嗎」 said to everyone is for her sister.
     */
    static void addressed(Intent in, String text, String to) {
        boolean one = to != null && !"all".equals(to), words = in.type.equals("chat") || in.type.equals("look") || in.type.equals("unknown");
        if ("all".equals(in.who)) { if (one && !ALL.matcher(text).find()) in.who = to; return; }
        if (!words || in.who.equals(to) || called(text, in.who)) return;
        if (one) in.who = to;
        else if (TO_YOU.matcher(text).find()) in.who = "Neuron".equals(in.who) ? "Eviling" : "Eviling".equals(in.who) ? "Neuron" : "all";
    }

    static boolean any(String s, String... ks) { for (String k : ks) if (s.contains(k)) return true; return false; }

    private static final String PETS = "neuro|妞若|牛肉|紐若|nwero|weuron|evil|艾薇|tutel|烏龜|小龜|龜龜|圖托|vedal|你|妳|您|牠|我們|咱們|一起|大家|全部|所有";
    private static final Pattern PET = Pattern.compile(PETS), SOMEBODY = Pattern.compile("我|他|她|朋友|同學|同事|老闆|老師|媽|爸|弟|哥|貓|狗");

    /**
     * 「我要去睡覺了」, 「我在玩遊戲」, 「我朋友來找我玩」: the user tells what he (or somebody he knows) does, nobody here is told to do it.
     * True when such a one stands before this place in the same part of the sentence, and none of the pets does. Not 「陪我玩」.
     */
    static boolean tells(String s, int at) {
        int from = 0, to = s.length();
        for (int i = 0; i < s.length(); i++) if ("，,。！!？?；;～~ \n".indexOf(s.charAt(i)) >= 0) { if (i < at) from = i + 1; else { to = i; break; } }
        if (PET.matcher(s.substring(from, to)).find()) return false;
        Matcher m = SOMEBODY.matcher(s).region(from, Math.max(from, at));
        while (m.find()) if (m.start() == 0 || "陪跟和給讓幫找抱丟叫把被對帶等理".indexOf(s.charAt(m.start() - 1)) < 0) return true;
        return false;
    }
    /** Some part of it is only about the user. */
    static boolean tells(String s) { for (int i = 1; i <= s.length(); i++) if (tells(s, i)) return true; return false; }
    /** One of these words is there, and it is not only something the user tells about himself. */
    static boolean told(String s, String... ks) {
        for (String k : ks) for (int i = s.indexOf(k); i >= 0; i = s.indexOf(k, i + 1)) if (!tells(s, i)) return true;
        return false;
    }

    /** 「你在幹嘛？」, 「Evil 剛剛在做什麼」, 「你睡了嗎」 */
    private static final Pattern DOING = Pattern.compile("(?:" + PETS + ")[^我，,。]{0,5}(?:在|剛剛|剛才)[^我，,。]{0,4}(?:幹嘛|幹麻|幹什麼|幹啥|做什麼|做啥|玩什麼|忙什麼|忙啥|哪)"
        + "|^(?:現在|剛剛)?(?:在幹嘛|在幹麻|在做什麼|在做啥|在忙什麼|在哪裡?|幹嘛呢|人呢)[呢啊呀喔\\s?？!！~～]*$|(?:你|妳|neuro|evil)們?(?:還|是不是)?\\s*(?:在睡|睡著?了|醒著|在休息)[^我]{0,3}[嗎?？]");
    /** Work, but nothing to be quiet for right now: 「今天工作好累」, 「我在看直播」, 「幫我一個忙」. */
    private static final String BUSY = "(?:工作|上班|讀書|唸書|念書|開會|趕稿|直播|錄音)";
    private static final Pattern BUSY_NOW = Pattern.compile(BUSY + "|忙"),
        BUSY_TALK = Pattern.compile(BUSY + "[^，,。！!？?]{0,3}(?:累|煩|無聊|難|久|開心|順利|辛苦|壓力|爛|多|被)|(?:累|煩|討厭|不想|不用|不必|不喜歡|昨天|昨晚|明天|後天|下週|下禮拜|等一下|等等|待會|晚點|以前|剛剛|之前|找|看|聽)[^，,。！!？?]{0,4}" + BUSY
            + "|幫[^，,。]{0,4}忙|忙[嗎什啥]|不忙|" + "(?:" + PETS + ")[^我，,。]{0,3}(?:忙|" + BUSY + ")");
    private static final Pattern OFF_WORK = Pattern.compile("(?:可以|能)(?:說話|講話|吵)|不用(?:安靜|閉嘴)|工作完|做完了|忙完|開完會|(?<![快想等])(?<!還沒)(?<!準備)(?<!幾點)下班(?!後|前|時)|回來了|我回來");

    /** 「你們兩個聊聊天」, 「跟 Evil 聊一下」: they are to talk with each other, not with the user. */
    private static final Pattern TALK = Pattern.compile("(?:你們|妳們|牠們|她們|姊妹|兩[個隻人位]|倆|(?:跟|和|與|找)\\s*(?:neuro|evil|艾薇|妹妹|姊姊))[^我，,。！!？?]{0,8}(?:聊(?:聊|一下|一聊|個|點)?(?:天|一下)?|說說?話|講講?話|對話)"
            + "(?:吧|啊|呀|啦|嘛|喔|哦|嗎|好了|一下|看看|給(?:我|主人)(?:聽|看)+|好不好|好嗎|可以嗎|行嗎|怎麼樣)*[\\s。.！!？?～~]*$"),
        NOT_TALK = Pattern.compile("(?:跟|和|與|陪|找|同|對)\\s*我|我(?:也)?(?:想|要|可以|能)?(?:跟|和|與|找|陪)|別|(?<!好)不|停|在聊|剛剛|剛才|聊[了過完]|什麼|們(?:兩[個隻人位]|倆)?(?:平常|平時|都|也|會|有|常|是)"),
        /* 「你們別聊了」 */
        NO_TALK = Pattern.compile("(?:^|兩[個隻人位]|(?:" + PETS + ")們?[，,\\s]?)(?:先|都)?(?:別|不要|不准)(?:再|一直)?(?:聊|說話(?!不算)|講話|說了|講了)");

    private static final Pattern NO_SONG = Pattern.compile("(?:別|不要|不准|不用|停止|不許|先不)(?:再|繼續|一直)?唱(?!得|的)|唱夠了|停.{0,2}唱"),
        /* not 「你會唱什麼」, 「她唱得真好」, 「演唱會」 */
        SONG = Pattern.compile("(?<![演合翻主重對會愛])(?<!喜歡|剛剛|剛才|誰在|正在|不會|是誰)唱(?!片|衰|反調|高調|得|過|完|了什麼|什麼|誰的)");

    /** Keyword fallback. Deliberately simple: misunderstandings are in character. */
    public static Intent keyword(String raw) {
        Intent in = new Intent();
        in.text = raw == null ? "" : raw.trim();
        String lang = Lang.typed(in.text);
        in.remind = Reminders.read(in.text);                          // first of all: 「三點提醒我去開會」 is no wish for silence
        if (in.remind != null) {
            String low = When.plain(When.half(in.text), lang), who = setAt(low, 0, Reminders.asks(low, lang));
            in.type = "remind"; in.sure = true;
            if (who != null) in.who = who;
            return in;
        }
        in.memo = Memory.read(in.text);
        if (in.memo != null) {
            in.type = "memo"; in.sure = true;
            Matcher name = Reminders.NAME_FIRST.matcher(in.text);
            String who = name.find() ? setAt(When.plain(When.half(in.text), lang), 0, name.end()) : null;
            if (who != null) in.who = who;
            return in;
        }
        if (HeadSeat.wish(in.text)) { in.type = "headhop"; in.sure = true; String h = When.half(in.text).toLowerCase(Locale.ROOT).replaceAll("烏龜|乌龟|vedal|tutel\\w*|turtle|兔兔|亀|カメ|거북이", " "); in.who = setAt(h, 0, h.length()); return in; }
        if (Rps.wish(in.text) != null) { in.type = "rps"; in.sure = true; String h = When.half(in.text).toLowerCase(Locale.ROOT); String who = setAt(h, 0, h.length()); if (who != null) in.who = who; return in; }                          // 「猜拳」
        if (Lonely.wish(in.text) != null) { in.type = "lonely"; in.sure = true; String h = When.half(in.text).toLowerCase(Locale.ROOT); String who = setAt(h, 0, h.length()); if (who != null) in.who = who; return in; }          // 「跳孤單的舞」
        if (Replay.wish(in.text)) { in.type = "replay"; in.sure = true; return in; }                                            // 「錄下剛剛」
        if (Bank.wish(in.text) != null) { in.type = "bank"; in.sure = true; return in; }                                        // 「誰最有錢」
        if (Wear.wish(in.text) != null) { in.type = "wear"; in.sure = true; return in; }                                        // 「戴聖誕帽」
        if (Bed.wish(in.text)) { in.type = "bed"; in.sure = true; return in; }                                                  // 「不要催我」
        if (Diary.wish(in.text) != null) { in.type = "diary"; in.sure = true; return in; }                                      // 「今天的日記」, 「我們認識幾天了」
        if (Snap.wish(in.text)) { in.type = "snap"; in.sure = true; return in; }                                                // 「跟截圖合照」
        if (Photo.wish(in.text)) { in.type = "photo"; in.sure = true; return in; }                                              // 「拍張合照」
        if (Cookie.wish(in.text) != null) { in.type = "cookie"; in.sure = true; String h = When.half(in.text).toLowerCase(Locale.ROOT); in.who = ALL.matcher(h).find() ? "all" : setAt(h, 0, h.length()); return in; }
        boolean focus = Focus.wish(in.text) != null;
        if (Encore.wish(in.text) || Encore.same(in.text)) { in.type = "sing"; in.sure = true; return in; }                              // 「安可」
        if (!focus && Favourites.wish(in.text) != null) { in.type = "sing"; in.sure = true; return in; }                          // 「唱我最常點的」, or yes to what she has offered
        if (Playlist.wish(in.text) != null) { in.type = "sing"; in.sure = true; return in; }                                    // 「下一首」, 「唱歌單 睡前」
        if (Songs.wished(in.text) != null && (!tells(in.text) || in.text.matches(".*[想要]聽.*"))) {                      // 「唱 Closer」: its title may look like another language
            in.type = "sing"; in.sure = true;
            Songs.Song song = Songs.wished(in.text);
            String low = When.half(in.text).toLowerCase(Locale.ROOT).replace(song.title.toLowerCase(Locale.ROOT), " "), who = setAt(low, 0, low.length());
            if (ALL.matcher(low).find() || song.who.size() > 1) who = null;
            if (who != null) in.who = who;
            return in;
        }
        if (!lang.equals("zh")) return foreign(in, lang);
        String s = S2T.convert(in.text).replace("干嘛", "幹嘛").replace("干什麼", "幹什麼").replace("干啥", "幹啥").toLowerCase(Locale.ROOT);
        Matcher num = Pattern.compile("(\\d+|[一二兩三四五六七八九十半]+)\\s*(個)?\\s*(分鐘|分|小時|鐘頭)").matcher(s);
        if (num.find()) {
            int n = cn(num.group(1));
            if (num.group(3).startsWith("小") || num.group(3).equals("鐘頭")) n = num.group(1).equals("半") ? 30 : n * 60;
            in.minutes = Math.max(1, n);
        }
        if (focus) { in.type = "focus"; in.sure = true; in.who = setAt(s, 0, s.length()) == null ? "all" : setAt(s, 0, s.length()); return in; }
        if (any(s, "我在幹嘛", "我在幹麻", "我在幹什麼", "我在做什麼", "我在做啥", "我在幹啥", "我現在在幹嘛", "我現在在做什麼", "我在看什麼",
                "我在玩什麼", "我在忙什麼", "猜我在", "猜猜我在", "看我在", "看看我在", "看螢幕", "看我的螢幕", "看我螢幕", "看一下螢幕", "看看螢幕",
                "看桌面", "看我的桌面", "看看我的", "what am i doing")) in.type = "look";
        else if (DOING.matcher(s).find()) in.type = "doing";
        else if (OFF_WORK.matcher(s).find()) in.type = "unquiet";
        else if (any(s, "別吵", "不要吵", "安靜", "閉嘴", "專心", "shh", "噓") || NO_TALK.matcher(s).find() || BUSY_NOW.matcher(s).find() && !BUSY_TALK.matcher(s).find()) in.type = "quiet";
        else if (s.matches(".*分身.*(消失|回去|走開|退下|不見|滾).*") || s.matches(".*(收|解除|取消|去掉|弄掉|不要).*分身.*")) in.type = "unclone";
        else if (told(s, "分身", "分裂", "複製", "克隆", "clone") && !any(s, "是分身", "是不是")) in.type = "clone";
        else if (told(s, "變回", "解除變身")) in.type = "untransform";
        else if (told(s, "變身", "魔女", "魔法")) in.type = "transform";
        else if (TALK.matcher(s).find() && !NOT_TALK.matcher(s).find()) in.type = "talk";
        else if (s.matches(".*(喜歡|愛|討厭|覺得)[^，,。]{0,8}(嗎|什麼|哪|[?？]).*") || any(s, "陪我聊", "陪我說", "陪我講", "聊天", "聊聊")) { in.type = "chat"; in.sure = true; }
        else if (NO_SONG.matcher(s).find()) { in.type = "unsing"; in.sure = true; }
        else if (SONG.matcher(s).find() && told(s, "唱") || s.matches("(?:來一?首歌|點歌|卡拉ok)[吧啊呀啦嘛喔！!。~～]*")) { in.type = "sing"; in.sure = true; }
        else if (told(s, "丟", "甩", "扔", "投")) in.type = "throw";
        else if (told(s.replaceAll("抱[歉怨枕佛]", "＿＿"), "抱") || s.matches("我(好|也|就)?(想要?|要)抱抱?[^，,。著了]{0,2}")) in.type = "hug";
        else if (told(s.replaceAll("好玩|玩笑|玩具|玩家", "＿＿"), "玩", "陪") || s.matches("我(好|也|就)?(想|要)玩[^，,。了\\u4e00-\\u9fff]*")) in.type = "play";
        else if (told(s, "過來", "來這", "來找我", "跟著我", "跟我來", "靠近", "來我這", "come")) in.type = "come";
        else if (told(s, "跳舞", "跳個舞", "舞", "嗨起來", "dance") || s.matches(".*我[^，,。]{0,2}看[^，,。]{0,3}舞.*")) in.type = "dance";
        else if (told(s, "睡", "躺", "休息") || s.contains("晚安") && !s.contains("睡")) in.type = "sleep";
        else if (told(s.replaceAll("坐[車船公捷飛火高計]|坐在(?!這|那|地)", "＿＿"), "坐")) in.type = "sit";
        else if (tells(s) || any(s, "聊", "說話", "講話", "你好", "哈囉", "嗨", "早安", "晚安", "在幹嘛", "?", "？", "嗎", "抱歉", "對不起", "謝謝", "感謝", "哈哈")) { in.type = "chat"; in.sure = true; }
        // who and partner: a name right before 跟/和/陪/去 is the actor; a name after it is the partner
        Matcher link = Pattern.compile("跟|和|陪|找|去").matcher(s);
        if (link.find()) {
            String before = setAt(s, 0, link.start());
            String after = setAt(s, link.start(), s.length());
            if (before != null) in.who = before;
            if (after != null && !after.equals(before)) in.partner = after;
        } else {
            String first = setAt(s, 0, s.length());
            if (first != null) in.who = first;
        }
        if (ALL.matcher(s).find() && in.partner == null) in.who = "all";
        if (in.type.equals("throw") && in.partner == null && "Tuteling".equals(in.who)) { in.partner = "Tuteling"; in.who = "all"; }
        if (in.type.equals("quiet") && in.minutes == 0) in.minutes = NeuroCfg.i("QuietDefaultMinutes");
        return in;
    }

    // ------------------------------------------------------------ the same in English, Japanese and Korean

    private static Pattern p(String re) { return Pattern.compile(re); }
    private static final String EN_PETS = "neuro|nwero|weuron|evil|tutel|turtle|vedal|you|u|your|yourself|yourselves|guys|girls|everyone|everybody|together|us|let's|lets|both|me", EN_WORK = "work|working|study|studying|focus|concentrate|stream|streaming|record|recording";
    /** {what, words, "told": not when it is only something about the user himself}. The first one that fits counts. */
    private static final Object[][] ENGLISH = {
        {"look", p("\\bwhat (?:am i|i am|i'm) (?:even |currently |actually )?(?:doing|up to|playing|watching|looking at|working on|reading)|\\b(?:guess|know|see) what (?:i'm|i am|am i)\\b|\\b(?:look at|see|check|watch|read|peek at) my (?:screen|desktop|monitor)|\\bcan you see my\\b|\\bwhat's on my (?:screen|desktop)"), ""},
        {"doing", p("\\b(?:what|whatcha|what're)\\b[^,.!?]{0,12}\\b(?:you|u|neuro|evil|tutel|girls|guys|whatcha)\\b[^,.!?]{0,14}\\b(?:doing|up to|playing)\\b|\\bwhat's (?:neuro|evil|tutel) (?:doing|up to)|\\bwhat you doing|\\bwhatcha doing|\\bwyd\\b"
            + "|\\bwhere (?:are|r) (?:you|u)\\b|\\bwhere(?:'s| is) (?:neuro|evil|tutel)\\b|\\b(?:are|r) (?:you|u) (?:\\w+ )?(?:asleep|sleeping|awake|resting|busy|there)\\b|\\bis (?:neuro|evil|tutel) (?:asleep|sleeping|awake|resting|busy)\\b|\\byou (?:up|awake|asleep)\\b"), ""},
        {"unquiet", p("\\byou can (?:talk|speak|chat|make noise)|\\b(?:i'm|i am|im) (?:back|home|done|finished|free)\\b|\\b(?:done|finished) (?:with )?(?:my )?(?:work|working|studying|homework|meeting|streaming)|\\b(?:work|meeting|class|stream) is (?:done|over|finished)|\\b(?:don't|do not) (?:have to )?be (?:so )?quiet|\\bno need to be quiet|\\bunmute\\b|\\bspeak up\\b"), ""},
        {"quiet", p("(?:^|[,.!] ?|\\b(?:please|pls|plz|be|stay|keep|ok|okay|hey|neuro|evil|tutel|guys|girls|everyone) )quiet\\b(?! (?:place|person|here|today|night|kid|life))|\\bshut (?:up|it)\\b|\\bshush\\b|\\bhush\\b|\\bshh+\\b|\\bsilence\\b|\\bstop (?:talking|chatting|yapping|making noise)|\\b(?:don't|do not|stop) (?:talk|bother|bothering|disturb|disturbing|interrupt)|\\bleave me alone|\\bzip it\\b|\\bkeep it down"
            + "|\\b(?:i|we) (?:really |just )?(?:need|have|got|gotta|gonna|must|want|should|wanna)(?: to)? (?:" + EN_WORK + ")\\b|\\bi'?ve got to (?:" + EN_WORK + ")|\\blet me (?:" + EN_WORK + ")|\\btime to (?:" + EN_WORK + ")|\\b(?:i'm|i am|im) (?:trying to )?(?:going to )?(?:" + EN_WORK + ")\\b(?! (?:out|tomorrow|later))|\\b(?:i'm|i am|im) (?:very |really |so |kinda |a bit )?busy\\b|\\b(?:i'm|i am|im) in (?:a|an|the)? ?(?:meeting|class|call|exam|lecture)|\\bhave (?:a|an) (?:meeting|exam|class|call)\\b(?! (?:tomorrow|later|next))"), ""},
        {"unclone", p("\\b(?:clones?|cop(?:y|ies)|duplicates?)\\b.*\\b(?:away|disappear|vanish|back|leave|gone|begone|bye)\\b|\\b(?:remove|dismiss|delete|get rid of|no more|recall|undo|merge|kill)\\b.*\\b(?:clones?|cop(?:y|ies)|duplicates?)\\b"), ""},
        {"clone", p("\\b(?:clone|clones|split|duplicate|multiply|copy) ?(?:yourself|yourselves|up|now|please|in two|into two|again|$)|\\bmake (?:a|another|some|more|me a|two|three)? ?(?:more )?(?:clones?|cop(?:y|ies))\\b|(?:^|\\b(?:please|pls|go|you|neuro|evil|now) )clone\\b"), "told"},
        {"untransform", p("\\b(?:change|turn|transform|go|switch) back\\b|\\bdetransform|\\bback to normal\\b|\\bbe yourself again"), "told"},
        {"transform", p("\\btransform\\b|\\bwitch\\b|\\bmagic(?:al)?\\b|\\bshapeshift"), "told"},
        {"talk", p("^(?!(?:do|did|does|are|were|have|has|what|why|when|how|who)\\b)(?!.*\\b(?:i|me|my|i'd|i'll|i'm|we|don't|stop)\\b).*(?:\\b(?:talk|chat|speak|gossip) (?:to|with) (?:each other|one another|your sister|neuro|evil)\\b|\\b(?:you two|both of you|you guys|you girls|you both|sisters|together)\\b[^.!?]{0,16}\\b(?:talk|chat|gossip)\\b|\\b(?:talk|chat|gossip)\\b[^.!?]{0,14}\\b(?:you two|you both|both of you|together|among yourselves)\\b)"), ""},
        {"chat", p("\\bdo you (?:like|love|hate|think|know|remember|believe|have|need|dream)\\b|\\bwhat do you\\b|\\b(?:talk|chat) (?:to|with) me|\\b(?:let's|lets|wanna|want to) (?:talk|chat)\\b|\\btell me\\b|\\bkeep me company"), ""},
        {"unsing", p("\\b(?:stop|don't|dont|no more|quit|enough) (?:the )?(?:sing(?:ing)?|songs?)\\b"), ""},
        {"sing", p("(?<!\\b(?:she|they|always|often|ever) )\\bsing\\b|\\bkaraoke\\b"), "told"},
        {"throw", p("\\b(?:throw|toss|hurl|yeet|fling|chuck)\\b(?! (?:up|away|a party|shade))"), "told"},
        {"hug", p("\\b(?:hugs?|cuddles?|snuggles?|embrace)\\b"), "wish"},
        {"play", p("\\bplay(?: (?:with|together|tag|outside|around|a game|games|something|now|please|pls|neuro|evil|tutel)\\b|[?!.]*$)"), "wish"},
        {"come", p("\\bcome (?:here|over|closer|to me|back|near|this way|and|sit|at once|now)\\b|^come[!. ]*$|\\b(?:c'mere|cmere|comere)\\b|\\bget over here|\\bfollow me\\b|\\bover here\\b"), "told"},
        {"dance", p("\\bdanc(?:e|ing)\\b|\\bboogie\\b"), "told"},
        {"sleep", p("\\b(?:go to (?:sleep|bed)|sleep|nap|lie down|lay down|rest|take a break|good ?night|nighty night)\\b|^gn[!. ]*$"), "told"},
        {"sit", p("\\bsit\\b|\\b(?:have|take) a seat\\b"), "told"}};
    private static final String JA_ME = "(?:私|わたし|あたし|僕|ぼく|俺|おれ|自分|うち)", JA_WORK = "(?:仕事|作業|勉強|会議|授業|配信|録音|宿題|テスト|ミーティング)";
    private static final Object[][] JAPANESE = {
        {"look", p(JA_ME + ".{0,5}(?:何|なに|なん).{0,8}(?:して|やって|見て|みて|遊んで|してる|やってる)|(?:画面|スクリーン|デスクトップ|モニター).{0,5}(?:見て|みて|見える|見えて|のぞ|覗)|(?:何|なに)してる(?:と思う|かわかる|か分かる|か当てて)"), ""},
        {"doing", p("(?:何|なに|なん)(?:を)?(?:して|やって)(?:い)?(?:る|た|ん|の)|(?:何|なに)してん|(?:何|なに)中|どこ(?:に|で|へ)?(?:いる|いるの|いた|行|$|[?？])|(?:寝|ね)て(?:い)?る(?:の)?[?？]|(?:寝|ね)てるの|起きて(?:い)?る(?:の)?[?？]|起きてるの"), ""},
        {"unquiet", p("(?:話|はな|しゃべ|喋)(?:し|っ)ても?(?:いい|良い|大丈夫|ok)|ただいま|" + JA_WORK + "(?:が|は|も|、)?\\s*(?:終|おわ)(?:わっ|わり|っ)|(?:終わっ|おわっ)た(?:よ|ー|!|！|$)|戻った|もどった|帰った"), ""},
        {"quiet", p("静かに|しずかに|黙って|だまって|だまれ|黙れ|うるさい|(?:邪魔|じゃま)しない|話しかけない|しーっ?(?:[!！。]|$)|" + JA_WORK + "(?:中|する|しなきゃ|しないと|始め|はじめ|に集中|の時間|があるから|しなくちゃ)|集中(?:したい|する|させて|しなきゃ|しないと|できない)|忙しい(?!の|[?？])"), ""},
        {"unclone", p("(?:分身|クローン|コピー).{0,8}(?:消|戻|帰|なくな|いらない|やめ|片付け|しまって)"), ""},
        {"clone", p("分身|分裂|クローン|(?:増えて|ふえて)|コピー(?:して|作って|つくって)"), "told"},
        {"untransform", p("(?:元|もと)に(?:戻|もど)|変身.{0,3}(?:解|といて|やめ)"), "told"},
        {"transform", p("変身|魔女|魔法"), "told"},
        {"talk", p("^(?!.*(?:私|わたし|あたし|僕|ぼく|俺|おれ|[?？]|ないで|やめ)).*(?:(?:ふたり|二人)(?:だけ)?(?:で|とも)|お互い|姉妹|(?:ニューロ|ネウロ|neuro|イーブル|イビル|evil)(?:ちゃん|さん)?と).{0,8}(?:話して|話せ|話したら|話しな|はなして|しゃべって|喋って|おしゃべり|会話|雑談)"), ""},
        {"chat", p("(?:好き|すき|嫌い|きらい|思う|おもう|どう).{0,4}[?？か]|(?:話そう|はなそう|おしゃべり|お話|話して|雑談|話し相手|しゃべろう|喋ろう)"), ""},
        {"unsing", p("(?:歌|うた)(?:わ|う)(?:ないで|な|の(?:を)?(?:やめ|止め))|(?:歌|うた)(?:を|は)?(?:やめ|止め)"), ""},
        {"sing", p("(?:歌|うた)(?:って(?!い?る|い?た)|え(?!る)|お(?:う|っか)|ってくれ)|カラオケ"), "told"},
        {"throw", p("投げ(?:て|ろ|ちゃ|飛)|なげて|放り投|ぶん投"), "told"},
        {"hug", p("ハグ|(?:抱|だ)っこ|抱きしめ|ぎゅ(?:ー|っ|う)|抱いて"), ""},
        {"play", p("(?:遊|あそ)(?:んで|ぼ|んであげ|んでき|びに行)|かまって|構って"), "told"},
        {"come", p("こっち(?:に|へ)?(?:来|き|おいで)|(?:来て|きて)(?:[よねくー!！。?？\\s]|$)|おいで|(?:ついて|付いて)(?:き|来)|(?:そば|傍|近く|ここ)(?:に|へ)(?:来|き|おいで)"), "told"},
        {"dance", p("(?:踊|おど)(?:って|れ|ろ|る[?？])|ダンス"), "told"},
        {"sleep", p("寝(?:て(?:[よねい!！。]|$)|なさい|ろ|よう)|ねて(?:[よね!！。]|$)|おやすみ|横になって|(?:休|やす)(?:んで|憩)|昼寝"), "told"},
        {"sit", p("(?:座|すわ)(?:って|れ|ろ)|おすわり"), "told"}};
    private static final String KO_WORK = "(?:일|공부|작업|회의|수업|방송|녹음|숙제|집중)";
    private static final Object[][] KOREAN = {
        {"look", p("(?:내가|나는|나|난|제가|저)\\s*(?:지금\\s*)?(?:뭐|뭘|무엇을|머).{0,8}(?:해|하|보|게임|놀)|(?:화면|스크린|모니터).{0,3}(?:봐|보여|보고|볼래)|(?:맞혀|맞춰)\\s?봐"), ""},
        {"doing", p("(?:뭐|뭘|머)\\s*(?:해|하니|하냐|하고|하는|하나|함)|어디\\s?(?:야|에|있|니|냐|\\?|$)|자(?:니|냐|고 있어|는 거야)|자\\?|잠들었|깨어\\s?있|일어났"), ""},
        {"unquiet", p("(?:말|얘기|이야기|떠들)\\s?(?:해|어)?도\\s?(?:돼|되|괜찮)|다녀왔|" + KO_WORK + "\\s*(?:이|가|은|는)?\\s*(?:다\\s?)?(?:끝|했)|끝났|나 왔|돌아왔"), ""},
        {"quiet", p("조용(?:히|해|\\s?좀|하게)|닥쳐|시끄러|방해\\s?하지|쉿|입\\s?다물|말\\s?(?:걸지|하지)\\s?마|" + KO_WORK + "\\s?(?:해야|하는\\s?중|중이|중$|할게|할 거|하고 있|시작|좀 하자)|집중|바빠(?!\\?)"), ""},
        {"unclone", p("(?:분신|클론|복제).{0,8}(?:사라|없애|돌아|치워|그만|취소|지워)"), ""},
        {"clone", p("분신|분열|클론|복제"), "told"},
        {"untransform", p("원래대로|원래\\s?모습|변신\\s?(?:풀|해제|그만|취소)"), "told"},
        {"transform", p("변신|마녀|마법"), "told"},
        {"talk", p("^(?!.*(?:나랑|나하고|나와|내가|우리|\\?|하지\\s?마|그만)).*(?:둘이|너희|서로|자매|(?:뉴로|이블|neuro|evil)\\s?(?:랑|이랑|하고|와|과)).{0,8}(?:얘기|이야기|수다|대화)"), ""},
        {"chat", p("(?:좋아|싫어|사랑|생각)(?:해|하니|하냐)?.{0,3}\\?|(?:얘기|이야기|수다|대화)\\s?(?:하자|해|좀|상대|나누)"), ""},
        {"unsing", p("(?:노래|부르지|그만).{0,3}(?:그만|멈춰|부르지|불러).{0,3}(?:마|해|$)?(?<=그만|멈춰|마)|노래\\s?(?:하지\\s?마|그만|멈춰)"), ""},
        {"sing", p("노래\\s?(?:해|불러|부르|하자|한\\s?곡|좀)|불러\\s?(?:줘|봐)|한\\s?곡"), "told"},
        {"throw", p("던져|던지|내던"), "told"},
        {"hug", p("안아|포옹|허그|껴안"), ""},
        {"play", p("놀아|놀자|놀래|놀러"), "told"},
        {"come", p("이리\\s?(?:와|로|오)|여기로|와\\s?봐|따라\\s?와|가까이|이쪽으로|일로\\s?와|나한테\\s?와"), "told"},
        {"dance", p("춤|댄스"), "told"},
        {"sleep", p("잘\\s?자|누워|쉬어|자러\\s?가|낮잠|(?:얼른|빨리|이제|그만)\\s?자(?:라|$|[.!])|^자라?[.!]*$"), "told"},
        {"sit", p("앉"), "told"}};
    private static final Pattern EN_SOMEBODY = p("\\b(?:i|i'm|im|i'll|i've|i'd|my|he|she|they|he's|she's|they're|we|we're|mom|dad|friend|boss|teacher|brother|cat|dog)\\b"), EN_PET = p("\\b(?:" + EN_PETS + ")\\b"), EN_WISH = p("\\b(?:want|wanna|need|could use|would like|i'd like|can i|may i|let me)\\b"),
        JA_SOMEBODY = p("(?:私|わたし|あたし|僕|ぼく|俺|おれ|友達|彼|彼女|母|父|兄|姉|弟|先生|上司)(?:は|が|も|、)"), KO_SOMEBODY = p("(?:^|\\s)(?:나는|난|내가|나도|제가|저는|나|친구|엄마|아빠|선생님|형|누나|오빠|언니|동생)(?:가|는|도|이)?\\s"), KO_PLEASE = p("줘|주라|줄래|주세요|자$|자[!.]");

    private static Intent foreign(Intent in, String lang) {
        String s = java.text.Normalizer.normalize(in.text, java.text.Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("\\s+", " ").trim();
        boolean en = lang.equals("en"), ja = lang.equals("ja");
        in.type = "chat";
        in.sure = true;                                               // the small model would not know better
        search:
        for (Object[] r : en ? ENGLISH : ja ? JAPANESE : KOREAN) {
            Matcher m = ((Pattern) r[1]).matcher(s);
            while (m.find()) {
                if (!r[2].equals("") && about(s, m.start(), lang, r[2].equals("wish"))) continue;
                in.type = (String) r[0];
                break search;
            }
        }
        in.minutes = en ? minutes(s, "(\\d+|an?|half an?|one|two|three|four|five|ten|fifteen|twenty|thirty|forty|sixty|ninety) ?(minutes?|mins?|hours?|hrs?|h)\\b") : minutes(s, ja ? "(\\d+|[一二三四五六七八九十]+)\\s*(時間|分)" : "(\\d+|한|두|세|네|다섯|여섯|열|삼십|이십)\\s*(시간|분)");
        if ((ja ? p("時間半|(?<!\\d)半時間") : p("\\d 시간 반|시간 반")).matcher(s).find() && !en) in.minutes += 30;
        // who: 「Evil, go and play with Neuro」, 「Evil、Neuroと遊んで」, 「이블아, 뉴로랑 놀아」: the one after "with" (before と, 랑) is the partner
        if (Focus.wish(in.text) != null) { in.type = "focus"; String f = setAt(s, 0, s.length()); if (f != null) in.who = f; return in; }
        String names = "neuro|nwero|weuron|evil|tutel|turtle|vedal|ニューロ|ネウロ|イーブル|イビル|エヴィル|かめ|カメ|亀|뉴로|이블|거북이?|투텔";
        Matcher m = p(en ? "\\b(with |and |to |at |hug |throw |toss |hurl |yeet |fling |chuck )?(?:the )?(" + names + ")\\b" : "()(" + names + ")(?:ちゃん|さん|아|야)?\\s?(と|に|を|이랑|랑|와|과|하고|한테|에게|을|를)?").matcher(s);
        String who = null;
        while (m.find()) {
            String set = setAt(m.group(2), 0, m.group(2).length()), with = en ? m.group(1) : m.group(3);
            boolean tell = en && "to ".equals(with) && s.substring(0, m.start()).matches(".*\\b(?:talk|say|speak|listen)\\s*");
            if (with != null && !tell && !(en && with.equals("and ") && who == null)) { if (in.partner == null && !set.equals(who)) in.partner = set; }
            else if (who == null) who = set;
        }
        if (who != null && !who.equals(in.partner)) in.who = who;
        if (ALL.matcher(s).find() && in.partner == null) in.who = "all";
        if (in.type.equals("throw") && in.partner == null && "Tuteling".equals(in.who)) { in.partner = "Tuteling"; in.who = "all"; }
        if (in.type.equals("quiet") && in.minutes == 0) in.minutes = NeuroCfg.i("QuietDefaultMinutes");
        return in;
    }

    /** 「I'm going to sleep」, 「my friend is coming over」: the user tells about somebody, nobody here is told to do it. {@code wish}: 「I want a hug」 is something for them all the same. */
    private static boolean about(String s, int at, String lang, boolean wish) {
        int from = 0, to = s.length();
        for (int i = 0; i < s.length(); i++) if (",.!?;:、。\n".indexOf(s.charAt(i)) >= 0) { if (i < at) from = i + 1; else { to = i; break; } }
        String part = s.substring(from, to), before = s.substring(from, Math.max(from, at)) + " ";
        if (lang.equals("en")) return EN_SOMEBODY.matcher(before).find() && !EN_PET.matcher(part.replaceAll("\\b(?:for|to|told|asked|with|made|let) me\\b", "")).find() && !(wish && EN_WISH.matcher(before).find());
        return lang.equals("ja") ? JA_SOMEBODY.matcher(before).find() : KO_SOMEBODY.matcher(before).find() && !KO_PLEASE.matcher(part).find();
    }

    private static int minutes(String s, String re) {
        Matcher m = Pattern.compile("(?<![\\w])" + re).matcher(s);
        if (!m.find()) return 0;
        String n = m.group(1), unit = m.group(2);
        boolean hours = unit.startsWith("h") || unit.equals("時間") || unit.equals("시간");
        if (n.startsWith("half")) return 30;
        int v = 0, i = java.util.Arrays.asList("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(n);
        String[][] more = {{"a", "1"}, {"an", "1"}, {"fifteen", "15"}, {"twenty", "20"}, {"thirty", "30"}, {"forty", "40"}, {"sixty", "60"}, {"ninety", "90"}, {"한", "1"}, {"두", "2"}, {"세", "3"}, {"네", "4"}, {"다섯", "5"}, {"여섯", "6"}, {"열", "10"}, {"이십", "20"}, {"삼십", "30"}};
        if (i >= 0) v = i + 1;
        for (String[] x : more) if (x[0].equals(n)) v = Integer.parseInt(x[1]);
        if (v == 0) v = cn(n);
        return Math.max(1, Math.min(600, hours ? v * 60 : v));
    }

    static int cn(String t) {
        try { return Integer.parseInt(t); } catch (Exception e) { }
        if (t.equals("半")) return 30;
        String d = "零一二三四五六七八九";
        int v = 0, cur = 0;
        for (char c : t.toCharArray()) {
            if (c == '兩') cur = 2;
            else if (c == '十') { v += (cur == 0 ? 1 : cur) * 10; cur = 0; }
            else if (d.indexOf(c) >= 0) cur = d.indexOf(c);
        }
        return Math.max(1, v + cur);
    }

    static final String LLM_SYSTEM = "你是桌寵指令解析器。桌寵有 neuro、evil、tutel 三隻。把使用者的話轉成 JSON："
        + "{\"intent\":\"quiet|unquiet|come|play|hug|throw|sit|dance|sleep|transform|untransform|look|chat\",\"who\":\"all|neuro|evil|tutel\",\"partner\":\"none|neuro|evil|tutel\",\"minutes\":數字}。"
        + "quiet=要牠們安靜（例如要工作），come=過來找滑鼠，play=去跟某隻玩，throw=丟tutel，look=問主人自己正在做什麼或要牠們看螢幕，chat=只是聊天。只輸出 JSON。";

    /** LLM parser (returns null when the LLM is unavailable or the answer is unusable). */
    public static Intent llm(String raw) {
        String ans = Ollama.generate(LLM_SYSTEM, raw, true, 80);
        if (ans == null) return null;
        Intent in = new Intent();
        in.text = raw;
        in.source = "llm";
        String t = Http.str(ans, "intent");
        if (t == null) return null;
        t = t.trim().toLowerCase(Locale.ROOT);
        boolean ok = false;
        for (String x : TYPES) if (x.equals(t)) ok = true;
        if (!ok) return null;
        in.type = t;
        in.who = mapSet(Http.str(ans, "who"), "all");
        String p = mapSet(Http.str(ans, "partner"), null);
        in.partner = "all".equals(p) ? null : p;
        try { in.minutes = (int) Math.round(Double.parseDouble(Http.str(ans, "minutes"))); } catch (Exception e) { in.minutes = 0; }
        if (!raw.matches(".*[0-9０-９一二三四五六七八九十半].*")) in.minutes = 0;   // no number said: use the setting, don't trust a made-up one
        if (in.type.equals("quiet") && in.minutes <= 0) in.minutes = NeuroCfg.i("QuietDefaultMinutes");
        in.minutes = Math.max(0, Math.min(600, in.minutes));
        return in;
    }

    static String mapSet(String v, String def) {
        if (v == null) return def;
        v = v.toLowerCase(Locale.ROOT);
        if (v.contains("neuro")) return "Neuron";
        if (v.contains("evil")) return "Eviling";
        if (v.contains("tutel")) return "Tuteling";
        if (v.contains("all")) return "all";
        return def;
    }

    /**
     * Keywords first: they are exact about who and how long. The small model is only asked when the keywords do not
     * recognise a command (it tends to swap who does what, and to invent a number of minutes).
     */
    public static Intent parse(String raw, boolean llmAllowed) {
        Intent kw = keyword(raw);
        boolean understood = kw != null && !"unknown".equals(kw.type) && !"chat".equals(kw.type);
        if (understood || kw.sure || !llmAllowed) return kw;
        try { Intent i = llm(raw); if (i != null) return hinted(i, raw); } catch (Throwable t) { }
        return kw;
    }

    /** Words that must be there before the guess of the small model is done: it takes 「啥」 and 「今天好冷喔」 for "look", 「我要偷你餅乾」 for "throw". */
    private static final Object[][] HINTS = {
        {"quiet", p("吵|安靜|靜一|靜靜|閉|嘴|專心|噪|小聲|打擾|干擾|別說|不要說|不要講|別講|不要叫|別叫|開會|考試|工作|上班|讀書")},
        {"unquiet", p("說話|講話|出聲|聲音|吵|可以了|沒事了|結束|完了|回來")},
        {"come", p("過來|來(?:一下|這|我|找|嘛|啊|呀|吧|喔|[!！。~～]|$)|靠近|近一點|近點|跟上|跟著|跟來|旁邊|身邊")},
        {"play", p("玩|陪|遊戲|無聊")}, {"hug", p("抱|摟|擁|蹭")}, {"throw", p("丟|甩|扔|投|拋|摔|踢|飛")}, {"sit", p("坐")}, {"dance", p("舞|跳|扭|蹦")},
        {"sing", p("唱|歌|曲")}, {"unsing", p("唱|歌")}, {"sleep", p("睡|躺|休息|眠|晚安")}, {"transform", p("變|魔")}, {"untransform", p("變|原")},
        {"look", p("螢幕|屏幕|畫面|桌面|視窗|我[^你妳，,。]{0,6}(?:幹|做|看|玩|忙|弄)[^，,。]{0,4}(?:嘛|麻|什麼|啥)|偷看")},
        {"doing", p("(?:你|妳|們|neuro|evil|tutel)[^我，,。]{0,6}(?:幹|做|忙|哪|玩)")}};
    static Intent hinted(Intent in, String raw) {
        String s = S2T.convert(raw).toLowerCase(Locale.ROOT);
        for (Object[] h : HINTS) if (h[0].equals(in.type) && !((Pattern) h[1]).matcher(s).find()) { in.type = "chat"; in.partner = null; in.minutes = 0; if (setAt(s, 0, s.length()) == null) in.who = "all"; }
        return in;
    }
}
