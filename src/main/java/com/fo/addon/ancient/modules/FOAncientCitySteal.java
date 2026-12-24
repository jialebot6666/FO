package com.fo.addon.ancient.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientChestExtractor;
import com.fo.addon.ancient.core.AncientCityBiomeCheck;
import com.fo.addon.ancient.core.AncientChestStore;
import com.fo.addon.ancient.core.AncientEnchantData;
import com.fo.addon.ancient.core.AncientGeometry;
import com.fo.addon.ancient.core.AncientJigsawSimulator;
import com.fo.addon.ancient.core.AncientLootEvaluator;
import com.fo.addon.ancient.core.AncientLootTable;
import com.fo.addon.ancient.core.AncientOpenedChestPolicy;
import com.fo.addon.ancient.core.AncientResourceSource;
import com.fo.addon.ancient.core.AncientSearchLogic;
import com.fo.addon.ancient.core.AncientSeedStore;
import com.fo.addon.ancient.core.AncientStealStats;
import com.fo.addon.ancient.core.FoundChest;
import com.fo.addon.ancient.core.GameVersionOption;
import com.fo.addon.ancient.core.LootTarget;
import com.fo.addon.ancient.core.StealStatsFile;
import com.fo.addon.ancient.core.XaeroWaypointBridge;
import com.fo.addon.utils.AncientCityLocatorLogic;
import com.fo.addon.utils.AncientStealLogic;
import com.fo.addon.utils.StealStatsSetting;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import meteordevelopment.meteorclient.events.packets.InventoryEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.ItemListSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.LootableContainerBlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Heightmap;

