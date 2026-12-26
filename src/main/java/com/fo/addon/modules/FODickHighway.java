package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.DickHighwayLogic;
import com.fo.addon.utils.InteractionUtils;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BlockSetting;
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
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * FO 迪克堵高速（原「高速堵路者」的迪克图案版）。
 *
 * <p>在玩家附近找能完整放下「柱子 + 两颗蛋」图案的位置：上面有实心方块（比如下界基岩顶）的
 * 空气格当锚点，从上方方块底面把最顶上那块挂上去，再顺着往下垒柱子，最后在柱子最底下一层的
 * 下方一层的左右各放一颗蛋（中间空 1 格）。可以放的位置多（&gt;= 随机阈值）就随机挑一个，
 * 少就就近挑，直到附近再也放不下一个完整的图案为止；玩家移动 / 环境变化后会继续找。
 *
 * <p>「从上方的方块进行辅助放置」：点面时允许点目标格上方已有方块的底面（DOWN 面），
 * 柱子的每一格都是靠它上面已经放好的那一块挂下来的。
 *
 * <p>与 miku 的「高速堵路者」一样是 tick 驱动：放置延迟、每 tick 最多放几块、无方块停止、
 * 仅下界、显示渲染预览等设置都有；它没有一键补给（FO 没有那个模块）。
 */
