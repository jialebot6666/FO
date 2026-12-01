package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.ChorusPlantRule;
import com.fo.addon.utils.ChorusPrintLock;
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
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * FO 紫颂果农场打印机 —— 在末地石上自动补种紫颂花。
 *
 * <p>借鉴 Meteor Miku 的投影打印机（BestPrinter）的扫描思路，但改成「按位置锁」：
 * 紫颂花由随机刻决定什么时候长成植株，长成后那一格就不再是花，照投影补种会白白浪费花。
 * 所以每一格种成功后锁 3 分钟（可调），锁没到期一律跳过；到期后那格如果又空了才补。
 *
 * <p>不读投影：农场是自己搭的末地石平台，「下方末地石 + 上方可替换」本身就能把范围限定住。
 * 上方是水/流动水也种（水会被花顶掉），可用「水中也种」关掉。
 */
public class FOChorusFarmPrinter extends Module {

    /** 位置锁：key = 末地石那一格的 BlockPos.asLong()。 */
    private final ChorusPrintLock lock = new ChorusPrintLock();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgPlace = settings.createGroup("放置");
    private final SettingGroup sgDebug = settings.createGroup("调试");

    // ==================== 常规 ====================

    private final Setting<Double> cooldownMinutes = sgGeneral.add(new DoubleSetting.Builder()
        .name("冷却时间（分钟）")
        .description("同一格种过之后锁多久，锁没到期不会补种。")
        .defaultValue(3.0)
        .min(0.5)
        .sliderRange(0.5, 30)
        .build()
    );

    private final Setting<Double> range = sgGeneral.add(new DoubleSetting.Builder()
        .name("种植范围（手长）")
        .description("以玩家为中心，只在这个距离内找末地石种。")
        .defaultValue(2.0)
        .min(1)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Boolean> waterAllowed = sgGeneral.add(new BoolSetting.Builder()
        .name("水中也种")
        .description("末地石上方是水或流动水时也放花，水会被花顶掉。")
        .defaultValue(true)
        .build()
    );

    // ==================== 放置 ====================

    private final Setting<Integer> blocksPerRound = sgPlace.add(new IntSetting.Builder()
        .name("每次种植数量")
        .description("每一轮最多种几朵。")
        .defaultValue(1)
        .min(1)
        .sliderRange(1, 6)
        .build()
    );

    private final Setting<Integer> placeDelayTicks = sgPlace.add(new IntSetting.Builder()
        .name("种植间隔（tick）")
        .description("两朵之间至少隔几个 tick。")
        .defaultValue(2)
        .min(0)
        .sliderRange(0, 10)
        .build()
    );

    private final Setting<Integer> scanIntervalTicks = sgPlace.add(new IntSetting.Builder()
        .name("扫描间隔（tick）")
        .description("多久重新扫一遍附近的末地石。")
        .defaultValue(4)
        .min(1)
        .sliderRange(1, 20)
        .build()
    );

    private final Setting<Boolean> rotate = sgPlace.add(new BoolSetting.Builder()
        .name("视角转动")
        .description("种的时候把头转向方块；关掉只发服务端视角包。")
        .defaultValue(true)
        .build()
    );

    // ==================== 调试 ====================

    private final Setting<Boolean> renderLocked = sgDebug.add(new BoolSetting.Builder()
        .name("显示冷却位置")
        .description("把还在冷却的格子画上方框，方便看哪些在等。")
        .defaultValue(false)
        .build()
    );

    private final Setting<ShapeMode> shapeMode = sgDebug.add(new EnumSetting.Builder<ShapeMode>()
        .name("方框形状")
        .description("冷却方框画成线框、实心还是两者都画。")
        .defaultValue(ShapeMode.Lines)
        .build()
    );

    private final Setting<SettingColor> sideColor = sgDebug.add(new ColorSetting.Builder()
        .name("方框填充颜色")
        .description("冷却方框的填充色。")
        .defaultValue(new SettingColor(255, 200, 40, 40))
        .build()
    );

    private final Setting<SettingColor> lineColor = sgDebug.add(new ColorSetting.Builder()
        .name("方框线条颜色")
        .description("冷却方框的边框色。")
        .defaultValue(new SettingColor(255, 200, 40, 200))
        .build()
    );

    private final Setting<Boolean> debug = sgDebug.add(new BoolSetting.Builder()
        .name("调试信息")
        .description("在聊天栏打印每轮扫到几格、种了几朵。")
        .defaultValue(false)
        .build()
    );

    /** 点一下清空冷却表（用原生开关当按钮，点完自动弹回关）。 */
    private final Setting<Boolean> clearLock = sgDebug.add(new BoolSetting.Builder()
        .name("清空冷却表")
        .description("点一下立刻解锁全部位置，让它们可以重新种。")
        .defaultValue(false)
        .onChanged(value -> {
            if (!value) return;
            int count = lock.size();
            lock.clear();
            FOChorusFarmPrinter.this.clearLock.set(false);
            info("已清空冷却表：解锁 %d 个位置。", count);
        })
        .build()
    );

    // ==================== 运行时状态 ====================

    private int scanTimer;
    private int placeTimer;
    private long lastNoFlowerWarnMs;
    private int plantedTotal;

    public FOChorusFarmPrinter() {
        super(AddonTemplate.CATEGORY, "FO 紫颂果农场打印机",
            "自动在末地石上补种紫颂花，同一位置锁 3 分钟，水中也种。");
    }

    @Override
    public void onActivate() {
        scanTimer = 0;
        placeTimer = 0;
        lastNoFlowerWarnMs = 0L;
        plantedTotal = 0;
        info("紫颂果农场打印机已启动：冷却 %.1f 分钟，范围 %.1f 格，水中也种=%s。",
            cooldownMinutes.get(), range.get(), waterAllowed.get() ? "开" : "关");
    }

    @Override
    public void onDeactivate() {
        // 冷却表保留：模块关掉再开，还在锁里的位置继续锁，避免开关一下就把所有位置解锁。
        placeTimer = 0;
    }

    // ==================== 主循环 ====================

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        if (placeTimer > 0) placeTimer--;
        if (++scanTimer < scanIntervalTicks.get()) return;
        scanTimer = 0;
        if (placeTimer > 0) return;

        FindItemResult flower = InvUtils.find(Items.CHORUS_FLOWER);
        if (!flower.found()) {
            long now = System.currentTimeMillis();
            if (now - lastNoFlowerWarnMs > 10_000L) {
                lastNoFlowerWarnMs = now;
                warning("背包里没有紫颂花，先补货再开工。");
            }
            return;
        }

        int planted = scanAndPlant(flower.slot());
        if (planted > 0) placeTimer = placeDelayTicks.get();
    }