public abstract class FOAncientCitySteal extends FOAncientCityUtil {
    protected FOAncientCitySteal(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ==================== 自动偷取（V6.25）====================

/**
 * 自动偷取：服务端把容器内容同步过来时，快照「该偷哪些槽位」。
 *
 * <p>触发点对齐彗星端（它也是监听 {@code InventoryEvent}，而不是每 tick 扫容器）——
 * 这样天然避开「刚开箱、槽位还是空的」那一刻：内容同步事件到达时物品已经在客户端了，
 * 不会把「还没同步」误判成「箱子里没有目标物品」。
 */
@EventHandler
void onInventory(InventoryEvent event) {
    if (!autoStealSetting.get()) return;
    if (mc.player == null || mc.world == null) return;
    if (!(mc.currentScreen instanceof HandledScreen<?>)) return;
    if (mc.currentScreen instanceof InventoryScreen) return;   // 玩家自己的背包不算容器

    ScreenHandler handler = mc.player.currentScreenHandler;
    if (handler == null || handler == mc.player.playerScreenHandler) return;
    if (event.packet.syncId() != handler.syncId) return;       // 不是当前这个界面的同步包

    // 只偷箱子（V6.26）：判断依据复用本模块「刚打开的是哪个方块」那一套
    // （上一 tick 的准星指向 + 时效窗口）——这样偷取与「已开检测」永远指同一个方块。
    // 彗星端原版不判容器，实测会把用户存在潜影盒里的物资一起取走，这里收紧。
    // 判定保守：依据缺失/过期 → 不偷（宁可漏，也不能误偷自己的储物盒）。
    boolean targetKnown = lastTargetedBlock != null
        && tickCounter - lastTargetedAtTick <= TARGET_FRESH_TICKS;
    boolean isChest = targetKnown
        && mc.world.getBlockState(lastTargetedBlock).getBlock() instanceof ChestBlock;
    if (!AncientStealLogic.shouldScanContainer(targetKnown, isChest)) {
        debug("自动偷取：打开的不是箱子，跳过（"
            + (targetKnown ? "识别为其他容器" : "拿不到方块依据") + "）");
        return;
    }

    // V6.7p21：只偷本模块搜索命中的箱子（默认开）。开自家仓库 / 村庄箱子时不再顺手取走。
    if (stealOnlyHitsSetting.get() && !isSearchHit(lastTargetedBlock)) {
        if (!hasAnySearchRecord()) {
            if (!warnedNoSearchRecord) {
                warnedNoSearchRecord = true;
                info("自动偷取已开启「只偷搜索命中的箱子」，但当前没有任何搜索记录，已跳过这个箱子；"
                    + "请先搜索一次，或在设置里关闭该选项");
            }
        } else {
            debug("自动偷取：这个箱子不在搜索命中记录里，跳过");
        }
        return;
    }

    // 容器区 = 除玩家背包 36 格（主背包 27 + 快捷栏 9）之外的槽位
    int playerInvStart = Math.max(0, handler.slots.size() - 36);
    List<Integer> hit = new ArrayList<>();
    for (int i = 0; i < playerInvStart; i++) {
        ItemStack stack = handler.getSlot(i).getStack();
        if (stack.isEmpty()) continue;
        boolean inList = stealItemsSetting.get().contains(stack.getItem());
        int swift = AncientStealLogic.swiftSneakLevel(bookEnchantLevels(stack));
        if (AncientStealLogic.shouldSteal(inList, swift, swiftSneakMinLevelSetting.get())) {
            hit.add(i);
        }
    }
    if (hit.isEmpty()) return;

    // 换了容器（syncId 变了）说明上一个容器已经关掉：它的最后一次点击没法再核对，
    // 按乐观口径计入累计统计，别把那次漏掉
    if (stealQueueSyncId != handler.syncId) {
        commitPendingStealOptimistically();
    }

    stealQueue.clear();
    stealQueue.addAll(hit);
    stealQueueSyncId = handler.syncId;
    stealDelayTimer = Math.max(0, stealInitDelaySetting.get());
    stealSummary.clear();
    debug("自动偷取：命中 " + hit.size() + " 个槽位");
}

/**
 * 逐个取走队列里的槽位（客户端线程，每刻最多取一组）。
 *
 * <p>界面被关掉或换成别的容器 → 整队丢弃：彗星端原版 {@code moveSlots} 每一步也都要重查界面，
 * 这里做同一件事，避免「对着已经关掉的界面点槽位」。
 *
 * <p>每次开头先结算上一刻那次点击（{@link #verifyPendingSteal}），所以队列排空后还要再跑
 * 一刻才能真正收尾——这也是这里不能简单地「队列空就 return」的原因。
 */
void processStealQueue() {
    if (stealQueue.isEmpty() && pendingStealSlot < 0) return;   // 没活干

    ScreenHandler handler = mc.player == null ? null : mc.player.currentScreenHandler;
    boolean sameScreen = mc.currentScreen instanceof HandledScreen<?>
        && handler != null && handler.syncId == stealQueueSyncId;
    if (!sameScreen) {
        abortStealQueue();      // 界面关了/换容器了
        return;
    }

    // 结算上一刻的点击：只有槽位真的空了才计入累计统计（背包满时点击不生效，不能虚记）
    verifyPendingSteal(handler);

    if (stealQueue.isEmpty()) {
        reportStealSummary();   // 队列已空且无待核对 → 本轮结束
        return;
    }
    if (stealDelayTimer > 0) {
        stealDelayTimer--;
        return;
    }

    int slotId = stealQueue.poll();
    ItemStack stack = handler.getSlot(slotId).getStack();
    if (!stack.isEmpty()) {
        stealSummary.merge(stack.getName().getString(), stack.getCount(), Integer::sum);
        rememberPendingSteal(slotId, stack);
        InvUtils.shiftClick().slotId(slotId);   // 整组挪进背包（对应彗星端的 shiftClick）
    }

    int bound = stealRandomDelaySetting.get();
    stealDelayTimer = AncientStealLogic.delayTicks(stealDelaySetting.get(), bound,
        bound > 0 ? ThreadLocalRandom.current().nextInt(0, bound) : 0);
}

/** 记下这次点击动了哪个槽位、里面原本是什么，供下一刻核对。 */
void rememberPendingSteal(int slotId, ItemStack stack) {
    pendingStealSlot = slotId;
    pendingStealCount = stack.getCount();
    pendingStealItemId = Registries.ITEM.getId(stack.getItem()).toString();
    int swift = AncientStealLogic.swiftSneakLevel(bookEnchantLevels(stack));
    pendingStealBookEnchantId = swift > 0 ? AncientStealStats.SWIFT_SNEAK_ID : null;
    pendingStealBookLevel = swift;
}

/**
 * 核对上一次点击是否真的把东西取走了，真取到才计入累计统计。
 *
 * <p>shift 点击是**整组**挪走，所以：槽位变空（或数量变少）= 取到了；数量没变 = 没生效
 * （典型是背包满了），此时不记账。
 */
void verifyPendingSteal(ScreenHandler handler) {
    if (pendingStealSlot < 0) return;
    int slot = pendingStealSlot;
    int amount = pendingStealCount;
    String itemId = pendingStealItemId;
    String bookEnchantId = pendingStealBookEnchantId;
    int bookLevel = pendingStealBookLevel;
    clearPendingSteal();

    if (handler == null || slot >= handler.slots.size()) return;
    ItemStack now = handler.getSlot(slot).getStack();
    int left = now.isEmpty() ? 0 : now.getCount();
    int taken = Math.max(0, amount - left);
    if (taken <= 0) return;

    AncientStealStats stats = AncientStealStats.get();
    if (bookEnchantId != null && bookLevel > 0) {
        // 附魔书单独按「附魔 + 等级」计，不混进物品计数里
        stats.addBook(bookEnchantId, bookLevel, taken);
    } else if (itemId != null) {
        stats.addItem(itemId, taken);
    }
    stealStatsDirty = true;
}

/** 界面已经关掉、没法再核对：这次点击按「已经取到」乐观计入（点击早已发出，绝大多数都生效）。 */
void commitPendingStealOptimistically() {
    if (pendingStealSlot < 0) return;
    String itemId = pendingStealItemId;
    String bookEnchantId = pendingStealBookEnchantId;
    int bookLevel = pendingStealBookLevel;
    int amount = pendingStealCount;
    clearPendingSteal();

    AncientStealStats stats = AncientStealStats.get();
    if (bookEnchantId != null && bookLevel > 0) {
        stats.addBook(bookEnchantId, bookLevel, amount);
    } else if (itemId != null) {
        stats.addItem(itemId, amount);
    }
    stealStatsDirty = true;
}

void clearPendingSteal() {
    pendingStealSlot = -1;
    pendingStealItemId = null;
    pendingStealBookEnchantId = null;
    pendingStealBookLevel = 0;
    pendingStealCount = 0;
}

/** 累计统计有改动就落盘（跨重启保留）。失败不影响游戏，下次还会再试。 */
void saveStealStatsIfDirty() {
    if (!stealStatsDirty) return;
    if (StealStatsFile.save(AncientStealStats.get())) {
        stealStatsDirty = false;
    } else {
        debug("累计统计落盘失败，稍后重试");
    }
}

/** 界面关掉/换容器：丢弃队列，并把已取到的战果先汇报掉（不丢信息）。 */
void abortStealQueue() {
    // 界面已经关了，没法再核对最后一次点击 —— 按乐观口径计入累计统计
    commitPendingStealOptimistically();
    stealQueue.clear();
    stealQueueSyncId = -1;
    reportStealSummary();
}

/** 汇报本轮偷取战果（物品名 + 个数），并顺手把累计统计落盘。 */
void reportStealSummary() {
    if (!stealSummary.isEmpty()) {
        StringBuilder sb = new StringBuilder();
        stealSummary.forEach((name, count) -> {
            if (!sb.isEmpty()) sb.append("、");
            sb.append(name).append("×").append(count);
        });
        info("自动偷取完成：" + sb);
        stealSummary.clear();
    }
    saveStealStatsIfDirty();
}

/** 该物品堆的附魔（附魔 ID → 等级）；非附魔书返回空表。 */
Map<String, Integer> bookEnchantLevels(ItemStack stack) {
    if (!stack.isOf(Items.ENCHANTED_BOOK)) return Map.of();
    ItemEnchantmentsComponent enchantments = EnchantmentHelper.getEnchantments(stack);
    Map<String, Integer> out = new HashMap<>();
    for (Object2IntMap.Entry<RegistryEntry<Enchantment>> entry : enchantments.getEnchantmentEntries()) {
        entry.getKey().getKey().ifPresent(key -> out.put(key.getValue().toString(), entry.getIntValue()));
    }
    return out;
}
}
