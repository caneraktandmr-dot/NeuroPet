package com.group_finity.mascot.neuro;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * When something is to happen, in the words of the five languages: 「30 分鐘後」, 「明天早上七點半」, 「每小時」, "in half an hour", "at 3:30 pm", 「30分後」, 「明日の朝7時」, "내일 아침 7시에".
 * Only finds and reckons; what is to happen then is the business of Reminders.
 */
final class When {
    /** The moment (0 when there is none, see {@link #past} and {@link #open}). */
    long due = 0;
    /** How it comes again: "" never, "s1800" every 1800 seconds, "d" every day, "w" every week, "wd" on workdays. */
    String every = "";
    /** Said as a length of time: how long it is (ms), else 0. */
    long length = 0;
    /** The length was said without "in" or "after": 「10 分鐘」. That only means something next to 「叫我」 or 「計時」. */
    boolean bare = false;
    /** That moment is over already (「今天早上八點」 in the afternoon). */
    boolean past = false;
    /** A day, but nothing that tells the hour: 「今天」. */
    boolean open = false;
    /** The sentence without it, and where it stood. */
    String rest = "";
    int from = 0, to = 0;

    private When() {}

    // ------------------------------------------------------------ the pieces

    private static final int DAWN = 1, MORNING = 2, NOON = 3, AFTERNOON = 4, EVENING = 5, NIGHT = 6;
    /** The hour that is meant when only the time of day is said. */
    private static final int[] USUAL = {9, 5, 8, 12, 15, 20, 0};
    private static final int NO_DAY = 0, OFFSET = 1, WEEKDAY = 2, DATE = 3, MONTH_DAY = 4;
    private static final int ONCE = 0, INTERVAL = 1, DAILY = 2, WEEKLY = 3, WORKDAYS = 4;

    /** What the pieces say together. */
    private static final class Spec {
        long length = -1; int months = 0, days = 0; boolean bare = false;
        int every = ONCE;
        int day = NO_DAY, a = 0, b = -1;                               // OFFSET a days | WEEKDAY a (1 = Monday), b = weeks from now, -1 the next one | DATE month a, day b | MONTH_DAY a
        int part = 0, h = -1, min = 0; boolean exact = false;          // exact: no doubt about morning or evening
    }

    private interface Reader { boolean read(Matcher m, Spec s, boolean timer); }
    private static final class Rule {
        final char kind; final Pattern p; final Reader r;
        Rule(char kind, String re, Reader r) { this.kind = kind; p = Pattern.compile(re); this.r = r; }
    }
    private static final class Piece {
        final int from, to; final char kind; final Rule rule; final Matcher m;
        Piece(Rule r, Matcher m) { rule = r; kind = r.kind; this.m = m; from = m.start(); to = m.end(); }
    }

    private static String g(Matcher m, String name) { try { return m.group(name); } catch (IllegalArgumentException e) { return null; } }

    // ------------------------------------------------------------ numbers

    private static final Map<String, Integer> WORDS = new HashMap<String, Integer>();
    private static void words(String all) { for (String x : all.split(" ")) { int k = x.indexOf('='); WORDS.put(x.substring(0, k).replace('_', ' '), Integer.parseInt(x.substring(k + 1))); } }
    static {
        words("a=1 an=1 one=1 two=2 three=3 four=4 five=5 six=6 seven=7 eight=8 nine=9 ten=10 eleven=11 twelve=12 fifteen=15 twenty=20 thirty=30 forty=40 fifty=50 sixty=60 ninety=90 a_couple_of=2 a_couple=2 a_few=3 twenty-five=25 twenty_five=25 forty-five=45 forty_five=45");
        words("bir=1 iki=2 üç=3 dört=4 beş=5 altı=6 yedi=7 sekiz=8 dokuz=9 on=10 yirmi=20 otuz=30 kırk=40 elli=50 altmış=60");
        words("한=1 두=2 세=3 네=4 다섯=5 여섯=6 일곱=7 여덟=8 아홉=9 열=10 열한=11 열두=12 열다섯=15 스무=20");
    }
    /** -1 when it is no number. */
    static double number(String t) {
        if (t == null) return -1;
        t = t.trim();
        try { return Double.parseDouble(t); } catch (NumberFormatException e) { }
        Integer w = WORDS.get(t.replaceAll("\\s+", " "));
        if (w != null) return w;
        String d = "零一二三四五六七八九";
        double v = 0, cur = -1;
        for (char c : t.toCharArray()) {
            int ko = "영일이삼사오육칠팔구".indexOf(c);
            if (c == '兩') cur = 2;
            else if (ko >= 0) cur = ko;
            else if (c == '百') { v += (cur < 0 ? 1 : cur) * 100; cur = -1; }
            else if (c == '十' || c == '십') { v += (cur <= 0 ? 1 : cur) * 10; cur = -1; }
            else if (d.indexOf(c) >= 0) cur = d.indexOf(c);
            else return -1;
        }
        return v + Math.max(0, cur);
    }

    private static final long SEC = 1000, MIN = 60 * SEC, HOUR = 60 * MIN;

    /** Reads a length: n, half and the unit, then n2 and its unit. */
    private static boolean length(Spec s, double n, boolean half, String unit, double n2, String unit2) {
        if (n < 0 && !half) n = 1;
        double v = Math.max(0, n) + (half ? 0.5 : 0);
        char u = unit(unit);
        if (u == 'M') { s.length = 0; s.months = (int) v; if (s.months < 1) { s.months = 0; s.days = 15; } return true; }
        if (u == 'd' || u == 'w') { if (v != Math.floor(v)) { s.length = (long) (v * (u == 'd' ? 24 : 168) * HOUR); return true; } s.length = 0; s.days = (int) v * (u == 'w' ? 7 : 1); return s.days > 0; }
        s.length = (long) (v * (u == 'h' ? HOUR : u == 'm' ? MIN : SEC));
        if (n2 > 0) s.length += (long) (n2 * (unit(unit2) == 's' ? SEC : MIN));
        return s.length > 0 && s.length < 400L * 24 * HOUR;
    }
    private static char unit(String u) {
        if (u == null) return 'm';
        u = u.trim();
        if (u.matches("小時|鐘頭|小時鐘|h|hr|hrs|hours?|時間|시간|saat|sa")) return 'h';
        if (u.matches("秒鐘?|s|secs?|seconds?|초|saniye|sn")) return 's';
        if (u.matches("天|日|days?|일|gün")) return 'd';
        if (u.matches("週|星期|禮拜|weeks?|週間|주|주일|hafta")) return 'w';
        if (u.matches("個?月|months?|[かヶケカ]月|달|개월|ay")) return 'M';
        return 'm';
    }

