package com.group_finity.mascot.neuro;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Who is who, and who does what. In everything they say 「你」 is the user, 「妳」 is the sister and 「我」 is the one who speaks.
 * The program knows who talks to whom, the small model does not (it happily answers "you are slacking again" with "yes, I am slacking again"):
 * so it is given names instead of "you" and "me", and what it answers is checked before anybody says it.
 */
final class Who {
    private Who() {}

    /** Who a line is meant for: USER = about what the user does, SISTER = an answer to the other one, SELF = to nobody, CHAT = an answer in the talk box. */
    static final int USER = 0, SISTER = 1, SELF = 2, CHAT = 3;

    static String name(String set) { set = Brain.base(set); return "Eviling".equals(set) ? "Evil" : "Tuteling".equals(set) ? "Tutel" : "Neuro"; }
    static String sister(String set) { return "Eviling".equals(Brain.base(set)) ? "Neuro" : "Evil"; }

    /** Was it said to the user? */
    static boolean toUser(String line) { return line != null && (line.indexOf('你') >= 0 || line.contains("主人")); }

    /** Without "you" and "me": 「你的錢包在尖叫」 -> 「主人的錢包在尖叫」. */
    static String third(String line, String set) {
        return line.replace("你們", "主人他們").replace("妳們", "他們").replace("妳", sister(set)).replace("你", "主人").replaceAll("我(?!們)", name(set));
    }

    // ------------------------------------------------------------ is it clear who is meant?

    private static final String HAN = "[\\u4e00-\\u9fff]", START = "^[^\\u4e00-\\u9fffA-Za-z0-9]*";        // (for Java \\W is every Chinese character too)
    private static final Pattern PERSON = Pattern.compile("主人|Neuro|Evil|Tutel|我們|你們|妳們|他們|她們|我|你|妳|他|她|姊姊|妹妹|大家");
    private static final Pattern RUDE = Pattern.compile("傻[逼屄B比]|狗屎|[他她你]媽的|尼瑪|操你|[幹操]你(?!嘛|什|麼)|去死|婊|賤|笨豬|混帳|王八|老狗|白痴|智障|腦殘|奴隸|廢人|廢物|怪物|打死|殺了|雞巴|性感|裸|上床|做愛|色情");
    private static final Pattern SERVANT = Pattern.compile("您|任何幫助|隨時告訴|指令|語言模型|人工智[慧能]助|作為一[個隻]|無法回答|為你服務|扮演|示範|繁體中文|我只會說|我只能說|需要我幫忙嗎|我可以幫到?你的?嗎|(?:工作|任務|職責)(?:就)?是(?:幫|協|服|陪)|很高興(?:能)?(?:幫|為)|等著(?:幫|為)你|沒有(?:任何)?感情|我(?:只|就|也)?是(?:一個|一台|一種|個)?(?:電腦|機器|程式|虛擬|圖片|圖像|模型|AI助)");
    /** 「我在看影片」, 「我又在摸魚」: that is what the user does. Not 「我在看你」, 「我在幫你」, 「我在等」. */
    private static final Pattern CLAIM = Pattern.compile("我[^你妳主，,。！？!?]{0,3}(?:正在|又在|還在|繼續|剛在|剛剛在|忙著|在)(?!看[你妳主]|幫|等|這|旁|桌|想|守|陪|笑|說|跟你|盯|照顧)"
        + "[^你妳主，,。！？!?]{0,4}(?:看|玩|寫|聽|買|查|逛|滑|刷|打|畫|用|做|剪|編|改|讀|念|上網|工作|上班|摸魚|考試|作業|報告|開會|讀書)"
        + "|幫我(?:檢查|校對|修改|除錯|交)|我(?:也)?(?:要|該|得|來|去|先)?(?:上交|提交|繳交|交報告|交作業|存檔|查一下|搜尋一下)");
    private static final Pattern OWNS = Pattern.compile("(?:我的|我們的)(?:影片|遊戲|報告|程式|作業|專案|檔案|信|信箱|郵件|購物車|錢包|電腦|螢幕|鍵盤|滑鼠|視窗|分頁|成績|作品|歌單|帳號|論文|文件|存檔|角色|小?桌寵|寵物|畫(?!面)|圖|模型|網頁|訂單|包裹)|我(?:剛剛?|昨天|之前)?寄(?:出去|出|來)?的?(?:信|郵件)");
    /** 「你幫忙檢查一下嗎？」 about what the user himself is doing: the wrong way round. */
    private static final Pattern ASKS_USER = Pattern.compile("請你幫|你(?:來|可以|能|要)?幫忙(?!我)");
    /** 「主人，我看得好開心」: with nothing about the user it sounds as if she were the one who watches. */
    private static final Pattern ALL_MINE = Pattern.compile("^(?:主人[，,！!、\\s]*)?我(?:也|又|都|正)?(?:看|聽|玩|讀|寫|畫|買|查|逛)(?!到|見|你|主人|不懂|起來)[^你]*$");
    /** An answer as if she herself had been told so: 「你又在摸魚了吧」 (to the user) -> 「我會改的」. */
    private static final Pattern FOR_USER = Pattern.compile(START + "(?:謝謝|感謝|不用謝|不客氣|對不起|抱歉|好的|好啦|好喔|知道|我知道|是的|是啊|有啊|沒有啊|我有(?!看到|聽到)|我沒有?|我才[沒不]|我也|我是|我就是)|我(?:以後|下次|一定)?會(?:好好|乖乖|改|注意|努力|小心|記得|早|去睡|多喝|多休息)");
    private static final String VERBS = "笑害罵丟抱偷借欠贏輸哭怕";
    private static final Pattern IS_USER = Pattern.compile("我(?:就)?是主人|你(?:就)?是(?:我的)?(?:桌寵|妹妹|姊姊|姐姐|寵物?(?![愛壞]))|(?:主人|你)(?:就|也)?是(?![在要想跟不])[^，,。！!？?不]{0,6}(?:AI|桌寵|機器人|程式(?!設計))(?![嗎?？])");
    private static final Pattern FUNCTION = Pattern.compile("[的了嗎吧啊喔耶呢啦呀嘛哦欸是在有不沒會要想很也都就還又再這那個什麼]");
    private static final Set<Character> COMMON = new HashSet<Character>();
    static { for (char c : "的了嗎吧啊喔耶呢啦呀嘛哦欸是在有不沒會要想很也都就還又再這那個什麼一下好來去到把被讓給跟和與可以能真假太最多少點說話看過起上中大小人今天明現怎樣為因所但而且或如果只才嘿哈哼嗯主我你妳他她們".toCharArray()) COMMON.add(c); }

