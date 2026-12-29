package com.group_finity.mascot.neuro;

import com.group_finity.mascot.Mascot;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;

/** Menu items, 「跟牠們說話」 box and the settings window entry (written in Chinese here, translated when they are shown: see Lang). */
public final class NeuroUi {
    private NeuroUi() {}

    /** Small coloured section title inside a popup menu. */
    public static JComponent menuHeader(final String text) { return NeuroMenus.section(text); }

    /** The right-click menu: see MenuPanel. */
    public static void panel(javax.swing.JPopupMenu popup, Mascot m, List<JMenuItem> acts, List<JMenuItem> more, List<JMenuItem> away, JMenuItem pause) {
        Replay.mark();
        List<JMenuItem> l = new ArrayList<JMenuItem>(more);
        l.add(0, wear(m));
        l.add(0, gameModeItem()); l.add(1, tweenItem());
        if ("Tuteling".equals(Brain.base(m.getImageSet())) && HeadSeat.possible()) l.add(0, headItem());
        JMenuItem lang = new JMenuItem(Lang.menu().equals("en") ? "Language…" : Lang.t("語言") + " / Language…"); lang.addActionListener(e -> showSettings(NeuroSettings.LANGUAGE)); l.add(lang);
        MenuPanel.fill(popup, m, acts, l, away, pause);
    }
    private static JMenuItem headItem() { JMenuItem h = new JMenuItem("跳到頭上"); h.setToolTipText("跳到離牠最近的那一個頭上坐一下"); h.addActionListener(e -> HeadSeat.command(null, null)); return h; }

    /** Items for the per-mascot right-click menu. */
    public static List<JComponent> mascotMenuItems(final Mascot m) {
        List<JComponent> out = new ArrayList<JComponent>();
        try {
            out.add(menuHeader("對話"));
            final String who = m == null ? null : Brain.base(m.getImageSet());
            JMenuItem talk = new JMenuItem(who == null ? "跟牠們說話…" : "跟 " + NeuroMenus.displayName(who) + " 說話…");
            talk.setToolTipText("打字給牠，例如「我在幹嘛？」「陪我聊天」；視窗裡也可以改成對大家說");
            talk.addActionListener(e -> TalkBox.open(who, m));
            out.add(talk);
            if (NeuroCfg.on("Reminders")) out.add(later(m, who));
            if (!Songs.all().isEmpty() || Karaoke.on()) out.add(songs(m, who));
            out.add(focus(m));
            if (NeuroCfg.on("Cookies")) for (java.awt.Component c : cookies(m).getMenuComponents()) out.add((JComponent) c);
            JMenuItem sway = new JMenuItem("孤單的舞"); sway.setToolTipText("舉著雙手左右搖。另一個會走過來看，然後一起跳"); sway.addActionListener(e -> Lonely.ask(m, m)); out.add(sway);
            out.add(photo(m));
            out.add(wear(m));
            out.add(game(m, who));
            if ("Tuteling".equals(who) && HeadSeat.possible()) out.add(headItem());
            JMenuItem shut = new JMenuItem("閉嘴");
            shut.setToolTipText("馬上停止講話和語音，之後安靜一下子（點一下字幕也可以）");
            shut.addActionListener(e -> Brain.shutUpAll());
            out.add(shut);
            out.add(gameModeItem());
            out.add(tweenItem());
            JMenuItem set = new JMenuItem("設定…");
            set.addActionListener(e -> showSettings());
            out.add(set);
            JMenuItem lang = new JMenuItem(Lang.menu().equals("en") ? "Language…" : Lang.t("語言") + " / Language…");
            lang.addActionListener(e -> showSettings(NeuroSettings.LANGUAGE));
            out.add(lang);
        } catch (Throwable t) { }
        return out;
    }

    /** 「餅乾」 */
    static javax.swing.JMenu cookies(final Mascot m) {
        javax.swing.JMenu l = new javax.swing.JMenu("餅乾");
        JMenuItem c = new JMenuItem("給餅乾"); c.setToolTipText("掉下來一塊餅乾：可以用滑鼠拿起來餵，也可以從牠們手上偷回來。拿著的時候按右鍵，會在那裡再變出一塊"); c.addActionListener(e -> Cookie.give(m)); l.add(c);
        JMenuItem h = new JMenuItem("變出一堆餅乾"); h.setToolTipText("餅乾從空中掉下來，疊成一堆；再按一次會疊得更高。每一塊都可以拿起來"); h.addActionListener(e -> Cookie.pile(m, CookieHeap.POUR)); l.add(h);
        if (CookieHeap.any()) { JMenuItem x = new JMenuItem("收掉餅乾堆"); x.addActionListener(e -> Cookie.away(m)); l.add(x); }
        if (Bank.on()) {
            JMenuItem r = new JMenuItem("誰最有錢"); r.setToolTipText("猜拳贏的、偷來的餅乾都記在帳上"); r.addActionListener(e -> Bank.show(m)); l.add(r);
            if (Bank.owed() > 0) { JMenuItem p = new JMenuItem(Lang.t("還給 Evil {n} 塊").replace("{n}", "" + Bank.owed())); p.addActionListener(e -> Bank.pay()); l.add(p); }
        }
        return l;
    }

