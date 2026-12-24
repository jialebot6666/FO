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

public abstract class StashMoverUtil extends StashMoverInteract {
    protected StashMoverUtil(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

/** 当前所在区的中文名（提示消息里不要出现 SOURCE / STORE 这种英文枚举名）。 */
String zoneName() {
    return trioZone == StashMoveLogic.Zone.SOURCE ? "待搬运箱区"
        : trioZone == StashMoveLogic.Zone.STORE ? "存储箱区" : "未知区域";
}

/**
 * 本区该用的珍珠箱（V6.7p8）。
 *
 * <p>优先用本区专用坐标，没填就回退「通用珍珠箱」（兼容只放了一个箱子的老配置）。
 * 这样补珍珠永远在本区内完成，不会出现「人在 2 号点、珍珠箱在 3 号点」跨区补货的死结。
 *
 * @return 珍珠箱坐标；两处都没填时返回 {@link BlockPos#ORIGIN}
 */
BlockPos zonePearlChest() {
    BlockPos own = trioZone == StashMoveLogic.Zone.SOURCE ? sourcePearlChest.get() : storePearlChest.get();
    BlockPos common = trioPearlChest.get();
    boolean ownSet = own != null && !own.equals(BlockPos.ORIGIN);
    boolean commonSet = common != null && !common.equals(BlockPos.ORIGIN);
    return switch (StashMoveLogic.pickPearlChestSlot(ownSet, commonSet)) {
        case StashMoveLogic.PEARL_CHEST_ZONE -> own;
        case StashMoveLogic.PEARL_CHEST_COMMON -> common;
        default -> BlockPos.ORIGIN;
    };
}

/** 当前所在区的活板门坐标。 */
BlockPos trioTrapdoor() {
    return trioZone == StashMoveLogic.Zone.SOURCE ? sourceTrapdoor.get() : storeTrapdoor.get();
}

// ==================== 真实转头（V6.7p10） ====================
//
// 参考实现（RustElytraClient 的 SupplyTask.lookAt）：
//     player.setYaw(yaw); player.setPitch(pitch);   // 直接改真实朝向，不恢复
//     ... delay(3) ...                              // 转完等几 tick 再交互
//
// Meteor 的 Rotations.rotate 是**静默转头**：发包前改朝向、发完立刻恢复原值，
// 所以画面上只有一帧闪动，看起来跟没转一样（用户反馈「不是真的转头」）。
// 这里改成：TickEvent.Pre 里真的把 yaw/pitch 设过去 → 本 tick 的移动包自然带上它 →
// 移动包发完（SendMovementPacketsEvent.Post）再发交互包，顺序 = 朝向 → 交互。

/** 真实转头：直接改玩家朝向并保持（不会自动恢复）。 */
void turnTo(float yaw, float pitch) {
    if (mc.player == null) return;
    mc.player.setYaw(yaw);
    mc.player.setPitch(pitch);
}

/** 真实转头看向某个坐标。 */
void lookAt(Vec3d target) {
    if (mc.player == null) return;
    float[] yp = FacingLogic.yawPitchTo(target.x, target.y, target.z,
        mc.player.getX(), mc.player.getEyePos().y, mc.player.getZ());
    turnTo(yp[0], yp[1]);
}

/** 朝目标点的 pitch（度，向下为负），yaw 保持不变。 */
float pitchTo(Vec3d target) {
    return FacingLogic.yawPitchTo(target.x, target.y, target.z,
        mc.player.getX(), mc.player.getEyePos().y, mc.player.getZ())[1];
}

/**
 * 柱子「腔底」中心（V6.7p11，照 PearlDrop 的 `pitchToSoulSand`）。
 *
 * <p>从水面那格往下走，直到第一格不是水/气泡柱的方块（通常就是灵魂沙），返回它的中心。
 * 瞄腔底比瞄最上面那格水更垂直，不容易被柱壁/门框吃掉。找不到腔底就退回水面格中心。
 */
Vec3d columnAimPoint(BlockPos water) {
    if (mc.world == null) return Vec3d.ofCenter(water);
    BlockPos p = water;
    for (int i = 0; i < 64; i++) {
        var st = mc.world.getBlockState(p);
        boolean waterLike = !st.getFluidState().isEmpty() || st.isOf(Blocks.BUBBLE_COLUMN);
        if (!waterLike) break;
        p = p.down();
    }
    return Vec3d.ofCenter(p);
}

/** 真实转头看向方块中心，并在本 tick 移动包发出后点击它（顺序：朝向 → 交互）。 */
void realClick(BlockPos pos) {
    if (pos == null) return;
    lookAt(Vec3d.ofCenter(pos));
    afterMoveAction = () -> {
        if (mc.player == null || mc.interactionManager == null) return;
        // V6.7p15：不要依赖 mc.crosshairTarget —— 它由渲染线程按上一帧朝向更新，
        // 同一 tick 刚 lookAt 后通常还没指向目标，会落到手搓包分支（边界命中点 + 无预测）。
        // 直接用玩家当前朝向做一次客户端 raycast，拿到真实命中点和面，再走 interactBlock。
        //
        // V6.7p16：**双箱另一半也算命中**。扫描时双箱只记其中半块，人站哪边不由我们决定，
        // 射线打到搭档那半块时旧写法一律判“没对上”→ 每次点击都掉进手搓包兜底（无预测）；
        // 而两半块点开的是同一个箱子，认它没有副作用。
        BlockPos partner = chestPartner(pos);
        if (mc.player.raycast(openReach.get() + 1.5, 1.0F, false) instanceof BlockHitResult hit
            && isSameChest(hit.getBlockPos(), pos, partner)) {
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
            return;
        }
        // 兜底：准星目标如果已经同步到目标，也走真实交互
        if (mc.crosshairTarget instanceof BlockHitResult hit
            && isSameChest(hit.getBlockPos(), pos, partner)) {
            mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
            return;
        }
        // 目标被挡住/射线没命中 → 手搓包兜底（命中点已向方块内收 0.001 格）
        BlockClicker.clickBlockNoRotate(pos, Hand.MAIN_HAND);
    };
}

/** 命中的方块是不是「目标本身或它的双箱搭档」。 */
static boolean isSameChest(BlockPos hit, BlockPos target, BlockPos partner) {
    return hit != null && (hit.equals(target) || (partner != null && hit.equals(partner)));
}

/**
 * 双箱的另一半；单箱 / 非箱子返回 null（V6.7p16）。
 *
 * <p>用途见 {@link #realClick}：扫描时双箱只记半块，射线打到另一半时也要算命中。
 * 偏移算法与 {@link #blacklistChest} 同源（{@code StashMoveLogic.chestOtherHalfOffset}，
 * 与原版 ChestBlock 字节码一致）。
 */
BlockPos chestPartner(BlockPos pos) {
    if (pos == null || mc.world == null) return null;
    var state = mc.world.getBlockState(pos);
    if (!(state.getBlock() instanceof ChestBlock)) return null;
    ChestType type = state.get(ChestBlock.CHEST_TYPE);
    if (type == ChestType.SINGLE) return null;
    Direction facing = state.get(ChestBlock.FACING);
    int[] off = StashMoveLogic.chestOtherHalfOffset(type == ChestType.LEFT,
        facing.getOffsetX(), facing.getOffsetZ());
    return pos.add(off[0], 0, off[1]);
}

/**
 * 这个方块是不是「自家仓库」的箱子（存储箱 / 珍珠箱，含双箱搭档另一半）。
 *
 * <p>扫出来的待搬运队列里必须把它们剔掉：判区万一失误（基地太大、人站在判定半径外），
 * 至少不会把自家仓库当待搬运箱搬走。
 *
 * <p>V6.7p21：双号 + 三号的全部锚点都进名单。旧实现只比双号的两个坐标，
 * 三号模式会把本区珍珠箱 / 三号存储箱当物资箱搬空，补货时直接报「珍珠箱里没有珍珠」。
 */
boolean isStoreSideChest(BlockPos pos) {
    if (pos == null) return false;
    return StashMoveLogic.isProtectedChest(pos.getX(), pos.getY(), pos.getZ(), protectedChestAnchors());
}

/** 收集所有「自家仓库」坐标（双号 + 三号，含双箱搭档另一半）。 */
List<int[]> protectedChestAnchors() {
    List<int[]> out = new ArrayList<>(12);
    addProtectedAnchor(out, storeChest.get());
    addProtectedAnchor(out, pearlChest.get());
    addProtectedAnchor(out, trioStoreChest.get());
    addProtectedAnchor(out, trioPearlChest.get());
    addProtectedAnchor(out, sourcePearlChest.get());
    addProtectedAnchor(out, storePearlChest.get());
    return out;
}

void addProtectedAnchor(List<int[]> out, BlockPos anchor) {
    if (anchor == null || anchor.equals(BlockPos.ORIGIN)) return;
    out.add(new int[]{anchor.getX(), anchor.getY(), anchor.getZ()});
    BlockPos partner = chestPartner(anchor);
    if (partner != null) out.add(new int[]{partner.getX(), partner.getY(), partner.getZ()});
}

/**
 * 每 tick 把视角转向本区气泡柱（用户口径「全程都要转头」）。
 *
 * <p>V6.7p10 起改成**真实转头**（见上面的说明）；坑：`throwSub == 4`（正在投掷）那一 tick 要跳过，
 * 否则这里会把刚瞄准好的投掷视角拽回柱心。
 */
void faceColumn() {
    faceColumnAt(trioTrapdoor());
}

/** 朝某根柱子的气泡柱心真实转头（V6.7p13 参数化，供共享投掷子流程用）。 */
void faceColumnAt(BlockPos td) {
    if (mc.player == null) return;
    if (td == null || td.equals(BlockPos.ORIGIN)) return;
    lookAt(Vec3d.ofCenter(td.down(1)));
}

// ==================== 站位（V6.7p10：短按键，1 格级不再调寻路） ====================

/**
 * 活板门上方 1~3 格内找告示牌，返回**牌面朝向**（= 人该站的那一侧，V6.7p24）。
 *
 * <p>用户场地铁律：活板门正上方 1~3 格内必定有告示牌，人站在告示牌正对面（也就是
 * 牌面所指的那一侧）投掷。告示牌是**门关着时也能读**的锚点 —— 旧实现只看「开启后的
 * 门板碰撞箱」，门一关就什么都读不出，只能退回环形搜索，于是站到南/北侧去投。
 *
 * <p>四种告示牌（立牌 / 墙牌 / 挂牌 / 墙挂牌）都由
 * {@link AbstractSignBlock#getRotationDegrees} 给出「文字正面朝哪」的角度，
 * 直接 {@link Direction#fromHorizontalDegrees} 即可，不用自己按 ROTATION 算。
 *
 * <p>扫描顺序：先把「正上方」1~3 格扫完（立牌/挂牌/水下的墙牌都可能正好在这一列），
 * 再扫四个水平邻格（贴旁边墙上的墙牌会偏出 1 格）。
 *
 * @return 牌面朝向；1~3 格内没有告示牌时返回 null
 */
Direction signThrowSide(BlockPos trapdoor) {
    if (mc.world == null) return null;
    // 第一遍只扫「正上方」：立牌/挂牌/水下的墙牌都可能正好在这一列
    for (int dy = 1; dy <= SIGN_SCAN_UP; dy++) {
        Direction face = signFaceAt(trapdoor.up(dy));
        if (face != null) return face;
    }
    // 第二遍才扫四个邻格：贴在旁边墙上的墙牌会偏出 1 格
    for (int dy = 1; dy <= SIGN_SCAN_UP; dy++) {
        BlockPos base = trapdoor.up(dy);
        for (Direction h : HORIZONTAL_DIRS) {
            Direction face = signFaceAt(base.offset(h));
            if (face != null) return face;
        }
    }
    return null;
}

/** 该格是告示牌就返回牌面朝向，否则 null。 */
Direction signFaceAt(BlockPos p) {
    var st = mc.world.getBlockState(p);
    if (!(st.getBlock() instanceof AbstractSignBlock sign)) return null;
    Direction face = Direction.fromHorizontalDegrees(sign.getRotationDegrees(st));
    return face.getAxis().isHorizontal() ? face : null;
}

/**
 * 投掷/贴边必须站的那一侧（V6.7p24）。
 *
 * <p>三个来源，优先级从高到低：
 * <ol>
 *   <li><b>告示牌牌面</b>：用户场地的固定标志，门关着也能读；</li>
 *   <li><b>活板门 FACING</b>：放置朝向。原版门板恒在 FACING 的对侧（字节码里
 *       {@code shapeByDirection} 的基准形状就贴在 FACING 的对边），所以站 FACING 侧
 *       就是站门板对面；门关着也能读；</li>
 *   <li><b>开启后的门板</b>：p22 的几何口径，取其对面。</li>
 * </ol>
 *
 * <p>三者理论上指向同一侧；真出现告示牌贴反/结构异常时，
 * {@link StashMoveLogic#pickThrowSide} 会用「门板侧不能站人」做物理否决。
 *
 * <p>V6.7p39：**活板门不存在**（被挖掉/开放式腔室）时，FACING 与门板都读不到，
 * 只剩告示牌；用户口径「牌面朝向即正前方」，此时只用告示牌定侧，不再判负。
 * 有门时行为完全不变（告示牌 → FACING → 门板，三级）。
 *
 * @return 该站的一侧；三个来源都读不出时返回 null（投掷阶段会拒绝侧站）
 */
Direction throwFrontSide(BlockPos trapdoor) {
    if (mc.world == null || trapdoor == null) return null;
    var st = mc.world.getBlockState(trapdoor);
    boolean hasDoor = st.getBlock() instanceof TrapdoorBlock;

    BoxSide sign = boxSideOf(signThrowSide(trapdoor));
    // V6.7p39：活板门可能**不存在**（被挖掉/被炸掉/本来就是开放式腔室，用户实测场景）。
    //   这时 FACING 与门板都无从读起，只剩告示牌可用：用户场地上「牌面朝向 = 正前方」，
    //   直接采用，不再 return null（旧实现在这里直接判负，整个投掷链路报「读不出门板朝向」）。
    BoxSide facing = hasDoor ? boxSideOf(st.get(TrapdoorBlock.FACING)) : BoxSide.UNKNOWN;
    BoxSide panel = hasDoor ? boxSideOf(openLidSide(trapdoor)) : BoxSide.UNKNOWN;
    BoxSide picked = StashMoveLogic.pickThrowSide(sign, facing, panel);

    String dump = (hasDoor ? "" : "[无活板门] ")
        + "告示牌=" + boxSideName(sign) + " 门FACING=" + boxSideName(facing)
        + " 门板=" + boxSideName(panel);
    if (!dump.equals(lastSideDump)) {
        lastSideDump = dump;
        if (picked == BoxSide.UNKNOWN) {
            debugMsg("[朝向] " + dump + " → 读不出投掷侧（门开后会重试）");
        } else {
            debugMsg("[朝向] " + dump + " → 站 " + boxSideName(picked) + " 侧");
        }
    }
    return directionOf(picked);
}

static BoxSide boxSideOf(Direction d) {
    if (d == null) return BoxSide.UNKNOWN;
    return switch (d) {
        case EAST -> BoxSide.EAST;
        case WEST -> BoxSide.WEST;
        case SOUTH -> BoxSide.SOUTH;
        case NORTH -> BoxSide.NORTH;
        default -> BoxSide.UNKNOWN;
    };
}

static Direction directionOf(BoxSide s) {
    if (s == null) return null;
    return switch (s) {
        case EAST -> Direction.EAST;
        case WEST -> Direction.WEST;
        case SOUTH -> Direction.SOUTH;
        case NORTH -> Direction.NORTH;
        default -> null;
    };
}

static String boxSideName(BoxSide s) {
    return s == null ? "?" : s.name();
}

/**
 * 开着的活板门「门板占哪一侧」（V6.7p12，V6.7p22 修判定）。
 *
 * <p>直接读碰撞箱：开着的门板是一张 3/16 厚的竖板，在薄的轴上只占 0.1875，
 * 另一条水平轴占满 0~1。**必须先找薄轴再判方向**——旧实现按 maxX 优先，
 * 门板贴南/北时也会命中「东」，正对面就被算成了垂直的侧面（实机「往两旁投」的根因）。
 * 关着的时候是平铺的薄板（X/Z 占满），返回 null。
 *
 * @return 门板贴着的那一侧；关着 / 不是活板门 / 形状不可判时返回 null
 */
Direction openLidSide(BlockPos trapdoor) {
    var st = mc.world.getBlockState(trapdoor);
    if (!(st.getBlock() instanceof TrapdoorBlock)) return null;
    if (!st.get(TrapdoorBlock.OPEN)) return null;   // 关着是平铺的薄板，不挡任何一侧
    VoxelShape shape = st.getCollisionShape(mc.world, trapdoor);
    if (shape.isEmpty()) return null;
    Box b = shape.getBoundingBox();
    return switch (StashMoveLogic.thinPanelSide(b.minX, b.minZ, b.maxX, b.maxZ)) {
        case EAST -> Direction.EAST;
        case WEST -> Direction.WEST;
        case SOUTH -> Direction.SOUTH;
        case NORTH -> Direction.NORTH;
        default -> null;
    };
}

/** 活板门是否已打开（方块不是活板门时按“无需打开”处理，避免死循环点击）。 */
boolean trapdoorIsOpenOrAbsent(BlockPos pos) {
    var state = mc.world.getBlockState(pos);
    if (!(state.getBlock() instanceof TrapdoorBlock)) return true;
    return state.get(TrapdoorBlock.OPEN);
}

/**
 * 朝指定点投一颗珍珠（用户口径：站着别踩气泡柱，视线看向气泡柱中心投，投完按 S 后退）。
 *
 * <p>视角必须“服务端已看到”才算数。V6.7p7 起改用 Meteor 的 {@link Rotations}：
 * 先让这一 tick 的移动包带上目标朝向，回调里再发交互包（顺序：移动包带朝向 → 交互包），
 * 并且第一人称真的会把头转过去（miku 的 RotationManager 只改第三人称身体，6.7p5 已确认）。
 */
void doThrowPearl(int hotbarSlot, Vec3d aim) {
    closeScreen();
    mc.player.getInventory().setSelectedSlot(hotbarSlot);

    double hd = Math.hypot(aim.x - mc.player.getX(), aim.z - mc.player.getZ());
    float[] yp;
    if (hd <= 0.5) {
        // 已经站在气泡柱正上方：pitch 90 垂直向下投
        yp = new float[]{mc.player.getYaw(), 90f};
    } else {
        yp = FacingLogic.yawPitchTo(aim.x, aim.y, aim.z,
            mc.player.getX(), mc.player.getEyePos().y, mc.player.getZ());
    }
    // V6.7p10：真实转头（直接改玩家 yaw/pitch 并保持），
    // 等本 tick 的移动包把朝向带给服务端之后，再发投掷包（SendMovementPacketsEvent.Post）。
    // 参考实现 RustElytraClient 的 SupplyTask.lookAt 就是 player.setYaw/setPitch + delay(3)；
    // Meteor 的 Rotations.rotate 是静默转头（发完立刻恢复），看起来只有一帧闪动。
    turnTo(yp[0], yp[1]);
    afterMoveAction = () -> {
        if (mc.player != null) mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
    };
    // 收尾（是否后退、是否松 Shift）由调用方决定：trio 要蹲着后退，双号投完直接站起走下一步
    cooldown = 3;
    progress();
}

/**
 * 找活板门旁「能站人」的实心格（不踩气泡柱）：2 格半径内、脚下实心、身体两格是空气，
 * 取离玩家最近的一个；找不到返回 null。
 */
BlockPos pearlStandSpot(BlockPos trapdoorPos) {
    if (mc.world == null || trapdoorPos == null) return null;
    BlockPos playerPos = mc.player.getBlockPos();
    BlockPos water = trapdoorPos.down(1);
    // V6.7p6：由近到远逐圈扫（半径 1→4），找到最近一圈就停；Y 范围放到 -2..3，
    // 岸在水柱上一层/下一层都能找到（原来只扫 ±2 格、Y±1，珍珠房稍宽一点就一律判“没有实心格”）
    for (int r = 1; r <= 4; r++) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;   // 只扫本圈
                for (int dy = -2; dy <= 3; dy++) {
                    BlockPos p = trapdoorPos.add(dx, dy, dz);
                    if (p.equals(trapdoorPos) || p.equals(water)) continue;
                    if (!isStandable(p)) continue;
                    double d = p.getSquaredDistance(playerPos);
                    if (d < bestD) {
                        bestD = d;
                        best = p;
                    }
                }
            }
        }
        if (best != null) {
            zoneSafeSpot.put(trioZone, best);
            return best;
        }
    }
    return null;
}

