package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.PeerMessageLogic;
import com.fo.addon.utils.StashMoveLogic;
import com.fo.addon.utils.StashMoveLogic.BoxSide;
import com.fo.addon.utils.StashChestSpotLogic;
import com.fo.addon.utils.StashPearlLogic;
import com.fo.addon.utils.StashStats;
import com.fo.addon.utils.FoSectionSetting;
import com.fo.addon.utils.FoCrosshairPosSetting;
import com.fo.addon.utils.StashInitSetting;
import com.fo.addon.utils.StashStatsSetting;
import com.fo.addon.utils.StringMapSetting;
import com.fo.addon.utils.TeleportFloodDetector;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.entity.player.SendMovementPacketsEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ReceiveMessageEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BlockPosSetting;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TrapdoorBlock;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.enums.ChestType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.network.packet.s2c.play.PositionFlag;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

public abstract class StashMoverConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected StashMoverConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

public enum Mode {
    MOVER("双号搬运"),
    TRIO("三号搬运");

    private final String label;

    Mode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

public enum DualRole {
    MOVER_END("搬运端"),
    PEARL_END("拉珍珠端");

    private final String label;

    DualRole(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

public enum ChatCommand {
    SLASH_M("/m"),
    TELL("/tell");

    private final String label;

    ChatCommand(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

public enum ChestMode {
    AUTO("自动搜索"),
    SINGLE("单箱子"),
    RANGE("区域框选");

    private final String label;

    ChestMode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

public enum SuicideMode {
    COMMAND("指令"),
    LAVA("岩浆");

    private final String label;

    SuicideMode(String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }
}

// ==================== 设置 ====================

final SettingGroup sgGeneral = settings.getDefaultGroup();
// ⚠️ 分组顺序 = 设置页里的显示顺序。 legacy 组名**不能改**（Meteor 用组名匹配已存的配置）。
//   8.7p1：先角色组（双号 → 三号 → 拉珍珠），通用件（末影箱、共用）沉到最后。
//   8.7p4：sgCommon 是 8.7 新增组（无老配置），改名「共用」以消除与默认「通用」页签重名。
final SettingGroup sgMover = settings.createGroup("搬运（双号）");
final SettingGroup sgTrio = settings.createGroup("三号模式");
final SettingGroup sgPearl = settings.createGroup("拉珍珠");
final SettingGroup sgEnder = settings.createGroup("末影箱");
final SettingGroup sgCommon = settings.createGroup("共用");

/** 组内小标题：不承载配置，名字只用于显示。 */
static Setting<Boolean> section(SettingGroup group, String name) {
    return section(group, name, null);
}

static Setting<Boolean> section(SettingGroup group, String name, IVisible visible) {
    return group.add(new FoSectionSetting.Builder()
        .name(name)
        .description("")
        .visible(visible)
        .build());
}

    // ---------- 基础 ----------

    final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("模式")
        .description("先选玩法：双号搬运（两号分工）或三号搬运（三号分工）。")
        .defaultValue(Mode.MOVER)
        .build());

    final Setting<DualRole> dualRole = sgGeneral.add(new EnumSetting.Builder<DualRole>()
        .name("双号角色")
        .description("双号搬运时本号干什么：搬运端去搬货，拉珍珠端守在珍珠房拉人。")
        .defaultValue(DualRole.MOVER_END)
        .visible(this::isDual)
        .build());

    // ---------- 快速开始（8.7p3：扫描初始化 + 本次统计，紧凑两列、无横幅） ----------

    final Setting<Boolean> scanInit = sgGeneral.add(new StashInitSetting.Builder()
        .name("扫描初始化")
        .description("站在箱子旁点扫描：红石块=存储箱、红石粉=取货箱、珍珠=珍珠箱。")
        .scan(this::scanInit)
        .status(this::initStatus)
        .build());

    final Setting<Boolean> statsSetting = sgGeneral.add(new StashStatsSetting.Builder()
        .name("本次搬运")
        .description("只统计本次在线：趟数与潜影盒数。关模块不清零，断线清零。")
        .build());

    // ---------- 末影箱（V6.7p27，双号 + 三号共用） ----------

    final Setting<Boolean> enderEnabled = sgEnder.add(new BoolSetting.Builder()
        .name("启用末影箱中转")
        .description("先存进末影箱、到存储区再取出，单趟能多搬一批。默认开。")
        .defaultValue(true)
        .visible(this::isMoverRole)
        .build());

    final Setting<Integer> enderSearchRadius = sgEnder.add(new IntSetting.Builder()
        .name("末影箱搜索半径")
        .description("自动扫描时在周围多少格找末影箱；填了分区坐标就不看这项。")
        .defaultValue(6)
        .min(2)
        .sliderMax(12)
        .visible(() -> isMoverRole() && enderEnabled.get())
        .build());

    // 末影箱分区坐标（V6.7p30，混合模式：坐标优先 + 校验 + 自动扫描兜底）
    // ⚠️ 约定与存储箱/珍珠箱一致：0,0,0 = 未设置 = 自动扫描

    final Setting<Boolean> secEnderPos = section(sgEnder, "坐标", () -> isMoverRole() && enderEnabled.get());

    final Setting<BlockPos> enderLootChest = sgEnder.add(new FoCrosshairPosSetting.Builder()
        .name("取货区末影箱位置")
        .description("双号：待取货箱区旁边那台。0,0,0 = 自动扫描。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> enderEnabled.get() && isDualMover())
        .build());

    final Setting<BlockPos> enderStoreChest = sgEnder.add(new FoCrosshairPosSetting.Builder()
        .name("存储区末影箱位置")
        .description("双号：存储区旁边那台。0,0,0 = 自动扫描。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> enderEnabled.get() && isDualMover())
        .build());

    final Setting<BlockPos> trioEnderLootChest = sgEnder.add(new FoCrosshairPosSetting.Builder()
        .name("待搬运箱区末影箱位置")
        .description("三号：待搬运箱区旁边那台。0,0,0 = 自动扫描。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> enderEnabled.get() && mode.get() == Mode.TRIO)
        .build());

    final Setting<BlockPos> trioEnderStoreChest = sgEnder.add(new FoCrosshairPosSetting.Builder()
        .name("存储箱区末影箱位置")
        .description("三号：存储箱区旁边那台。0,0,0 = 自动扫描。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> enderEnabled.get() && mode.get() == Mode.TRIO)
        .build());

    // ---------- 通用（8.7p1：双号/三号共用，沉底；高级项默认收起） ----------

    final Setting<Boolean> showAdvanced = sgCommon.add(new BoolSetting.Builder()
        .name("显示高级设置")
        .description("打开后才显示各组里的低频参数（距离、超时、调试等）。新手保持关。")
        .defaultValue(false)
        .build());

    final Setting<ChatCommand> chatCommand = sgCommon.add(new EnumSetting.Builder<ChatCommand>()
        .name("私聊指令")
        .description("发私信用的服务器指令，按服务器支持选 /m 或 /tell。")
        .defaultValue(ChatCommand.SLASH_M)
        .build());

    final Setting<Boolean> waitAck = sgCommon.add(new BoolSetting.Builder()
        .name("等待确认")
        .description("发完「拉我N」等对方回「收到N」。对方是不回复的机器人时关掉。")
        .defaultValue(true)
        .build());

    final Setting<String> ackKeyword = sgCommon.add(new StringSetting.Builder()
        .name("确认关键字")
        .description("回复里的确认词（默认「收到」）。带数字校验 N，不带也放行。")
        .defaultValue("收到")
        .build());

    final Setting<Boolean> secAdvanced = section(sgCommon, "高级", showAdvanced::get);

    final Setting<Double> openReach = sgCommon.add(new DoubleSetting.Builder()
        .name("开箱距离")
        .description("眼睛到箱子外框的最大距离。反作弊严格的服保持 2.0。")
        .defaultValue(2.0)
        .min(1.0)
        .sliderMax(4.0)
        .visible(showAdvanced::get)
        .build());

    final Setting<Boolean> oneTickTransfer = sgCommon.add(new BoolSetting.Builder()
        .name("1 tick 瞬时存取")
        .description("测试项：开箱后所有点击压到 1 tick 完成。默认关，仅验证反作弊用。")
        .defaultValue(false)
        .visible(showAdvanced::get)
        .build());

    final Setting<Boolean> debug = sgCommon.add(new BoolSetting.Builder()
        .name("调试输出")
        .description("在聊天栏打印状态机步骤，只在排查问题时开。")
        .defaultValue(false)
        .visible(showAdvanced::get)
        .build());

    // ---------- 搬运端（双号） ----------

    final Setting<String> targetPlayer = sgMover.add(new StringSetting.Builder()
        .name("搬运目标玩家")
        .description("拉珍珠搭档的 ID，发给对方「拉我N」并等「收到N」。")
        .defaultValue("")
        .visible(() -> isDualMover())
        .build());

    final Setting<ChestMode> chestMode = sgMover.add(new EnumSetting.Builder<ChestMode>()
        .name("待搬运方式")
        .description("自动搜索=扫周围箱子；单箱子=只搬目标箱；区域框选=搬框内全部。")
        .defaultValue(ChestMode.SINGLE)
        .visible(() -> isDualMover())
        .build());

    final Setting<Boolean> secMoverPos = section(sgMover, "坐标", () -> isDualMover());

    final Setting<BlockPos> storeChest = sgMover.add(new FoCrosshairPosSetting.Builder()
        .name("存储箱位置")
        .description("卸货用的箱子，卸完自杀回重生点。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> isDualMover())
        .build());

    final Setting<BlockPos> pearlChest = sgMover.add(new FoCrosshairPosSetting.Builder()
        .name("珍珠箱位置")
        .description("取珍珠的箱子，投完把多余珍珠还回去。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> isDualMover())
        .build());

    final Setting<BlockPos> trapdoor = sgMover.add(new FoCrosshairPosSetting.Builder()
        .name("搬运活板门位置")
        .description("珍珠房活板门，正下方 1 格必须是水。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> isDualMover())
        .build());

    final Setting<BlockPos> targetChest = sgMover.add(new FoCrosshairPosSetting.Builder()
        .name("目标箱子位置")
        .description("「单箱子」模式要搬的那个箱子。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> isDualMover() && chestMode.get() == ChestMode.SINGLE)
        .build());

    final Setting<BlockPos> pos1 = sgMover.add(new FoCrosshairPosSetting.Builder()
        .name("框选位置1")
        .description("「区域框选」模式长方体的一角。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> isDualMover() && chestMode.get() == ChestMode.RANGE)
        .build());

    final Setting<BlockPos> pos2 = sgMover.add(new FoCrosshairPosSetting.Builder()
        .name("框选位置2")
        .description("「区域框选」模式长方体的另一角。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> isDualMover() && chestMode.get() == ChestMode.RANGE)
        .build());

    final Setting<Boolean> secMoverParam = section(sgMover, "参数", this::isDualMover);

    final Setting<Integer> clickDelay = sgMover.add(new IntSetting.Builder()
        .name("箱子点击延迟")
        .description("槽位点击间隔（tick）。发包太快会被踢，默认 1。")
        .defaultValue(1)
        .min(0)
        .sliderMax(10)
        .visible(() -> (isDualMover() && showAdvanced.get()))
        .build());

    final Setting<Integer> searchDistance = sgMover.add(new IntSetting.Builder()
        .name("箱子搜索距离")
        .description("「自动搜索」的扫描半径（格），重生点必须在范围内。")
        .defaultValue(10)
        .min(1)
        .sliderMax(20)
        .visible(() -> (isDualMover() && showAdvanced.get()) || mode.get() == Mode.TRIO)
        .build());

    final Setting<Integer> dualZoneRadius = sgMover.add(new IntSetting.Builder()
        .name("存储区判定半径")
        .description("判断「在待搬运箱区还是存储区」，只用于自动搜索（格）。")
        .defaultValue(32)
        .min(8)
        .sliderMax(128)
        .visible(() -> (isDualMover() && showAdvanced.get()) && chestMode.get() == ChestMode.AUTO)
        .build());

    final Setting<Boolean> onlyShulker = sgMover.add(new BoolSetting.Builder()
        .name("只拿潜影盒")
        .description("只搬潜影盒，其他物品不碰。")
        .defaultValue(false)
        .visible(() -> isDualMover() || mode.get() == Mode.TRIO)
        .build());

    final Setting<Boolean> ignoreSingleChest = sgMover.add(new BoolSetting.Builder()
        .name("忽略单个箱子")
        .description("「自动搜索」只搬双箱，跳过单箱。")
        .defaultValue(true)
        .visible(() -> isDualMover() && chestMode.get() == ChestMode.AUTO)
        .build());

    final Setting<Boolean> waitForFill = sgMover.add(new BoolSetting.Builder()
        .name("等待箱子填充")
        .description("「单箱子」拿空后原地等它补满，不换箱。")
        .defaultValue(true)
        .visible(() -> (isDualMover() && chestMode.get() == ChestMode.SINGLE)
            || (mode.get() == Mode.TRIO && isMoverRole() && this.sourceChestMode.get() == ChestMode.SINGLE))
        .build());

    final Setting<Integer> waitTimeout = sgMover.add(new IntSetting.Builder()
        .name("等待超时")
        .description("等补满的最长秒数，超时按搬空处理。")
        .defaultValue(30)
        .min(1)
        .sliderMax(60)
        .visible(() -> (((isDualMover() && showAdvanced.get()) && chestMode.get() == ChestMode.SINGLE)
            || (mode.get() == Mode.TRIO && isMoverRole() && this.sourceChestMode.get() == ChestMode.SINGLE))
            && waitForFill.get())
        .build());

    final Setting<Boolean> closeWhenFull = sgMover.add(new BoolSetting.Builder()
        .name("箱子满自动关闭")
        .description("存储箱满了自动关模块；关掉则原地等待。")
        .defaultValue(true)
        .visible(() -> isDualMover() || mode.get() == Mode.TRIO)
        .build());

    final Setting<Boolean> secMoverRisk = section(sgMover, "危险", () -> isDualMover());

    final Setting<SuicideMode> suicideMode = sgMover.add(new EnumSetting.Builder<SuicideMode>()
        .name("自杀方式")
        .description("指令=发自杀指令；岩浆=找附近岩浆跳进去。")
        .defaultValue(SuicideMode.COMMAND)
        .visible(() -> isDualMover())
        .build());

    final Setting<String> suicideCommand = sgMover.add(new StringSetting.Builder()
        .name("自杀指令")
        .description("自杀用的服务器指令，带不带 / 都行。")
        .defaultValue("/suicide --confirm")
        .visible(() -> (isDualMover() && showAdvanced.get()) && suicideMode.get() == SuicideMode.COMMAND)
        .build());

    /**
     * 自杀延时（V6.7p14：改成「确认腔室珍珠之后」的固定等待，不再是一个可关的开关）。
     *
     * <p>为什么下限锁死 600 tick：3C3U 服务端对滞留珍珠的同步有延迟，投完立刻死会让
     * 那颗珍珠消失 —— 下一趟就没有回程票，整条循环断掉。用户实机口径：必须 ≥600 tick。
     */
    final Setting<Integer> suicideDelay = sgMover.add(new IntSetting.Builder()
        .name("自杀延时")
        .description("确认腔室有珍珠后再等多少 tick 才自杀（1200 tick = 60 秒）。设小了珍珠会消失。")
        .defaultValue(1200)
        .min(0)
        .sliderMax(2000)
        .visible(() -> (isDualMover() && showAdvanced.get()))
        .build());

    final Setting<Integer> teleportWaitTimeout = sgMover.add(new IntSetting.Builder()
        .name("等待被拉超时")
        .description("发出「拉我N」后多久没被拉走就重发（100 tick = 5 秒，最多 3 次）。")
        .defaultValue(100)
        .min(40)
        .sliderMax(400)
        .visible(() -> (isDualMover() && showAdvanced.get()))
        .build());

    final Setting<Integer> lavaRadius = sgMover.add(new IntSetting.Builder()
        .name("岩浆搜索半径")
        .description("找岩浆的最大半径（格）。")
        .defaultValue(100)
        .min(10)
        .sliderMin(10)
        .sliderMax(100)
        .visible(() -> (isDualMover() && showAdvanced.get()) && suicideMode.get() == SuicideMode.LAVA)
        .build());

    // ---------- 拉珍珠（双号 / 三号 2、3 号端） ----------

    final Setting<Boolean> secPearlPoint = section(sgPearl, "珍珠点录入", this::isPullerRole);

    final Setting<java.util.Map<String, String>> pearlPoints = sgPearl.add(new StringMapSetting.Builder()
        .name("珍珠点")
        .description("玩家 ID 与活板门坐标。告示牌会自动记录，右键录入后再改名。")
        .defaultValue(new LinkedHashMap<>())
        .build());
    final Setting<Boolean> setupMode = sgPearl.add(new BoolSetting.Builder()
        .name("添加珍珠点模式")
        .description("开启后右键活板门记一个珍珠点，记得回来改成玩家 ID。")
        .defaultValue(false)
        .visible(this::isPullerRole)
        .build());
    final Setting<Boolean> searchSigns = sgPearl.add(new BoolSetting.Builder()
        .name("智能识别告示牌")
        .description("没记录时扫附近告示牌，写着该玩家名字的牌子正下方就是珍珠点。")
        .defaultValue(true)
        .visible(this::isPullerRole)
        .build());
    final Setting<Integer> signRadius = sgPearl.add(new IntSetting.Builder()
        .name("搜索告示牌半径")
        .description("扫描告示牌的水平半径（格）。")
        .defaultValue(64)
        .min(8)
        .sliderMin(8)
        .sliderMax(128)
        .visible(() -> isPullerRole() && showAdvanced.get() && searchSigns.get())
        .build());
    final Setting<Boolean> secPearlGate = section(sgPearl, "请求准入", this::isPullerRole);

    final Setting<String> keyword = sgPearl.add(new StringSetting.Builder()
        .name("拉我关键字")
        .description("收到以它开头的私信才去拉，「拉我3」这种带数字也认。")
        .defaultValue("拉我")
        .visible(this::isPullerRole)
        .build());
    final Setting<List<String>> pullWhitelist = sgPearl.add(new StringListSetting.Builder()
        .name("拉珍珠白名单")
        .description("只接受这些玩家的请求。双号必填，留空等于谁都不拉。")
        .defaultValue(new ArrayList<>())
        .visible(this::isPullerRole)
        .build());
    final Setting<Integer> pullCooldown = sgPearl.add(new IntSetting.Builder()
        .name("拉珍珠冷却")
        .description("拉完一次至少隔多久才接下一次请求（40 tick = 2 秒）。")
        .defaultValue(40)
        .min(0)
        .sliderMax(400)
        .visible(() -> isPullerRole() && showAdvanced.get())
        .build());
    final Setting<Boolean> distanceCheck = sgPearl.add(new BoolSetting.Builder()
        .name("太远的不拉")
        .description("离珍珠点太远时拒绝请求，并私信告诉对方。")
        .defaultValue(true)
        .visible(this::isPullerRole)
        .build());
    final Setting<Integer> maxDistance = sgPearl.add(new IntSetting.Builder()
        .name("最大距离")
        .description("允许拉珍珠的最大距离（格）。")
        .defaultValue(120)
        .min(10)
        .sliderMin(10)
        .sliderMax(300)
        .visible(() -> isPullerRole() && showAdvanced.get() && distanceCheck.get())
        .build());
    final Setting<Boolean> secPearlWalk = section(sgPearl, "赶路", this::isPullerRole);

    final Setting<Integer> pathTimeout = sgPearl.add(new IntSetting.Builder()
        .name("赶路超时")
        .description("去珍珠点最多走多久（200 tick = 10 秒），超时放弃。")
        .defaultValue(200)
        .min(20)
        .sliderMin(20)
        .sliderMax(2000)
        .visible(() -> isPullerRole() && showAdvanced.get())
        .build());
    final Setting<Boolean> pullerNoDig = sgPearl.add(new BoolSetting.Builder()
        .name("赶路不挖掘")
        .description("赶路时禁止寻路破坏方块。默认开；路线本来要挖一段才关。")
        .defaultValue(true)
        .visible(this::isPullerRole)
        .build());
    final Setting<Boolean> returnToStart = sgPearl.add(new BoolSetting.Builder()
        .name("使用后返回出发点")
        .description("拉完自动走回开始时的位置。")
        .defaultValue(true)
        .visible(this::isPullerRole)
        .build());
    final Setting<Boolean> secPearlAdvanced = section(sgPearl, "高级", () -> isPullerRole() && showAdvanced.get());

    final Setting<Boolean> customRegex = sgPearl.add(new BoolSetting.Builder()
        .name("自定义私聊正则")
        .description("服务器私信格式不一样时打开，自己填正则。")
        .defaultValue(false)
        .visible(this::isPullerRole)
        .build());
    final Setting<String> regex = sgPearl.add(new StringSetting.Builder()
        .name("私聊正则")
        .description("两个捕获组：第 1 组发送者，第 2 组内容。不改就别动。")
        .defaultValue(PeerMessageLogic.DEFAULT_REGEX)
        .visible(() -> isPullerRole() && customRegex.get())
        .build());
    // ---------- 三号模式 ----------

    final Setting<Boolean> secTrioRole = section(sgTrio, "角色", () -> mode.get() == Mode.TRIO);

    final Setting<Boolean> onlyMover = sgTrio.add(new BoolSetting.Builder()
        .name("只开1号搬运端")
        .description("2/3 号交给 ZenithProxy，本号固定当 1 号。")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.TRIO)
        .build());

    final Setting<Boolean> roleMover = sgTrio.add(new BoolSetting.Builder()
        .name("1号搬运端")
        .description("在两区往返搬货、不自杀。三个角色只能选一个。")
        .defaultValue(true)
        .visible(() -> mode.get() == Mode.TRIO && !onlyMover.get())
        .onChanged(v -> {
            if (v) onRoleChanged(0);
        })
        .build());

    final Setting<Boolean> roleSource = sgTrio.add(new BoolSetting.Builder()
        .name("2号待搬运箱端")
        .description("守在待搬运箱区珍珠房，收到「拉我N」就点活板门。")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.TRIO && !onlyMover.get())
        .onChanged(v -> {
            if (v) onRoleChanged(1);
        })
        .build());

    final Setting<Boolean> roleStore = sgTrio.add(new BoolSetting.Builder()
        .name("3号存储箱端")
        .description("守在存储箱区珍珠房，收到「拉我N」就点活板门。")
        .defaultValue(false)
        .visible(() -> mode.get() == Mode.TRIO && !onlyMover.get())
        .onChanged(v -> {
            if (v) onRoleChanged(2);
        })
        .build());

    final Setting<Boolean> secTrioPeer = section(sgTrio, "配对", () -> mode.get() == Mode.TRIO);

    final Setting<String> peerSource = sgTrio.add(new StringSetting.Builder()
        .name("2号ID（待搬运箱端）")
        .description("2 号 ID，1 号要回待搬运箱区时发给他。")
        .defaultValue("")
        .visible(() -> mode.get() == Mode.TRIO)
        .build());

    final Setting<String> peerStore = sgTrio.add(new StringSetting.Builder()
        .name("3号ID（存储箱端）")
        .description("3 号 ID，1 号要去卸货时发给他。")
        .defaultValue("")
        .visible(() -> mode.get() == Mode.TRIO)
        .build());

    final Setting<String> peerMover = sgTrio.add(new StringSetting.Builder()
        .name("1号ID（搬运端）")
        .description("只响应这个 ID 的请求，其他人一律不理。")
        .defaultValue("")
        .visible(() -> mode.get() == Mode.TRIO && !onlyMover.get() && (roleSource.get() || roleStore.get()))
        .build());

    final Setting<Boolean> secTrioPos = section(sgTrio, "坐标", () -> mode.get() == Mode.TRIO && isMoverRole());

    final Setting<ChestMode> sourceChestMode = sgTrio.add(new EnumSetting.Builder<ChestMode>()
        .name("待搬运方式")
        .description("待搬运箱区的检索方式（三号模式专用）。")
        .defaultValue(ChestMode.AUTO)
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<BlockPos> sourceTarget = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("待搬运箱位置")
        .description("待搬运箱区的基准坐标，用于判区与单箱模式。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<BlockPos> sourcePos1 = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("待搬运框选位置1")
        .description("区域框选的一角。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole() && sourceChestMode.get() == ChestMode.RANGE)
        .build());

    final Setting<BlockPos> sourcePos2 = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("待搬运框选位置2")
        .description("区域框选的另一角。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole() && sourceChestMode.get() == ChestMode.RANGE)
        .build());

    final Setting<BlockPos> sourceTrapdoor = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("待搬运箱区活板门")
        .description("待搬运箱区活板门，1 号每趟往水柱投一颗珍珠。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<BlockPos> trioStoreChest = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("存储箱位置")
        .description("卸货的箱子（三号模式）。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<BlockPos> storeTrapdoor = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("存储箱区活板门")
        .description("存储箱区活板门，1 号每趟往水柱投一颗珍珠。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<BlockPos> sourcePearlChest = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("待搬运箱区珍珠箱")
        .description("2 号点的珍珠箱。0,0,0 = 用下面的通用珍珠箱。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<BlockPos> storePearlChest = sgTrio.add(new FoCrosshairPosSetting.Builder()
        .name("存储箱区珍珠箱")
        .description("3 号点的珍珠箱。0,0,0 = 用下面的通用珍珠箱。")
        .defaultValue(new BlockPos(0, 0, 0))
        .visible(() -> mode.get() == Mode.TRIO && isMoverRole())
        .build());

    final Setting<Boolean> secTrioParam = section(sgTrio, "参数", () -> mode.get() == Mode.TRIO && isMoverRole());

    final Setting<Integer> restockThreshold = sgTrio.add(new IntSetting.Builder()
        .name("补货阈值")
        .description("手上珍珠少于这个数就去补。")
        .defaultValue(4)
        .min(1)
        .sliderMax(16)
        .visible(() -> mode.get() == Mode.TRIO && (isMoverRole() && showAdvanced.get()))
        .build());

    final Setting<Integer> restockTarget = sgTrio.add(new IntSetting.Builder()
        .name("补货目标")
        .description("精确补到这个数，一颗一颗补。")
        .defaultValue(16)
        .min(1)
        .sliderMax(16)
        .visible(() -> mode.get() == Mode.TRIO && (isMoverRole() && showAdvanced.get()))
        .build());

    final Setting<Integer> startMaxDistance = sgTrio.add(new IntSetting.Builder()
        .name("启动最远距离")
        .description("开模块时离最近区超过这个数就报警暂停（格）。")
        .defaultValue(64)
        .min(16)
        .max(512)
        .sliderMax(256)
        .visible(() -> mode.get() == Mode.TRIO && (isMoverRole() && showAdvanced.get()))
        .build());


/** 扫描初始化（设置页按钮回调，实现在 StashMover）。 */
abstract void scanInit();

/** 扫描结果摘要（设置页按钮下方显示）。 */
abstract String initStatus();

/** 三号模式角色互斥：开一个自动关掉另外两个（0=1号 1=2号 2=3号）。 */
void onRoleChanged(int which) {
    if (which != 0 && roleMover != null) roleMover.set(false);
    if (which != 1 && roleSource != null) roleSource.set(false);
    if (which != 2 && roleStore != null) roleStore.set(false);
}

boolean isDual() {
    return mode.get() == Mode.MOVER;
}

boolean isDualMover() {
    return isDual() && dualRole.get() == DualRole.MOVER_END;
}

boolean isDualPuller() {
    return isDual() && dualRole.get() == DualRole.PEARL_END;
}

boolean isTrio() {
    return mode.get() == Mode.TRIO;
}

boolean isMoverRole() {
    if (isDual()) return dualRole.get() == DualRole.MOVER_END;
    if (isTrio()) return onlyMover.get() || roleMover.get();
    return false;
}

boolean isTrioMover() {
    return isTrio() && isMoverRole();
}

boolean isPullerRole() {
    if (isDual()) return dualRole.get() == DualRole.PEARL_END;
    return isTrio() && !onlyMover.get() && (roleSource.get() || roleStore.get());
}
}
