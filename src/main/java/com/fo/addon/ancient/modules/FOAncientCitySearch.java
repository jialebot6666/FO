package com.fo.addon.ancient.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestExtractor;
import com.fo.addon.ancient.core.AncientCityBiomeCheck;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.AncientEnchantData;
import com.fo.addon.ancient.core.AncientGeometry;
import com.fo.addon.ancient.core.AncientJigsawSimulator;
import com.fo.addon.ancient.core.AncientLootEvaluator;
import com.fo.addon.ancient.core.AncientLootTable;
import com.fo.addon.ancient.core.AncientOpenedChestPolicy;
import com.fo.addon.ancient.core.AncientResourceSource;
import com.fo.addon.ancient.core.AncientSearchLogic;
import com.fo.addon.ancient.core.AncientSeedStore;
import com.fo.addon.ancient.core.AncientStealStats;
import com.fo.addon.ancient.core.FoundChest;
import com.fo.addon.ancient.core.GameVersionOption;
import com.fo.addon.ancient.core.LootTarget;
import com.fo.addon.ancient.core.StealStatsFile;
import com.fo.addon.ancient.core.XaeroWaypointBridge;
import com.fo.addon.utils.AncientCityLocatorLogic;
import com.fo.addon.utils.AncientStealLogic;
import com.fo.addon.utils.StealStatsSetting;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.ItemListSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;


/**
 * FO 古城战利品搜索（半自动）。
 * 整条链已是**纯 Java 自写实现**（零黑盒）：
 * 种子 → AncientCityLocatorLogic 直接算出候选古城 → cubiomes 只负责群系验证 →
 * AncientJigsawSimulator 重放拼图 → AncientChestExtractor 取箱子坐标与 LootTableSeed →
 * AncientLootEvaluator 自研掷骰判定 附魔金苹果 / 迅捷潜行3 → 结果输出聊天 + Xaero 路径点 + 世界内高亮。
 *
 * <p>只标记这两样物品的箱子（其余战利品不需要位置）：附魔金=金色、迅捷潜行3=蓝色、两者=紫色。
 * 命中记录写在本地文件里，跨重启保留；箱子被开掉或被挖掉时，世界高亮与路径点一并删除。
 *
 * <p>半径语义：搜索半径的单位是「区块」，但距离按**方块距离**计算，基准点是城市原点方块坐标。
 * （旧实现按区块距离、基准点是「城市原点 + 8」，两者在半径边界会差半个区块。）
 *
 * <p>V6.25：新增「自动偷取」设置组——打开容器时自动取走 **附魔金苹果** 与 **迅捷潜行3 附魔书**，
 * 其余物品一律不动。方案移植自彗星端（Meteor Client）官方 {@code InventoryTweaks} 的 Auto Steal
 * （源码 + 本机 1.21.11-85 字节码双向核对），差别有两点：
 * ① 官方只能按 {@code Item} 匹配，**认不出附魔书附的是哪条附魔**，所以拿不到「迅捷潜行3」——
 *    本模块读 {@code ItemEnchantmentsComponent} 按附魔 ID + 等级判定，补上了这个能力；
 * ② 官方在后台线程 {@code Thread.sleep} 后点槽位（跨线程发交互包），本模块改成
 *    「事件里只快照槽位 → TickEvent.Post 里逐个取」，全程客户端线程（对齐 V6.11 的教训）。
 *
 * <p>V6.26：**自动偷取收紧为「只偷箱子」**。V6.25 沿用了官方的行为——不判断开的是什么容器，
 * 只要容器内容同步过来就偷，实机反馈会把玩家自己存在**潜影盒**里的附魔金苹果/迅捷潜行书
 * 一并取走。现改为：必须确证「打开的是箱子方块（{@code ChestBlock}）」才偷，依据复用本模块
 * 「刚打开的是哪个方块」的准星判定（{@link #TARGET_FRESH_TICKS} 时效），潜影盒 / 木桶 / 末影箱
 * 等一律不偷；判断依据缺失或过期时保守不偷。判定纯逻辑在
 * {@code AncientStealLogic.shouldScanContainer}（可单测）。
 *
 * <p>V6.27：**累计偷取统计**。设置页「自动偷取」开关正下方新增只读文字块
 * （{@code 您已使用本插件共计获取了 / N 个附魔金苹果 / M 迅捷潜行III}），
 * 数据写游戏目录 {@code fo-steal-stats.json}、**跨重启保留、不自动清零**（用户要求长期累加）。
 * ⚠️ 记账口径是「**真的取到手才算**」：{@code InvUtils.shiftClick()} 不返回成败，背包满时点击等于白点，
 * 所以在点击时记下槽位原本的内容、下一刻回读核对（槽位变空/变少才算取到），
 * 避免累计数字虚高。界面关掉来不及核对的那一次按乐观口径计入。
 *
 * <p>V6.28：**「应用种子」改成点一次就记住**。{@code manualSeed} 原本只活在内存里、每次启动游戏归零，
 * 用户每次开模块都得重设。现在点「应用种子」会把值写进 {@code fo-ancient-seed.json}（全局一份），
 * 模块激活时自动带上；想换种子就改「种子」输入框再点一次应用（覆盖保存）；
 * 把输入框清空再点应用 = 清除保存的种子（关闭自动应用）。持久化见 {@code AncientSeedStore}。
 * ⚠️ 刻意**只影响搜索用的种子**：不动本模块原有的记录种子校验与渲染过滤
 * （{@code currentSeedGuess()}），避免"自动带种子"顺带触发清档等新副作用。
 *
 * <p>V6.29/V6.30：累计统计从「自动偷取」组里挪出来，单独成组「累计统计」（建在 sgSteal 之后 →
 * 渲染在「初始延迟」下面）；分组本身就是可折叠的 {@code WSection}。展示控件两轮调整后定为
 * 「{@code WTable} 两列：名称 | 只读黑框(数值)」——框用 {@code theme.textBox(文本, 拒绝一切输入的过滤器)}，
 * 即「高亮半径 [256]」同款**原生**只读框（曾经用 WSection 当框，它的标题走大号字体、嵌在设置行里会盖住
 * 左侧标签，实机截图确认"卡成一团"，已弃用）。
 */