/**
 * 该格能不能站人（V6.7p6 改用碰撞箱判定）。
 *
 * <p>原来用 {@code isAir()} 判空，凡是「非空气但无碰撞」的方块（草、雪层、藤蔓、告示牌、
 * 按钮、打开的活板门……）一律被判成“站不了”，于是明明旁边就是能站的地面也报
 * 「找不到可站的实心格」。现在改成：本格与头顶无碰撞即可通行，脚下方块有碰撞且不含流体。
 */
boolean isStandable(BlockPos p) {
    if (!mc.world.getBlockState(p).getCollisionShape(mc.world, p).isEmpty()) return false;
    if (!mc.world.getBlockState(p.up()).getCollisionShape(mc.world, p.up()).isEmpty()) return false;
    var below = mc.world.getBlockState(p.down());
    if (below.getCollisionShape(mc.world, p.down()).isEmpty()) return false;
    return below.getFluidState().isEmpty();
}

/** 找不到安全格时把玩家/活板门周边的实际方块打到调试输出，方便定位结构问题。 */
void dumpStandSpotFailure(BlockPos trapdoorPos) {
    if (!debug.get() || mc.world == null || mc.player == null) return;
    BlockPos feet = mc.player.getBlockPos();
    BlockPos water = trapdoorPos.down(1);
    Direction lid = openLidSide(trapdoorPos);
    Direction sign = signThrowSide(trapdoorPos);
    Direction front = throwFrontSide(trapdoorPos);
    debugMsg("[脱困] 找不到可站格｜自身=" + blockName(feet)
        + " 脚下=" + blockName(feet.down())
        + " 水中=" + mc.player.isTouchingWater()
        + "｜活板门打开=" + trapdoorIsOpenOrAbsent(trapdoorPos)
        + " 门板=" + (lid == null ? "不可判" : lid.asString())
        + " 告示牌=" + (sign == null ? "1~3 格内没找到" : sign.asString())
        + " 投掷侧=" + (front == null ? "不可判" : front.asString())
        + " 水格=" + blockName(water));
}

