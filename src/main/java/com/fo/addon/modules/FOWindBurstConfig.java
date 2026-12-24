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

public abstract class FOWindBurstConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected FOWindBurstConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }
/** 手长 4.5 格（和炼药大管家一致：眼睛到目标方块包围盒最近点的距离）。 */
static final double REACH = 4.5;
/** 展示框扫描范围（玩家碰撞箱向外扩 6 格，同 Lotus）。 */
static final double FRAME_SCAN = 6.0;
/** 铁砧扫描范围：x/z ±5、y ±3（同 Lotus 的 HeBlockUtils.a(5, 3, pos)）。 */
static final int ANVIL_RANGE_H = 5;
static final int ANVIL_RANGE_V = 3;
/** 没有可合的书、且不自动关闭时，隔多久回看一次输入箱。 */
static final int WAIT_TICKS = 100;
/** 开容器界面最多等几刻。 */
static final int OPEN_TIMEOUT = 40;
/** 开容器界面失败最多重试几次。 */
static final int OPEN_RETRIES = 3;
/** 点击后等界面同步最多几刻。 */
static final int SYNC_TIMEOUT = 20;
/** 普通状态卡死看门狗：30 秒。 */
static final int STATE_TIMEOUT = 20 * 30;

MinecraftClient mc = MinecraftClient.getInstance();
SettingGroup sgGeneral = settings.getDefaultGroup();

// ==================== 设置 ====================

public enum XpSource {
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

Setting<XpSource> xpSource = sgGeneral.add(new EnumSetting.Builder<XpSource>()
    .name("经验来源")
    .description("铁砧等级不够时怎么补经验：开杀戮光环补经验。")
    .defaultValue(XpSource.KILL_AURA)
    .build());

Setting<Boolean> autoReplaceAnvil = sgGeneral.add(new BoolSetting.Builder()
    .name("自动补放铁砧")
    .description("铁砧位置空了就从背包拿铁砧补上（原位置下方那格要能放方块）。")
    .defaultValue(true)
    .build());

Setting<Boolean> stopWhenEmpty = sgGeneral.add(new BoolSetting.Builder()
    .name("无书可合时自动关闭")
    .description("输入箱和背包都没有能凑对的风爆书时自动关闭；关掉则每 5 秒回看一次输入箱。")
    .defaultValue(true)
    .build());

// ==================== 运行期 ====================

enum State {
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
    XP_KILL,
    WAIT,
    DONE
}

State state = State.SCAN;
State lastState = null;
int stateTicks;

// 平台位置
BlockPos inputPos;
BlockPos outputPos;
BlockPos anvilPos;
boolean announced;
String lastMissing = "";

// 通用计时
int closeWait;
int actionWait;
int waitTicks;
int openRetries;
int reachWarnTicks;
boolean reachWarned;

// 输入箱
boolean inputCheckedEmpty;
List<Integer> pullSlots = new ArrayList<>();
int pullLevel;
int pullIndex;
int pendingSlot = -1;
int pendingTicks;

// 铁砧
int mergeLevel;
int bookInvA = -1;
int bookInvB = -1;
boolean placeClicked;
int placeAttempts;
int recallStep;
String recallFailMessage;

// 经验
int neededCost;
boolean killAuraOwned;
}
