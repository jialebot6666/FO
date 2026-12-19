package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.WindBurstMergeLogic;
import com.fo.addon.utils.WindBurstMergeLogic.Pull;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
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
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.AnvilScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/**
 * FO 风暴三合成 —— 自动把风爆 I / II 附魔书在铁砧合成为风爆 III 附魔书（Lotus 2 代附魔平台）。
 *
 * <p><b>平台</b>（借鉴 xiaohe66-meteor-lotus 的 AutoEnchantment 平台识别）：
 * <ul>
 *   <li><b>输入箱</b>：红石展示框挂着的箱子（框贴在箱子侧面；双箱取另一半），或展示框下 2 格的潜影盒；</li>
 *   <li><b>输出箱</b>：红石块展示框用同样的规则解析；</li>
 *   <li><b>铁砧</b>：玩家周围 x/z ±5、y ±3 内最近的一台（铁砧 / 开裂的铁砧 / 损坏的铁砧）。</li>
 * </ul>
 *
 * <p><b>流程</b>：扫描平台 → 背包有风爆 III 就送输出箱；有成对的 I/II 就上铁砧合；
 * 凑不成对就开输入箱按「优先补 II、再补 I、一次最多补 2 本」拿书；
 * 铁砧等级不够就去补经验（附魔之瓶 或 开 FO 杀戮光环刷经验塔）；
 * 背包剩下凑不成对的余书会塞回输入箱，最后没有可合的自动关闭（可在设置里关掉，改成每 5 秒回看输入箱）。
 *
 * <p><b>铁砧花费预检</b>：开铁砧界面之前先用一个影子 {@link AnvilScreenHandler} 算好这次要花几级，
 * 等级不够就直接先去补经验，不把书放进铁砧（原版关掉铁砧界面时，槽里的书会掉在地上）。
 * 万一实界面的花费还是超过等级，用 PICKUP 点击把两本书拿回原背包格再关界面去补经验。
 *
 * <p>只认<b>纯风爆</b>附魔书：带别的附魔、或不是附魔书的物品一律不碰；风爆 III 已满级，不再参与合成。
 */
public class FOWindBurstSynthesis extends Module {
    /** 手长 4.5 格（和炼药大管家一致：眼睛到目标方块包围盒最近点的距离）。 */
    private static final double REACH = 4.5;
    /** 展示框扫描范围（玩家碰撞箱向外扩 6 格，同 Lotus）。 */
    private static final double FRAME_SCAN = 6.0;
    /** 铁砧扫描范围：x/z ±5、y ±3（同 Lotus 的 HeBlockUtils.a(5, 3, pos)）。 */
    private static final int ANVIL_RANGE_H = 5;
    private static final int ANVIL_RANGE_V = 3;
    /** 没有可合的书、且不自动关闭时，隔多久回看一次输入箱。 */
    private static final int WAIT_TICKS = 100;
    /** 开容器界面最多等几刻。 */
    private static final int OPEN_TIMEOUT = 40;
    /** 开容器界面失败最多重试几次。 */
    private static final int OPEN_RETRIES = 3;
    /** 点击后等界面同步最多几刻。 */
    private static final int SYNC_TIMEOUT = 20;
    /** 普通状态卡死看门狗：30 秒。 */
    private static final int STATE_TIMEOUT = 20 * 30;

    private final MinecraftClient mc = MinecraftClient.getInstance();
    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    // ==================== 设置 ====================

    public enum XpSource {
        BOTTLES("附魔之瓶"),
        KILL_AURA("经验塔（杀戮光环）");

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
        .description("铁砧等级不够时怎么补经验：扔附魔之瓶，或者开 FO 杀戮光环刷经验塔。")
        .defaultValue(XpSource.BOTTLES)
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

    private final Setting<Boolean> autoReplaceAnvil = sgGeneral.add(new BoolSetting.Builder()
        .name("自动补放铁砧")
        .description("铁砧位置空了就从背包拿铁砧补上（原位置下方那格要能放方块）。")
        .defaultValue(true)
        .build());

    private final Setting<Boolean> stopWhenEmpty = sgGeneral.add(new BoolSetting.Builder()
        .name("无书可合时自动关闭")
        .description("输入箱和背包都没有能凑对的风爆书时自动关闭；关掉则每 5 秒回看一次输入箱。")
        .defaultValue(true)
        .build());

