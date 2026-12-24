package com.fo.addon.modules;

import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.Debug;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoodType;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.NearestBoxLogic;
import com.fo.addon.utils.NukerMoveLogic;
import com.fo.addon.utils.NukerSphericalLogic;
import com.fo.addon.utils.OpenBoxRetryLogic;
import com.fo.addon.utils.StandSpotLogic;
import com.fo.addon.utils.StoreOpenLogic;
import com.fo.addon.utils.StoreSlotLogic;
import com.fo.addon.utils.SupplyFingerprintLogic;
import meteordevelopment.meteorclient.events.entity.player.BlockBreakingCooldownEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.pathing.BaritoneUtils;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.Utils;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public abstract class AutoMineSandConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected AutoMineSandConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

SettingGroup sgGeneral = settings.getDefaultGroup();
SettingGroup sgSupply = settings.createGroup("FO补给盒");
SettingGroup sgStore = settings.createGroup("存沙");

Setting<Integer> searchRadius = sgGeneral.add(new IntSetting.Builder()
    .name("搜索半径").description("搜索沙子/潜影盒的半径")
    .defaultValue(32).min(4).max(200).sliderMin(8).sliderMax(64).build());

Setting<Boolean> autoKillAura = sgGeneral.add(new BoolSetting.Builder()
    .name("联动杀戮光环")
    .description("开启自动挖沙时同步开启 FO 杀戮光环，关闭时同步关闭（成对联动）")
    .defaultValue(true)
    .build());

Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
    .name("操作延迟").description("状态机 tick 间隔")
    .defaultValue(5).min(0).max(40).sliderMin(0).sliderMax(20).build());

Setting<Boolean> nukerMode = sgGeneral.add(new BoolSetting.Builder()
    .name("核爆挖掘(Nuker)").description("开启后范围极速挖沙，关闭则用 Baritone 寻路挖")
    .defaultValue(false).build());

Setting<Integer> nukerRange = sgGeneral.add(new IntSetting.Builder()
    .name("核爆范围").description("Nuker 模式下最大挖掘半径")
    .defaultValue(4).min(1).max(6).sliderMin(1).sliderMax(6).build());

Setting<Integer> nukerMaxInstaMine = sgGeneral.add(new IntSetting.Builder()
    .name("核爆发包上限").description("每 tick 最多连续发包次数（默认 30，防服务器踢出）")
    .defaultValue(30).min(1).max(60).sliderMin(1).sliderMax(60).build());

Setting<Integer> nukerMinDy = sgGeneral.add(new IntSetting.Builder()
    .name("核爆纵向下限").description("Nuker 模式下相对玩家脚下可挖的最低层数")
    .defaultValue(-6).min(-6).max(6).sliderMin(-6).sliderMax(6).build());

Setting<Integer> nukerMaxDy = sgGeneral.add(new IntSetting.Builder()
    .name("核爆纵向上限").description("Nuker 模式下相对玩家脚下可挖的最高层数")
    .defaultValue(6).min(-6).max(6).sliderMin(-6).sliderMax(6).build());

Setting<Boolean> nukerRotate = sgGeneral.add(new BoolSetting.Builder()
    .name("核爆自动转头").description("Nuker 模式下自动转头看向目标方块（默认不转头，更防踢）")
    .defaultValue(false).build());

Setting<String> supplyBoxName = sgSupply.add(new StringSetting.Builder()
    .name("补给盒关键词").description("潜影盒命名包含此关键词即识别为 FO 补给盒")
    .defaultValue("FO补给").build());

Setting<Integer> shovelMinDurability = sgSupply.add(new IntSetting.Builder()
    .name("铲子最低耐久").description("耐久低于此值自动换新铲")
    .defaultValue(10).min(1).max(100).sliderMin(1).sliderMax(100).build());

Setting<FoodType> foodType = sgSupply.add(new EnumSetting.Builder<FoodType>()
    .name("补给食物种类").description("背包该食物为 0 时从补给盒补一整组（64 个）；四选一")
    .defaultValue(FoodType.GOLDEN_CARROT).build());

Setting<Integer> totemTarget = sgSupply.add(new IntSetting.Builder()
    .name("图腾目标数量").description("从补给盒补到多少个")
    .defaultValue(3).min(1).max(10).sliderMin(1).sliderMax(10).build());

Setting<Boolean> autoStore = sgStore.add(new BoolSetting.Builder()
    .name("自动存沙").description("背包满自动存到附近潜影盒")
    .defaultValue(true).build());