    /** 「跳舞」: the one everybody knows, and the lonely one. */
    static javax.swing.JMenu dances(final Mascot m) {
        javax.swing.JMenu l = new javax.swing.JMenu("跳舞");
        JMenuItem any = new JMenuItem("一起跳舞"); any.addActionListener(e -> Brain.danceAll()); l.add(any);
        JMenuItem sway = new JMenuItem("孤單的舞"); sway.setToolTipText("舉著雙手左右搖。另一個會走過來看，然後一起跳"); sway.addActionListener(e -> Lonely.ask(m, m)); l.add(sway);
        return l;
    }

    /** 「拍照」 */
    static javax.swing.JMenu photo(final Mascot m) {
        javax.swing.JMenu l = new javax.swing.JMenu("拍照");
        JMenuItem snap = new JMenuItem("拍合照"); snap.setToolTipText("牠們站在一起擺姿勢，存成一張背景透明的圖；你的桌面不會拍進去"); snap.addActionListener(e -> Photo.take(m)); l.add(snap);
        if (Replay.on() && NeuroCfg.on("Smooth")) { JMenuItem r = new JMenuItem("錄下剛剛 10 秒"); r.setToolTipText("把牠們剛剛做的事存成一張會動的 GIF，背景透明；你的桌面不會錄進去"); r.addActionListener(e -> Replay.take(m)); l.add(r); }
        JMenuItem s = new JMenuItem("跟截圖合照…"); s.setToolTipText("把牠們當貼紙貼到你的截圖上，例如遊戲畫面"); s.addActionListener(e -> Snap.open(m)); l.add(s);
        if (Diary.on()) { JMenuItem d = new JMenuItem("今天的日記"); d.setToolTipText("今天摸了幾次頭、吃了幾塊餅乾、誰猜贏"); d.addActionListener(e -> Diary.show(m)); l.add(d); }
        JMenuItem f = new JMenuItem("打開照片資料夾"); f.addActionListener(e -> Photo.folder()); l.add(f);
        return l;
    }

    /** 「換裝」 */
    static javax.swing.JMenu wear(final Mascot m) {
        javax.swing.JMenu l = new javax.swing.JMenu("換裝"); String now = NeuroCfg.get("Wear"); if (now == null) now = "auto";
        String[] keys = new String[Wear.ALL.length + 2], names = new String[keys.length]; keys[0] = "auto"; names[0] = "照節日自動"; keys[1] = "none"; names[1] = "不戴"; System.arraycopy(Wear.ALL, 0, keys, 2, Wear.ALL.length); System.arraycopy(Wear.NAMES, 0, names, 2, Wear.NAMES.length);
        for (int i = 0; i < keys.length; i++) { final String k = keys[i]; javax.swing.JCheckBoxMenuItem c = new javax.swing.JCheckBoxMenuItem(names[i], k.equals(now)); c.addActionListener(e -> { if (l.getItemCount() > 0) for (int j = 0; j < l.getItemCount(); j++) l.getItem(j).setSelected(l.getItem(j) == c); Wear.chosen(k, m); }); l.add(c); }
        l.setToolTipText("聖誕帽、圍巾這些小東西。照節日自動：聖誕節、跨年、過年、情人節、萬聖節、你的生日");
        return l;
    }

    /** 「過一會兒叫我」: without typing anything. */
    static javax.swing.JMenu later(final Mascot m, final String who) {
        javax.swing.JMenu l = new javax.swing.JMenu("過一會兒叫我");
        for (final int min : new int[]{5, 10, 30, 60}) {
            JMenuItem i = new JMenuItem(min == 60 ? "1 小時後" : min + " 分鐘後");
            i.addActionListener(e -> Reminders.quick(min, m));
            l.add(i);
        }
        JMenuItem own = new JMenuItem("自己打字…"), all = new JMenuItem("看全部…");
        own.setToolTipText("例如「30 分鐘後叫我收衣服」「明天早上七點叫我起床」「每小時提醒我喝水」");
        own.addActionListener(e -> TalkBox.open(who, m, Lang.t("30 分鐘後叫我") + (Lang.menu().matches("en|ko") ? " " : "")));
        all.addActionListener(e -> showSettings(NeuroSettings.REMIND));
        l.add(own);
        l.add(all);
        return l;
    }