    static boolean rude(String line) { return RUDE.matcher(line).find(); }

    private static final Pattern RUDE_ENGLISH = Pattern.compile("(?i)\\b(?:fuck\\w*|shit\\w*|bitch\\w*|whore|slut\\w*|sex\\w*|nude|naked|porn\\w*|rape\\w*|cunt|ass(?:hole)?|bastard|dick|retard\\w*|nigg\\w*|kill (?:you|yourself|myself)|go die|slaves?|tarts?|hoe|pussy)\\b"),
        SERVANT_ENGLISH = Pattern.compile("(?i)\\bas an? (?:ai|digital|virtual|desktop|language)\\b|language model|how (?:can|may) i (?:help|assist)|\\bassist(?:ance|ant)?\\b|here to (?:help|listen|support|chat)|feel free|let me know|anything else|happy to help|is there anything"
            + "|i (?:don't|do not) have (?:feelings|personal|emotions|the ability|access)|\\bi cannot\\b|unable to|would you like me to|sorry to hear|it's important to|\\bi understand\\b|\\bexamples?\\b|in english");

    /** The same check for an answer in English to something typed in English ({@code said}). */
    static String unclearEnglish(String line, String set, String said) {
        String me = name(set), other = sister(set), low = line.toLowerCase(Locale.ROOT), told = " " + said.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9']+", " ").trim() + " ";
        if (line.replaceAll("[^A-Za-z]", "").length() < 3) return "too short";
        if (RUDE_ENGLISH.matcher(line).find()) return "rude";
        if (SERVANT_ENGLISH.matcher(line).find()) return "servant";
        String hey = "(?i)^(?:(?:hey|hi|hello|oh|well|hmm)[, ]+)?";
        if (Pattern.compile("(?i)\\b(?:i'm|i am|this is|as) " + other + "\\b(?!')").matcher(line).find()) return "thinks she is the other";
        if (Pattern.compile(hey + me + "[,!:]|, " + me + "[.!?]*$").matcher(line).find()) return "calls herself";
        if (Pattern.compile(hey + other + "[,!:]").matcher(line).find()) return "wrong one";
        Matcher m = Pattern.compile("\\bmy ([a-z]+)").matcher(told);                               // 「My boss yelled at me」 -> 「My boss is bad」
        while (m.find()) if (low.contains("my " + m.group(1))) return "takes it over";
        String[] w = told.trim().split(" ");
        for (int i = 0; i + 2 < w.length; i++) if (w[i].matches("i|i'm|i've|i'll|i'd") && low.contains(w[i] + " " + w[i + 1] + " " + w[i + 2])) return "takes it over";
        if (w.length > 2 && (" " + low.replaceAll("[^a-z0-9']+", " ").trim() + " ").contains(told)) return "parrot";
        return null;
    }