public class FOAncientCitySearch extends FOAncientCitySearchCore {

public FOAncientCitySearch() {
    super(AddonTemplate.CATEGORY, "FO 古城战利品搜索",
        "精确搜索古城中包含附魔金苹果和迅捷潜行3的箱子位置（半自动，结果输出到聊天与 Xaero 路径点；"
            + "开启「自动偷取」后开箱即自动取走这两样）");

    mc = MinecraftClient.getInstance();

    searchTypeSetting = sgGeneral.add(new EnumSetting.Builder<LootTarget>()
        .name("搜索类型")
        .description("选择要搜索的物品类型")
        .defaultValue(LootTarget.BOTH)
        .build());

    gameVersionSetting = sgGeneral.add(new EnumSetting.Builder<GameVersionOption>()
        .name("游戏版本")
        .description("你要预测的是哪个游戏版本的战利品。古城表在版本间有三处差异："
            + "≤1.20.6 用旧版附魔语法；1.21.6 起第 8 条由 saddle（不耗随机数）变成 leather（耗一次）；"
            + "≥26.1 少一个 name_tag 条目。选错会让物品判定出错，但箱子位置仍然正确。"
            + "单人档按自己的客户端版本选；连服务器按服务端原生版本选，不确定就逐个试。")
        .defaultValue(GameVersionOption.FROM_26_1)
        .build());

    searchRadiusSetting = sgGeneral.add(new IntSetting.Builder()
        .name("搜索半径")
        .description("以玩家为中心的搜索半径（区块）")
        .defaultValue(1000)
        .min(1000).max(5000)
        .sliderMin(1000).sliderMax(5000)
        .build());

    showDistanceSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("显示距离")
        .description("在结果中显示距离信息")
        .defaultValue(true)
        .build());

    showGoldCountSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("显示附魔金数量")
        .description("聊天结果和 Xaero 航点名字带「附魔金×N」，一眼看出哪箱肥")
        .defaultValue(true)
        .build());

    onlyFatChestSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("只挖肥箱")
        .description("开启后只保留附魔金个数≥阈值的箱子，其余箱子不标记、不写航点")
        .defaultValue(false)
        .build());

    fatChestThresholdSetting = sgGeneral.add(new IntSetting.Builder()
        .name("肥箱阈值")
        .description("附魔金个数达到这个数算肥箱（判定是≥此值，默认 3）")
        .defaultValue(3)
        .min(1).max(32)
        .sliderMin(1).sliderMax(16)
        .build());

    autoSearchSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("自动搜索")
        .description("启用模块时自动开始搜索")
        .defaultValue(false)
        .build());

    debugModeSetting = sgGeneral.add(new BoolSetting.Builder()
        .name("调试模式")
        .description("开启后输出详细调试信息（DLL加载、城市定位、箱子判定明细、异常堆栈），便于排查问题")
        .defaultValue(false)
        .build());

    seedSetting = sgSeed.add(new StringSetting.Builder()
        .name("种子")
        .description("输入世界种子（改完记得点一次「应用种子」）")
        .defaultValue("-7346913998703726680")
        .build());

    applySeedSetting = sgSeed.add(new BoolSetting.Builder()
        .name("应用种子")
        .description("应用手动输入的种子，并记住它——以后打开模块自动生效，不用再点。"
            + "想换种子：改上面的输入框后再点一次这里覆盖保存；"
            + "想取消自动应用：把输入框清空后再点一次这里")
        .defaultValue(false)
        .onChanged(this::onApplySeedChanged)
        .build());

    startSearchSetting = sgSeed.add(new BoolSetting.Builder()
        .name("开始搜索")
        .description("开始搜索古城中的物品")
        .defaultValue(false)
        .onChanged(v -> {
            if (v && !searching) {
                startSearch();
            }
        })
        .build());

    highlightSetting = sgHighlight.add(new BoolSetting.Builder()
        .name("高亮箱子")
        .description("走近古城时把命中的箱子画上高亮框（附魔金=金色 / 迅捷潜行3=蓝色 / 两者=紫色）")
        .defaultValue(true)
        .build());

    highlightRadiusSetting = sgHighlight.add(new IntSetting.Builder()
        .name("高亮半径")
        .description("玩家多少格以内的命中箱子才画高亮框（方块）")
        .defaultValue(256)
        .min(8).max(256)
        .sliderMin(8).sliderMax(256)
        .build());

    goldColorSetting = sgHighlight.add(new ColorSetting.Builder()
        .name("附魔金苹果颜色")
        .description("只有附魔金苹果的箱子所用高亮颜色")
        .defaultValue(new SettingColor(255, 200, 0, 77))
        .build());

    blueColorSetting = sgHighlight.add(new ColorSetting.Builder()
        .name("迅捷潜行3颜色")
        .description("只有迅捷潜行3 附魔书的箱子所用高亮颜色")
        .defaultValue(new SettingColor(60, 130, 255, 77))
        .build());

    purpleColorSetting = sgHighlight.add(new ColorSetting.Builder()
        .name("两者都有颜色")
        .description("同时有附魔金苹果和迅捷潜行3 的箱子所用高亮颜色")
        .defaultValue(new SettingColor(170, 60, 255, 77))
        .build());

    autoCleanSetting = sgHighlight.add(new BoolSetting.Builder()
        .name("自动清理已开箱子")
        .description("箱子被打开或被挖掉后，自动删掉它的高亮框和 Xaero 路径点")
        .defaultValue(true)
        .build());

    beamSetting = sgHighlight.add(new BoolSetting.Builder()
        .name("目标柱子")
        .description("给命中箱子画一根通到地表的同色细柱（Baritone 风格、穿墙可见），"
            + "方便从地表找到挖掘点；可见半径与「高亮半径」共用")
        .defaultValue(true)
        .build());

    waypointChannelSetting = sgHighlight.add(new EnumSetting.Builder<XaeroWaypointBridge.Preference>()
        .name("路径点写入方式")
        .description("玩家路径点集（默认）：等同于你自己按 B 加的路径点，可管理可传送，会进你的路径点列表（Xaero 24.7.1+）。"
            + "官方第三方接口：路径点挂在独立来源下，不写进你自己的路径点文件（需 Xaero 26.x）。"
            + "不想让这些点显示在小地图上，可在 Xaero 小地图设置里单独关闭小地图的路径点显示，世界地图不受影响")
        .defaultValue(XaeroWaypointBridge.Preference.WAYPOINT_SET)
        .build());

    // ---------- 自动偷取（V6.25；移植彗星端 InventoryTweaks 的 Auto Steal）----------

    autoStealSetting = sgSteal.add(new BoolSetting.Builder()
        .name("自动偷取")
        .description("自动偷取箱子附魔金苹果和迅捷潜行三")
        .defaultValue(true)
        .build());

    // V6.7p21：收紧偷取范围。旧行为「任何 ChestBlock 都偷」会导致开自家仓库/村庄箱子时
    // 把附魔金、迅捷潜行3 顺手取走，且统计被污染（AGENTS.md 里登记的待做项）。
    stealOnlyHitsSetting = sgSteal.add(new BoolSetting.Builder()
        .name("只偷搜索命中的箱子")
        .description("开启后只从本模块搜索命中的古城箱子里取东西；自己基地、村庄等其它箱子一律不碰（防误偷）。"
            + "关闭则恢复旧行为：任何箱子都偷。")
        .defaultValue(true)
        .visible(autoStealSetting::get)
        .build());

    // V6.27 新增、V6.29 挪进独立的「累计统计」分组（显示在「初始延迟」下面）。
    // 控件由 AddonTemplate 注册的 StealStatsSetting 工厂负责画，这里只占位置。
    stealStatsSetting = sgStats.add(new StealStatsSetting.Builder()
        .name("战果")
        .description("本插件至今一共帮你拿到了多少（跨重启累计，不清零）。数据存在游戏目录 fo-steal-stats.json")
        .build());

    stealItemsSetting = sgSteal.add(new ItemListSetting.Builder()
        .name("偷取物品列表")
        .description("打开容器时自动取走的物品（按物品匹配，与彗星端一致）。默认只取附魔金苹果。")
        .defaultValue(Items.ENCHANTED_GOLDEN_APPLE)
        .build());

    swiftSneakMinLevelSetting = sgSteal.add(new IntSetting.Builder()
        .name("迅捷潜行最低等级")
        .description("附魔书的额外识别：迅捷潜行等级 ≥ 此值就取走（0=不识别附魔书，只按物品列表偷）。"
            + "默认 3 = 只偷满级书。彗星端原版只能按物品匹配、认不出附魔书附的是哪条附魔，"
            + "所以它拿不到迅捷潜行3 —— 这条是本模块比它多出来的。")
        .defaultValue(3)
        .min(0).max(3)
        .sliderMin(0).sliderMax(3)
        .build());

    stealDelaySetting = sgSteal.add(new IntSetting.Builder()
        .name("偷取间隔")
        .description("每取走一组之后等多少刻再取下一组（刻≈50 毫秒）。"
            + "彗星端原版是 20 毫秒 + 随机 50 毫秒，约合 1~2 刻。")
        .defaultValue(1)
        .min(0).max(40)
        .sliderMin(0).sliderMax(20)
        .build());

    stealRandomDelaySetting = sgSteal.add(new IntSetting.Builder()
        .name("随机附加延迟")
        .description("在「偷取间隔」之上再随机加 0~此值 刻，避免每次都固定节奏（对应彗星端的 random）")
        .defaultValue(1)
        .min(0).max(40)
        .sliderMin(0).sliderMax(20)
        .build());

    stealInitDelaySetting = sgSteal.add(new IntSetting.Builder()
        .name("初始延迟")
        .description("开箱到取第一组之间先等多少刻（对应彗星端的 initial-delay；"
            + "本模块由服务端内容同步事件触发、已确保槽位数据到位，所以可以很短）")
        .defaultValue(1)
        .min(0).max(40)
        .sliderMin(0).sliderMax(20)
        .build());

    searching = false;
    manualSeed = null;
}

