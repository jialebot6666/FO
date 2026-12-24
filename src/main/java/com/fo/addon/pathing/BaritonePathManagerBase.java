package com.fo.addon.pathing;

import com.fo.addon.vault.BaritoneBuildPlan;
import com.fo.addon.pathing.IPathManager.BuildOutcome;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.VaultGuardLogic;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.VaultBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3i;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

public abstract class BaritonePathManagerBase {
Object baritone;
Method pathingBehaviorM;
Method isPathingM;
Method cancelEverythingM;
Method customGoalProcessM;
Method setGoalAndPathM;
Method mineProcessM;
Method mineM;
Method followProcessM;
Method pickupM;
Constructor<?> goalXZCtor;
Constructor<?> goalGetToBlockCtor;
Constructor<?> goalNearCtor;
Object builderProcess;
Method builderBuildM;
Method builderIsActiveM;
Method builderIsPausedM;
Method builderPauseM;
Class<?> schematicClass;
boolean building;

/** 去起点/去当前面期间备份的 Baritone 设置；key 是 Settings 字段名。 */
Map<String, Object[]> tunnelBackup = new LinkedHashMap<>();
boolean tunnelActive;
Boolean allowPlaceBackup;

/** 备份一次 Baritone 设置（同名只备份第一次，避免重复 begin 叠加）。 */
void backupTunnelSetting(Object settings, String fieldName) {
    if (tunnelBackup.containsKey(fieldName)) {
        return;
    }
    try {
        Object settingObj = getSettingObject(settings, fieldName);
        if (settingObj == null) {
            return;
        }
        java.lang.reflect.Field vf = settingObj.getClass().getField("value");
        tunnelBackup.put(fieldName, new Object[]{settingObj, vf.get(settingObj)});
    } catch (Exception ignored) {
    }
}

// ---- 图内走位：只走不挖不放（allowBreak / allowPlace 全关）----
Map<String, Object[]> walkBackup = new LinkedHashMap<>();
boolean walkActive;

void backupWalkSetting(Object settings, String fieldName) {
    if (walkBackup.containsKey(fieldName)) {
        return;
    }
    try {
        Object settingObj = getSettingObject(settings, fieldName);
        if (settingObj == null) {
            return;
        }
        java.lang.reflect.Field vf = settingObj.getClass().getField("value");
        walkBackup.put(fieldName, new Object[]{settingObj, vf.get(settingObj)});
    } catch (Exception ignored) {
    }
}

// ---- 自动挖矿避让设置（V4.30，移植 misaka AutoMining onActivate/onDeactivate）----
// 备份对象：{settingsObj, 字段名, 原 value}
List<Object[]> avoidanceBackup = new java.util.ArrayList<>();

/** 拿 Settings 上的 Setting 对象（反射，任何失败返回 null） */
Object getSettingObject(Object settings, String fieldName) {
    try {
        return settings.getClass().getField(fieldName).get(settings);
    } catch (Exception e) {
        return null;
    }
}

/** 备份某个 Setting 当前值（供 resetMiningAvoidance 恢复） */
void backupSetting(Object settings, String fieldName) {
    try {
        Object settingObj = getSettingObject(settings, fieldName);
        if (settingObj == null) return;
        java.lang.reflect.Field vf = settingObj.getClass().getField("value");
        avoidanceBackup.add(new Object[]{settingObj, fieldName, vf.get(settingObj)});
    } catch (Exception ignored) {
    }
}

/**
 * 设置 Baritone 设置值（对 Setting 对象操作，非 settings 对象）。
 * V4.41 修复原实现 bug：value 字段定义在 Setting 类上，却对 settings 对象 get/set → 抛异常被吞，设置从未生效。
 * 类型适配：部分 Baritone Y 类设置是 Long，传 Integer 会类型不匹配。
 */
boolean setSettingValue(Object settings, String fieldName, Object value) {
    try {
        Object settingObj = getSettingObject(settings, fieldName);
        if (settingObj == null) return false;
        java.lang.reflect.Field vf = settingObj.getClass().getField("value");
        Class<?> type = vf.getType();
        if (value instanceof Integer && (type == Long.class || type == long.class)) {
            vf.set(settingObj, ((Integer) value).longValue());
        } else if (value instanceof Integer && (type == Integer.class || type == int.class)) {
            vf.set(settingObj, value);
        } else {
            vf.set(settingObj, value);
        }
        return true;
    } catch (Exception e) {
        return false;
    }
}

/** 备份设置，若 avoidanceBackup 已有同名条目则跳过（防重复备份叠加） */
void backupSettingIfAbsent(Object settings, String fieldName) {
    Object settingObj = getSettingObject(settings, fieldName);
    if (settingObj == null) return;
    for (Object[] entry : avoidanceBackup) {
        if (entry[1].equals(fieldName)) return;
    }
    try {
        java.lang.reflect.Field vf = settingObj.getClass().getField("value");
        avoidanceBackup.add(new Object[]{settingObj, fieldName, vf.get(settingObj)});
    } catch (Exception ignored) {
    }
}
}