String blockName(BlockPos p) {
    if (mc.world == null) return "?";
    return net.minecraft.registry.Registries.BLOCK.getId(mc.world.getBlockState(p).getBlock()).getPath();
}

/** 投掷时按住潜行键（防止走位滑进气泡柱）。 */
void sneakForThrow() {
    if (mc.options == null) return;
    mc.options.sneakKey.setPressed(true);
    sneakHeld = true;
}

void releaseSneak() {
    if (sneakHeld && mc.options != null) {
        mc.options.sneakKey.setPressed(false);
    }
    sneakHeld = false;
}

/**
 * 气泡柱里是否已经有<b>自己的</b>珍珠（严格判定：XZ 必须真在 1×1 柱内、Y 在水柱内）。
 *
 * <p>用途有两个：① 投掷前先查——已经有珍珠就不必再投（用户口径）；
 * ② 投掷后校验——必须真的落在柱内才算成功。
 *
 * <p>V6.7p22：XZ 容差从 0.9 收紧到 {@link #PEARL_IN_COLUMN_XZ}（0.55）。原来的 0.9
 * 会把落在**旁边方块**上的珍珠也算成「柱内」（用户说的「检测向两旁扩展」），
 * 结果是回程票没投进去、模块却以为成功，下一趟拉不回来。
 */