@Override
public void onActivate() {
    loadStore();
    warnedNoSearchRecord = false;
    // V6.28：自动带上上次「应用」过的种子 —— 点过一次就一直记住，不用每次开模块重设。
    // 没应用过（或已手动清除）时保持 manualSeed = null，行为与以前一致（联机会提示手动设种子）。
    loadSeedStore();
    if (manualSeed == null && seedStore.hasSeed()) {
        manualSeed = seedStore.seed();
        info("已自动应用上次保存的种子: " + manualSeed + "（想换种子：改「种子」输入框后再点一次「应用种子」）");
    }
    if (manualSeed != null) {
        // 输入框内容与"已生效的种子"不一致时点一下 —— 否则用户会困惑"我明明填了新的却没生效"
        String boxText = seedSetting.get().trim();
        if (!boxText.isEmpty()) {
            try {
                if (AncientSearchLogic.parseSeedInput(boxText) != manualSeed.longValue()) {
                    info("提示：「种子」输入框里是 " + boxText + "，当前生效的是 " + manualSeed
                        + "；要用输入框里的那个请点一次「应用种子」");
                }
            } catch (RuntimeException e) {
                // 解析不了就算了，别为一个提示影响模块启用
            }
        }
    }
    if (autoSearchSetting.get()) {
        startSearch();
    }
    info("古城附魔金搜索模块已启用");
    reportStoredMarks();
}

