package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.ContainerSearchLogic;
import com.fo.addon.utils.HighlightFadeLogic;
import com.fo.addon.utils.ReiSearchCompat;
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
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * FO 搜索高亮：联动 REI 搜索栏。在 REI 底部搜索框输入物品名并双击搜索栏开启高亮后，
 * 自动高亮附近物品展示框里匹配的物品，并顺手高亮展示框贴着的箱子/木桶/潜影盒等容器。
 * 纯客户端，不依赖服务端装任何东西；没装 REI 时模块自动跳过。
 */
public class FOSearchHighlight extends Module {

    /** 渲染形状（全中文选项，避免 Meteor 默认 ShapeMode 的英文选项）。 */
    public enum RenderShape {
        LINES("仅线框", ShapeMode.Lines),
        SIDES("仅实心", ShapeMode.Sides),
        BOTH("线框加实心", ShapeMode.Both);

        private final String label;
        private final ShapeMode shapeMode;

        RenderShape(String label, ShapeMode shapeMode) {
            this.label = label;
            this.shapeMode = shapeMode;
        }

        public ShapeMode shapeMode() {
            return shapeMode;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final class FrameTarget {
        private Box box;
        private float progress;
        private boolean matched;
    }

    private static final class ContainerTarget {
        private float progress;
        private boolean matched;
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("渲染");

    private final Setting<Integer> radius = sgGeneral.add(new IntSetting.Builder()
        .name("搜索距离")
        .description("以玩家为中心扫描展示框/箱子的半径（格）。")
        .defaultValue(ContainerSearchLogic.DEFAULT_RADIUS)
        .min(4)
        .sliderRange(4, 128)
        .build()
    );

    private final Setting<Boolean> highlightContainers = sgGeneral.add(new BoolSetting.Builder()
        .name("高亮贴着的容器")
        .description("展示框里的物品匹配时，同时高亮它贴着的箱子/木桶/潜影盒等容器。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> highlightDoubleChest = sgGeneral.add(new BoolSetting.Builder()
        .name("高亮双箱另一半")
        .description("匹配到大型箱子的任意一半时，把另一半也一起高亮。")
        .defaultValue(true)
        .build()
    );

    private final Setting<RenderShape> shapeMode = sgRender.add(new EnumSetting.Builder<RenderShape>()
        .name("渲染形状")
        .description("高亮方框的渲染方式：仅线框、仅实心或两者都画。")
        .defaultValue(RenderShape.BOTH)
        .build()
    );

    private final Setting<Double> fadeSeconds = sgRender.add(new DoubleSetting.Builder()
        .name("渐变时长")
        .description("高亮出现和消失的渐变秒数，0 为立即显示。")
        .defaultValue(HighlightFadeLogic.DEFAULT_FADE_SECONDS)
        .min(0.0)
        .sliderRange(0.1, 1.5)
        .build()
    );

    private final Setting<SettingColor> highlightColor = sgRender.add(new ColorSetting.Builder()
        .name("高亮颜色")
        .description("展示框和容器的方框颜色。")
        .defaultValue(new SettingColor(255, 215, 0, 150))
        .build()
    );

    private final Map<Integer, FrameTarget> frames = new HashMap<>();
    private final Map<BlockPos, ContainerTarget> containers = new HashMap<>();
    private final Color renderColor = new Color();

    private long tickCounter;
    private long lastScanTick;
    private long lastRenderNanos;
    private boolean wasActive;
    private String lastQuery = "";

    public FOSearchHighlight() {
        super(AddonTemplate.CATEGORY, "FO 搜索高亮", "联动 REI 搜索：输入物品并双击搜索栏后，高亮附近匹配的展示框及贴着的容器。");
    }

    @Override
    public void onActivate() {
        clearResults();
        wasActive = false;
        lastQuery = "";
        lastScanTick = 0;
        lastRenderNanos = 0;
        if (!ReiSearchCompat.isAvailable()) {
            warning("未检测到 REI，此模块需要安装 REI 才生效。");
        }
    }

    @Override
    public void onDeactivate() {
        clearResults();
        wasActive = false;
        lastQuery = "";
        lastRenderNanos = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        tickCounter++;
        if (mc.player == null || mc.world == null) return;

        String query = ReiSearchCompat.getSearchText();
        boolean active = ReiSearchCompat.isAvailable()
            && ContainerSearchLogic.isActive(ReiSearchCompat.isHighlighting(), query);

        if (!active) {
            markAllUnmatched();
            wasActive = false;
            lastQuery = "";
            return;
        }

        if (ContainerSearchLogic.needsRescan(wasActive, lastQuery, query,
            tickCounter, lastScanTick, ContainerSearchLogic.RESCAN_INTERVAL_TICKS)) {
            scan();
            wasActive = true;
            lastQuery = query;
            lastScanTick = tickCounter;
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        long now = System.nanoTime();
        double delta = lastRenderNanos == 0L ? 0.0 : (now - lastRenderNanos) / 1_000_000_000.0;
        lastRenderNanos = now;
        if (delta < 0.0) delta = 0.0;
        if (delta > 0.1) delta = 0.1;

        if (mc.player == null || mc.world == null) return;
        if (frames.isEmpty() && containers.isEmpty()) return;

        double fadeTime = fadeSeconds.get();
        SettingColor base = highlightColor.get();
        ShapeMode mode = shapeMode.get().shapeMode();

        Iterator<Map.Entry<Integer, FrameTarget>> frameIt = frames.entrySet().iterator();
        while (frameIt.hasNext()) {
            FrameTarget target = frameIt.next().getValue();
            target.progress = HighlightFadeLogic.step(target.progress, target.matched, delta, fadeTime);
            if (HighlightFadeLogic.shouldRemove(target.progress, target.matched)) {
                frameIt.remove();
                continue;
            }

            int alpha = HighlightFadeLogic.alpha(base.a, target.progress);
            if (alpha <= 0) continue;
            renderColor.set(base.r, base.g, base.b, alpha);
            event.renderer.box(target.box, renderColor, renderColor, mode, 0);
        }

        Iterator<Map.Entry<BlockPos, ContainerTarget>> containerIt = containers.entrySet().iterator();
        while (containerIt.hasNext()) {
            Map.Entry<BlockPos, ContainerTarget> entry = containerIt.next();
            ContainerTarget target = entry.getValue();
            target.progress = HighlightFadeLogic.step(target.progress, target.matched, delta, fadeTime);
            if (HighlightFadeLogic.shouldRemove(target.progress, target.matched)) {
                containerIt.remove();
                continue;
            }

            int alpha = HighlightFadeLogic.alpha(base.a, target.progress);
            if (alpha <= 0) continue;
            renderColor.set(base.r, base.g, base.b, alpha);
            event.renderer.box(entry.getKey(), renderColor, renderColor, mode, 0);
        }
    }

    private void scan() {
        markAllUnmatched();
        if (mc.player == null || mc.world == null) return;

        double r = radius.get();
        double rSquared = r * r;
        Box searchBox = mc.player.getBoundingBox().expand(r);
        List<ItemFrameEntity> nearbyFrames = mc.world.getEntitiesByClass(ItemFrameEntity.class, searchBox, e -> true);

        for (ItemFrameEntity frame : nearbyFrames) {
            ItemStack stack = frame.getHeldItemStack();
            if (stack.isEmpty()) continue;
            if (frame.squaredDistanceTo(mc.player) > rSquared) continue;
            if (!ReiSearchCompat.matches(stack)) continue;

            FrameTarget target = frames.get(frame.getId());
            if (target == null) {
                target = new FrameTarget();
                frames.put(frame.getId(), target);
            }
            target.box = frame.getBoundingBox();
            target.matched = true;

            if (!highlightContainers.get()) continue;
            BlockPos framePos = frame.getAttachedBlockPos();
            BlockPos containerPos = framePos.offset(frame.getFacing().getOpposite());
            if (!isContainer(containerPos)) continue;

            markContainer(containerPos);
            if (highlightDoubleChest.get()) {
                BlockPos other = getOtherChestHalf(containerPos);
                if (other != null) markContainer(other);
            }
        }
    }

    private void markContainer(BlockPos pos) {
        ContainerTarget target = containers.get(pos);
        if (target == null) {
            target = new ContainerTarget();
            containers.put(pos, target);
        }
        target.matched = true;
    }

    private void markAllUnmatched() {
        for (FrameTarget target : frames.values()) target.matched = false;
        for (ContainerTarget target : containers.values()) target.matched = false;
    }

    private boolean isContainer(BlockPos pos) {
        return mc.world != null && mc.world.getBlockEntity(pos) instanceof Inventory;
    }

    private BlockPos getOtherChestHalf(BlockPos pos) {
        if (mc.world == null) return null;
        BlockState state = mc.world.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock)) return null;

        ChestType chestType = state.get(ChestBlock.CHEST_TYPE);
        if (chestType == ChestType.SINGLE) return null;

        int facing = directionCode(state.get(ChestBlock.FACING));
        int type = chestType == ChestType.LEFT ? ContainerSearchLogic.CHEST_LEFT : ContainerSearchLogic.CHEST_RIGHT;
        int[] offset = ContainerSearchLogic.otherChestOffset(facing, type);
        if (offset == null) return null;

        BlockPos other = pos.add(offset[0], offset[1], offset[2]);
        return isContainer(other) ? other : null;
    }

    private int directionCode(Direction direction) {
        if (direction == null) return -1;
        return switch (direction) {
            case NORTH -> ContainerSearchLogic.FACING_NORTH;
            case SOUTH -> ContainerSearchLogic.FACING_SOUTH;
            case WEST -> ContainerSearchLogic.FACING_WEST;
            case EAST -> ContainerSearchLogic.FACING_EAST;
            default -> -1;
        };
    }

    private void clearResults() {
        frames.clear();
        containers.clear();
    }
}