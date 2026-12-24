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


/**
 * FO 风暴三合成 —— 自动把风爆 I / II 附魔书在铁砧合成为风爆 III 附魔书。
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
 * 铁砧等级不够就去补经验（自动开彗星端杀戮光环刷经验塔）；
 * 背包剩下凑不成对的余书会塞回输入箱，最后没有可合的自动关闭（可在设置里关掉，改成每 5 秒回看输入箱）。
 *
 * <p><b>铁砧花费预检</b>：开铁砧界面之前先用一个影子 {@link AnvilScreenHandler} 算好这次要花几级，
 * 等级不够就直接先去补经验，不把书放进铁砧（原版关掉铁砧界面时，槽里的书会掉在地上）。
 * 万一实界面的花费还是超过等级，用 PICKUP 点击把两本书拿回原背包格再关界面去补经验。
 *
 * <p>只认<b>纯风爆</b>附魔书：带别的附魔、或不是附魔书的物品一律不碰；风爆 III 已满级，不再参与合成。
 */
public class FOWindBurstSynthesis extends FOWindBurstOutput {

public FOWindBurstSynthesis() {
    super(AddonTemplate.CATEGORY, "FO 风暴三合成",
        "自动把风爆 I/II 附魔书在铁砧合成成风爆 III 附魔书。");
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
    killAuraOwned = false;
}

@Override
public void onDeactivate() {
    releaseKillAura();
}

// ==================== 主循环 ====================

@EventHandler
void onTick(TickEvent.Post event) {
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
    } else if (state != State.SCAN && state != State.WAIT && state != State.DONE) {
        if (++stateTicks > watchdogLimit()) {
            fail(state == State.XP_KILL
                ? "等了 2 分钟等级还不够（杀戮光环没在打怪？）"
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
        case XP_KILL -> tickXpKill();
        case WAIT -> tickWait();
        case DONE -> {
        }
    }
}
}