@Override
public void onDeactivate() {
    // 丢弃还没落地的命中点：模块已关，再往 Xaero 写就属于意外副作用
    pendingMarks.clear();
    // 关模块时把没取完的偷取队列一起丢掉（已取到的先汇报掉）
    abortStealQueue();
    if (searchTask != null && !searchTask.isDone()) {
        searchTask.cancel(true);
        setSearching(false);
        info("搜索已取消");
    }
    // 关闭模块：把本模块写入的 Xaero 路径点全部收掉（按记录坐标逐个删，
    // 不会碰你手动加的点）。本地记录保留，重新开启模块时会验证并重写路径点。
    if (mc.world != null) {
        String scope = currentScope();
        if (scope != null && !chestStore.isEmpty(scope)) {
            int removed = clearWaypointsOf(chestStore.marks(scope));
            if (removed > 0) {
                info("已移除 " + removed + " 个 Xaero 路径点（本地记录保留，重新开启模块可恢复）");
            }
        }
    }
    groundCache.clear();
    info("古城附魔金搜索模块已禁用");
}

@EventHandler
void onTickPost(TickEvent.Post event) {
    tickCounter++;
    if (searchTask != null && searchTask.isDone()) {
        setSearching(false);
        searchTask = null;
        startSearchSetting.set(false);
    }
    // 后台线程算出的命中点在这里落地：客户端线程 = 渲染线程，写 Xaero 不会与渲染打架
    flushPendingMarks();
    if (autoCleanSetting.get()) {
        cleanupStaleMarks();
    }
    // 自动偷取：队列也在客户端线程逐个消费（不跨线程，见 stealQueue 的注释）
    if (autoStealSetting.get()) {
        processStealQueue();
    }
}

/** 世界内高亮：只画玩家附近的命中箱子，颜色按命中类型区分。 */
@EventHandler
void onRender(Render3DEvent event) {
    if (!highlightSetting.get() || mc.player == null || mc.world == null) return;
    String scope = currentScope();
    if (scope == null) return;
    if (chestStore.isEmpty(scope)) return;

    // 记录按种子过滤：本地存的那批属于某一次搜索的世界；如果当前世界是别的种子
    // （例如单人切了存档、或换了种子重新搜但还没落地），就不画，避免「别的箱子也高亮」。
    Long storedSeed = chestStore.scopeSeed(scope);
    Long currentSeed = currentSeedGuess();
    if (storedSeed != null && currentSeed != null && !storedSeed.equals(currentSeed)) return;

    BlockPos p = mc.player.getBlockPos();
    List<AncientChestStore.Mark> near = AncientChestStore.within(
        chestStore.marks(scope), p.getX(), p.getY(), p.getZ(), highlightRadiusSetting.get());
    for (AncientChestStore.Mark m : near) {
        SettingColor color = colorOf(m.label());
        event.renderer.box(new BlockPos(m.x(), m.y(), m.z()), color, color, ShapeMode.Both, 0);
        if (beamSetting.get()) {
            drawBeam(event, m.x(), m.y(), m.z(), color);
        }
    }
}

/**
 * 开启模块时的恢复流程：本地记录 → 验证 → 重新写路径点。
 *
 * <ol>
 *   <li>记录带的种子与当前世界对不上 → 整批清空（属于另一个世界）；</li>
 *   <li>逐个验证：不是箱子（被挖/被替换）→ 删；确认被开过（战利品已生成）→ 删；</li>
 *   <li>幸存的记录重新写进 Xaero 路径点（关闭模块时它们被收掉了）。</li>
 * </ol>
 *
 * <p>「开过」的判定是 best-effort：只有确认服务端会把 LootTable 字段同步给客户端
 * （至少见过一个非空的）之后，才允许凭 null 判「已开」；判定不了就保留标记。
 * 模块开着时开的箱子当时就会被删掉，不依赖这一步。
 */