    static int han(String s) { int n = 0; for (char c : s.toCharArray()) if (c >= 0x4e00 && c <= 0x9fff) n++; return n; }

    /** The person named last before this place in the same sentence (「幫主人」, 「跟主人」 do not count: somebody else is doing it). */
    private static String actor(String text, int at, String i, String you) {
        int start = 0;
        for (int k = 0; k < at; k++) if ("。！？!?～~…\n".indexOf(text.charAt(k)) >= 0) start = k + 1;
        Matcher m = PERSON.matcher(text).region(start, at);
        String last = null;
        while (m.find()) if (m.start() == 0 || "幫給跟對替和比被讓叫陪".indexOf(text.charAt(m.start() - 1)) < 0) last = m.group();
        if (last == null) return null;
        return last.equals("我") ? i : last.equals("妳") || last.equals("你") ? you : last.equals("姊姊") ? "Neuro" : last.equals("妹妹") ? "Evil" : last;
    }
    private static boolean one(String who) { return "主人".equals(who) || "Neuro".equals(who) || "Evil".equals(who); }

    private static Set<Character> letters(String s) {
        Set<Character> r = new HashSet<Character>();
        for (char c : s.toCharArray()) if (c >= 0x4e00 && c <= 0x9fff && !COMMON.contains(c)) r.add(c);
        return r;
    }