    /** 「陪我專心」: they sit quietly beside for so long. */
    static javax.swing.JMenu focus(final Mascot m) {
        javax.swing.JMenu l = new javax.swing.JMenu("陪我專心");
        if (Focus.on() || Focus.resting()) {
            JMenuItem off = new JMenuItem(Focus.on() ? "結束專心（還有 " + Focus.left() + " 分鐘）" : "不休息了，結束專心");
            off.addActionListener(e -> Focus.stop(m));
            l.add(off);
        }
        for (final int min : new int[]{15, 25, 45, 60}) { JMenuItem i = new JMenuItem(min + " 分鐘"); i.addActionListener(e -> Focus.start(min, m)); l.add(i); }
        l.setToolTipText("牠們安靜坐在旁邊，時間到了叫你休息");
        return l;
    }

    /** 「猜拳」 */
    static javax.swing.JMenu game(final Mascot m, final String who) {
        javax.swing.JMenu l = new javax.swing.JMenu("猜拳");
        if (Rps.both()) { JMenuItem i = new JMenuItem("Neuro 對 Evil"); i.setToolTipText("烏龜當裁判，舉起贏的那一邊的旗子"); i.addActionListener(e -> Rps.ask(true, m)); l.add(i); }
        JMenuItem i = new JMenuItem(who == null || "Tuteling".equals(who) ? "跟我比" : "跟 " + NeuroMenus.displayName(who) + " 比");
        i.addActionListener(e -> Rps.ask(false, m));
        l.add(i);
        if (Cookie.on()) {
            JMenuItem b = new JMenuItem("賭一塊餅乾"); b.setToolTipText("牠從口袋掏出一塊，滑鼠也有一塊，贏的人兩塊都拿走。你贏的餅乾沒有人會偷吃，放到誰手上誰才會吃"); b.addActionListener(e -> Rps.ask(false, m, 1)); l.add(b);
            if (Rps.both()) { JMenuItem p = new JMenuItem("看牠們兩個賭餅乾"); p.addActionListener(e -> Rps.ask(true, m, 1)); l.add(p); }
        }
        return l;
    }

    /** For the small cards: whose picture. */
    static String face(Mascot m) { return m != null && "Eviling".equals(Brain.base(m.getImageSet())) ? "avatar_evil_wink" : "avatar_neuro"; }

    /** 「唱歌」: any song, or this one. For Neuro and Evil only those she sings; the turtle has all of them. */
    static javax.swing.JMenu songs(final Mascot m, String who) {
        javax.swing.JMenu l = new javax.swing.JMenu("唱歌");
        final boolean self = who != null && !"Tuteling".equals(who);
        if (Songs.on()) {
            JMenuItem stop = new JMenuItem("別唱了");
            stop.addActionListener(e -> Songs.stop());
            l.add(stop);
            if (Playlist.more()) { JMenuItem next = new JMenuItem("下一首"); next.addActionListener(e -> Playlist.next(m)); l.add(next); }
            final boolean same = Playlist.going() && Playlist.mode() == Playlist.ONE;
            JMenuItem again = new JMenuItem(same ? "取消單曲循環" : "單曲循環"); again.setToolTipText("這首唱完再唱一次，一直唱到你說別唱了");
            again.addActionListener(e -> { if (same) Playlist.mode(Playlist.OFF); else Playlist.repeat(); }); l.add(again);
            l.add(NeuroMenus.section("換一首"));
        }
        if (Karaoke.on()) {
            JMenuItem net = new JMenuItem("從網站點歌…");
            net.setToolTipText("到粉絲做的 Karaoke 網站找歌，點了就抓下來唱");
            net.addActionListener(e -> Karaoke.open(m, null));
            l.add(net);
        }
        JMenuItem lists = new JMenuItem("播放清單和歌單…");
        lists.setToolTipText("排好幾首讓牠們一首接一首唱，或把喜歡的歌存成一份");
        lists.addActionListener(e -> Karaoke.open(m, null, Karaoke.QUEUE));
        l.add(lists);
        java.util.List<String> names = Playlist.names();
        names.removeIf(n -> Playlist.songs(n).isEmpty());
        final boolean often = Favourites.enough();
        if (!names.isEmpty() || often) {
            javax.swing.JMenu all = new javax.swing.JMenu("唱一份歌單");
            if (often) { JMenuItem i = new JMenuItem("你最常點的"); i.addActionListener(e -> Playlist.sing(Favourites.top(), m)); all.add(i); }
            for (final String n : names) { JMenuItem i = new JMenuItem(n); i.addActionListener(e -> Playlist.sing(n, m)); all.add(i); }
            l.add(all);
        }
        if (Songs.all().isEmpty()) return l;
        JMenuItem any = new JMenuItem("隨便一首");
        any.setToolTipText("也可以打字，例如「唱歌」「唱 Closer」「別唱了」");
        any.addActionListener(e -> Brain.sing(null, self ? m : null, m));
        l.add(any);
        for (final Songs.Song s : Songs.all()) {
            if (self && !s.by(who)) continue;
            JMenuItem i = new JMenuItem(s.shown());
            i.addActionListener(e -> Brain.sing(s, self ? m : null, m));
            l.add(i);
        }
        return l;
    }

