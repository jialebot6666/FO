/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.door.hunt.AddonTemplate
 *  com.door.hunt.pathing.BaritonePathManager
 *  com.door.hunt.pathing.PathManagers
 *  meteordevelopment.meteorclient.events.game.SendMessageEvent
 *  meteordevelopment.meteorclient.events.world.TickEvent$Pre
 *  meteordevelopment.meteorclient.settings.BoolSetting$Builder
 *  meteordevelopment.meteorclient.settings.DoubleSetting$Builder
 *  meteordevelopment.meteorclient.settings.KeybindSetting$Builder
 *  meteordevelopment.meteorclient.settings.Setting
 *  meteordevelopment.meteorclient.settings.SettingGroup
 *  meteordevelopment.meteorclient.systems.modules.Module
 *  meteordevelopment.meteorclient.utils.misc.Keybind
 *  meteordevelopment.orbit.EventHandler
 *  net.minecraft.class_1297
 *  net.minecraft.class_2596
 *  net.minecraft.class_2848
 *  net.minecraft.class_2848$class_2849
 *  net.minecraft.class_315
 *  net.minecraft.class_746
 */
package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import com.door.hunt.pathing.BaritonePathManager;
import com.door.hunt.pathing.PathManagers;
import java.security.Key;
import java.security.MessageDigest;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.DESKeySpec;
import javax.crypto.spec.IvParameterSpec;
import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.class_1297;
import net.minecraft.class_2596;
import net.minecraft.class_2848;
import net.minecraft.class_315;
import net.minecraft.class_746;