    /**
     * Null when the line keeps everybody apart, else what is wrong with it.
     * {@code said}: SISTER: what the other one had said, with names (see third), {@code toUser}: to the user. CHAT: what the user typed.
     * {@code title}: words that may appear although they are not Chinese.
     */
    static String unclear(String line, String set, int to, String said, boolean toUser, String title) {
        String me = name(set), other = sister(set);
        if (han(line) < 4) return "too short";
        if (RUDE.matcher(line).find()) return "rude";
        if (SERVANT.matcher(line).find()) return "servant";
        String known = (title + " " + said).toLowerCase(Locale.ROOT);
        Matcher w = Pattern.compile("(?<![A-Za-z])[a-z][A-Za-z']+").matcher(line);        // names start with a capital; 「我 want to watch too」 does not
        while (w.find()) if (!known.contains(w.group().toLowerCase(Locale.ROOT)) && !w.group().equals("mwehehe")) return "english";
        if (Pattern.compile("我(?:就是|是|叫)?\\s*" + other + "(?!\\s*(?:的|最|姊|妹|也|都|說))|(?:身為|作為)" + other + "(?!的)").matcher(line).find()) return "thinks she is the other";
        if (Pattern.compile(START + me + "[，,！!、：:]|[，,]\\s*" + me + "[。！？!?～~]*$").matcher(line).find()) return "calls herself";
        Matcher c = CLAIM.matcher(line);
        if (c.find()) return "claims " + c.group();
        c = OWNS.matcher(line);
        if (c.find()) return "claims " + c.group();
        if (IS_USER.matcher(line).find() || to == USER && ASKS_USER.matcher(line).find()) return "roles";
        if (Pattern.compile("我的\\s*(?!Neuro|Evil|Tutel|AI)[A-Za-z]").matcher(line).find()) return "claims a name";
        if (Pattern.compile("([^哈嘿呵嗚啊喔欸耶呀啦～~.…。！!？?])\\1\\1").matcher(line).find()) return "stutters";
        if (to == USER && ALL_MINE.matcher(line).find()) return "claims it all";
        if (Pattern.compile("(?!主人\\|主人)(" + HAN + "{2,}).{0,1}\\1").matcher(line.replaceAll("[，,、。！!？?～~ ]", "|")).find()) return "stutters";
        if ((to == USER || to == CHAT) && Pattern.compile(START + "(?:" + other + "|姊姊?|妹妹?)[，,！!、：:]").matcher(line).find()) return "wrong one";
        if (to == CHAT && Pattern.compile("[，,]\\s*(?:" + other + "|姊姊|妹妹)[。！!～~]*$").matcher(line).find()) return "wrong one";      // 「我好喜歡你啊，Neuro。」 to the user
        if (to == SELF && line.indexOf('妳') >= 0) return "wrong one";
        if (to == CHAT) {                                              // 「我好無聊」 -> 「我好無聊」, 「我正在看動畫」 -> 「我正在看……」
            for (int i = said.indexOf('我'); i >= 0; i = said.indexOf('我', i + 1)) if (i + 4 <= said.length() && han(said.substring(i, i + 4)) == 4 && line.contains(said.substring(i, i + 4))) return "takes it over";
            for (int i = said.indexOf('我', 2); i >= 0; i = said.indexOf('我', i + 1)) {              // 「你喜歡我嗎？」 -> 「誰喜歡我啊！」
                String v = said.substring(i - 2, i + 1);
                int j = han(v) == 3 ? line.indexOf(v) : -1;
                String x = j < 0 ? "你" : actor(line, j, "我", "你");
                if (x == null || x.equals("我")) return "mixes you and me";
            }
            if (said.contains("Neuro") && said.contains("Evil") && Pattern.compile("[他她]們").matcher(line).find()) return "forgets herself";
        }
        if (to != SISTER) return null;
        if (Pattern.compile(START + "(?:" + other + "[，,！!、：:\\s]*)?主人[，,！!、：:]|主人[，,]?[你妳]|[，,]\\s*主人[。！？!?～~]*$").matcher(line).find()) return "wrong one";
        String body = line.replaceFirst(START + other + "[，,！!、：:\\s]*", "");
        Set<Character> a = letters(body), same = new HashSet<Character>(a);
        if (a.size() < 2) return "says nothing";                       // 「Neuro，妳就是幹嘛？」
        same.retainAll(letters(said));
        if (same.size() >= 4 && same.size() > a.size() * 0.75 || echo(body, said) >= 6) return "parrot";
        if (toUser && FOR_USER.matcher(body).find()) return "answers for the user";
        if (Pattern.compile("(?<!叫|是|我)" + me).matcher(body).find()) return "calls herself";        // 「Evil昨天真的笑了，那只是我的錯覺」, says Evil
        if (Pattern.compile(START + "(?:那)?我其實").matcher(body).find()) return "answers for the other";
        for (char v : VERBS.toCharArray()) {                          // 「Evil昨天對Neuro笑了」 -> 「妳上次對我笑的時候」
            int i = said.indexOf(v), j = body.indexOf(v);
            if (i < 0 || j < 0) continue;
            String x = actor(said, i, null, null), y = actor(body, j, me, other);
            if (one(x) && one(y) && !x.equals(y)) return "mixes up " + v + ": " + x + " / " + y;
        }
        for (int j = 0; j + 1 < body.length(); j++) {                  // who does it in what was said, and who in the answer?
            String two = body.substring(j, j + 2);
            if (!two.matches(HAN + "{2}") || two.contains("主") || FUNCTION.matcher(two).find()) continue;
            int i = said.indexOf(two);
            if (i < 0) continue;
            String x = actor(said, i, null, null), y = actor(body, j, me, other);
            if (x == null) x = toUser ? "主人" : other;                // 「看影片看到忘記我？」: the user, of course
            if (one(x) && one(y) && !x.equals(y)) return "mixes up " + two + ": " + x + " / " + y;
        }
        return null;
    }

    /** Length of the longest piece that is in both. */
    private static int echo(String a, String b) {
        int most = 0;
        for (int i = 0; i < a.length(); i++) while (i + most < a.length() && b.contains(a.substring(i, i + most + 1))) most++;
        return most;
    }

    /** Makes it plain who is spoken to: 「妳」 for the sister, 「你」 for the user, and the name where nothing else tells. */
    static String tidy(String line, String set, int to) {
        if (line == null) return null;
        line = Intent.names(line);
        if (to == SISTER) {
            if (!line.contains("主人，你") && !line.contains("主人你")) line = line.replace('你', '妳');
            return line.contains(sister(set)) ? line : sister(set) + "，" + line;
        }
        if (to == USER || to == CHAT) line = line.replace("妳們", "你們").replace('妳', '你');
        return to != USER || toUser(line) ? line : "主人，" + line;
    }
}