    // ==================== 运行期 ====================

    private enum State {
        SCAN,
        PLAN,
        INPUT_GO,
        INPUT_OPEN,
        INPUT_TAKE,
        ANVIL_GO,
        ANVIL_OPEN,
        ANVIL_PUT,
        ANVIL_CHECK,
        ANVIL_TAKEN,
        ANVIL_RECALL,
        ANVIL_PLACE,
        OUTPUT_GO,
        OUTPUT_OPEN,
        OUTPUT_PUT,
        RETURN_GO,
        RETURN_OPEN,
        RETURN_PUT,
        XP_BOTTLES,
        XP_KILL,
        WAIT,
        DONE
    }

    private State state = State.SCAN;
    private State lastState = null;
    private int stateTicks;

    // 平台位置
    private BlockPos inputPos;
    private BlockPos outputPos;
    private BlockPos anvilPos;
    private boolean announced;
    private String lastMissing = "";

    // 通用计时
    private int closeWait;
    private int actionWait;
    private int waitTicks;
    private int openRetries;
    private int reachWarnTicks;
    private boolean reachWarned;

    // 输入箱
    private boolean inputCheckedEmpty;
    private final List<Integer> pullSlots = new ArrayList<>();
    private int pullLevel;
    private int pullIndex;
    private int pendingSlot = -1;
    private int pendingTicks;

    // 铁砧
    private int mergeLevel;
    private int bookInvA = -1;
    private int bookInvB = -1;
    private boolean placeClicked;
    private int placeAttempts;
    private int recallStep;
    private String recallFailMessage;

    // 经验
    private int neededCost;
    private int xpLastLevel;
    private int xpNoProgressTicks;
    private boolean killAuraOwned;

    public FOWindBurstSynthesis() {
        super(AddonTemplate.CATEGORY, "FO 风暴三合成",
            "自动把风爆 I/II 附魔书在铁砧合成成风爆 III 附魔书（Lotus 2 代附魔平台）。");
        FoStopKey.install(this);
    }

    @Override
    public void onActivate() {
        state = State.SCAN;
        lastState = null;
        stateTicks = 0;
        inputPos = null;
        outputPos = null;
        anvilPos = null;
        announced = false;
        lastMissing = "";
        closeWait = 0;
        actionWait = 0;
        waitTicks = 0;
        openRetries = 0;
        reachWarnTicks = 0;
        reachWarned = false;
        inputCheckedEmpty = false;
        pullSlots.clear();
        pullLevel = 0;
        pullIndex = 0;
        pendingSlot = -1;
        pendingTicks = 0;
        mergeLevel = 0;
        bookInvA = -1;
        bookInvB = -1;
        placeClicked = false;
        placeAttempts = 0;
        recallStep = 0;
        recallFailMessage = null;
        neededCost = 0;
        xpLastLevel = -1;
        xpNoProgressTicks = 0;
        killAuraOwned = false;
    }

    @Override
    public void onDeactivate() {
        releaseKillAura();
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

        if (isContainerOpen() && !stateExpectsGui()) {
            closeScreen();
            return;
        }

        if (state != lastState) {
            lastState = state;
            stateTicks = 0;
        } else if (state != State.SCAN && state != State.WAIT && state != State.DONE
                && state != State.XP_BOTTLES) {
            if (++stateTicks > watchdogLimit()) {
                fail(state == State.XP_KILL
                    ? "等了 2 分钟等级还不够（经验塔没在刷？）"
                    : "卡住了超过 30 秒，已自动停止");
                return;
            }
        }

        switch (state) {
            case SCAN -> tickScan();
            case PLAN -> tickPlan();
            case INPUT_GO -> tickInputGo();
            case INPUT_OPEN -> tickInputOpen();
            case INPUT_TAKE -> tickInputTake();
            case ANVIL_GO -> tickAnvilGo();
            case ANVIL_OPEN -> tickAnvilOpen();
            case ANVIL_PUT -> tickAnvilPut();
            case ANVIL_CHECK -> tickAnvilCheck();
            case ANVIL_TAKEN -> tickAnvilTaken();
            case ANVIL_RECALL -> tickAnvilRecall();
            case ANVIL_PLACE -> tickAnvilPlace();
            case OUTPUT_GO -> tickOutputGo();
            case OUTPUT_OPEN -> tickOutputOpen();
            case OUTPUT_PUT -> tickOutputPut();
            case RETURN_GO -> tickReturnGo();
            case RETURN_OPEN -> tickReturnOpen();
            case RETURN_PUT -> tickReturnPut();
            case XP_BOTTLES -> tickXpBottles();
            case XP_KILL -> tickXpKill();
            case WAIT -> tickWait();
            case DONE -> {
            }
        }
    }