    private static boolean time(Spec s, String h, String min, boolean exact) {
        double x = number(h), y = min == null ? 0 : number(min);
        if (x < 0 || x > 24 || y < 0 || y > 59) return false;
        s.h = (int) x; s.min = (int) y;
        s.exact |= exact || x > 12 || x == 0 || h.matches("0\\d");
        return true;
    }
    private static boolean day(Spec s, int kind, int a, int b) {
        if (kind == DATE && (a < 1 || a > 12 || b < 1 || b > 31) || kind == MONTH_DAY && (a < 1 || a > 31)) return false;
        s.day = kind; s.a = a; s.b = b;
        return true;
    }
    private static boolean part(Spec s, int part) { s.part = part; return true; }
    private static boolean every(Spec s, int every) { s.every = every; return true; }

    // ------------------------------------------------------------ Chinese (Taiwan's characters, see S2T)

    private static final String N = "(?:\\d+(?:\\.\\d+)?|[零一二兩三四五六七八九十百]+)", ZH_WEEK = "(?:週|星期|禮拜)", ZH_DAYS = "一二三四五六日";
    private static int zhDay(String c) { return c.equals("天") ? 7 : ZH_DAYS.indexOf(c) + 1; }
    private static int zhPart(String p) {
        return p.matches("凌晨") ? DAWN : p.matches("清晨|一大早|大清早|一早|早上|早晨|上午|早") ? MORNING : p.matches("中午|正午") ? NOON : p.matches("下午|午後") ? AFTERNOON : p.matches("半夜|午夜|夜裡|深夜") ? NIGHT : EVENING;
    }
    private static final List<Rule> ZH = Arrays.asList(
        new Rule('E', "每(?:隔|過)?\\s*(?:(?<n>" + N + ")\\s*個?\\s*(?<h1>半)?|(?<h0>半)\\s*個?|個)?\\s*(?<u>小時|鐘頭|分鐘|分|秒鐘|秒)\\s*(?<h2>半)?(?!後)",
            (m, s, t) -> every(s, INTERVAL) && length(s, g(m, "h0") != null ? 0 : number(g(m, "n")), g(m, "h0") != null || g(m, "h1") != null || g(m, "h2") != null, g(m, "u"), 0, null)),
        new Rule('R', "每(?:天|日|一天|個(?=早上|晚上|上午|下午|中午|傍晚|凌晨)|(?=早上|晚上|上午|下午|中午|傍晚|凌晨))|天天|每(?<p>早|晚)(?!上)", (m, s, t) -> { if (g(m, "p") != null) part(s, zhPart(g(m, "p"))); return every(s, DAILY); }),
        new Rule('R', "每個?" + ZH_WEEK + "(?<w>[一二三四五六日天])", (m, s, t) -> day(s, WEEKDAY, zhDay(g(m, "w")), -1) && every(s, WEEKLY)),
        new Rule('R', "每?個?(?:平日|工作日|工作天|上班日)|" + ZH_WEEK + "一(?:到|至|~|-)" + ZH_WEEK + "?五", (m, s, t) -> every(s, WORKDAYS)),
        new Rule('L', "(?:(?<=了\\s?)(?<done>))?(?:(?<b>(?:再|先)?(?:過|等|隔)了?)\\s*)?(?:(?<n>" + N + ")\\s*個?\\s*(?<h1>半)?\\s*(?<u>小時|鐘頭|分鐘|分|秒鐘|秒|天|週|星期|禮拜|月)\\s*(?<h2>半)?(?:\\s*(?:又|零|再|加|和)?\\s*(?<n2>" + N + ")\\s*(?<u2>分鐘|分|秒鐘|秒))?"
            + "|(?<h0>半)\\s*個?\\s*(?<u0>小時|鐘頭|分鐘|天|月)|(?<q>[一三])\\s*刻鐘)\\s*(?<a>之後|以後|過後|後|以內|之內|內)?", (m, s, t) -> {
            boolean after = g(m, "b") != null || g(m, "a") != null;
            if (!after && g(m, "done") != null) return false;                                                                                      // 「跑了 30 分鐘」
            String u = g(m, "u"), q = g(m, "q");
            if (!after && u != null && (u.equals("分") && !t && !g(m, "n").matches("\\d.*") || u.matches("天|週|星期|禮拜|月"))) return false;      // 「十分重要」, 「三天」
            s.bare = !after;
            if (q != null) return length(s, q.equals("一") ? 15 : 45, false, "分", 0, null);
            return g(m, "h0") != null ? length(s, 0, true, g(m, "u0"), 0, null) : length(s, number(g(m, "n")), g(m, "h1") != null || g(m, "h2") != null, u, number(g(m, "n2")), g(m, "u2"));
        }),
        new Rule('D', "(?<w>今天|今日|今晚|今夜|今早|明天|明日|明早|明晨|明晚|大後天|後天)|(?<!上|上個)(?<k>這|下下|下)?個?" + ZH_WEEK + "(?<d>[一二三四五六日天])|(?<mo>" + N + ")\\s*月\\s*(?<md>" + N + ")\\s*[日號]?|(?<m2>\\d{1,2})/(?<d2>\\d{1,2})(?!\\d)|(?<only>" + N + ")\\s*號|(?<nw>下)個?" + ZH_WEEK, (m, s, t) -> {
            String w = g(m, "w"), d = g(m, "d"), k = g(m, "k");
            if (w != null) {
                if (w.endsWith("晚") || w.endsWith("夜")) part(s, EVENING); else if (w.endsWith("早") || w.endsWith("晨")) part(s, MORNING);
                return day(s, OFFSET, w.startsWith("今") ? 0 : w.startsWith("明") ? 1 : w.startsWith("大") ? 3 : 2, 0);
            }
            if (d != null) return day(s, WEEKDAY, zhDay(d), k == null ? -1 : k.equals("這") ? 0 : k.length());
            if (g(m, "mo") != null) return day(s, DATE, (int) number(g(m, "mo")), (int) number(g(m, "md")));
            if (g(m, "m2") != null) return day(s, DATE, (int) number(g(m, "m2")), (int) number(g(m, "d2")));
            return g(m, "nw") != null ? day(s, OFFSET, 7, 0) : day(s, MONTH_DAY, (int) number(g(m, "only")), 0);
        }),
        new Rule('P', "凌晨|清晨|一大早|大清早|(?<![週期拜])一早|早上|早晨|上午|中午|正午|下午|午後|傍晚|黃昏|晚上|晚間|夜晚|夜裡|深夜|半夜|午夜", (m, s, t) -> part(s, zhPart(m.group()))),
        new Rule('T', "(?<h>\\d{1,2}):(?<mi>\\d{2})(?!\\d)|(?<n>\\d{1,2}|(?<![早快慢多少有大小好差高低近遠再])(?<!(?<![今明每])晚)一|[二兩三四五六七八九]|二?十[一二三四五六七八九]?)\\s*點(?![心名菜餐子頭擊讚數滴]|開(?![會始門播車幕賽工學盤張庭獎飯]))(?!(?<=(?<!十)一點)[都也兒])\\s*(?:(?<half>半)|(?<q>[一三])\\s*刻|(?<m1>\\d{2}|[二三四五]?十[一二三四五六七八九]?|零[一二三四五六七八九])(?!\\s*[個人位])\\s*分?(?!鐘)|(?<m2>" + N + ")\\s*分(?!鐘)|整|鐘)?",
            (m, s, t) -> g(m, "h") != null ? time(s, g(m, "h"), g(m, "mi"), false) : time(s, g(m, "n"), g(m, "half") != null ? "30" : g(m, "q") != null ? g(m, "q").equals("一") ? "15" : "45" : g(m, "m1") != null ? g(m, "m1") : g(m, "m2"), false)));