    public static JCheckBoxMenuItem gameModeItem() {
        final JCheckBoxMenuItem gm = new JCheckBoxMenuItem("遊戲模式（關掉小模型和即時語音）", Brain.gameMode());
        gm.addItemListener(e -> setGameMode(gm.getState()));
        return gm;
    }

    /** 「補幀」: the drawn pictures in between, on or off, at once. */
    public static JCheckBoxMenuItem tweenItem() {
        final JCheckBoxMenuItem t = new JCheckBoxMenuItem("補幀（動作之間多畫的圖）", Frames.on());
        t.setToolTipText("關掉就只用原本的圖，跟以前一樣；設定的「桌寵基本」裡可以改成只有走路和跑步補幀");
        t.addItemListener(e -> Frames.set(t.getState()));
        return t;
    }

    public static void setGameMode(boolean on) {
        NeuroCfg.setAndStore("GameMode", Boolean.toString(on));
        if (on) { try { NeoTts.stop(); LiveVoice.stop(); } catch (Throwable t) { } }
    }

    // ---------------------------------------------------------------- talk box


    public static void showTalk() { TalkBox.open(null); }
    /** Opens the talk box aimed at one character (Neuron / Eviling / Tuteling) or "all". */
    public static void showTalk(String who) { TalkBox.open(who); }

    static String describe(Intent in) {
        Map<String, String> n = new LinkedHashMap<String, String>();
        n.put("quiet", "安靜 " + in.minutes + " 分鐘"); n.put("unquiet", "可以講話了"); n.put("come", "過來找滑鼠");
        n.put("play", "去玩" + (in.partner != null ? "（跟 " + nice(in.partner) + "）" : "")); n.put("hug", "抱抱"); n.put("throw", "丟 Tutel");
        n.put("sit", "坐下"); n.put("dance", "跳舞"); n.put("sing", "唱歌"); n.put("unsing", "別唱了"); n.put("sleep", "睡覺"); n.put("transform", "變身"); n.put("untransform", "變回來");
        n.put("replay", "錄下剛剛"); n.put("bank", "餅乾存款"); n.put("wear", "換裝"); n.put("bed", "不催你睡"); n.put("chat", "聊天"); n.put("talk", "兩個人聊天"); n.put("look", "偷看你在幹嘛"); n.put("doing", "說說自己在幹嘛"); n.put("clone", "變出分身"); n.put("unclone", "收回分身"); n.put("remind", "提醒"); n.put("rps", "猜拳"); n.put("lonely", "孤單的舞"); n.put("photo", "拍照"); n.put("memo", "記住你的事"); n.put("unknown", "聽不懂，亂做一通");
        String w = "all".equals(in.who) ? "大家" : nice(in.who);
        return w + "：" + (n.containsKey(in.type) ? n.get(in.type) : in.type) + (in.source.equals("llm") ? "（小模型）" : "（關鍵字）");
    }

    static String nice(String set) {
        if ("Neuron".equals(set)) return "Neuro";
        if ("Eviling".equals(set)) return "Evil";
        if ("Tuteling".equals(set)) return "Tutel";
        return String.valueOf(set);
    }

    // ---------------------------------------------------------------- settings window

    public static void showSettings() { NeuroSettings.open(null); }
    /** Opens the settings window on the given page (e.g. 「桌寵基本」). */
    public static void showSettings(String page) { NeuroSettings.open(page); }
}