    private int watchdogLimit() {
        return state == State.XP_KILL ? 20 * 120 : STATE_TIMEOUT;
    }

    // ==================== 扫描（平台识别） ====================

    private void tickScan() {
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

        BlockPos anvil = findAnvil(playerPos);
        List<String> missing = new ArrayList<>();
        if (in == null) missing.add("输入箱（红石展示框）");
        if (out == null) missing.add("输出箱（红石块展示框）");
        if (anvil == null) missing.add("铁砧（周围 5 格内）");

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
        anvilPos = anvil;
        if (!announced) {
            announced = true;
            lastMissing = "";
            info("已识别附魔平台，开始合成风爆 III 附魔书");
        }
        state = State.PLAN;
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

    /** 双箱的另一半（同 Lotus：按朝向 + 左/右半判断），不是双箱返回 null。 */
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

    /** 玩家周围（x/z ±5、y ±3，同 Lotus 的循环上界）最近的一台铁砧。 */
    private BlockPos findAnvil(BlockPos center) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos min = center.add(-ANVIL_RANGE_H, -ANVIL_RANGE_V, -ANVIL_RANGE_H);
        BlockPos max = center.add(ANVIL_RANGE_H - 1, ANVIL_RANGE_V - 1, ANVIL_RANGE_H - 1);
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            if (!isAnvil(mc.world.getBlockState(pos))) continue;
            double d = pos.getSquaredDistance(center);
            if (d < bestDist) {
                bestDist = d;
                best = pos.toImmutable();
            }
        }
        return best;
    }

    private static boolean isAnvil(BlockState st) {
        return st.isOf(Blocks.ANVIL) || st.isOf(Blocks.CHIPPED_ANVIL) || st.isOf(Blocks.DAMAGED_ANVIL);
    }

    private boolean isContainerBlock(BlockPos pos) {
        if (pos == null || mc.world == null) return false;
        BlockState st = mc.world.getBlockState(pos);
        return isChest(st) || st.getBlock() instanceof ShulkerBoxBlock;
    }

    // ==================== 计划 ====================

    private void tickPlan() {
        int[] inv = countInventoryBooks();
        if (inv[3] > 0) {
            state = State.OUTPUT_GO;
            return;
        }
        int level = WindBurstMergeLogic.pairToMerge(inv);
        if (level > 0) {
            mergeLevel = level;
            state = State.ANVIL_GO;
            return;
        }
        if (!inputCheckedEmpty) {
            state = State.INPUT_GO;
            return;
        }
        if (inv[1] + inv[2] > 0) {
            state = State.RETURN_GO;
            return;
        }
        handleNoWork();
    }

    private void handleNoWork() {
        if (stopWhenEmpty.get()) {
            info("没有能合成的风爆书了，已自动关闭");
            state = State.DONE;
            toggle();
            return;
        }
        waitTicks = WAIT_TICKS;
        state = State.WAIT;
    }

    private void tickWait() {
        if (--waitTicks <= 0) {
            inputCheckedEmpty = false;
            state = State.SCAN;
        }
    }