    // ------------------------------------------------------------ English

    private static final String EN_N = "(?:\\d+(?:\\.\\d+)?|a couple of|a couple|a few|an?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty(?:[- ]five)?|thirty|forty(?:[- ]five)?|fifty|sixty|ninety)",
        EN_U = "(?:hours?|hrs?|minutes?|mins?|seconds?|secs?|days?|weeks?|months?|(?<=\\d)\\s?[hms])", EN_H = "(?:\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)",
        EN_DAY = "(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)", EN_MONTH = "(?:january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec)",
        AM = "(?<ap>a\\.?m\\.?|p\\.?m\\.?|o'?clock)";
    private static int enDay(String d) { return Arrays.asList("mon", "tue", "wed", "thu", "fri", "sat", "sun").indexOf(d.substring(0, 3)) + 1; }
    private static int enMonth(String m) { return Arrays.asList("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(m.substring(0, 3)) + 1; }
    private static int enPart(String p) { return p.equals("morning") ? MORNING : p.equals("afternoon") ? AFTERNOON : EVENING; }
    private static boolean enTime(Spec s, String h, String min, String ap) {
        if (!time(s, h, min, false)) return false;
        ap = ap == null ? "" : ap.replace(".", "");
        if (ap.equals("am") || ap.equals("pm")) { if (s.h > 12) return true; s.h = s.h % 12 + (ap.equals("pm") ? 12 : 0); s.exact = true; }
        return true;
    }
    private static final List<Rule> EN = Arrays.asList(
        new Rule('E', "\\b(?:every|each)\\s+(?:(?<half>half(?:[- ]an?)?[- ]hour)|(?<n>" + EN_N + ")?\\s*(?<h1>and a half\\s+)?(?<u>hours?|hrs?|minutes?|mins?|seconds?|secs?))\\b|\\b(?<hr>hourly|once an hour)\\b",
            (m, s, t) -> every(s, INTERVAL) && (g(m, "half") != null ? length(s, 0, true, "hour", 0, null) : g(m, "hr") != null ? length(s, 1, false, "hour", 0, null) : length(s, number(g(m, "n")), g(m, "h1") != null, g(m, "u"), 0, null))),
        new Rule('R', "\\b(?:(?:every|each)\\s+(?<p>morning|afternoon|evening|night)|every\\s?day|each day|daily)\\b", (m, s, t) -> { if (g(m, "p") != null) part(s, enPart(g(m, "p"))); return every(s, DAILY); }),
        new Rule('R', "\\bevery\\s+(?<d>" + EN_DAY + "|mon|tue|wed|thu|fri|sat|sun)\\b", (m, s, t) -> day(s, WEEKDAY, enDay(g(m, "d")), -1) && every(s, WEEKLY)),
        new Rule('R', "\\b(?:(?:every|each)\\s+(?:weekday|workday)|(?:on\\s+)?(?:weekdays|workdays))\\b", (m, s, t) -> every(s, WORKDAYS)),
        new Rule('L', "\\b(?:(?<b>in|after|within|another)\\s+|for\\s+)?(?:about\\s+|around\\s+|exactly\\s+|another\\s+)?(?:(?<h0>half an?|a half|half)\\s+(?<u0>hour|minute|day)|(?<q>a quarter of an|quarter of an)\\s+hour|(?<n>" + EN_N + ")\\s*[- ]?(?:(?:more|other)\\s+)?(?<h1>and a half\\s+)?(?<u>" + EN_U + ")(?![a-z])(?<h2>\\s+and a half)?(?:\\s*(?:and\\s+)?(?<n2>" + EN_N + ")\\s*(?<u2>minutes?|mins?|seconds?|secs?|(?<=\\d)\\s?[ms])(?![a-z]))?)(?<a>\\s+(?:from now|later))?"
            + "|\\bin\\s+(?<only>\\d{1,3})(?=\\s*(?:$|[.,!?]|to\\b|please|pls))", (m, s, t) -> {
            s.bare = g(m, "b") == null && g(m, "a") == null && g(m, "only") == null;
            String u = g(m, "u");
            if (g(m, "only") != null) return length(s, number(g(m, "only")), false, "minutes", 0, null);
            if (s.bare && u != null && u.matches("(?:days?|weeks?|months?)")) return false;
            if (g(m, "q") != null) return length(s, 15, false, "minutes", 0, null);
            return g(m, "h0") != null ? length(s, 0, true, g(m, "u0"), 0, null) : length(s, number(g(m, "n")), g(m, "h1") != null || g(m, "h2") != null, u, number(g(m, "n2")), g(m, "u2"));
        }),
        new Rule('D', "\\bthe day after tomorrow\\b|\\b(?<w>today|tonight|tomorrow|tmrw|tmr|tomorow)\\b|\\b(?:(?<k>next|this(?: coming)?|on)\\s+)?(?<d>" + EN_DAY + ")\\b|\\b(?<k2>next|this|on)\\s+(?<ds>mon|tue|wed|thu|fri|sat|sun)\\b|\\b(?:on\\s+)?(?<mo>" + EN_MONTH + ")\\.?\\s+(?:the\\s+)?(?<md>\\d{1,2})(?:st|nd|rd|th)?\\b|\\b(?:on\\s+)?(?:the\\s+)?(?<md2>\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?(?<mo2>" + EN_MONTH + ")\\b"
            + "|\\b(?:on\\s+)?(?<m2>\\d{1,2})/(?<d2>\\d{1,2})\\b|\\bon\\s+the\\s+(?<only>\\d{1,2})(?:st|nd|rd|th)\\b|\\b(?<nw>next week)\\b", (m, s, t) -> {
            String w = g(m, "w"), d = g(m, "d") != null ? g(m, "d") : g(m, "ds"), k = g(m, "k") != null ? g(m, "k") : g(m, "k2");
            if (w != null) { if (w.equals("tonight")) part(s, EVENING); return day(s, OFFSET, w.startsWith("to") && !w.startsWith("tom") ? 0 : 1, 0); }
            if (d != null) return day(s, WEEKDAY, enDay(d), k == null || k.equals("on") ? -1 : k.startsWith("this") ? 0 : 1);
            if (g(m, "mo") != null) return day(s, DATE, enMonth(g(m, "mo")), (int) number(g(m, "md")));
            if (g(m, "mo2") != null) return day(s, DATE, enMonth(g(m, "mo2")), (int) number(g(m, "md2")));
            if (g(m, "m2") != null) return day(s, DATE, (int) number(g(m, "m2")), (int) number(g(m, "d2")));
            if (g(m, "only") != null) return day(s, MONTH_DAY, (int) number(g(m, "only")), 0);
            return day(s, OFFSET, g(m, "nw") != null ? 7 : 2, 0);
        }),
        new Rule('T', "\\b(?:at\\s+)?(?:(?<noon>noon|midday)|(?<mid>midnight))\\b|\\b(?:at\\s+)?half past (?<hp>" + EN_H + ")\\b(?:\\s*" + AM.replace("ap", "ap1") + ")?|\\b(?:at\\s+)?(?:a\\s+)?quarter (?<qt>past|after|to) (?<qh>" + EN_H + ")\\b(?:\\s*" + AM.replace("ap", "ap2") + ")?"
            + "|(?:\\b(?:at|by|around|for|until|till)\\s+|@\\s*)(?<h>" + EN_H + ")(?::(?<mi>\\d{2})|\\s+(?<mw>fifteen|thirty|forty[- ]five))?(?:\\s*" + AM + ")?(?![\\w:/%]|\\s*(?:" + EN_U + "|people|times|of us)\\b)"
            + "|(?<![\\w:/])(?<h3>\\d{1,2}):(?<m3>\\d{2})(?:\\s*" + AM.replace("ap", "ap3") + ")?(?!\\w)|(?<![\\w:/])(?<h4>" + EN_H + ")\\s*" + AM.replace("ap", "ap4") + "(?!\\w)", (m, s, t) -> {
            if (g(m, "noon") != null) return enTime(s, "12", null, "pm");
            if (g(m, "mid") != null) { s.part = NIGHT; return time(s, "12", null, false); }
            if (g(m, "hp") != null) return enTime(s, g(m, "hp"), "30", g(m, "ap1"));
            if (g(m, "qh") != null) { double h = number(g(m, "qh")); return g(m, "qt").equals("to") ? enTime(s, "" + (h == 1 ? 12 : (int) h - 1), "45", g(m, "ap2")) : enTime(s, "" + (int) h, "15", g(m, "ap2")); }
            if (g(m, "h") != null) return enTime(s, g(m, "h"), g(m, "mi") != null ? g(m, "mi") : g(m, "mw"), g(m, "ap"));
            return g(m, "h3") != null ? enTime(s, g(m, "h3"), g(m, "m3"), g(m, "ap3")) : enTime(s, g(m, "h4"), null, g(m, "ap4"));
        }),
        new Rule('P', "\\b(?:(?:early\\s+)?(?:in the|this)\\s+)?(?:early\\s+)?(?<p>morning|afternoon|evening|night)\\b|\\bat night\\b", (m, s, t) -> part(s, enPart(g(m, "p") == null ? "night" : g(m, "p")))));

    // ------------------------------------------------------------ Japanese

    private static final String JA_N = "(?:\\d+(?:\\.\\d+)?|[一二三四五六七八九十百]+)", JA_DAYS = "月火水木金土日";
    private static int jaPart(String p) { return p.matches("未明") ? DAWN : p.matches("早朝|朝|午前|今朝|明朝") ? MORNING : p.matches("お?昼|正午") ? NOON : p.matches("午後") ? AFTERNOON : p.matches("夜中|深夜|真夜中") ? NIGHT : EVENING; }
    private static final List<Rule> JA = Arrays.asList(
        new Rule('E', "(?<n>" + JA_N + ")\\s*(?<u>時間|分|秒)(?<h>半)?\\s*(?:ごと|おき|毎|間隔)(?:に|で)?|(?<hr>毎時間?|(?:1|一)時間に(?:1|一)(?:回|度))(?:に)?", (m, s, t) -> every(s, INTERVAL) && (g(m, "hr") != null ? length(s, 1, false, "時間", 0, null) : length(s, number(g(m, "n")), g(m, "h") != null, g(m, "u"), 0, null))),
        new Rule('R', "毎日(?:の)?|(?<p>毎朝|毎晩|毎夜)(?:の)?", (m, s, t) -> { if (g(m, "p") != null) part(s, g(m, "p").equals("毎朝") ? MORNING : EVENING); return every(s, DAILY); }),
        new Rule('R', "毎週(?:の)?(?<d>[" + JA_DAYS + "])曜日?(?:の)?", (m, s, t) -> day(s, WEEKDAY, JA_DAYS.indexOf(g(m, "d")) + 1, -1) && every(s, WEEKLY)),
        new Rule('R', "平日(?:は|に|の)?", (m, s, t) -> every(s, WORKDAYS)),
        new Rule('L', "(?<b>あと|今から|いまから|もう)?\\s*(?:(?<n>" + JA_N + ")\\s*時間(?<h1>半)?(?:と?\\s*(?<n2>" + JA_N + ")\\s*分)?|(?<n3>" + JA_N + ")\\s*(?<u3>分|秒|日|週間|[かヶケカ]月)(?<h3>半)?間?|(?<h0>半時間|半日))\\s*(?<a>後|たったら|経ったら|したら|くらいしたら|ぐらいしたら|過ぎたら)?(?:くらい|ぐらい)?(?:に|には)?", (m, s, t) -> {
            String u = g(m, "u3");
            s.bare = g(m, "a") == null;
            if (s.bare && u != null && u.matches("日|週間|[かヶケカ]月")) return false;
            if (g(m, "h0") != null) return length(s, 0, true, g(m, "h0").equals("半日") ? "日" : "時間", 0, null);
            return u != null ? length(s, number(g(m, "n3")), g(m, "h3") != null, u, 0, null) : length(s, number(g(m, "n")), g(m, "h1") != null, "時間", number(g(m, "n2")), "分");
        }),
        new Rule('D', "(?<w>今日|本日|今夜|今晩|今朝|明日|あした|あす|明朝|明晩|明後日|あさって|しあさって)(?:の|は|に)?|(?<k>今週|来週|再来週|次)?の?(?<d>[" + JA_DAYS + "])曜日?(?:の|に)?|(?<mo>" + JA_N + ")月(?<md>" + JA_N + ")日(?:の|に)?|(?<m2>\\d{1,2})/(?<d2>\\d{1,2})(?:の|に)?|(?<nw>来週)(?:の|に)?|(?<only>" + JA_N + ")日(?!間|後)(?:の|に)?", (m, s, t) -> {
            String w = g(m, "w"), k = g(m, "k");
            if (w != null) {
                if (w.matches("今夜|今晩|明晩")) part(s, EVENING); else if (w.endsWith("朝")) part(s, MORNING);
                return day(s, OFFSET, w.matches("今日|本日|今夜|今晩|今朝") ? 0 : w.matches("明後日|あさって") ? 2 : w.equals("しあさって") ? 3 : 1, 0);
            }
            if (g(m, "d") != null) return day(s, WEEKDAY, JA_DAYS.indexOf(g(m, "d")) + 1, k == null || k.equals("次") ? -1 : k.equals("今週") ? 0 : k.equals("来週") ? 1 : 2);
            if (g(m, "mo") != null) return day(s, DATE, (int) number(g(m, "mo")), (int) number(g(m, "md")));
            if (g(m, "m2") != null) return day(s, DATE, (int) number(g(m, "m2")), (int) number(g(m, "d2")));
            return g(m, "nw") != null ? day(s, OFFSET, 7, 0) : day(s, MONTH_DAY, (int) number(g(m, "only")), 0);
        }),
        new Rule('T', "(?:(?<n>" + JA_N + ")\\s*時(?!間)(?:\\s*(?<half>半)|\\s*(?<mi>" + JA_N + ")\\s*分)?|(?<h>\\d{1,2}):(?<m2>\\d{2}))(?:ちょうど|ごろ|頃|ぐらい|くらい)?(?:になったら|には|に)?", (m, s, t) -> g(m, "h") != null ? time(s, g(m, "h"), g(m, "m2"), false) : time(s, g(m, "n"), g(m, "half") != null ? "30" : g(m, "mi"), false)),
        new Rule('P', "(?<p>早朝|午前|午後|お?昼(?!寝|ご|休)|正午|夕方|真夜中|夜中|深夜|未明|朝(?!ご)|夜(?!ご)|晩(?!ご))(?:の|に|には)?", (m, s, t) -> part(s, jaPart(g(m, "p")))));

    // ------------------------------------------------------------ Korean

    private static final String KO_N = "(?:\\d+(?:\\.\\d+)?|열한|열두|열다섯|열|한|두|세|네|다섯|여섯|일곱|여덟|아홉|스무|[이삼사오육칠팔구]?십[일이삼사오육칠팔구]?|[일이삼사오육칠팔구](?=\\s*[분초]))", KO_DAYS = "월화수목금토일";
    private static int koPart(String p) { return p.matches("새벽") ? DAWN : p.matches("아침|오전") ? MORNING : p.matches("점심|정오|낮") ? NOON : p.matches("오후") ? AFTERNOON : p.matches("한밤중|자정") ? NIGHT : EVENING; }
    private static final List<Rule> KO = Arrays.asList(
        new Rule('E', "(?<n>" + KO_N + ")\\s*(?<u>시간|분|초)\\s*(?<h>반)?\\s*(?:마다|간격으로)|매\\s?시간(?:마다)?", (m, s, t) -> every(s, INTERVAL) && length(s, number(g(m, "n")), g(m, "h") != null, g(m, "u") == null ? "시간" : g(m, "u"), 0, null)),
        new Rule('R', "매주\\s*(?<d>[" + KO_DAYS + "])요일(?:에|마다)?", (m, s, t) -> day(s, WEEKDAY, KO_DAYS.indexOf(g(m, "d")) + 1, -1) && every(s, WEEKLY)),
        new Rule('R', "매일|날마다", (m, s, t) -> every(s, DAILY)),
        new Rule('R', "평일(?:마다|에는|에)?", (m, s, t) -> every(s, WORKDAYS)),
        new Rule('L', "(?<b>앞으로|지금부터)?\\s*(?:(?<n>" + KO_N + ")\\s*시간\\s*(?<h1>반)?(?:\\s*(?<n2>" + KO_N + ")\\s*분)?|(?<n3>" + KO_N + ")\\s*(?<u3>분|초|일|주일|주|달|개월)|(?<h0>반\\s*시간))\\s*(?<a>뒤|후|있다가|이따가|이따|지나면|지나서)?(?:에)?", (m, s, t) -> {
            String u = g(m, "u3");
            s.bare = g(m, "a") == null;
            if (s.bare && u != null && u.matches("일|주일|주|달|개월")) return false;
            if (g(m, "h0") != null) return length(s, 0, true, "시간", 0, null);
            return u != null ? length(s, number(g(m, "n3")), false, u, 0, null) : length(s, number(g(m, "n")), g(m, "h1") != null, "시간", number(g(m, "n2")), "분");
        }),
        new Rule('D', "(?<w>오늘\\s*밤|오늘\\s*저녁|오늘|내일|낼|모레|글피)(?:은|에)?|(?<k>이번\\s*주|다음\\s*주|다다음\\s*주)?\\s*(?<d>[" + KO_DAYS + "])요일(?:에)?|(?<mo>\\d{1,2})월\\s*(?<md>\\d{1,2})일(?:에)?|(?<m2>\\d{1,2})/(?<d2>\\d{1,2})(?:에)?|(?<nw>다음\\s*주)(?:에)?|(?<only>\\d{1,2})일에", (m, s, t) -> {
            String w = g(m, "w"), k = g(m, "k");
            if (w != null) { if (w.length() > 2 && w.startsWith("오늘")) part(s, EVENING); return day(s, OFFSET, w.startsWith("오늘") ? 0 : w.equals("모레") ? 2 : w.equals("글피") ? 3 : 1, 0); }
            if (g(m, "d") != null) return day(s, WEEKDAY, KO_DAYS.indexOf(g(m, "d")) + 1, k == null ? -1 : k.startsWith("이번") ? 0 : k.startsWith("다다음") ? 2 : 1);
            if (g(m, "mo") != null) return day(s, DATE, (int) number(g(m, "mo")), (int) number(g(m, "md")));
            if (g(m, "m2") != null) return day(s, DATE, (int) number(g(m, "m2")), (int) number(g(m, "d2")));
            return g(m, "nw") != null ? day(s, OFFSET, 7, 0) : day(s, MONTH_DAY, (int) number(g(m, "only")), 0);
        }),
        new Rule('T', "(?:(?<n>" + KO_N + ")\\s*시(?!간)\\s*(?:(?<half>반)|(?<mi>" + KO_N + ")\\s*분)?|(?<h>\\d{1,2}):(?<m2>\\d{2})|(?<noon>정오)|(?<mid>자정))(?:쯤|경)?(?:에는|에|까지)?", (m, s, t) -> {
            if (g(m, "noon") != null) { s.part = NOON; return time(s, "12", null, false); }
            if (g(m, "mid") != null) { s.part = NIGHT; return time(s, "12", null, false); }
            return g(m, "h") != null ? time(s, g(m, "h"), g(m, "m2"), false) : time(s, g(m, "n"), g(m, "half") != null ? "30" : g(m, "mi"), false);
        }),
        new Rule('P', "(?<p>새벽|아침(?!밥)|오전|점심(?!밥)|낮(?!잠)|오후|저녁(?!밥)|한밤중|밤)(?:에)?", (m, s, t) -> part(s, koPart(g(m, "p")))));

    // ------------------------------------------------------------ Turkish

    private static final String TR_N = "(?:\\d+(?:[.,]\\d+)?|bir|iki|üç|dört|beş|altı|yedi|sekiz|dokuz|on|yirmi|otuz|kırk|elli|altmış)";
    private static final Pattern TR_HINT = Pattern.compile("\\b(?:dakika|dk|saniye|sn|saat|sa|gün|hafta|sonra|yarın|bugün|sabah|öğle|akşam|gece|yarım|her\\s+gün|her\\s+saat|her\\s+hafta)\\b");
    private static int trPart(String p) { return p.startsWith("sabah") ? MORNING : p.startsWith("öğle") ? NOON : p.startsWith("akşam") ? EVENING : NIGHT; }
    private static final List<Rule> TR = Arrays.asList(
        new Rule('E', "\\bher\\s+(?:(?<n>" + TR_N + ")\\s+)?(?<u>saat|dakika|dk|saniye|sn)(?:te|de|da|ta)?(?:\\s+bir)?\\b", (m, s, t) -> every(s, INTERVAL) && length(s, g(m, "n") == null ? 1 : number(g(m, "n").replace(',', '.')), false, g(m, "u"), 0, null)),
        new Rule('R', "\\bher\\s+gün\\b", (m, s, t) -> every(s, DAILY)),
        new Rule('R', "\\bher\\s+hafta\\b", (m, s, t) -> every(s, WEEKLY)),
        new Rule('L', "\\b(?:(?<half>yarım)\\s+(?<hu>saat|dakika)|(?<n>" + TR_N + ")\\s*(?<u>saat|sa|dakika|dk|saniye|sn|gün|hafta|ay)(?:\\s+(?<n2>" + TR_N + ")\\s*(?<u2>dakika|dk|saniye|sn))?)\\s*(?<a>sonra|içinde)?\\b", (m, s, t) -> {
            s.bare = g(m, "a") == null;
            if (g(m, "half") != null) return length(s, 0, true, g(m, "hu"), 0, null);
            String u = g(m, "u");
            if (s.bare && u.matches("gün|hafta|ay")) return false;
            return length(s, number(g(m, "n").replace(',', '.')), false, u, g(m, "n2") == null ? 0 : number(g(m, "n2").replace(',', '.')), g(m, "u2"));
        }),
        new Rule('D', "\\b(?<w>bugün|yarın|öbür\\s*gün)\\b", (m, s, t) -> { String w = g(m, "w"); return day(s, OFFSET, w.equals("bugün") ? 0 : w.equals("yarın") ? 1 : 2, 0); }),
        new Rule('T', "\\b(?:saat\\s+)?(?<h>\\d{1,2})[:.](?<m2>\\d{2})(?:'?(?:de|da|te|ta|ye|ya))?\\b|\\bsaat\\s+(?<h2>\\d{1,2})(?:'?(?:de|da|te|ta|ye|ya))?\\b", (m, s, t) -> g(m, "h") != null ? time(s, g(m, "h"), g(m, "m2"), true) : time(s, g(m, "h2"), null, false)),
        new Rule('P', "\\b(?<p>sabah|öğle(?:n)?|akşam|gece)(?:leyin|ları|leri|de|da|te|ta)?\\b", (m, s, t) -> part(s, trPart(g(m, "p")))));

    // ------------------------------------------------------------ finding

    /** Digits, letters, colon and space of the full-width kind become ordinary ones; the text keeps its length. */
    static String half(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int i = 0; i < b.length(); i++) {
            char c = b.charAt(i);
            if (c >= '\uff10' && c <= '\uff19' || c >= '\uff21' && c <= '\uff3a' || c >= '\uff41' && c <= '\uff5a' || c == '\uff1a' || c == '\uff0f') b.setCharAt(i, (char) (c - 0xfee0));
            else if (c == '\u3000' || c == '\u00a0') b.setCharAt(i, ' ');
            else if (c == '\u2019' || c == '\u2018') b.setCharAt(i, '\'');
        }
        return b.toString();
    }

    /** The same text for looking things up: small letters, Taiwan's characters, as long as before. */
    static String plain(String text, String lang) {
        String s = lang.equals("zh") ? S2T.convert(text).replace('裏', '裡') : text, low = s.toLowerCase(Locale.ROOT);
        return low.length() == text.length() ? low : s.length() == text.length() ? s : text;
    }

    /**
     * The time that is said in this sentence, or null. {@code text}: see {@link #half}. {@code timer}: it is about a timer, there 「10 分」 is enough; {@code wake}: somebody wants to get up, that is in the morning.
     */
    static When find(String text, String lang, long now, boolean timer, boolean wake) {
        String s = plain(text, lang);
        List<Rule> rules = lang.equals("tr") || (lang.equals("en") && TR_HINT.matcher(s).find()) ? TR : lang.equals("en") ? EN : lang.equals("ja") ? JA : lang.equals("ko") ? KO : ZH;
        List<Piece> all = new ArrayList<Piece>();
        for (Rule r : rules) {
            Matcher m = r.p.matcher(s);
            int at = 0;
            while (at <= s.length() && m.find(at)) {
                if (m.end() > m.start() && r.r.read(m, new Spec(), timer)) { all.add(new Piece(r, m)); at = m.end(); m = r.p.matcher(s); } else at = m.start() + 1;
            }
        }
        Collections.sort(all, (x, y) -> x.from != y.from ? x.from - y.from : (y.to - y.from) - (x.to - x.from));
        List<Piece> ps = new ArrayList<Piece>();
        for (Piece p : all) if (ps.isEmpty() || p.from >= ps.get(ps.size() - 1).to) ps.add(p);
        if (ps.isEmpty()) return null;

        // groups of pieces that stand together: 「明天 早上 七點」
        List<List<Piece>> groups = new ArrayList<List<Piece>>();
        for (Piece p : ps) {
            List<Piece> g = groups.isEmpty() ? null : groups.get(groups.size() - 1);
            if (g != null && !has(g, p.kind) && !has(g, 'L') && !has(g, 'E') && p.kind != 'L' && p.kind != 'E' && !(p.kind == 'R' && has(g, 'D')) && s.substring(g.get(g.size() - 1).to, p.from).matches(GLUE)) g.add(p);
            else { g = new ArrayList<Piece>(); g.add(p); groups.add(g); }
        }
        while (groups.size() > 1 && bare(groups.get(0), timer) && !bare(groups.get(1), timer)) groups.remove(0);
        List<Piece> take = new ArrayList<Piece>(groups.get(0));
        // 「明天提醒我九點開會」: the hour comes later. (Not 「今晚提醒我明天九點開會」: that one has a day of its own.)
        if (!has(take, 'T') && !has(take, 'L') && !has(take, 'E')) for (int i = 1; i < groups.size(); i++) {
            List<Piece> g = groups.get(i);
            if (has(g, 'D') || has(g, 'R') && (has(take, 'R') || has(take, 'D')) || !has(g, 'T') && !(has(g, 'P') && !has(take, 'P')) && !has(g, 'R')) break;
            boolean twice = false;
            for (Piece p : g) twice |= has(take, p.kind);
            if (twice) break;
            take.addAll(g);
            if (has(take, 'T')) break;
        }
        Spec x = new Spec();
        for (Piece p : take) p.rule.r.read(p.m, x, timer);
        When w = new When();
        w.from = take.get(0).from; w.to = take.get(0).to;
        StringBuilder left = new StringBuilder(text);
        Collections.sort(take, (p, q) -> q.from - p.from);
        for (Piece p : take) left.replace(p.from, p.to, " ");
        w.rest = left.toString();
        w.bare = x.bare;
        w.reckon(now, x, wake);
        return w;
    }
    /** So long from now. */
    static When in(long ms, long now) { When w = new When(); w.length = ms; w.due = now + ms; return w; }

    private static final String GLUE = "[\\s的,，、]*(?:(?:at|on|in|the|around)\\s+)*";
    private static boolean bare(List<Piece> g, boolean timer) { Spec s = new Spec(); return g.get(0).kind == 'L' && g.get(0).rule.r.read(g.get(0).m, s, timer) && s.bare; }
    private static boolean has(List<Piece> g, char kind) { for (Piece p : g) if (p.kind == kind) return true; return false; }

    // ------------------------------------------------------------ reckoning

    private static Calendar at(long ms) { Calendar c = Calendar.getInstance(); c.setTimeInMillis(ms); return c; }
    /** 1 = Monday. */
    private static int weekday(Calendar c) { int d = c.get(Calendar.DAY_OF_WEEK); return d == Calendar.SUNDAY ? 7 : d - 1; }
    private static long on(Calendar day, int plus, int h, int min) {
        Calendar c = (Calendar) day.clone();
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_YEAR, plus + h / 24);
        c.set(Calendar.HOUR_OF_DAY, h % 24); c.set(Calendar.MINUTE, min);
        return c.getTimeInMillis();
    }

