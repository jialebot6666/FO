package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FacingLogic;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.InteractionUtils;
import com.fo.addon.utils.CraftingSlotMath;
import com.fo.addon.utils.PickupNextLogic;
import com.fo.addon.utils.PickupTimeoutLogic;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.player.AutoTool;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.FlowerBlock;
import net.minecraft.block.GrassBlock;
import net.minecraft.block.ShortPlantBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.List;

public abstract class AutoMiningPlace extends AutoMiningInv {
    protected AutoMiningPlace(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ================= 位置搜索 =================

/** 安全位置搜索（V4.51 全面对齐 misaka x0005）：
 *  半径 1→32 球壳由近到远；Y 下限（主世界 -58 / 地狱 6，留 2 格余量）；
 *  候选必须处在 5x5x5 全安全实体区域（x0015 语义），保证 3x3x3 挖得开、有支撑。
 *  同层内取距离最近者。 */
BlockPos findSafeSpot() {
    BlockPos playerPos = mc.player.getBlockPos();
    int minY = mc.world.getRegistryKey() == net.minecraft.world.World.NETHER ? 6 : -58;
    for (int r = 1; r <= 32; r++) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    // 球壳：至少一个坐标轴落在半径边界（misaka x0005 同款）
                    if (Math.abs(dx) < r && Math.abs(dy) < r && Math.abs(dz) < r) continue;
                    BlockPos p = playerPos.add(dx, dy, dz);
                    if (!isSafeSpotCandidate(p.getY() - 2, minY, isSolid5x5x5(p))) continue;
                    double dist = playerPos.getSquaredDistance(p);
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = p;
                    }
                }
            }
        }
        if (best != null) return best;
    }
    return null;
}

/** 安全位置候选判定（纯布尔，可单测）：
 *  Y 下限（候选 y-2 需 ≥ minY，misaka x0005 留 2 格洞内余量）+ 5x5x5 全安全实体 */
public static boolean isSafeSpotCandidate(int yMinusTwo, int minY, boolean solid5x5x5) {
    return yMinusTwo >= minY && solid5x5x5;
}

/** 5x5x5 全安全实体检查（misaka x0015 语义）：
 *  范围内任一方块为 空气/流体/岩浆/水/岩浆块/草/花/高草/短草/火把/雪/沙砾/可替换 → 不合格 */
boolean isSolid5x5x5(BlockPos center) {
    for (int dx = -2; dx <= 2; dx++) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dz = -2; dz <= 2; dz++) {
                BlockState s = mc.world.getBlockState(center.add(dx, dy, dz));
                Block b = s.getBlock();
                if (s.isAir()
                    || b instanceof FluidBlock
                    || b == Blocks.LAVA || b == Blocks.WATER || b == Blocks.MAGMA_BLOCK
                    || b instanceof TallPlantBlock || b instanceof ShortPlantBlock
                    || b instanceof FlowerBlock || b instanceof GrassBlock
                    || b == Blocks.TORCH || b == Blocks.WALL_TORCH || b == Blocks.SNOW
                    || b == Blocks.GRAVEL || s.isReplaceable()) return false;
            }
        }
    }
    return true;
}

/** 放置位置搜索（V4.57：跳过玩家整个碰撞箱——脚底格 + 头顶格。
 *  玩家站洞里（脚踩洞底实体、头占洞底层）时，洞底层正是"下方有支撑"的放格层，
 *  选中它会被自身 AABB 顶住 → 服务端拒绝 → 放盒/末影箱回弹（手动放也放不下）） */
BlockPos findPlacePosition(BlockPos center) {
    BlockPos playerFeet = mc.player.getBlockPos();
    BlockPos playerHead = playerFeet.up();
    // 第一轮（misaka 语义）：safeSpot 周围 3x3x3，跳过玩家身体格（脚底+头顶）
    for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = center.add(dx, dy, dz);
                if (isPlaceableSlot(canPlaceAt(p), p.equals(playerFeet) || p.equals(playerHead))) return p;
            }
        }
    }
    // 第二轮兜底：玩家周围 3x3x3，同样跳过身体格
    for (int dx = -1; dx <= 1; dx++) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = playerFeet.add(dx, dy, dz);
                if (isPlaceableSlot(canPlaceAt(p), p.equals(playerFeet) || p.equals(playerHead))) return p;
            }
        }
    }
    return null;
}

/** 放置候选格判定（V4.57，纯逻辑可单测）：目标格可放置 且 不被玩家身体（脚底/头顶）阻挡 */
public static boolean isPlaceableSlot(boolean placeable, boolean isBlockedByPlayer) {
    return placeable && !isBlockedByPlayer;
}

/** V4.57 放置前强制站位：玩家必须在洞里固定站立格（safeSpot 正下方洞底格）1.5 格内，
 *  否则 moveTo 回去并提示；返回 true 表示已到位可放置。
 *  解决"拾取后玩家在洞里乱位/洞沿 → 放盒/末影箱撞头回弹" */
boolean ensureStandingInHole() {
    if (safeSpot == null) return false;
    BlockPos standPos = safeSpot.add(0, -1, 0);
    if (mc.player.getBlockPos().getSquaredDistance(standPos) <= 2.25) return true;
    if (!PathManagers.get().isPathing() || !standPos.equals(standingTarget)) {
        standingTarget = standPos;
        PathManagers.get().moveTo(standPos, false);
        info("返回放置位置: " + standPos.toShortString());
    }
    return false;
}