void reportStoredMarks() {
    loadStore();
    String scope = currentScope();
    if (scope == null) return;

    Long storedSeed = chestStore.scopeSeed(scope);
    Long currentSeed = currentSeedGuess();
    if (storedSeed != null && currentSeed != null && !storedSeed.equals(currentSeed)) {
        int n = chestStore.size(scope);
        chestStore.clear(scope);   // 换种子 = 换世界：标记、已开名单、种子全部清空
        saveStore();
        info("本地记录（" + n + " 个）属于另一个种子（" + storedSeed + "），已清空；请重新搜索");
        return;
    }

    List<AncientChestStore.Mark> marks = chestStore.marks(scope);
    if (marks.isEmpty()) return;

    // 第一遍：探测服务端是否会同步 LootTable 字段（见到一个非空的就实锤）
    boolean syncsLoot = lootSyncConfirmed;
    for (AncientChestStore.Mark m : marks) {
        BlockPos pos = new BlockPos(m.x(), m.y(), m.z());
        if (!isChunkLoaded(pos)) continue;
        if (!(mc.world.getBlockState(pos).getBlock() instanceof ChestBlock)) continue;
        if (mc.world.getBlockEntity(pos) instanceof LootableContainerBlockEntity lootable
            && lootable.getLootTable() != null) {
            syncsLoot = true;
            break;
        }
    }
    lootSyncConfirmed = syncsLoot;

    // 第二遍：逐个验证
    List<AncientChestStore.Mark> alive = new ArrayList<>();
    int removedMined = 0;
    int removedOpened = 0;
    for (AncientChestStore.Mark m : marks) {
        BlockPos pos = new BlockPos(m.x(), m.y(), m.z());
        if (!isChunkLoaded(pos)) {
            alive.add(m);   // 区块没加载，无从验证，先保留
            continue;
        }
        if (!(mc.world.getBlockState(pos).getBlock() instanceof ChestBlock)) {
            removedMined++; // 被挖/被替换
            continue;
        }
        if (mc.world.getBlockEntity(pos) instanceof LootableContainerBlockEntity lootable) {
            AncientOpenedChestPolicy.Decision d =
                AncientOpenedChestPolicy.decide(syncsLoot, lootable.getLootTable() != null);
            if (d == AncientOpenedChestPolicy.Decision.UNOPENED) {
                alive.add(m);
            } else if (d == AncientOpenedChestPolicy.Decision.OPENED) {
                chestStore.markOpened(scope, m.x(), m.z());
                removedOpened++;
            } else {
                alive.add(m);   // 判定不了（服务端不下发该字段），保留
            }
        } else {
            alive.add(m);   // 拿不到块实体（少见），保留
        }
    }

    if (removedMined + removedOpened > 0) {
        chestStore.clearMarks(scope);
        if (storedSeed != null) {
            chestStore.setScopeSeed(scope, storedSeed);
        }
        for (AncientChestStore.Mark m : alive) {
            chestStore.add(scope, m);
        }
        saveStore();
    }

    if (alive.isEmpty()) {
        info("本地记录已全部失效（被挖 " + removedMined + " 个，已开 " + removedOpened + " 个），请重新搜索");
        return;
    }

    info("本地已保存 " + alive.size() + " 个古城目标箱子，走近会自动高亮；正在把路径点写回 Xaero"
        + "（已跳过被挖 " + removedMined + " 个、已开 " + removedOpened + " 个）...");
    List<PendingMark> batch = new ArrayList<>();
    for (int i = 0; i < alive.size(); i++) {
        AncientChestStore.Mark m = alive.get(i);
        String goldText = showGoldCountSetting.get() && m.goldCount() > 0
            ? " 附魔金×" + m.goldCount() : "";
        batch.add(new PendingMark(m.x(), m.y(), m.z(), m.label(),
            m.label() + goldText + " #" + (i + 1), m.goldCount()));
    }
    writeWaypoints(batch);
}
}