    // ==================== 输入箱：拿书 ====================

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
    }

    private void tickInputOpen() {
        if (isStorageOpen()) {
            snapshotInput();
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                fail("打不开输入箱（可能被挡住了）");
                return;
            }
            openBlock(inputPos);
            waitTicks = 0;
        }
    }

    /** 打开输入箱后：统计箱内的纯风爆书，决定这次拿哪些槽位（全部 III，或按 planPull 补 I/II）。 */
    private void snapshotInput() {
        ScreenHandler handler = handler();
        if (handler == null) {
            state = State.PLAN;
            return;
        }
        int containerSlots = Math.max(0, handler.slots.size() - 36);
        int[] levels = new int[containerSlots];
        for (int i = 0; i < containerSlots; i++) {
            levels[i] = pureWindBurstLevel(handler.getSlot(i).getStack());
        }
        int[] box = WindBurstMergeLogic.countLevels(levels);
        int[] inv = countInventoryBooks();
        pullSlots.clear();
        pullIndex = 0;
        pendingSlot = -1;
        pendingTicks = 0;
        int room = freeSlots();

        if (box[3] > 0) {
            if (room <= 0) {
                closeScreen();
                fail("背包没有空位，放不下风爆 III 附魔书");
                return;
            }
            pullLevel = 3;
            pullSlots.addAll(WindBurstMergeLogic.pickSlots(levels, 3, Math.min(box[3], room)));
        } else {
            Pull pull = WindBurstMergeLogic.planPull(inv, box);
            if (!pull.has()) {
                inputCheckedEmpty = true;
                closeScreen();
                state = State.PLAN;
                return;
            }
            if (room < pull.count()) {
                closeScreen();
                fail("背包空格不够，至少腾出 %d 个空格再开", pull.count());
                return;
            }
            pullLevel = pull.level();
            pullSlots.addAll(WindBurstMergeLogic.pickSlots(levels, pullLevel, pull.count()));
        }

        inputCheckedEmpty = false;
        if (pullSlots.isEmpty()) {
            inputCheckedEmpty = true;
            closeScreen();
            state = State.PLAN;
            return;
        }
        state = State.INPUT_TAKE;
    }

    private void tickInputTake() {
        ScreenHandler handler = handler();
        if (!isStorageOpen() || handler == null) {
            state = State.PLAN;
            return;
        }
        if (pendingSlot >= 0) {
            ItemStack still = handler.getSlot(pendingSlot).getStack();
            if (!still.isEmpty() && pureWindBurstLevel(still) == pullLevel) {
                if (++pendingTicks > SYNC_TIMEOUT) {
                    closeScreen();
                    fail("背包没空位，输入箱里的书取不出来");
                    return;
                }
                return;
            }
            pendingSlot = -1;
        }
        if (pullIndex >= pullSlots.size()) {
            closeScreen();
            state = State.PLAN;
            return;
        }
        int slot = pullSlots.get(pullIndex++);
        if (slot < 0 || slot >= handler.slots.size()) return;
        if (pureWindBurstLevel(handler.getSlot(slot).getStack()) != pullLevel) return;
        quickMove(slot);
        pendingSlot = slot;
        pendingTicks = 0;
        actionWait = 2;
    }

    // ==================== 铁砧：合成 ====================

    private void tickAnvilGo() {
        if (anvilPos == null) {
            state = State.SCAN;
            return;
        }
        BlockState st = mc.world.getBlockState(anvilPos);
        if (!isAnvil(st)) {
            if (st.isAir()) {
                if (!autoReplaceAnvil.get()) {
                    fail("铁砧被打坏了（自动补放已关闭）");
                    return;
                }
                placeAttempts = 0;
                placeClicked = false;
                state = State.ANVIL_PLACE;
                return;
            }
            fail("铁砧原来的位置被别的方块占了");
            return;
        }

        int[] inv = countInventoryBooks();
        int level = WindBurstMergeLogic.pairToMerge(inv);
        if (level == 0) {
            state = State.PLAN;
            return;
        }
        mergeLevel = level;
        int[] slots = findInventoryBookSlots(level);
        if (slots == null) {
            state = State.PLAN;
            return;
        }
        if (!requireReach(anvilPos, "铁砧")) return;

        // 预检：先在影子铁砧界面里算这次要花几级，不够就先去补经验（不把书放进真铁砧）
        int cost = previewCost(mc.player.getInventory().getStack(slots[0]),
            mc.player.getInventory().getStack(slots[1]));
        if (cost > mc.player.experienceLevel) {
            neededCost = cost;
            beginXpReplenish();
            return;
        }

        bookInvA = slots[0];
        bookInvB = slots[1];
        openBlock(anvilPos);
        state = State.ANVIL_OPEN;
        waitTicks = 0;
        openRetries = 0;
    }

    /** 用影子铁砧界面（syncId -1，不发给服务端）预算两本书合成的经验等级花费。 */
    private int previewCost(ItemStack a, ItemStack b) {
        if (mc.player == null || a == null || b == null) return 0;
        AnvilScreenHandler dummy = new AnvilScreenHandler(-1, mc.player.getInventory());
        dummy.getSlot(AnvilScreenHandler.INPUT_1_ID).setStack(a.copy());
        dummy.getSlot(AnvilScreenHandler.INPUT_2_ID).setStack(b.copy());
        dummy.updateResult();
        return dummy.getLevelCost();
    }

    private void tickAnvilOpen() {
        if (anvilHandler() != null) {
            state = State.ANVIL_PUT;
            actionWait = 1;
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                fail("打不开铁砧（可能被挡住了）");
                return;
            }
            if (anvilPos != null && isAnvil(mc.world.getBlockState(anvilPos))) {
                openBlock(anvilPos);
                waitTicks = 0;
            } else {
                state = State.ANVIL_GO;
            }
        }
    }

    private void tickAnvilPut() {
        AnvilScreenHandler anvil = anvilHandler();
        if (anvil == null) {
            state = State.ANVIL_GO;
            return;
        }
        ItemStack left = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack();
        if (left.isEmpty()) {
            int idx = findInventoryBook(mergeLevel);
            if (idx < 0) {
                closeScreen();
                state = State.PLAN;
                return;
            }
            bookInvA = idx;
            quickMove(playerSlotId(anvil, idx));
            actionWait = 2;
            return;
        }
        ItemStack right = anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack();
        if (right.isEmpty()) {
            int idx = findInventoryBook(mergeLevel);
            if (idx < 0) {
                closeScreen();
                state = State.PLAN;
                return;
            }
            bookInvB = idx;
            quickMove(playerSlotId(anvil, idx));
            actionWait = 2;
            return;
        }
        if (pureWindBurstLevel(left) != mergeLevel || pureWindBurstLevel(right) != mergeLevel) {
            beginRecall("铁砧里的书不对，已停止（可能被别的操作动过）");
            return;
        }
        state = State.ANVIL_CHECK;
    }

    private void tickAnvilCheck() {
        AnvilScreenHandler anvil = anvilHandler();
        if (anvil == null) {
            state = State.ANVIL_GO;
            return;
        }
        ItemStack left = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack();
        ItemStack right = anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack();
        if (left.isEmpty() || right.isEmpty()) {
            if (stateTicks > SYNC_TIMEOUT) state = State.ANVIL_PUT;
            return;
        }

        int expect = WindBurstMergeLogic.mergeResult(mergeLevel, mergeLevel);
        if (expect == 0) {
            beginRecall("风爆书等级不对，无法继续合成");
            return;
        }
        ItemStack result = anvil.getSlot(AnvilScreenHandler.OUTPUT_ID).getStack();
        if (result.isEmpty() || pureWindBurstLevel(result) != expect) {
            if (stateTicks < SYNC_TIMEOUT) return;
            beginRecall("铁砧没能合出风爆 " + levelName(expect) + "（可能过于昂贵）");
            return;
        }

        int cost = anvil.getLevelCost();
        if (cost > mc.player.experienceLevel) {
            // 预检没拦住（极少见）：先把书安全拿回背包，再补经验
            neededCost = cost;
            beginRecall(null);
            return;
        }

        quickMove(AnvilScreenHandler.OUTPUT_ID);
        actionWait = 2;
        state = State.ANVIL_TAKEN;
    }

    private void tickAnvilTaken() {
        AnvilScreenHandler anvil = anvilHandler();
        if (anvil == null) {
            state = State.PLAN;
            return;
        }
        boolean inputsEmpty = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack().isEmpty()
            && anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack().isEmpty();
        if (!inputsEmpty) {
            if (stateTicks > SYNC_TIMEOUT) {
                closeScreen();
                state = State.PLAN;
            }
            return;
        }
        // 同屏还有能合的一对就接着合，不来回开关界面
        int[] inv = countInventoryBooks();
        int level = WindBurstMergeLogic.pairToMerge(inv);
        if (level > 0) {
            mergeLevel = level;
            bookInvA = -1;
            bookInvB = -1;
            state = State.ANVIL_PUT;
            return;
        }
        closeScreen();
        state = State.PLAN;
    }

    /** 进 ANVIL_RECALL 前记下原因：null = 取完书去补经验；非 null = 取完书报这句错并停止。 */
    private void beginRecall(String failMessage) {
        recallFailMessage = failMessage;
        recallStep = 0;
        state = State.ANVIL_RECALL;
    }

    /** 用 PICKUP 点击把铁砧里两本书拿回原来那两个背包格（关界面前必须清空，否则书会掉地上）。 */
    private void tickAnvilRecall() {
        AnvilScreenHandler anvil = anvilHandler();
        if (anvil == null) {
            finishRecall();
            return;
        }
        ItemStack left = anvil.getSlot(AnvilScreenHandler.INPUT_1_ID).getStack();
        ItemStack right = anvil.getSlot(AnvilScreenHandler.INPUT_2_ID).getStack();
        if (recallStep == 0 && !left.isEmpty()) {
            int dest = recallDestination(bookInvA);
            if (dest < 0) {
                closeScreen();
                fail("背包没有空位，铁砧里的书拿不回来");
                return;
            }
            click(AnvilScreenHandler.INPUT_1_ID, 0, SlotActionType.PICKUP);
            click(playerSlotId(anvil, dest), 0, SlotActionType.PICKUP);
            recallStep = 1;
            actionWait = 3;
            return;
        }
        if (recallStep <= 1 && !right.isEmpty()) {
            int dest = recallDestination(bookInvB);
            if (dest < 0) {
                closeScreen();
                fail("背包没有空位，铁砧里的书拿不回来");
                return;
            }
            click(AnvilScreenHandler.INPUT_2_ID, 0, SlotActionType.PICKUP);
            click(playerSlotId(anvil, dest), 0, SlotActionType.PICKUP);
            recallStep = 2;
            actionWait = 3;
            return;
        }
        if (left.isEmpty() && right.isEmpty()) {
            closeScreen();
            finishRecall();
            return;
        }
        if (stateTicks > 60) {
            closeScreen();
            fail("把书从铁砧里拿出来失败，已停止");
        }
    }

    private void finishRecall() {
        String message = recallFailMessage;
        recallFailMessage = null;
        if (message != null) {
            fail(message);
            return;
        }
        beginXpReplenish();
    }

    private int recallDestination(int preferred) {
        PlayerInventory inv = mc.player.getInventory();
        if (preferred >= 0 && preferred < 36 && inv.getStack(preferred).isEmpty()) return preferred;
        for (int i = 0; i < 36; i++) {
            if (inv.getStack(i).isEmpty()) return i;
        }
        return -1;
    }

    /** 铁砧位置是空气时：从背包拿铁砧，往「原位置下方那格」的顶面放（同紫颂果打印机放方块的做法）。 */
    private void tickAnvilPlace() {
        if (anvilPos == null) {
            state = State.SCAN;
            return;
        }
        BlockState cur = mc.world.getBlockState(anvilPos);
        if (isAnvil(cur)) {
            state = State.ANVIL_GO;
            return;
        }
        if (!cur.isAir()) {
            fail("铁砧位置被别的方块占了");
            return;
        }
        if (!autoReplaceAnvil.get()) {
            fail("铁砧被打坏了（自动补放已关闭）");
            return;
        }

        if (!mc.player.getMainHandStack().isOf(Items.ANVIL)) {
            FindItemResult hot = InvUtils.findInHotbar(Items.ANVIL);
            if (hot.found()) {
                selectSlot(hot.slot());
                actionWait = 2;
                return;
            }
            FindItemResult bag = InvUtils.find(Items.ANVIL);
            if (!bag.found()) {
                fail("背包里没有铁砧，补不了");
                return;
            }
            int empty = findEmptyHotbarSlot();
            int target = empty >= 0 ? empty : mc.player.getInventory().getSelectedSlot();
            InvUtils.move().from(bag.slot()).toHotbar(target);
            actionWait = 2;
            return;
        }

        if (!requireReach(anvilPos, "铁砧位置")) return;
        if (!placeClicked) {
            placeClicked = true;
            placeAttempts++;
            BlockClicker.clickBlock(anvilPos.down(), Direction.UP, true, Hand.MAIN_HAND);
            actionWait = 8;
            return;
        }
        if (placeAttempts >= 3) {
            fail("铁砧补放失败（原位置下方那格要能放方块）");
            return;
        }
        placeClicked = false;
    }

    // ==================== 输出箱：送风爆 III ====================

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
        pendingSlot = -1;
        pendingTicks = 0;
    }

    private void tickOutputOpen() {
        if (isStorageOpen()) {
            state = State.OUTPUT_PUT;
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                fail("打不开输出箱（可能被挡住了）");
                return;
            }
            openBlock(outputPos);
            waitTicks = 0;
        }
    }

    private void tickOutputPut() {
        ScreenHandler handler = handler();
        if (!isStorageOpen() || handler == null) {
            state = State.PLAN;
            return;
        }
        if (pendingSlot >= 0) {
            ItemStack still = mc.player.getInventory().getStack(pendingSlot);
            if (pureWindBurstLevel(still) == 3) {
                if (++pendingTicks > SYNC_TIMEOUT) {
                    closeScreen();
                    fail("风爆 III 书放不进输出箱（可能满了）");
                    return;
                }
                return;
            }
            pendingSlot = -1;
        }
        int idx = findInventoryBook(3);
        if (idx < 0) {
            closeScreen();
            state = State.PLAN;
            return;
        }
        quickMove(playerSlotId(handler, idx));
        pendingSlot = idx;
        pendingTicks = 0;
        actionWait = 2;
    }

    // ==================== 输入箱：余书放回 ====================

    private void tickReturnGo() {
        if (!isContainerBlock(inputPos)) {
            state = State.SCAN;
            return;
        }
        if (!requireReach(inputPos, "输入箱")) return;
        openBlock(inputPos);
        state = State.RETURN_OPEN;
        waitTicks = 0;
        openRetries = 0;
        pendingSlot = -1;
        pendingTicks = 0;
    }

    private void tickReturnOpen() {
        if (isStorageOpen()) {
            state = State.RETURN_PUT;
            return;
        }
        if (++waitTicks > OPEN_TIMEOUT) {
            if (++openRetries > OPEN_RETRIES) {
                fail("打不开输入箱（可能被挡住了）");
                return;
            }
            openBlock(inputPos);
            waitTicks = 0;
        }
    }

    private void tickReturnPut() {
        ScreenHandler handler = handler();
        if (!isStorageOpen() || handler == null) {
            handleNoWork();
            return;
        }
        if (pendingSlot >= 0) {
            int lv = pureWindBurstLevel(mc.player.getInventory().getStack(pendingSlot));
            if (lv == 1 || lv == 2) {
                if (++pendingTicks > SYNC_TIMEOUT) {
                    closeScreen();
                    fail("余书放不回输入箱（可能满了）");
                    return;
                }
                return;
            }
            pendingSlot = -1;
        }
        int idx = findInventoryLeftoverBook();
        if (idx < 0) {
            closeScreen();
            handleNoWork();
            return;
        }
        quickMove(playerSlotId(handler, idx));
        pendingSlot = idx;
        pendingTicks = 0;
        actionWait = 2;
    }

    // ==================== 补经验 ====================

    private void beginXpReplenish() {
        if (xpSource.get() == XpSource.BOTTLES) {
            xpLastLevel = mc.player.experienceLevel;
            xpNoProgressTicks = 0;
            state = State.XP_BOTTLES;
            return;
        }
        if (!enableKillAura()) {
            fail("找不到 FO 杀戮光环模块，没法刷经验塔");
            return;
        }
        info("等级不够（需要 %d 级），已开 FO 杀戮光环刷经验塔", neededCost);
        state = State.XP_KILL;
    }

    private void tickXpBottles() {
        if (mc.player.experienceLevel >= neededCost) {
            state = State.ANVIL_GO;
            return;
        }
        if (mc.player.experienceLevel != xpLastLevel) {
            xpLastLevel = mc.player.experienceLevel;
            xpNoProgressTicks = 0;
        } else if (++xpNoProgressTicks > 20 * 30) {
            fail("扔了 30 秒附魔之瓶等级没涨（检查背包里有没有附魔之瓶）");
            return;
        }

        FindItemResult hotbar = InvUtils.findInHotbar(Items.EXPERIENCE_BOTTLE);
        if (hotbar.found()) {
            if (mc.player.getInventory().getSelectedSlot() != hotbar.slot()) {
                selectSlot(hotbar.slot());
            }
            mc.player.setPitch(90.0f);
            if (!mc.player.getMainHandStack().isOf(Items.EXPERIENCE_BOTTLE)) return;
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            actionWait = Math.max(3, xpThrowDelay.get());
            return;
        }
        FindItemResult bag = InvUtils.find(Items.EXPERIENCE_BOTTLE);
        if (bag.found()) {
            int empty = findEmptyHotbarSlot();
            int target = empty >= 0 ? empty : mc.player.getInventory().getSelectedSlot();
            InvUtils.move().from(bag.slot()).toHotbar(target);
            actionWait = 2;
            return;
        }
        fail("缺少附魔之瓶（背包和快捷栏里都没找到）");
    }

    private void tickXpKill() {
        if (mc.player.experienceLevel >= neededCost) {
            releaseKillAura();
            state = State.ANVIL_GO;
            return;
        }
        if (killAuraOwned) {
            FOKillAura ka = Modules.get().get(FOKillAura.class);
            if (ka != null && !ka.isActive()) ka.toggle();
        }
    }

    private boolean enableKillAura() {
        FOKillAura ka = Modules.get().get(FOKillAura.class);
        if (ka == null) return false;
        if (!ka.isActive()) {
            ka.toggle();
            killAuraOwned = true;
        } else {
            killAuraOwned = false;
        }
        return true;
    }

    private void releaseKillAura() {
        if (!killAuraOwned) return;
        killAuraOwned = false;
        FOKillAura ka = Modules.get().get(FOKillAura.class);
        if (ka != null && ka.isActive()) ka.toggle();
    }

    private void selectSlot(int slot) {
        if (mc.player.getInventory().getSelectedSlot() == slot) return;
        mc.player.getInventory().setSelectedSlot(slot);
        mc.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slot));
    }

    // ==================== 背包 / 附魔书判定 ====================

    /** 纯风爆附魔书的等级；不是附魔书、带别的附魔、等级不在 1~3 一律返回 0。 */
    private static int pureWindBurstLevel(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.isOf(Items.ENCHANTED_BOOK)) return 0;
        ItemEnchantmentsComponent ench = EnchantmentHelper.getEnchantments(stack);
        int level = 0;
        for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : ench.getEnchantmentEntries()) {
            if (!entry.getKey().matchesKey(Enchantments.WIND_BURST)) return 0;
            level = entry.getIntValue();
        }
        return level >= 1 && level <= WindBurstMergeLogic.MAX_LEVEL ? level : 0;
    }

    private static String levelName(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> String.valueOf(level);
        };
    }

    private int[] countInventoryBooks() {
        int[] counts = new int[WindBurstMergeLogic.MAX_LEVEL + 1];
        for (int i = 0; i < 36; i++) {
            int level = pureWindBurstLevel(mc.player.getInventory().getStack(i));
            if (level > 0) counts[level]++;
        }
        return counts;
    }

    private int findInventoryBook(int level) {
        for (int i = 0; i < 36; i++) {
            if (pureWindBurstLevel(mc.player.getInventory().getStack(i)) == level) return i;
        }
        return -1;
    }

    /** 背包里指定等级的两本书所在格（够两本返回 {a, b}，否则 null）。 */
    private int[] findInventoryBookSlots(int level) {
        int a = -1;
        for (int i = 0; i < 36; i++) {
            if (pureWindBurstLevel(mc.player.getInventory().getStack(i)) != level) continue;
            if (a < 0) {
                a = i;
            } else {
                return new int[]{a, i};
            }
        }
        return null;
    }

    private int findInventoryLeftoverBook() {
        for (int i = 0; i < 36; i++) {
            int level = pureWindBurstLevel(mc.player.getInventory().getStack(i));
            if (level == 1 || level == 2) return i;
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

    private AnvilScreenHandler anvilHandler() {
        return handler() instanceof AnvilScreenHandler anvil ? anvil : null;
    }

    private boolean isContainerOpen() {
        if (mc.player == null || mc.currentScreen == null) return false;
        if (!(mc.currentScreen instanceof HandledScreen<?>)) return false;
        ScreenHandler handler = handler();
        return handler != null && handler != mc.player.playerScreenHandler;
    }

    private boolean isStorageOpen() {
        // 本模块只开箱子/潜影盒，容器界面就是存储界面
        return isContainerOpen();
    }

    private boolean stateExpectsGui() {
        return switch (state) {
            case INPUT_OPEN, INPUT_TAKE, OUTPUT_OPEN, OUTPUT_PUT, RETURN_OPEN, RETURN_PUT,
                 ANVIL_OPEN, ANVIL_PUT, ANVIL_CHECK, ANVIL_TAKEN, ANVIL_RECALL -> true;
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