    /**
     * 扫一遍范围内的末地石，按规则补种。
     *
     * @return 这一轮种下的朵数
     */
    private int scanAndPlant(int flowerSlot) {
        long now = System.currentTimeMillis();
        long cooldownMs = (long) (cooldownMinutes.get() * 60_000.0);
        double reach = range.get();
        double reachSq = (reach + 0.5) * (reach + 0.5); // 眼到方块中心，留半格容差
        int cellRadius = (int) Math.ceil(reach);

        Vec3d eye = mc.player.getEyePos();
        BlockPos origin = mc.player.getBlockPos();

        int planted = 0;
        int scanned = 0;
        int cooling = 0;

        outer:
        for (int dx = -cellRadius; dx <= cellRadius; dx++) {
            for (int dz = -cellRadius; dz <= cellRadius; dz++) {
                for (int dy = -cellRadius; dy <= cellRadius; dy++) {
                    if (planted >= blocksPerRound.get()) break outer;
                    if (dx * dx + dy * dy + dz * dz > reachSq) continue;

                    BlockPos endStone = origin.add(dx, dy, dz);
                    BlockPos flowerPos = endStone.up();

                    BlockState below = mc.world.getBlockState(endStone);
                    BlockState above = mc.world.getBlockState(flowerPos);
                    scanned++;

                    // 硬白名单：上方只认空气或水。紫颂植株 / 紫颂花 / 草 / 雪等一律不种。
                    boolean aboveFluid = above.getFluidState().isOf(Fluids.WATER);
                    boolean aboveAirOrWater = above.isAir() || aboveFluid;
                    boolean inRange = eye.squaredDistanceTo(Vec3d.ofCenter(endStone)) <= reachSq;
                    boolean locked = lock.isLocked(endStone.asLong(), now);

                    ChorusPlantRule.Result verdict = ChorusPlantRule.decide(
                        locked,
                        aboveAirOrWater,
                        aboveFluid,
                        waterAllowed.get(),
                        below.isOf(Blocks.END_STONE),
                        inRange
                    );

                    if (verdict == ChorusPlantRule.Result.LOCKED) {
                        cooling++;
                        continue;
                    }
                    if (verdict != ChorusPlantRule.Result.PLANT) continue;

                    // 视线检查：从眼睛到末地石顶面中心，必须真的打得到这块末地石（水不算遮挡）。
                    Vec3d hitVec = new Vec3d(
                        endStone.getX() + 0.5,
                        endStone.getY() + 0.999,
                        endStone.getZ() + 0.5
                    );
                    BlockHitResult ray = mc.world.raycast(new RaycastContext(
                        eye, hitVec,
                        RaycastContext.ShapeType.OUTLINE,
                        RaycastContext.FluidHandling.NONE,
                        mc.player
                    ));
                    if (ray == null || !ray.getBlockPos().equals(endStone)) continue;

                    plant(endStone, flowerSlot, now, cooldownMs);
                    planted++;
                }
            }
        }

        if (debug.get() && scanned > 0) {
            info("本轮扫到 %d 格末地石，种下 %d 朵，冷却中 %d 格，冷却表共 %d 条。",
                scanned, planted, cooling, lock.size());
        }
        return planted;
    }

    private void plant(BlockPos endStone, int flowerSlot, long now, long cooldownMs) {
        if (!isHoldingFlower()) InvUtils.swap(flowerSlot, false);

        // 点末地石顶面：服务端会把花放到上面那一格（水会被顶掉）。
        BlockClicker.clickBlock(endStone, Direction.UP, rotate.get(), Hand.MAIN_HAND);

        // 发完包立刻上锁：客户端要 1~2 tick 才看到方块，锁正好盖住这个窗口。
        lock.lock(endStone.asLong(), now, cooldownMs);
        plantedTotal++;
    }

    private boolean isHoldingFlower() {
        if (mc.player == null) return false;
        ItemStack held = mc.player.getInventory()
            .getStack(mc.player.getInventory().getSelectedSlot());
        return held.isOf(Items.CHORUS_FLOWER);
    }

    // ==================== 渲染 ====================

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!renderLocked.get() || mc.world == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        BlockPos playerPos = mc.player.getBlockPos();
        int maxSq = 64 * 64;

        lock.forEachLocked(now, key -> {
            BlockPos endStone = BlockPos.fromLong(key);
            if (endStone.getSquaredDistance(playerPos) > maxSq) return;
            event.renderer.box(endStone.up(), sideColor.get(), lineColor.get(), shapeMode.get(), 0);
        });
    }
}
