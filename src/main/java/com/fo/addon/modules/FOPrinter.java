package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.printer.LitematicaBridge;
import com.fo.addon.printer.PrinterActions;
import com.fo.addon.printer.PrinterCache;
import com.fo.addon.printer.PrinterLogic;
import com.fo.addon.printer.PrinterOptions.PlaceMode;
import com.fo.addon.printer.PrinterOptions.PointMode;
import com.fo.addon.printer.PrinterOptions.SneakMode;
import com.fo.addon.printer.PrinterOptions.SwingMode;
import com.fo.addon.printer.PrinterPlacement;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * FO 投影打印机 —— 照搬 GGBOY Printer（MC 1.21.4）到 1.21.11 / Meteor。
 *
 * <p>读 Litematica 当前投影，在玩家身边按投影自动切物品、按朝向放置缺失方块。
 * 默认值全部照 GGBOY；保留 GGBOY 每 tick 数量循环原行为（设 1 实际最多成功 2 块，疑似作者有意）；
 * 只修复半砖缓存永不过期（cacheDelay 不生效）的 bug。
 */
public class FOPrinter extends Module {
    private static final List<ScreenHandlerType<?>> BLOCKED_SCREENS = List.of(
        ScreenHandlerType.GENERIC_9X1, ScreenHandlerType.GENERIC_9X2, ScreenHandlerType.GENERIC_9X3,
        ScreenHandlerType.GENERIC_9X4, ScreenHandlerType.GENERIC_9X5, ScreenHandlerType.GENERIC_9X6,
        ScreenHandlerType.GENERIC_3X3, ScreenHandlerType.CRAFTER_3X3, ScreenHandlerType.ANVIL,
        ScreenHandlerType.BEACON, ScreenHandlerType.BLAST_FURNACE, ScreenHandlerType.BREWING_STAND,
        ScreenHandlerType.CRAFTING, ScreenHandlerType.ENCHANTMENT, ScreenHandlerType.FURNACE,
        ScreenHandlerType.GRINDSTONE, ScreenHandlerType.HOPPER, ScreenHandlerType.LECTERN,
        ScreenHandlerType.LOOM, ScreenHandlerType.SHULKER_BOX, ScreenHandlerType.SMITHING,
        ScreenHandlerType.SMOKER, ScreenHandlerType.CARTOGRAPHY_TABLE, ScreenHandlerType.STONECUTTER
    );

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("渲染");
    private final SettingGroup sgCompat = settings.createGroup("放置兼容");