boolean ownPearlInColumn(BlockPos water) {
    if (mc.world == null || mc.player == null) return false;
    for (Entity e : mc.world.getEntities()) {
        if (!(e instanceof EnderPearlEntity pearl)) continue;
        Entity owner = pearl.getOwner();
        boolean mine = owner == mc.player
            || (owner != null && owner.getUuid().equals(mc.player.getUuid()));
        if (!mine) continue;
        if (StashMoveLogic.pearlInColumn(pearl.getX(), pearl.getZ(),
                water.getX(), water.getZ(), PEARL_IN_COLUMN_XZ)
            && pearl.getY() >= water.getY() - 8.0
            && pearl.getY() <= water.getY() + 1.6) {
            return true;
        }
    }
    return false;
}

void resetApproachTimer() {
    approachChest = null;
    approachStartTick = 0;
}

BlockPos findNearestLava(BlockPos center, int radius) {
    BlockPos best = null;
    double bestD = Double.MAX_VALUE;
    int r = Math.min(radius, 100);
    for (int dx = -r; dx <= r; dx += 3) {
        for (int dy = -r; dy <= r; dy += 3) {
            for (int dz = -r; dz <= r; dz += 3) {
                BlockPos p = center.add(dx, dy, dz);
                if (mc.world.getBlockState(p).getBlock() != net.minecraft.block.Blocks.LAVA) continue;
                double d = center.getSquaredDistance(p);
                if (d < bestD) {
                    bestD = d;
                    best = p;
                }
            }
        }
    }
    return best;
}

