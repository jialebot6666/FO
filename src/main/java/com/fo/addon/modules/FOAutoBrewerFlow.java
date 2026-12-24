package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.BlockClicker;
import com.fo.addon.utils.BrewPotionChain;
import com.fo.addon.utils.BrewPotionChain.Batch;
import com.fo.addon.utils.BrewPotionChain.Family;
import com.fo.addon.utils.BrewPotionChain.Variant;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public abstract class FOAutoBrewerFlow extends FOAutoBrewerScan {
    protected FOAutoBrewerFlow(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

// ---------- 启动 ----------

void startRun() {
    pendingStart = false;
    state = State.WAIT_SCAN;
    scanCooldown = 0;
    waitTicks = 0;
    jobs.clear();
}

/** 扫描阶段：一直重扫，直到「酿造台 + 水瓶桶 + 所有材料容器」都扫到才开始干活。 */
void tickWaitScan() {
    if (site == null) {
        if (scanCooldown <= 0) scan();
        return;
    }

    List<String> missing = missingForStart();
    if (missing.isEmpty()) {
        lastMissingNotice = "";
        state = State.SCAN;
        return;
    }

    // 缺什么材料/位置就在聊天栏报一次（清单变了才再报，避免每 tick 刷屏）
    String key = String.join("、", missing);
    if (!key.equals(lastMissingNotice)) {
        lastMissingNotice = key;
        warning("缺少材料/位置：%s（补好后会自动继续）", key);
    }
}

/** 开始前必须已经扫到的位置；返回缺失项（空 = 齐了）。 */
List<String> missingForStart() {
    List<String> missing = new ArrayList<>();
    if (jobs.isEmpty()) missing.add("酿造台");

    if (site != null) {
        if (site.waterBarrel() == null) missing.add("水瓶展示框对应的木桶");

        Batch batch = batch();
        Item base = BrewPotionChain.baseIngredient(batch.family());
        if (!site.materialContainers().containsKey(Items.NETHER_WART)) {
            missing.add("「地狱疣」展示框对应的容器");
        }
        if (!site.materialContainers().containsKey(base)) {
            missing.add("「" + BrewPotionChain.name(base) + "」展示框对应的容器");
        }
        Item variant = BrewPotionChain.variantIngredient(batch);
        if (variant != null && !site.materialContainers().containsKey(variant)) {
            missing.add("「" + BrewPotionChain.name(variant) + "」展示框对应的容器");
        }
        if (splash() && !site.materialContainers().containsKey(Items.GUNPOWDER)) {
            missing.add("「火药」展示框对应的容器");
        }
    } else {
        missing.add("扫描结果");
    }
    return missing;
}

Batch batch() {
    Family family = switch (target.get()) {
        case TURTLE_MASTER -> Family.TURTLE_MASTER;
        case STRENGTH -> Family.STRENGTH;
        case FIRE_RESISTANCE -> Family.FIRE_RESISTANCE;
    };
    Variant variant;
    if (family == Family.FIRE_RESISTANCE) {
        variant = switch (fireVariantMode.get()) {
            case BASE -> Variant.BASE;
            case LONG -> Variant.LONG;
        };
    } else {
        variant = switch (variantMode.get()) {
            case BASE -> Variant.BASE;
            case STRONG -> Variant.STRONG;
            case LONG -> Variant.LONG;
        };
    }
    return new Batch(family, variant);
}

/** 清空一台的任务状态，让它可以从头再酿一批。 */
void resetJob(StandJob job) {
    job.phase = 0;
    job.brewing = false;
    job.pendingNext = false;
    job.skipped = false;
    job.done = false;
    job.dueMs = 0;
    job.lastCheckMs = 0;
    job.lastBrewTime = -1;
    job.brewStartMs = 0;
    job.totalBrewMs = 0;
    job.fuelWaitTicks = 0;
    job.fuelWarned = false;
}

void finishRun() {
    state = State.DONE;
    if (autoDisable.get() && runMode.get() == RunMode.ONCE) toggle();
}

void fail(String message, Object... args) {
    // 聊天日志已按用户要求全部关闭（失败仍会停止模块）
    state = State.FAILED;
    toggle();
}
}