public class FODickHighway extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("渲染");

    private final Setting<Block> blockType = sgGeneral.add(new BlockSetting.Builder()
        .name("方块类型")
        .description("用来搭迪克的方块")
        .defaultValue(Blocks.OBSIDIAN)
        .build());

    private final Setting<Integer> shaftHeight = sgGeneral.add(new IntSetting.Builder()
        .name("柱高")
        .description("柱子格数，含最上面挂在基岩上的那块；两颗蛋在柱子下方一层")
        .defaultValue(DickHighwayLogic.DEFAULT_SHAFT_HEIGHT)
        .min(1).max(10).sliderMin(1).sliderMax(10)
        .build());

    private final Setting<Integer> searchRange = sgGeneral.add(new IntSetting.Builder()
        .name("搜索半径")
        .description("在玩家周围多少格内找可放位置")
        .defaultValue(DickHighwayLogic.DEFAULT_SEARCH_RANGE)
        .min(2).max(20).sliderMin(2).sliderMax(20)
        .build());

    private final Setting<Double> placeReach = sgGeneral.add(new DoubleSetting.Builder()
        .name("放置距离")
        .description("点面放置的最远距离（方块面中心到眼睛）")
        .defaultValue(DickHighwayLogic.DEFAULT_PLACE_REACH)
        .min(2.0).max(6.0).sliderMin(2.0).sliderMax(6.0)
        .build());

    private final Setting<Integer> maxPlaceCount = sgGeneral.add(new IntSetting.Builder()
        .name("每tick最大放置")
        .description("站立时每 tick 最多放几块；移动中会一口气放完当前图案")
        .defaultValue(2)
        .min(1).max(5).sliderMin(1).sliderMax(5)
        .build());

    private final Setting<Integer> placeDelay = sgGeneral.add(new IntSetting.Builder()
        .name("放置延迟")
        .description("每隔多少 tick 才放一次（0 = 每 tick）")
        .defaultValue(0)
        .min(0).max(20).sliderMin(0).sliderMax(20)
        .build());

    private final Setting<Integer> randomThreshold = sgGeneral.add(new IntSetting.Builder()
        .name("随机阈值")
        .description("可放位置达到这么多就随机挑一个；少了就就近放")
        .defaultValue(5)
        .min(1).max(50).sliderMin(1).sliderMax(20)
        .build());

    private final Setting<Boolean> onlyNether = sgGeneral.add(new BoolSetting.Builder()
        .name("仅下界")
        .description("只在下界生效（高速一般在基岩顶下面）")
        .defaultValue(false)
        .build());

    private final Setting<Boolean> stopWhenNoBlock = sgGeneral.add(new BoolSetting.Builder()
        .name("无方块停止")
        .description("背包里没有选定方块时自动关闭模块")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> render = sgRender.add(new BoolSetting.Builder()
        .name("显示渲染")
        .description("显示本 tick 放下的格子")
        .defaultValue(true)
        .build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染模式")
        .description("方块预览的渲染模式")
        .defaultValue(ShapeMode.Both)
        .build());

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("侧边颜色")
        .description("预览方块的侧面填充颜色")
        .defaultValue(new SettingColor(128, 0, 128, 30))
        .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("线条颜色")
        .description("预览方块的线条颜色")
        .defaultValue(new SettingColor(128, 0, 128, 255))
        .build());

    // ====== 运行时状态 ======

    /** 找面的顺序：先试上方（吊挂），再试下方（落地），再水平。 */
    private static final Direction[] FACE_ORDER = {
        Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
    };

    private final Random random = new Random();
    private final List<BlockPos> plan = new ArrayList<>();
    private int planIndex;
    private BlockPos planTop;
    /** 当前 plan 的宽度轴（true = X 轴宽），算 gap 用。 */
    private boolean planWidthX;
    private final List<BlockPos> placedThisTick = new ArrayList<>();

    private List<BlockPos> verifyingCells;
    private BlockPos verifyingTop;
    private BlockPos verifyingGap;
    private long verifyingDue;

    /**
     * 已经搭好的迪克里「两颗蛋中间的空档」——新图案（任何一格）不能占这些格，
     * 否则会把老迪克的中间空档填掉。
     */
    private final Set<BlockPos> protectedGaps = new HashSet<>();

    /** 失败锚点的冷却：锚点（最顶格）→ 解禁 tick。 */
    private final Map<BlockPos, Long> badAnchors = new HashMap<>();

    private long ticks;
    private int delayCounter;
    private long scanBlockedUntil;
    /** 上一 tick 的玩家位置 / 本 tick 是否在移动（走、跑、飞）/ 本 tick 的水平位移。 */
    private Vec3d lastPlayerPos;
    private boolean movingThisTick;
    private double movingDx;
    private double movingDz;

    /** 鬼手（miku 高速堵路者同款）：被 SWAP 进主手的容器槽 id / 当时选中的快捷栏槽；-1 = 当前没换手。 */
    private int ghostMenuSlot = -1;
    private int ghostHotbarSlot = -1;
    private boolean idleAnnounced;
    private int totalPlaced;
    private int patternsDone;

    public FODickHighway() {
        super(AddonTemplate.CATEGORY, "FO 迪克堵高速",
            "在附近找可放位置搭迪克图案（柱子 + 两颗蛋），多就随机放、少就近放，直到放不下完整的。");
    }

    @Override
    public void onActivate() {
        plan.clear();
        planIndex = 0;
        planTop = null;
        planWidthX = false;
        placedThisTick.clear();
        verifyingCells = null;
        verifyingTop = null;
        verifyingGap = null;
        verifyingDue = 0;
        protectedGaps.clear();
        badAnchors.clear();
        ticks = 0;
        delayCounter = 0;
        scanBlockedUntil = 0;
        lastPlayerPos = null;
        movingThisTick = false;
        movingDx = 0;
        movingDz = 0;
        ghostMenuSlot = -1;
        ghostHotbarSlot = -1;
        idleAnnounced = false;
        totalPlaced = 0;
        patternsDone = 0;
        info("已开启：在附近找可放位置搭迪克（多就随机、少就近）");
    }

    @Override
    public void onDeactivate() {
        plan.clear();
        planIndex = 0;
        planTop = null;
        planWidthX = false;
        placedThisTick.clear();
        verifyingCells = null;
        verifyingTop = null;
        verifyingGap = null;
        ghostRestore();
        info("已停用：共放置 %d 块，完成 %d 个迪克", totalPlaced, patternsDone);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.world == null) return;
        ticks++;
        placedThisTick.clear();

        // 移动检测：相对上一 tick 位移超过 0.03 格 → 在走/跑（移动时换一套更跟手的放置方式）。
        Vec3d curPos = mc.player.getSyncedPos();
        movingThisTick = lastPlayerPos != null && curPos.squaredDistanceTo(lastPlayerPos) > 0.0009;
        movingDx = lastPlayerPos != null ? curPos.x - lastPlayerPos.x : 0;
        movingDz = lastPlayerPos != null ? curPos.z - lastPlayerPos.z : 0;
        lastPlayerPos = curPos;

        // 只有当前容器还是玩家自己的背包（没开界面，或开的就是背包界面）时才能按玩家背包槽做 SWAP；
        // 开着箱子等别的容器界面时点 SWAP 会点到容器槽里 → 先停手并换回来。
        if (mc.player.currentScreenHandler != mc.player.playerScreenHandler
            || !mc.player.currentScreenHandler.getCursorStack().isEmpty()) {
            ghostRestore();
            return;
        }

        if (placeDelay.get() > 0) {
            delayCounter++;
            if (delayCounter <= placeDelay.get()) return;
            delayCounter = 0;
        }

        if (onlyNether.get() && mc.world.getRegistryKey() != World.NETHER) return;

        checkVerification();

        Item item = blockType.get().asItem();
        if (findGhostMenuSlot(item) == -1) {
            if (stopWhenNoBlock.get()) {
                info("背包里没有 %s 了，自动关闭。", blockType.get().getName().getString());
                toggle();
            }
            return;
        }

        if (plan.isEmpty() && !pickPlan()) return;

        // 站立时按「每tick最大放置」限速；移动时不管这个上限，把当前图案在这一个 tick 里一口气放完
        // （不然跑动时还没放完就超出放置距离了）。
        int permit = DickHighwayLogic.permitPerTick(maxPlaceCount.get(), plan.size(), movingThisTick);
        try {
            int placed = 0;
            while (placed < permit) {
                if (planIndex >= plan.size()) {
                    finishPlan();
                    if (!pickPlan()) break;
                }
                BlockPos target = plan.get(planIndex);
                if (!isReplaceableCell(target)) {
                    abortPlan();
                    break;
                }
                Set<BlockPos> prior = new HashSet<>(plan.subList(0, planIndex));
                Face face = findFace(target, prior);
                if (face == null) {
                    abortPlan();
                    break;
                }
                if (!ghostAcquire(item)) break;
                InteractionUtils.interactBlockSafely(face.neighbor, face.side);
                placedThisTick.add(target);
                planIndex++;
                placed++;
                totalPlaced++;
            }
        } finally {
            ghostRestore();
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!render.get() || placedThisTick.isEmpty()) return;
        for (BlockPos pos : placedThisTick) {
            event.renderer.box(pos, sideColor.get(), lineColor.get(), shapeMode.get(), 0);
        }
    }

    /** 找完整个图案后：等几 tick 验证世界里的方块是不是真的出现了。 */
    private void finishPlan() {
        if (plan.isEmpty()) return;
        verifyingCells = new ArrayList<>(plan);
        verifyingTop = planTop;
        verifyingGap = gapOf(planTop, planWidthX);
        verifyingDue = ticks + 8;
        plan.clear();
        planIndex = 0;
        planTop = null;
        planWidthX = false;
        scanBlockedUntil = ticks + 8;
    }

    /** 中途放不了（被挡/够不到/格子被改）：放弃这个锚点，短时间别再选它。 */
    private void abortPlan() {
        // 移动中失败不拉黑锚点（跑动时够不到/被挡很正常，换个近的继续）；缩短重扫等待。
        if (planTop != null && !movingThisTick) badAnchors.put(planTop, ticks + 60);
        plan.clear();
        planIndex = 0;
        planTop = null;
        planWidthX = false;
        scanBlockedUntil = ticks + (movingThisTick ? 3 : 10);
    }

    private void checkVerification() {
        if (verifyingCells == null || ticks < verifyingDue) return;
        boolean ok = true;
        for (BlockPos p : verifyingCells) {
            if (!isSupportBlock(p)) {
                ok = false;
                break;
            }
        }
        if (ok) {
            patternsDone++;
            if (verifyingGap != null) protectedGaps.add(verifyingGap);
        } else {
            if (verifyingTop != null) badAnchors.put(verifyingTop, ticks + 60);
            info("有一个迪克没搭完整（被服务器拒绝/中途被挡），换位置再来。");
        }
        verifyingCells = null;
        verifyingTop = null;
        verifyingGap = null;
    }

    private boolean pickPlan() {
        if (ticks < scanBlockedUntil) return false;
        if (!badAnchors.isEmpty()) badAnchors.entrySet().removeIf(e -> e.getValue() <= ticks);

        List<Candidate> candidates = findCandidates();
        if (candidates.isEmpty()) {
            scanBlockedUntil = ticks + 20;
            if (!idleAnnounced) {
                idleAnnounced = true;
                info("附近没有能完整放下的位置了（移动/环境变化后再找）");
            }
            return false;
        }
        idleAnnounced = false;
        candidates.sort(Comparator.comparingDouble(c -> c.distSq));
        // 移动中选最近的候选（身后最近的可放位置）；站立时按阈值：多就随机、少就就近。
        int idx = DickHighwayLogic.pickIndex(candidates.size(), randomThreshold.get(), random, movingThisTick);
        Candidate chosen = candidates.get(idx);
        plan.clear();
        plan.addAll(chosen.order);
        planIndex = 0;
        planTop = chosen.top;
        planWidthX = chosen.widthX;
        return true;
    }

    /** 找方块所在的容器槽 id（miku BagUtil.findItemInventorySlotGrim 同款：背包 0..8 快捷栏 → 36..44，其余原样）。 */
    private int findGhostMenuSlot(Item item) {
        if (mc.player == null) return -1;
        for (int i = 0; i < 45; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.getItem() == item) return DickHighwayLogic.menuSlotForInventoryIndex(i);
        }
        return -1;
    }

    /**
     * 鬼手（miku「高速堵路者」的方块切换同款）：用一次 SWAP 容器点击把方块换进**当前选中的快捷栏槽**
     * （不改变选中槽位、不搬动它原本所在的槽），放完后再 SWAP 回去。
     *
     * @return 主手现在是否拿着这个方块
     */
    private boolean ghostAcquire(Item item) {
        if (mc.player == null) return false;
        if (mc.player.getMainHandStack().isOf(item)) return true;
        if (ghostMenuSlot != -1) ghostRestore();
        int menuSlot = findGhostMenuSlot(item);
        if (menuSlot == -1) return false;
        int selected = mc.player.getInventory().getSelectedSlot();
        if (menuSlot == 36 + selected) return true;
        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, menuSlot, selected,
            SlotActionType.SWAP, mc.player);
        if (!mc.player.getMainHandStack().isOf(item)) return false;
        ghostMenuSlot = menuSlot;
        ghostHotbarSlot = selected;
        return true;
    }

    /** 把鬼手换进主手的方块 SWAP 回原槽，再发一次 CloseHandledScreen 同步（同 miku 的 BagUtil.sync）。 */
    private void ghostRestore() {
        if (ghostMenuSlot == -1) return;
        int menuSlot = ghostMenuSlot;
        int hotbarSlot = ghostHotbarSlot;
        ghostMenuSlot = -1;
        ghostHotbarSlot = -1;
        if (mc.player == null || mc.interactionManager == null) return;
        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, menuSlot, hotbarSlot,
            SlotActionType.SWAP, mc.player);
        if (mc.player.networkHandler != null) {
            mc.player.networkHandler.sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
        }
    }

    private List<Candidate> findCandidates() {
        List<Candidate> out = new ArrayList<>();
        if (mc.player == null || mc.world == null) return out;
        Vec3d eye = mc.player.getEyePos();
        double reach = reachLimit();
        BlockPos center = mc.player.getBlockPos();
        int r = searchRange.get();
        int h = shaftHeight.get();
        Box playerBox = mc.player.getBoundingBox().expand(0.05);
        if (movingThisTick) {
            // 移动中把这一 tick 会走到的范围也算进禁区：不许把方块放到玩家马上经过、会卡脚的地方。
            playerBox = playerBox.union(playerBox.offset(movingDx, 0, movingDz)).expand(0.05);
        }
        // 方向：站立时跟 miku 高速堵路者一致（|x| vs |z| 决定轴、符号决定朝哪边跑 → 只放身后）；
        // 移动中改按这一 tick 的实际位移方向判定（往回跑/斜着跑时坐标符号猜的方向会反，方块放到脚前就卡脚）。
        int direction = movingThisTick
            ? DickHighwayLogic.directionForMovement(movingDx, movingDz)
            : DickHighwayLogic.directionFor(mc.player.getX(), mc.player.getZ());
        if (direction < 0) direction = DickHighwayLogic.directionFor(mc.player.getX(), mc.player.getZ());
        boolean widthX = DickHighwayLogic.widthAlongX(direction);
        for (int x = center.getX() - r; x <= center.getX() + r; x++) {
            for (int z = center.getZ() - r; z <= center.getZ() + r; z++) {
                for (int y = center.getY() - r; y <= center.getY() + r; y++) {
                    BlockPos top = new BlockPos(x, y, z);
                    if (badAnchors.containsKey(top)) continue;
                    if (!DickHighwayLogic.isBehind(direction, x, z, center.getX(), center.getZ())) continue; // 不放自己前面
                    BlockPos above = top.up();
                    if (!isSupportBlock(above)) continue; // 上方要有实心方块（基岩顶等）才能挂着
                    if (!canClickFace(above, Direction.DOWN, eye, reach)) continue; // 上方方块底面要够得着
                    if (!isReplaceableCell(top)) continue;
                    tryAddCandidate(out, top, widthX, h, playerBox, eye, reach);
                }
            }
        }
        return out;
    }

    private void tryAddCandidate(List<Candidate> out, BlockPos top, boolean widthX, int h,
                                 Box playerBox, Vec3d eye, double reach) {
        List<BlockPos> order = orderOf(top, widthX, h);
        Set<BlockPos> placed = new HashSet<>();
        for (BlockPos p : order) {
            if (protectedGaps.contains(p)) return; // 不能占老迪克中间的空档
            if (!isReplaceableCell(p)) return;
            if (playerBox.intersects(new Box(p))) return;
            Face face = findFace(p, placed, eye, reach);
            if (face == null) return;
            placed.add(p);
        }
        out.add(new Candidate(top, widthX, order, top.toCenterPos().squaredDistanceTo(eye)));
    }

    /** 锚点 top 对应的「蛋中间空档」格（= 蛋层中心）。 */
    private BlockPos gapOf(BlockPos top, boolean widthX) {
        DickHighwayLogic.Cell g = DickHighwayLogic.gapCell(top.getX(), top.getY(), top.getZ(), shaftHeight.get());
        return new BlockPos(g.x(), g.y(), g.z());
    }

    private static List<BlockPos> orderOf(BlockPos top, boolean widthX, int h) {
        List<DickHighwayLogic.Cell> cells = DickHighwayLogic.buildOrder(top.getX(), top.getY(), top.getZ(), widthX, h);
        List<BlockPos> out = new ArrayList<>(cells.size());
        for (DickHighwayLogic.Cell c : cells) {
            out.add(new BlockPos(c.x(), c.y(), c.z()));
        }
        return out;
    }

    private Face findFace(BlockPos target, Set<BlockPos> placed) {
        return findFace(target, placed, mc.player.getEyePos(), reachLimit());
    }

    /**
     * 给 target 找一个可以点过去的支撑面：邻格是实心方块（世界里的或本图案已放好的），
     * 面朝向玩家、且在交互距离内。dir 是「目标→邻格」的方向，点的是邻格上 dir 反方向的那一面。
     * 包含从上方方块底面（挂在它下面）这种放法。
     */
    private Face findFace(BlockPos target, Set<BlockPos> placed, Vec3d eye, double reach) {
        double reach2 = reach * reach;
        for (Direction dir : FACE_ORDER) {
            BlockPos nb = target.offset(dir);
            if (!placed.contains(nb) && !isSupportBlock(nb)) continue;
            Direction side = dir.getOpposite();
            Vec3d fc = faceCenter(nb, side);
            if (fc.squaredDistanceTo(eye) > reach2) continue;
            Vec3d normal = new Vec3d(side.getVector().getX(), side.getVector().getY(), side.getVector().getZ());
            if (normal.dotProduct(eye.subtract(nb.toCenterPos())) <= 0.02) continue;
            return new Face(nb, side);
        }
        return null;
    }

    /** 生效的放置最远距离：设置值，但不超过服务端同步的实际方块交互距离。 */
    private double reachLimit() {
        double actual = BlockClicker.interactionRange();
        double wanted = placeReach.get();
        return actual > 0 ? Math.min(wanted, actual) : wanted;
    }

    private static boolean canClickFace(BlockPos nb, Direction side, Vec3d eye, double reach) {
        Vec3d fc = faceCenter(nb, side);
        if (fc.squaredDistanceTo(eye) > reach * reach) return false;
        Vec3d normal = new Vec3d(side.getVector().getX(), side.getVector().getY(), side.getVector().getZ());
        return normal.dotProduct(eye.subtract(nb.toCenterPos())) > 0.02;
    }

    private static Vec3d faceCenter(BlockPos nb, Direction side) {
        return new Vec3d(
            nb.getX() + 0.5 + side.getVector().getX() * 0.5,
            nb.getY() + 0.5 + side.getVector().getY() * 0.5,
            nb.getZ() + 0.5 + side.getVector().getZ() * 0.5
        );
    }

    /** 是否实心支撑方块（非空气/可替换，且有碰撞箱）。 */
    private boolean isSupportBlock(BlockPos p) {
        if (mc.world == null || p == null) return false;
        BlockState state = mc.world.getBlockState(p);
        if (state.isAir() || state.isReplaceable()) return false;
        return !state.getCollisionShape(mc.world, p).isEmpty();
    }

    /** 这一格现在能不能放方块（空气或可替换方块）。 */
    private boolean isReplaceableCell(BlockPos p) {
        if (mc.world == null || p == null) return false;
        BlockState state = mc.world.getBlockState(p);
        return state.isAir() || state.isReplaceable();
    }

    private record Face(BlockPos neighbor, Direction side) {
    }

    private static final class Candidate {
        final BlockPos top;
        final boolean widthX;
        final List<BlockPos> order;
        final double distSq;

        Candidate(BlockPos top, boolean widthX, List<BlockPos> order, double distSq) {
            this.top = top;
            this.widthX = widthX;
            this.order = order;
            this.distSq = distSq;
        }
    }
}
