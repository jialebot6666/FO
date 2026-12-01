/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.door.hunt.AddonTemplate
 *  com.door.hunt.hud.ElytraFinderStatusHud
 *  com.door.hunt.pathing.PathManagers
 *  com.seedfinding.mcbiome.source.BiomeSource
 *  com.seedfinding.mcbiome.source.EndBiomeSource
 *  com.seedfinding.mccore.rand.ChunkRand
 *  com.seedfinding.mccore.util.block.BlockRotation
 *  com.seedfinding.mccore.util.data.Pair
 *  com.seedfinding.mccore.util.pos.BPos
 *  com.seedfinding.mccore.util.pos.CPos
 *  com.seedfinding.mccore.version.MCVersion
 *  com.seedfinding.mcfeature.structure.EndCity
 *  com.seedfinding.mcfeature.structure.generator.Generator$ILootType
 *  com.seedfinding.mcfeature.structure.generator.structure.EndCityGenerator
 *  com.seedfinding.mcfeature.structure.generator.structure.EndCityGenerator$LootType
 *  com.seedfinding.mcnoise.simplex.SimplexNoiseSampler
 *  com.seedfinding.mcseed.lcg.LCG
 *  com.seedfinding.mcseed.rand.JRand
 *  com.seedfinding.mcterrain.TerrainGenerator
 *  com.seedfinding.mcterrain.terrain.EndTerrainGenerator
 *  java.lang.Record
 *  java.lang.runtime.ObjectMethods
 *  meteordevelopment.meteorclient.events.world.TickEvent$Pre
 *  meteordevelopment.meteorclient.gui.GuiTheme
 *  meteordevelopment.meteorclient.gui.widgets.WWidget
 *  meteordevelopment.meteorclient.gui.widgets.containers.WSection
 *  meteordevelopment.meteorclient.gui.widgets.pressable.WButton
 *  meteordevelopment.meteorclient.settings.BoolSetting$Builder
 *  meteordevelopment.meteorclient.settings.DoubleSetting$Builder
 *  meteordevelopment.meteorclient.settings.IntSetting$Builder
 *  meteordevelopment.meteorclient.settings.Setting
 *  meteordevelopment.meteorclient.settings.SettingGroup
 *  meteordevelopment.meteorclient.settings.StringListSetting$Builder
 *  meteordevelopment.meteorclient.settings.StringSetting$Builder
 *  meteordevelopment.meteorclient.systems.modules.Module
 *  meteordevelopment.meteorclient.utils.Utils
 *  meteordevelopment.meteorclient.utils.player.FindItemResult
 *  meteordevelopment.meteorclient.utils.player.InvUtils
 *  meteordevelopment.orbit.EventHandler
 *  net.minecraft.class_1268
 *  net.minecraft.class_1297
 *  net.minecraft.class_1299
 *  net.minecraft.class_1304
 *  net.minecraft.class_1533
 *  net.minecraft.class_1542
 *  net.minecraft.class_1657
 *  net.minecraft.class_1703
 *  net.minecraft.class_1707
 *  net.minecraft.class_1713
 *  net.minecraft.class_1723
 *  net.minecraft.class_1733
 *  net.minecraft.class_1747
 *  net.minecraft.class_1792
 *  net.minecraft.class_1799
 *  net.minecraft.class_1802
 *  net.minecraft.class_1887
 *  net.minecraft.class_1890
 *  net.minecraft.class_1893
 *  net.minecraft.class_1922
 *  net.minecraft.class_2246
 *  net.minecraft.class_2248
 *  net.minecraft.class_2338
 *  net.minecraft.class_2338$class_2339
 *  net.minecraft.class_2350
 *  net.minecraft.class_2378
 *  net.minecraft.class_238
 *  net.minecraft.class_2382
 *  net.minecraft.class_239
 *  net.minecraft.class_243
 *  net.minecraft.class_2480
 *  net.minecraft.class_2596
 *  net.minecraft.class_2680
 *  net.minecraft.class_2741
 *  net.minecraft.class_2769
 *  net.minecraft.class_2828$class_2831
 *  net.minecraft.class_2848
 *  net.minecraft.class_2848$class_2849
 *  net.minecraft.class_2902$class_2903
 *  net.minecraft.class_2960
 *  net.minecraft.class_3965
 *  net.minecraft.class_5819
 *  net.minecraft.class_5820
 *  net.minecraft.class_5822
 *  net.minecraft.class_6880
 *  net.minecraft.class_6910$class_6912
 *  net.minecraft.class_6910$class_6914
 *  net.minecraft.class_7923
 *  net.minecraft.class_7924
 *  net.minecraft.class_9288
 *  net.minecraft.class_9334
 */
package com.door.hunt.modules;

import com.door.hunt.AddonTemplate;
import com.door.hunt.hud.ElytraFinderStatusHud;
import com.door.hunt.modules.ElytraApproachSafety22;
import com.door.hunt.modules.ElytraDirectionFilterV2;
import com.door.hunt.modules.ElytraFlightUi20;
import com.door.hunt.modules.ElytraSafeEscape;
import com.door.hunt.modules.ElytraSearchFallback;
import com.door.hunt.modules.ElytraVisitedFix;
import com.door.hunt.modules.ElytraVisitedUi22;
import com.door.hunt.modules.LowYSafetyLogout;
import com.door.hunt.modules.StorageRecovery;
import com.door.hunt.modules.StorageReturn;
import com.door.hunt.pathing.PathManagers;
import com.seedfinding.mcbiome.source.BiomeSource;
import com.seedfinding.mcbiome.source.EndBiomeSource;
import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.util.block.BlockRotation;
import com.seedfinding.mccore.util.data.Pair;
import com.seedfinding.mccore.util.pos.BPos;
import com.seedfinding.mccore.util.pos.CPos;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mcfeature.structure.EndCity;
import com.seedfinding.mcfeature.structure.generator.Generator;
import com.seedfinding.mcfeature.structure.generator.structure.EndCityGenerator;
import com.seedfinding.mcnoise.simplex.SimplexNoiseSampler;
import com.seedfinding.mcseed.lcg.LCG;
import com.seedfinding.mcseed.rand.JRand;
import com.seedfinding.mcterrain.TerrainGenerator;
import com.seedfinding.mcterrain.terrain.EndTerrainGenerator;
import java.lang.invoke.MethodHandle;
import java.lang.runtime.ObjectMethods;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.Key;
import java.security.MessageDigest;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.DESKeySpec;
import javax.crypto.spec.IvParameterSpec;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.class_1268;
import net.minecraft.class_1297;
import net.minecraft.class_1299;
import net.minecraft.class_1304;
import net.minecraft.class_1533;
import net.minecraft.class_1542;
import net.minecraft.class_1657;
import net.minecraft.class_1703;
import net.minecraft.class_1707;
import net.minecraft.class_1713;
import net.minecraft.class_1723;
import net.minecraft.class_1733;
import net.minecraft.class_1747;
import net.minecraft.class_1792;
import net.minecraft.class_1799;
import net.minecraft.class_1802;
import net.minecraft.class_1887;
import net.minecraft.class_1890;
import net.minecraft.class_1893;
import net.minecraft.class_1922;
import net.minecraft.class_2246;
import net.minecraft.class_2248;
import net.minecraft.class_2338;
import net.minecraft.class_2350;
import net.minecraft.class_2378;
import net.minecraft.class_238;
import net.minecraft.class_2382;
import net.minecraft.class_239;
import net.minecraft.class_243;
import net.minecraft.class_2480;
import net.minecraft.class_2596;
import net.minecraft.class_2680;
import net.minecraft.class_2741;
import net.minecraft.class_2769;
import net.minecraft.class_2828;
import net.minecraft.class_2848;
import net.minecraft.class_2902;
import net.minecraft.class_2960;
import net.minecraft.class_3965;
import net.minecraft.class_5819;
import net.minecraft.class_5820;
import net.minecraft.class_5822;
import net.minecraft.class_6880;
import net.minecraft.class_6910;
import net.minecraft.class_7923;
import net.minecraft.class_7924;
import net.minecraft.class_9288;
import net.minecraft.class_9334;

/*
 * Illegal identifiers - consider using --renameillegalidents true
 */
