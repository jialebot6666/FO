package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.AutoPaintLayout;
import com.fo.addon.utils.BlockClicker;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.player.SlotUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.BundleItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * FO 地面贴画 —— 移植自 Lotus「M自动贴画」并新增地面 / 天花板支持。
 *
 * <p>用法：开启模块，手里拿展示框（普通或荧光），对着一个角右键放展示框，
 * 再对着对角右键放第二个展示框；模块自动把两点之间铺满矩形：
 * 缺展示框就补放（背包里有的话），有框的空位按地图画名字排序后依次贴入带自定义名的已填充地图。
 *
 * <p>朝向：两个角的展示框朝向必须一致，且在同一平面。墙面（东西南北）沿用 Lotus 的走向；
 * 地面（展示框朝上）按地图上北下南：行=北→南、列=西→东；天花板（展示框朝下）：行=南→北、列=西→东。
 *
 * <p>支持从收纳袋取画；超出交互距离的位置会等玩家走近再贴；贴完自动关闭（可关）。
 */
public class FOAutoPlaceMap extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<AutoPaintLayout.Order> placeOrder = sgGeneral.add(new EnumSetting.Builder<AutoPaintLayout.Order>()
        .name("放置顺序")
        .description("先竖后横：先从上到下排一列再排下一列；先横后竖相反。")
        .defaultValue(AutoPaintLayout.Order.VERTICAL_FIRST)
        .build());

    private final Setting<Boolean> useBundle = sgGeneral.add(new BoolSetting.Builder()
        .name("从收纳袋取画")
        .description("背包里翻不到时从收纳袋里把地图画取出来。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> autoClose = sgGeneral.add(new BoolSetting.Builder()
        .name("完成后自动关闭")
        .description("全部贴完后自动关闭模块；关闭则贴完停在原地。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> renderPreview = sgGeneral.add(new BoolSetting.Builder()
        .name("渲染预览")
        .description("用方框标出两个角和待贴地图画的位置。")
        .defaultValue(true)
        .build());

    private enum State { IDLE, SECOND, CHECK, PLACE }

    private record Spot(BlockPos pos, String name) {
    }

    private static final int ACTION_DELAY = 4;
    private static final int WAIT_DELAY = 20;

    private State state = State.IDLE;
    private BlockPos pos1;
    private BlockPos pos2;
    private Direction planeDir;
    private final List<Spot> spots = new ArrayList<>();
    private int placeIndex;
    private int cooldown;
    private boolean useWasPressed;

    public FOAutoPlaceMap() {
        super(AddonTemplate.CATEGORY, "FO 地面贴画",
            "放两个角的展示框后自动贴满地图画，支持墙面、地面和天花板。");
    }

    @Override
    public void onActivate() {
        resetAll();
    }

    @Override
    public void onDeactivate() {
        resetAll();
    }

    private void resetAll() {
        state = State.IDLE;
        pos1 = null;
        pos2 = null;
        planeDir = null;
        spots.clear();
        placeIndex = 0;
        cooldown = 0;
        useWasPressed = mc.options != null && mc.options.useKey.isPressed();
    }

    private void resetCorners() {
        state = State.IDLE;
        pos1 = null;
        pos2 = null;
        planeDir = null;
        spots.clear();
    }

    // ==================== 主循环 ====================

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        boolean pressed = mc.options.useKey.isPressed();
        boolean clicked = pressed && !useWasPressed;
        useWasPressed = pressed;

        if (state == State.PLACE) {
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            tickPlace();
            return;
        }

        if (clicked) handleCornerClick();
        if (state == State.CHECK) prepare();
    }

    /** 拿着展示框右键：记下这一次要放展示框的位置（支撑方块 + 点击面）。 */
    private void handleCornerClick() {
        ItemStack main = mc.player.getMainHandStack();
        ItemStack off = mc.player.getOffHandStack();
        boolean holdingFrame = main.isOf(Items.ITEM_FRAME) || main.isOf(Items.GLOW_ITEM_FRAME)
            || off.isOf(Items.ITEM_FRAME) || off.isOf(Items.GLOW_ITEM_FRAME);
        if (!holdingFrame) return;
        BlockPos framePos;
        if (mc.crosshairTarget instanceof BlockHitResult hit) {
            framePos = hit.getBlockPos().offset(hit.getSide());
        } else if (mc.crosshairTarget instanceof EntityHitResult entityHit
            && entityHit.getEntity() instanceof ItemFrameEntity frame) {
            // 准星刚好落在刚放好的展示框上：直接认这个框的位置
            framePos = frame.getBlockPos();
        } else {
            return;
        }
        if (state == State.IDLE) {
            pos1 = framePos;
            state = State.SECOND;
            info("已记录第一个角：%d, %d, %d；请对着对角再放一个展示框。", pos1.getX(), pos1.getY(), pos1.getZ());
        } else if (state == State.SECOND) {
            if (framePos.equals(pos1)) return;
            pos2 = framePos;
            state = State.CHECK;
        }
    }

    /** 两个角的展示框都到位后：算矩形、对名字、准备开贴。 */
    private void prepare() {
        ItemFrameEntity f1 = findFrame(pos1);
        ItemFrameEntity f2 = findFrame(pos2);
        if (f1 == null || f2 == null) return; // 服务端还没同步出展示框，下一 tick 再看

        Direction dir1 = f1.getHorizontalFacing();
        Direction dir2 = f2.getHorizontalFacing();
        if (dir1 != dir2) {
            warning("两个展示框朝向不一致，已重置，请重新放两个角。");
            resetCorners();
            return;
        }
        AutoPaintLayout.Facing facing = toFacing(dir1);
        if (facing == null) {
            resetCorners();
            return;
        }
        List<AutoPaintLayout.Pos> positions = AutoPaintLayout.build(facing, placeOrder.get(),
            new AutoPaintLayout.Pos(pos1.getX(), pos1.getY(), pos1.getZ()),
            new AutoPaintLayout.Pos(pos2.getX(), pos2.getY(), pos2.getZ()));
        if (positions == null) {
            warning("两个角不在同一平面上，已重置，请重新放两个角。");
            resetCorners();
            return;
        }

        // 统计空位（没框 / 框里没东西），已贴好的跳过
        List<BlockPos> pending = new ArrayList<>();
        for (AutoPaintLayout.Pos p : positions) {
            BlockPos bp = new BlockPos(p.x(), p.y(), p.z());
            ItemFrameEntity frame = findFrame(bp);
            if (frame != null && !frame.getHeldItemStack().isEmpty()) continue;
            pending.add(bp);
        }
        List<String> names = collectMapNames();
        names.sort(AutoPaintLayout.NAME_ORDER);
        if (names.size() < pending.size()) {
            info("地图画数量不对，还需要 %d 张，身上和收纳袋里只有 %d 张。", pending.size(), names.size());
            toggle();
            return;
        }

        spots.clear();
        for (int i = 0; i < pending.size(); i++) {
            spots.add(new Spot(pending.get(i), names.get(i)));
        }
        planeDir = dir1;
        placeIndex = 0;
        cooldown = 0;
        state = State.PLACE;
        info("开始贴画：矩形 %d 格，待贴 %d 格。", positions.size(), spots.size());
    }

    private static AutoPaintLayout.Facing toFacing(Direction d) {
        return switch (d) {
            case NORTH -> AutoPaintLayout.Facing.NORTH;
            case SOUTH -> AutoPaintLayout.Facing.SOUTH;
            case EAST -> AutoPaintLayout.Facing.EAST;
            case WEST -> AutoPaintLayout.Facing.WEST;
            case UP -> AutoPaintLayout.Facing.UP;
            case DOWN -> AutoPaintLayout.Facing.DOWN;
        };
    }

    // ==================== 贴画阶段 ====================

    private void tickPlace() {
        if (spots.isEmpty()) {
            finish();
            return;
        }

        // 每个名字还差几张（框没了或框是空的都算）
        Map<String, Integer> need = new LinkedHashMap<>();
        for (Spot s : spots) {
            ItemFrameEntity frame = findFrame(s.pos());
            if (frame == null || frame.getHeldItemStack().isEmpty()) need.merge(s.name(), 1, Integer::sum);
        }
        if (need.isEmpty()) {
            finish();
            return;
        }

        // 背包里的地图画够不够，不够就试着从收纳袋拿一张
        Map<String, Integer> missing = subtractInventoryCounts(need);
        if (!missing.isEmpty() && useBundle.get() && pullOneFromBundle(missing)) {
            cooldown = ACTION_DELAY;
            return;
        }

        // 从上次的位置往后轮着找：够得着、还没贴的空位
        Spot mainHandSpot = null;
        ItemFrameEntity mainHandFrame = null;
        Spot hotbarSpot = null;
        ItemFrameEntity hotbarFrame = null;
        Spot otherSpot = null;
        ItemFrameEntity otherFrame = null;
        int size = spots.size();
        for (int i = 0; i < size; i++) {
            Spot s = spots.get(placeIndex);
            placeIndex = (placeIndex + 1) % size;
            ItemFrameEntity frame = findFrame(s.pos());
            if (frame != null && !frame.getHeldItemStack().isEmpty()) continue; // 已贴好
            if (outOfReach(s.pos(), frame)) continue;

            if (frame == null) {
                if (otherSpot == null) {
                    otherSpot = s;
                    otherFrame = null;
                }
                continue;
            }
            FindItemResult map = findMap(s.name());
            if (!map.found()) continue;
            if (map.isMainHand()) {
                mainHandSpot = s;
                mainHandFrame = frame;
                break;
            }
            if (map.isHotbar()) {
                if (hotbarSpot == null) {
                    hotbarSpot = s;
                    hotbarFrame = frame;
                }
            } else if (otherSpot == null) {
                otherSpot = s;
                otherFrame = frame;
            }
        }

        if (mainHandSpot != null) {
            doPlace(mainHandSpot, mainHandFrame);
        } else if (hotbarSpot != null) {
            doPlace(hotbarSpot, hotbarFrame);
        } else if (otherSpot != null) {
            doPlace(otherSpot, otherFrame);
        } else if (!missing.isEmpty()) {
            if (bundleHasAny(missing.keySet())) info("背包满了，腾一个空位出来。");
            else info("缺少地图画，身上和收纳袋里都没有：%s", String.join("、", missing.keySet()));
            cooldown = WAIT_DELAY;
        } else {
            info("剩余位置超出手长范围，等待玩家靠近。");
            cooldown = WAIT_DELAY;
        }
    }

    private void doPlace(Spot spot, ItemFrameEntity frame) {
        if (frame == null) {
            // 该位置还没有展示框：从背包拿展示框补放
            FindItemResult frameItem = findFrameItem();
            if (!frameItem.found()) {
                info("缺少展示框，停止。");
                toggle();
                return;
            }
            if (!frameItem.isMainHand()) {
                holdInMainHand(frameItem.slot());
                cooldown = ACTION_DELAY;
                return;
            }
            BlockPos support = spot.pos().offset(planeDir.getOpposite());
            BlockClicker.clickBlock(support, planeDir, true, Hand.MAIN_HAND);
            cooldown = ACTION_DELAY;
            return;
        }

        FindItemResult map = findMap(spot.name());
        if (!map.found()) {
            info("缺少地图画：%s", spot.name());
            cooldown = WAIT_DELAY;
            return;
        }
        if (!map.isMainHand()) {
            holdInMainHand(map.slot());
            cooldown = ACTION_DELAY;
            return;
        }
        interactFrame(frame);
        cooldown = ACTION_DELAY;
    }

    private void interactFrame(ItemFrameEntity frame) {
        if (mc.interactionManager == null) return;
        EntityHitResult hit = new EntityHitResult(frame, frame.getBoundingBox().getCenter());
        mc.interactionManager.interactEntityAtLocation(mc.player, frame, hit, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    private void finish() {
        info("放置完毕。");
        if (autoClose.get()) toggle();
        else resetAll();
    }

    // ==================== 背包 / 收纳袋 ====================

    /** 身上 + 收纳袋里带自定义名的已填充地图的名字（每张一份）。 */
    private List<String> collectMapNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isEmpty()) continue;
            addMapNames(names, stack);
            if (useBundle.get() && stack.getItem() instanceof BundleItem) {
                BundleContentsComponent contents = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
                if (contents != null) {
                    for (ItemStack inner : contents.iterateCopy()) addMapNames(names, inner);
                }
            }
        }
        return names;
    }

    private static void addMapNames(List<String> names, ItemStack stack) {
        if (!stack.isOf(Items.FILLED_MAP)) return;
        Text custom = stack.getCustomName();
        if (custom == null) return;
        String name = custom.getString();
        for (int i = 0; i < stack.getCount(); i++) names.add(name);
    }

    /** 背包里各名字已有的张数从需求里扣掉；还差的名字返回出来。 */
    private Map<String, Integer> subtractInventoryCounts(Map<String, Integer> need) {
        Map<String, Integer> left = new LinkedHashMap<>(need);
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!stack.isOf(Items.FILLED_MAP)) continue;
            Text custom = stack.getCustomName();
            if (custom == null) continue;
            String name = custom.getString();
            if (left.containsKey(name)) left.merge(name, -stack.getCount(), Integer::sum);
        }
        Map<String, Integer> missing = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : left.entrySet()) {
            if (e.getValue() > 0) missing.put(e.getKey(), e.getValue());
        }
        return missing;
    }

    private FindItemResult findMap(String name) {
        return InvUtils.find(stack -> stack.isOf(Items.FILLED_MAP)
            && stack.getCustomName() != null
            && name.equals(stack.getCustomName().getString()), 0, 35);
    }

    private FindItemResult findFrameItem() {
        return InvUtils.find(stack -> stack.isOf(Items.ITEM_FRAME) || stack.isOf(Items.GLOW_ITEM_FRAME), 0, 35);
    }

    /** 把背包里的物品挪到主手（当前选中的快捷栏槽）；不在主手也没关系，下一 tick 再来。 */
    private void holdInMainHand(int slot) {
        if (mc.player == null) return;
        int selected = mc.player.getInventory().getSelectedSlot();
        if (slot == selected) return;
        if (slot > 8) {
            InvUtils.move().from(slot).toHotbar(selected);
        } else {
            mc.player.getInventory().setSelectedSlot(slot);
            if (mc.player.networkHandler != null) {
                mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
            }
        }
    }

    private int findBundleSlotWithAny(Set<String> names) {
        for (int i = 0; i < 36; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (!(stack.getItem() instanceof BundleItem)) continue;
            BundleContentsComponent contents = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
            if (contents == null) continue;
            for (ItemStack inner : contents.iterateCopy()) {
                if (!inner.isOf(Items.FILLED_MAP)) continue;
                Text custom = inner.getCustomName();
                if (custom != null && names.contains(custom.getString())) return i;
            }
        }
        return -1;
    }

    private boolean bundleHasAny(Set<String> names) {
        return findBundleSlotWithAny(names) != -1;
    }

    /** 从收纳袋里拿一张缺的地图画到背包空槽（和 Lotus 一样的三下 PICKUP）。 */
    private boolean pullOneFromBundle(Map<String, Integer> missing) {
        if (!(mc.player.currentScreenHandler instanceof PlayerScreenHandler)) {
            mc.player.closeHandledScreen();
            return true;
        }
        int bundleSlot = findBundleSlotWithAny(missing.keySet());
        if (bundleSlot == -1) return false;
        int emptySlot = -1;
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) {
                emptySlot = i;
                break;
            }
        }
        if (emptySlot == -1) return false;
        int fromId = SlotUtils.indexToId(bundleSlot);
        int toId = SlotUtils.indexToId(emptySlot);
        if (fromId == -1 || toId == -1 || mc.interactionManager == null) return false;
        int syncId = mc.player.currentScreenHandler.syncId;
        mc.interactionManager.clickSlot(syncId, fromId, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(syncId, toId, 1, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(syncId, fromId, 0, SlotActionType.PICKUP, mc.player);
        return true;
    }

    // ==================== 展示框 / 距离 ====================

    private ItemFrameEntity findFrame(BlockPos pos) {
        if (mc.world == null || pos == null) return null;
        List<ItemFrameEntity> list = mc.world.getEntitiesByClass(ItemFrameEntity.class,
            new Box(pos), f -> f.getBlockPos().equals(pos));
        return list.isEmpty() ? null : list.getFirst();
    }

    private boolean outOfReach(BlockPos pos, ItemFrameEntity frame) {
        double range = frame == null
            ? mc.player.getBlockInteractionRange()
            : mc.player.getEntityInteractionRange();
        return mc.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos)) > range * range;
    }

    // ==================== 渲染 ====================

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!renderPreview.get() || mc.player == null || mc.world == null) return;
        if (!spots.isEmpty()) {
            for (Spot s : spots) event.renderer.box(s.pos(), Color.ORANGE, Color.BLUE, ShapeMode.Lines, 0);
        } else if (pos1 != null) {
            event.renderer.box(pos1, Color.ORANGE, Color.BLUE, ShapeMode.Lines, 0);
        }
    }
}