    private void reckon(long now, Spec s, boolean wake) {
        if (s.length >= 0) {
            Calendar c = at(now);
            c.add(Calendar.MONTH, s.months); c.add(Calendar.DAY_OF_YEAR, s.days);
            due = c.getTimeInMillis() + s.length;
            length = due - now;
            if (s.every == INTERVAL) { length = Math.max(10 * SEC, length); due = now + length; every = "s" + length / 1000; }
            return;
        }
        boolean today = s.day == OFFSET && s.a == 0, any = s.day == NO_DAY || s.day == WEEKDAY && s.b < 0;
        int h = s.h, min = s.min;
        if (h < 0) {
            if (s.part == 0 && (s.day == NO_DAY || today) && s.every == ONCE) { open = true; return; }
            h = USUAL[s.part]; min = 0;
            if (s.part == NIGHT) h = 24;
        }
        // the hours of the day it can be, in the order they come (24 and more: in the night after that day)
        int[] hours;
        boolean twelve = s.h >= 0 && h <= 12 && !s.exact;
        if (s.h < 0 || !twelve) hours = new int[]{h};
        else if (s.part == EVENING || s.part == NIGHT) hours = h == 12 ? new int[]{24} : h <= 4 || s.part == NIGHT && h <= 6 ? new int[]{h, h + 24} : new int[]{h + 12};
        else if (s.part == AFTERNOON) hours = new int[]{h == 12 ? 12 : h + 12};
        else if (s.part == NOON) hours = new int[]{h <= 3 ? h + 12 : h};
        else if (s.part == DAWN) hours = new int[]{h % 12};
        else if (s.part == MORNING) hours = new int[]{h};
        else if (wake && h >= 4 && h <= 11) hours = new int[]{h};
        else if ((s.day == NO_DAY || today) && s.every == ONCE) hours = new int[]{h, h + 12};
        else hours = new int[]{h <= 5 ? h + 12 : h};
        if (hours.length > 1 && hours[1] >= 24 && !today && s.day != NO_DAY) hours = new int[]{hours[1]};       // 「明天晚上一點」

        Calendar c = at(now);
        if (s.every == DAILY || s.every == WORKDAYS) {
            for (int d = 0; d < 9 && due == 0; d++) {
                Calendar x = at(on(c, d, 12, 0));
                if (s.every == WORKDAYS && weekday(x) > 5) continue;
                for (int k : hours) { long t = on(c, d, k, min); if (t > now && due == 0) due = t; }
            }
            every = s.every == DAILY ? "d" : "wd";
            return;
        }
        int first = 0, step = 1;                                       // the day it is, and the one after which it would come again
        if (s.day == OFFSET) first = s.a;
        else if (s.day == WEEKDAY) {
            step = 7;
            first = s.b < 0 ? (s.a - weekday(c) + 7) % 7 : s.a - weekday(c) + 7 * s.b;
        } else if (s.day == DATE || s.day == MONTH_DAY) {
            for (int i = 0; i < 26 && due == 0; i++) {
                Calendar x = at(on(c, 0, 12, 0));
                x.set(Calendar.DAY_OF_MONTH, 1);
                int want = s.day == DATE ? s.b : s.a;
                if (s.day == DATE) { x.set(Calendar.MONTH, s.a - 1); x.add(Calendar.YEAR, i); } else x.add(Calendar.MONTH, i);
                if (want > x.getActualMaximum(Calendar.DAY_OF_MONTH)) continue;
                x.set(Calendar.DAY_OF_MONTH, want);
                for (int k : hours) { long t = on(x, 0, k, min); if (t > now && due == 0) due = t; }
            }
            return;
        }
        for (int d = first; d <= first + (any ? step : 0) && due == 0; d += step) for (int k : hours) { long t = on(c, d, k, min); if (t > now && due == 0) due = t; }
        if (s.every == WEEKLY) every = "w";
        if (due == 0 && s.h < 0 && today) {                            // 「今晚」 at nine in the evening
            long t = on(c, 0, 22, 0);
            if (s.part == EVENING && t > now) due = t; else open = true;
        } else if (due == 0) past = true;
    }

