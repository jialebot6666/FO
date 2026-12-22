package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.ContainerSearchLogic;
import com.fo.addon.utils.ReiSearchCompat;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * FO 搜索高亮：联动 REI 搜索栏。在 REI 底部搜索框输入物品名并双击搜索栏开启高亮后，
 * 自动高亮附近物品展示框里匹配的物品，并顺手高亮展示框贴着的箱子/木桶/潜影盒等容器。
 * 纯客户端，不依赖服务端装任何东西；没装 REI 时模块自动跳过。
 */
public class FOSearchHighlight extends Module {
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

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("渲染形状")
        .description("高亮方框的渲染方式。")
        .defaultValue(ShapeMode.Both)
        .build()
    );

    private final Setting<SettingColor> highlightColor = sgRender.add(new ColorSetting.Builder()
        .name("高亮颜色")
        .description("展示框和容器的方框颜色。")
        .defaultValue(new SettingColor(255, 215, 0, 150))
        .build()
    );

    private final Set<BlockPos> frames = new HashSet<>();
    private final Set<BlockPos> containers = new HashSet<>();
    private final Color renderColor = new Color();

    private long tickCounter;
    private long lastScanTick;
    private boolean wasActive;
    private String lastQuery = "";

    public FOSearchHighlight() {
        super(AddonTemplate.CATEGORY, "FO 搜索高亮", "联动 REI 搜索，高亮附近匹配的展示框及其贴着的容器。");
    }

    @Override
    public void onActivate() {
        clearResults();
        wasActive = false;
        lastQuery = "";
        lastScanTick = 0;
        if (!ReiSearchCompat.isAvailable()) {
            warning("未检测到 REI，此模块需要安装 REI 才生效。");
        }
    }

    @Override
    public void onDeactivate() {
        clearResults();
        wasActive = false;
        lastQuery = "";
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        tickCounter++;
        if (mc.player == null || mc.world == null) return;

        String query = ReiSearchCompat.getSearchText();
        boolean active = ReiSearchCompat.isAvailable()
            && ContainerSearchLogic.isActive(ReiSearchCompat.isHighlighting(), query);

        if (!active) {
            if (!frames.isEmpty() || !containers.isEmpty()) clearResults();
            wasActive = false;
            lastQuery = "";
            return;
        }

        if (ContainerSearchLogic.needsRescan(wasActive, lastQuery, query,
            tickCounter, lastScanTick, ContainerSearchLogic.RESCAN_INTERVAL_TICKS)) {
            scan(query);
            wasActive = true;
            lastQuery = query;
            lastScanTick = tickCounter;
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (mc.player == null || mc.world == null) return;
        if (frames.isEmpty() && containers.isEmpty()) return;

        renderColor.set(highlightColor.get().r, highlightColor.get().g, highlightColor.get().b, highlightColor.get().a);
        ShapeMode mode = shapeMode.get();
        for (BlockPos pos : frames) {
            event.renderer.box(pos, renderColor, renderColor, mode, 0);
        }
        for (BlockPos pos : containers) {
            event.renderer.box(pos, renderColor, renderColor, mode, 0);
        }
    }

    private void scan(String query) {
        frames.clear();
        containers.clear();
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

            BlockPos framePos = frame.getAttachedBlockPos();
            frames.add(framePos);

            if (!highlightContainers.get()) continue;
            BlockPos containerPos = framePos.offset(frame.getFacing().getOpposite());
            if (!isContainer(containerPos)) continue;

            containers.add(containerPos);
            if (highlightDoubleChest.get()) {
                BlockPos other = getOtherChestHalf(containerPos);
                if (other != null) containers.add(other);
            }
        }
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