public class ElytraCollectorModule
extends Module {
    private static final MCVersion a;
    private volatile SimplexNoiseSampler b;
    private volatile class_5822 c;
    private final SettingGroup d;
    private final SettingGroup e;
    private final Setting<String> f;
    private final Setting<Integer> g;
    private final Setting<Integer> h;
    private final Setting<Integer> i;
    private final Setting<Integer> j;
    private final Setting<Double> k;
    private final Setting<Double> l;
    private final Setting<Double> m;
    private final Setting<Double> n;
    private final Setting<List<String>> o;
    private final Setting<List<String>> p;
    private final Setting<Boolean> q;
    private final Setting<Boolean> r;
    private final SettingGroup s;
    private final Setting<Integer> t;
    private final Setting<List<String>> u;
    private final Setting<Boolean> v;
    private final Setting<Integer> w;
    private State x;
    private CollectStep y;
    private final List<ShipTarget> z;
    private int aa;
    private volatile Thread ab;
    private volatile boolean ac;
    private volatile int ad;
    private ShipTarget ae;
    private ShipWaypoints af;
    private int ag;
    private int ah;
    private long ai;
    private boolean aj;
    private boolean ak;
    private class_2338 al;
    private int am;
    private int an;
    private boolean ao;
    private final Set<String> ap;
    private int aq;
    private class_2350 ar;
    private int as;
    private boolean at;
    private boolean au;
    private boolean av;
    private int aw;
    private boolean ax;
    private boolean ay;
    private int az;
    private boolean ba;
    private double bb;
    private float bc;
    private int bd;
    private int be;
    private StoragePhase bf;
    private int bg;
    private int bh;
    private class_2338 bi;
    private class_2338 bj;
    private boolean bk;
    private int bl;
    private int bm;
    private int bn;
    private boolean bo;
    private boolean bp;
    private StoragePhase bq;
    private int br;
    private List<class_2338> bs;
    private int bt;
    private int bu;
    private int bv;
    private final ArrayDeque<MoveOp> bw;
    private int bx;
    private int by;
    private int bz;
    private int ca;
    private int cb;
    private int cc;
    private int cd;
    private int ce;
    private int cf;
    private int cg;
    private int ch;
    private int ci;
    private int cj;
    private final Set<class_1792> ck;
    private int cl;
    private int cm;
    private int cn;
    private int co;
    private boolean cp;
    private boolean cq;
    private int cr;
    private int cs;
    private int ct;
    private boolean cu;
    private boolean cv;
    private boolean cw;
    private final Object cx;
    static Object cz;
    static Object da;
    static Object db;
    static Object dc;
    static Object dd;
    static Object de;
    static Object cy;
    static Object df;
    private final Setting startClimbAngle;
    private final Setting cruiseClimbAngle;
    private final Setting cruiseGlideAngle;
    private final SettingGroup t18DirectionGroup;
    private final Setting t18North;
    private final Setting t18South;
    private final Setting t18East;
    private final Setting t18West;
    private final SettingGroup t19VisitedGroup;
    private final Setting t19IgnoreVisited;

    private static SimplexNoiseSampler a(long worldSeed) {
        JRand rand = new JRand(worldSeed);
        rand.advance(LCG.JAVA.combine(17292L));
        return new SimplexNoiseSampler(rand);
    }

    public ElytraCollectorModule() {
        super(AddonTemplate.CATEGORY, "\u9798\u7fc5\u6536\u96c6\u5668", (String)ElytraCollectorModule.eb((char)2134114305));
        this.d = this.settings.getDefaultGroup();
        this.e = this.settings.createGroup((String)ElytraCollectorModule.eb((char)-1288765438));
        this.f = this.d.add((Setting)((StringSetting.Builder)((StringSetting.Builder)((StringSetting.Builder)new StringSetting.Builder().name("\u79cd\u5b50")).description((String)ElytraCollectorModule.eb((char)-367329276))).defaultValue((Object)"-7346913998703726680")).build());
        this.g = this.d.add((Setting)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder().name("\u641c\u7d22\u8303\u56f4")).description((String)ElytraCollectorModule.eb((char)734068743))).defaultValue((Object)5000)).range(320, 100000).sliderRange(320, 20000).build());
        this.h = this.e.add((Setting)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder().name("\u6700\u4f4e\u9ad8\u5ea6")).description((String)ElytraCollectorModule.eb((char)-709689335))).defaultValue((Object)180)).range(100, 300).sliderRange(120, 260).build());
        this.i = this.e.add((Setting)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder().name("\u6700\u9ad8\u9ad8\u5ea6")).description((String)ElytraCollectorModule.eb((char)1788215307))).defaultValue((Object)220)).range(120, 320).sliderRange(140, 300).build());
        this.j = this.e.add((Setting)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder().name("\u62c9\u5347\u9ad8\u5ea6")).description((String)ElytraCollectorModule.eb((char)1204813837))).defaultValue((Object)230)).range(200, 320).sliderRange(200, 300).build());
        this.k = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u4fef\u4ef0\u901f\u5ea6")).description((String)ElytraCollectorModule.eb((char)605880335))).defaultValue(10.0).min(1.0).sliderMax(45.0).build());
        this.l = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u504f\u822a\u901f\u5ea6")).description((String)ElytraCollectorModule.eb((char)865665041))).defaultValue(30.0).min(1.0).sliderMax(90.0).build());
        this.m = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("Kill Aura \u653b\u51fb\u8ddd\u79bb")).description((String)ElytraCollectorModule.eb((char)-1765736429))).defaultValue(3.0).min(1.0).sliderMax(6.0).build());
        this.n = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u70df\u82b1\u95f4\u9694")).description((String)ElytraCollectorModule.eb((char)-1443364843))).defaultValue(2.0).min(0.5).sliderRange(0.5, 10.0).build());
        this.o = this.d.add((Setting)((StringListSetting.Builder)((StringListSetting.Builder)((StringListSetting.Builder)((StringListSetting.Builder)new StringListSetting.Builder().name("\u5df2\u8bbf\u95ee\u672b\u5730\u8239")).description((String)ElytraCollectorModule.eb((char)-907411433))).defaultValue(new ArrayList())).visible(() -> false)).build());
        this.p = this.d.add((Setting)((StringListSetting.Builder)((StringListSetting.Builder)((StringListSetting.Builder)new StringListSetting.Builder().name("\u641c\u7d22\u7ed3\u679c")).description((String)ElytraCollectorModule.eb((char)-1176567783))).defaultValue(new ArrayList())).build());
        this.q = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u5f00\u59cb")).description((String)ElytraCollectorModule.eb((char)1849163803))).defaultValue((Object)false)).onChanged(b -> {
            if (b.booleanValue()) {
                this.c();
            }
        })).build());
        this.r = this.d.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u8c03\u8bd5")).description((String)ElytraCollectorModule.eb((char)540344349))).defaultValue((Object)false)).build());
        this.s = this.settings.createGroup((String)ElytraCollectorModule.eb((char)-1439956962));
        this.t = this.s.add((Setting)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder().name("\u6e05\u4ed3\u4fdd\u7559\u7a7a\u69fd")).description((String)ElytraCollectorModule.eb((char)-1759707104))).defaultValue((Object)3)).range(0, 36).sliderRange(0, 36).build());
        this.u = this.s.add((Setting)((StringListSetting.Builder)((StringListSetting.Builder)((StringListSetting.Builder)new StringListSetting.Builder().name("\u8865\u7ed9\u54c1")).description((String)ElytraCollectorModule.eb((char)-1635516382))).defaultValue(new ArrayList<String>(List.of((String)ElytraCollectorModule.eb((char)-360906717), (String)ElytraCollectorModule.eb((char)-1349582812))))).build());
        this.v = this.s.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u4f4e Y \u9000\u51fa")).description((String)ElytraCollectorModule.eb((char)-219545562))).defaultValue((Object)true)).build());
        this.w = this.s.add((Setting)((IntSetting.Builder)((IntSetting.Builder)((IntSetting.Builder)new IntSetting.Builder().name("\u4f4e Y \u9608\u503c")).description((String)ElytraCollectorModule.eb((char)-1322450904))).defaultValue((Object)30)).range(0, 100).sliderRange(0, 100).build());
        this.x = State.IDLE;
        this.y = CollectStep.TO_P1;
        this.z = Collections.synchronizedList(new ArrayList());
        this.aa = 0;
        this.ac = true;
        this.ad = 0;
        this.ag = 0;
        this.ah = 0;
        this.ai = 0L;
        this.aj = false;
        this.ak = false;
        this.al = null;
        this.am = 0;
        this.an = 0;
        this.ao = false;
        this.ap = Collections.synchronizedSet(new HashSet());
        this.aq = 0;
        this.ar = null;
        this.as = 0;
        this.at = false;
        this.au = false;
        this.av = false;
        this.aw = 0;
        this.ax = false;
        this.ay = false;
        this.az = 0;
        this.ba = false;
        this.bb = 0.0;
        this.bc = 0.0f;
        this.bd = 0;
        this.be = 0;
        this.bf = StoragePhase.NONE;
        this.bg = 0;
        this.bh = -1;
        this.bk = false;
        this.bl = -1;
        this.bm = 0;
        this.bn = 0;
        this.bo = false;
        this.bp = false;
        this.bq = StoragePhase.NONE;
        this.br = 0;
        this.bs = new ArrayList<class_2338>();
        this.bt = 0;
        this.bu = -100;
        this.bv = 0;
        this.bw = new ArrayDeque();
        this.bx = 0;
        this.by = -1;
        this.bz = -1;
        this.ca = 0;
        this.cb = -1;
        this.cc = -1;
        this.cd = -1;
        this.ce = 0;
        this.cf = -1;
        this.cg = 0;
        this.ch = -1;
        this.ci = 0;
        this.cj = 0;
        this.ck = new HashSet<class_1792>();
        this.cl = -1;
        this.cm = 0;
        this.cn = 0;
        this.co = -1;
        this.cp = false;
        this.cq = false;
        this.cr = 0;
        this.cs = 0;
        this.ct = 0;
        this.cu = false;
        this.cv = false;
        this.cw = false;
        this.cx = new Object();
        this.startClimbAngle = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u8d77\u98de\u62c9\u5347\u89d2\u5ea6")).description("\u9996\u6b21\u8d77\u98de\u4ee5\u53ca\u6ed1\u7fd4\u964d\u5230\u6700\u4f4e\u9ad8\u5ea6\u540e\u7684\u91cd\u65b0\u722c\u5347\u89d2\u5ea6\uff08\u5ea6\uff09\u3002\u8fbe\u5230\u6700\u9ad8\u9ad8\u5ea6\u540e\u81ea\u52a8\u5207\u6362\u6ed1\u7fd4\u3002")).defaultValue(45.0).range(5.0, 80.0).sliderRange(5.0, 80.0).build());
        this.cruiseClimbAngle = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u5de1\u822a\u722c\u5347\u89d2\u5ea6")).description("\u957f\u8ddd\u79bb\u5de1\u822a\u5230\u6700\u4f4e\u9ad8\u5ea6\u540e\u4f7f\u7528\u7684\u62ac\u5934\u89d2\u5ea6\uff08\u5ea6\uff09\u3002")).defaultValue(54.77).range(5.0, 80.0).sliderRange(5.0, 80.0).build());
        this.cruiseGlideAngle = this.e.add((Setting)((DoubleSetting.Builder)((DoubleSetting.Builder)new DoubleSetting.Builder().name("\u5de1\u822a\u6ed1\u7fd4\u89d2\u5ea6")).description("\u8fbe\u5230\u6700\u9ad8\u9ad8\u5ea6\u540e\u4f7f\u7528\u7684\u5411\u4e0b\u6ed1\u7fd4\u89d2\u5ea6\uff08\u5ea6\uff09\u3002\u6ed1\u7fd4\u9636\u6bb5\u4e0d\u4f7f\u7528\u70df\u82b1\uff0c\u964d\u5230\u6700\u4f4e\u9ad8\u5ea6\u540e\u91cd\u65b0\u722c\u5347\u3002")).defaultValue(37.72).range(0.0, 70.0).sliderRange(0.0, 70.0).build());
        this.t18DirectionGroup = this.settings.createGroup("\u641c\u7d22\u65b9\u5411");
        this.t18North = this.t18DirectionGroup.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u641c\u7d22\u5317\u65b9")).description("\u5141\u8bb8\u641c\u7d22\u4ee5\u5f00\u59cb\u641c\u7d22\u65f6\u7684\u4f4d\u7f6e\u4e3a\u4e2d\u5fc3\uff0c\u5317\u65b9\uff08-Z\uff09\u6247\u533a\u5185\u7684\u672b\u5730\u8239\u3002")).defaultValue((Object)true)).build());
        this.t18South = this.t18DirectionGroup.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u641c\u7d22\u5357\u65b9")).description("\u5141\u8bb8\u641c\u7d22\u4ee5\u5f00\u59cb\u641c\u7d22\u65f6\u7684\u4f4d\u7f6e\u4e3a\u4e2d\u5fc3\uff0c\u5357\u65b9\uff08+Z\uff09\u6247\u533a\u5185\u7684\u672b\u5730\u8239\u3002")).defaultValue((Object)true)).build());
        this.t18East = this.t18DirectionGroup.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u641c\u7d22\u4e1c\u65b9")).description("\u5141\u8bb8\u641c\u7d22\u4ee5\u5f00\u59cb\u641c\u7d22\u65f6\u7684\u4f4d\u7f6e\u4e3a\u4e2d\u5fc3\uff0c\u4e1c\u65b9\uff08+X\uff09\u6247\u533a\u5185\u7684\u672b\u5730\u8239\u3002")).defaultValue((Object)true)).build());
        this.t18West = this.t18DirectionGroup.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u641c\u7d22\u897f\u65b9")).description("\u5141\u8bb8\u641c\u7d22\u4ee5\u5f00\u59cb\u641c\u7d22\u65f6\u7684\u4f4d\u7f6e\u4e3a\u4e2d\u5fc3\uff0c\u897f\u65b9\uff08-X\uff09\u6247\u533a\u5185\u7684\u672b\u5730\u8239\u3002")).defaultValue((Object)true)).build());
        this.t19VisitedGroup = this.settings.createGroup("\u8bbf\u95ee\u8bb0\u5f55");
        this.t19IgnoreVisited = this.t19VisitedGroup.add((Setting)((BoolSetting.Builder)((BoolSetting.Builder)((BoolSetting.Builder)new BoolSetting.Builder().name("\u5ffd\u7565\u5df2\u8bbf\u95ee\u8bb0\u5f55")).description("\u5f00\u542f\u540e\u91cd\u65b0\u626b\u63cf\u6240\u6709\u9884\u6d4b\u672b\u5730\u8239\uff0c\u4e0d\u4f7f\u7528\u65e7\u7684\u201c\u5df2\u8bbf\u95ee\u8239\u201d\u5217\u8868\u3002\u9002\u5408\u65e7\u7248\u672c\u8bb0\u5f55\u5f02\u5e38\u65f6\u4e34\u65f6\u6062\u590d\u641c\u7d22\u3002")).defaultValue((Object)false)).build());
        ElytraFlightUi20.remove(this.d, this.j);
        ElytraFlightUi20.remove(this.e, this.cruiseClimbAngle);
        ElytraFinderStatusHud.attach((Object)((Object)this));
    }

    public WWidget getWidget(GuiTheme theme) {
        WSection section = theme.section((String)ElytraCollectorModule.eb((char)263651369), true);
        WButton clear = (WButton)section.add((WWidget)theme.button((String)ElytraCollectorModule.eb((char)1435893802))).expandX().widget();
        clear.action = () -> {
            List list = (List)this.o.get();
            synchronized (list) {
                ((List)this.o.get()).clear();
            }
            this.info((String)ElytraCollectorModule.eb((char)-607059841), new Object[0]);
        };
        ElytraVisitedUi22.enhance((Object)this, theme, section);
        return section;
    }

    public void onDeactivate() {
        this.ac = true;
        ++this.ad;
        this.ab = null;
        this.x = State.IDLE;
        this.z.clear();
        this.ao = false;
        this.ba = false;
        this.bc = 0.0f;
        this.bd = 0;
        this.bf = StoragePhase.NONE;
        this.bg = 0;
        this.bl = -1;
        this.b();
        this.cw();
        PathManagers.get().stop();
    }

    private void b() {
        this.bw.clear();
        this.bx = 0;
        this.by = -1;
        this.bz = -1;
        this.ca = 0;
        this.cb = -1;
        this.cc = -1;
        this.cd = -1;
        this.ce = 0;
        this.cf = -1;
        this.cg = 0;
        this.ch = -1;
        this.ci = 0;
        this.cj = 0;
        this.ck.clear();
        this.cl = -1;
        this.cm = 0;
        this.cn = 0;
        this.cp = false;
        this.cs = 0;
        this.ct = 0;
        this.cw = false;
    }

    private void c() {
        if (this.x != State.IDLE && this.x != State.DONE) {
            this.q.set((Object)false);
            return;
        }
        this.x = State.SEARCHING;
        this.aq = 0;
        this.ar = null;
        this.ba = false;
        this.bc = 0.0f;
        this.bd = 0;
        this.bf = StoragePhase.NONE;
        this.bg = 0;
        this.bl = -1;
        this.info("\u5f00\u59cb\u641c\u7d22\u672b\u5730\u57ce (\u8303\u56f4=" + String.valueOf(this.g.get()) + " \u65b9\u5757)...", new Object[0]);
        if (((Boolean)this.r.get()).booleanValue()) {
            this.info("\u8c03\u8bd5\u65e5\u5fd7\u6587\u4ef6: " + String.valueOf(this.cl().toAbsolutePath()), new Object[0]);
        }
        this.d();
    }

    private void d() {
        this.ac = false;
        int gen = ++this.ad;
        Thread t = new Thread(() -> this.e(gen), (String)ElytraCollectorModule.eb((char)-1853947861));
        t.setDaemon(true);
        this.ab = t;
        t.start();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void e(int generation) {
        block18: {
            try {
                if (this.ac || generation != this.ad) {
                    return;
                }
                this.ai = this.dn((String)this.f.get());
                EndCity endCity = new EndCity(a);
                EndCityGenerator generator = new EndCityGenerator(a);
                ChunkRand rand = new ChunkRand();
                EndBiomeSource biomeSource = new EndBiomeSource(a, this.ai);
                this.b = ElytraCollectorModule.a(this.ai);
                this.c = new class_5822((class_5819)new class_5820(this.ai), 0.25, 0.25, 80.0, 160.0, 4.0);
                EndTerrainGenerator terrainGen = new EndTerrainGenerator((BiomeSource)biomeSource);
                int px = (int)Math.floor(this.mc.field_1724.method_23317());
                int pz = (int)Math.floor(this.mc.field_1724.method_23321());
                int spacing = endCity.getSpacing();
                int range = (Integer)this.g.get() + this.aq * 500;
                int regionRange = range / (spacing * 16) + 1;
                int prx = Math.floorDiv(px >> 4, spacing);
                int prz = Math.floorDiv(pz >> 4, spacing);
                ArrayList<ShipTarget> found = new ArrayList<ShipTarget>();
                for (int drx = -regionRange; drx <= regionRange; ++drx) {
                    if (this.ac || generation != this.ad) {
                        return;
                    }
                    for (int drz = -regionRange; drz <= regionRange; ++drz) {
                        ShipTarget t;
                        int rx = prx + drx;
                        int rz = prz + drz;
                        CPos city = endCity.getInRegion(this.ai, rx, rz, rand);
                        if (city == null || !endCity.canSpawn(city, (BiomeSource)biomeSource) || !endCity.canGenerate(city, (TerrainGenerator)terrainGen)) continue;
                        generator.generate((TerrainGenerator)terrainGen, city.getX(), city.getZ(), rand);
                        boolean hasShip = generator.hasShip();
                        if (hasShip && (t = this.f(generator, city)) != null && !this.co(t.d) && !this.ap.contains(this.cn(t.d))) {
                            found.add(t);
                            if (((Boolean)this.r.get()).booleanValue()) {
                                this.cm("ship city=(" + city.getX() + "," + city.getZ() + ") head=(" + t.d.method_10263() + "," + t.d.method_10264() + "," + t.d.method_10260() + ") facing=" + String.valueOf(t.b) + " E=" + String.format((String)ElytraCollectorModule.eb((char)540344364), this.ce(city.getX() * 16 + 8, city.getZ() * 16 + 8)));
                            }
                        }
                        generator.reset();
                    }
                }
                if (this.ac || generation != this.ad) {
                    return;
                }
                ElytraSearchFallback.rebuildIfEmpty((Object)this, found, this.ai, px, pz, range);
                ElytraDirectionFilterV2.filter(found, this.t18North, this.t18South, this.t18East, this.t18West, px, pz);
                found.sort(Comparator.comparingInt(s -> (s.d.method_10263() - px) * (s.d.method_10263() - px) + (s.d.method_10260() - pz) * (s.d.method_10260() - pz)));
                this.z.clear();
                this.z.addAll(found);
                this.aa = 0;
                List list = (List)this.p.get();
                synchronized (list) {
                    ((List)this.p.get()).clear();
                    for (ShipTarget t : found) {
                        ((List)this.p.get()).add(t.d.method_10263() + "," + t.d.method_10264() + "," + t.d.method_10260() + "," + String.valueOf(t.b));
                    }
                }
                this.info("\u627e\u5230 " + this.z.size() + " \u8258\u5e26\u8239\u672b\u5730\u57ce (\u5df2\u6392\u9664\u9ed1\u540d\u5355, \u8303\u56f4=" + range + ").", new Object[0]);
                if (this.z.isEmpty()) {
                    if (this.aq < 10) {
                        ++this.aq;
                        this.info("\u8303\u56f4\u5185\u6ca1\u6709\u672b\u5730\u8239\uff0c\u6269\u5927\u8303\u56f4 +" + this.aq * 500 + " \u683c\u91cd\u65b0\u641c\u7d22...", new Object[0]);
                        this.d();
                    } else {
                        this.aq = 0;
                        this.p((String)ElytraCollectorModule.eb((char)464060461));
                    }
                } else {
                    this.aq = 0;
                    if (this.x == State.SEARCHING) {
                        this.ay = false;
                        this.x = State.RISING;
                        this.ag = 0;
                    }
                }
            }
            catch (Exception e) {
                if (this.ac || generation != this.ad) break block18;
                this.error("\u641c\u7d22\u5931\u8d25: " + e.getMessage(), new Object[0]);
                this.x = State.IDLE;
                this.q.set((Object)false);
            }
        }
    }

    private ShipTarget f(EndCityGenerator generator, CPos chunk) {
        try {
            class_2338 itemFrame = null;
            int sternX = 0;
            int sternZ = 0;
            int sternCount = 0;
            for (Pair p : generator.getChestsPos()) {
                Generator.ILootType lt = (Generator.ILootType)p.getFirst();
                BPos b = (BPos)p.getSecond();
                if (lt == EndCityGenerator.LootType.SHIP_ELYTRA) {
                    itemFrame = new class_2338(b.getX(), b.getY(), b.getZ());
                    continue;
                }
                if (lt != EndCityGenerator.LootType.SHIP_SENTRY_2 && lt != EndCityGenerator.LootType.SHIP_SENTRY_3) continue;
                sternX += b.getX();
                sternZ += b.getZ();
                ++sternCount;
            }
            if (itemFrame == null || sternCount == 0) {
                return null;
            }
            int dx = sternX / sternCount - itemFrame.method_10263();
            int dz = sternZ / sternCount - itemFrame.method_10260();
            class_2350 behind = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? class_2350.field_11034 : class_2350.field_11039) : (dz > 0 ? class_2350.field_11035 : class_2350.field_11043);
            class_2350 facing = behind.method_10153();
            class_2338 head = itemFrame.method_10079(facing, 7).method_10079(class_2350.field_11036, 3);
            return new ShipTarget(chunk, head, facing);
        }
        catch (Exception e) {
            return null;
        }
    }

    private void g() {
        if (this.aa >= this.z.size()) {
            this.p((String)ElytraCollectorModule.eb((char)112853038));
            return;
        }
        this.ae = this.z.get(this.aa);
        this.af = ShipWaypoints.j(this.ae.d, this.ae.b);
        this.aj = false;
        this.ak = false;
        this.au = false;
        this.av = false;
        this.aw = 0;
        this.al = null;
        this.am = 0;
        this.an = 0;
        this.ay = false;
        this.ba = false;
        this.be = 0;
        this.ag = 0;
        this.info("\u98de\u5411\u6700\u8fd1\u672a\u53bb\u8fc7\u7684\u8239 \u8fd1\u4f3c\u9f99\u5934=" + String.valueOf(this.ae.d) + " \u671d\u5411=" + String.valueOf(this.ae.b), new Object[0]);
        this.x = State.FLYING;
    }

    @EventHandler
    private void h(TickEvent.Pre event) {
        try {
            if (this.mc.field_1724 == null || this.mc.field_1687 == null) {
                return;
            }
            ++this.ag;
            if (this.x != State.IDLE && this.x != State.DONE && ((Boolean)this.v.get()).booleanValue() && this.mc.field_1724.method_23318() < (double)((Integer)this.w.get()).intValue()) {
                this.warning("Y=" + String.format((String)ElytraCollectorModule.eb((char)133824559), this.mc.field_1724.method_23318()) + " \u4f4e\u4e8e\u9608\u503c " + String.valueOf(this.w.get()) + "\uff0c\u4efb\u52a1\u5df2\u505c\u6b62.", new Object[0]);
                LowYSafetyLogout.trigger((Object)this, (String)ElytraCollectorModule.eb((char)383516720));
                return;
            }
            if (this.ao) {
                return;
            }
            if (this.bf != StoragePhase.NONE) {
                this.u();
                return;
            }
            if (StorageReturn.tick((Object)this)) {
                return;
            }
            switch (this.x.ordinal()) {
                case 2: {
                    this.i();
                    break;
                }
                case 3: {
                    this.j();
                    break;
                }
                case 4: {
                    this.k();
                    break;
                }
                case 5: {
                    this.m();
                    break;
                }
            }
        }
        catch (Throwable t) {
            this.error("\u4efb\u52a1\u5f02\u5e38: " + String.valueOf(t), new Object[0]);
            t.printStackTrace();
            this.o((String)ElytraCollectorModule.eb((char)1877213233));
        }
    }

    private void i() {
        if (this.ba && ElytraSafeEscape.tick((Object)this)) {
            return;
        }
        if (!this.ba && this.ag > 400) {
            this.error((String)ElytraCollectorModule.eb((char)-670367694), new Object[0]);
            this.x = State.IDLE;
            this.q.set((Object)false);
            this.cw();
            return;
        }
        if (this.mc.field_1724.method_24828() && this.ag <= 2) {
            this.r();
            if (this.bf != StoragePhase.NONE) {
                return;
            }
        }
        if (this.ba) {
            ++this.bd;
            if (this.cr == 0) {
                this.db(this.bc, this.mc.field_1724.method_36455());
            } else {
                this.da(this.cy(this.af.j), 37.72f);
            }
        } else if (this.ar != null) {
            this.cx(this.ar);
        }
        if (!this.ba || this.cr != 1) {
            this.mc.field_1724.method_36457(-((float)((Double)this.startClimbAngle.get()).doubleValue()));
        }
        this.mc.field_1690.field_1894.method_23481(true);
        if (!this.mc.field_1724.method_6128()) {
            if (this.mc.field_1724.method_24828()) {
                PathManagers.get().stop();
                this.mc.field_1724.method_6043();
            } else if (this.ag % 4 == 0) {
                this.mc.field_1724.field_3944.method_52787((class_2596)new class_2848((class_1297)this.mc.field_1724, class_2848.class_2849.field_12982));
            }
            return;
        }
        if (!this.ay) {
            this.cv();
            this.ay = true;
            this.az = this.ag;
        } else if (!(this.ba && this.cr == 1 || (long)(this.ag - this.az) < Math.max(1L, Math.round((Double)this.n.get() * 20.0)))) {
            this.cv();
            this.az = this.ag;
        }
        if (this.ba) {
            class_2338 lp = this.af.j;
            if (this.cr == 0) {
                if (this.mc.field_1724.method_23318() >= (double)(lp.method_10264() + 25) || this.bd > 600) {
                    this.cr = 1;
                    this.bd = 0;
                    this.info((String)ElytraCollectorModule.eb((char)-642449357), new Object[0]);
                }
            } else if (this.cz(lp) <= 3.0 || this.bd > 600) {
                this.cw();
                this.ba = false;
                this.cr = 0;
                this.bd = 0;
                this.info((String)ElytraCollectorModule.eb((char)-730922956), new Object[0]);
                this.x = State.LANDING;
                this.ag = 0;
            }
        } else if (this.mc.field_1724.method_23318() >= (double)((Integer)this.i.get()).intValue()) {
            if (this.z.isEmpty()) {
                this.mc.field_1724.method_36457(-20.0f);
                this.mc.field_1690.field_1894.method_23481(true);
            } else {
                this.cw();
                this.ay = false;
                this.g();
            }
        }
    }

    /*
     * Unable to fully structure code
     * Enabled aggressive block sorting
     */
    private void j() {
        block26: {
            block25: {
                if (!this.mc.field_1724.method_6128()) {
                    if (this.mc.field_1724.method_24828()) {
                        this.ay = false;
                        this.ar = null;
                        this.x = State.RISING;
                        this.ag = 0;
                        return;
                    }
                    this.mc.field_1724.field_3944.method_52787((class_2596)new class_2848((class_1297)this.mc.field_1724, class_2848.class_2849.field_12982));
                    return;
                }
                lp = this.af.j;
                if (this.ak) ** GOTO lbl62
                if (!(this.cz(lp) < 80.0)) break block25;
                ++this.am;
                if (this.am == 1 && ((Boolean)this.r.get()).booleanValue() && !this.cg()) {
                    this.cm((String)ElytraCollectorModule.eb((char)-1501691851));
                }
                if (this.am % 20 != 0) ** GOTO lbl40
                break block26;
            }
            this.am = 0;
            ** GOTO lbl60
        }
        loaded = true;
        dx = -1;
        while (true) {
            if (dx <= 1 && loaded) {
            } else {
                if (loaded) {
                    ++this.an;
                    exact = this.de(this.ae.d, 10, 40);
                    if (exact != null) {
                        this.al = exact.a;
                        this.af = ShipWaypoints.j(this.al, this.ae.b);
                        this.ak = true;
                        this.info("\u5df2\u786e\u8ba4\u9f99\u5934: " + String.valueOf(this.al) + " \u671d\u5411=" + String.valueOf(this.ae.b), new Object[0]);
                        if (((Boolean)this.r.get()).booleanValue()) {
                            realTop = this.mc.field_1687.method_8624(class_2902.class_2903.field_13202, this.al.method_10263(), this.al.method_10260());
                            this.cm("head=(" + this.al.method_10263() + "," + this.al.method_10264() + "," + this.al.method_10260() + ") \u9f99\u5934\u4e0b\u5730\u8868=" + realTop + " seedY=" + this.ae.d.method_10264());
                        }
                    } else {
                        this.info("\u68c0\u6d4b\u9f99\u5934\u7b2c " + this.an + "/7 \u6b21\u672a\u627e\u5230 (\u76ee\u6807=" + this.ae.d.method_10263() + "," + this.ae.d.method_10260() + ").", new Object[0]);
                    }
                }
lbl40:
                // 5 sources

                if (!this.ak && this.an >= 7) {
                    last = this.de(this.ae.d, 10, 200);
                    if (last == null) {
                        this.warning((String)ElytraCollectorModule.eb((char)-1758592970), new Object[0]);
                        this.cp(this.ae.d);
                        this.ap.add(this.cn(this.ae.d));
                        this.z.clear();
                        this.aa = 0;
                        this.aq = 0;
                        this.ar = null;
                        this.ay = false;
                        this.x = State.RISING;
                        this.ag = 0;
                        this.d();
                        return;
                    }
                    this.al = last.a;
                    this.af = ShipWaypoints.j(this.al, this.ae.b);
                    this.ak = true;
                    this.info("\u6574\u5217\u626b\u63cf\u53d1\u73b0\u9f99\u5934: " + String.valueOf(this.al) + " \u671d\u5411=" + String.valueOf(this.ae.b), new Object[0]);
                }
lbl60:
                // 4 sources

                if (this.ak) {
                    this.ag = 0;
                }
lbl62:
                // 4 sources

                if (this.ak && !this.au) {
                    if (this.aw % 20 == 0 && (airFrame = this.dg(this.af.m)) != null) {
                        this.au = true;
                        v0 = this.av = airFrame.method_6940().method_7909() != class_1802.field_8833;
                        if (this.av) {
                            this.info((String)ElytraCollectorModule.eb((char)471400503), new Object[0]);
                            this.t();
                            return;
                        }
                        this.info((String)ElytraCollectorModule.eb((char)184418360), new Object[0]);
                    }
                    ++this.aw;
                    if (this.aw > 120) {
                        this.au = true;
                        this.av = true;
                        this.t();
                        return;
                    }
                }
                if (ElytraApproachSafety22.tick((Object)this)) {
                    return;
                }
                yaw = this.cy(lp);
                y = this.mc.field_1724.method_23318();
                if (this.aj) {
                    if (y >= (double)((Integer)this.i.get()).intValue()) {
                        this.aj = false;
                    }
                } else if (y <= (double)((Integer)this.h.get()).intValue()) {
                    this.aj = true;
                }
                pitch = this.aj != false ? -((float)((Double)this.startClimbAngle.get()).doubleValue()) : (float)((Double)this.cruiseGlideAngle.get()).doubleValue();
                this.da(yaw, pitch);
                this.mc.field_1690.field_1894.method_23481(true);
                if (!this.aj) {
                    if (this.au == false) return;
                    if (!(this.cz(lp) <= 80.0)) return;
                    this.x = State.LANDING;
                    this.ag = 0;
                    return;
                }
                if (this.mc.field_1724.method_23318() < (double)((Integer)this.i.get()).intValue()) {
                    this.aj = true;
                    if ((long)(this.ag - this.az) < Math.max(1L, Math.round((Double)this.n.get() * 20.0))) return;
                    this.cv();
                    this.az = this.ag;
                    return;
                }
                this.t();
                return;
            }
            for (dz = -1; dz <= 1; ++dz) {
                if (this.mc.field_1687.method_8393((this.ae.d.method_10263() >> 4) + dx, (this.ae.d.method_10260() >> 4) + dz)) continue;
                loaded = false;
                break;
            }
            ++dx;
        }
    }

    void abortStorageForPullUp() {
        if (this.bf == StoragePhase.NONE) {
            return;
        }
        if (this.ap()) {
            this.mc.field_1724.method_7346();
        }
        PathManagers.get().stop();
        this.cw();
        this.bf = StoragePhase.NONE;
        this.bg = 0;
        this.b();
        this.info((String)ElytraCollectorModule.eb((char)-1576402886), new Object[0]);
    }

    boolean isLandingOrRecovering() {
        return this.x == State.LANDING || this.ba;
    }

    boolean isPullUpSuppressed() {
        return this.ao;
    }

    void setPullUpSuppressed(boolean suppressed) {
        this.ao = suppressed;
        if (!suppressed) {
            this.cw();
        }
    }

    private void k() {
        double ddz;
        double ddy;
        class_2338 lp = this.af.j;
        double hDist = this.cz(lp);
        if (!this.ba && !this.mc.field_1724.method_24828() && this.mc.field_1724.method_23318() < (double)(lp.method_10264() - 10)) {
            ++this.be;
            if (this.be > 3) {
                this.o((String)ElytraCollectorModule.eb((char)1305739323));
                return;
            }
            this.ba = true;
            this.cr = 0;
            this.bd = 0;
            this.bc = this.cy(lp) + 180.0f;
            this.ay = false;
            this.info((String)ElytraCollectorModule.eb((char)2113863740), new Object[0]);
            this.x = State.RISING;
            this.ag = 0;
            return;
        }
        if (this.mc.field_1724.method_24828()) {
            if (hDist < 3.0) {
                this.cw();
                this.be = 0;
                this.info((String)ElytraCollectorModule.eb((char)-142409667), new Object[0]);
                this.x = State.COLLECTING;
                this.y = CollectStep.TO_P1;
                this.ag = 0;
                this.l();
                return;
            }
            if (this.ag < 6 || !PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(lp, false);
            }
            if (this.ag > 6 && !PathManagers.get().isPathing() && hDist < 2.5) {
                this.cw();
                this.x = State.COLLECTING;
                this.y = CollectStep.TO_P1;
                this.ag = 0;
                this.l();
            }
            return;
        }
        if (!this.mc.field_1724.method_6128()) {
            this.mc.field_1724.field_3944.method_52787((class_2596)new class_2848((class_1297)this.mc.field_1724, class_2848.class_2849.field_12982));
            return;
        }
        double ddx = this.mc.field_1724.method_23317() - ((double)lp.method_10263() + 0.5);
        if (ddx * ddx + (ddy = this.mc.field_1724.method_23318() - ((double)lp.method_10264() + 0.5)) * ddy + (ddz = this.mc.field_1724.method_23321() - ((double)lp.method_10260() + 0.5)) * ddz > 400.0) {
            this.mc.field_1724.method_36456(this.cy(lp));
            this.mc.field_1724.method_36457(55.0f);
            this.mc.field_1690.field_1894.method_23481(true);
            return;
        }
        if (hDist > 3.0) {
            double dy = this.mc.field_1724.method_23318() - (double)(lp.method_10264() + 1);
            this.mc.field_1724.method_36456(this.cy(lp));
            this.mc.field_1724.method_36457((float)Math.min(45.0, Math.max(5.0, dy * 0.8)));
            this.mc.field_1690.field_1894.method_23481(true);
        } else {
            this.cw();
            this.mc.field_1724.method_36457(0.0f);
            if (this.ag % 2 == 0) {
                this.mc.field_1724.method_36456(this.mc.field_1724.method_36454() + 180.0f);
            }
        }
    }

    private void l() {
        if (this.af == null) {
            this.x = State.RISING;
            return;
        }
        switch (this.y.ordinal()) {
            case 0: {
                PathManagers.get().moveTo(this.af.k, false);
                break;
            }
            case 1: {
                PathManagers.get().moveTo(this.af.l, false);
                break;
            }
            case 3: {
                PathManagers.get().moveTo(this.af.m, false);
                break;
            }
            case 4: {
                this.br = this.bv();
                break;
            }
            case 5: {
                this.cr();
                break;
            }
            case 6: {
                this.cs();
                break;
            }
            case 7: {
                PathManagers.get().moveTo(this.af.k, false);
                break;
            }
            case 8: {
                PathManagers.get().moveTo(this.af.j.method_10087(4), false);
                break;
            }
            case 9: {
                PathManagers.get().moveTo(this.af.j.method_10087(4), false);
                break;
            }
        }
    }

    private void m() {
        switch (this.y.ordinal()) {
            case 0: {
                if (!this.cb(this.af.k, 2.5)) break;
                this.n(CollectStep.TO_P2);
                break;
            }
            case 1: {
                if (!this.cb(this.af.l, 2.5)) break;
                this.n(CollectStep.WAIT_SHULKER);
                break;
            }
            case 2: {
                if (!this.dh()) {
                    this.n(CollectStep.TO_P3);
                    break;
                }
                if (this.ag - this.ah < 20) break;
                PathManagers.get().moveTo(this.af.l, false);
                this.ah = this.ag;
                break;
            }
            case 3: {
                if (!this.cb(this.af.m, 2.0)) break;
                this.n(CollectStep.HIT_FRAME);
                break;
            }
            case 4: {
                class_1533 frame = this.df((Double)this.m.get() + 2.0);
                if (frame != null && this.ag == 1) {
                    boolean bl = this.at = frame.method_6940().method_7909() == class_1802.field_8833;
                    if (!this.at) {
                        this.info((String)ElytraCollectorModule.eb((char)-2035220418), new Object[0]);
                        this.safeExitAfterCollectFailure();
                        return;
                    }
                }
                if ((this.ag <= 1 || this.ag % 20 == 0) && this.as < 3) {
                    ++this.as;
                    this.cq();
                }
                if (this.di() != null || this.bv() > this.br) {
                    this.n(CollectStep.PICK_UP);
                    break;
                }
                if (this.ag <= 80) break;
                this.info((String)ElytraCollectorModule.eb((char)-1448804289), new Object[0]);
                this.safeExitAfterCollectFailure();
                break;
            }
            case 5: {
                class_1542 item = this.di();
                if (item != null) {
                    this.cu(item.method_23317(), item.method_23321());
                    if (!(item.method_5858((class_1297)this.mc.field_1724) < 1.2)) break;
                    this.mc.field_1690.field_1894.method_23481(false);
                    break;
                }
                if (this.bv() > this.br) {
                    this.mc.field_1690.field_1894.method_23481(false);
                    this.n(CollectStep.EQUIP);
                    break;
                }
                if (this.ag <= 60) break;
                this.info((String)ElytraCollectorModule.eb((char)-508690368), new Object[0]);
                this.safeExitAfterCollectFailure();
                break;
            }
            case 6: {
                if (this.ct()) {
                    if (!this.ax) {
                        this.ax = true;
                        this.r();
                        if (this.bf != StoragePhase.NONE) {
                            return;
                        }
                    }
                    this.n(CollectStep.EXIT_P1);
                    break;
                }
                this.cs();
                break;
            }
            case 7: {
                if (!this.cb(this.af.k, 2.5)) break;
                this.n(CollectStep.EXIT_LANDING);
                break;
            }
            case 8: {
                if (!this.cb(this.af.j, 2.5)) break;
                this.cp(this.ae.d);
                this.info((String)ElytraCollectorModule.eb((char)1106182209), new Object[0]);
                this.q();
                break;
            }
            case 9: {
                if (!this.cb(this.af.j.method_10087(4), 2.5)) break;
                this.cw();
                this.info((String)ElytraCollectorModule.eb((char)-246546366), new Object[0]);
                this.x = State.RISING;
                this.ag = 0;
            }
        }
    }

    private void n(CollectStep next) {
        this.y = next;
        this.ag = 0;
        this.ah = 0;
        this.as = 0;
        this.at = false;
        this.ax = false;
        this.l();
    }

    private void o(String reason) {
        this.info(reason, new Object[0]);
        this.ac = true;
        ++this.ad;
        this.ab = null;
        this.bf = StoragePhase.NONE;
        this.bg = 0;
        this.ba = false;
        this.bc = 0.0f;
        this.bd = 0;
        this.be = 0;
        this.cw();
        this.b();
        if (this.x != State.IDLE) {
            this.x = State.IDLE;
        }
        PathManagers.get().stop();
        this.q.set((Object)false);
    }

    private void p(String reason) {
        this.o(reason);
    }

    private void q() {
        this.r();
        if (this.bf == StoragePhase.NONE) {
            this.s();
        }
    }

    private void r() {
        this.bo = this.ca() <= (Integer)this.t.get();
        this.bp = this.bs();
        if (this.bo || this.bp) {
            this.info("\u5b58\u50a8\u4f1a\u8bdd: \u5b58\u9798\u7fc5=" + this.bo + ", \u8865\u8d27=" + this.bp, new Object[0]);
            StorageReturn.markStart((Object)this);
            this.bf = StoragePhase.PLACE_EC;
            this.bg = 0;
            this.bi = null;
            this.bj = null;
            this.bl = -1;
            this.bk = false;
            this.ct = 0;
            this.cu = false;
            this.cv = false;
            this.cw();
            PathManagers.get().stop();
        }
    }

    private void s() {
        this.z.clear();
        this.aa = 0;
        this.aq = 0;
        this.ar = this.ae != null ? this.ae.b : null;
        this.ay = false;
        this.ba = false;
        this.x = State.RISING;
        this.ag = 0;
        this.d();
    }

    private void t() {
        this.cp(this.ae.d);
        this.info((String)ElytraCollectorModule.eb((char)1294663747), new Object[0]);
        this.z.clear();
        this.aa = 0;
        this.aq = 0;
        this.ar = this.ae.b;
        this.ay = false;
        this.ba = false;
        this.cw();
        this.d();
        if (this.mc.field_1724.method_24828() && this.af != null && this.cz(this.af.j) > 2.5) {
            this.info((String)ElytraCollectorModule.eb((char)910098500), new Object[0]);
            this.x = State.COLLECTING;
            this.y = CollectStep.LEAVE_SHIP;
            this.ag = 0;
            this.l();
        } else {
            this.x = State.RISING;
            this.ag = 0;
        }
    }

    private void u() {
        try {
            ++this.bg;
            if (this.bg > 1200) {
                this.o("\u5b58\u50a8\u4f1a\u8bdd\u8d85\u65f6 (\u9636\u6bb5=" + String.valueOf((Object)this.bf) + ")\uff0c\u505c\u6b62\u4efb\u52a1.");
                return;
            }
            this.cw();
            this.ax();
            switch (this.bf.ordinal()) {
                case 1: {
                    this.v();
                    break;
                }
                case 2: {
                    this.x();
                    break;
                }
                case 3: {
                    this.y();
                    break;
                }
                case 4: {
                    this.z();
                    break;
                }
                case 5: {
                    this.aa();
                    break;
                }
                case 6: {
                    this.ab();
                    break;
                }
                case 7: {
                    this.ac();
                    break;
                }
                case 8: {
                    if (this.ca() <= (Integer)this.t.get() && this.bv() > 0) {
                        this.cu = true;
                        this.cv = true;
                        this.bo = true;
                        this.info("\u8865\u7ed9\u6682\u505c: \u80cc\u5305\u5269\u4f59 " + this.ca() + " \u69fd\uff0c\u5148\u56de\u6536\u8865\u7ed9\u76d2\u3001\u5b58\u9798\u7fc5\u817e\u80cc\u5305.", new Object[0]);
                        this.bf = StoragePhase.MINE_BOX;
                        this.bg = 0;
                        break;
                    }
                    this.ad();
                    break;
                }
                case 9: {
                    this.ae();
                    break;
                }
                case 10: {
                    this.af();
                    break;
                }
            }
        }
        catch (Throwable t) {
            this.error("\u5b58\u50a8\u4f1a\u8bdd\u5f02\u5e38: " + String.valueOf(t), new Object[0]);
            t.printStackTrace();
            this.o((String)ElytraCollectorModule.eb((char)1903624261));
        }
    }

    private void v() {
        if (this.bg == 1) {
            class_2338 existing;
            if (this.cs == 0 && (existing = this.w(5)) != null) {
                this.bi = existing;
                this.info("\u5b58\u50a8: \u53d1\u73b0\u5468\u56f4\u5df2\u6709\u672b\u5f71\u7bb1 " + String.valueOf(existing) + "\uff0c\u76f4\u63a5\u6253\u5f00.", new Object[0]);
                this.bf = StoragePhase.OPEN_EC;
                this.bg = 0;
                this.cn = 0;
                return;
            }
            int ecSlot = this.bx(class_1802.field_8466);
            if (ecSlot == -1) {
                this.o((String)ElytraCollectorModule.eb((char)1477509190));
                return;
            }
            this.bn = this.bu(class_1802.field_8466);
            this.aw(ecSlot);
            this.bs = this.bm(null);
            if (this.bs.isEmpty() && this.af != null && this.af.l != null) {
                this.info("\u9644\u8fd1\u65e0\u7a7a\u4f4d\uff0c\u6539\u7528\u68c0\u6d4b\u6f5c\u5f71\u8d1d\u7684\u4f4d\u7f6e " + String.valueOf(this.af.l) + " \u9644\u8fd1\u653e\u7f6e.", new Object[0]);
                this.bs = this.bn(this.af.l, null);
            }
            if (this.bs.isEmpty()) {
                this.o((String)ElytraCollectorModule.eb((char)939393095));
                return;
            }
            this.bt = 0;
            this.bu = -100;
            this.bv = 0;
        }
        if (this.bg >= 4 && this.bg - this.bu >= 8) {
            if (this.bt >= this.bs.size()) {
                this.o((String)ElytraCollectorModule.eb((char)50528328));
                return;
            }
            class_2338 spot = this.bs.get(this.bt);
            if (this.mc.field_1724.method_5649((double)spot.method_10263() + 0.5, (double)spot.method_10264() + 0.5, (double)spot.method_10260() + 0.5) > 16.0) {
                if (!PathManagers.get().isPathing()) {
                    PathManagers.get().moveTo(spot, false);
                }
                return;
            }
            this.bu = this.bg;
            ++this.bv;
            this.bi = spot;
            this.ak(spot.method_10074(), class_2350.field_11036);
            this.ai(spot.method_10074());
            if (this.bv >= 2) {
                ++this.bt;
                this.bv = 0;
            }
        }
        if (this.bi != null && this.bj(this.mc.field_1687.method_8320(this.bi))) {
            PathManagers.get().stop();
            this.bf = StoragePhase.OPEN_EC;
            this.bg = 0;
            this.cn = 0;
            return;
        }
        if (this.bg > 80) {
            this.o((String)ElytraCollectorModule.eb((char)1113653321));
        }
    }

    private class_2338 w(int radius) {
        class_2338.class_2339 m = new class_2338.class_2339();
        class_2338 p = this.mc.field_1724.method_24515();
        for (int dx = -radius; dx <= radius; ++dx) {
            for (int dz = -radius; dz <= radius; ++dz) {
                for (int dy = -2; dy <= 2; ++dy) {
                    m.method_10103(p.method_10263() + dx, p.method_10264() + dy, p.method_10260() + dz);
                    if (!this.bj(this.mc.field_1687.method_8320((class_2338)m))) continue;
                    return m.method_10062();
                }
            }
        }
        return null;
    }

    private void x() {
        if (this.bg == 1) {
            if (this.bi == null || !this.bj(this.mc.field_1687.method_8320(this.bi))) {
                this.info((String)ElytraCollectorModule.eb((char)83034186), new Object[0]);
                this.bf = StoragePhase.PLACE_EC;
                this.bg = 0;
                return;
            }
            this.cw = false;
        }
        if (!this.cw && this.an(this.bi)) {
            class_2338 off = this.ao(this.bi);
            if (off != null && !PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(off, false);
                this.info((String)ElytraCollectorModule.eb((char)1576140875), new Object[0]);
            }
            if (this.an(this.bi)) {
                return;
            }
            this.cw = true;
        }
        if (this.cn < 5 && this.bg == 1 + this.cn * 20) {
            this.ak(this.bi, class_2350.field_11036);
            this.ai(this.bi);
            ++this.cn;
        }
        if (this.ap()) {
            if (this.bg < 3) {
                return;
            }
            this.cs = 0;
            this.bf = StoragePhase.PICK_BOX;
            this.bg = 0;
        } else if (this.bg > 93) {
            if (this.an(this.bi)) {
                this.cw = false;
                this.bg = 0;
                this.info((String)ElytraCollectorModule.eb((char)-721878964), new Object[0]);
                return;
            }
            this.warning((String)ElytraCollectorModule.eb((char)83755085), new Object[0]);
            ++this.cs;
            this.bf = StoragePhase.PLACE_EC;
            this.bg = 0;
            this.bi = null;
            this.cn = 0;
        }
    }

    private void y() {
        class_1703 sh = this.mc.field_1724.field_7512;
        int rows = this.aq();
        if (sh == null || rows <= 0) {
            this.o((String)ElytraCollectorModule.eb((char)764411982));
            return;
        }
        if (this.bg < 3) {
            return;
        }
        if (this.ca == 1) {
            if (!this.ay()) {
                return;
            }
            int emptyScreen = this.bb(sh, rows);
            if (emptyScreen != -1) {
                this.cc = emptyScreen - rows * 9 + 9;
                this.bw.add(new MoveOp(-1, emptyScreen));
                this.ca = 2;
            } else {
                this.bw.add(new MoveOp(-1, this.cb));
                this.ca = 3;
            }
            return;
        }
        if (this.ca == 2) {
            if (!this.ay()) {
                return;
            }
            this.bl = this.cc;
            this.bk = false;
            this.ca = 0;
            this.bq = StoragePhase.PLACE_BOX;
            this.bf = StoragePhase.CLOSE_SCREEN;
            this.bg = 0;
            return;
        }
        if (this.ca == 3) {
            if (!this.ay()) {
                return;
            }
            this.ca = 0;
            if (this.cp) {
                this.o((String)ElytraCollectorModule.eb((char)549716047));
                return;
            }
            this.o((String)ElytraCollectorModule.eb((char)-316211120));
            return;
        }
        if (!this.ay()) {
            return;
        }
        if (this.bl != -1) {
            int screenSlot = this.az(rows, this.bl);
            if (this.ba(sh, rows) == -1) {
                this.o((String)ElytraCollectorModule.eb((char)-1926889391));
                return;
            }
            this.ah(class_1713.field_7794, screenSlot);
            this.bl = -1;
            return;
        }
        int nonEmpty = 0;
        StringBuilder items = new StringBuilder();
        for (int i = 0; i <= this.ar(rows); ++i) {
            class_1799 st = sh.method_7611(i).method_7677();
            if (st.method_7960()) continue;
            ++nonEmpty;
            if (items.length() >= 80) continue;
            class_1792 class_17922 = st.method_7909();
            items.append(class_17922.method_7864(class_17922.method_7854()).getString()).append((String)ElytraCollectorModule.eb((char)942866514)).append(st.method_7947()).append((String)ElytraCollectorModule.eb((char)602931283));
        }
        this.info("\u5b58\u50a8: \u672b\u5f71\u7bb1\u884c\u6570=" + rows + " \u975e\u7a7a\u69fd=" + nonEmpty + " [" + String.valueOf(items) + "]", new Object[0]);
        if (this.bo) {
            boolean bl = this.bo = this.bv() > 0;
        }
        if (!this.bo && !this.bp) {
            this.bf = StoragePhase.MINE_EC;
            this.bg = 0;
            return;
        }
        if (this.bo) {
            int bpBox = this.be();
            if (bpBox != -1) {
                this.bl = bpBox;
                this.bk = true;
                this.cc = bpBox;
                this.cp = false;
                this.bq = StoragePhase.PLACE_BOX;
                this.bf = StoragePhase.CLOSE_SCREEN;
                this.bg = 0;
                return;
            }
            int ecBox = this.bd(sh, rows);
            if (ecBox != -1) {
                this.cb = ecBox;
                this.cp = false;
                this.ca = 1;
                this.bw.add(new MoveOp(ecBox, -1));
                return;
            }
            if (this.ca() == 0) {
                this.p((String)ElytraCollectorModule.eb((char)1727201364));
                return;
            }
            this.info((String)ElytraCollectorModule.eb((char)-568524715), new Object[0]);
            this.bo = false;
        }
        if (this.bp) {
            if (this.cv) {
                this.cv = false;
                this.ct = 0;
                this.info((String)ElytraCollectorModule.eb((char)1130692694), new Object[0]);
            }
            if (this.ct > this.ar(rows)) {
                if (this.bs()) {
                    this.o((String)ElytraCollectorModule.eb((char)2126774359));
                    return;
                }
                this.info((String)ElytraCollectorModule.eb((char)-1888485288), new Object[0]);
                this.bp = false;
                this.bf = StoragePhase.MINE_EC;
                this.bg = 0;
                return;
            }
            List<SupplyRule> rules = this.br();
            for (int i = this.ct; i <= this.ar(rows); ++i) {
                class_1799 st = sh.method_7611(i).method_7677();
                if (!st.method_7960()) {
                    if (!this.bh(st)) {
                        if (!this.ck.contains(st.method_7909()) && this.bt(st.method_7909())) {
                            this.ct = i + 1;
                            this.ah(class_1713.field_7794, i);
                            class_1792 class_17923 = st.method_7909();
                            this.info("\u5b58\u50a8: \u4ece\u672b\u5f71\u7bb1\u76f4\u63a5\u62ff\u53d6\u6563\u653e\u7269\u8d44 " + class_17923.method_7864(class_17923.method_7854()).getString() + ".", new Object[0]);
                        } else {
                            this.ct = i + 1;
                        }
                        return;
                    }
                    boolean hasSupply = false;
                    for (SupplyRule r : rules) {
                        if (this.ck.contains(r.e) || !this.bt(r.e) || !this.bl(st).contains(r.e)) continue;
                        hasSupply = true;
                        break;
                    }
                    if (hasSupply) {
                        this.ct = i + 1;
                        this.cb = i;
                        this.cp = true;
                        this.ca = 1;
                        this.bw.add(new MoveOp(i, -1));
                        return;
                    }
                    this.ct = i + 1;
                    return;
                }
                this.ct = i + 1;
            }
            this.ct = this.ar(rows) + 1;
            return;
        }
        this.bf = StoragePhase.MINE_EC;
        this.bg = 0;
    }

    private void z() {
        if (this.ap()) {
            if (this.bg == 1) {
                this.mc.field_1724.method_7346();
            }
            if (this.bg > 40) {
                this.o((String)ElytraCollectorModule.eb((char)1009975385));
                return;
            }
            return;
        }
        if (this.bg < 4) {
            return;
        }
        this.bf = this.bq;
        this.bq = StoragePhase.NONE;
        this.bg = 0;
    }

    private void aa() {
        if (this.bg == 1) {
            if (this.bl == -1) {
                this.o((String)ElytraCollectorModule.eb((char)-221773734));
                return;
            }
            this.bl = this.aw(this.bl);
            this.bs = this.bo(this.bi);
            this.cq = false;
            if (this.bs.isEmpty()) {
                this.info((String)ElytraCollectorModule.eb((char)528285787), new Object[0]);
                this.bs = this.bp(this.bi);
                this.cq = true;
            }
            if (this.bs.isEmpty()) {
                this.o((String)ElytraCollectorModule.eb((char)506331228));
                return;
            }
            this.bt = 0;
            this.bu = -100;
            this.bv = 0;
        }
        if (this.bg >= 4 && this.bg - this.bu >= 8) {
            class_2338 spot;
            if (this.bt >= this.bs.size()) {
                if (!this.cq) {
                    this.info((String)ElytraCollectorModule.eb((char)-1776025507), new Object[0]);
                    this.bs = this.bp(this.bi);
                    this.cq = true;
                    this.bt = 0;
                    this.bv = 0;
                    if (this.bs.isEmpty()) {
                        this.o((String)ElytraCollectorModule.eb((char)-1384841122));
                        return;
                    }
                } else {
                    this.o((String)ElytraCollectorModule.eb((char)-740360097));
                    return;
                }
            }
            if (this.mc.field_1724.method_5649((double)(spot = this.bs.get(this.bt)).method_10263() + 0.5, (double)spot.method_10264() + 0.5, (double)spot.method_10260() + 0.5) > 16.0) {
                if (!PathManagers.get().isPathing()) {
                    PathManagers.get().moveTo(spot, false);
                }
                return;
            }
            this.bu = this.bg;
            ++this.bv;
            this.bj = spot;
            this.bm = this.bw();
            if (this.cq) {
                this.ak(spot.method_10074(), class_2350.field_11036);
                this.aj(spot.method_10074(), class_2350.field_11036);
            } else {
                this.ak(spot.method_10084(), class_2350.field_11033);
                this.aj(spot.method_10084(), class_2350.field_11033);
            }
            if (this.bv >= 2) {
                ++this.bt;
                this.bv = 0;
            }
        }
        if (this.bj != null && this.bi(this.mc.field_1687.method_8320(this.bj))) {
            PathManagers.get().stop();
            this.bf = StoragePhase.OPEN_BOX;
            this.bg = 0;
            return;
        }
        if (this.bg > 160) {
            this.o((String)ElytraCollectorModule.eb((char)-1789263776));
        }
    }

    private void ab() {
        if (this.bg == 1) {
            if (this.bj == null || !this.bi(this.mc.field_1687.method_8320(this.bj))) {
                this.warning((String)ElytraCollectorModule.eb((char)1095565409), new Object[0]);
                this.bf = StoragePhase.MINE_BOX;
                this.bg = 0;
                return;
            }
            this.cw = false;
        }
        if (!this.cw && this.an(this.bj)) {
            class_2338 off = this.ao(this.bj);
            if (off != null && !PathManagers.get().isPathing()) {
                PathManagers.get().moveTo(off, false);
                this.info((String)ElytraCollectorModule.eb((char)782696546), new Object[0]);
            }
            if (this.an(this.bj)) {
                return;
            }
            this.cw = true;
        }
        if (this.cn < 5 && this.bg == 1 + this.cn * 20) {
            this.al();
            ++this.cn;
        }
        if (this.cn > 0 && this.co == -1 && this.am()) {
            this.co = this.bg;
            Utils.rightClick();
        } else if (this.co != -1 && !this.ap() && this.bg - this.co > 8) {
            this.co = -1;
        }
        if (this.ap()) {
            if (this.bg < 3) {
                return;
            }
            this.bf = this.cp ? StoragePhase.TAKE_SUPPLIES : StoragePhase.FILL_BOX;
            this.bg = 0;
            this.cn = 0;
            this.co = -1;
        } else if (this.bg > 93) {
            if (this.an(this.bj)) {
                this.cw = false;
                this.bg = 0;
                this.cn = 0;
                this.co = -1;
                this.info((String)ElytraCollectorModule.eb((char)1203961955), new Object[0]);
                return;
            }
            this.warning((String)ElytraCollectorModule.eb((char)-708247452), new Object[0]);
            this.bf = StoragePhase.MINE_BOX;
            this.bg = 0;
            this.cn = 0;
            this.co = -1;
        }
    }

    private void ac() {
        class_1703 sh = this.mc.field_1724.field_7512;
        int rows = this.aq();
        if (sh == null || rows <= 0) {
            StorageRecovery.onInvalidScreen((Object)this);
            return;
        }
        StorageRecovery.onValidScreen((Object)this);
        if (this.bg < 3) {
            return;
        }
        if (!this.ay()) {
            return;
        }
        if (this.cd == -1) {
            this.cd = this.as(rows);
            this.info((String)ElytraCollectorModule.eb((char)-1346437018), new Object[0]);
        }
        if (this.cl >= 0) {
            if (sh.method_7611(this.cl).method_7677().method_7909() == class_1802.field_8833) {
                ++this.cm;
                if (this.cm > 20) {
                    this.cd = -1;
                    this.cl = -1;
                    this.cm = 0;
                    this.info((String)ElytraCollectorModule.eb((char)-991559577), new Object[0]);
                    this.bq = StoragePhase.MINE_BOX;
                    this.bf = StoragePhase.CLOSE_SCREEN;
                    this.bg = 0;
                }
                return;
            }
            this.cl = -1;
            this.cm = 0;
        }
        int src = -1;
        for (int s = this.cd; s <= this.at(rows); ++s) {
            if (sh.method_7611(s).method_7677().method_7909() != class_1802.field_8833) continue;
            src = s;
            break;
        }
        if (src == -1) {
            this.cd = -1;
            this.info((String)ElytraCollectorModule.eb((char)-1170669464), new Object[0]);
            this.bq = StoragePhase.MINE_BOX;
            this.bf = StoragePhase.CLOSE_SCREEN;
            this.bg = 0;
            return;
        }
        this.cd = src + 1;
        this.cl = src;
        this.cm = 0;
        this.ah(class_1713.field_7794, src);
    }

    private void ad() {
        class_1703 sh = this.mc.field_1724.field_7512;
        int rows = this.aq();
        if (sh == null || rows <= 0) {
            this.o((String)ElytraCollectorModule.eb((char)311427173));
            return;
        }
        if (this.bg < 3) {
            return;
        }
        if (!this.ay()) {
            return;
        }
        SupplyRule target = null;
        List<SupplyRule> rules = this.br();
        for (SupplyRule rule : rules) {
            if (this.ck.contains(rule.e) || rule.g - this.bu(rule.e) <= 0) continue;
            for (int c = 0; c <= this.ar(rows); ++c) {
                class_1799 st = sh.method_7611(c).method_7677();
                if (st.method_7960() || st.method_7909() != rule.e) continue;
                target = rule;
                break;
            }
            if (target == null) continue;
            break;
        }
        if (target != null) {
            for (int c = 0; c <= this.ar(rows); ++c) {
                class_1799 st = sh.method_7611(c).method_7677();
                if (st.method_7960() || st.method_7909() != target.e) continue;
                if (this.ch == c) {
                    ++this.ci;
                    if (this.ci > 30) {
                        this.ch = -1;
                        this.ci = 0;
                        int boxFree = this.ba(sh, rows);
                        if (boxFree != -1) {
                            int elytra = this.bf(sh, rows);
                            if (elytra != -1) {
                                this.bw.add(new MoveOp(elytra, boxFree));
                                this.info((String)ElytraCollectorModule.eb((char)2115305577), new Object[0]);
                            } else {
                                int junk = this.bg(sh, rows, rules);
                                if (junk != -1) {
                                    this.bw.add(new MoveOp(junk, boxFree));
                                    this.info((String)ElytraCollectorModule.eb((char)1877278826), new Object[0]);
                                } else {
                                    this.ck.add(target.e);
                                    class_1792 class_17922 = target.e;
                                    this.info("\u5b58\u50a8: \u80cc\u5305\u65e0\u7a7a\u4f4d\u4e14\u65e0\u6742\u7269\u53ef\u817e\uff0c\u8865\u8d27 " + class_17922.method_7864(class_17922.method_7854()).getString() + " \u8df3\u8fc7.", new Object[0]);
                                }
                            }
                        } else {
                            this.ck.add(target.e);
                            class_1792 class_17923 = target.e;
                            this.info("\u5b58\u50a8: \u76d2\u5b50\u5df2\u6ee1\u65e0\u6cd5\u817e\u4f4d\uff0c\u8865\u8d27 " + class_17923.method_7864(class_17923.method_7854()).getString() + " \u8df3\u8fc7.", new Object[0]);
                        }
                    }
                    return;
                }
                this.ch = c;
                this.ci = 0;
                this.ah(class_1713.field_7794, c);
                return;
            }
            this.ch = -1;
            this.ci = 0;
        }
        ++this.cj;
        if (this.cj < 10) {
            return;
        }
        this.cj = 0;
        this.ch = -1;
        this.ci = 0;
        this.info((String)ElytraCollectorModule.eb((char)1747452011), new Object[0]);
        this.bq = StoragePhase.MINE_BOX;
        this.bf = StoragePhase.CLOSE_SCREEN;
        this.bg = 0;
    }

    private void ae() {
        class_2680 s = this.mc.field_1687.method_8320(this.bj);
        if (this.bi(s)) {
            if (this.bg == 1) {
                this.bh = -1;
                PathManagers.get().stop();
                if (this.by() == -1) {
                    this.o((String)ElytraCollectorModule.eb((char)-213843860));
                    return;
                }
                PathManagers.get().mine(new class_2248[]{s.method_26204()});
                this.info((String)ElytraCollectorModule.eb((char)985268333), new Object[0]);
            } else if (this.bg > 600) {
                this.o((String)ElytraCollectorModule.eb((char)-1457061778));
            }
            return;
        }
        if (this.bh == -1) {
            this.bh = this.bg;
            PathManagers.get().stop();
        }
        if (this.bw() >= this.bm) {
            this.bl = this.cc >= 0 && this.cc < 36 && this.bh((class_1799)this.mc.field_1724.method_31548().method_67533().get(this.cc)) ? this.cc : this.bz();
            this.bf = this.bo || this.bp ? StoragePhase.OPEN_EC : StoragePhase.MINE_EC;
            this.bg = 0;
            this.bh = -1;
            return;
        }
        if (this.bg > this.bh + 200) {
            this.warning((String)ElytraCollectorModule.eb((char)525598831), new Object[0]);
            this.bl = -1;
            this.bk = false;
            this.bf = this.bo || this.bp ? StoragePhase.OPEN_EC : StoragePhase.MINE_EC;
            this.bg = 0;
            this.bh = -1;
            return;
        }
        class_1542 it = this.bq(this.bj, 8.0);
        if (it != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(it.method_24515(), false);
        }
    }

    private void af() {
        class_2680 s = this.mc.field_1687.method_8320(this.bi);
        if (this.bj(s)) {
            if (this.bg == 1) {
                this.bh = -1;
                PathManagers.get().stop();
                if (this.by() == -1) {
                    this.o((String)ElytraCollectorModule.eb((char)-1301610384));
                    return;
                }
                PathManagers.get().mine(new class_2248[]{class_2246.field_10443});
                this.info((String)ElytraCollectorModule.eb((char)2050490481), new Object[0]);
            } else if (this.bg > 600) {
                this.o((String)ElytraCollectorModule.eb((char)-849084302));
            }
            return;
        }
        if (this.bh == -1) {
            this.bh = this.bg;
            PathManagers.get().stop();
        }
        if (this.bu(class_1802.field_8466) >= this.bn) {
            this.ag();
            return;
        }
        if (this.bg > this.bh + 400) {
            this.warning((String)ElytraCollectorModule.eb((char)-1309736845), new Object[0]);
            this.ag();
            return;
        }
        class_1542 it = this.bq(this.bi, 8.0);
        if (it != null && !PathManagers.get().isPathing()) {
            PathManagers.get().moveTo(it.method_24515(), false);
        }
    }

    private void ag() {
        this.bf = StoragePhase.NONE;
        this.bg = 0;
        this.bh = -1;
        if (this.x == State.COLLECTING && this.y == CollectStep.EQUIP) {
            this.info((String)ElytraCollectorModule.eb((char)-1766129548), new Object[0]);
            this.n(CollectStep.EXIT_P1);
        } else {
            StorageReturn.begin((Object)this);
        }
    }

    private void ah(class_1713 type, int slotId) {
        class_1703 sh = this.mc.field_1724.field_7512;
        if (sh == null) {
            return;
        }
        this.mc.field_1761.method_2906(sh.field_7763, slotId, 0, type, (class_1657)this.mc.field_1724);
    }

    private void ai(class_2338 pos) {
        this.aj(pos, class_2350.field_11036);
    }

    private void aj(class_2338 pos, class_2350 face) {
        class_3965 hit = new class_3965(class_243.method_24953((class_2382)pos), face, pos, false);
        this.mc.field_1761.method_2896(this.mc.field_1724, class_1268.field_5808, hit);
    }

    private void ak(class_2338 target, class_2350 face) {
        double cx = (double)target.method_10263() + 0.5 + (double)face.method_10148() * 0.5;
        double cy = (double)target.method_10264() + 0.5 + (double)face.method_10164() * 0.5;
        double cz = (double)target.method_10260() + 0.5 + (double)face.method_10165() * 0.5;
        double dx = cx - this.mc.field_1724.method_23317();
        double dy = cy - (this.mc.field_1724.method_23318() + (double)this.mc.field_1724.method_5751());
        double dz = cz - this.mc.field_1724.method_23321();
        float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        this.mc.field_1724.method_36456(yaw);
        this.mc.field_1724.method_36457(pitch);
        this.mc.field_1724.field_3944.method_52787((class_2596)new class_2828.class_2831(yaw, pitch, this.mc.field_1724.method_24828(), this.mc.field_1724.field_5976));
    }

    private void al() {
        double cx = (double)this.bj.method_10263() + 0.5;
        double cy = (double)this.bj.method_10264() + 0.5;
        double cz = (double)this.bj.method_10260() + 0.5;
        double dx = cx - this.mc.field_1724.method_23317();
        double dy = cy - (this.mc.field_1724.method_23318() + (double)this.mc.field_1724.method_5751());
        double dz = cz - this.mc.field_1724.method_23321();
        float yaw = (float)Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        this.mc.field_1724.method_36456(yaw);
        this.mc.field_1724.method_36457(pitch);
        this.mc.field_1724.field_3944.method_52787((class_2596)new class_2828.class_2831(yaw, pitch, this.mc.field_1724.method_24828(), this.mc.field_1724.field_5976));
    }

    private boolean am() {
        class_3965 bhr;
        class_239 class_2392 = this.mc.field_1765;
        return class_2392 instanceof class_3965 && (bhr = (class_3965)class_2392).method_17777().equals((Object)this.bj);
    }

    private boolean an(class_2338 pos) {
        if (pos == null) {
            return false;
        }
        class_2338 feet = this.mc.field_1724.method_24515();
        return feet.method_10263() == pos.method_10263() && feet.method_10264() == pos.method_10264() + 1 && feet.method_10260() == pos.method_10260();
    }

    private class_2338 ao(class_2338 pos) {
        if (pos == null) {
            return null;
        }
        class_2338.class_2339 m = new class_2338.class_2339();
        for (int dx = -2; dx <= 2; ++dx) {
            for (int dz = -2; dz <= 2; ++dz) {
                if (dx == 0 && dz == 0) continue;
                m.method_10103(pos.method_10263() + dx, pos.method_10264() + 1, pos.method_10260() + dz);
                if (!this.mc.field_1687.method_8320((class_2338)m).method_45474() || this.mc.field_1687.method_8320(m.method_10074()).method_45474()) continue;
                return m.method_10062();
            }
        }
        return null;
    }

    private boolean ap() {
        class_1703 sh = this.mc.field_1724.field_7512;
        return sh != null && !(sh instanceof class_1723);
    }

    private int aq() {
        class_1703 sh = this.mc.field_1724.field_7512;
        if (sh instanceof class_1707) {
            class_1707 g = (class_1707)sh;
            return g.method_17388();
        }
        if (sh instanceof class_1733) {
            return 3;
        }
        return -1;
    }

    private int ar(int rows) {
        return rows * 9 - 1;
    }

    private int as(int rows) {
        return rows * 9;
    }

    private int at(int rows) {
        return rows * 9 + 35;
    }

    private int au(int rows) {
        return rows * 9 + 26;
    }

    private int av(int rows, int invSlot) {
        return rows * 9 + 27 + invSlot;
    }

    private int aw(int invSlot) {
        if (invSlot <= 8) {
            InvUtils.swap((int)invSlot, (boolean)false);
            return invSlot;
        }
        InvUtils.move().from(invSlot).toHotbar(0);
        InvUtils.swap((int)0, (boolean)false);
        return 0;
    }

    private void ax() {
        if (this.bx == 0) {
            if (this.bw.isEmpty()) {
                return;
            }
            MoveOp op = this.bw.poll();
            this.by = op.h;
            this.bz = op.i;
            if (this.by == -1) {
                this.ah(class_1713.field_7790, this.bz);
                this.bx = 2;
            } else {
                this.ah(class_1713.field_7790, this.by);
                this.bx = this.bz == -1 ? 3 : 1;
            }
            return;
        }
        class_1703 sh = this.mc.field_1724.field_7512;
        if (sh == null) {
            return;
        }
        class_1799 cursor = sh.method_34255();
        if (this.bx == 3) {
            if (!cursor.method_7960()) {
                this.bx = 0;
            }
        } else if (this.bx == 1) {
            if (!cursor.method_7960()) {
                this.ah(class_1713.field_7790, this.bz);
                this.bx = 2;
            }
        } else if (this.bx == 2 && cursor.method_7960()) {
            this.bx = 0;
        }
    }

    private boolean ay() {
        return this.bx == 0 && this.bw.isEmpty();
    }

    private int az(int rows, int invSlot) {
        return invSlot <= 8 ? this.av(rows, invSlot) : rows * 9 + (invSlot - 9);
    }

    private int ba(class_1703 sh, int rows) {
        for (int i = 0; i <= this.ar(rows); ++i) {
            if (!sh.method_7611(i).method_7677().method_7960()) continue;
            return i;
        }
        return -1;
    }

    private int bb(class_1703 sh, int rows) {
        for (int i = this.as(rows); i <= this.at(rows); ++i) {
            if (!sh.method_7611(i).method_7677().method_7960()) continue;
            return i;
        }
        return -1;
    }

    private int bc(class_1703 sh, int rows, class_1792 item) {
        for (int i = this.as(rows); i <= this.at(rows); ++i) {
            class_1799 st = sh.method_7611(i).method_7677();
            if (st.method_7909() != item || st.method_7947() >= st.method_7914()) continue;
            return i;
        }
        return -1;
    }

    private int bd(class_1703 sh, int rows) {
        for (int i = 0; i <= this.ar(rows); ++i) {
            class_1799 st = sh.method_7611(i).method_7677();
            if (!this.bh(st) || this.bk(st) >= 27) continue;
            return i;
        }
        return -1;
    }

    private int be() {
        for (int i = 0; i < 36; ++i) {
            class_1799 st = (class_1799)this.mc.field_1724.method_31548().method_67533().get(i);
            if (!this.bh(st) || this.bk(st) >= 27) continue;
            return i;
        }
        return -1;
    }

    private int bf(class_1703 sh, int rows) {
        for (int i = this.as(rows); i <= this.at(rows); ++i) {
            if (sh.method_7611(i).method_7677().method_7909() != class_1802.field_8833) continue;
            return i;
        }
        return -1;
    }

    private int bg(class_1703 sh, int rows, List<SupplyRule> rules) {
        HashSet<class_1792> keep = new HashSet<class_1792>();
        for (SupplyRule r : rules) {
            keep.add(r.e);
        }
        keep.add(class_1802.field_8833);
        keep.add(class_1802.field_8466);
        int silkSlot = this.by();
        for (int i = this.as(rows); i <= this.at(rows); ++i) {
            class_1799 st = sh.method_7611(i).method_7677();
            if (st.method_7960() || this.bh(st) || keep.contains(st.method_7909()) || silkSlot != -1 && i == this.az(rows, silkSlot)) continue;
            return i;
        }
        return -1;
    }

    private boolean bh(class_1799 stack) {
        class_1747 bi;
        class_1792 class_17922 = stack.method_7909();
        return class_17922 instanceof class_1747 && (bi = (class_1747)class_17922).method_7711() instanceof class_2480;
    }

    private boolean bi(class_2680 state) {
        return state.method_26204() instanceof class_2480;
    }

    private boolean bj(class_2680 state) {
        return state.method_26204() == class_2246.field_10443;
    }

    private int bk(class_1799 box) {
        class_9288 container = (class_9288)box.method_57824(class_9334.field_49622);
        if (container == null) {
            return 0;
        }
        return (int)container.method_59712().count();
    }

    private Set<class_1792> bl(class_1799 box) {
        HashSet<class_1792> out = new HashSet<class_1792>();
        class_9288 container = (class_9288)box.method_57824(class_9334.field_49622);
        if (container == null) {
            return out;
        }
        for (class_1799 st : container.method_59712()::iterator) {
            out.add(st.method_7909());
        }
        return out;
    }

    private List<class_2338> bm(class_2338 exclude) {
        return this.bn(this.mc.field_1724.method_24515(), exclude);
    }

    private List<class_2338> bn(class_2338 center, class_2338 exclude) {
        ArrayList<class_2338> out = new ArrayList<class_2338>();
        class_2338.class_2339 m = new class_2338.class_2339();
        for (int dx = -2; dx <= 2; ++dx) {
            for (int dz = -2; dz <= 2; ++dz) {
                for (int dy = 0; dy <= 2; ++dy) {
                    class_2680 s;
                    m.method_10103(center.method_10263() + dx, center.method_10264() + dy, center.method_10260() + dz);
                    if (exclude != null && Math.abs(m.method_10263() - exclude.method_10263()) <= 1 && Math.abs(m.method_10260() - exclude.method_10260()) <= 1 && Math.abs(m.method_10264() - exclude.method_10264()) <= 1 || !(s = this.mc.field_1687.method_8320((class_2338)m)).method_45474() || !this.mc.field_1687.method_8320(m.method_10074()).method_26212((class_1922)this.mc.field_1687, m.method_10074())) continue;
                    out.add(m.method_10062());
                }
            }
        }
        out.sort(Comparator.comparingDouble(p -> this.mc.field_1724.method_5649((double)p.method_10263() + 0.5, (double)p.method_10264() + 0.5, (double)p.method_10260() + 0.5)));
        return out;
    }

    private List<class_2338> bo(class_2338 exclude) {
        ArrayList<class_2338> out = new ArrayList<class_2338>();
        class_2338.class_2339 m = new class_2338.class_2339();
        class_2338 center = this.mc.field_1724.method_24515();
        for (int dx = -2; dx <= 2; ++dx) {
            for (int dz = -2; dz <= 2; ++dz) {
                for (int dy = 0; dy <= 2; ++dy) {
                    m.method_10103(center.method_10263() + dx, center.method_10264() + dy, center.method_10260() + dz);
                    if (exclude != null && Math.abs(m.method_10263() - exclude.method_10263()) <= 1 && Math.abs(m.method_10260() - exclude.method_10260()) <= 1 && Math.abs(m.method_10264() - exclude.method_10264()) <= 1 || !this.mc.field_1687.method_8320((class_2338)m).method_45474() || !this.mc.field_1687.method_8320(m.method_10084()).method_26212((class_1922)this.mc.field_1687, m.method_10084())) continue;
                    out.add(m.method_10062());
                }
            }
        }
        out.sort(Comparator.comparingDouble(p -> this.mc.field_1724.method_5649((double)p.method_10263() + 0.5, (double)p.method_10264() + 0.5, (double)p.method_10260() + 0.5)));
        return out;
    }

    private List<class_2338> bp(class_2338 exclude) {
        ArrayList<class_2338> out = new ArrayList<class_2338>();
        class_2338.class_2339 m = new class_2338.class_2339();
        class_2338 center = this.mc.field_1724.method_24515();
        for (int dx = -2; dx <= 2; ++dx) {
            for (int dz = -2; dz <= 2; ++dz) {
                for (int dy = 0; dy <= 2; ++dy) {
                    m.method_10103(center.method_10263() + dx, center.method_10264() + dy, center.method_10260() + dz);
                    if (exclude != null && Math.abs(m.method_10263() - exclude.method_10263()) <= 1 && Math.abs(m.method_10260() - exclude.method_10260()) <= 1 && Math.abs(m.method_10264() - exclude.method_10264()) <= 1 || !this.mc.field_1687.method_8320((class_2338)m).method_45474() || !this.mc.field_1687.method_8320(m.method_10074()).method_26212((class_1922)this.mc.field_1687, m.method_10074()) || !this.mc.field_1687.method_8320(m.method_10084()).method_45474()) continue;
                    out.add(m.method_10062());
                }
            }
        }
        out.sort(Comparator.comparingDouble(p -> this.mc.field_1724.method_5649((double)p.method_10263() + 0.5, (double)p.method_10264() + 0.5, (double)p.method_10260() + 0.5)));
        return out;
    }

    private class_1542 bq(class_2338 pos, double radius) {
        class_238 box = new class_238(pos).method_1014(radius);
        class_1542 best = null;
        double bestD = Double.MAX_VALUE;
        for (class_1297 entity : this.mc.field_1687.method_8333(null, box, e -> true)) {
            class_1542 item;
            double d;
            if (!(entity instanceof class_1542) || !((d = (item = (class_1542)entity).method_5649((double)pos.method_10263() + 0.5, (double)pos.method_10264() + 0.5, (double)pos.method_10260() + 0.5)) < bestD)) continue;
            bestD = d;
            best = item;
        }
        return best;
    }

    private List<SupplyRule> br() {
        ArrayList<SupplyRule> out = new ArrayList<SupplyRule>();
        for (String entry : (List)this.u.get()) {
            String[] p = entry.split((String)ElytraCollectorModule.eb((char)1383202933));
            if (p.length < 3) {
                this.warning("\u7269\u8d44\u914d\u7f6e\u683c\u5f0f\u9519\u8bef: " + entry, new Object[0]);
                continue;
            }
            class_2960 id = class_2960.method_12829((String)p[0].trim());
            if (id == null || class_7923.field_41178.method_63535(id) == class_1802.field_8162) {
                this.warning("\u672a\u77e5\u7269\u54c1: " + p[0], new Object[0]);
                continue;
            }
            try {
                out.add(new SupplyRule((class_1792)class_7923.field_41178.method_63535(id), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim())));
            }
            catch (NumberFormatException e) {
                this.warning("\u7269\u8d44\u6570\u91cf\u683c\u5f0f\u9519\u8bef: " + entry, new Object[0]);
            }
        }
        return out;
    }

    private boolean bs() {
        for (SupplyRule r : this.br()) {
            if (this.bu(r.e) >= r.f) continue;
            return true;
        }
        return false;
    }

    private boolean bt(class_1792 item) {
        for (SupplyRule r : this.br()) {
            if (r.e != item || this.bu(item) >= r.g) continue;
            return true;
        }
        return false;
    }

    private int bu(class_1792 item) {
        int n = 0;
        for (int i = 0; i < 36; ++i) {
            class_1799 st = (class_1799)this.mc.field_1724.method_31548().method_67533().get(i);
            if (st.method_7909() != item) continue;
            n += st.method_7947();
        }
        return n;
    }

    private int bv() {
        return this.bu(class_1802.field_8833);
    }

    private int bw() {
        int n = 0;
        for (int i = 0; i < 36; ++i) {
            if (!this.bh((class_1799)this.mc.field_1724.method_31548().method_67533().get(i))) continue;
            ++n;
        }
        return n;
    }

    private int bx(class_1792 item) {
        for (int i = 0; i < 36; ++i) {
            if (((class_1799)this.mc.field_1724.method_31548().method_67533().get(i)).method_7909() != item) continue;
            return i;
        }
        return -1;
    }

    private int by() {
        class_2378 reg = this.mc.field_1687.method_30349().method_30530(class_7924.field_41265);
        class_6880 entry = reg.method_47983((Object)((class_1887)reg.method_29107(class_1893.field_9099)));
        for (int i = 0; i < 36; ++i) {
            class_1799 st = (class_1799)this.mc.field_1724.method_31548().method_67533().get(i);
            if (class_1890.method_8225((class_6880)entry, (class_1799)st) <= 0) continue;
            return i;
        }
        return -1;
    }

    private int bz() {
        for (int i = 0; i < 36; ++i) {
            if (!this.bh((class_1799)this.mc.field_1724.method_31548().method_67533().get(i))) continue;
            return i;
        }
        return -1;
    }

    private int ca() {
        int n = 0;
        for (int i = 0; i < 36; ++i) {
            if (!((class_1799)this.mc.field_1724.method_31548().method_67533().get(i)).method_7960()) continue;
            ++n;
        }
        return n;
    }

    private boolean cb(class_2338 pos, double tolerance) {
        double dz;
        if (this.ag < 6) {
            return false;
        }
        if (PathManagers.get().isPathing()) {
            return false;
        }
        double dx = this.mc.field_1724.method_23317() - ((double)pos.method_10263() + 0.5);
        return dx * dx + (dz = this.mc.field_1724.method_23321() - ((double)pos.method_10260() + 0.5)) * dz <= tolerance * tolerance;
    }

    private float cc(int x, int z) {
        int i = x / 2;
        int j = z / 2;
        int k = x % 2;
        int l = z % 2;
        float f = 100.0f - (float)Math.sqrt((double)x * (double)x + (double)z * (double)z) * 8.0f;
        f = ElytraCollectorModule.cd(f);
        for (int rx = -12; rx <= 12; ++rx) {
            for (int rz = -12; rz <= 12; ++rz) {
                long k1 = i + rx;
                long l1 = j + rz;
                if (this.b == null || k1 * k1 + l1 * l1 <= 4096L || !(this.b.sample2D((double)k1, (double)l1) < (double)-0.9f)) continue;
                float f1 = (Math.abs((float)k1) * 3439.0f + Math.abs((float)l1) * 147.0f) % 13.0f + 9.0f;
                float f2 = k - rx * 2;
                float f3 = l - rz * 2;
                float f4 = 100.0f - (float)Math.sqrt(f2 * f2 + f3 * f3) * f1;
                f4 = ElytraCollectorModule.cd(f4);
                f = Math.max(f, f4);
            }
        }
        return f;
    }

    private static float cd(float value) {
        if (value < -100.0f) {
            return -100.0f;
        }
        return Math.min(value, 80.0f);
    }

    private double ce(int blockX, int blockZ) {
        return ((double)this.cc(blockX / 8, blockZ / 8) - 8.0) / 128.0;
    }

    private boolean cf(int chunkX, int chunkZ) {
        int blockX = chunkX * 16 + 8;
        long sx = blockX >> 4;
        int blockZ = chunkZ * 16 + 8;
        long sz = blockZ >> 4;
        if (sx * sx + sz * sz <= 4096L) {
            return false;
        }
        return this.ce(blockX, blockZ) >= -0.0625;
    }

    private boolean cg() {
        int[][] cols;
        int chunkX = this.ae.c.getX();
        int chunkZ = this.ae.c.getZ();
        ChunkRand r = new ChunkRand();
        r.setSeed(this.ai);
        long a = r.nextLong();
        long b = r.nextLong();
        r.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ this.ai);
        BlockRotation rotation = BlockRotation.getRandom((JRand)r);
        int xOff = 5;
        int zOff = 5;
        if (rotation == BlockRotation.CLOCKWISE_90) {
            xOff = -5;
        } else if (rotation == BlockRotation.CLOCKWISE_180) {
            xOff = -5;
            zOff = -5;
        } else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
            zOff = -5;
        }
        int posX = (chunkX << 4) + 7;
        int posZ = (chunkZ << 4) + 7;
        for (int[] c : cols = new int[][]{{posX, posZ}, {posX, posZ + zOff}, {posX + xOff, posZ}, {posX + xOff, posZ + zOff}}) {
            if (this.mc.field_1687.method_8393(c[0] >> 4, c[1] >> 4)) continue;
            return true;
        }
        int h1 = this.mc.field_1687.method_8624(class_2902.class_2903.field_13202, cols[0][0], cols[0][1]);
        int h2 = this.mc.field_1687.method_8624(class_2902.class_2903.field_13202, cols[1][0], cols[1][1]);
        int h3 = this.mc.field_1687.method_8624(class_2902.class_2903.field_13202, cols[2][0], cols[2][1]);
        int h4 = this.mc.field_1687.method_8624(class_2902.class_2903.field_13202, cols[3][0], cols[3][1]);
        int min = Math.min(Math.min(h1, h2), Math.min(h3, h4));
        if (((Boolean)this.r.get()).booleanValue()) {
            this.cm("city=(" + chunkX + "," + chunkZ + ") rotation=" + String.valueOf(rotation) + " min=" + min);
            this.ch(posX, posZ, h1);
            this.ch(posX, posZ + zOff, h2);
            this.ch(posX + xOff, posZ, h3);
            this.ch(posX + xOff, posZ + zOff, h4);
        }
        return min >= 60;
    }

    private void ch(int x, int z, int realHeight) {
        float rawF = this.cc(x / 8, z / 8);
        double e = ((double)rawF - 8.0) / 128.0;
        int vanilla = this.ci(x, z);
        this.cm("col(" + x + "," + z + ") real=" + realHeight + " vanilla=" + vanilla + " E=" + String.format((String)ElytraCollectorModule.eb((char)-17563604), e) + " rawF=" + String.format((String)ElytraCollectorModule.eb((char)971702319), Float.valueOf(rawF)));
    }

    private int ci(int x, int z) {
        if (this.c == null) {
            return 0;
        }
        int x0 = Math.floorDiv(x, 4) * 4;
        int z0 = Math.floorDiv(z, 4) * 4;
        double xf = (double)(x - x0) / 4.0;
        double zf = (double)(z - z0) / 4.0;
        double e00 = ((double)this.cc(x0 / 8, z0 / 8) - 8.0) / 128.0;
        double e10 = ((double)this.cc((x0 + 4) / 8, z0 / 8) - 8.0) / 128.0;
        double e01 = ((double)this.cc(x0 / 8, (z0 + 4) / 8) - 8.0) / 128.0;
        double e11 = ((double)this.cc((x0 + 4) / 8, (z0 + 4) / 8) - 8.0) / 128.0;
        double n00 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0, 256, z0));
        double n10 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0 + 4, 256, z0));
        double n01 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0, 256, z0 + 4));
        double n11 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0 + 4, 256, z0 + 4));
        for (int cell = 63; cell >= 0; --cell) {
            int yb = cell * 4;
            double b00 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0, yb, z0));
            double b10 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0 + 4, yb, z0));
            double b01 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0, yb, z0 + 4));
            double b11 = this.c.method_40464((class_6910.class_6912)new class_6910.class_6914(x0 + 4, yb, z0 + 4));
            double c000 = ElytraCollectorModule.cj(e00 + b00, yb);
            double c010 = ElytraCollectorModule.cj(e00 + n00, yb + 4);
            double c100 = ElytraCollectorModule.cj(e10 + b10, yb);
            double c110 = ElytraCollectorModule.cj(e10 + n10, yb + 4);
            double c001 = ElytraCollectorModule.cj(e01 + b01, yb);
            double c011 = ElytraCollectorModule.cj(e01 + n01, yb + 4);
            double c101 = ElytraCollectorModule.cj(e11 + b11, yb);
            double c111 = ElytraCollectorModule.cj(e11 + n11, yb + 4);
            for (int y = yb + 3; y >= yb; --y) {
                double c;
                double yf = (double)(y - yb) / 4.0;
                double x0z0 = c000 + yf * (c010 - c000);
                double x1z0 = c100 + yf * (c110 - c100);
                double z0v = x0z0 + xf * (x1z0 - x0z0);
                double x0z1 = c001 + yf * (c011 - c001);
                double x1z1 = c101 + yf * (c111 - c101);
                double z1v = x0z1 + xf * (x1z1 - x0z1);
                double v = z0v + zf * (z1v - z0v);
                double d = 0.64 * v;
                double d2 = d < -1.0 ? -1.0 : (c = d > 1.0 ? 1.0 : d);
                if (!(c / 2.0 - c * c * c / 24.0 > 0.0)) continue;
                return y + 1;
            }
            n00 = b00;
            n10 = b10;
            n01 = b01;
            n11 = b11;
        }
        return 0;
    }

    private static double cj(double f, int y) {
        double top = y <= 56 ? 1.0 : (y >= 312 ? 0.0 : (312.0 - (double)y) / 256.0);
        double middle = -23.4375 + top * (f + 23.4375);
        double bottom = y <= 4 ? 0.0 : (y >= 32 ? 1.0 : ((double)y - 4.0) / 28.0);
        return -0.234375 + bottom * (middle + 0.234375);
    }

    private boolean ck(int chunkX, int chunkZ) {
        ChunkRand r = new ChunkRand();
        r.setSeed(this.ai);
        long a = r.nextLong();
        long b = r.nextLong();
        r.setSeed((long)chunkX * a ^ (long)chunkZ * b ^ this.ai);
        BlockRotation rotation = BlockRotation.getRandom((JRand)r);
        int xOff = 5;
        int zOff = 5;
        if (rotation == BlockRotation.CLOCKWISE_90) {
            xOff = -5;
        } else if (rotation == BlockRotation.CLOCKWISE_180) {
            xOff = -5;
            zOff = -5;
        } else if (rotation == BlockRotation.COUNTERCLOCKWISE_90) {
            zOff = -5;
        }
        int posX = (chunkX << 4) + 7;
        int posZ = (chunkZ << 4) + 7;
        int min = this.ci(posX, posZ);
        min = Math.min(min, this.ci(posX, posZ + zOff));
        min = Math.min(min, this.ci(posX + xOff, posZ));
        min = Math.min(min, this.ci(posX + xOff, posZ + zOff));
        if (((Boolean)this.r.get()).booleanValue()) {
            this.cm("city=(" + chunkX + "," + chunkZ + ") rotation=" + String.valueOf(rotation) + " predMin=" + min);
        }
        return min >= 60;
    }

    private Path cl() {
        return this.mc.field_1697.toPath().resolve((String)ElytraCollectorModule.eb((char)1301217398));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void cm(String msg) {
        if (!((Boolean)this.r.get()).booleanValue()) {
            return;
        }
        try {
            String line = LocalTime.now().format(DateTimeFormatter.ofPattern((String)ElytraCollectorModule.eb((char)-524484489))) + " " + msg + System.lineSeparator();
            Object object = this.cx;
            synchronized (object) {
                Files.writeString(this.cl(), (CharSequence)line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        }
        catch (Exception e) {
            this.error("\u8c03\u8bd5\u65e5\u5fd7\u5199\u5165\u5931\u8d25: " + e.getMessage(), new Object[0]);
        }
    }

    private String cn(class_2338 head) {
        return head.method_10263() + "," + head.method_10260();
    }

    private boolean co(class_2338 class_23382) {
        return ElytraVisitedFix.isVisited((Object)this, class_23382, this.t19IgnoreVisited);
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void cp(class_2338 head) {
        List list = (List)this.o.get();
        synchronized (list) {
            String key = this.cn(head);
            if (!((List)this.o.get()).contains(key)) {
                ((List)this.o.get()).add(key);
            }
        }
    }

    private void cq() {
        class_1533 frame = this.df((Double)this.m.get());
        if (frame == null) {
            if (this.af != null) {
                this.cx(this.af.b);
            }
            frame = this.df((Double)this.m.get() + 2.0);
        }
        if (frame != null) {
            this.mc.field_1761.method_2918((class_1657)this.mc.field_1724, (class_1297)frame);
            this.info((String)ElytraCollectorModule.eb((char)1932066937), new Object[0]);
        } else {
            this.info((String)ElytraCollectorModule.eb((char)762511482), new Object[0]);
        }
    }

    private void cr() {
        class_1542 item = this.di();
        if (item != null) {
            PathManagers.get().moveTo(item.method_24515(), false);
        }
    }

    private void cs() {
        if (this.ct()) {
            return;
        }
        int slot = this.dm();
        if (slot == -1) {
            return;
        }
        InvUtils.move().from(slot).toArmor(2);
        this.info((String)ElytraCollectorModule.eb((char)-2112421765), new Object[0]);
    }

    private boolean ct() {
        class_1799 chest = this.mc.field_1724.method_6118(class_1304.field_6174);
        return chest.method_7909() == class_1802.field_8833 && chest.method_7919() == 0;
    }

    private void cu(double x, double z) {
        double dx = x - this.mc.field_1724.method_23317();
        double dz = z - this.mc.field_1724.method_23321();
        this.mc.field_1724.method_36456((float)Math.toDegrees(Math.atan2(-dx, dz)));
        this.mc.field_1690.field_1894.method_23481(true);
    }

    private void cv() {
        FindItemResult fw = InvUtils.findInHotbar((class_1792[])new class_1792[]{class_1802.field_8639});
        if (!fw.found()) {
            FindItemResult inv = InvUtils.find((class_1792[])new class_1792[]{class_1802.field_8639});
            if (inv.found()) {
                InvUtils.move().from(inv.slot()).toHotbar(1);
                this.info((String)ElytraCollectorModule.eb((char)-1941372804), new Object[0]);
            }
            return;
        }
        if (fw.isOffhand()) {
            this.mc.field_1761.method_2919((class_1657)this.mc.field_1724, class_1268.field_5810);
        } else {
            InvUtils.swap((int)fw.slot(), (boolean)true);
            this.mc.field_1761.method_2919((class_1657)this.mc.field_1724, class_1268.field_5808);
            InvUtils.swapBack();
        }
    }

    private void cw() {
        this.mc.field_1690.field_1894.method_23481(false);
    }

    private void cx(class_2350 d) {
        float yaw = switch (d) {
            case class_2350.field_11035 -> 0.0f;
            case class_2350.field_11039 -> 90.0f;
            case class_2350.field_11043 -> 180.0f;
            case class_2350.field_11034 -> -90.0f;
            default -> 0.0f;
        };
        this.db(yaw, this.mc.field_1724.method_36455());
    }

    private float cy(class_2338 pos) {
        double dx = (double)pos.method_10263() + 0.5 - this.mc.field_1724.method_23317();
        double dz = (double)pos.method_10260() + 0.5 - this.mc.field_1724.method_23321();
        return (float)Math.toDegrees(Math.atan2(-dx, dz));
    }

    private double cz(class_2338 pos) {
        double dx = (double)pos.method_10263() + 0.5 - this.mc.field_1724.method_23317();
        double dz = (double)pos.method_10260() + 0.5 - this.mc.field_1724.method_23321();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private void da(float targetYaw, float targetPitch) {
        this.mc.field_1724.method_36456(ElytraCollectorModule.dc(this.mc.field_1724.method_36454(), targetYaw, ((Double)this.l.get()).floatValue()));
        this.mc.field_1724.method_36457(ElytraCollectorModule.dc(this.mc.field_1724.method_36455(), targetPitch, ((Double)this.k.get()).floatValue()));
    }

    private void db(float targetYaw, float targetPitch) {
        float speed = ((Double)this.l.get()).floatValue();
        this.mc.field_1724.method_36456(ElytraCollectorModule.dc(this.mc.field_1724.method_36454(), targetYaw, speed));
        this.mc.field_1724.method_36457(ElytraCollectorModule.dc(this.mc.field_1724.method_36455(), targetPitch, speed));
    }

    private static float dc(float current, float target, float speed) {
        float d;
        for (d = target - current; d > 180.0f; d -= 360.0f) {
        }
        while (d < -180.0f) {
            d += 360.0f;
        }
        if (Math.abs(d) <= speed) {
            return target;
        }
        return current + Math.signum(d) * speed;
    }

    private static boolean dd(class_2680 state) {
        String id = class_7923.field_41175.method_10221((Object)state.method_26204()).method_12832();
        return id.equals((String)ElytraCollectorModule.eb((char)-1376124803)) || id.equals((String)ElytraCollectorModule.eb((char)-1956904834));
    }

    private DragonHead de(class_2338 center, int radius, int yRange) {
        class_2338.class_2339 pos = new class_2338.class_2339();
        for (int dx = -radius; dx <= radius; ++dx) {
            for (int dz = -radius; dz <= radius; ++dz) {
                for (int dy = -yRange; dy <= yRange; ++dy) {
                    pos.method_10103(center.method_10263() + dx, center.method_10264() + dy, center.method_10260() + dz);
                    class_2680 s = this.mc.field_1687.method_8320((class_2338)pos);
                    if (!ElytraCollectorModule.dd(s)) continue;
                    class_2350 facing = s.method_28498((class_2769)class_2741.field_12525) ? (class_2350)s.method_11654((class_2769)class_2741.field_12525) : class_2350.field_11043;
                    return new DragonHead(pos.method_10062(), facing);
                }
            }
        }
        return null;
    }

    private class_1533 df(double reach) {
        class_238 box = this.mc.field_1724.method_5829().method_1014(reach);
        class_1533 best = null;
        double bestD = Double.MAX_VALUE;
        for (class_1297 entity : this.mc.field_1687.method_8333((class_1297)this.mc.field_1724, box, e -> true)) {
            class_1533 frame;
            double d;
            if (!(entity instanceof class_1533) || !((d = (frame = (class_1533)entity).method_5858((class_1297)this.mc.field_1724)) < bestD)) continue;
            bestD = d;
            best = frame;
        }
        return best;
    }

    private class_1533 dg(class_2338 pos) {
        for (class_1297 entity : this.mc.field_1687.method_8333(null, new class_238(pos), e -> e instanceof class_1533)) {
            if (!(entity instanceof class_1533)) continue;
            class_1533 frame = (class_1533)entity;
            return frame;
        }
        return null;
    }

    private boolean dh() {
        if (this.af == null) {
            return false;
        }
        class_238 box = new class_238(this.af.n);
        for (class_1297 entity : this.mc.field_1687.method_8333(null, box, e -> e.method_5864() == class_1299.field_6109)) {
            if (!entity.method_24515().equals((Object)this.af.n)) continue;
            return true;
        }
        return false;
    }

    private class_1542 di() {
        class_238 box = this.mc.field_1724.method_5829().method_1014(32.0);
        class_1542 best = null;
        double bestD = Double.MAX_VALUE;
        for (class_1297 entity : this.mc.field_1687.method_8333((class_1297)this.mc.field_1724, box, e -> true)) {
            double d;
            class_1542 item;
            if (!(entity instanceof class_1542) || (item = (class_1542)entity).method_6983().method_7909() != class_1802.field_8833 || !((d = item.method_5858((class_1297)this.mc.field_1724)) < bestD)) continue;
            bestD = d;
            best = item;
        }
        return best;
    }

    private boolean dj() {
        return this.dm() != -1 || this.dl() != -1;
    }

    private boolean dk() {
        return this.mc.field_1724.method_6118(class_1304.field_6174).method_7909() == class_1802.field_8833;
    }

    private int dl() {
        for (int i = 0; i < this.mc.field_1724.method_31548().method_67533().size(); ++i) {
            if (((class_1799)this.mc.field_1724.method_31548().method_67533().get(i)).method_7909() != class_1802.field_8833) continue;
            return i;
        }
        return -1;
    }

    private int dm() {
        for (int i = 0; i < this.mc.field_1724.method_31548().method_67533().size(); ++i) {
            class_1799 s = (class_1799)this.mc.field_1724.method_31548().method_67533().get(i);
            if (s.method_7909() != class_1802.field_8833 || s.method_7919() != 0) continue;
            return i;
        }
        return -1;
    }

    private long dn(String s) {
        if (s == null || s.equals((String)ElytraCollectorModule.eb((char)-170983419)) || s.isEmpty()) {
            return -7346913998703726680L;
        }
        try {
            return Long.parseLong(s);
        }
        catch (NumberFormatException e) {
            return s.hashCode();
        }
    }

    static {
        byte[] byArray = "\u0010\u00e0\u00dc\u0019\t*\u00df\u00c5\u0085\u00b2)'\u0080\u0099\u00ef*\u00ba8\u00b22\u0098\u009a\u00adNE$uz\u00d3\u0016\u00c9Bf\bF\u00e0r\u00a0\u00bf\u00cf\u00e6\u00aaU\u00a7Q9l`\u00dcXc\u00af\u008b7[\u00c9\u007f\u0002Kpi\u009f\u0010\u00e3\u0017\u0099i\u0092\u00cd\u009eR\u00bf\u00c1\nj\u0012\u0007\u00d1+\u00a8$!\u00a4V\u00c7\u00f9vH\\\u0087\u00ccGO\u0098\u0000X\u008d\u00e0b\u00ebgoR\u000bjU\u0093\u00fe\u00e9C\u0083-\u0014\u001b\u00d8\u0086\u00cd\u0019\u00b1\u000f\u00db\u001f\u009a\u00057`\r\u0003\u00c4Q\u00dc\u00ee\u00e5\u00a7\u0098\u00e9\u00a2P\u00e5`\u0092\u00ab\u00eb\u00f4\f\u009aFj\u00e5\u00cc\u00b9\u00d5\u00920\u00e0+\u0006\u0010\u00de\u00b6\u00eb\u0013\u00c3\u00fd\u00abv=\f\u00a9Q\u00027\u00ae\u00b8\u00f06[b\u00cd@\u0002\u00bb\u0088\u008c\u001f\"\u00ae\u00f5\u0089\u0089^\u00a7'\u0080\u0096\u0012\u00ff!T\u00a7\u008c-\u00f1Ke9\u0080f\u00c1\u00fcp?_\u008b\u0007]\u00b6d;t`\u00e9C\u00bc}\u0000-0\u00b7\u00dc\u00f1\u00811N-\nh\u00b8a\u00c1\u00118Hz\u0016\u00ce\u00b7\u00bcS\u00ca\u00f084U`9\u00ab\u00c6u\u00b2$D|\u00b6\u008cF\u00a10\r\u00ef<\u00e4\u00c3l?)\u00ca6\u00e6X\u00cc\u00dd\u0019\u0082\u00102Y\u0089\u00d9\u0091\u00ee\u00bb(\u00dc\u00b0\u001e\u00c6fU\u00e2}\u001f)}\u00b8\u0088\u00018)\u001c\u00e8\u0089\u00c8\u00d5\u00bd\u00e7:\u00e7\u00d5\u0094\u00d2\u008fh\u00d7\u0097P\u0003\u0010\u0005\u00f2S\u008b\u00b9\u00ad\u00efu\u00d0\u00e8\u00ec\b\u0015\t\u00e0\u00f9\u0000\u00b1\u00d8:\u00d3/+\u00f7\u0013G\u00c66\u00fd\u00c0\u00f0a=\u0004A\u00fc\u00f2\u00cd\u00d4j\u0016\u001c\u000b\u00fc\u00e0\u00da`\u009d\u0091<\u0016\u0083\u007f\u001a\u0090\u00d4\u0084\u00a3\u0013\u00d5\u00d9\u00fa\u00c00\u0001\u00b7y\u00188u\u008f$\u00dc\u00a6\u00af\u0083\u00fa\u000f\u00fel\u00a6=\u0004\u00fd&\u00e0PnC-N\r\u00e7*\u00b2{\u0082q#\u0014\u00ad!\u0005\u009dT\u00fe^\u0099\u0003QP\u0098\u00f80\u00b9\r_\u0089O[\u00dd\u00a0e\u007f\u00f4\u00c7\u00f8\u00b1\u0004;\u0097o\u00ca\u00b4\u0089-\u00aa\u0092\u00f3\u00fe\u00c1iJ3\u001a\u0093C\u00af\u00fe%\u00a8\u00b7q\u00b3M\u00f4\u00fc\u00e8$\u0099yK\u00e2\u00c2Iw\u0081\u008f\u001c\u0011\u0098\u00e92\u0096I\u0007\u00a3O<\u00af*\u0093\u00c6\u00cf\u00a3\u009b\u00c6:\u00da\u00c1\u00f1%hO6\u00a2\u0093l\u00f4\u00c4Iy\u00f7f\u00e9\u00d1\u0088\u00a6\u009aR\u00e0+h}\u0086\u001c\u0001\u0094\u0098}\u00b1\u000f\u00f27\u00e3{\u00d6\u00ae\n\u00ad\u00f3\u00d4s\u00e4\u00ab\u00c7\u00beS\u001e~\u00f4\u008c\u0014V\u008c7\u00beJ\u00a2\f\rc\u00cd\u0016\u00b9!w\u0006S\u00d0\u0012\u00e3\u0082\u00e6\u00f5*k\u00ce9}\u0090\u00abz\u00edX'\u00a8\u00a0hV,\u00d7Sm\u001d\u008fq\u0084v`W\u001e\u00cc\u008f\u00b3#\u00d7%\u000bz\u00d8@d3\u008c\u0093Y\u00cc'\u00f0\u0099M\u0019\u00a7\u00bc\u00ee\u00e5M)R\u00cb\u00e4 \u00bd\u00a2v\u00b5\u00dd\u00ac\u00d7\u0098\u00e3Q\u00cc\u00f4\u0017\u00e8\u0012\u0082\"I\u008d\u008f]]\u00b9\u0086\u0000\u00c0ZE\u00af\u00bb\u00fbt\u00bf\u00bckt\u009f\u00be)O\u009d|\u00f1R\u001b\u00c6K\u0017\u0014K\u00bf\u0086\u00bf,#w\u00ce\u00d88\u00a8+7\u0083\u00d0\u0092\u00dc\u00a9\u0080u\u00d3r\u00b7\u00f1>\n\u00f4\u00d2\u00b3Y\u00c2[KE\u008agT\u0006\u00da\u009eoJN\u00ces\u001a\u0094\u00e1\\\u00b8\u00c2\u0080\u00d1\u00adg\u007f\u000f\u00ad\u0092I\u0010#\u0015/\u00ea\u0094\u00e6~J\u00d2OH\u00f4t\u00d3Tn\n<Nl\u009e\u00da\u009a`\u00a2|>\u0002\u00dc\u0019\u00f8\u0082\u001c\u00b4G&\u00a3\u00ces\u00e4K8\u00e0*v\u00d5j\u0004\u0092c]\u0014\u00d4gmK\u00d8vN\u0093Y\u009b\u00eb\u00a0\u008f\u00f9\u001c\u001d\u00a4F\u009b\u00b1\u00e8@)\u00fdk\u001a\u00d1\u00d9\u00f5\u009c\u00b3\u007f\u00f7$\u00b1\u00b2$\u000e>\u00bc\u00a3\u00bb\u00e2\u00cd\u00d1\u00d7\u00eb\u00da\u00b4\u00ec\u009d\u00f6\u00d54v\u00aaI\u00bb\u0016\u0012t\u0017\u001c\u00f8D\u00a4\u00eb\u00d11\u00cb\u00e0O\u00c3I\u009a6\u00bd2\u009f_s*\u0013e\u00d4\u00b2\u00b7\u00c3\u00e6\u00b3\u00ab\u00d52hZ\u0091\u00a8\u00d8\u00d2\u0004R(\u0018&\u00ee9\u0017\u00ed\u0097\u008a\u00a4\u00ea\u0084\u00f6n6(\u00e1\u0094I\u001e\u0014\u00ca\u00a2W\u0086@\u001b\u008b\u00f0%Zy\u0011\u00c8\u000e\u0015j\u00b8\u0086\u0085_\u0016,4\u000e\u0097\u001a\u00d6d{\u001683\u0016\u00a5\u00cc\u00afr_7\u0085\u001f\u00e0}\u00ca\u000f\u00e9\u00a1\u00af \u00b8\u009a\u0014o\u00f4\u00bd\u00fe\u008e|{&\u0011\u0098&\u008a\u00cd\u00d8\u00b98\u0086PU\r^\u0013\u00d6\u00c3\u0098\u00bc\u00fd\u00d5\u00e4\u00c2\u00a0\u001a\u00ebN\u00dc\u009f\n\u00a5gX\u00d2\u00a3\u00c4|q\u00cc\u0088\u00a4\u008f|+j\u00f6\u008c\u008d\u008a&\u00efB\u0018\u00b6`\u00d4'\u00f9\u00e5\u0015\u0089\n\u00d2\u00c6\u00b2$\u0080\u0096\u008ci\u0080\u00cc\u00cbg\u00959d\u001f\u00cc\u00a7\u00f2ET\u00b9\\\u00c1\u0007\u00c5\u0081\u00e1\fF\u008e\u00a9k\u00a7\u0019\u0087\u00d1A\u00b8\u00e6\u00b4N\u00f9\u000b\u009d\u00fa\u007f\u00e7R\u00d1\u00d7\u00d7\u00c8\u00dao:\u000e\u00f2\u0098\u009bSWS\u0016[\u00abFUT\u00cbx\u009f0\\\\\u00fa)^\u00f1\u00b6w\u0001G\u0006b\u00cd\u009a?\u00f7p\u0001\u0007\u00f7\u000b\u00f16\u001f6\u00d8\u00a4\u0006/[\u00a1H\u00e0\u00de\u00eb\u0091)\nzH\u0082Sl\u00cb\u0000>7\u00cb<\u000b\nu\u0016\u00b6\u00f3\u00a6\u0081\u0010T\u0098\u00d4\u00e3\u0088\u000fQ\u0095\u00aa\u0010\u009d\u00ad\u000b\u00c8\u009e\u00a1\b\u00df\u0093\u00een\u0082]\u00c9\u00e0\u008f\u00b9$\u00f0\u00a2|\u00d8\n\u0010\u0001B+\u00e1\u0001T!(\u00a5\u0099K\u009b\u00ec?D\u0010\u00a67O\u0096\u00b2\u0015\u0006\u0002\u0090\u00ad@2\u00d3j\u00e1\\H%1/8\u00b0Zy7He\u00a4h4\u00b6\u00f1\u00deK\u009a\u0004\u00df\u00c9:\u00a2\u00d4\u0083\u00ad\u00b0*\f\u00c5rV@-\u00c0j\u0018\u00a5\u00f4d\u00821\u00ae\u001ftG\u00ba\u001a\u008e\fS\u00d6\u00f1\u00f8Es/\u0099[\u0091\u009d\u00b6\u00e0\u00ff\u009f\u0092UtSn\rIH3`\u0097oN\u00b2\u00b5\u00ed\u0092\u00f8\u00d5\u0018O\u00deF\u00a9OIC\u008f\u00df%\u00c7\u0083\u00be\u001a0\u009a0'Z\u00ce-\u0093\u0081\u00eb\u008esk&T\u0096b/\u009a\u0017(\u0085\u00f3\u00a9|v\u000etU\u00c3s\u00d2;\u009c2\u00a9\u00e7e\u009a\u00f4Ei\u0086\u0002\u00f8\u00fe\u0002\u0089\u001d=\u00c7\u0094\u00a3t\u00cdf\u00109\u00b1\u0005\u00eb\u00c8o\u001dJ\u00da\u009dUZOc\u00a0\u00d4\u00a0<\u00e4\u007f(6O\f\u0000q\u009e\u00a6\u00d8\u00c3\u00b3`\u00b8:\u00a6\u0081\u00b5\u0082\u0012\u00978\u0081\u00f2\u00fc]\u00ac\u00a5\u0012+v\u00d7'\u00b1\u00dex\u00b3\u00a5\u00d4+1O7-\u009e\u00dd\u0082\u00d7H\u008d\u00eb\u0091F\f\u00a1x\u0093\u00fa\u00ab\u00d1\u00d0\u00deaY\u00fb)\u009f\u00cc\u00dfx\u00ce\u00dekU\u00a7\u00b9\u00d5\u0015E\u00eb\u00c5i\u00c9A\u00b6+\"\u00f4\u00c3\u00a4*\u00f5Z\u00a8\u009a\u00c0\u00bd\u008f\u00f2\u0002\u00fc\u0016\u00c9\u0007\u00d6\u00e3\u00a3(\u00f6\u00e2eU\u00d3\"\u0091\u007f?y\u00ed\u00d9\u00fb\rO\u009f\u0006')\u00e4;\u00a7,=p\u0000\u00e3\u0093\u00d3R\u00edp\u000f`\u00bf\u0013\u0090\u0085\u00c70\u00e4}\u00f0\u00df\u0018\u00c7\u0085a\u008ah\u00fa\u0082\u009d\u00a0\u00e5\u00ed\u009a\u001c#\u0080*\u00bbm\u00e1\u009a\u00d9\u00ea\u000b\u00c6\u00d7\u00a4\u00b3'\u00a3x\u0092\\\u00c6\u00f9\u00b6L*\u00ca<\u00c2\u00dc\u00ef\u0000\u009a\u00c6\u0088\u008eO\u009d7\u0087\u00f1\u00f9OBq\u00a4*_\t\fg\u00b8\f\u00fe>4\u00f2~\u00c2\u00c7\u00edn`\u00d7\u00ee\u00c7J<be\u000e}%U[j\u00d5\u00b9\u00c3\u00de\u00b9\u00c9[br\u007f\u0090\u00e8\bv\u00aa\u0013\u00b4\u00c2>&\b\u00f6\u00d2f8RI\u00d1\u0092\u008aO8\n\u00ad\u00ea\u00ca\u0089b\u009c\u00b2\u00a9rn\u00b6\u008bf\u00063N\u008e\u00cdPF\u00fe\u00d4\u00fd%t\u0089p\u00c7:^\u00e9Y\u0003i(\u00c4\u0094\u00fd\u008efn\u0004p\u00df\u00f6Uh#\u009e<\u0018\u0092r`?\u0085q\u00f8\u00c0\u0014\\\u001e3?\r\u00e5Y\u00c6\u00ce\u008dJs\u00d2\u00a7\u00a3\u00eca\u0014P^\u00d5\u00e0VI6;\u009b\u0012v\u0019\u000e#6-\u00dd\u00fc\u00c1h\u00e4\\H\u00fb\u00d3\u00bb\u0016 \u0011!I\u008a/S{\u0099\u00aa\u0096\u00fc\u00e7\u00a1\u0010\u0019\u00bf\u00d2@\u008f\u00de\u00f8\u000e\u009f\u00e4%\r4\u008f\u00e7AW\"\u00f3\u00b2\u00dc\u0092h\u00b5\u0088Re\u00bf:#>j\u00c0)d\u00f3\u00ca\u0018\u00b9'\u00f3\u00ab^\u0000Q%\u009a+[\u0091\u0016\u0088e\u00d0\u00cd\u00cfz\u00feA\u00c9\u001cj\u0002,A\u00cah\u00e22\u00be\"<\u00b8&\u0092;\u00b5\u00bf%9\u00e9`\u0093\u00e3\\o\u00d4B\u0089\u00b9F\u0002&Z-\u000bc?\u00c65\u0095\u00ab\n\u00f4\u00ed\u00a2\u00fd=\u00f9U\u00d0T\u00a2x\u00d7[F\u0094`\u0089\u008f\u0000t&-\u00f7\u00d2\u001a\u00cf\u00cc\u00c5\u00a8\u0004\u00aa\u00ea!\u00fa\u0014|\u00d4>\u00e8\u0096\u00a6\u00d7Qi\u00de\u0094Y\u00b0W\u00d2\u0016\u00f3\u00db\u00d7\u00c4%\fq\u0085h\n\b\u00da!\u00c0\u0084\u008a%0\u00b2\u007f\u00e3\u00d4(\u0086\t\u0092k!\u00faF\u00d2Y$O\u00af?\u0007\u00ba\u00fdWK\u00aa\u0099\u00efD\u00c8&q\u00b4\u00d7\u0083\u00d4\u00cf\u00c0A \b\u00fd\u00e9\u001e>\u0082\u00e9\f\u00e3\u00be~\u0086\u00bf\u009d\u00cc\u0005\u00c0\u00a8T\u00e8\u00f3\u00ef.G\u001f\u009a\u0019\u001f\u009c\u00b41\u008cd,r\u00abM\tl\u00bd\u0087\u009a\u0090\u008b9\u00ac\u0092\u008d\u00f0nv\u00bb5\u00f0$\u008a\u0016Ro\u0010\u009d\u00da8\u00b4\u0010%\u001et\u00d5r\u00e0~\u00a8CuY\u0019\u00c3\u00c0r-\u00c4\u00b6 \u0016\u00d9a\u00c8\u00ad\u00b7\u00a0 U\u00ae\u00c2\u00e2V\n\u00c5\u00e1NZ\u0002\u0081\bG\u0083:\r\u00f97\u000b\u00d9Q\u00f1\u0087\u00ca\u008bOq4\u0094}0\u0084 \u00b4\u00f8\u00a79 U\u00f5bf\u00d7\u0088\u0001\u008a\u00de:\u00caL'\u00fe\u00df\u009b\u00ed\u00f3\u00d9Z\u0000\u00db\u0081\u0098P\u00a8#\u00f3\u00b6{\u00c0<-Y\u007f\u00f8\u001fl\u009cP+\u00a1\t-\u0084\u00cf\u00f4\u00e9f\u0087Kr\u00db2\u00fem)\u00b3T\u0085Ih\u00f6\u00favIm\u0018\u0095K\u00fcv}A\u009c\u00c9B7\f\u001a}m\u00a6\u00dajT.\u00fa\u00cc\u00eb\u0002\u00d7\u0018*\u00c5\u00cc'\u00b2\u0097o\u0083\u00cb\u0089\u0090\u001a\u001d@N\u009b\u00a9!{M\u000eM\u009f:\u00f7\u00d3\u009a\u00b0o\u00ddr\u00a8\u00f0\u0096b\u00e6\u0000\u00e0\u00a2\u0085\t\u00eb\u0088G\u001f\u00c3\u00fe9\u00af\u00a5\u00cbu\u00c5(\u0089\u00f3<\u00abW\u00bfbiH\u00b0L\t\r\u00e0\u00bb$\u00faf\u00bf\u00adCu\u00adn\f\u009e.&\bn}=\u00d5\u00a1_\u00bal^e!\u00e5\u00f6\u001bG\u0006<\u00a0\u00a4y\u00a7#5W\u00db\u008e\u0012Zo\u0098\u00fc\u009c\u00e7\u0083\u00ade\u00e2\u001c\u0004\u00ddo\u00c9]^\u00ee\u00c1X\u00b3U\u00e1\u00ea\u00b5<\u001d+\u0013\u00fa=x}\u00c75\u00e5K;\u00fb#-\u00beu\u00ca%\u00c5\u00f03\u00cd\u007f\u00fd\u00ea\u00ad\u00ca\u00ee\u0005\u0002\u00dcFL~>\u00e1\u00dce\u00e1\u00fa2\u00d3\u00bf\u00ab\u00cc\u00c1O\u00fe\u00ea\u00b7\u00d66\u00ef[*\u00f6\u0089Oy\u0015\u00e9\u0018\u00fd\u009c^\u00b1\u00c6\u009a\u0091\u00e3+h\u00c5\t\u00d6\u00f6\u00a6\u00b6\u00e7\u00e4\u0000\u00b6\u00c99\u00f2v\u00d5\u00da\u00ec\u00c5\u00f5!\u0003%\u0011\u00d6\u00000\u008f\u00bd\u00e4\u00dfI5\u00ab\u00d7\u00af\u00cbft\u00a9\u00bc\u0093w\u00c8]B\u008c\u0091\u00ad\u008eh\u00e9V\u0096#:r\u00ef{\u00cc\u00fdZ!\u0019\u00ed\u000e\u00eev\u0007O\u00dd!h\u0098.\u00b2\u00d3/t\u0082m\u00c9{3\u008b\u00a5<<\u00aa\u009f\t\u00a6h\u001bqK\u00a4G\u00a3\u00bb>\u00b09\u00f8\u00c47_3\u00bc1\u00e6\u00fd\u00e0%\u00b9\u00e5D\u00b8+\u00f1tY\u00c0_O\u008b\u00a9\u00ed\u009c\u008eGZ\u00fb\u0012\u00da\u00d8\u0096\u00e0\u0087\u00f0\u0019\u00fdC\u00abB\u00e9s\u0091)\u00a0\u0006\u00b4\u00c9z\u00e7\u00de\u0002Nj]\u0098F\u0096\u00b2\rc\u009b\u0086d\u007fq\u00905\u0083>\u00b8\u00ee\u00db\u008axey\u009bn\u00cfa\u0086\u0014\u00e2\u0001\u00ac\u009c\u00be=@\u00c8\u00a2\u00a9\u009e\u00c7\u007f4\u00ba\u00a9\u00dfb\u0011O\u00b0\u009b\u00b1w\u00af\u00bc*x\u0011\u00dbb\u000e\u00a1KC\u0000\u0085\u0091\u00af5\u00a7\u00f3\u00f2\u00af\u00e2\u00ed\u007f\u00fc\u00a9\u00c2yP\u00a7\u008f\u00eb\u00ad\u00b9\u00ffp\u00f5Y\u001c@\u00ec*y\u0085\u00ea\u00d6\u00d3\u00b105\u00a30\u0092\u0010\u0087\u00ba\u0014:\u00e2x\u00a0 C\u0016{\u00f3`#\u00a2\u00ca<\u0093\u00f6B\f\u00b3}\u00cf\u00a0BT\u00e6\u00be\u007f\u00dc\u00cb\u00f0\u00b9\u00c6\u00ea\u00a6jt6\u00eeX\u0096\u0018Ze\u00f5<\u00c8\u00f5\u00ea\n\u00ba\u007fl\u001b\u00c0n\u00bd\u0090\u0001?>\u00bc\u00b8^T\u009f\u00f6$6n*\u00b8\b\u00bf|1A/Y\u00db\u00d2\u00f9$l\u000b\u00eee_8L\u00d1\u0099\u00f6\u0096\u009e/\u00c2B2U\u0014\u00c8\u001c#,\u00eb\u0005:0v\u001e|\u009f\\9\u00d4R\u007f\u001e\u00ecK\u00eca\u00be\u00a6\nQ\u00b0\u0088\u0092)\u0001-#\u0017+\u00af\b\u00d2\u00f5B\u00b4U\u0087\u00ea8\u00ea\u00d4\u00c3\u0091\u00e6|\u001a\u0004\u0091\u00f8\u00d6\u00c6*\u0082uMT\u0089\u00e9^\u00ad\u0002m\u00e2f\u00f1s\u00f3\u00ff\u0011\u0019\u00d2\u00f4\u001a\u00b1\u0084%\u00a4\\}\u0010\u00e2\u009fzq\u008d\u001eE<\u00bb\u0012\u0085{\u00d3\f\u00a1V\u00d2\u00b7fkF\u00b9Mcom\u00e7K\u0098\u0084\u008e\u00db\u00dc\u00bb\u00c4\u00ef\u009c\u008a\u0010\rl\u00f4\u00c0\u00b9M!\u00d7b\u0001\u007f\u0080=\u0099~\u00a8\u00e2%\u00c8\u009c\bw\u0007m\u00c7\u00daN\u00f5f\u008d\u0012\u000fx\u00dc>\u00fe\u0088\u00bf\u00ff\u00e3\u00fd1\u00b3\u00e0\u0012\u0095p-\u0013\\\u0082\u00fb\u00f3O\u00c6\u00f7\t\u00d8\u00dc4\u00c3\u00b4&\u0085\u00da\u00cc\u000f\u00e2\u008e\u00cchw\u0013+Y\u00b26\u0085\u008a\u00a4(\u0085\u00fb\u00ab]\u00a0X\u0080\u00a7E\u0015|D\u0087\u0011\u00de\u00b2X0\u00a6\"\u0099\u00d5\u00d0/\u0095\u008eJ\u00ab\u008c\u0080H4\u00c3\u009a\u0082\"\u00f1&U\u0017#\u00ba\u00809uzc\u00b5Y\u00a1X\u009d\b\u00de\u00d2+\u00ce4\\\u00a8\u00da\u00e8/\u00bd-|\u00a975\u0003?hO\u00d3\u0000|\u00f6\u00ff\u0080183\u00bd\u00d7\u00a6\u00fc\u009b\u00beQ\u0015\u009e\u00cf\u0012\\\n\u00e8\u001elQ\u00c4\u00d6c\u00b5=\u0018p9E3]\u0098\u00b9\u00e8\u0017\u0005C@\"\u00b6\u0083\u0017\u00a2\u00ab\u00fe\u00a8i\u00ff(P\u0011\u00f1C\u00c9Ns?\u0000\u0088j\u001dR\u0085L\u00b0\u00a1\u00bf\u0091\u00f5\u0007\u00a9\u00f3J\nY|$\u0094\u0080\u00b39t\u00fa#\u008b\u00b1\u00924\u00de\u00c8\u00a5\u00f7\u00f0\u00ce\u00b6r\u00f0\u00cd\u00b5be\u0005@\u0098\u00de\u00fa\u0003\u00c4?Q\u00eb\u0004uM\u0082\u001b0\u001eDW\u001f>\u00ea0\u0092\u00e1\u00d3\u00103\u00ec\f\u00d7>q}\u001a\u00c1\u00902/b\u0017U$\u000f\u00f5\u00f8\u0004\u00a4-x\u00a8\u00eakQ\u0084\u0018\u009c\u007f\u00c0\u0089\u00bd\u00f4\u0094\u00c3\u0099\n\u008aa0!\u000e\u00ce\u0088&}\u000f\u0092\u00d5\u0006t\u00d7\u00f9\u00f8\u00feS\u00b3\u0003\u0007\u009e\u00ce\u00f3\u00c4\u00e5\u00a9\u00f2\u0080\u00df(6\u00ca\u008a\u00aapT\u00e2\u001b\u0088\u00fbv\"f\u00e0\u00abl\u0083\u001db;{29\u0091\u001bd\u00bc\u00beFB:\r\u00ac\u00cdk\u00cc\u0083\u00bas\u0089\u00b3\u00bco\u00ae\u001ac\u00b0\u00da\u000f\u00ca|&d\u0001\u00d1r{\u000f=\u007fT\r\u00c2O\u00a0|KK7nN\u0002\u00b7\u0011\u0007\u00fe\u0085\u00fa=\u00da*\u00aby\u001b\u0013V\u00b4\u00e3fR\u00f8\u00a2L\u0086\u00cfVpU\u00d6E\u00d3w6F\u00e7\u0082\u009d+\u0085\u008b\u00c8\u00b22V\u00aaO\u0011\u008d&\u00f4\t\u00e2\u00aa\u00d1.h\t\u00ae\rt\u0092\u0092\u0010H0V\u0087\u00a2\u0082\u00e6]\u0095\u00b1\u009a\u00b7\u00c0 \u00f2L\u00c7\u00e6g\u00f3T\u0086\u000e\u00a13\u00e7\u00bb\u0089\u00c7j\u00dd\b\u0002V\u0018\u00a6\u00da \u00ce\u0003\u0080\u0001\u0090}8\u007fP_\u008ahU2eq\u00fdm\u00faTZ\u00a6\u00f8\u008c\\\u00d3\u00a5\u00e6\u00a1!@ac\u00f6\u00ed\u00c1\u00ae\b\u0086a\\s\u00e09\u00edO\u0095):\u00b7\u009b\u0011F\u009eL<\u00a3\u00f7N\u0081D.\r\u009c\u00b9\u000b^(T\u007f\u00be\u00c2nm\u0086\\z\u00cb;\u000fsg\u0000V\u00fa^\u00d7@\u00d7\u00fb\u00a92~b:\u00cbD\u00b2\u00f0\u00f3]L\u0086c\u009d\u00a4B\u00c9G\u00d3\u00a8\u0082\u00f5\u00ea\u00af^\u00f9`\u00d4_\u001e;\u0003M\u00e2~b\u000b\u00cfu\u00b1\u00c8\u00fdr\u0006\b\u00fbC\b]qB\f-\u00c1\u00c5\u0012\u00c9_\u00a8W\u00d2\u00edI\u0083\u00db\u0015\u009f\u00e3\u00d6A:\u0007\\=[\u00e7\u00c7\u00d21\u00a26\u00ec\u009bOs\u0081\u0015\u0090\u00911\u00eciO\\Z\u00ea\u009a88\u00e1\u001a\u0011R\u00acX\u00b8c\u00c0\u0013\u00d7\u00c0\u0091i<\u00ea,\u00ac\u00c0\u00827\u0081\u00cdd\u009f\b\u00c6\u008a\u00f2\u00ee\u0086M\u00b7\u0097^\u0013\u00c8\u00d4\u00f4\u0002\u0017\u008e\u009b%\\P\u00c5\u0002\u0097\u0002\u00aci\u00aa\u00bcS\u008c\u00a4J\u0090\u00dc\u00e1\u00a0\u00b1\u0085\u00ab\u0097\u0092\u00ef\u00eb\u0018D{RE\u00d1dg\u0019\u00b9\u00fd\u00b3MOjQ!;\u00f6n\u00d1;?\u00dd\u000e\u009dh\u0010\u00bdx\u00f7\r\\\u0000\u00990\u0018\u0007:\u0096\u00f29\u00e5\u00e2\u00a9=\u00f2\u00e0>\u0085wG\u00aa\u00a8\u0002\u0093\u0082\b\u00f5[\u0097>\u00c20\u00f8l\u00fb\u00a7\u008b,9\u00e8\u0013zN\u00b9\u00c6\u00ed\u00e6\u0095\u007f\u00d02\u00a7\u009d'S\u00c4;Fk_\u00b0\\Q^\u0011\u00ff\u00bdQ\u0017\u00b0\u00bf~LX\u00b2(\u008c`\u00c3\u00c6\u000b\u00b2/\u001a?\u00dd\u0088Bs\u00e5[\u00cd\u00c4\u001c\b\u00e7\u00f6\u00bb\u00cc\u00e0n\u008a\u00f7]\u00d9}Es\u00a4y\u0001\u00f3R\u00cdr7\u00b3\u00ba\u0006Z:\u00d2'\u00f9O\u00e9u\u0094<\u0013\u0012 \u00cd\u0093k\u0019\u00f7\u0019\u001a\u00fb\u00ed\u00b6@}\u00d3\u00f7\u001aK\u0004\u00d5D\u00e9\u00bfo\u00fd\u00a5<\u00e2P0l\u00f7\u00e2\u00d4\u0003W!\u0019\u0019\t\u00ae\u00c2\u00c8,\u0098\u009a\u00f0\u00ee\u0015PO\u0095\u00ceE's;\u009e\u00c7\u00db\u00fa<\u00d7%\u00c5~\u00ac;\u0097\u00ab\u00d3#2\u0091\u00c5!w\u00c2\u0014g\u00f1\u0097\u00a7\u00bd*\u00c7}i\u0014B\u0086$\u00a8\u00a0\u00d7\u0096\u0089\u00e8\u0013K\u00f1!(\u00b5\u0000nJ=\u00e5\u0095\u0006VK\u001bEC\u00ab\u00c4FD\u009f\u001b>\u0000[\u00f3]kn&\u00fa\u00b5%U`\u00fc6\u008b\u0002F{\u00bem(\u00a33B\u00fb6\u00ff\u0089A+\r\u008c#I^J\u00bdZ<\u00baV\u008d\u00cdXU\u00b0+D\u00152\u00af\u0018\u00caf\u00e7\u00e6\u00e4\u00afM\u0085k\u00d5\u00f0\u00e8\u00f0\u00a1\u00f4\u00f6\u00c5\u00e6C\u00aa\u00fa]\u00a5A\u00ce\u00c4\u0003\u00e4E\u0098\u00b2\u00ef=\u00f0\u00946\rI\u00df\u00ed\u00f1\u00bco\u00b5\u00b6\u00b3^\u001b\u0091T\u00bao\u00d0\u0083\u000f!\u00e2\u00d0i\u00e4\u00e4\u00d3t\u00d6\u0088\u0094\u0080E\u00169\u00b4X\u00eb\u00ac\u00bdIW\u000fQU\u00e3\u0000\u00d2V\u001d\u0092\u0093\u00f7\u00db\u00b5w.@\u00fb\u008e\u00a6\u008b@\u00ade\u0093\u0098\u00b8-uz\u001e\u0082F\u00af\u0093\u00d9\u00ec\u00c6\u00b9Y\u00a9~\u00d3\u008d\u008c\u0002\u0088\u00c7e\u00c6k\u00c3\u00d6Q\u00140[\u009e\u00ba2S\u009fc\u0080\u00cd\f*Sc\u00ac'\u00ea\u0002a\u008d\u00d3\u007f\u00b1\u00f5S\u0094\u0011K\u00f3Kw\u00dc\u001c\u00f2\u00cf4\u00ad\u0004\u00f5-q\u00c5H\u00cd\u00ea\u00ef\u00ebp\u00b3\"\u00e2\u001bPA\u0099\u00d7\u00c2z\u00da\u00ae\u001et\u00a8v\u00b1}\u009e&\u0096\u00ca\u008ah\u00ea\u00a5\u00d0\u0013{g>\u00b5\u0017\u008a4/\u00f8\u001b\u00de5G^A\u00e0\u0086\u00caK.\u00e8\u00abp\u00c0^\u000e\u00a19\u00dc\u00e8\u0081\u00c6\u00c9b\u00f7K\u00c9\r\u00fe\u00e7\u0016\u001e\u00f7\u0018\u00c3B\u00b4et\u00aa\u00acip\u00c5V$\u00bc6\u0006CJ\"\u0097\u008eE+a\u00a3\u001ei\u00fe\u0012\u00e9}\u0096\u00e3\u0095\u00e7\r+h\u00b0Gs\u0084\u0096\u00cb\u00c4\u0001-\u0095\u00ca\u00cd\u0097#\u00e2\u0003\u00bdy\u00aa\u0086\u00ab\u00b0\u00eb:\u00deC\u00aeBLML\u00d2\u00e18\u00f1\u000e0\u009d\u00ac:h\u0010\u00cd\u009d\u00ee$\u0082\fe\u0089\u0098\u008c\u0087\u00c2\u0091Fop\u0093\u00b0-\u00b8*\u00ceu\u0017\u0097\u0097\u00db\u00f1\u0006N\u00c1\u00b0\u00a3+\r\u00b3\u00b1&\u0097\u0010\u001d\u00f3\u00a0n\u00b7\u00f1\u00ea-M\u0018\r\u0089*Yz\u00e2kg\u00c4\u00a4\u0001=\u00e2P\u000e(3\n\u00b2\u00f2\\\u0092NA\u00ed\f\u0087\u00f2\u0093$\u00e78$e\u001b7\u00cd\u00f0\u0093\u0083j|1\u00ba!5\u00e8\u00b4\u0015Z\u00f1\u00bc\u00cb\u00c7gk \u0085\u001b\u0007p\u00a6\u00db\u00c1\u001f\u00ba\u0006\u0084\u000b6\u0013?\u00c4\b&(\u00fa\u009fE\u0093\u0003\u000f`NV\u00a7\u00bb\u00db~H\u0094\u0015\u0081\u00cc\u00c5\u009b\u00fb4\u0004\u0090\u00d5<-\u00cf.J\n\\\u00a35\n\u001f\"k\u008c~Ra\u008f0\u00f7#\u00cf\u008a\u00b7\u0018\u008d\u00e8\u00ce\u00f8\u00fe\u00b9\u00fc2Q^\u00cf-\u0091\u009ea\u0005\u00df\u00bc^\u00a2\u0085\u0084\u00a4U\u0004:\u00c7l\u0018J\u00c2\u0086>\u0090\u008f4@]\u0007\u00af\u0080z\u00bfhx?\u0014\u0003J\u00f7\u0098L\u00c6\u001c\u00ae\u00ad6,\u00b7\u0005\u00f0m\u0085bN\u00b2\u00c1\u009d\u00a4\u0080\\v\u009d\u0089\u001f\u0006\u00ccVPj\u00f6\u001a\u00f3p1>\u00e1\u00bc \u00bc\u0097d\u00fe'jY1\u0006\u00aef\u00bf\u00f5\u00de\f]\u0096\u00d4\u0084\u00ba\u00fc\u009f\u0090\u0093Yb8\u00e7\u0092\u0006\u0084;\u00e1P7\u00dc5P\u00d8\u00b6\u0004\u0001\"Te\u00ab)m\u00caR\u0088GF\u007f\u0084\u001dP\u00d0s\u000e\u00e4e\u000b\u00d7\u00e6\u00a8+\u00ac+\u001b>\u00a1\u00b8\u00d3c\u0016\u0016\u00cc\u0002n\u001f\u00e8;\u00d2\u0007U1m\u0016M\u00a8K\u00a4\u00e1\u0087\u001dY\u00b4\u00ceG\u00f8\u00ad>\u007fj\u0016\u00c6\u00f3],\u0096\u0094+\u00e3e\u00f9\u00af\u00d7&\u00cd\u00a6\u00e4\u00ec\u00dc\u0013\u00c7l\u0086()EW\u00d5}:\u00ea\u0089.O\u00f3\u0007\n\u00bc\u00da\u00c8\u0093\r5\u00e6\u00beY\u001d\u00f2\u0092\u00c3\u0002\u00ca\u00ff\u00a9\u0017\u0083R\u0095\u00bc\u00f2[\u001a\u00a3b\u00ed;\t\u00b7\u00a8\u00e1Lt\u00b6\u00a2\u0019?n\u000b\b\u00a3\u00b3g\u00ee\u00e6\u00da\u00e8=\u00d3V>T\fq\u0007\n\u00b60\u00d6\u00f2\u001f\u00c6\u00fd\u00dcL\u00ae\u009c\u00f2?10\u00b7{y\u00db\u00eb\u008b\u00fe?\"\u00f8Bgh/-4\u009cn\u008e\u0093`\u008a,{L%\u00fa\u00fb.\u0011\u001a\u00ed\u007f)\u00e9\u00c4\u00e1\u00dd\u0018\u008c\u00bf\u008a\u0019\u0006\u0085E\u00ef#\u00f7\u00a9\u008bq\u0005%\u00ff~\u0083\u00b1\u0093\u00c3e\u0092S\u00ee\u00cc}\u00c9\u00cd\u00dc\u0096\u009c\u0018\u00c9\u00e2\u00b6\u008e\u0011R,t\u00d1\u0089\u0082\u001a\u00d1\u00fe\u0017G3\u000f\u008a\u0003\u00d4\u0091\u000f\u0084Z\u00abn\u0089\u00c2R\u00a1\u00f3\u00ac\u00feG*\n\u0089\u00bf\u009d\u008a*\u009fn\u008fQ\u00aa\u00e3\u00c0s\u009aH\u000b\u00fe\n\u00f5A\u00be\u0097\u00bdd\u00c5\u00a8\u0010\u00f2\u0081\u00b4\u00ca\u008c\u009dX\u00ad\u0006C\u00e9N:I\u001fE\u000f\n\u00bf\u00e5\u008f\u00f5\u009b\u001a\u0094\u00b26\u0086\u00cf\u00c8\u00a7!\u00a3\u00b8p\u00c6\u00a9@o j\u00c4I\u00f1\u00d1\u00e2\u00d9-Z\u00f9\u00d1\u00ca\u00c1\u00ce\u00c5@\u00ad\u00a2\u00bbO\u00cd[\u009a\u00cak+\u0080Fv\u0092)*\r\t\u0095h\u0005\u00a8\u00e2\u00c0\u00d5\u008b\u00c4@\b\u00ed\u00ebb\u000e\u00ea\u0085\u00f3\u00f1o\u000b$\u00bb\u0017\u001f\u00a6=o\u0002\u0019|\u00a5\u00d9\u00a0BX\u0000\u001dI\u0001\u00f5'\u00f7P7\u001b\u00c7\u00aa:\u00c5\u00fb\u00c3\u00c6\u0089N\u0010\u0090\u00ca\u00b9\u00db\u0015o\u0093'\u00bd\u00fd%Y\u000eBz\u00f7\u00a6&\u00fb\u00f0g/V\u00f9x8\u0097\u0082\u00b7\u00d2\u00dd\u000e\u00da\u00fd\n\u00e8\u00a8-\u00c6\u0081\u009c\u0085!\u00d5\u0092\u00b8\u0080\u0005E\u00ca5\u00b0\u00fb\u001cF\u000f\u00fb7\u00e8\u0012_H\u00bbts\u00e5\u00bbc\u0015kM.h8\u0091a\u00af\u00ea\u00ae\u00d6f\u00bc\u00ba\u00d1y\u00d4\u0092\u00a3\u00b5\u009b{\u00fb>V\u00c6\u000b\u0000\u0087dBo\\\u009a\n*\u008c@\u00dfm\u00e2\u00ddf\u008d\u001fUw\u0086\"Q\u009c\u008a;ne(\u00ed\u0089\u00a8\u0094\u00f8\u00ba\u0083\u008f'\tFMGY\u00ab2\u009aw\u0092\"\u00e3\u00ff\u00b8\u0087\u009f\u00b9\u00c7\u00cbB(\u00c5>De_\n\u0003\u00a8&\u00bb\u00a0\u00b9\u00d3\u00d0j\u00e1\u0007\u00e8cA\r'\u00b5a\u00d3\u0018b;9Z\u00e6:\u00de\u0084LJ\u00dcld\u00d2\u009c\u0085\u00ec`z\u00a1^\u00ef\u00fc\u00f6\u00d0;{$\u00f9\u001e:?\u00a2j\u009c\\\u001b\u00ff\u00cfN\u00bc79\u00dc\u00d0\u00e3\u00e2=M\u00dc'\u00ed\u0095/\u00a6\u00d0n/i\u00d0t\u00d1\u00a0\b+\u0004\u00f0\u008aaHJ1U;\u00c7\n\u00a7\u00ba\u0095d\u0006K\u00f3\u00d1$)\u0015\u00c8\u00d1S\u00c9\u00e4#\u00cfD\u00f1!\u00b5\u00b9\u00d3\u009e\u00ff\u00a2\u00c9J\u0094\u0018l\u00e5N\u00c2\u0006\u000eSb#;\u00cdY\u00dai\u00f6e\u0011z\rgK\u0092j\u00a3\u00fe?h#/\u00b4\u00f4p\u00b1\u00d0\u00ee\u00c6\u00d23\u00c6=+\u0087\u00896i\u0093\u0085`\u00a29\u00b1:.\u0010\u00f8\u00fd\u00a5\u0085\u00d1\u000fu\"w\u00ab\u00d3N\u0098.\u00a7k\u0000\u00b8\u0083{=Cq+\u00f6:q\u0084\u0097eK\u008d\u00a7X\u0003q\u00ff\u00b5\u008e\u00a1L\u0086kL\u00c1\t\"\u00c3\u00af\u00e0\u0000\u00e4\u00b7#]\u00c9k\u00a9Q\u00f1\u00df{}\u00dd\u0007\u0013\u009b\u0082\u00f6w\u00dd'\u00c4\u0014\u00bf\u00ec\u008f\u0002#\u00c8\u00cc\u00d8\u00aa\u0087\u0098\u0002\u00c4\u00bc\u00b7\u0096BaK\u0098\u0000\u00e2k\u00b4I#\u0090\t\u0098x\u0094`C\u00dd\u00ba|7\u00db\u00f7\u0006G\u00ba\u00e3\u00eb\u0002\u0012Y\u00df+2/\u001d\u00dc\u00c0g^\u00e24|~G\u009d%\u00c3\u00cdd\u0088\u001a&\"\u00ef\u0086\u00cd".getBytes("ISO_8859_1");
        Object[] objectArray = "O\u00a8*\u00d7)\u00be)\u00e5".getBytes("ISO_8859_1");
        int n = 0;
        int n2 = byArray.length;
        do {
            byArray[n++] = (byte)(switch (byArray[n] & 0xFF) {
                case 0 -> 1945425282;
                case 1 -> -1543209587;
                case 2 -> -1949105223;
                case 3 -> 427205839;
                case 4 -> 1741465637;
                case 5 -> -1515760378;
                case 6 -> 271720044;
                case 7 -> -1177765942;
                case 8 -> 568407020;
                case 9 -> 1090659410;
                case 10 -> 504397149;
                case 11 -> -1165562512;
                case 12 -> -1901341582;
                case 13 -> -1048469992;
                case 14 -> 1778764303;
                case 15 -> -1453405787;
                case 16 -> -1377537978;
                case 17 -> 429870443;
                case 18 -> -1974221151;
                case 19 -> -1279785514;
                case 20 -> 2122251790;
                case 21 -> -1637334157;
                case 22 -> -1896165590;
                case 23 -> -1959451083;
                case 24 -> 1303945744;
                case 25 -> -640211748;
                case 26 -> -1365995151;
                case 27 -> -526266015;
                case 28 -> -512052180;
                case 29 -> 399648347;
                case 30 -> -1665401824;
                case 31 -> 1267178072;
                case 32 -> -908305420;
                case 33 -> 1704121069;
                case 34 -> -172642874;
                case 35 -> 953757743;
                case 36 -> -2030987045;
                case 37 -> 289841442;
                case 38 -> 477912289;
                case 39 -> 560671719;
                case 40 -> -1717504033;
                case 41 -> -585841712;
                case 42 -> -1735848755;
                case 43 -> 1085335710;
                case 44 -> -433638583;
                case 45 -> 782675933;
                case 46 -> 401016073;
                case 47 -> 1890002425;
                case 48 -> -2021490131;
                case 49 -> -2146026095;
                case 50 -> -1533027848;
                case 51 -> -935502817;
                case 52 -> -1166711692;
                case 53 -> 1107128986;
                case 54 -> -896796924;
                case 55 -> 1764360200;
                case 56 -> 1735074315;
                case 57 -> -1785641473;
                case 58 -> -1873241686;
                case 59 -> 1344609713;
                case 60 -> -91860097;
                case 61 -> -1166935393;
                case 62 -> 2086405045;
                case 63 -> 1783107889;
                case 64 -> 985930875;
                case 65 -> -2089755967;
                case 66 -> -539139308;
                case 67 -> 319307618;
                case 68 -> 581238285;
                case 69 -> 2033478534;
                case 70 -> 1376111706;
                case 71 -> 187567693;
                case 72 -> -126459025;
                case 73 -> -1365150320;
                case 74 -> 1661214721;
                case 75 -> 25724910;
                case 76 -> 140922042;
                case 77 -> 1921017206;
                case 78 -> -398076960;
                case 79 -> -1389273076;
                case 80 -> 289192232;
                case 81 -> -1858345482;
                case 82 -> -532486503;
                case 83 -> -163815233;
                case 84 -> 875347668;
                case 85 -> 1779352708;
                case 86 -> 1601933421;
                case 87 -> -1477950113;
                case 88 -> -1293328493;
                case 89 -> -1312525890;
                case 90 -> -1792387557;
                case 91 -> 102150050;
                case 92 -> 189308492;
                case 93 -> -342838588;
                case 94 -> 353739385;
                case 95 -> 1915994541;
                case 96 -> -1082042985;
                case 97 -> -877111938;
                case 98 -> -786951037;
                case 99 -> 420308128;
                case 100 -> -340341238;
                case 101 -> 1494090592;
                case 102 -> -1465447114;
                case 103 -> -1499110092;
                case 104 -> 1733241981;
                case 105 -> -2031910923;
                case 106 -> 320031352;
                case 107 -> -435623599;
                case 108 -> -1195369188;
                case 109 -> -1975459417;
                case 110 -> 314015717;
                case 111 -> 1693113480;
                case 112 -> 1464820793;
                case 113 -> -1875333565;
                case 114 -> -2147139524;
                case 115 -> 73817650;
                case 116 -> 1039872675;
                case 117 -> 21549416;
                case 118 -> -2086619151;
                case 119 -> 1562989564;
                case 120 -> 2006475148;
                case 121 -> -1004152906;
                case 122 -> 985659975;
                case 123 -> 76980019;
                case 124 -> 1014170858;
                case 125 -> 709818909;
                case 126 -> 2030758030;
                case 127 -> -982342009;
                case 128 -> 1201661668;
                case 129 -> 1604244853;
                case 130 -> 595915594;
                case 131 -> 1755587282;
                case 132 -> -336338477;
                case 133 -> 1962264897;
                case 134 -> -119915401;
                case 135 -> -1799460948;
                case 136 -> 8399595;
                case 137 -> -631736281;
                case 138 -> -922886478;
                case 139 -> -458645156;
                case 140 -> 952174232;
                case 141 -> 1471012229;
                case 142 -> 681532554;
                case 143 -> -1575964967;
                case 144 -> -945916642;
                case 145 -> 569235280;
                case 146 -> -522618048;
                case 147 -> -2038196995;
                case 148 -> 204786659;
                case 149 -> 1984578852;
                case 150 -> -1998778549;
                case 151 -> -1313292908;
                case 152 -> 1716867858;
                case 153 -> 1793718231;
                case 154 -> 1920891694;
                case 155 -> 1128692151;
                case 156 -> 2098026810;
                case 157 -> 913183514;
                case 158 -> -206247732;
                case 159 -> 231829397;
                case 160 -> 763646803;
                case 161 -> -1309687291;
                case 162 -> -91850646;
                case 163 -> -263981958;
                case 164 -> -630721706;
                case 165 -> 95237222;
                case 166 -> 516750869;
                case 167 -> 40731220;
                case 168 -> -433628331;
                case 169 -> 1417301507;
                case 170 -> 838005860;
                case 171 -> -592922886;
                case 172 -> 581750222;
                case 173 -> 1987748174;
                case 174 -> -931087144;
                case 175 -> 2031722312;
                case 176 -> -229146146;
                case 177 -> -571510616;
                case 178 -> -800165508;
                case 179 -> 402470647;
                case 180 -> -1645381751;
                case 181 -> 574480880;
                case 182 -> -391201239;
                case 183 -> -90289925;
                case 184 -> 207062014;
                case 185 -> 1123986115;
                case 186 -> -1809082961;
                case 187 -> -250396689;
                case 188 -> 24630657;
                case 189 -> -265694490;
                case 190 -> 901101631;
                case 191 -> -1859420160;
                case 192 -> 1670235430;
                case 193 -> 1250318464;
                case 194 -> 431251143;
                case 195 -> 1613384128;
                case 196 -> -1197496789;
                case 197 -> -105984536;
                case 198 -> 242383803;
                case 199 -> 1616401509;
                case 200 -> 831381437;
                case 201 -> -797359931;
                case 202 -> -1959040991;
                case 203 -> -564878846;
                case 204 -> -1392468887;
                case 205 -> -962458218;
                case 206 -> 1649474203;
                case 207 -> 1268788644;
                case 208 -> 1133756996;
                case 209 -> -461479998;
                case 210 -> 67190771;
                case 211 -> -1553503019;
                case 212 -> 784009494;
                case 213 -> 0x4747737;
                case 214 -> -2134741913;
                case 215 -> -1354240402;
                case 216 -> 1595041085;
                case 217 -> -2092623450;
                case 218 -> -1851800482;
                case 219 -> 1660904904;
                case 220 -> 1802310588;
                case 221 -> 756195741;
                case 222 -> -777358408;
                case 223 -> 47509015;
                case 224 -> -633862594;
                case 225 -> -825776439;
                case 226 -> 483239257;
                case 227 -> 1751416857;
                case 228 -> 954891746;
                case 229 -> -884460847;
                case 230 -> 1486184035;
                case 231 -> 931115738;
                case 232 -> 998898844;
                case 233 -> 922084267;
                case 234 -> 644602643;
                case 235 -> 1616270395;
                case 236 -> -688586549;
                case 237 -> 734041483;
                case 238 -> -1932954960;
                case 239 -> -934508558;
                case 240 -> 905582482;
                case 241 -> -108896989;
                case 242 -> 839861939;
                case 243 -> 923488785;
                case 244 -> -1317586896;
                case 245 -> 1392439365;
                case 246 -> -2138748872;
                case 247 -> -1129062577;
                case 248 -> -518549586;
                case 249 -> -1127497073;
                case 250 -> -344437580;
                case 251 -> 804050007;
                case 252 -> 453251591;
                case 253 -> 31947753;
                case 254 -> -1979893694;
                case 255 -> 1376028329;
                default -> -1623357635;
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
            objectArray = new Object[128];
            n2 = n;
            n = 0;
            do {
                n3 = byArray[n++] & 0xFF | (byArray[n++] & 0xFF) << 8;
                byte[] byArray2 = new byte[n3];
                System.arraycopy(byArray, n, byArray2, 0, n3);
                objectArray[n5++] = (byte)new String(byArray2, "UTF-8").intern();
            } while ((n += n3) != n2);
            Object[] objectArray2 = new Object[]{objectArray[93], objectArray[39], objectArray[60], objectArray[82], objectArray[13], objectArray[5], objectArray[31], objectArray[45], objectArray[113], objectArray[76], objectArray[87], objectArray[29], objectArray[15], objectArray[4], objectArray[33], objectArray[101], objectArray[91], objectArray[126], objectArray[38], objectArray[100], objectArray[26], objectArray[127], objectArray[61], objectArray[121], objectArray[51], objectArray[98], objectArray[48], objectArray[3], objectArray[115], objectArray[105], objectArray[108], objectArray[122], objectArray[67], objectArray[43], objectArray[124], objectArray[75], objectArray[54], objectArray[18], objectArray[7], objectArray[123], objectArray[72], objectArray[66], objectArray[40], objectArray[118], objectArray[104], objectArray[125], objectArray[69], objectArray[8], objectArray[6], objectArray[107], objectArray[16], objectArray[62], objectArray[68], objectArray[2], objectArray[81], objectArray[37], objectArray[11], objectArray[64], objectArray[96], objectArray[25], objectArray[23], objectArray[80], objectArray[94], objectArray[89], objectArray[99], objectArray[97], objectArray[22], objectArray[85], objectArray[83], objectArray[79], objectArray[78], objectArray[74], objectArray[119], objectArray[36], objectArray[63], objectArray[102], objectArray[52], objectArray[30], objectArray[92], objectArray[9], objectArray[86], objectArray[0], objectArray[111], objectArray[84], objectArray[116], objectArray[90], objectArray[73], objectArray[14], objectArray[17], objectArray[47], objectArray[41], objectArray[53], objectArray[117], objectArray[19], objectArray[110], objectArray[10], objectArray[70], objectArray[49], objectArray[20], objectArray[28], objectArray[65], objectArray[58], objectArray[34], objectArray[106], objectArray[50], objectArray[46], objectArray[114], objectArray[112], objectArray[71], objectArray[42], objectArray[21], objectArray[27], objectArray[24], objectArray[103], objectArray[1], objectArray[120], objectArray[56], objectArray[59], objectArray[35], objectArray[88], objectArray[77], objectArray[44], objectArray[57], objectArray[32], objectArray[109], objectArray[95], objectArray[12], objectArray[55]};
            Object[] objectArray3 = new Object[]{objectArray[111], objectArray[6], objectArray[38], objectArray[33], objectArray[24], objectArray[63], objectArray[70], objectArray[14], objectArray[30], objectArray[74], objectArray[108], objectArray[76], objectArray[28], objectArray[9], objectArray[84], objectArray[93], objectArray[4], objectArray[91], objectArray[101], objectArray[8], objectArray[20], objectArray[73], objectArray[123], objectArray[88], objectArray[21], objectArray[125], objectArray[5], objectArray[82], objectArray[100], objectArray[25], objectArray[105], objectArray[106], objectArray[75], objectArray[11], objectArray[117], objectArray[47], objectArray[72], objectArray[67], objectArray[26], objectArray[54], objectArray[104], objectArray[39], objectArray[64], objectArray[41], objectArray[62], objectArray[22], objectArray[83], objectArray[65], objectArray[109], objectArray[60], objectArray[98], objectArray[95], objectArray[34], objectArray[90], objectArray[113], objectArray[81], objectArray[58], objectArray[121], objectArray[53], objectArray[92], objectArray[36], objectArray[27], objectArray[29], objectArray[124], objectArray[45], objectArray[57], objectArray[68], objectArray[122], objectArray[119], objectArray[80], objectArray[78], objectArray[32], objectArray[99], objectArray[15], objectArray[59], objectArray[116], objectArray[56], objectArray[49], objectArray[7], objectArray[87], objectArray[61], objectArray[37], objectArray[114], objectArray[31], objectArray[43], objectArray[107], objectArray[19], objectArray[0], objectArray[50], objectArray[40], objectArray[16], objectArray[115], objectArray[18], objectArray[86], objectArray[85], objectArray[23], objectArray[55], objectArray[112], objectArray[44], objectArray[77], objectArray[94], objectArray[102], objectArray[118], objectArray[97], objectArray[127], objectArray[3], objectArray[52], objectArray[103], objectArray[66], objectArray[96], objectArray[69], objectArray[51], objectArray[79], objectArray[71], objectArray[46], objectArray[89], objectArray[1], objectArray[10], objectArray[126], objectArray[2], objectArray[48], objectArray[42], objectArray[120], objectArray[17], objectArray[13], objectArray[12], objectArray[35], objectArray[110]};
            Object[] objectArray4 = new Object[]{objectArray[114], objectArray[71], objectArray[8], objectArray[123], objectArray[60], objectArray[106], objectArray[57], objectArray[81], objectArray[2], objectArray[73], objectArray[4], objectArray[0], objectArray[65], objectArray[27], objectArray[118], objectArray[17], objectArray[78], objectArray[41], objectArray[47], objectArray[9], objectArray[88], objectArray[109], objectArray[90], objectArray[116], objectArray[107], objectArray[12], objectArray[94], objectArray[42], objectArray[18], objectArray[32], objectArray[62], objectArray[87], objectArray[100], objectArray[51], objectArray[121], objectArray[56], objectArray[19], objectArray[80], objectArray[45], objectArray[68], objectArray[120], objectArray[1], objectArray[54], objectArray[127], objectArray[91], objectArray[16], objectArray[14], objectArray[43], objectArray[105], objectArray[93], objectArray[21], objectArray[34], objectArray[28], objectArray[72], objectArray[70], objectArray[5], objectArray[44], objectArray[108], objectArray[20], objectArray[55], objectArray[64], objectArray[11], objectArray[35], objectArray[97], objectArray[31], objectArray[61], objectArray[92], objectArray[89], objectArray[7], objectArray[102], objectArray[50], objectArray[13], objectArray[48], objectArray[30], objectArray[66], objectArray[79], objectArray[58], objectArray[95], objectArray[110], objectArray[59], objectArray[124], objectArray[22], objectArray[77], objectArray[29], objectArray[67], objectArray[63], objectArray[113], objectArray[33], objectArray[24], objectArray[75], objectArray[119], objectArray[6], objectArray[96], objectArray[49], objectArray[76], objectArray[53], objectArray[104], objectArray[39], objectArray[15], objectArray[40], objectArray[101], objectArray[85], objectArray[52], objectArray[86], objectArray[112], objectArray[82], objectArray[122], objectArray[115], objectArray[10], objectArray[25], objectArray[103], objectArray[69], objectArray[98], objectArray[83], objectArray[26], objectArray[126], objectArray[117], objectArray[99], objectArray[84], objectArray[111], objectArray[23], objectArray[37], objectArray[125], objectArray[74], objectArray[38], objectArray[36], objectArray[3], objectArray[46]};
            Object[] objectArray5 = new Object[]{objectArray[61], objectArray[3], objectArray[24], objectArray[1], objectArray[40], objectArray[12], objectArray[38], objectArray[96], objectArray[104], objectArray[73], objectArray[37], objectArray[42], objectArray[100], objectArray[45], objectArray[7], objectArray[115], objectArray[98], objectArray[74], objectArray[80], objectArray[32], objectArray[6], objectArray[54], objectArray[9], objectArray[90], objectArray[5], objectArray[8], objectArray[16], objectArray[113], objectArray[86], objectArray[111], objectArray[67], objectArray[110], objectArray[95], objectArray[13], objectArray[49], objectArray[71], objectArray[81], objectArray[20], objectArray[102], objectArray[116], objectArray[59], objectArray[47], objectArray[91], objectArray[75], objectArray[48], objectArray[21], objectArray[17], objectArray[84], objectArray[78], objectArray[34], objectArray[14], objectArray[51], objectArray[119], objectArray[107], objectArray[41], objectArray[27], objectArray[44], objectArray[36], objectArray[56], objectArray[11], objectArray[122], objectArray[57], objectArray[33], objectArray[50], objectArray[35], objectArray[123], objectArray[26], objectArray[76], objectArray[68], objectArray[97], objectArray[23], objectArray[25], objectArray[64], objectArray[83], objectArray[0], objectArray[92], objectArray[77], objectArray[55], objectArray[60], objectArray[53], objectArray[28], objectArray[29], objectArray[72], objectArray[22], objectArray[66], objectArray[19], objectArray[118], objectArray[94], objectArray[120], objectArray[79], objectArray[105], objectArray[126], objectArray[18], objectArray[69], objectArray[108], objectArray[114], objectArray[124], objectArray[52], objectArray[39], objectArray[101], objectArray[85], objectArray[10], objectArray[43], objectArray[46], objectArray[103], objectArray[106], objectArray[112], objectArray[88], objectArray[125], objectArray[30], objectArray[2], objectArray[109], objectArray[99], objectArray[93], objectArray[65], objectArray[15], objectArray[4], objectArray[62], objectArray[89], objectArray[31], objectArray[121], objectArray[58], objectArray[87], objectArray[70], objectArray[82], objectArray[127], objectArray[63], objectArray[117]};
            Object[] objectArray6 = new Object[]{objectArray[116], objectArray[35], objectArray[127], objectArray[33], objectArray[51], objectArray[1], objectArray[50], objectArray[11], objectArray[65], objectArray[52], objectArray[118], objectArray[10], objectArray[5], objectArray[97], objectArray[72], objectArray[96], objectArray[109], objectArray[100], objectArray[117], objectArray[113], objectArray[49], objectArray[41], objectArray[15], objectArray[107], objectArray[25], objectArray[6], objectArray[102], objectArray[68], objectArray[110], objectArray[18], objectArray[121], objectArray[38], objectArray[27], objectArray[94], objectArray[61], objectArray[106], objectArray[43], objectArray[75], objectArray[59], objectArray[120], objectArray[95], objectArray[7], objectArray[31], objectArray[73], objectArray[30], objectArray[21], objectArray[28], objectArray[112], objectArray[74], objectArray[22], objectArray[57], objectArray[0], objectArray[124], objectArray[55], objectArray[99], objectArray[82], objectArray[105], objectArray[126], objectArray[36], objectArray[85], objectArray[37], objectArray[39], objectArray[76], objectArray[45], objectArray[125], objectArray[111], objectArray[12], objectArray[108], objectArray[42], objectArray[92], objectArray[46], objectArray[14], objectArray[104], objectArray[3], objectArray[79], objectArray[119], objectArray[103], objectArray[64], objectArray[34], objectArray[40], objectArray[26], objectArray[20], objectArray[2], objectArray[81], objectArray[78], objectArray[86], objectArray[16], objectArray[90], objectArray[70], objectArray[56], objectArray[114], objectArray[87], objectArray[62], objectArray[93], objectArray[63], objectArray[54], objectArray[71], objectArray[44], objectArray[122], objectArray[47], objectArray[80], objectArray[88], objectArray[91], objectArray[13], objectArray[58], objectArray[67], objectArray[84], objectArray[53], objectArray[29], objectArray[23], objectArray[83], objectArray[24], objectArray[48], objectArray[8], objectArray[9], objectArray[60], objectArray[89], objectArray[77], objectArray[98], objectArray[19], objectArray[66], objectArray[69], objectArray[123], objectArray[115], objectArray[17], objectArray[4], objectArray[32], objectArray[101]};
            Object[] objectArray7 = new Object[]{objectArray[10], objectArray[115], objectArray[102], objectArray[119], objectArray[90], objectArray[29], objectArray[63], objectArray[27], objectArray[19], objectArray[25], objectArray[5], objectArray[12], objectArray[82], objectArray[110], objectArray[57], objectArray[72], objectArray[51], objectArray[107], objectArray[126], objectArray[55], objectArray[20], objectArray[50], objectArray[106], objectArray[120], objectArray[73], objectArray[105], objectArray[61], objectArray[100], objectArray[36], objectArray[75], objectArray[35], objectArray[56], objectArray[87], objectArray[113], objectArray[47], objectArray[7], objectArray[26], objectArray[68], objectArray[54], objectArray[49], objectArray[108], objectArray[70], objectArray[24], objectArray[116], objectArray[46], objectArray[2], objectArray[59], objectArray[101], objectArray[104], objectArray[21], objectArray[22], objectArray[42], objectArray[38], objectArray[103], objectArray[8], objectArray[14], objectArray[37], objectArray[30], objectArray[98], objectArray[16], objectArray[1], objectArray[112], objectArray[69], objectArray[9], objectArray[92], objectArray[118], objectArray[77], objectArray[58], objectArray[44], objectArray[53], objectArray[114], objectArray[94], objectArray[32], objectArray[17], objectArray[28], objectArray[23], objectArray[99], objectArray[31], objectArray[74], objectArray[88], objectArray[83], objectArray[18], objectArray[34], objectArray[71], objectArray[43], objectArray[62], objectArray[124], objectArray[64], objectArray[111], objectArray[85], objectArray[80], objectArray[45], objectArray[93], objectArray[3], objectArray[122], objectArray[52], objectArray[60], objectArray[84], objectArray[13], objectArray[127], objectArray[6], objectArray[86], objectArray[66], objectArray[117], objectArray[41], objectArray[97], objectArray[81], objectArray[48], objectArray[91], objectArray[78], objectArray[89], objectArray[123], objectArray[67], objectArray[11], objectArray[0], objectArray[96], objectArray[121], objectArray[65], objectArray[40], objectArray[79], objectArray[33], objectArray[39], objectArray[95], objectArray[15], objectArray[4], objectArray[76], objectArray[109], objectArray[125]};
            Object[] objectArray8 = new Object[]{objectArray[126], objectArray[23], objectArray[37], objectArray[67], objectArray[96], objectArray[6], objectArray[51], objectArray[103], objectArray[32], objectArray[105], objectArray[63], objectArray[73], objectArray[34], objectArray[98], objectArray[100], objectArray[113], objectArray[74], objectArray[13], objectArray[10], objectArray[8], objectArray[77], objectArray[72], objectArray[56], objectArray[3], objectArray[83], objectArray[112], objectArray[81], objectArray[115], objectArray[94], objectArray[40], objectArray[33], objectArray[25], objectArray[53], objectArray[122], objectArray[91], objectArray[61], objectArray[7], objectArray[16], objectArray[84], objectArray[76], objectArray[121], objectArray[125], objectArray[54], objectArray[116], objectArray[19], objectArray[106], objectArray[60], objectArray[24], objectArray[90], objectArray[28], objectArray[27], objectArray[46], objectArray[0], objectArray[120], objectArray[127], objectArray[4], objectArray[102], objectArray[38], objectArray[93], objectArray[85], objectArray[70], objectArray[111], objectArray[88], objectArray[109], objectArray[117], objectArray[14], objectArray[79], objectArray[30], objectArray[95], objectArray[87], objectArray[82], objectArray[48], objectArray[114], objectArray[118], objectArray[110], objectArray[57], objectArray[108], objectArray[20], objectArray[21], objectArray[42], objectArray[97], objectArray[2], objectArray[119], objectArray[15], objectArray[43], objectArray[52], objectArray[5], objectArray[17], objectArray[29], objectArray[86], objectArray[1], objectArray[68], objectArray[36], objectArray[64], objectArray[65], objectArray[9], objectArray[58], objectArray[101], objectArray[45], objectArray[104], objectArray[50], objectArray[59], objectArray[66], objectArray[12], objectArray[41], objectArray[107], objectArray[92], objectArray[44], objectArray[31], objectArray[78], objectArray[124], objectArray[89], objectArray[47], objectArray[55], objectArray[39], objectArray[18], objectArray[69], objectArray[75], objectArray[123], objectArray[22], objectArray[71], objectArray[99], objectArray[49], objectArray[35], objectArray[62], objectArray[11], objectArray[80], objectArray[26]};
            Object[] objectArray9 = new Object[]{objectArray[6], objectArray[90], objectArray[51], objectArray[45], objectArray[30], objectArray[8], objectArray[46], objectArray[95], objectArray[98], objectArray[107], objectArray[49], objectArray[9], objectArray[112], objectArray[70], objectArray[7], objectArray[27], objectArray[37], objectArray[43], objectArray[19], objectArray[81], objectArray[21], objectArray[22], objectArray[59], objectArray[71], objectArray[110], objectArray[4], objectArray[68], objectArray[18], objectArray[17], objectArray[23], objectArray[104], objectArray[36], objectArray[63], objectArray[14], objectArray[125], objectArray[77], objectArray[56], objectArray[99], objectArray[72], objectArray[15], objectArray[1], objectArray[5], objectArray[57], objectArray[126], objectArray[20], objectArray[102], objectArray[60], objectArray[78], objectArray[119], objectArray[115], objectArray[69], objectArray[73], objectArray[65], objectArray[39], objectArray[53], objectArray[83], objectArray[84], objectArray[47], objectArray[85], objectArray[127], objectArray[52], objectArray[86], objectArray[34], objectArray[114], objectArray[50], objectArray[96], objectArray[29], objectArray[82], objectArray[28], objectArray[122], objectArray[89], objectArray[24], objectArray[87], objectArray[58], objectArray[124], objectArray[103], objectArray[123], objectArray[116], objectArray[25], objectArray[12], objectArray[38], objectArray[80], objectArray[120], objectArray[93], objectArray[61], objectArray[101], objectArray[48], objectArray[11], objectArray[55], objectArray[74], objectArray[111], objectArray[40], objectArray[106], objectArray[16], objectArray[75], objectArray[26], objectArray[64], objectArray[100], objectArray[66], objectArray[33], objectArray[117], objectArray[13], objectArray[32], objectArray[76], objectArray[41], objectArray[108], objectArray[0], objectArray[44], objectArray[42], objectArray[118], objectArray[113], objectArray[97], objectArray[92], objectArray[121], objectArray[62], objectArray[109], objectArray[35], objectArray[54], objectArray[91], objectArray[94], objectArray[79], objectArray[31], objectArray[2], objectArray[10], objectArray[3], objectArray[67], objectArray[105], objectArray[88]};
            cz = objectArray2;
            da = objectArray3;
            db = objectArray4;
            cy = objectArray5;
            df = objectArray6;
            dc = objectArray7;
            dd = objectArray8;
            de = objectArray9;
        }
        a = MCVersion.v1_21;
    }

    private static Object eb(char c) {
        return ((Object[])cy)[c];
    }

    private void safeExitAfterCollectFailure() {
        this.cp(this.ae.d);
        this.z.clear();
        this.aa = 0;
        this.aq = 0;
        this.ar = this.ae.b;
        this.ay = false;
        this.ba = false;
        this.cw();
        this.d();
        this.x = State.COLLECTING;
        this.y = CollectStep.EXIT_P1;
        this.ag = 0;
        this.l();
    }

    private static final class State
    extends Enum<State> {
        public static final /* enum */ State IDLE;
        public static final /* enum */ State SEARCHING;
        public static final /* enum */ State RISING;
        public static final /* enum */ State FLYING;
        public static final /* enum */ State LANDING;
        public static final /* enum */ State COLLECTING;
        public static final /* enum */ State DONE;
        private static final /* synthetic */ State[] $VALUES;
        static Object b;
        static Object c;
        static Object d;
        static Object a;
        static Object e;
        static Object f;
        static Object g;

        public static State[] values() {
            return (State[])$VALUES.clone();
        }

        public static State valueOf(String name) {
            return Enum.valueOf(State.class, name);
        }

        private static /* synthetic */ State[] f() {
            return new State[]{IDLE, SEARCHING, RISING, FLYING, LANDING, COLLECTING, DONE};
        }

        static {
            byte[] byArray = "\u0000+\u00c0\u00c7o4\u00cea\u00b1\u00df\u00f2\u00ae\u00e4\u00dd\u0018o\u0001Bx.\u00f9\u00e0ZO\u00c9\u00d7q\u00a0\u000f\u000em\u0098\u00b6\u00bd\u00d7rG\u00be{\u001c\u00ba\u00c9\u00cc\u0085\u0095c[\u00cd$\b\u00fc\u00a6\u007f\u001f\u00a80\u001a;\u00fc,2\u009fh\u00e0\u00f5\u0092\u00c3^_\u00a3\u00ac:\u00ccD\u0097\u001c\u00e0\u000e\u008b\u00a6\u009bG\u009aH\u007f\u009d\u009e\u001b+\u00caa\u0015\u0080\u00c6\u0092\u00a5".getBytes("ISO_8859_1");
            Object[] objectArray = "\u008df\u0001\u0094`/\u00fa.".getBytes("ISO_8859_1");
            int n = 0;
            int n2 = byArray.length;
            do {
                byArray[n++] = (byte)(switch (byArray[n] & 0xFF) {
                    case 0 -> -1438617014;
                    case 1 -> 474825574;
                    case 2 -> 800417991;
                    case 3 -> 1996798466;
                    case 4 -> 1780351293;
                    case 5 -> 827567989;
                    case 6 -> -720733056;
                    case 7 -> 938961529;
                    case 8 -> 741580756;
                    case 9 -> 1045242937;
                    case 10 -> 774255419;
                    case 11 -> -1827806143;
                    case 12 -> -509105728;
                    case 13 -> -2029249038;
                    case 14 -> 1335431060;
                    case 15 -> -1028112666;
                    case 16 -> 75623085;
                    case 17 -> -157475158;
                    case 18 -> -435762781;
                    case 19 -> 1394436260;
                    case 20 -> 1877504457;
                    case 21 -> 1739107044;
                    case 22 -> 1157757054;
                    case 23 -> -1791044938;
                    case 24 -> 103823219;
                    case 25 -> 2119271044;
                    case 26 -> 2144717821;
                    case 27 -> 289796666;
                    case 28 -> -829933994;
                    case 29 -> 75175589;
                    case 30 -> 1897867798;
                    case 31 -> 2130543971;
                    case 32 -> -1219765594;
                    case 33 -> -1144185400;
                    case 34 -> 744925408;
                    case 35 -> -450635691;
                    case 36 -> -210508978;
                    case 37 -> -796472295;
                    case 38 -> 402729470;
                    case 39 -> -1050512495;
                    case 40 -> -1217711819;
                    case 41 -> 109388771;
                    case 42 -> 1704273291;
                    case 43 -> 109769047;
                    case 44 -> 1308559876;
                    case 45 -> -1274726710;
                    case 46 -> -1728127625;
                    case 47 -> -864031472;
                    case 48 -> 1601751599;
                    case 49 -> 216299444;
                    case 50 -> -1741816059;
                    case 51 -> 1747727478;
                    case 52 -> 1030298157;
                    case 53 -> -491886701;
                    case 54 -> 1866168912;
                    case 55 -> 1767490368;
                    case 56 -> -477422600;
                    case 57 -> 585641774;
                    case 58 -> -1566665950;
                    case 59 -> -2091046093;
                    case 60 -> -1817698815;
                    case 61 -> 721423039;
                    case 62 -> -229347151;
                    case 63 -> 1939956841;
                    case 64 -> -708128519;
                    case 65 -> -1185973773;
                    case 66 -> -1271029711;
                    case 67 -> -1989461778;
                    case 68 -> -1315239099;
                    case 69 -> 1643950847;
                    case 70 -> 237597500;
                    case 71 -> -202718887;
                    case 72 -> 128555965;
                    case 73 -> 511231990;
                    case 74 -> 20909106;
                    case 75 -> -1843092398;
                    case 76 -> -1945786630;
                    case 77 -> -1004705319;
                    case 78 -> 1425051369;
                    case 79 -> -1029436672;
                    case 80 -> 1827382170;
                    case 81 -> -213496094;
                    case 82 -> 1873070115;
                    case 83 -> -360610687;
                    case 84 -> -1292374322;
                    case 85 -> -1049650521;
                    case 86 -> 1124616170;
                    case 87 -> -614842298;
                    case 88 -> -767198821;
                    case 89 -> -274475681;
                    case 90 -> -641813148;
                    case 91 -> 1503029843;
                    case 92 -> 1199776076;
                    case 93 -> -1340520336;
                    case 94 -> 1211750125;
                    case 95 -> 789872863;
                    case 96 -> -275733150;
                    case 97 -> -1417161759;
                    case 98 -> -1022645821;
                    case 99 -> 221964803;
                    case 100 -> -1512158065;
                    case 101 -> 1304269266;
                    case 102 -> 777873310;
                    case 103 -> 332414395;
                    case 104 -> -1680296113;
                    case 105 -> 579460566;
                    case 106 -> 1686991633;
                    case 107 -> -485627528;
                    case 108 -> 1817995460;
                    case 109 -> -847541516;
                    case 110 -> -1047368017;
                    case 111 -> 1718104619;
                    case 112 -> -1346176792;
                    case 113 -> -1855428758;
                    case 114 -> -975045030;
                    case 115 -> -306069134;
                    case 116 -> 1909854379;
                    case 117 -> 1837195160;
                    case 118 -> 847121931;
                    case 119 -> 326118511;
                    case 120 -> 1897044915;
                    case 121 -> 504876473;
                    case 122 -> 817068824;
                    case 123 -> 1775908290;
                    case 124 -> 812170889;
                    case 125 -> 879611689;
                    case 126 -> -2025747307;
                    case 127 -> 47164606;
                    case 128 -> 944475190;
                    case 129 -> 1949612139;
                    case 130 -> -1403937528;
                    case 131 -> -800705843;
                    case 132 -> 598579486;
                    case 133 -> -2080772333;
                    case 134 -> -1810180681;
                    case 135 -> 1361397941;
                    case 136 -> 1605747671;
                    case 137 -> 552847966;
                    case 138 -> 1468392813;
                    case 139 -> 1484742933;
                    case 140 -> -1681269007;
                    case 141 -> -1549450261;
                    case 142 -> 1625362309;
                    case 143 -> 1497164978;
                    case 144 -> 1900228628;
                    case 145 -> 48798173;
                    case 146 -> 1727332396;
                    case 147 -> 119114374;
                    case 148 -> -1862613009;
                    case 149 -> 1130243020;
                    case 150 -> -1798356929;
                    case 151 -> 1327686106;
                    case 152 -> -149278368;
                    case 153 -> -1824652452;
                    case 154 -> 1184839062;
                    case 155 -> 1491847039;
                    case 156 -> 360649456;
                    case 157 -> 996176514;
                    case 158 -> 2119107878;
                    case 159 -> 362654751;
                    case 160 -> 1220976497;
                    case 161 -> 658099019;
                    case 162 -> -581837540;
                    case 163 -> -1237481465;
                    case 164 -> 503320030;
                    case 165 -> 2076484370;
                    case 166 -> -1867165204;
                    case 167 -> -2045201655;
                    case 168 -> 760438807;
                    case 169 -> -1977253016;
                    case 170 -> 958133151;
                    case 171 -> 480338423;
                    case 172 -> 2061253152;
                    case 173 -> 863572622;
                    case 174 -> -1104984710;
                    case 175 -> -1706444534;
                    case 176 -> 818844954;
                    case 177 -> 2029441525;
                    case 178 -> -65556505;
                    case 179 -> -647515998;
                    case 180 -> 116752285;
                    case 181 -> -1281381822;
                    case 182 -> -402844276;
                    case 183 -> -971297631;
                    case 184 -> 435834672;
                    case 185 -> -1705969366;
                    case 186 -> -1189399161;
                    case 187 -> -1043132345;
                    case 188 -> 1122296613;
                    case 189 -> 2039077371;
                    case 190 -> -1129777112;
                    case 191 -> 1470446504;
                    case 192 -> 53205517;
                    case 193 -> -2034646852;
                    case 194 -> 270683345;
                    case 195 -> 293116261;
                    case 196 -> -843717425;
                    case 197 -> 382523677;
                    case 198 -> -1115147208;
                    case 199 -> -499137400;
                    case 200 -> 932942910;
                    case 201 -> 1444647818;
                    case 202 -> -1031589183;
                    case 203 -> -92933207;
                    case 204 -> 1854624387;
                    case 205 -> 1680361588;
                    case 206 -> -732156840;
                    case 207 -> -1862857458;
                    case 208 -> 480728417;
                    case 209 -> -252768643;
                    case 210 -> 658534828;
                    case 211 -> -26788944;
                    case 212 -> -1395669745;
                    case 213 -> -1992750920;
                    case 214 -> -745961893;
                    case 215 -> -1142076306;
                    case 216 -> 482962362;
                    case 217 -> 346408044;
                    case 218 -> 1611256272;
                    case 219 -> 1514582757;
                    case 220 -> 1188272288;
                    case 221 -> -399343669;
                    case 222 -> 2028691928;
                    case 223 -> 1131611681;
                    case 224 -> -1069146812;
                    case 225 -> -1808768388;
                    case 226 -> 1874743880;
                    case 227 -> 715146267;
                    case 228 -> 821722822;
                    case 229 -> -367520878;
                    case 230 -> 254319171;
                    case 231 -> 48248887;
                    case 232 -> -573454117;
                    case 233 -> -558228740;
                    case 234 -> -612287877;
                    case 235 -> 1891816403;
                    case 236 -> 702193838;
                    case 237 -> -47117683;
                    case 238 -> -1782767721;
                    case 239 -> 611864332;
                    case 240 -> 330401237;
                    case 241 -> 1072915865;
                    case 242 -> -810274995;
                    case 243 -> -858168356;
                    case 244 -> 1508855380;
                    case 245 -> -726619555;
                    case 246 -> 1814647046;
                    case 247 -> 1055061904;
                    case 248 -> -2011667895;
                    case 249 -> -1635381860;
                    case 250 -> -630692572;
                    case 251 -> -1810495919;
                    case 252 -> -406765977;
                    case 253 -> 499954471;
                    case 254 -> -654737467;
                    case 255 -> -335302860;
                    default -> 1170419220;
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
                objectArray = new Object[7];
                n2 = n;
                n = 0;
                do {
                    n3 = byArray[n++] & 0xFF | (byArray[n++] & 0xFF) << 8;
                    byte[] byArray2 = new byte[n3];
                    System.arraycopy(byArray, n, byArray2, 0, n3);
                    objectArray[n5++] = (byte)new String(byArray2, "UTF-8").intern();
                } while ((n += n3) != n2);
                Object[] objectArray2 = new Object[]{objectArray[3], objectArray[0], objectArray[2], objectArray[5], objectArray[4], objectArray[1], objectArray[6]};
                Object[] objectArray3 = new Object[]{objectArray[2], objectArray[0], objectArray[3], objectArray[1], objectArray[6], objectArray[5], objectArray[4]};
                Object[] objectArray4 = new Object[]{objectArray[3], objectArray[1], objectArray[4], objectArray[5], objectArray[0], objectArray[6], objectArray[2]};
                Object[] objectArray5 = new Object[]{objectArray[3], objectArray[5], objectArray[4], objectArray[1], objectArray[6], objectArray[2], objectArray[0]};
                Object[] objectArray6 = new Object[]{objectArray[6], objectArray[0], objectArray[4], objectArray[5], objectArray[3], objectArray[2], objectArray[1]};
                Object[] objectArray7 = new Object[]{objectArray[2], objectArray[1], objectArray[3], objectArray[0], objectArray[5], objectArray[6], objectArray[4]};
                Object[] objectArray8 = new Object[]{objectArray[1], objectArray[4], objectArray[0], objectArray[2], objectArray[6], objectArray[5], objectArray[3]};
                f = objectArray2;
                g = objectArray3;
                e = objectArray4;
                c = objectArray5;
                d = objectArray6;
                a = objectArray7;
                b = objectArray8;
            }
            IDLE = new State();
            SEARCHING = new State();
            RISING = new State();
            FLYING = new State();
            LANDING = new State();
            COLLECTING = new State();
            DONE = new State();
            $VALUES = State.f();
        }

        private static Object g(char c) {
            return ((Object[])a)[c];
        }
    }

    private static final class CollectStep
    extends Enum<CollectStep> {
        public static final /* enum */ CollectStep TO_P1;
        public static final /* enum */ CollectStep TO_P2;
        public static final /* enum */ CollectStep WAIT_SHULKER;
        public static final /* enum */ CollectStep TO_P3;
        public static final /* enum */ CollectStep HIT_FRAME;
        public static final /* enum */ CollectStep PICK_UP;
        public static final /* enum */ CollectStep EQUIP;
        public static final /* enum */ CollectStep EXIT_P1;
        public static final /* enum */ CollectStep EXIT_LANDING;
        public static final /* enum */ CollectStep LEAVE_SHIP;
        private static final /* synthetic */ CollectStep[] $VALUES;
        static Object b;
        static Object c;
        static Object d;
        static Object a;
        static Object e;
        static Object f;
        static Object g;
        static Object h;

        public static CollectStep[] values() {
            return (CollectStep[])$VALUES.clone();
        }

        public static CollectStep valueOf(String name) {
            return Enum.valueOf(CollectStep.class, name);
        }

        private static /* synthetic */ CollectStep[] c() {
            return new CollectStep[]{TO_P1, TO_P2, WAIT_SHULKER, TO_P3, HIT_FRAME, PICK_UP, EQUIP, EXIT_P1, EXIT_LANDING, LEAVE_SHIP};
        }

        static {
            byte[] byArray = "\u0004\u00f0Om\u00e3lM\u00ba9\u008c\u00a4\u00c7\u008f\u008c\u00c0\u009a\u00e1\u00a1<Yu\u00bf\u00b4J}y\u00ca\u0092\u0012\u001a\u001e\u0080\u0005\u0013 J\u00e0:jM>\u0002\u00fe\u0098\u00a0q\u00b9\u009cC\bZ\u00cb\u00c6\u00d3\u00ac\u00c0\u00b83\u00df396z\\L\u001c\u008dx\u00d0Ob\u00b4<\u00c4\u00b5\u00d0\u00e2_/\u00ba\u00b3@~q\u00f4\u007f\u00fdc\u00de\u00c3\u00b0@\u00a8\u00ea\u00ce\u000b\u00ab=\u00c0\"q\u00df`\u00e46\u00a7\u0082\u001a]M\u00bc0\u00e2C\u0081\u0006\u00060\u0002\u009b\u001d\u00873\u0080\u00dc\u0016'\u00cd3L\u00e7\u0097\u0003o~(".getBytes("ISO_8859_1");
            Object[] objectArray = "\u0096d\u0097\u0019P\u00b9e.".getBytes("ISO_8859_1");
            int n = 0;
            int n2 = byArray.length;
            do {
                byArray[n++] = (byte)(switch (byArray[n] & 0xFF) {
                    case 0 -> 670033467;
                    case 1 -> 638876789;
                    case 2 -> 1640854456;
                    case 3 -> 1977827304;
                    case 4 -> -906604731;
                    case 5 -> -360930944;
                    case 6 -> -475034619;
                    case 7 -> 1004134408;
                    case 8 -> -1143241193;
                    case 9 -> 1399336003;
                    case 10 -> -621176464;
                    case 11 -> 746054447;
                    case 12 -> 305634365;
                    case 13 -> -1309158206;
                    case 14 -> -181153998;
                    case 15 -> -2128754060;
                    case 16 -> 330868676;
                    case 17 -> 977187296;
                    case 18 -> 2046992067;
                    case 19 -> -1235719738;
                    case 20 -> -1585577577;
                    case 21 -> -1150077146;
                    case 22 -> -25639775;
                    case 23 -> 1766581067;
                    case 24 -> 169833987;
                    case 25 -> 301717055;
                    case 26 -> 1751532195;
                    case 27 -> -55976063;
                    case 28 -> 604327312;
                    case 29 -> -1704699973;
                    case 30 -> -1305628490;
                    case 31 -> 743984128;
                    case 32 -> -1231011040;
                    case 33 -> -1484372997;
                    case 34 -> -1606570257;
                    case 35 -> -410188513;
                    case 36 -> 22999068;
                    case 37 -> 671082963;
                    case 38 -> 1726253791;
                    case 39 -> 477503487;
                    case 40 -> 1966088695;
                    case 41 -> 347790419;
                    case 42 -> 1712342637;
                    case 43 -> -1915892787;
                    case 44 -> 1077421260;
                    case 45 -> -587464905;
                    case 46 -> 1894619166;
                    case 47 -> 2100562606;
                    case 48 -> 89724312;
                    case 49 -> 159670819;
                    case 50 -> 628921102;
                    case 51 -> -1944611068;
                    case 52 -> 1351393782;
                    case 53 -> -1863606862;
                    case 54 -> 1012537585;
                    case 55 -> 60476299;
                    case 56 -> 1038249;
                    case 57 -> 2026990038;
                    case 58 -> 1332294247;
                    case 59 -> 24667178;
                    case 60 -> -951587109;
                    case 61 -> 453874828;
                    case 62 -> -1091043155;
                    case 63 -> 1337420997;
                    case 64 -> 491857565;
                    case 65 -> -924671432;
                    case 66 -> 1018158167;
                    case 67 -> -566449607;
                    case 68 -> -1265160528;
                    case 69 -> 833139393;
                    case 70 -> 1113114950;
                    case 71 -> -1824826774;
                    case 72 -> 82355111;
                    case 73 -> 1537962339;
                    case 74 -> -999000103;
                    case 75 -> 158210417;
                    case 76 -> 1684903583;
                    case 77 -> -1370537932;
                    case 78 -> -1238021191;
                    case 79 -> -1541652202;
                    case 80 -> -1341963213;
                    case 81 -> 1631506188;
                    case 82 -> 697975150;
                    case 83 -> 1618944658;
                    case 84 -> 117266452;
                    case 85 -> 245616892;
                    case 86 -> -1279219384;
                    case 87 -> -312620929;
                    case 88 -> -1284548775;
                    case 89 -> 1803716727;
                    case 90 -> 1057553494;
                    case 91 -> -1142074038;
                    case 92 -> -181979772;
                    case 93 -> -1569104293;
                    case 94 -> 448548935;
                    case 95 -> 191826602;
                    case 96 -> 615255861;
                    case 97 -> 664975741;
                    case 98 -> 649345226;
                    case 99 -> -219903858;
                    case 100 -> 52597570;
                    case 101 -> 1500035638;
                    case 102 -> -1184955822;
                    case 103 -> 1690693553;
                    case 104 -> 774546598;
                    case 105 -> -151015615;
                    case 106 -> -610883279;
                    case 107 -> 1328337936;
                    case 108 -> -1713363768;
                    case 109 -> -1959441516;
                    case 110 -> -1067387930;
                    case 111 -> -1163769179;
                    case 112 -> -782039006;
                    case 113 -> -560986758;
                    case 114 -> -887913190;
                    case 115 -> 32333749;
                    case 116 -> 501816955;
                    case 117 -> 1738218371;
                    case 118 -> -591465746;
                    case 119 -> -2128424559;
                    case 120 -> -945937717;
                    case 121 -> 1760633853;
                    case 122 -> 510656236;
                    case 123 -> -250743829;
                    case 124 -> -2135095295;
                    case 125 -> -211798559;
                    case 126 -> -1324962598;
                    case 127 -> -921314576;
                    case 128 -> -325606523;
                    case 129 -> -1533018772;
                    case 130 -> -111753967;
                    case 131 -> -1539215779;
                    case 132 -> -1209004834;
                    case 133 -> -1715251500;
                    case 134 -> 272495594;
                    case 135 -> -1456476196;
                    case 136 -> 542729262;
                    case 137 -> 1561604341;
                    case 138 -> -560489136;
                    case 139 -> 805501479;
                    case 140 -> 999023887;
                    case 141 -> 1654778595;
                    case 142 -> -860414540;
                    case 143 -> 1603417086;
                    case 144 -> 401758056;
                    case 145 -> 179790354;
                    case 146 -> -1600847185;
                    case 147 -> -1139796316;
                    case 148 -> -1686808987;
                    case 149 -> -823174664;
                    case 150 -> 627339764;
                    case 151 -> -674590016;
                    case 152 -> 652937323;
                    case 153 -> -1158480390;
                    case 154 -> -1089348350;
                    case 155 -> -1440124100;
                    case 156 -> -1311232159;
                    case 157 -> 911714864;
                    case 158 -> -595811614;
                    case 159 -> -591936401;
                    case 160 -> -1516655528;
                    case 161 -> 1590572914;
                    case 162 -> -665762430;
                    case 163 -> 1898225158;
                    case 164 -> -153359589;
                    case 165 -> 1109879690;
                    case 166 -> -897426786;
                    case 167 -> 16457551;
                    case 168 -> 985122174;
                    case 169 -> -2083102440;
                    case 170 -> -541435435;
                    case 171 -> -141002676;
                    case 172 -> 2282738;
                    case 173 -> -892143891;
                    case 174 -> 1359010921;
                    case 175 -> 870464860;
                    case 176 -> -119845512;
                    case 177 -> 2018219925;
                    case 178 -> 544349989;
                    case 179 -> -1733393236;
                    case 180 -> 1154859463;
                    case 181 -> -289997669;
                    case 182 -> 1754245747;
                    case 183 -> 200436156;
                    case 184 -> -222987081;
                    case 185 -> 1087090220;
                    case 186 -> -1365409819;
                    case 187 -> 81985671;
                    case 188 -> -717334906;
                    case 189 -> -1309908312;
                    case 190 -> 636438372;
                    case 191 -> 192930978;
                    case 192 -> -1556539846;
                    case 193 -> -1829404096;
                    case 194 -> -834846366;
                    case 195 -> -541209055;
                    case 196 -> -751704855;
                    case 197 -> -666274535;
                    case 198 -> 2052128350;
                    case 199 -> -2030372530;
                    case 200 -> 1225411478;
                    case 201 -> 1035895962;
                    case 202 -> 47588651;
                    case 203 -> 1389245280;
                    case 204 -> 516870315;
                    case 205 -> -202743507;
                    case 206 -> -1558460969;
                    case 207 -> 1608310717;
                    case 208 -> 517613636;
                    case 209 -> 91532240;
                    case 210 -> -279509297;
                    case 211 -> -848078234;
                    case 212 -> -649165047;
                    case 213 -> -740620198;
                    case 214 -> 901784587;
                    case 215 -> 2053007635;
                    case 216 -> 747608217;
                    case 217 -> -22634099;
                    case 218 -> -370208439;
                    case 219 -> -801392819;
                    case 220 -> 367922709;
                    case 221 -> -1749280356;
                    case 222 -> -194170306;
                    case 223 -> -1352496449;
                    case 224 -> 1197470670;
                    case 225 -> -529772972;
                    case 226 -> 734398173;
                    case 227 -> -236639448;
                    case 228 -> 1328484949;
                    case 229 -> -1367506216;
                    case 230 -> -1598510894;
                    case 231 -> -12670328;
                    case 232 -> -1187437937;
                    case 233 -> -1681281251;
                    case 234 -> -792162465;
                    case 235 -> 1128792586;
                    case 236 -> -51144301;
                    case 237 -> -276287607;
                    case 238 -> -779357517;
                    case 239 -> -179649671;
                    case 240 -> -232830127;
                    case 241 -> -1020921331;
                    case 242 -> 1878697191;
                    case 243 -> -692667100;
                    case 244 -> -164219676;
                    case 245 -> -823060612;
                    case 246 -> 1776838865;
                    case 247 -> 2137217654;
                    case 248 -> -1738533186;
                    case 249 -> -233761120;
                    case 250 -> -251526925;
                    case 251 -> 1989978375;
                    case 252 -> 526437306;
                    case 253 -> 1720687609;
                    case 254 -> -1370193879;
                    case 255 -> -137937975;
                    default -> 1186822078;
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
                objectArray = new Object[10];
                n2 = n;
                n = 0;
                do {
                    n3 = byArray[n++] & 0xFF | (byArray[n++] & 0xFF) << 8;
                    byte[] byArray2 = new byte[n3];
                    System.arraycopy(byArray, n, byArray2, 0, n3);
                    objectArray[n5++] = (byte)new String(byArray2, "UTF-8").intern();
                } while ((n += n3) != n2);
                Object[] objectArray2 = new Object[]{objectArray[5], objectArray[4], objectArray[6], objectArray[8], objectArray[1], objectArray[9], objectArray[0], objectArray[3], objectArray[2], objectArray[7]};
                Object[] objectArray3 = new Object[]{objectArray[8], objectArray[2], objectArray[3], objectArray[0], objectArray[7], objectArray[9], objectArray[4], objectArray[1], objectArray[5], objectArray[6]};
                Object[] objectArray4 = new Object[]{objectArray[1], objectArray[2], objectArray[3], objectArray[9], objectArray[8], objectArray[5], objectArray[4], objectArray[6], objectArray[0], objectArray[7]};
                Object[] objectArray5 = new Object[]{objectArray[9], objectArray[8], objectArray[7], objectArray[0], objectArray[6], objectArray[3], objectArray[5], objectArray[1], objectArray[2], objectArray[4]};
                Object[] objectArray6 = new Object[]{objectArray[1], objectArray[5], objectArray[3], objectArray[6], objectArray[9], objectArray[7], objectArray[8], objectArray[0], objectArray[2], objectArray[4]};
                Object[] objectArray7 = new Object[]{objectArray[8], objectArray[4], objectArray[0], objectArray[3], objectArray[5], objectArray[1], objectArray[6], objectArray[9], objectArray[2], objectArray[7]};
                Object[] objectArray8 = new Object[]{objectArray[5], objectArray[9], objectArray[2], objectArray[3], objectArray[0], objectArray[8], objectArray[6], objectArray[4], objectArray[1], objectArray[7]};
                Object[] objectArray9 = new Object[]{objectArray[7], objectArray[8], objectArray[0], objectArray[1], objectArray[6], objectArray[9], objectArray[4], objectArray[3], objectArray[5], objectArray[2]};
                d = objectArray2;
                e = objectArray3;
                a = objectArray4;
                h = objectArray5;
                b = objectArray6;
                g = objectArray7;
                c = objectArray8;
                f = objectArray9;
            }
            TO_P1 = new CollectStep();
            TO_P2 = new CollectStep();
            WAIT_SHULKER = new CollectStep();
            TO_P3 = new CollectStep();
            HIT_FRAME = new CollectStep();
            PICK_UP = new CollectStep();
            EQUIP = new CollectStep();
            EXIT_P1 = new CollectStep();
            EXIT_LANDING = new CollectStep();
            LEAVE_SHIP = new CollectStep();
            $VALUES = CollectStep.c();
        }

        private static Object d(char c) {
            return ((Object[])a)[c];
        }
    }

    private static final class StoragePhase
    extends Enum<StoragePhase> {
        public static final /* enum */ StoragePhase NONE;
        public static final /* enum */ StoragePhase PLACE_EC;
        public static final /* enum */ StoragePhase OPEN_EC;
        public static final /* enum */ StoragePhase PICK_BOX;
        public static final /* enum */ StoragePhase CLOSE_SCREEN;
        public static final /* enum */ StoragePhase PLACE_BOX;
        public static final /* enum */ StoragePhase OPEN_BOX;
        public static final /* enum */ StoragePhase FILL_BOX;
        public static final /* enum */ StoragePhase TAKE_SUPPLIES;
        public static final /* enum */ StoragePhase MINE_BOX;
        public static final /* enum */ StoragePhase MINE_EC;
        private static final /* synthetic */ StoragePhase[] $VALUES;
        static Object b;
        static Object a;
        static Object c;
        static Object d;
        static Object e;
        static Object f;
        static Object g;
        static Object h;

        public static StoragePhase[] values() {
            return (StoragePhase[])$VALUES.clone();
        }

        public static StoragePhase valueOf(String name) {
            return Enum.valueOf(StoragePhase.class, name);
        }

        private static /* synthetic */ StoragePhase[] h() {
            return new StoragePhase[]{NONE, PLACE_EC, OPEN_EC, PICK_BOX, CLOSE_SCREEN, PLACE_BOX, OPEN_BOX, FILL_BOX, TAKE_SUPPLIES, MINE_BOX, MINE_EC};
        }

        static {
            byte[] byArray = "\u00d1\"\u0007\u00f2[hg\u00b6\u0095FVH\u00b6\u0088L{\n\u00a1a\u0093\u00a0a\u008fu^\u00c3\u00f1\u00bak\u00d9\u001c\u000b\u00db}\u00f0\u00aa\u0003\u00a2\u00b4\u0096'?\u00ae\u0094\u00073\u001c3!oAaE\u0014b'\u00ce31z\u00b3y\u001d\u00f0J\u00e9\u00d7:\u0002\u00bd\u0094c\u00f8@\u0093p\u00b4\u008c\u00b7m\u00c4\u00ae\u00a3Y\u0085a 7@\u00a6\u00ff\bp\u0080\u00e9V\u0005\b\u0013\u00dey\u00bf\u00a0Z7\u009f\u008b\u00f4\u0097\u0007U\u0098k\u007f\u00a4e\u00fc\u009cl\u00f5\u00ff\u00db\u0095v\u00b3I\u0084\u00e6\u0017]\u00c0\u0098\u0007\u00a1E\u00e4J\u00d3%\u00bf\u00b6CSSY~\u0014\u00d4\"\u0004YB".getBytes("ISO_8859_1");
            Object[] objectArray = "\u00df\u0010Fk\u001ft&H".getBytes("ISO_8859_1");
            int n = 0;
            int n2 = byArray.length;
            do {
                byArray[n++] = (byte)(switch (byArray[n] & 0xFF) {
                    case 0 -> 673351582;
                    case 1 -> 359677737;
                    case 2 -> -1672843796;
                    case 3 -> -1252917756;
                    case 4 -> 1892535406;
                    case 5 -> -1121673211;
                    case 6 -> 2021348539;
                    case 7 -> 1444465155;
                    case 8 -> -341110727;
                    case 9 -> -998088629;
                    case 10 -> -639677804;
                    case 11 -> 983968498;
                    case 12 -> -1033542776;
                    case 13 -> -1704109778;
                    case 14 -> -1770634586;
                    case 15 -> -279105970;
                    case 16 -> -1839052703;
                    case 17 -> 913257474;
                    case 18 -> -158429953;
                    case 19 -> 1406194007;
                    case 20 -> -838775378;
                    case 21 -> -1666158070;
                    case 22 -> -1015595947;
                    case 23 -> 800443657;
                    case 24 -> -1219978683;
                    case 25 -> 2098440363;
                    case 26 -> -45219745;
                    case 27 -> 1460668398;
                    case 28 -> 794051629;
                    case 29 -> -1116323444;
                    case 30 -> 1751410351;
                    case 31 -> 1335521108;
                    case 32 -> -1796769776;
                    case 33 -> -1517668974;
                    case 34 -> 436450650;
                    case 35 -> 1341291433;
                    case 36 -> 1255921114;
                    case 37 -> 1475383046;
                    case 38 -> -2062165448;
                    case 39 -> 234789917;
                    case 40 -> 1578928122;
                    case 41 -> -260787461;
                    case 42 -> 1689064912;
                    case 43 -> -1483121770;
                    case 44 -> 396359266;
                    case 45 -> -289100258;
                    case 46 -> 1540055212;
                    case 47 -> 1694562918;
                    case 48 -> 447488023;
                    case 49 -> -134010326;
                    case 50 -> -2107260121;
                    case 51 -> -1306148913;
                    case 52 -> 1608445396;
                    case 53 -> -1538025111;
                    case 54 -> 514784851;
                    case 55 -> 1626295745;
                    case 56 -> -617276175;
                    case 57 -> 944361319;
                    case 58 -> -361213360;
                    case 59 -> -1523339038;
                    case 60 -> -1411413547;
                    case 61 -> 1362242804;
                    case 62 -> -433173745;
                    case 63 -> -1180631446;
                    case 64 -> 828372981;
                    case 65 -> -1363676758;
                    case 66 -> 2028127520;
                    case 67 -> 1434759990;
                    case 68 -> 2003018557;
                    case 69 -> 683895518;
                    case 70 -> -2043371178;
                    case 71 -> 208285280;
                    case 72 -> -631031524;
                    case 73 -> 1304563667;
                    case 74 -> -84353095;
                    case 75 -> -63181702;
                    case 76 -> 661978293;
                    case 77 -> 673631475;
                    case 78 -> -812642137;
                    case 79 -> 1529440306;
                    case 80 -> 1932999149;
                    case 81 -> -770641287;
                    case 82 -> -1911665370;
                    case 83 -> 776851101;
                    case 84 -> 1938185003;
                    case 85 -> 535603777;
                    case 86 -> 1779118399;
                    case 87 -> -1020145022;
                    case 88 -> -552392881;
                    case 89 -> 516413081;
                    case 90 -> -78475624;
                    case 91 -> 587554182;
                    case 92 -> -1708979640;
                    case 93 -> 88256574;
                    case 94 -> -1157252756;
                    case 95 -> 890500806;
                    case 96 -> -1039306249;
                    case 97 -> -1498174035;
                    case 98 -> -1219968784;
                    case 99 -> 1623259904;
                    case 100 -> -962159754;
                    case 101 -> 1535795127;
                    case 102 -> 999679992;
                    case 103 -> 1418141929;
                    case 104 -> 318335431;
                    case 105 -> -1871354565;
                    case 106 -> -830133482;
                    case 107 -> -381104990;
                    case 108 -> -2101936741;
                    case 109 -> -208952541;
                    case 110 -> 947699271;
                    case 111 -> -1913306939;
                    case 112 -> 1356614700;
                    case 113 -> 871975568;
                    case 114 -> -728061789;
                    case 115 -> 157328651;
                    case 116 -> -344268031;
                    case 117 -> -239765362;
                    case 118 -> 896995176;
                    case 119 -> -580163473;
                    case 120 -> 1502841189;
                    case 121 -> 1204645492;
                    case 122 -> -580792482;
                    case 123 -> 24612225;
                    case 124 -> -1480164469;
                    case 125 -> 153002010;
                    case 126 -> 347428557;
                    case 127 -> -1192177503;
                    case 128 -> 948332482;
                    case 129 -> -1792464574;
                    case 130 -> -1543241781;
                    case 131 -> -677983435;
                    case 132 -> 1236825498;
                    case 133 -> 490234788;
                    case 134 -> -1299947716;
                    case 135 -> 243691902;
                    case 136 -> -2055410359;
                    case 137 -> 1370989803;
                    case 138 -> 1182018871;
                    case 139 -> -990737021;
                    case 140 -> -612280302;
                    case 141 -> 140863777;
                    case 142 -> -596588463;
                    case 143 -> 1280388315;
                    case 144 -> 351675581;
                    case 145 -> 1316451549;
                    case 146 -> 1732216457;
                    case 147 -> -608301263;
                    case 148 -> -733009616;
                    case 149 -> 434543068;
                    case 150 -> 1785677027;
                    case 151 -> -139426472;
                    case 152 -> -862477419;
                    case 153 -> 54610201;
                    case 154 -> 450880525;
                    case 155 -> -1272617960;
                    case 156 -> -1751686055;
                    case 157 -> -103804146;
                    case 158 -> -942425127;
                    case 159 -> 1849944419;
                    case 160 -> 1737519483;
                    case 161 -> 516401865;
                    case 162 -> -1057353755;
                    case 163 -> 697221644;
                    case 164 -> -298238490;
                    case 165 -> 100151131;
                    case 166 -> 1763782946;
                    case 167 -> 169904256;
                    case 168 -> -670486063;
                    case 169 -> -1423851271;
                    case 170 -> -852373643;
                    case 171 -> 1938121828;
                    case 172 -> -1640874611;
                    case 173 -> -418211900;
                    case 174 -> -2097380402;
                    case 175 -> 146389920;
                    case 176 -> -1141136993;
                    case 177 -> 120796468;
                    case 178 -> -1904357613;
                    case 179 -> 804256508;
                    case 180 -> 1658790982;
                    case 181 -> 292120367;
                    case 182 -> -708054733;
                    case 183 -> 1111359509;
                    case 184 -> 218851460;
                    case 185 -> -310174352;
                    case 186 -> 925192630;
                    case 187 -> 1182050941;
                    case 188 -> 218308798;
                    case 189 -> 551970031;
                    case 190 -> -1999800653;
                    case 191 -> -177569253;
                    case 192 -> -868600057;
                    case 193 -> -2125203510;
                    case 194 -> -1026445390;
                    case 195 -> -416506076;
                    case 196 -> 2131711464;
                    case 197 -> -2074198264;
                    case 198 -> -559024445;
                    case 199 -> -1441321512;
                    case 200 -> -342805740;
                    case 201 -> -485575793;
                    case 202 -> -614618095;
                    case 203 -> 1225337914;
                    case 204 -> -1889225902;
                    case 205 -> -1202721903;
                    case 206 -> 82523688;
                    case 207 -> 1929207431;
                    case 208 -> 555333622;
                    case 209 -> 491968766;
                    case 210 -> -2008245390;
                    case 211 -> 915176415;
                    case 212 -> -1752556212;
                    case 213 -> 1703542848;
                    case 214 -> 1586145674;
                    case 215 -> -1518660417;
                    case 216 -> -1614847119;
                    case 217 -> 1413326373;
                    case 218 -> 1209224307;
                    case 219 -> -373830480;
                    case 220 -> -1668227748;
                    case 221 -> 342373078;
                    case 222 -> 1911490746;
                    case 223 -> 1951710935;
                    case 224 -> -336234319;
                    case 225 -> 12213160;
                    case 226 -> 765252580;
                    case 227 -> 844187901;
                    case 228 -> -1977520174;
                    case 229 -> -912600508;
                    case 230 -> 282508664;
                    case 231 -> -1195929491;
                    case 232 -> 590972543;
                    case 233 -> -1444054344;
                    case 234 -> -1078650803;
                    case 235 -> 1675846631;
                    case 236 -> -286616900;
                    case 237 -> -844470848;
                    case 238 -> 1758272933;
                    case 239 -> -1694601750;
                    case 240 -> 382562079;
                    case 241 -> -15914340;
                    case 242 -> -1555875148;
                    case 243 -> 320325527;
                    case 244 -> 107787082;
                    case 245 -> 346638284;
                    case 246 -> 1771599735;
                    case 247 -> -1157930645;
                    case 248 -> -1958563360;
                    case 249 -> 1815651041;
                    case 250 -> -1937915581;
                    case 251 -> 1011865800;
                    case 252 -> -1587830395;
                    case 253 -> 935682451;
                    case 254 -> 1450109021;
                    case 255 -> -305682820;
                    default -> -944700005;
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
                objectArray = new Object[11];
                n2 = n;
                n = 0;
                do {
                    n3 = byArray[n++] & 0xFF | (byArray[n++] & 0xFF) << 8;
                    byte[] byArray2 = new byte[n3];
                    System.arraycopy(byArray, n, byArray2, 0, n3);
                    objectArray[n5++] = (byte)new String(byArray2, "UTF-8").intern();
                } while ((n += n3) != n2);
                Object[] objectArray2 = new Object[]{objectArray[4], objectArray[3], objectArray[7], objectArray[5], objectArray[10], objectArray[0], objectArray[8], objectArray[1], objectArray[2], objectArray[9], objectArray[6]};
                Object[] objectArray3 = new Object[]{objectArray[9], objectArray[6], objectArray[7], objectArray[0], objectArray[5], objectArray[1], objectArray[4], objectArray[8], objectArray[3], objectArray[10], objectArray[2]};
                Object[] objectArray4 = new Object[]{objectArray[6], objectArray[7], objectArray[4], objectArray[3], objectArray[1], objectArray[0], objectArray[10], objectArray[2], objectArray[5], objectArray[8], objectArray[9]};
                Object[] objectArray5 = new Object[]{objectArray[6], objectArray[3], objectArray[5], objectArray[10], objectArray[0], objectArray[2], objectArray[7], objectArray[1], objectArray[4], objectArray[9], objectArray[8]};
                Object[] objectArray6 = new Object[]{objectArray[4], objectArray[3], objectArray[6], objectArray[8], objectArray[1], objectArray[7], objectArray[9], objectArray[5], objectArray[0], objectArray[2], objectArray[10]};
                Object[] objectArray7 = new Object[]{objectArray[4], objectArray[5], objectArray[7], objectArray[3], objectArray[0], objectArray[8], objectArray[9], objectArray[6], objectArray[1], objectArray[10], objectArray[2]};
                Object[] objectArray8 = new Object[]{objectArray[9], objectArray[4], objectArray[3], objectArray[0], objectArray[7], objectArray[10], objectArray[2], objectArray[1], objectArray[6], objectArray[8], objectArray[5]};
                Object[] objectArray9 = new Object[]{objectArray[3], objectArray[0], objectArray[2], objectArray[7], objectArray[10], objectArray[9], objectArray[5], objectArray[4], objectArray[1], objectArray[6], objectArray[8]};
                a = objectArray2;
                f = objectArray3;
                e = objectArray4;
                b = objectArray5;
                g = objectArray6;
                d = objectArray7;
                c = objectArray8;
                h = objectArray9;
            }
            NONE = new StoragePhase();
            PLACE_EC = new StoragePhase();
            OPEN_EC = new StoragePhase();
            PICK_BOX = new StoragePhase();
            CLOSE_SCREEN = new StoragePhase();
            PLACE_BOX = new StoragePhase();
            OPEN_BOX = new StoragePhase();
            FILL_BOX = new StoragePhase();
            TAKE_SUPPLIES = new StoragePhase();
            MINE_BOX = new StoragePhase();
            MINE_EC = new StoragePhase();
            $VALUES = StoragePhase.h();
        }

        private static Object i(char c) {
            return ((Object[])a)[c];
        }
    }

    private record ShipTarget(CPos c, class_2338 d, class_2350 b) {
        public final String toString() {
            return ObjectMethods.bootstrap("toString", new MethodHandle[]{ShipTarget.class, "chunk;headPos;facing", "c", "d", "b"}, this);
        }

        public final int hashCode() {
            return (int)ObjectMethods.bootstrap("hashCode", new MethodHandle[]{ShipTarget.class, "chunk;headPos;facing", "c", "d", "b"}, this);
        }

        public final boolean equals(Object o) {
            return (boolean)ObjectMethods.bootstrap("equals", new MethodHandle[]{ShipTarget.class, "chunk;headPos;facing", "c", "d", "b"}, this, o);
        }
    }

    private static final class ShipWaypoints
    extends Record {
        private final class_2338 j;
        private final class_2338 k;
        private final class_2338 l;
        private final class_2338 m;
        private final class_2338 n;
        private final class_2350 b;

        private ShipWaypoints(class_2338 landing, class_2338 p1, class_2338 p2, class_2338 p3, class_2338 guard, class_2350 facing) {
            this.j = landing;
            this.k = p1;
            this.l = p2;
            this.m = p3;
            this.n = guard;
            this.b = facing;
        }

        static ShipWaypoints j(class_2338 head, class_2350 facing) {
            return new ShipWaypoints(ShipWaypoints.k(head, facing, 7, 0, 4), ShipWaypoints.k(head, facing, 23, -1, -1), ShipWaypoints.k(head, facing, 9, -1, -4), ShipWaypoints.k(head, facing, 7, 0, -3), ShipWaypoints.k(head, facing, 8, 0, -4), facing);
        }

        static class_2338 k(class_2338 head, class_2350 facing, int behind, int left, int dy) {
            return head.method_10079(facing.method_10153(), behind).method_10079(facing.method_10160(), left).method_10079(class_2350.field_11036, dy);
        }

        public final String toString() {
            return ObjectMethods.bootstrap("toString", new MethodHandle[]{ShipWaypoints.class, "landing;p1;p2;p3;guard;facing", "j", "k", "l", "m", "n", "b"}, this);
        }

        public final int hashCode() {
            return (int)ObjectMethods.bootstrap("hashCode", new MethodHandle[]{ShipWaypoints.class, "landing;p1;p2;p3;guard;facing", "j", "k", "l", "m", "n", "b"}, this);
        }

        public final boolean equals(Object o) {
            return (boolean)ObjectMethods.bootstrap("equals", new MethodHandle[]{ShipWaypoints.class, "landing;p1;p2;p3;guard;facing", "j", "k", "l", "m", "n", "b"}, this, o);
        }

        public class_2338 l() {
            return this.j;
        }

        public class_2338 m() {
            return this.k;
        }

        public class_2338 n() {
            return this.l;
        }

        public class_2338 o() {
            return this.m;
        }

        public class_2338 p() {
            return this.n;
        }

        public class_2350 b() {
            return this.b;
        }
    }

    private record DragonHead(class_2338 a, class_2350 b) {
        public final String toString() {
            return ObjectMethods.bootstrap("toString", new MethodHandle[]{DragonHead.class, "pos;facing", "a", "b"}, this);
        }

        public final int hashCode() {
            return (int)ObjectMethods.bootstrap("hashCode", new MethodHandle[]{DragonHead.class, "pos;facing", "a", "b"}, this);
        }

        public final boolean equals(Object o) {
            return (boolean)ObjectMethods.bootstrap("equals", new MethodHandle[]{DragonHead.class, "pos;facing", "a", "b"}, this, o);
        }
    }

    private record MoveOp(int h, int i) {
        public final String toString() {
            return ObjectMethods.bootstrap("toString", new MethodHandle[]{MoveOp.class, "source;target", "h", "i"}, this);
        }

        public final int hashCode() {
            return (int)ObjectMethods.bootstrap("hashCode", new MethodHandle[]{MoveOp.class, "source;target", "h", "i"}, this);
        }

        public final boolean equals(Object o) {
            return (boolean)ObjectMethods.bootstrap("equals", new MethodHandle[]{MoveOp.class, "source;target", "h", "i"}, this, o);
        }
    }

    private record SupplyRule(class_1792 e, int f, int g) {
        public final String toString() {
            return ObjectMethods.bootstrap("toString", new MethodHandle[]{SupplyRule.class, "item;min;batch", "e", "f", "g"}, this);
        }

        public final int hashCode() {
            return (int)ObjectMethods.bootstrap("hashCode", new MethodHandle[]{SupplyRule.class, "item;min;batch", "e", "f", "g"}, this);
        }

        public final boolean equals(Object o) {
            return (boolean)ObjectMethods.bootstrap("equals", new MethodHandle[]{SupplyRule.class, "item;min;batch", "e", "f", "g"}, this, o);
        }
    }
}