    /** When it comes the next time after this moment; 0 when it does not. */
    static long next(long due, String every, long now) {
        if (every.isEmpty()) return 0;
        if (every.startsWith("s")) {
            long step = Math.max(10, Long.parseLong(every.substring(1))) * 1000;
            return due > now ? due : due + step > now ? due + step : now + step;
        }
        Calendar c = at(due);
        do c.add(Calendar.DAY_OF_YEAR, every.equals("w") ? 7 : 1); while (c.getTimeInMillis() <= now || every.equals("wd") && weekday(c) > 5);
        return c.getTimeInMillis();
    }

    // ------------------------------------------------------------ saying it

    static final String[] ZH_WD = {"一", "二", "三", "四", "五", "六", "日"}, EN_WD = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"},
        EN_MO = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"},
        TR_WD = {"Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar"},
        TR_MO = {"Ocak", "Şubat", "Mart", "Nisan", "Mayıs", "Haziran", "Temmuz", "Ağustos", "Eylül", "Ekim", "Kasım", "Aralık"};

    /** 「30 分鐘」, "an hour and 30 minutes". */
    static String span(long ms, String lang) {
        long sec = Math.round(ms / 1000.0), d = sec / 86400, h = sec % 86400 / 3600, m = sec % 3600 / 60, x = sec % 60;
        if (d > 0) { h = 0; m = 0; x = 0; } else if (h > 0) x = 0;
        boolean en = lang.equals("en"), tr = lang.equals("tr"), ja = lang.equals("ja"), ko = lang.equals("ko");
        StringBuilder b = new StringBuilder();
        long[] v = {d, h, m, x};
        String[] u = en ? new String[]{"day", "hour", "minute", "second"} : tr ? new String[]{"gün", "saat", "dakika", "saniye"} : ja ? new String[]{"日", "時間", "分", "秒"} : ko ? new String[]{"일", "시간", "분", "초"} : new String[]{" 天", " 小時", " 分鐘", " 秒"};
        for (int i = 0; i < 4; i++) if (v[i] > 0) {
            if (b.length() > 0) b.append(en ? " and " : ja ? "" : " ");
            b.append(v[i]);
            if (en) b.append(' ').append(u[i]).append(v[i] == 1 ? "" : "s"); else if (tr) b.append(' ').append(u[i]); else b.append(u[i]);
        }
        return b.length() == 0 ? en ? "a moment" : tr ? "biraz" : ja ? "すこし" : ko ? "잠깐" : "一下" : b.toString();
    }