public class BaritoneFix
extends Module {
    public static BaritoneFix a;
    private boolean b = false;
    private boolean c = false;
    private final SettingGroup d = this.settings.getDefaultGroup();
    private final Setting<Boolean> e = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u542f\u7528 Baritone \u547d\u4ee4\u4fdd\u62a4")).description((String)BaritoneFix.f((char)1789394947))).defaultValue((Object)false)).build());
    private final Setting<Boolean> f = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u542f\u7528\u81ea\u52a8\u8df3\u8dc3\u4fee\u590d")).description((String)BaritoneFix.f((char)-29753339))).defaultValue((Object)false)).build());
    private final Setting<Boolean> g = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u542f\u7528\u7d27\u6025\u964d\u843d\u4fee\u590d")).description((String)BaritoneFix.f((char)-1706885113))).defaultValue((Object)false)).build());
    private final Setting<Double> h = this.d.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u7d27\u6025\u964d\u843d\u9ad8\u5ea6")).description((String)BaritoneFix.f((char)-1572863991))).defaultValue(-20.0).min(-320.0).max(320.0).sliderMin(-100.0).sliderMax(100.0).build());
    private final Setting<Boolean> i = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("Baritone \u6761\u4ef6\u6682\u505c")).description((String)BaritoneFix.f((char)-6291445))).defaultValue((Object)false)).build());
    private final Setting<Keybind> j = this.d.add((Setting)((KeybindSetting.Builder)((KeybindSetting.Builder)new KeybindSetting.Builder().name("Baritone \u6682\u505c\u70ed\u952e")).description((String)BaritoneFix.f((char)-1092091891))).action(() -> {
        this.b = !this.b;
    }).build());
    private final Setting<Boolean> k = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u542f\u7528\u7ef4\u5ea6\u4fee\u590d")).description((String)BaritoneFix.f((char)-308871153))).defaultValue((Object)false)).build());
    static Object m;
    static Object l;
    static Object n;
    static Object o;
    static Object p;
    static Object q;
    static Object r;
    static Object s;

    public BaritoneFix() {
        super(AddonTemplate.CATEGORY, "Baritone \u4fee\u590d", (String)BaritoneFix.f((char)-1330511871));
        a = this;
    }

    public void onActivate() {
        this.b = false;
        this.c = false;
    }

    public void onDeactivate() {
        this.b = false;
        this.c = false;
    }

    @EventHandler
    private void a(TickEvent.Pre event) {
        class_746 p = this.mc.field_1724;
        if (p == null) {
            return;
        }
        boolean pathing = PathManagers.get().isPathing();
        if (((Boolean)this.f.get()).booleanValue() && pathing && !p.method_6128() && !p.method_24828()) {
            this.c(p);
        }
        if (((Boolean)this.g.get()).booleanValue() && !p.method_6128() && !p.method_24828() && !p.method_5799() && p.method_23318() < (Double)this.h.get()) {
            this.c(p);
        }
        if (((Boolean)this.i.get()).booleanValue() && (this.b || this.d()) && pathing) {
            PathManagers.get().stop();
        }
        if (((Boolean)this.k.get()).booleanValue() && !this.c) {
            this.c = true;
            this.info((String)BaritoneFix.f((char)2139947024), new Object[0]);
        }
    }

    @EventHandler
    private void b(SendMessageEvent event) {
        if (!((Boolean)this.e.get()).booleanValue()) {
            return;
        }
        String msg = event.message;
        if (msg != null && msg.startsWith((String)BaritoneFix.f((char)-70909935)) && !BaritonePathManager.isAvailable()) {
            event.setCancelled(true);
            this.info((String)BaritoneFix.f((char)-1248002030), new Object[0]);
        }
    }

    private void c(class_746 p) {
        p.method_6043();
        if (!p.method_24828() && p.method_23668() && p.field_3944 != null) {
            p.field_3944.method_52787((class_2596)new class_2848((class_1297)p, class_2848.class_2849.field_12982));
        }
    }

    private boolean d() {
        class_315 o = this.mc.field_1690;
        return o.field_1894.method_1434() || o.field_1881.method_1434() || o.field_1913.method_1434() || o.field_1849.method_1434() || o.field_1903.method_1434();
    }

    static {
        byte[] byArray = "\u008c\u0006<\u0084\u008a\u00d3\u00d3WW\u0098I\u00c6\u00b1\u00e8\u00fa;\u00cb\u00d2\u00d6k\u00dc\u00dd\u000eZ\u00dc3\u00ec\u00da\u00d7\t\u0002Z\u00ac\u00c9\u00e6\u00ef\u0005;\u00df\u00b4\u0082Xh\u0084uC\u00ed\u00af\u00bd\tt\u0087\u00b2-\u00aeqqY\u0095=U\u00912\u0099\u00b5}\u0091@s\u009c\u00f6\u0081\u00ed\u00c6\u009f\u0004K\u00cb8\u00e9A\u00bbz\u00de\u009d\u0082\u009a\u00d4\u00a3\u00de\u00fb\u0006t\u00c6q\u001a?\u00c5\u00e3\u00af\u00f1\u00ed\u00cf\u00fe6V\u0018W\u00d0\u00ecUa*n\u00e6do\u0019\u00daV\u00f9\u00e7\u0088\u00dc\u00bb\u00da\u00fah\u00a5\u00fa\u00eb\u00a5\u00bb\u0098\u008d\u00b5\u00a2\u00ff\u00fdg)-N*\u00c7\u009d\u00d0-\u0095\b\u00e5\b$\u0087\u0085\u00ee\u00bcb!X\u0005\u0014\u00a1\u00c0\u00d8\u00d2\u00ed~W\u00ea\u00be@/dy\u00be\u0001[5\u00d7c\u000e\u00d5\u001a\u00eb.-\r\u0003o\u0001\u00d3\u00f0\u00ee\u00c5\u00a6\u00d5N\u00ac\u0089]\u00f80\u00f2\u000bL\u0096\u0099\u00a2e\u00d3\u00c0V\u00f9\u000b\u00ab\u00c4z\u00d45\u00fb\u0015A\u0098Ge\u00d0\u0015\u00cc2\u00b8\u00ba\u009d\u009fk,\u0005\"-\n\u00b6\u00eb\u001a1\u001e\u000b\u00c8C\u009fw\u0096\u00c6\u0089\u00a2\u00aeW\u00c99B?\u00db\u00e5\u00f7\u00d3\u00b4P\u001f(\u00c6tFR\u009a\u00eaM\u00bc\u001e\u00f7G\u00f6E\u00b5B\u00d4;\u0089\u00fb\u00cd^{\u00c4B\u00dc\u0087\u00be\u00cc\u00fbD\u0013\u00f8\u00d6.\u00d6\u0011\u00adf~\u0080q\u00ef\u00f3\u008b\u00e8\u00d5\u0083\u00fd\u00dbU!f\u00f5\u00da\u00da6\u0004d\u0012\u00abb\u00bfyt^T\u00b8\u00a6S\u0088\u00f9\u00e8\u00f7\u00c8\u00a0\u00bb\u000fm\u0094\u00f3\u0002\u0015\u00b1,\u0098)D~\u00f3eCv\u0006^\u0085;K\u00db\u0084\u0083Z\u00b4\u00f7\u0084\u0091|\u0093\u00f3\u00d1\u001c\u00bf\u00e6,S\u000e;'\u00cd\u00ee\u00a5~\u00c91l\u00d1\u00ffd\u009d\u0004\u009c9{\u00a6\u00bf\u008e\u0004\u00ce\u00cccJ\u00b9\u00ce\u00ad\u0094\u0006\u00063\u00f9m5\u00af\u00ff\u0097\u00be\u00e5i\u001d\u00ad,\u00b4R\u00f7R\u00c0\u000fS\u00cd\u00e95\u0098\u008b\u00d1\u0089\u00cd\u0088(\r\u00034\u001c\u00f9\u00bdc\u009f\u00ad\u00b0Ks\u008fF\u0090v'\u00f5L\u00e1Nc[\u00c7;\u00a1\u00e1\u00a3\\\n\u00e9\u00a6\u001c J\u00cfvR\u0016\u00a1\u00ac\u00c5\u00b7\u00ea\u001b\u00fa\u008a\u00cd\u0099\u00a4\u00d9\u0010\u000f\u0012\u00bc\u00b6(\u00b4\u009c\u00cc\u00b55\u0089^2E\u00fdbY\u00feD\u00f6\u00d7\u00fa1\u00c9\u008e\u009b\u00aaB\u00f9\u00b5\u00d4\u0016A`9Q\u00c1~\u009a\u00d3\u00c8(\u00c6\u0005\u00d4\u0002\u00c5\u00e2+1\u00fa;\u00b4\u008d*:\u00e4).\u0084\u009e\u00d1\u00d6\b\u000e\u009b\u00e7\u0003\u00bdV~\u00fdy\u00cb\u00d2\u00f6z\u00ce\u00da\u00cb\u00da\u00f4w\u007f\u0011\u00e9lUx\u00139\u0092/,\u007f\u00a6\\\u00a4\u00e8\u007f\u001d\u00aa\u009f\u00b1\u0099\u00971\u008bN\u0091\u0089nT\u00d4\u00a9\u00894\u00d7nd\u0014\u0086\u007fs\u009a\u00b3\u00f0u\u00b3\u00c4bx\u00dc\u00d1_a\u00ae\u00bbF\u001b\u00d2X\u00bb7\u00fbt\u00fd^{\u00f4\u0096%\u0095\u0010\u00f6M\u00ed>\u009c\u0081%En\u00ca\u00b1r\u00bf\u00cd\u00c8\u00fbw\u000e\u0011\u001d\u009a\u00f9\u00ce\u00c4\u00dbi\u0014TU\"\u0090j\u00e1b\u00fc\u0004F\u00a5\u0089\u00e6\u00fa\u00b1\u00c2\u00a4\u00a177w\u00a7\u00b3\b\u009b\u00ca\u00fd\u00b8\u001d^\u0000\u0088!z\u0001\u00f4\u00cd\u00cc\u00b57S\u00be\b\u008b}\u0080\u0080\u00fby\u000b1^\u00ff\u0002\u00c4\u0000\u00f0\u00ea,(\u001e1\u00a2\u00fb\u00f0\u00c1_6L\u00c7\u0011\u00bbbGQ\u00e3\u00bfD\u00a9\u00e6N=\\1\u00ca$h\u0007\u00ff\u00d3(\u0085\u00ac\u00c1j\u00e3\u00d77<\u00a3i/\u00a9sT5\u0016\u00b4\u001e\u0091I\u00f4}\u0091\u0003\u00f97\u00e1\u00f7\u00ec/\u008b\u00ae`\u0089I@\u00c1\u00e5\u00fd\u00f4\u0086\u00fbN\u00d4\u00c6(k\u009c\u00ea:\u00f2C[\u0015\u00a2\u00ef\u00db\u008e\u00e9\u00dd\u0007B\u0091\u00e7O\u0012\u00c1\u00e2\u00ce\u00a8\u00b1\u00d4\u00c7\u00e7\u0097\u00cc`s_\u00e887\u00f9\"\u00ca\u00e2=\u00b1\u0080\u001a}\u007f\u00f0\u00a3 \u00ec\u00d8p\u00c4\u00dd\u00a4\"\u00da\u00e5e^\u00cf\u0015\u00d7i\u00f0UK|q\u0013\u00ae|o\u00baV\u0006\u00ff\u00f3\u00ea-n\u000f\u00a8\u0012p\u00b3p]+L\u00eff\rv\u00a5\u0098\u00f8\u001b\u00c6\u0094\u0089AH\u009b\u00d1\fX\u00bay.\u00d22^@\u00f0\u009f\u0002\u0089\u0012in\u00dds\u00d0\u00f7\u001c)\u0002\u00f7\u00b7\u00da\u00ab#z \r\u00ae=\u00c5a\u00fe\u00ee\u0091\fv\u00e2\u0007ru\u00b8\u00e9\u00b3\u00f2e\u007f\u00c7\u00e4@.*\u00f4\u00db\u00d1C|o/vC\u00a5S\u00f1\u0081\u0012,\u0012\u00ec\u0000\u00cf\u0092\u00e94b\u009fs\u00c1\u000e\u000f\u0096&\u00cb\u001c\u00bb\u00d7\u00f4M3\u00d9\u0087\f\u00c1gm\u00e0\u00cf\u00a5\u007f\u001da\\\u00bax\u00078\u0091\u00af\u00b7 ?\u00d9\u00d7\u0091b\b)\u0099\u0001JW!\u00a7^B\u0089\u00f0sf\u009e\u0019\u0089c\u00fe\u0092\u0011\u00d8\u0018\u0085u\u00bcaU\u0006\u00db\u00f5YZ:\u0093\u00c8\u00acKH\u00e9\u00dc>\u00aa\u0004\u00be\u00e0\u00de\u00c7\u0012\u009d_\u00b3\u001b\u00e9\u0098@\u00db\u00c03u\u00aeVoa]%\u00f9\u00b3\u00f7:\u00d4\u0017\u00a3)\u00ffb\u00ef\u0016\u001f\u00df\u009e\u00162\u0081\u00dci,r\u0004\u000eD\u00b1I\u0083\u00b2\u00aa\u00e0\u00a2s\"\u00b6\u00c1\u00eaw\u00f71b?\u0005\u00cd4E\u00c9\u008f\u00bd\n\u00b5\u00c0p\u00b0\u000f\u009d\u00bbj\u00d1\u00b4\u00a2~p\u00bbb4\u00c4\u0089\u00fd\u00e9\u00d5\u00d4\u0093/\u0006\u009e\u00ca\u00d9O\u00d6\u00dc_(\u00fdQ2\u00149sX\u00985\u00d9#\u00bc\u00c4[%Kp\u00d43\u0000\u00df@\u0095\u00fb@M\u00a3\u00e2\u00a3\u00bd\u00c67\u007f\u00a0\u00d5,\u0087\u00d2\u00ab\u00b6\u00c9\u00d8w4L$\u00f7:\u00bf-\u00bbj\u008bd".getBytes("ISO_8859_1");
        Object[] objectArray = "H\nl^\u00f1\u0001\u00ff\u000b".getBytes("ISO_8859_1");
        int n = 0;
        int n2 = byArray.length;
        do {
            byArray[n++] = (byte)(switch (byArray[n] & 0xFF) {
                case 0 -> -1239300104;
                case 1 -> -371883136;
                case 2 -> -1454606139;
                case 3 -> 1615854806;
                case 4 -> -1612715262;
                case 5 -> -1453086236;
                case 6 -> 378709418;
                case 7 -> 1637721525;
                case 8 -> 819698241;
                case 9 -> -1356587857;
                case 10 -> -1136467120;
                case 11 -> -632300905;
                case 12 -> -710520248;
                case 13 -> -964313208;
                case 14 -> 1770416216;
                case 15 -> 1909550521;
                case 16 -> 1343965569;
                case 17 -> -2112270494;
                case 18 -> -1821878846;
                case 19 -> 1730712860;
                case 20 -> -1860002146;
                case 21 -> 113804700;
                case 22 -> 1700910340;
                case 23 -> 2066491233;
                case 24 -> -420189678;
                case 25 -> 1974218870;
                case 26 -> -254616570;
                case 27 -> 938635877;
                case 28 -> 1350038601;
                case 29 -> -1433857335;
                case 30 -> -1496452295;
                case 31 -> 206641804;
                case 32 -> 1129098429;
                case 33 -> -147615948;
                case 34 -> -217005396;
                case 35 -> 1037537385;
                case 36 -> 80723745;
                case 37 -> 2039898094;
                case 38 -> -160801584;
                case 39 -> 1042551445;
                case 40 -> -397783778;
                case 41 -> 320394558;
                case 42 -> 1298885337;
                case 43 -> 67984102;
                case 44 -> -1298030653;
                case 45 -> 417690927;
                case 46 -> 1162592679;
                case 47 -> -1810279115;
                case 48 -> -6033382;
                case 49 -> -983962374;
                case 50 -> 1337197661;
                case 51 -> 2019265827;
                case 52 -> -1818126111;
                case 53 -> -1074422924;
                case 54 -> 1439780017;
                case 55 -> -61067941;
                case 56 -> -559172499;
                case 57 -> -1163115899;
                case 58 -> 1459884565;
                case 59 -> 810729285;
                case 60 -> -892429492;
                case 61 -> -304702416;
                case 62 -> -1764048121;
                case 63 -> -32636365;
                case 64 -> -47207459;
                case 65 -> -279785235;
                case 66 -> 1142667499;
                case 67 -> -1684764048;
                case 68 -> -1873060320;
                case 69 -> 167976713;
                case 70 -> -1364621114;
                case 71 -> -367001831;
                case 72 -> -1517710803;
                case 73 -> 1761163730;
                case 74 -> -1085808850;
                case 75 -> 2110730592;
                case 76 -> -127172274;
                case 77 -> 1904281356;
                case 78 -> -772382517;
                case 79 -> 831081809;
                case 80 -> 1987567770;
                case 81 -> -517606247;
                case 82 -> 1694116118;
                case 83 -> -45158937;
                case 84 -> 484377922;
                case 85 -> 1291446838;
                case 86 -> 1258688759;
                case 87 -> -639902915;
                case 88 -> -2003162794;
                case 89 -> -1776971962;
                case 90 -> 1903996732;
                case 91 -> -1924746673;
                case 92 -> 2141590438;
                case 93 -> -1329753225;
                case 94 -> -2084125126;
                case 95 -> 1736029840;
                case 96 -> -1431648207;
                case 97 -> -1609501827;
                case 98 -> 627808811;
                case 99 -> -47015725;
                case 100 -> -262729819;
                case 101 -> -203384226;
                case 102 -> 2101367908;
                case 103 -> 2062349248;
                case 104 -> -1328554216;
                case 105 -> 428918499;
                case 106 -> -404848078;
                case 107 -> 16107021;
                case 108 -> 486606184;
                case 109 -> -538376392;
                case 110 -> -572441465;
                case 111 -> -853268925;
                case 112 -> 1151182418;
                case 113 -> 549443088;
                case 114 -> 510369343;
                case 115 -> -1751780076;
                case 116 -> 997481204;
                case 117 -> 1455097589;
                case 118 -> -1485666961;
                case 119 -> 747989034;
                case 120 -> -56358316;
                case 121 -> 959354498;
                case 122 -> -831599709;
                case 123 -> -793345133;
                case 124 -> -444869406;
                case 125 -> 1354214120;
                case 126 -> 884764262;
                case 127 -> -1685456644;
                case 128 -> -1012819951;
                case 129 -> -590764031;
                case 130 -> 1581145799;
                case 131 -> -1825239926;
                case 132 -> 1472197353;
                case 133 -> -1589656156;
                case 134 -> 1445323341;
                case 135 -> -1240180237;
                case 136 -> -1061830294;
                case 137 -> 459636703;
                case 138 -> 943178618;
                case 139 -> 831103591;
                case 140 -> -1068593403;
                case 141 -> -1005794145;
                case 142 -> 1138279158;
                case 143 -> 343085809;
                case 144 -> 53240707;
                case 145 -> 7406715;
                case 146 -> -1530006695;
                case 147 -> -892564604;
                case 148 -> 788585995;
                case 149 -> 303154743;
                case 150 -> -1556805751;
                case 151 -> 1960964750;
                case 152 -> 767339897;
                case 153 -> 379673183;
                case 154 -> -335301588;
                case 155 -> -1316778061;
                case 156 -> 121220318;
                case 157 -> 550918656;
                case 158 -> 211592149;
                case 159 -> 370929136;
                case 160 -> 1045776213;
                case 161 -> -911694373;
                case 162 -> -1308906090;
                case 163 -> 1402526743;
                case 164 -> -2018117954;
                case 165 -> -1149379841;
                case 166 -> 1440891682;
                case 167 -> -770736222;
                case 168 -> 1490016490;
                case 169 -> -1773540960;
                case 170 -> -1920447941;
                case 171 -> 1763538522;
                case 172 -> 443143565;
                case 173 -> -655593654;
                case 174 -> 1692718263;
                case 175 -> 914860456;
                case 176 -> 740675020;
                case 177 -> -245631354;
                case 178 -> 182807335;
                case 179 -> -2118568663;
                case 180 -> -1549554196;
                case 181 -> 784090990;
                case 182 -> 1965154923;
                case 183 -> 264992911;
                case 184 -> 587234480;
                case 185 -> -1903336365;
                case 186 -> -1476007750;
                case 187 -> 1659525010;
                case 188 -> -185615832;
                case 189 -> -2064326788;
                case 190 -> -1974943992;
                case 191 -> -1753866613;
                case 192 -> 297702885;
                case 193 -> 939237670;
                case 194 -> -618732348;
                case 195 -> 192324568;
                case 196 -> -579476921;
                case 197 -> -1162455303;
                case 198 -> 1092124799;
                case 199 -> -1073113236;
                case 200 -> 2101925856;
                case 201 -> -1209070261;
                case 202 -> -547688433;
                case 203 -> -1699736461;
                case 204 -> 248242263;
                case 205 -> -2142581234;
                case 206 -> 1326630569;
                case 207 -> -469899363;
                case 208 -> -414176590;
                case 209 -> 1850615153;
                case 210 -> -690029124;
                case 211 -> -865132351;
                case 212 -> 846575035;
                case 213 -> 659547685;
                case 214 -> -926066517;
                case 215 -> 1968103453;
                case 216 -> -976292098;
                case 217 -> 194625394;
                case 218 -> -863298557;
                case 219 -> 887390609;
                case 220 -> 428765878;
                case 221 -> -1914029348;
                case 222 -> -1242787548;
                case 223 -> 684358090;
                case 224 -> -320351571;
                case 225 -> -1820042257;
                case 226 -> 1126241531;
                case 227 -> -375087585;
                case 228 -> -447524940;
                case 229 -> 372570842;
                case 230 -> -1861184095;
                case 231 -> 2124527790;
                case 232 -> 997951259;
                case 233 -> 964066200;
                case 234 -> 1253753948;
                case 235 -> -812747523;
                case 236 -> 1686835384;
                case 237 -> -815821359;
                case 238 -> 289366231;
                case 239 -> 2013146180;
                case 240 -> 1276140158;
                case 241 -> -510521334;
                case 242 -> -2001054565;
                case 243 -> 1466964978;
                case 244 -> -1492927901;
                case 245 -> 1915439304;
                case 246 -> 26582901;
                case 247 -> -1080168072;
                case 248 -> -991646656;
                case 249 -> 285670163;
                case 250 -> 966670542;
                case 251 -> 227202708;
                case 252 -> -174022961;
                case 253 -> -1766117420;
                case 254 -> -79144001;
                case 255 -> -1984409395;
                default -> -1555634059;
            });
        } while (n != n2);
        Cipher cipher = Cipher.getInstance("DES/CBC/PKCS5Padding");
        cipher.init(2, (Key)SecretKeyFactory.getInstance("DES").generateSecret(new DESKeySpec((byte[])objectArray)), new IvParameterSpec(new byte[8]));
        byArray = cipher.doFinal(byArray);
        n2 = byArray.length;
        MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
        messageDigest.reset();
        n = n2 - 32;
        messageDigest.update(byArray, 0, n);
        objectArray = messageDigest.digest();
        int n3 = 0;
        int n4 = 0;
        int n5 = 0;
        do {
            n4 |= byArray[n + n3] ^ objectArray[n3];
        } while (++n3 != 32);
        if (n4 == 0) {
            objectArray = new Object[19];
            n2 = n;
            n = 0;
            do {
                n3 = byArray[n++] & 0xFF | (byArray[n++] & 0xFF) << 8;
                byte[] byArray2 = new byte[n3];
                System.arraycopy(byArray, n, byArray2, 0, n3);
                objectArray[n5++] = (byte)new String(byArray2, "UTF-8").intern();
            } while ((n += n3) != n2);
            Object[] objectArray2 = new Object[]{objectArray[2], objectArray[6], objectArray[1], objectArray[7], objectArray[17], objectArray[4], objectArray[10], objectArray[13], objectArray[12], objectArray[11], objectArray[0], objectArray[9], objectArray[18], objectArray[16], objectArray[3], objectArray[14], objectArray[8], objectArray[15], objectArray[5]};
            Object[] objectArray3 = new Object[]{objectArray[6], objectArray[7], objectArray[8], objectArray[0], objectArray[14], objectArray[4], objectArray[11], objectArray[3], objectArray[15], objectArray[5], objectArray[13], objectArray[18], objectArray[9], objectArray[12], objectArray[10], objectArray[16], objectArray[17], objectArray[2], objectArray[1]};
            Object[] objectArray4 = new Object[]{objectArray[8], objectArray[1], objectArray[11], objectArray[0], objectArray[2], objectArray[9], objectArray[5], objectArray[7], objectArray[17], objectArray[16], objectArray[15], objectArray[6], objectArray[12], objectArray[10], objectArray[18], objectArray[13], objectArray[14], objectArray[3], objectArray[4]};
            Object[] objectArray5 = new Object[]{objectArray[9], objectArray[12], objectArray[7], objectArray[16], objectArray[13], objectArray[1], objectArray[8], objectArray[17], objectArray[3], objectArray[0], objectArray[15], objectArray[10], objectArray[2], objectArray[11], objectArray[4], objectArray[14], objectArray[5], objectArray[6], objectArray[18]};
            Object[] objectArray6 = new Object[]{objectArray[1], objectArray[14], objectArray[16], objectArray[6], objectArray[13], objectArray[2], objectArray[9], objectArray[5], objectArray[10], objectArray[15], objectArray[0], objectArray[8], objectArray[17], objectArray[4], objectArray[11], objectArray[18], objectArray[7], objectArray[3], objectArray[12]};
            Object[] objectArray7 = new Object[]{objectArray[7], objectArray[6], objectArray[10], objectArray[5], objectArray[0], objectArray[8], objectArray[4], objectArray[17], objectArray[18], objectArray[2], objectArray[3], objectArray[14], objectArray[13], objectArray[16], objectArray[1], objectArray[12], objectArray[15], objectArray[11], objectArray[9]};
            Object[] objectArray8 = new Object[]{objectArray[3], objectArray[11], objectArray[2], objectArray[6], objectArray[7], objectArray[8], objectArray[0], objectArray[13], objectArray[4], objectArray[15], objectArray[14], objectArray[1], objectArray[18], objectArray[12], objectArray[17], objectArray[10], objectArray[9], objectArray[16], objectArray[5]};
            Object[] objectArray9 = new Object[]{objectArray[6], objectArray[4], objectArray[13], objectArray[17], objectArray[16], objectArray[7], objectArray[8], objectArray[3], objectArray[11], objectArray[9], objectArray[0], objectArray[18], objectArray[15], objectArray[14], objectArray[12], objectArray[1], objectArray[10], objectArray[5], objectArray[2]};
            l = objectArray2;
            r = objectArray3;
            p = objectArray4;
            q = objectArray5;
            m = objectArray6;
            o = objectArray7;
            BaritoneFix.n = objectArray8;
            s = objectArray9;
        }
    }

    private static Object f(char c) {
        return ((Object[])l)[c];
    }
}
