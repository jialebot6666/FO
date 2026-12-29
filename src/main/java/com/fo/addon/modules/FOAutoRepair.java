package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.AutoRepairLogic;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.KillAuraLink;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.combat.KillAura;
import meteordevelopment.meteorclient.utils.player.FindItemResult;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * FO 自动修复：把红石粉展示框（输入箱）里带经验修补的装备（满没满耐久都先拿回背包再看）拿到副手，
 * 靠经验修补修满（经验来源：附魔之瓶 / 彗星杀戮光环刷怪），修好后放进红石块展示框（输出箱）；
 * 拿回背包检查发现是满耐久的装备，不用修，直接送输出箱。
 *
 * <p>流程和时序参照 Lotus 自动附魔：延迟（每步操作后等待，默认 5 刻）、暂停时间（处理完一件关掉输出箱后暂停，
 * 默认 20 刻）、重启延时（开启模块后等几秒再启动，默认 2 秒）。
 * 平台识别和开箱/点击写法沿用 FO 风暴三合成的同一套（箱子双箱、潜影盒）。不用铁砧。
 */
public class FOAutoRepair extends Module {

    /** 手长 4.5 格（同风暴三合成）。 */
    private static final double REACH = 4.5;
    /** 展示框扫描范围（玩家碰撞箱向外扩 6 格）。 */
    private static final double FRAME_SCAN = 6.0;
    /** 开容器界面最多等几刻。 */
    private static final int OPEN_TIMEOUT = 40;
    /** 开容器界面失败最多重试几次。 */
    private static final int OPEN_RETRIES = 3;
    /** 点击/换手后等界面同步最多几刻。 */
    private static final int SYNC_TIMEOUT = 20;
    /** 普通状态卡死看门狗：30 秒。 */
    private static final int STATE_TIMEOUT = 20 * 30;
    /** 修复时查耐久的间隔（刻）。 */
    private static final int REPAIR_CHECK_INTERVAL = 20;
    /** 修复时多久耐久没变化就停：60 秒。 */
    private static final int REPAIR_NO_PROGRESS_LIMIT = 20 * 60;

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // ==================== 设置 ====================

    public enum XpSource {
        BOTTLES("附魔之瓶"),
        KILL_AURA("杀戮光环");

        private final String cn;

        XpSource(String cn) {
            this.cn = cn;
        }

        @Override
        public String toString() {
            return cn;
        }
    }

    private final Setting<XpSource> xpSource = sgGeneral.add(new EnumSetting.Builder<XpSource>()
        .name("经验来源")
        .description("修装备的经验从哪来：附魔之瓶，或者开彗星杀戮光环刷怪。")
        .defaultValue(XpSource.KILL_AURA)
        .build());

    private final Setting<Integer> xpThrowDelay = sgGeneral.add(new IntSetting.Builder()
        .name("丢瓶延迟")
        .description("扔附魔之瓶的间隔（刻）。")
        .defaultValue(5)
        .min(0)
        .max(40)
        .sliderRange(0, 20)
        .visible(() -> xpSource.get() == XpSource.BOTTLES)
        .build());

    private final Setting<Integer> targetPercent = sgGeneral.add(new IntSetting.Builder()
        .name("修到耐久百分比")
        .description("修到该耐久百分比就送去输出箱（100 = 修满）。")
        .defaultValue(100)
        .min(50)
        .max(100)
        .sliderRange(50, 100)
        .build());