    /** 「下午 3:30」, "3:30 PM", 「午後3時30分」, "오후 3시 30분". */
    static String clock(long t, String lang) {
        Calendar c = at(t);
        int h = c.get(Calendar.HOUR_OF_DAY), m = c.get(Calendar.MINUTE), k = h % 12 == 0 ? 12 : h % 12;
        if (lang.equals("en")) return String.format("%d:%02d %s", k, m, h < 12 ? "AM" : "PM");
        if (lang.equals("tr")) return String.format("%02d:%02d", h, m);
        if (lang.equals("ja")) return (h < 12 ? "午前" + h : "午後" + (h - 12)) + "時" + (m == 0 ? "" : m + "分");
        if (lang.equals("ko")) return (h < 12 ? "오전 " : "오후 ") + k + "시" + (m == 0 ? "" : " " + m + "분");
        return String.format("%s %d:%02d", h < 5 ? "凌晨" : h < 11 || h == 11 && m < 30 ? "早上" : h < 13 ? "中午" : h < 18 ? "下午" : "晚上", k, m);
    }

    /** The day, seen from now: "" today, 「明天」, 「週五」, 「12/31」. */
    private static String day(long t, long now, String lang) {
        Calendar a = at(now), b = at(t);
        int n = 0;
        while (n < 7 && !(a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR))) { a.add(Calendar.DAY_OF_YEAR, 1); n++; }
        int wd = weekday(b) - 1, mo = b.get(Calendar.MONTH) + 1, d = b.get(Calendar.DAY_OF_MONTH);
        if (n == 0) return "";
        if (lang.equals("en")) return n == 1 ? "tomorrow" : n < 7 ? "on " + EN_WD[wd] : "on " + EN_MO[mo - 1] + " " + d;
        if (lang.equals("tr")) return n == 1 ? "yarın" : n < 7 ? TR_WD[wd] : d + " " + TR_MO[mo - 1];
        if (lang.equals("ja")) return n == 1 ? "明日の" : n == 2 ? "あさっての" : n < 7 ? JA_DAYS.charAt(wd) + "曜日の" : mo + "月" + d + "日の";
        if (lang.equals("ko")) return n == 1 ? "내일 " : n == 2 ? "모레 " : n < 7 ? KO_DAYS.charAt(wd) + "요일 " : mo + "월 " + d + "일 ";
        return n == 1 ? "明天" : n == 2 ? "後天" : n < 7 ? "週" + ZH_WD[wd] : mo + " 月 " + d + " 日";
    }

    /** As a part of a sentence: 「明天早上 7:00」, "tomorrow at 7:00 AM", 「明日の午前7時に」. For a length of time the hour stands behind it in brackets (the voice leaves that out). */
    static String said(long due, String every, long length, long now, String lang) {
        if (lang.startsWith("zh")) { String s = saidZh(due, every, length, now); return lang.equals("zh-CN") ? T2S.convert(s) : s; }
        boolean en = lang.equals("en"), tr = lang.equals("tr"), ja = lang.equals("ja");
        String c = clock(due, lang), d = day(due, now, lang);
        if (every.startsWith("s")) {
            long ms = Long.parseLong(every.substring(1)) * 1000;
            return en ? "every " + span(ms, lang).replaceAll("^1 (\\w+)$", "$1") : tr ? "her " + span(ms, lang).replaceAll("^1 (\\S+)$", "$1") : span(ms, lang) + (ja ? "ごとに" : "마다");
        }
        int wd = weekday(at(due)) - 1;
        if (!every.isEmpty()) {
            if (en) return (every.equals("d") ? "every day at " : every.equals("w") ? "every " + EN_WD[wd] + " at " : "on workdays at ") + c;
            if (tr) return (every.equals("d") ? "her gün saat " : every.equals("w") ? "her " + TR_WD[wd] + " saat " : "hafta içi saat ") + c;
            if (ja) return (every.equals("d") ? "毎日" : every.equals("w") ? "毎週" + JA_DAYS.charAt(wd) + "曜日の" : "平日の") + c + "に";
            return (every.equals("d") ? "매일 " : every.equals("w") ? "매주 " + KO_DAYS.charAt(wd) + "요일 " : "평일 ") + c + "에";
        }
        if (length > 0) return en ? "in " + span(length, lang) + " (" + (d.isEmpty() ? "" : d + ", ") + c + ")" : tr ? span(length, lang) + " sonra (" + (d.isEmpty() ? "" : d + ", ") + c + ")" : span(length, lang) + (ja ? "後に（" + d + c + "）" : " 뒤에 (" + d + c + ")");
        return en ? (d.isEmpty() ? "" : d + " ") + "at " + c : tr ? (d.isEmpty() ? "" : d + " ") + "saat " + c : d + c + (ja ? "に" : "에");
    }
    private static String saidZh(long due, String every, long length, long now) {
        String c = clock(due, "zh-TW"), d = day(due, now, "zh-TW");
        if (every.startsWith("s")) return "每" + (" " + span(Long.parseLong(every.substring(1)) * 1000, "zh-TW")).replaceAll("^ 1 (小時|分鐘)$", "$1");
        if (every.equals("d")) return "每天" + c;
        if (every.equals("w")) return "每週" + ZH_WD[weekday(at(due)) - 1] + c;
        if (every.equals("wd")) return "平日" + c;
        return length > 0 ? span(length, "zh-TW") + "後（" + d + c + "）" : d + c;
    }

    /** For lists and cards: 「今天 下午 3:30」, 「每天早上 8:00」, "tomorrow at 7:00 AM". */
    static String listed(long due, String every, long now, String lang) {
        String s = said(due, every, 0, now, lang);
        if (lang.equals("ja")) s = s.replaceAll("に$", ""); else if (lang.equals("ko")) s = s.replaceAll("에$", "");
        if (!every.isEmpty() || !day(due, now, lang).isEmpty()) return s;
        return lang.equals("en") ? "today " + s : (lang.equals("ja") ? "今日の" : lang.equals("ko") ? "오늘 " : "今天") + s;
    }
}
