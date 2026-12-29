package com.group_finity.mascot.neuro;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What they call the user (setting "Address"): master (the one the lines are written with), swarm, boss, human, or a word of the user's own (setting "AddressOwn").
 * Inside the program, in the lines and for the small model it is always 「主人」; it is changed only at the very end, in what is shown and spoken (see Lang.shown, under, spoken).
 */
final class Address {
    private Address() {}
    static final String[] KEYS = {"master", "swarm", "boss", "human", "own"};
    static final String[] NAMES = {"主人", "蜂群", "老大", "人類", "自訂"};
    static final int MOST = 16;

    /** zh, en (in a sentence), en (to call somebody), ja Neuro, ja Evil, ko Neuro, ko Evil, tr (in a sentence), tr (to call somebody). */
    private static final String[][] WORDS = {
        {"主人", "our human", "human", "ご主人さま", "ご主人", "주인님", "주인", "insanımız", "insan"},
        {"蜂群", "the swarm", "swarm", "スウォーム", "スウォーム", "스웜", "스웜", "sürü", "sürü"},
        {"老大", "the boss", "boss", "ボス", "ボス", "보스", "보스", "patron", "patron"},
        {"人類", "our human", "human", "人間さん", "人間", "인간님", "인간", "insanımız", "insan"}};

    static String own() { String s = clean(NeuroCfg.get("AddressOwn")); return s; }
    static String clean(String s) { s = s == null ? "" : s.replaceAll("[\\p{Cntrl}{}「」『』\"<>|\\\\]", "").trim(); return s.length() > MOST ? s.substring(0, MOST).trim() : s; }
    /** 0..3, or 4 with a word of the user's own; that one empty: 0. */
    static int which() {
        int i = Arrays.asList(KEYS).indexOf(NeuroCfg.get("Address"));
        return i < 0 || i == 4 && own().isEmpty() ? 0 : i;
    }

    private static final Pattern ZH = Pattern.compile("主人(?![公翁])"), JA = Pattern.compile("ご主人(さま|様)?"),
        EN_OUR = Pattern.compile("\\b([Oo])ur human\\b"),
        EN_CALL = Pattern.compile("(^|[,.!?…\"] ?|\\b(?:[Hh]ey|[Oo]kay|[Oo]h|[Hh]i|[Hh]ello|[Mm]orning|[Nn]ight) )([Hh])uman(?=[,.!?…]|$)"),
        TR_OUR = Pattern.compile("\\b([İi])nsanımız\\b"),
        TR_CALL = Pattern.compile("(^|[,.!?…\"] ?|\\b(?:[Hh]ey|[Tt]amam|[Oo]h|[Ss]elam|[Mm]erhaba|[Gg]ünaydın) )([İi])nsan(?=[,.!?…]|$)"),
        KO = Pattern.compile("주인(님)?(이랑|이야|이라|이여|이나|이|은|을|과|아|으로)?(?![가-힣])|주인(님)?(?!공)");

    /** {@code s} in {@code lang}, with the word the user has chosen. */
    static String in(String s, String lang) { return s == null ? null : in(s, lang, which(), own()); }

    static String in(String s, String lang, int which, String own) {
        if (which == 0) return s;
        boolean mine = which == 4;
        String[] w = mine ? null : WORDS[which];
        if (lang.startsWith("zh")) {
            String to = mine ? own : w[0];
            return put(ZH, lang.equals("zh-CN") ? mine ? own : T2S.convert(to) : to, s);
        }
        if (lang.equals("en")) {
            s = put(EN_CALL, m -> m.group(1) + (mine ? own : big(w[2], m.group(2).equals("H"))), s);
            return put(EN_OUR, m -> mine ? own : big(w[1], m.group(1).equals("O")), s);
        }
        if (lang.equals("tr")) {
            s = put(TR_CALL, m -> m.group(1) + (mine ? own : big(w[8], m.group(2).equals("İ"))), s);
            return put(TR_OUR, m -> mine ? own : big(w[7], m.group(1).equals("İ")), s);
        }
        if (lang.equals("ja")) return put(JA, m -> mine ? own : m.group(1) != null ? w[3] : w[4], s);
        if (lang.equals("ko")) return put(KO, m -> { String to = mine ? own : m.group(1) != null || m.group(3) != null ? w[5] : w[6]; return to + particle(to, m.group(2)); }, s);
        return s;
    }

    private static String big(String s, boolean big) { return big ? Character.toUpperCase(s.charAt(0)) + s.substring(1) : s; }
    private static String put(Pattern p, String to, String s) { return p.matcher(s).replaceAll(Matcher.quoteReplacement(to)); }
    private static String put(Pattern p, java.util.function.Function<Matcher, String> to, String s) {
        Matcher m = p.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, Matcher.quoteReplacement(to.apply(m)));
        return m.appendTail(b).toString();
    }

    private static final List<String> CLOSED = Arrays.asList("이랑", "이야", "이라", "이여", "이나", "이", "은", "을", "과", "아", "으로"), OPEN = Arrays.asList("랑", "야", "라", "여", "나", "가", "는", "를", "와", "야", "로");
    /** 주인은, but 보스는: the little words change after a syllable without a consonant at its end. */
    private static String particle(String word, String p) {
        if (p == null) return "";
        char c = word.charAt(word.length() - 1);
        boolean closed = c >= 0xac00 && c <= 0xd7a3 ? (c - 0xac00) % 28 != 0 : "lmnLMN013678".indexOf(c) >= 0;
        return closed ? p : OPEN.get(CLOSED.indexOf(p));
    }

    /** The voice reads English and Chinese only: an own word it cannot read in that language is left out, there it stays the word of the recording. */
    static boolean speakable(String voice) { return which() != 4 || (voice.equals("en") ? own().matches("[\\x20-\\x7e]+") : !own().matches(".*[\\u3041-\\u30ff\\uac00-\\ud7a3].*")); }

    /** 「叫我老大」: one of the words in the list, or null. */
    static String known(String said) {
        String s = S2T.convert(said).trim().toLowerCase(java.util.Locale.ROOT).replaceAll("^(?:the|your|my|our) ", "");
        for (int i = 0; i < 4; i++) if (s.equals(NAMES[i]) || s.equals(WORDS[i][2]) || s.equals(WORDS[i][3]) || s.equals(WORDS[i][4]) || s.equals(WORDS[i][5]) || s.equals(WORDS[i][6]) || s.equals(WORDS[i][8]) || i == 0 && s.equals("master")) return KEYS[i];
        return null;
    }

    /** A name the user gave, in {@code lang}: 「老大」 is "Boss" in an English line. A name of the user's own stays as it is. */
    static String called(String name, String lang) {
        String k = known(name);
        if (k == null) return name;
        String[] w = WORDS[Arrays.asList(KEYS).indexOf(k)];
        return lang.startsWith("zh") ? lang.equals("zh-CN") ? T2S.convert(w[0]) : w[0] : lang.equals("ja") ? w[3] : lang.equals("ko") ? w[5] : lang.equals("tr") ? big(w[8], true) : big(w[2], true);
    }
}