    private final Setting<Integer> delayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("延迟")
        .description("每一步操作（开箱、点击、换手）后等多久再走下一步（刻）。")
        .defaultValue(5)
        .min(0)
        .max(40)
        .sliderRange(0, 40)
        .build());

    private final Setting<Integer> pauseTicks = sgGeneral.add(new IntSetting.Builder()
        .name("暂停时间")
        .description("每处理完一件、关掉输出箱后暂停多久再做下一件（刻）。")
        .defaultValue(20)
        .min(0)
        .max(100)
        .sliderRange(0, 100)
        .build());

    private final Setting<Integer> restartDelaySeconds = sgGeneral.add(new IntSetting.Builder()
        .name("重启延时")
        .description("开启模块后等几秒再启动（秒）。")
        .defaultValue(2)
        .min(1)
        .max(200)
        .sliderRange(1, 60)
        .build());

    // ==================== 运行期 ====================

    private enum State {
        STARTING,
        SCAN,
        INPUT_GO,
        INPUT_OPEN,
        INPUT_TAKE,
        OFFHAND_PUT,
        REPAIR,
        OFFHAND_BACK,
        OUTPUT_GO,
        OUTPUT_OPEN,
        OUTPUT_PUT,
        RETURN_GO,
        RETURN_OPEN,
        RETURN_PUT,
        WAIT,
        PAUSE,
        DONE
    }

    private State state = State.SCAN;
    private State lastState = null;
    private int stateTicks;

    // 平台位置
    private BlockPos inputPos;
    private BlockPos outputPos;
    private boolean announced;
    private String lastMissing = "";
    private boolean conflictChecked;

    // 通用计时
    private int closeWait;
    private int actionWait;
    private int waitTicks;
    private int restartTicks;
    private boolean emptyNoticed;
    private int openRetries;
    private int reachWarnTicks;
    private boolean reachWarned;

    // 正在处理的这件装备
    private ItemStack pendingStack = ItemStack.EMPTY;
    private int pendingSlot = -1;
    private int pendingChestSlot = -1;
    private int pendingTicks;
    private boolean pendingPutSent;
    private boolean itemInOffhand;
    private boolean offhandBackSent;

    // 修复过程
    private boolean repairStarted;
    private int repairCheckTicks;
    private int lastDamage = -1;
    private int noProgressTicks;
    private int processedCount;

    // 彗星杀戮光环联动
    private boolean killAuraOwned;
    private int preKillSlot = -1;
    private boolean weaponSwitched;

    // 半途停止时留给用户看的原因
    private String abortMessage = null;

    public FOAutoRepair() {
        super(AddonTemplate.CATEGORY, "FO 自动修复",
            "自动把红石输入箱里带经验修补的装备放到副手修满耐久，再送进输出箱。");
        FoStopKey.install(this);
    }

    @Override
    public void onActivate() {
        state = State.STARTING;
        lastState = null;
        stateTicks = 0;
        restartTicks = Math.max(1, restartDelaySeconds.get()) * 20;
        emptyNoticed = false;
        inputPos = null;
        outputPos = null;
        announced = false;
        lastMissing = "";
        conflictChecked = false;
        closeWait = 0;
        actionWait = 0;
        waitTicks = 0;
        openRetries = 0;
        reachWarnTicks = 0;
        reachWarned = false;
        pendingStack = ItemStack.EMPTY;
        pendingSlot = -1;
        pendingChestSlot = -1;
        pendingTicks = 0;
        pendingPutSent = false;
        itemInOffhand = false;
        offhandBackSent = false;
        repairStarted = false;
        repairCheckTicks = 0;
        lastDamage = -1;
        noProgressTicks = 0;
        processedCount = 0;
        killAuraOwned = false;
        preKillSlot = -1;
        weaponSwitched = false;
        abortMessage = null;
    }

    @Override
    public void onDeactivate() {
        releaseKillAura();
        // 用户手动关掉模块时，副手里还拿着要修的装备：换回原背包格，原副手物品回副手
        if (state == State.REPAIR && itemInOffhand && pendingSlot >= 0 && pendingSlot < 36
                && mc.player != null && !isContainerOpen()) {
            swapOffhand(pendingSlot);
            itemInOffhand = false;
        }
    }

    // ==================== 主循环 ====================

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        if (mc.player.isDead() || mc.player.getHealth() <= 0) {
            fail("玩家死亡，已停止");
            return;
        }

        if (closeWait > 0) {
            closeWait--;
            return;
        }
        if (actionWait > 0) {
            actionWait--;
            return;
        }

        if (state == State.STARTING) {
            if (--restartTicks <= 0) {
                info("启动");
                state = State.SCAN;
            }
            return;
        }

        if (isContainerOpen() && !stateExpectsGui()) {
            closeScreen();
            return;
        }

        if (state != lastState) {
            lastState = state;
            stateTicks = 0;
        } else if (state != State.SCAN && state != State.WAIT && state != State.PAUSE
                && state != State.DONE && state != State.REPAIR) {
            if (++stateTicks > STATE_TIMEOUT) {
                fail("卡住了超过 30 秒，已自动停止");
                return;
            }
        }

        switch (state) {
            case SCAN -> tickScan();
            case INPUT_GO -> tickInputGo();
            case INPUT_OPEN -> tickInputOpen();
            case INPUT_TAKE -> tickInputTake();
            case OFFHAND_PUT -> tickOffhandPut();
            case REPAIR -> tickRepair();
            case OFFHAND_BACK -> tickOffhandBack();
            case OUTPUT_GO -> tickOutputGo();
            case OUTPUT_OPEN -> tickOutputOpen();
            case OUTPUT_PUT -> tickOutputPut();
            case RETURN_GO -> tickReturnGo();
            case RETURN_OPEN -> tickReturnOpen();
            case RETURN_PUT -> tickReturnPut();
            case WAIT -> tickWait();
            case PAUSE -> tickPause();
            case DONE -> {
            }
        }
    }

    // ==================== 扫描：识别红石平台 ====================

    private void tickScan() {
        if (!conflictChecked) {
            conflictChecked = true;
            FOWindBurstSynthesis other = Modules.get().get(FOWindBurstSynthesis.class);
            if (other != null && other.isActive()) {
                fail("「FO 风暴三合成」正开着，两个模块共用同一个红石展示框平台，请先关掉它");
                return;
            }
        }

        BlockPos playerPos = mc.player.getBlockPos();
        BlockPos in = null;
        BlockPos out = null;
        double inDist = Double.MAX_VALUE;
        double outDist = Double.MAX_VALUE;

        for (ItemFrameEntity frame : mc.world.getEntitiesByClass(ItemFrameEntity.class,
                mc.player.getBoundingBox().expand(FRAME_SCAN), e -> true)) {
            ItemStack held = frame.getHeldItemStack();
            if (held.isEmpty()) continue;
            boolean isInput = held.isOf(Items.REDSTONE);
            boolean isOutput = held.isOf(Items.REDSTONE_BLOCK);
            if (!isInput && !isOutput) continue;

            BlockPos pos = resolveContainer(frame);
            if (pos == null) continue;
            double d = pos.getSquaredDistance(playerPos);
            if (isInput && d < inDist) {
                inDist = d;
                in = pos;
            } else if (isOutput && d < outDist) {
                outDist = d;
                out = pos;
            }
        }

        List<String> missing = new ArrayList<>();
        if (in == null) missing.add("输入箱（红石展示框）");
        if (out == null) missing.add("输出箱（红石块展示框）");

        if (!missing.isEmpty()) {
            announced = false;
            String text = String.join("、", missing);
            if (!text.equals(lastMissing)) {
                lastMissing = text;
                warning("缺少：%s（补好后会自动开始）", text);
            }
            return;
        }

        inputPos = in;
        outputPos = out;
        if (!announced) {
            announced = true;
            lastMissing = "";
            info("已识别红石平台，开始自动修复装备");
        }
        state = State.INPUT_GO;
    }

    /** 展示框标记 → 对应容器：① 框贴着的方块是箱子（双箱取另一半）；② 框下 2 格的潜影盒。 */
    private BlockPos resolveContainer(ItemFrameEntity frame) {
        Direction facing = frame.getHorizontalFacing();
        BlockPos attached = frame.getAttachedBlockPos();
        if (attached != null) {
            BlockPos supportPos = attached.offset(facing.getOpposite());
            BlockState support = mc.world.getBlockState(supportPos);
            if (isChest(support)) {
                BlockPos other = otherChestHalf(support, supportPos);
                return other != null ? other : supportPos;
            }
        }
        BlockPos below2 = frame.getBlockPos().down(2);
        if (mc.world.getBlockState(below2).getBlock() instanceof ShulkerBoxBlock) return below2;
        return null;
    }

    private static boolean isChest(BlockState st) {
        return st.isOf(Blocks.CHEST) || st.isOf(Blocks.TRAPPED_CHEST);
    }

    /** 双箱的另一半（同 Lotus），不是双箱返回 null。 */
    private BlockPos otherChestHalf(BlockState state, BlockPos pos) {
        if (!state.contains(ChestBlock.CHEST_TYPE) || !state.contains(ChestBlock.FACING)) return null;
        ChestType type = state.get(ChestBlock.CHEST_TYPE);
        if (type == ChestType.SINGLE) return null;
        Direction dir = state.get(ChestBlock.FACING);
        Direction neighborDir = switch (dir) {
            case NORTH -> type == ChestType.LEFT ? Direction.EAST : Direction.WEST;
            case SOUTH -> type == ChestType.LEFT ? Direction.WEST : Direction.EAST;
            case WEST -> type == ChestType.LEFT ? Direction.NORTH : Direction.SOUTH;
            case EAST -> type == ChestType.LEFT ? Direction.SOUTH : Direction.NORTH;
            default -> null;
        };
        if (neighborDir == null) return null;
        BlockPos neighbor = pos.offset(neighborDir);
        BlockState other = mc.world.getBlockState(neighbor);
        if (!isChest(other)) return null;
        if (other.get(ChestBlock.CHEST_TYPE) == type) return null;
        if (other.get(ChestBlock.FACING) != dir) return null;
        return neighbor;
    }

    private boolean isContainerBlock(BlockPos pos) {
        if (pos == null || mc.world == null) return false;
        BlockState st = mc.world.getBlockState(pos);
        return isChest(st) || st.getBlock() instanceof ShulkerBoxBlock;
    }

    // ==================== 输入箱：拿一件要修的装备 ====================

    private void tickInputGo() {
        if (!isContainerBlock(inputPos)) {
            state = State.SCAN;
            return;
        }
        if (!requireReach(inputPos, "输入箱")) return;
        openBlock(inputPos);
        state = State.INPUT_OPEN;
        waitTicks = 0;
        openRetries = 0;
        actionWait = delayTicks.get();
    }

    private void tickInputOpen() {
        if (isStorageOpen()) {
            pickFromInput();
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                fail("打不开输入箱（可能被挡住了）");
                return;
            }
            openBlock(inputPos);
            waitTicks = 0;
            actionWait = delayTicks.get();
        }
    }

    /** 在输入箱里找第一件带经验修补、有耐久条的装备（满没满耐久都先拿），quickMove 进背包。 */
    private void pickFromInput() {
        ScreenHandler handler = handler();
        if (handler == null) {
            state = State.SCAN;
            return;
        }
        int containerSlots = Math.max(0, handler.slots.size() - 36);
        int found = -1;
        for (int i = 0; i < containerSlots; i++) {
            if (isRepairCandidate(handler.getSlot(i).getStack())) {
                found = i;
                break;
            }
        }
        if (found < 0) {
            closeScreen();
            handleEmptyInput();
            return;
        }
        emptyNoticed = false;
        if (freeSlots() <= 0) {
            closeScreen();
            fail("背包没有空位，没法拿要修的装备");
            return;
        }
        pendingStack = handler.getSlot(found).getStack().copy();
        pendingChestSlot = found;
        pendingSlot = -1;
        pendingTicks = 0;
        quickMove(found);
        state = State.INPUT_TAKE;
        actionWait = delayTicks.get();
    }

    private void tickInputTake() {
        ScreenHandler handler = handler();
        if (!isStorageOpen() || handler == null) {
            state = State.SCAN;
            return;
        }
        if (pendingChestSlot < 0 || pendingChestSlot >= handler.slots.size()) {
            state = State.SCAN;
            return;
        }
        // 等输入箱那格变空（quickMove 生效）
        if (!handler.getSlot(pendingChestSlot).getStack().isEmpty()) {
            if (++pendingTicks > SYNC_TIMEOUT) {
                closeScreen();
                fail("装备拿不出来（背包满了？）");
            }
            return;
        }
        int idx = findPendingInInventory();
        if (idx < 0) {
            if (++pendingTicks > SYNC_TIMEOUT) {
                closeScreen();
                fail("装备没出现在背包里");
            }
            return;
        }
        pendingSlot = idx;
        closeScreen();
        // 拿回背包再检查：带经验修补且没满耐久 → 去修；满耐久 → 不用修，直接送输出箱
        ItemStack taken = mc.player.getInventory().getStack(idx);
        if (AutoRepairLogic.isRepairable(taken.getMaxDamage(), taken.getDamage(), hasMending(taken))) {
            state = State.OFFHAND_PUT;
        } else {
            info("这件装备是满耐久，直接送输出箱");
            state = State.OUTPUT_GO;
        }
    }

    /** 输入箱空了：不再自动关闭，等一会儿（延迟刻数）再回看；只在刚变空时提示一次。 */
    private void handleEmptyInput() {
        if (!emptyNoticed) {
            emptyNoticed = true;
            info("输入箱里没有带经验修补的装备了，等有货再继续");
        }
        waitTicks = Math.max(1, delayTicks.get());
        state = State.WAIT;
    }

    private void tickWait() {
        if (--waitTicks <= 0) {
            state = State.SCAN;
        }
    }

    /** 暂停时间（同 Lotus 卸完货后的暂停）：处理完一件、关掉输出箱后歇一会儿再做下一件。 */
    private void tickPause() {
        if (--waitTicks <= 0) {
            state = State.INPUT_GO;
        }
    }

    // ==================== 换到副手 ====================

    private void tickOffhandPut() {
        if (pendingSlot < 0 || pendingSlot >= 36) {
            state = State.SCAN;
            return;
        }
        ItemStack st = mc.player.getInventory().getStack(pendingSlot);
        if (st.isEmpty() || !ItemStack.areItemsAndComponentsEqual(st, pendingStack)) {
            fail("背包里的要修装备不见了，已停止");
            return;
        }
        swapOffhand(pendingSlot);
        itemInOffhand = true;
        repairStarted = false;
        repairCheckTicks = 0;
        lastDamage = -1;
        noProgressTicks = 0;
        pendingTicks = 0;
        state = State.REPAIR;
        actionWait = delayTicks.get();
    }

    /** 背包格（0~35）和副手互换（SlotActionType.SWAP + 按钮 40）。 */
    private void swapOffhand(int invSlot) {
        if (mc.interactionManager == null || mc.player == null || invSlot < 0 || invSlot >= 36) return;
        int screenSlot = invSlot < 9 ? invSlot + 36 : invSlot;
        mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, screenSlot, 40,
            SlotActionType.SWAP, mc.player);
    }

    // ==================== 修复 ====================

    private void tickRepair() {
        ItemStack off = mc.player.getOffHandStack();

        if (!repairStarted) {
            // 等换手同步：副手应该出现要修的那件装备
            if (off.isEmpty() || !off.isOf(pendingStack.getItem())) {
                if (++pendingTicks > SYNC_TIMEOUT) failWithReturn("副手没换成要修的装备，已停止");
                return;
            }
            pendingTicks = 0;
            repairStarted = true;
            repairCheckTicks = 0;
            lastDamage = off.getDamage();
            noProgressTicks = 0;
            if (xpSource.get() == XpSource.KILL_AURA) {
                String reason = enableKillAura();
                if (reason != null) {
                    failWithReturn(reason);
                    return;
                }
            }
            return;
        }

        if (xpSource.get() == XpSource.BOTTLES) {
            if (!throwBottleTick()) return;
        } else if (killAuraOwned) {
            // 开着的时候被手动关了？补开回来
            KillAura ka = Modules.get().get(KillAura.class);
            if (ka != null && !ka.isActive()) ka.toggle();
        }

        if (++repairCheckTicks < REPAIR_CHECK_INTERVAL) return;
        repairCheckTicks = 0;

        if (off.isEmpty() || !off.isOf(pendingStack.getItem())) {
            failWithReturn("副手里的装备不见了，已停止");
            return;
        }
        if (AutoRepairLogic.reachedTarget(off.getMaxDamage(), off.getDamage(), targetPercent.get())) {
            finishRepair();
            return;
        }
        int damage = off.getDamage();
        if (damage != lastDamage) {
            lastDamage = damage;
            noProgressTicks = 0;
        } else {
            noProgressTicks += REPAIR_CHECK_INTERVAL;
            if (noProgressTicks >= REPAIR_NO_PROGRESS_LIMIT) {
                failWithReturn(xpSource.get() == XpSource.KILL_AURA
                    ? "60 秒耐久没变化（杀戮光环没在打怪？）"
                    : "60 秒耐久没变化（附魔之瓶没生效？检查背包里有没有）");
            }
        }
    }

    /** 附魔之瓶模式：这一 tick 扔一瓶（或把瓶挪进快捷栏）。返回 false 表示已经失败。 */
    private boolean throwBottleTick() {
        FindItemResult hotbar = InvUtils.findInHotbar(Items.EXPERIENCE_BOTTLE);
        if (hotbar.found()) {
            if (mc.player.getInventory().getSelectedSlot() != hotbar.slot()) {
                selectSlot(hotbar.slot());
            }
            mc.player.setPitch(90.0f);
            if (!mc.player.getMainHandStack().isOf(Items.EXPERIENCE_BOTTLE)) return true;
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            actionWait = Math.max(3, xpThrowDelay.get());
            return true;
        }
        FindItemResult bag = InvUtils.find(Items.EXPERIENCE_BOTTLE);
        if (bag.found()) {
            int empty = findEmptyHotbarSlot();
            int target = empty >= 0 ? empty : mc.player.getInventory().getSelectedSlot();
            InvUtils.move().from(bag.slot()).toHotbar(target);
            actionWait = delayTicks.get();
            return true;
        }
        failWithReturn("缺少附魔之瓶（背包和快捷栏里都没找到）");
        return false;
    }

    /** 修到目标了：关杀戮光环，把装备换回原背包格，接着送输出箱。 */
    private void finishRepair() {
        releaseKillAura();
        offhandBackSent = false;
        pendingTicks = 0;
        state = State.OFFHAND_BACK;
    }

    private void tickOffhandBack() {
        ItemStack off = mc.player.getOffHandStack();
        if (!offhandBackSent) {
            if (off.isEmpty() || !off.isOf(pendingStack.getItem())) {
                failWithReturn("副手里的装备不见了，已停止");
                return;
            }
            swapOffhand(pendingSlot);
            offhandBackSent = true;
            pendingTicks = 0;
            actionWait = delayTicks.get();
            return;
        }
        ItemStack slotStack = mc.player.getInventory().getStack(pendingSlot);
        if (!slotStack.isEmpty() && slotStack.isOf(pendingStack.getItem())) {
            offhandBackSent = false;
            itemInOffhand = false;
            repairStarted = false;
            state = State.OUTPUT_GO;
            return;
        }
        if (++pendingTicks > SYNC_TIMEOUT) {
            fail("副手装备换回背包失败，已停止");
        }
    }

    // ==================== 输出箱：放进修好的装备 ====================

    private void tickOutputGo() {
        if (!isContainerBlock(outputPos)) {
            state = State.SCAN;
            return;
        }
        if (!requireReach(outputPos, "输出箱")) return;
        openBlock(outputPos);
        state = State.OUTPUT_OPEN;
        waitTicks = 0;
        openRetries = 0;
        actionWait = delayTicks.get();
        pendingPutSent = false;
        pendingTicks = 0;
    }

    private void tickOutputOpen() {
        if (isStorageOpen()) {
            state = State.OUTPUT_PUT;
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                failWithReturn("打不开输出箱（可能被挡住了）");
                return;
            }
            openBlock(outputPos);
            waitTicks = 0;
            actionWait = delayTicks.get();
        }
    }

    private void tickOutputPut() {
        ScreenHandler handler = handler();
        if (!isStorageOpen() || handler == null) {
            state = State.OUTPUT_GO;
            return;
        }
        if (pendingSlot < 0 || pendingSlot >= 36) {
            state = State.SCAN;
            return;
        }
        if (pendingPutSent) {
            ItemStack st = mc.player.getInventory().getStack(pendingSlot);
            if (st.isEmpty() || !st.isOf(pendingStack.getItem())) {
                // 已经放进输出箱 → 暂停「暂停时间」刻再做下一件（同 Lotus 卸完货暂停）
                closeScreen();
                processedCount++;
                pendingSlot = -1;
                pendingStack = ItemStack.EMPTY;
                pendingPutSent = false;
                waitTicks = pauseTicks.get();
                state = State.PAUSE;
                return;
            }
            if (++pendingTicks > SYNC_TIMEOUT) {
                closeScreen();
                failWithReturn("输出箱放不进去（可能满了）");
            }
            return;
        }
        quickMove(playerSlotId(handler, pendingSlot));
        pendingPutSent = true;
        pendingTicks = 0;
        actionWait = delayTicks.get();
    }

    // ==================== 半途停止：把装备放回输入箱 ====================

    /** 停止前先把要修的装备放回输入箱（原副手物品回副手），放完再报原因并关模块。 */
    private void failWithReturn(String reason) {
        abortMessage = reason;
        releaseKillAura();
        offhandBackSent = false;
        pendingTicks = 0;
        waitTicks = 0;
        openRetries = 0;
        state = State.RETURN_GO;
    }

    private void tickReturnGo() {
        if (itemInOffhand) {
            if (!offhandBackSent) {
                swapOffhand(pendingSlot);
                offhandBackSent = true;
                pendingTicks = 0;
                actionWait = delayTicks.get();
                return;
            }
            ItemStack slotStack = mc.player.getInventory().getStack(pendingSlot);
            if (slotStack.isEmpty() || !slotStack.isOf(pendingStack.getItem())) {
                if (++pendingTicks > SYNC_TIMEOUT) {
                    // 换不回来也别卡死，继续尝试放回输入箱
                    itemInOffhand = false;
                    offhandBackSent = false;
                }
                return;
            }
            itemInOffhand = false;
            offhandBackSent = false;
            return;
        }
        if (inputPos == null || !isContainerBlock(inputPos)) {
            fail("%s（输入箱不在了，装备留在背包里）", abortMessage == null ? "已停止" : abortMessage);
            return;
        }
        if (!requireReach(inputPos, "输入箱")) return;
        openBlock(inputPos);
        state = State.RETURN_OPEN;
        waitTicks = 0;
        openRetries = 0;
        actionWait = delayTicks.get();
        pendingPutSent = false;
        pendingTicks = 0;
    }

    private void tickReturnOpen() {
        if (isStorageOpen()) {
            state = State.RETURN_PUT;
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                fail("%s（输入箱打不开，装备留在背包里）", abortMessage == null ? "已停止" : abortMessage);
                return;
            }
            openBlock(inputPos);
            waitTicks = 0;
            actionWait = delayTicks.get();
        }
    }

    private void tickReturnPut() {
        ScreenHandler handler = handler();
        if (!isStorageOpen() || handler == null) {
            state = State.RETURN_GO;
            return;
        }
        String reason = abortMessage == null ? "已停止" : abortMessage;
        if (pendingSlot < 0 || pendingSlot >= 36 || pendingStack.isEmpty()) {
            closeScreen();
            fail("%s", reason);
            return;
        }
        if (!pendingPutSent) {
            if (mc.player.getInventory().getStack(pendingSlot).isEmpty()) {
                closeScreen();
                fail("%s", reason);
                return;
            }
            quickMove(playerSlotId(handler, pendingSlot));
            pendingPutSent = true;
            pendingTicks = 0;
            actionWait = delayTicks.get();
            return;
        }
        if (mc.player.getInventory().getStack(pendingSlot).isEmpty()) {
            closeScreen();
            fail("%s", reason);
            return;
        }
        if (++pendingTicks > SYNC_TIMEOUT) {
            closeScreen();
            fail("%s（装备没能放回输入箱，留在背包里）", reason);
        }
    }

    // ==================== 彗星杀戮光环联动 ====================

    /**
     * 开彗星原版杀戮光环（只开/关，不改它的设置），并保证主手拿着武器（它默认 attack-when-holding = Weapons）。
     * 返回 null 表示可以开始刷；否则返回给用户看的原因（中文）。
     */
    private String enableKillAura() {
        KillAura ka = Modules.get().get(KillAura.class);
        if (ka == null) return "找不到彗星杀戮光环模块（Kill Aura），没法补经验";
        if (!KillAuraLink.hasMonsterTarget(ka)) {
            return "彗星杀戮光环的「entities」没勾任何敌对怪物（默认只勾了玩家），请在杀戮光环里勾上要打的怪";
        }
        if (KillAuraLink.requiresWeaponInHand(ka) && !KillAuraLink.isWeapon(mc.player.getMainHandStack())) {
            int slot = KillAuraLink.findHotbarWeapon(mc);
            if (slot < 0) return "杀戮光环要主手拿武器才会打：主手没拿武器，快捷栏里也没有武器，请放一把武器进快捷栏";
            if (preKillSlot < 0) preKillSlot = mc.player.getInventory().getSelectedSlot();
            selectSlot(slot);
            weaponSwitched = true;
        }
        if (!ka.isActive()) {
            // 同 Lotus / 8.3p4 风暴三合成：开杀戮光环前把「自动切换」打开、「切换回来」关掉（主手没拿武器也能自动切到武器）
            Setting<Boolean> autoSwitch = ka.settings.get("auto-switch", Boolean.class);
            if (autoSwitch != null) autoSwitch.set(true);
            Setting<Boolean> swapBack = ka.settings.get("swap-back", Boolean.class);
            if (swapBack != null) swapBack.set(false);
            // 杀戮光环会自己切武器（切换回来已设关），记下开之前的主手槽位，结束时切回去
            if (preKillSlot < 0) preKillSlot = mc.player.getInventory().getSelectedSlot();
            ka.toggle();
            killAuraOwned = true;
        } else {
            killAuraOwned = false;
        }
        return null;
    }

    /** 关掉自己开的杀戮光环，并把主手槽位切回开之前那个。 */
    private void releaseKillAura() {
        boolean owned = killAuraOwned;
        killAuraOwned = false;
        if (owned) {
            KillAura ka = Modules.get().get(KillAura.class);
            if (ka != null && ka.isActive()) ka.toggle();
        }
        if ((owned || weaponSwitched) && preKillSlot >= 0 && preKillSlot < 9 && mc.player != null) {
            selectSlot(preKillSlot);
        }
        weaponSwitched = false;
        preKillSlot = -1;
    }

    private void selectSlot(int slot) {
        if (mc.player.getInventory().getSelectedSlot() == slot) return;
        mc.player.getInventory().setSelectedSlot(slot);
        mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }

    // ==================== 背包工具 ====================

    /** 输入箱取货条件：带经验修补、有耐久条的装备（满没满耐久都先拿，拿回背包再判断；没经验修补的不拿）。 */
    private static boolean isRepairCandidate(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        return AutoRepairLogic.isCandidate(stack.getMaxDamage(), hasMending(stack));
    }

    private static boolean hasMending(ItemStack stack) {
        ItemEnchantmentsComponent ench = EnchantmentHelper.getEnchantments(stack);
        for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : ench.getEnchantmentEntries()) {
            if (entry.getKey().matchesKey(Enchantments.MENDING)) return true;
        }
        return false;
    }

    private int findPendingInInventory() {
        if (pendingStack.isEmpty()) return -1;
        for (int i = 0; i < 36; i++) {
            ItemStack st = mc.player.getInventory().getStack(i);
            if (!st.isEmpty() && ItemStack.areItemsAndComponentsEqual(st, pendingStack)) return i;
        }
        return -1;
    }

    private int freeSlots() {
        int empty = 0;
        for (int i = 0; i < 36; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) empty++;
        }
        return empty;
    }

    private int findEmptyHotbarSlot() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).isEmpty()) return i;
        }
        return -1;
    }

    // ==================== 手长判定 ====================

    private boolean requireReach(BlockPos pos, String what) {
        if (reachable(pos)) {
            reachWarned = false;
            reachWarnTicks = 0;
            return true;
        }
        if (!reachWarned) {
            reachWarned = true;
            warning("%s不在手长范围内，请站近一点", what);
        }
        if (++reachWarnTicks > 20 * 15) {
            fail("%s够不着，已停止", what);
        }
        return false;
    }

    private boolean reachable(BlockPos pos) {
        if (mc.player == null || pos == null) return false;
        // 眼睛到方块包围盒最近点的距离；阈值取 min(模块 4.5, 服务端同步来的实际交互距离) 再留 0.05 格余量
        double range = Math.min(REACH, BlockClicker.interactionRange());
        double r = Math.max(1.0, range - 0.05);
        Vec3d eye = mc.player.getEyePos();
        double dx = Math.max(Math.max(pos.getX() - eye.x, 0.0), eye.x - (pos.getX() + 1.0));
        double dy = Math.max(Math.max(pos.getY() - eye.y, 0.0), eye.y - (pos.getY() + 1.0));
        double dz = Math.max(Math.max(pos.getZ() - eye.z, 0.0), eye.z - (pos.getZ() + 1.0));
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    // ==================== 界面与点击 ====================

    private void fail(String message, Object... args) {
        error(message, args);
        state = State.DONE;
        toggle();
    }

    private void openBlock(BlockPos pos) {
        if (mc.player == null || pos == null) return;
        BlockClicker.clickBlockForContainer(pos, openRetries, Hand.MAIN_HAND);
    }

    private ScreenHandler handler() {
        return mc.player == null ? null : mc.player.currentScreenHandler;
    }

    private boolean isContainerOpen() {
        if (mc.player == null || mc.currentScreen == null) return false;
        if (!(mc.currentScreen instanceof HandledScreen<?>)) return false;
        ScreenHandler handler = handler();
        return handler != null && handler != mc.player.playerScreenHandler;
    }

    private boolean isStorageOpen() {
        return isContainerOpen();
    }

    private boolean stateExpectsGui() {
        return switch (state) {
            case INPUT_OPEN, INPUT_TAKE, OUTPUT_OPEN, OUTPUT_PUT, RETURN_OPEN, RETURN_PUT -> true;
            default -> false;
        };
    }

    private void closeScreen() {
        if (mc.player != null && mc.currentScreen != null) {
            mc.player.closeHandledScreen();
            closeWait = 3;
        }
    }

    private void click(int slotId, int button, SlotActionType type) {
        ScreenHandler handler = handler();
        if (handler == null || mc.interactionManager == null || mc.player == null) return;
        mc.interactionManager.clickSlot(handler.syncId, slotId, button, type, mc.player);
    }

    private void quickMove(int slotId) {
        click(slotId, 0, SlotActionType.QUICK_MOVE);
    }

    private int playerSlotId(ScreenHandler handler, int playerIndex) {
        if (handler == null) return -1;
        int start = handler.slots.size() - 36;
        if (start < 0) return -1;
        return playerIndex < 9 ? start + 27 + playerIndex : start + playerIndex - 9;
    }
}