Setting<Integer> storeEmptySlots = sgStore.add(new IntSetting.Builder()
    .name("背包空槽阈值").description("空槽位少于此值触发存沙")
    .defaultValue(2).min(0).max(9).sliderMin(0).sliderMax(9).build());

Setting<SettingColor> supplyBoxColor = sgStore.add(new ColorSetting.Builder()
    .name("补给盒高亮颜色").description("FO补给盒的高亮框颜色")
    .defaultValue(new SettingColor(0, 255, 0, 77)).build());

Setting<SettingColor> storeBoxColor = sgStore.add(new ColorSetting.Builder()
    .name("存沙盒高亮颜色").description("存沙潜影盒的高亮框颜色")
    .defaultValue(new SettingColor(255, 255, 0, 77)).build());

Setting<Boolean> highlightBoxes = sgStore.add(new BoolSetting.Builder()
    .name("高亮潜影盒").description("在世界中高亮补给盒和存沙盒")
    .defaultValue(true).build());

enum State { MINING, INIT_SCAN, GOING_SUPPLY, OPEN_SUPPLY, GOING_STORE, OPEN_STORE }

/** V4.23: 补给流程任务类型——一次补给流程只做一件事（铲子/食物/图腾），补完关盒回挖矿 */
enum SupplyJob { NONE, SHOVEL, FOOD, TOTEM }

State state = State.MINING;
int tickTimer = 0;
int shulkerWaitTimer = 0;
boolean waitingShulkerOpen = false;
boolean justClosed = false;  // V4.17: INIT_SCAN 关屏后只等1tick就推进，不固定等5tick
BlockPos initScanStand = null;    // V4.17: 当前盒子"面前"站立点缓存（每盒只算一次）
BlockPos initScanStandBox = null; // V4.17: 站立点缓存对应的盒子
int openFailCount = 0;         // INIT_SCAN 连续打不开盒子的次数
BlockPos storeBoxPos = null;
Set<BlockPos> fullStoreBoxes = new HashSet<>();
BlockPos nukerTarget = null;   // Nuker 当前挖掘目标（SlimefunHelper lastMinePos）
java.util.List<int[]> nukerOffsets = null; // 球型范围相对坐标（按距离升序，懒生成）
double nukerOffsetsRange = -1; // 上次生成偏移表用的半径
int storeTickCounter = 0;     // 存沙等服务器同步 tick
int storeStuckSlot = -1;       // 上次 shift 点击的沙槽(界面槽位)
int storeStuckTicks = 0;      // 卡住检测计数
int supplyStuckSlot = -1;      // 补给时上次点的槽位
BlockPos supplyBoxPos = null;  // 缓存补给盒位置
BlockPos storeGoal = null;     // V4.16: 存沙寻路目标（盒子旁站立点，带 Y）
boolean storeGoalIgnoreY = false; // V4.16: 站立点找不到（盒子浮空）退化为 GoalXZ
BlockPos supplyGoal = null;    // V4.16: 补给寻路目标（盒子旁站立点，带 Y）
boolean supplyGoalIgnoreY = false; // V4.16: 同上退化标志
java.util.List<BlockPos> initScanBoxes = new java.util.ArrayList<>(); // 待扫描的盒子
int initScanIndex = 0;         // 扫描到第几个
Set<BlockPos> nameSyncedBoxes = new HashSet<>();  // INIT_SCAN 成功打开过（数据已同步）的盒子
Set<BlockPos> unopenableBoxes = new HashSet<>();  // 存沙/补给时反复打不开被放弃的盒子
int openRetryCount = 0;        // 当前盒子连续开盒失败次数（StoreOpenLogic 用）
Set<BlockPos> supplyLikeBoxes = new HashSet<>(); // V4.23: 内容指纹候选（盒内含钻石/合金铲，名字丢失兜底）
SupplyJob supplyJob = SupplyJob.NONE; // V4.23: 本次补给流程任务（一次只做一件事）
int supplyPhase = 0;            // V4.25: 补铲子流程阶段（0=未开始 1=已放旧铲 2=已拿新铲）
int supplyWaitTick = 0;         // V4.26: 补给回写等待超时计数（防切主手失败时无限等待卡死）

static final List<Item> SHOVELS = Arrays.asList(
    Items.NETHERITE_SHOVEL, Items.DIAMOND_SHOVEL, Items.IRON_SHOVEL,
    Items.STONE_SHOVEL, Items.WOODEN_SHOVEL
);
}