    // ====== 通用（默认值照 GGBOY Printer） ======
    private final Setting<PlaceMode> placeMode = sgGeneral.add(new EnumSetting.Builder<PlaceMode>()
        .name("放置模式")
        .description("严格按几何可见面判断；常规额外做射线和实体阻挡检查。")
        .defaultValue(PlaceMode.STRICT)
        .build());

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("范围")
        .description("以玩家眼睛为中心搜索缺失方块的半径（格）。")
        .defaultValue(4.0)
        .min(1.0).max(6.0).sliderRange(1.0, 6.0)
        .build());

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
        .name("延迟")
        .description("每次扫描放置前额外等待的 tick 数，0 为每 tick 执行。")
        .defaultValue(0)
        .min(0).max(10).sliderRange(0, 10)
        .build());

    private final Setting<Integer> placeNums = sgGeneral.add(new IntSetting.Builder()
        .name("每 tick 放置方块数量")
        .description("每个执行周期最多成功放置的数量，行为照 GGBOY。")
        .defaultValue(1)
        .min(1).max(6).sliderRange(1, 6)
        .build());

    private final Setting<Boolean> onlyBottom = sgGeneral.add(new BoolSetting.Builder()
        .name("只在脚下一层放")
        .description("只放 Y 坐标等于玩家脚下 -1 的那一层。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> cache = sgGeneral.add(new BoolSetting.Builder()
        .name("缓存")
        .description("开启后半砖位置在缓存延迟内不重复检测。")
        .defaultValue(false)
        .build());

    private final Setting<Integer> cacheDelay = sgGeneral.add(new IntSetting.Builder()
        .name("缓存延迟")
        .description("半砖缓存保留的 tick 数，到期后重新检测。")
        .defaultValue(1)
        .min(1).max(10).sliderRange(1, 10)
        .build());

    // ====== 渲染（默认值照 GGBOY Printer） ======
    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("渲染")
        .description("把本轮找到的待放位置用方框标出来。")
        .defaultValue(false)
        .build());

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("侧面颜色")
        .description("渲染方块的侧面填充颜色。")
        .defaultValue(new SettingColor(130, 202, 255))
        .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("线条颜色")
        .description("渲染方块的边框线条颜色。")
        .defaultValue(new SettingColor(130, 202, 255))
        .build());

    // ====== 放置兼容（GGBOY AntiCheat 中打印实际用到的项，默认值照它） ======
    private final Setting<PointMode> placePoint = sgCompat.add(new EnumSetting.Builder<PointMode>()
        .name("放置点")
        .description("点击方块中心，还是离眼睛最近的面上点。")
        .defaultValue(PointMode.CENTER)
        .build());

    private final Setting<Double> upPoint = sgCompat.add(new DoubleSetting.Builder()
        .name("上点击点高度")
        .description("放置上半砖/上半楼梯时点击点的高度。")
        .defaultValue(0.5)
        .min(0.5).max(0.9).sliderRange(0.5, 0.9)
        .build());

    private final Setting<SwingMode> placeSwing = sgCompat.add(new EnumSetting.Builder<SwingMode>()
        .name("放置挥手")
        .description("放置成功后客户端/服务端挥手方式。")
        .defaultValue(SwingMode.NONE)
        .build());

    private final Setting<Boolean> packetPlace = sgCompat.add(new BoolSetting.Builder()
        .name("发包放置")
        .description("用带序列号的交互包直接放置，不走原版交互。")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> forceFull = sgCompat.add(new BoolSetting.Builder()
        .name("强制满点击点")
        .description("放置后逐 tick 补发完整移动包，照 GGBOY 的强制满点击点。")
        .defaultValue(false)
        .build());

    private final Setting<Integer> forceTime = sgCompat.add(new IntSetting.Builder()
        .name("强制满点击点持续")
        .description("强制补发完整移动包的时长（秒，内部换算成 tick）。")
        .defaultValue(0)
        .min(0).max(10).sliderRange(0, 10)
        .visible(forceFull::get)
        .build());

    private final Setting<Boolean> grimV3 = sgCompat.add(new BoolSetting.Builder()
        .name("GrimV3")
        .description("对箱子等可交互方块跨 tick 保持潜行状态后再放置。")
        .defaultValue(false)
        .build());

    private final Setting<SneakMode> sneakPlace = sgCompat.add(new EnumSetting.Builder<SneakMode>()
        .name("潜行方式")
        .description("可交互方块前如何潜行：发输入包、真按下潜行键或不处理。")
        .defaultValue(SneakMode.PACKET)
        .visible(grimV3::get)
        .build());

    private final Setting<Integer> sneakTick = sgCompat.add(new IntSetting.Builder()
        .name("下蹲 tick 数")
        .description("GrimV3 潜行状态保持的 tick 数，照 GGBOY sneakTick。")
        .defaultValue(1)
        .min(0).max(20).sliderRange(0, 20)
        .visible(grimV3::get)
        .build());

    private final Setting<Boolean> noPlaceScreen = sgCompat.add(new BoolSetting.Builder()
        .name("放置时不打开窗口")
        .description("最近一次放置后，服务端打开的容器界面会被自动关闭。")
        .defaultValue(true)
        .build());

    private final Setting<Double> noOpenTime = sgCompat.add(new DoubleSetting.Builder()
        .name("关闭窗口时间")
        .description("放置后多少秒内自动关闭误开的容器界面。")
        .defaultValue(5.0)
        .min(0.0).max(20.0).sliderRange(0.0, 20.0)
        .visible(noPlaceScreen::get)
        .build());

    // ====== 运行时状态 ======
    private final PrinterCache slabCache = new PrinterCache();
    private final PrinterPlacement placement = new PrinterPlacement();
    private final PrinterActions actions = new PrinterActions(placement);
    private final List<BlockPos> positions = new ArrayList<>();
    private final Map<BlockPos, BlockState> states = new HashMap<>();

    private int placeDelayTicks;
    private long tickCounter;

    public FOPrinter() {
        super(AddonTemplate.CATEGORY, "FO 投影打印机",
            "照 Litematica 投影自动切物品并按朝向放置缺失方块，复刻 GGBOY 打印机。");
    }

    @Override
    public void onActivate() {
        placeDelayTicks = 0;
        tickCounter = 0;
        positions.clear();
        states.clear();
        slabCache.clear();
        placement.reset();
        if (!LitematicaBridge.isAvailable()) {
            error(LitematicaBridge.lastError());
            toggle();
        }
    }

    @Override
    public void onDeactivate() {
        positions.clear();
        states.clear();
        slabCache.clear();
        placement.reset();
        placeDelayTicks = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;
        tickCounter++;

        placement.configure(placePoint.get(), upPoint.get(), placeSwing.get(),
            packetPlace.get(), forceFull.get(), forceTime.get(),
            grimV3.get(), sneakPlace.get(), sneakTick.get());
        placement.tick(tickCounter);

        if (!LitematicaBridge.isAvailable()) {
            error(LitematicaBridge.lastError());
            toggle();
            return;
        }
        World schematicWorld = LitematicaBridge.getSchematicWorld();
        if (schematicWorld == null) return;

        // 延迟逻辑照 GGBOY：placeDelayTicks < delay 时自增跳过，到点归零执行
        if (placeDelayTicks < delay.get()) {
            placeDelayTicks++;
            return;
        }
        placeDelayTicks = 0;

        collectSchematicBlocks(schematicWorld);
        if (positions.isEmpty()) return;

        List<BlockPos> sorted = new ArrayList<>(positions);
        sorted.sort(Comparator.comparingDouble(pos -> pos.getSquaredDistance(mc.player.getEntityPos())));

        int limit = Math.min(placeNums.get(), sorted.size());
        int placed = 0;
        // 照 GGBOY 循环条件 i3 <= i（保留每 tick 多 1 块的原行为，疑似作者有意）
        for (int idx = 0; idx < sorted.size() && PrinterLogic.canPlaceMore(placed, limit); idx++) {
            BlockPos pos = sorted.get(idx);
            BlockState state = states.get(pos);
            if (state == null) continue;

            int slot = actions.findItemSlot(state.getBlock().asItem());
            if (slot == -1) continue;

            if (cache.get() && state.getBlock() instanceof SlabBlock) {
                slabCache.mark(pos, tickCounter);
            }
            if (actions.place(pos, state, slot)) {
                placed++;
            }
        }
    }

    private void collectSchematicBlocks(World schematicWorld) {
        positions.clear();
        states.clear();

        float radius = range.get().floatValue();
        List<BlockPos> blocks = getBlocksInRange(radius);
        int layerMax = LitematicaBridge.getLayerMax();
        boolean cacheOn = cache.get();
        int cacheTicks = cacheDelay.get();
        boolean legit = placeMode.get() == PlaceMode.LEGIT;

        for (BlockPos pos : blocks) {
            if (cacheOn && slabCache.shouldSkip(pos, tickCounter, cacheTicks)) continue;

            BlockState targetState = schematicWorld.getBlockState(pos);
            BlockState currentState = mc.world.getBlockState(pos);
            boolean canPlace = legit
                ? placement.canPlaceBlockHere(pos, radius, true)
                : placement.hasPlaceDirection(pos, true);

            if (canPlace
                && targetState.getBlock() != Blocks.AIR
                && targetState.getBlock() != currentState.getBlock()
                && pos.getY() <= layerMax
                && targetState.getBlock().asItem() != Items.AIR
                && actions.findItemSlot(targetState.getBlock().asItem()) != -1
                && (!onlyBottom.get() || pos.getY() == mc.player.getBlockY() - 1)
                && currentState.isReplaceable()
                && !positions.contains(pos)) {
                positions.add(pos);
                states.put(pos, targetState);
            }
        }
    }

    /** 照 GGBOY MiningUtils.getBlocksInRange：眼睛周围球体内的方块位置（含去重）。 */
    private List<BlockPos> getBlocksInRange(float radius) {
        Vec3d eye = mc.player.getEyePos();
        List<BlockPos> result = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (double x = eye.x - radius; x < eye.x + radius; x++) {
            for (double z = eye.z - radius; z < eye.z + radius; z++) {
                for (double y = eye.y - radius; y < eye.y + radius; y++) {
                    BlockPos pos = new BlockPos(MathHelper.floor(x), MathHelper.floor(y), MathHelper.floor(z));
                    if (!(pos.toCenterPos().distanceTo(eye) > radius) && seen.add(pos)) {
                        result.add(pos);
                    }
                }
            }
        }
        return result;
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!render.get() || positions.isEmpty()) return;
        for (BlockPos pos : positions) {
            event.renderer.box(pos, sideColor.get(), lineColor.get(), ShapeMode.Both, 0);
        }
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!noPlaceScreen.get()) return;
        if (!(event.packet instanceof OpenScreenS2CPacket packet)) return;
        long last = placement.getLastPlaceTimeMs();
        if (last < 0) return;
        if (System.currentTimeMillis() - last > (long) (noOpenTime.get() * 1000.0)) return;
        if (!BLOCKED_SCREENS.contains(packet.getScreenHandlerType())) return;

        event.cancel();
        if (mc.player != null && mc.player.networkHandler != null) {
            mc.player.networkHandler.sendPacket(new CloseHandledScreenC2SPacket(packet.getSyncId()));
        }
    }
}