void faceBlock(BlockPos pos) {
    Vec3d center = Vec3d.ofCenter(pos);
    double dx = center.x - mc.player.getX();
    double dz = center.z - mc.player.getZ();
    mc.player.setYaw((float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0));
    mc.player.setPitch((float) (-Math.toDegrees(Math.atan2(center.y - mc.player.getEyePos().y,
        Math.sqrt(dx * dx + dz * dz)))));
}

void releaseForward() {
    if (forwardHeld && mc.options != null) {
        mc.options.forwardKey.setPressed(false);
        forwardHeld = false;
    }
}

/** 释放所有自动按下的移动键（前进 / 潜行 / 后退），关模块或卡住时调用。 */
void releaseMovementKeys() {
    releaseForward();
    releaseSneak();
    if (mc.options != null) {
        mc.options.backKey.setPressed(false);
        mc.options.jumpKey.setPressed(false);
    }
    backoffTicks = 0;
}

// ==================== 三号模式调试（V6.7p7 重做） ====================
//
// 用户反馈：打开「调试输出」后看不出卡在哪一步。原来的输出只有零星几条，
// 状态切换完全没记录。现在改成「状态/子步骤一变就打印 + 每 2 秒一条心跳摘要」，
// 出问题时把聊天栏截图发过来就能直接定位到「哪个状态、哪个子步骤、什么数值」。