/** 放置格找不到时的兜底：先挪开一格（玩家可能占满可放格），40 tick 重试窗口；
 *  返回 true 表示重试窗口已耗尽（调用方应报错关闭），false 表示等待重试中 */
boolean retryPlaceMove() {
    if (placeRetryTicks <= 0) {
        placeRetryTicks = 40;
        BlockPos p = mc.player.getBlockPos().add(1, 0, 0);
        PathManagers.get().moveTo(p, false);
        info("放置位置被占用，挪开一格后重试");
        return false;
    }
    placeRetryTicks--;
    return placeRetryTicks <= 0;
}

/** 放置判定纯逻辑（对齐 misaka x0023：目标格空气 + 下方非空气/非液体）——纯布尔可单测 */
public static boolean canPlaceOn(boolean targetIsAir, boolean belowIsAir, boolean belowFluidEmpty) {
    return targetIsAir && !belowIsAir && belowFluidEmpty;
}

/** 放置判定（misaka x0023(BlockPos)：目标格空气 + 下方非空气/非液体） */
boolean canPlaceAt(BlockPos p) {
    BlockState target = mc.world.getBlockState(p);
    BlockState below = mc.world.getBlockState(p.down());
    return canPlaceOn(target.isAir(), below.isAir(), below.getFluidState().isEmpty());
}

/** 深暗之域判定（依赖 MC biome，保留模块内） */
boolean isDeepDark(BlockPos pos) {
    RegistryKey<Biome> key = mc.world.getBiome(pos).getKey().orElse(null);
    return key != null && key.equals(RegistryKey.of(RegistryKeys.BIOME, Identifier.of("minecraft", "deep_dark")));
}

// ================= 工具 =================

void waitTicks(MiningState backTo, int ticks) {
    previousState = backTo;
    stateWaitTicks = ticks;
    state = MiningState.WAITING;
}

void disconnect(String msg) {
    if (mc.player != null && mc.player.networkHandler != null) {
        mc.player.networkHandler.getConnection().disconnect(Text.literal(msg));
    }
}

/** V4.59 启动检查缺失物品判定（纯逻辑，可单测）：按顺序返回首个缺失项中文名，齐全返回 null */
public static String firstMissingStartupItem(boolean hasFortunePick, boolean hasEnderChest,
                                             boolean hasCraftingTable, boolean hasSilkPick) {
    if (!hasFortunePick) return "时运镐";
    if (!hasEnderChest) return "末影箱";
    if (!hasCraftingTable) return "工作台";
    if (!hasSilkPick) return "精准采集镐";
    return null;
}

/** 选最佳挖掘工具：时运镐优先（挖矿石掉落），其次最高效率工具；没有返回 -1（用当前槽） */
int findBestToolSlot(BlockPos target) {
    net.minecraft.block.BlockState bs = mc.world.getBlockState(target);
    int fortuneSlot = -1;
    int bestEffSlot = -1;
    float bestEff = 1.0f;
    for (int i = 0; i < 36; i++) {
        ItemStack s = mc.player.getInventory().getStack(i);
        if (s.isEmpty()) continue;
        if (isPickaxe(s.getItem())) {
            if (getFortuneLevel(s) > 0 && fortuneSlot == -1) {
                fortuneSlot = i;
            }
        }
        float speed = s.getMiningSpeedMultiplier(bs);
        if (speed > bestEff) {
            bestEff = speed;
            bestEffSlot = i;
        }
    }
    return fortuneSlot != -1 ? fortuneSlot : bestEffSlot;
}

// ================= V4.31 方案B：工具策略（锁时运 / 精准采集挖末影箱） =================

/** 挖箱/挖矿工具选择策略（纯逻辑，可单测）。
 *  @param miningOre    正在挖矿（钻石/残骸/石英）——必须时运，防止精准采集把钻石挖成原矿
 *  @param enderChest   正在挖末影箱——有精准采集镐就用精准（回收本体），没有就消耗式时运
 *  @param hasSilkPickaxe 背包是否有精准采集镐
 */
public enum ToolStrategy { FORTUNE, SILK_TOUCH, ANY }

public static ToolStrategy pickaxeStrategy(boolean miningOre, boolean enderChest, boolean hasSilkPickaxe) {
    if (enderChest) return hasSilkPickaxe ? ToolStrategy.SILK_TOUCH : ToolStrategy.FORTUNE;
    if (miningOre) return ToolStrategy.FORTUNE;
    return ToolStrategy.ANY;
}

/** 找"镐子 + 精准采集"背包槽（挖末影箱回收本体用），找不到返回 -1 */
int findSilkTouchPickaxeSlot() {
    if (mc.world == null) return -1;
    var reg = mc.world.getRegistryManager().getOrThrow(net.minecraft.registry.RegistryKeys.ENCHANTMENT);
    var entry = reg.getEntry(reg.get(Enchantments.SILK_TOUCH));
    for (int i = 0; i < 36; i++) {
        ItemStack st = mc.player.getInventory().getStack(i);
        if (st.isEmpty()) continue;
        if (isPickaxe(st.getItem()) && EnchantmentHelper.getLevel(entry, st) > 0) return i;
    }
    return -1;
}
}