/** 三号模式状态切换（只在变化时打印，避免刷屏）。 */
void setTrioState(TrioState next, String why) {
    if (trioState == next) return;
    TrioState prev = trioState;
    trioState = next;
    if (debug.get()) {
        info("[三号][状态] " + prev + " → " + next + (why == null || why.isEmpty() ? "" : "（" + why + "）"));
    }
}

/** 投掷子步骤切换（只在变化时打印）。 */
void setThrowSub(int next, String why) {
    if (throwSub == next) return;
    int prev = throwSub;
    throwSub = next;
    if (debug.get()) {
        info("[投掷] 子步骤 " + prev + " → " + next + " " + THROW_SUB_NAMES[next]
            + (why == null || why.isEmpty() ? "" : "（" + why + "）"));
    }
}

static final String[] THROW_SUB_NAMES = {
    "开始/检珍珠", "校正站位", "开活板门", "潜行走近", "投掷", "退回安全格", "校验珍珠"
};

void enterStuck(String reason) {
    stuckReason = reason;
    nextAlarmTick = tick;
    if (mode.get() == Mode.TRIO) {
        if (debug.get()) {
            info("[卡住] 区域=" + zoneName() + " 状态=" + trioState + " 子步骤=" + throwSub
                + " 珍珠=" + countPearls() + " 原因：" + reason);
        }
        trioState = TrioState.STUCK;
    } else moverState = MoverState.STUCK;
    releaseMovementKeys();
    PathManagers.get().stop();
    warning("自动搬运卡住：" + reason + "（已暂停，等手动处理）");
    nextAlarmTick = tick + 200;
}
}
