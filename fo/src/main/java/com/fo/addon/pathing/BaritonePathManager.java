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

/** 纯反射调用 BaritoneAPI，不依赖 baritone-api 编译期类。任何一步失败都会抛出异常，由 PathManagers 回退到空实现。 */
public class BaritonePathManager implements IPathManager {
    private final Object baritone;
    private final Method pathingBehaviorM;
    private final Method isPathingM;
    private final Method cancelEverythingM;
    private final Method customGoalProcessM;
    private final Method setGoalAndPathM;
    private final Method mineProcessM;
    private final Method mineM;
    private final Method followProcessM;
    private final Method pickupM;
    private final Constructor<?> goalXZCtor;
    private final Constructor<?> goalGetToBlockCtor;
    private final Constructor<?> goalNearCtor;
    private Object builderProcess;
    private Method builderBuildM;
    private Method builderIsActiveM;
    private Method builderIsPausedM;
    private Method builderPauseM;
    private Class<?> schematicClass;
    private boolean building;

    public static boolean isBaritonePresent() {
        try {
            Class.forName("baritone.api.BaritoneAPI");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    public BaritonePathManager() throws ReflectiveOperationException {
        if (!isBaritonePresent()) {
            throw new IllegalStateException("Baritone API not available");
        }

        Class<?> api = Class.forName("baritone.api.BaritoneAPI");        Object provider = api.getMethod("getProvider").invoke(null);
        baritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
        // 兼容新老包名：优先 baritone.api.behavior (1.21.x)，回退 baritone.api.pathing.behavior (老版)
        Class<?> pathingBehavior;
        try {
            pathingBehavior = Class.forName("baritone.api.behavior.IPathingBehavior");
        } catch (ClassNotFoundException e) {
            pathingBehavior = Class.forName("baritone.api.pathing.behavior.IPathingBehavior");
        }
        pathingBehaviorM = baritone.getClass().getMethod("getPathingBehavior");
        isPathingM = pathingBehavior.getMethod("isPathing");
        cancelEverythingM = pathingBehavior.getMethod("cancelEverything");

        Class<?> customGoalProcess = Class.forName("baritone.api.process.ICustomGoalProcess");
        customGoalProcessM = baritone.getClass().getMethod("getCustomGoalProcess");
        setGoalAndPathM = customGoalProcess.getMethod("setGoalAndPath", Class.forName("baritone.api.pathing.goals.Goal"));

        Class<?> mineProcess = Class.forName("baritone.api.process.IMineProcess");
        mineProcessM = baritone.getClass().getMethod("getMineProcess");
        // mine(Block...) 是变参，编译后签名是 mine(Block[])，反射用数组类型匹配
        mineM = mineProcess.getMethod("mine", Block[].class);
        isActiveM = mineProcess.getMethod("isActive");

        // FollowProcess.pickup(Predicate<ItemStack>)：持续走到匹配掉落物旁拾取
        Class<?> followProcess = Class.forName("baritone.api.process.IFollowProcess");
        followProcessM = baritone.getClass().getMethod("getFollowProcess");
        pickupM = followProcess.getMethod("pickup", Predicate.class);

        // GoalXZ 没有 (BlockPos) 构造器，只有 (int,int) 和 (BetterBlockPos)
        goalXZCtor = Class.forName("baritone.api.pathing.goals.GoalXZ").getConstructor(int.class, int.class);
        goalGetToBlockCtor = Class.forName("baritone.api.pathing.goals.GoalGetToBlock").getConstructor(BlockPos.class);
        // GoalNear(BlockPos, int range)：精确到达。range 是整格容忍度（注意是 int 不是 double，
        // 写 double 会 NoSuchMethodException 导致整个 Baritone 桥接初始化失败）。
        // range=0 → 玩家脚所在格必须等于目标格 = "一格空间都不留"（站到盒子紧邻格正中）。
        goalNearCtor = Class.forName("baritone.api.pathing.goals.GoalNear").getConstructor(BlockPos.class, int.class);

        // BuilderProcess：直接复用男中音的搭路/放置/挖掘，不自己写点击器。
        try {
            schematicClass = Class.forName("baritone.api.schematic.ISchematic");
            Class<?> builderApi = Class.forName("baritone.api.process.IBuilderProcess");
            builderProcess = baritone.getClass().getMethod("getBuilderProcess").invoke(baritone);
            builderBuildM = builderApi.getMethod("build", String.class, schematicClass, Vec3i.class);
            builderIsActiveM = builderApi.getMethod("isActive");
            builderIsPausedM = builderApi.getMethod("isPaused");
            builderPauseM = builderApi.getMethod("pause");
        } catch (Exception e) {
            builderProcess = null;
            builderBuildM = null;
            builderIsActiveM = null;
            builderIsPausedM = null;
            builderPauseM = null;
            schematicClass = null;
        }
    }

    @Override
    public boolean isPathing() {
        try {
            return (boolean) isPathingM.invoke(pathingBehaviorM.invoke(baritone));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    @Override
    public void stop() {
        try {
            cancelEverythingM.invoke(pathingBehaviorM.invoke(baritone));
        } catch (ReflectiveOperationException ignored) {
        }
    }

    @Override
    public void moveTo(BlockPos pos, boolean ignoreY) {
        try {
            Object goal = ignoreY
                ? goalXZCtor.newInstance(pos.getX(), pos.getZ())
                : goalGetToBlockCtor.newInstance(pos);
            setGoalAndPathM.invoke(customGoalProcessM.invoke(baritone), goal);
        } catch (ReflectiveOperationException e) {
            e.printStackTrace();
        }
    }

    /** V6.7p20：走到目标附近就算到（GoalNear(range)），Y 也参与判定，避免 GoalXZ 只认 XZ。 */
    @Override
    public void moveToNear(BlockPos pos, int range) {
        try {
            Object goal = goalNearCtor.newInstance(pos, Math.max(0, range));
            setGoalAndPathM.invoke(customGoalProcessM.invoke(baritone), goal);
        } catch (ReflectiveOperationException e) {
            e.printStackTrace();
        }
    }

    /** 备份的 allowBreak（V6.7p20）：只在第一次关闭时记录，恢复后清空。 */
    private Boolean allowBreakBackup;

    /**
     * 临时关掉 Baritone 的「允许挖掘」（V6.7p20）。
     *
     * <p>拉珍珠端走过去点个门，不需要破坏方块。关掉之后路被挡住会直接无路可走、
     * 由调用方超时放弃 —— 比把人家基地挖穿到基岩层好。
     */
    @Override
    public void setAllowBreak(boolean allow) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            Object settingObj = settings.getClass().getField("allowBreak").get(settings);
            java.lang.reflect.Field vf = settingObj.getClass().getField("value");
            if (!allow) {
                if (allowBreakBackup == null) allowBreakBackup = (Boolean) vf.get(settingObj);
                vf.set(settingObj, Boolean.FALSE);
            } else if (allowBreakBackup != null) {
                vf.set(settingObj, allowBreakBackup);
                allowBreakBackup = null;
            }
        } catch (Exception ignored) {
            // Baritone 版本差异 / 设置名变化：静默跳过，不影响主流程
        }
    }

    /** 去起点/去当前面期间备份的 Baritone 设置；key 是 Settings 字段名。 */
    private final Map<String, Object[]> tunnelBackup = new LinkedHashMap<>();
    private boolean tunnelActive;
    private Boolean allowPlaceBackup;

    @Override
    public void setAllowPlace(boolean allow) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            Object settingObj = settings.getClass().getField("allowPlace").get(settings);
            java.lang.reflect.Field vf = settingObj.getClass().getField("value");
            if (!allow) {
                if (allowPlaceBackup == null) allowPlaceBackup = (Boolean) vf.get(settingObj);
                vf.set(settingObj, Boolean.FALSE);
            } else if (allowPlaceBackup != null) {
                vf.set(settingObj, allowPlaceBackup);
                allowPlaceBackup = null;
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void setThrowawayItems(List<Item> items) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            Object settingObj = getSettingObject(settings, "acceptableThrowawayItems");
            if (settingObj == null) {
                return;
            }
            java.lang.reflect.Field vf = settingObj.getClass().getField("value");
            vf.set(settingObj, new ArrayList<>(items));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void beginTunnelTravel() {
        if (tunnelActive) {
            return;
        }
        tunnelActive = true;
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);

            backupTunnelSetting(settings, "allowBreak");
            setSettingValue(settings, "allowBreak", Boolean.TRUE);
            backupTunnelSetting(settings, "allowPlace");
            setSettingValue(settings, "allowPlace", Boolean.TRUE);
            backupTunnelSetting(settings, "allowPlaceInFluidsSource");
            setSettingValue(settings, "allowPlaceInFluidsSource", Boolean.TRUE);
            backupTunnelSetting(settings, "allowPlaceInFluidsFlow");
            setSettingValue(settings, "allowPlaceInFluidsFlow", Boolean.TRUE);
            backupTunnelSetting(settings, "allowInventory");
            setSettingValue(settings, "allowInventory", Boolean.TRUE);
            // 允许下落搭桥/垫脚；数值越低越愿意放方块
            backupTunnelSetting(settings, "blockPlacementPenalty");
            setSettingValue(settings, "blockPlacementPenalty", 0.0d);

            backupTunnelSetting(settings, "acceptableThrowawayItems");
            Object throwaway = getSettingObject(settings, "acceptableThrowawayItems");
            if (throwaway != null) {
                java.lang.reflect.Field vf = throwaway.getClass().getField("value");
                List<Item> items = new ArrayList<>();
                Object old = vf.get(throwaway);
                if (old instanceof List<?> list) {
                    for (Object o : list) {
                        if (o instanceof Item item && !items.contains(item)) {
                            items.add(item);
                        }
                    }
                }
                if (!items.contains(Items.SEA_LANTERN)) {
                    items.add(Items.SEA_LANTERN);
                }
                vf.set(throwaway, items);
            }

            backupTunnelSetting(settings, "blocksToDisallowBreaking");
            Object disallow = getSettingObject(settings, "blocksToDisallowBreaking");
            if (disallow != null) {
                java.lang.reflect.Field vf = disallow.getClass().getField("value");
                List<Block> blocks = new ArrayList<>();
                Object old = vf.get(disallow);
                if (old instanceof List<?> list) {
                    for (Object o : list) {
                        if (o instanceof Block b && !blocks.contains(b)) {
                            blocks.add(b);
                        }
                    }
                }
                if (!blocks.contains(net.minecraft.block.Blocks.VAULT)) {
                    blocks.add(net.minecraft.block.Blocks.VAULT);
                }
                // 容器、刷怪笼、基岩、屏障等也不能让男中音顺路挖掉（不只是宝库）。
                for (String name : VaultGuardLogic.forbiddenBlockNames()) {
                    Block forbidden = Registries.BLOCK.get(Identifier.of("minecraft", name));
                    if (forbidden != Blocks.AIR && !blocks.contains(forbidden)) {
                        blocks.add(forbidden);
                    }
                }
                vf.set(disallow, blocks);
            }
        } catch (Exception e) {
            // 旧版 Baritone 缺字段时静默降级，不能因为设置失败把整条路卡死
        }
    }

    @Override
    public void endTunnelTravel() {
        for (Object[] entry : tunnelBackup.values()) {
            try {
                Object settingObj = entry[0];
                Object oldValue = entry[1];
                java.lang.reflect.Field vf = settingObj.getClass().getField("value");
                vf.set(settingObj, oldValue);
            } catch (Exception ignored) {
            }
        }
        tunnelBackup.clear();
        tunnelActive = false;
    }

    /** 备份一次 Baritone 设置（同名只备份第一次，避免重复 begin 叠加）。 */
    private void backupTunnelSetting(Object settings, String fieldName) {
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
    private final Map<String, Object[]> walkBackup = new LinkedHashMap<>();
    private boolean walkActive;

    @Override
    public void beginWalkOnly() {
        if (walkActive) {
            return;
        }
        walkActive = true;
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            for (String name : new String[]{"allowBreak", "allowPlace",
                "allowPlaceInFluidsSource", "allowPlaceInFluidsFlow"}) {
                backupWalkSetting(settings, name);
                setSettingValue(settings, name, Boolean.FALSE);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void endWalkOnly() {
        for (Object[] entry : walkBackup.values()) {
            try {
                Object settingObj = entry[0];
                Object oldValue = entry[1];
                java.lang.reflect.Field vf = settingObj.getClass().getField("value");
                vf.set(settingObj, oldValue);
            } catch (Exception ignored) {
            }
        }
        walkBackup.clear();
        walkActive = false;
    }

    private void backupWalkSetting(Object settings, String fieldName) {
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

    @Override
    public void setTunnelSafety(boolean protect) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            Object settingObj = getSettingObject(settings, "blocksToDisallowBreaking");
            if (settingObj == null) {
                return;
            }
            java.lang.reflect.Field vf = settingObj.getClass().getField("value");
            List<Block> blocks = new ArrayList<>();
            Object old = vf.get(settingObj);
            if (old instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Block b && !blocks.contains(b)) {
                        blocks.add(b);
                    }
                }
            }
            if (protect) {
                if (!blocks.contains(net.minecraft.block.Blocks.VAULT)) {
                    blocks.add(net.minecraft.block.Blocks.VAULT);
                }
            } else {
                blocks.remove(net.minecraft.block.Blocks.VAULT);
            }
            vf.set(settingObj, blocks);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void moveToPrecise(BlockPos pos) {
        try {
            // GoalNear(pos, 0)：玩家脚所在格必须 == 目标格才算到达（range=0 整格精确），
            // 站在盒子紧邻格正中，一格空间都不留（GoalGetToBlock 只到相邻格就停）。
            Object goal = goalNearCtor.newInstance(pos, 0);
            setGoalAndPathM.invoke(customGoalProcessM.invoke(baritone), goal);
        } catch (ReflectiveOperationException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void mine(Block... blocks) {
        try {
            mineM.invoke(mineProcessM.invoke(baritone), (Object) blocks);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    @Override
    public void pickupItems(Predicate<ItemStack> filter) {
        try {
            pickupM.invoke(followProcessM.invoke(baritone), filter);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    /** 设置 Baritone 保护潜影盒不被挖 */
    public void protectShulkerBoxes(boolean protect) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            // blocksToDisallowBreaking 是 Setting<List<Block>>，直接改它的 value 字段（List）
            java.lang.reflect.Field f = settings.getClass().getField("blocksToDisallowBreaking");
            Object setting = f.get(settings);
            java.lang.reflect.Field valueField = setting.getClass().getField("value");
            if (protect) {
                Block[] shulkers = new Block[]{
                    net.minecraft.block.Blocks.SHULKER_BOX,
                    net.minecraft.block.Blocks.WHITE_SHULKER_BOX,
                    net.minecraft.block.Blocks.ORANGE_SHULKER_BOX,
                    net.minecraft.block.Blocks.MAGENTA_SHULKER_BOX,
                    net.minecraft.block.Blocks.LIGHT_BLUE_SHULKER_BOX,
                    net.minecraft.block.Blocks.YELLOW_SHULKER_BOX,
                    net.minecraft.block.Blocks.LIME_SHULKER_BOX,
                    net.minecraft.block.Blocks.PINK_SHULKER_BOX,
                    net.minecraft.block.Blocks.GRAY_SHULKER_BOX,
                    net.minecraft.block.Blocks.LIGHT_GRAY_SHULKER_BOX,
                    net.minecraft.block.Blocks.CYAN_SHULKER_BOX,
                    net.minecraft.block.Blocks.PURPLE_SHULKER_BOX,
                    net.minecraft.block.Blocks.BLUE_SHULKER_BOX,
                    net.minecraft.block.Blocks.BROWN_SHULKER_BOX,
                    net.minecraft.block.Blocks.GREEN_SHULKER_BOX,
                    net.minecraft.block.Blocks.RED_SHULKER_BOX,
                    net.minecraft.block.Blocks.BLACK_SHULKER_BOX
                };
                valueField.set(setting, java.util.Arrays.asList(shulkers));
            } else {
                valueField.set(setting, new java.util.ArrayList<Block>());
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private final java.lang.reflect.Method isActiveM;

    @Override
    public boolean isMining() {
        try {
            return (boolean) isActiveM.invoke(mineProcessM.invoke(baritone));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    // ==================== 男中音 BuilderProcess 施工 ====================

    @Override
    public BuildOutcome buildFace(CorridorGeometry.Face face, String floorBlockId) {
        if (builderProcess == null || builderBuildM == null || schematicClass == null) {
            return BuildOutcome.FAILED;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientWorld world = mc.world;
        if (world == null) {
            return BuildOutcome.FAILED;
        }
        BlockState floorState = floorState(floorBlockId);
        if (floorState == null) {
            return BuildOutcome.FAILED;
        }

        Map<Long, BlockState> targets = new LinkedHashMap<>();
        int[] bounds = newBounds();
        for (BaritoneBuildPlan.Cell cell : BaritoneBuildPlan.faceCells(face)) {
            addBuildTarget(targets, bounds, world, new BlockPos(cell.x(), cell.y(), cell.z()),
                cell.floor() ? floorState : Blocks.AIR.getDefaultState());
        }

        if (targets.isEmpty()) {
            // 整面都是空气：这一面本来就通了，交给调用方直接算完成，别退回自写挖掘器。
            return BuildOutcome.NOTHING_TO_DO;
        }
        return submitBuild(targets, bounds, "FO盾构面") ? BuildOutcome.STARTED : BuildOutcome.FAILED;
    }

    /**
     * 清理宝库周围 26 邻格：蜡烛、花盆、灯笼、陶罐、铜格栅全部挖掉，
     * 宝库本体、容器、刷怪笼、基岩、屏障照旧不动。
     */
    @Override
    public boolean buildCleanupAround(int vaultX, int vaultY, int vaultZ, String floorBlockId) {
        if (builderProcess == null || builderBuildM == null || schematicClass == null) {
            return false;
        }
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) {
            return false;
        }
        Map<Long, BlockState> targets = new LinkedHashMap<>();
        int[] bounds = newBounds();
        BlockState air = Blocks.AIR.getDefaultState();
        Identifier floorIdentifier = Identifier.tryParse(floorBlockId);
        String floorName = floorIdentifier == null ? null : floorIdentifier.toString();
        for (int[] o : com.fo.addon.utils.VaultNeighborClean.offsets()) {
            BlockPos pos = new BlockPos(vaultX + o[0], vaultY + o[1], vaultZ + o[2]);
            BlockState current = world.getBlockState(pos);
            String id = Registries.BLOCK.getId(current.getBlock()).toString();
            if (!com.fo.addon.utils.VaultNeighborClean.shouldDig(
                current.getBlock() instanceof VaultBlock,
                VaultGuardLogic.isForbiddenBlock(id),
                current.isAir(),
                floorName != null && floorName.equals(id))) {
                continue;
            }
            targets.put(pos.asLong(), air);
            bounds[0] = Math.min(bounds[0], pos.getX());
            bounds[1] = Math.min(bounds[1], pos.getY());
            bounds[2] = Math.min(bounds[2], pos.getZ());
            bounds[3] = Math.max(bounds[3], pos.getX());
            bounds[4] = Math.max(bounds[4], pos.getY());
            bounds[5] = Math.max(bounds[5], pos.getZ());
        }
        if (targets.isEmpty()) {
            return false;
        }
        return submitBuild(targets, bounds, "FO清边");
    }

    private int[] newBounds() {
        return new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
            Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
    }

    /** 把一批目标格按包围盒做成 schematic 交给 Builder。 */
    private boolean submitBuild(Map<Long, BlockState> targets, int[] bounds, String name) {
        int width = bounds[3] - bounds[0] + 1;
        int height = bounds[4] - bounds[1] + 1;
        int length = bounds[5] - bounds[2] + 1;
        if (width <= 0 || height <= 0 || length <= 0) {
            return false;
        }
        BlockPos origin = new BlockPos(bounds[0], bounds[1], bounds[2]);
        Object schematic = makeFaceSchematic(width, height, length, targets, origin);
        try {
            builderBuildM.invoke(builderProcess, name, schematic, origin);
            building = true;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            e.printStackTrace();
            building = false;
            return false;
        }
    }

    @Override
    public boolean isBuilding() {
        if (!building || builderProcess == null || builderIsActiveM == null) {
            return false;
        }
        try {
            boolean active = (boolean) builderIsActiveM.invoke(builderProcess);
            if (!active) {
                building = false;
            }
            return active;
        } catch (ReflectiveOperationException e) {
            building = false;
            return false;
        }
    }

    @Override
    public boolean isBuildPaused() {
        if (!building || builderProcess == null || builderIsPausedM == null) {
            return false;
        }
        try {
            return (boolean) builderIsPausedM.invoke(builderProcess);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    @Override
    public void stopBuilding() {
        building = false;
        if (builderProcess == null || builderPauseM == null) {
            return;
        }
        try {
            builderPauseM.invoke(builderProcess);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private BlockState floorState(String floorBlockId) {
        Identifier id = Identifier.tryParse(floorBlockId);
        if (id == null) {
            return null;
        }
        Block block = Registries.BLOCK.get(id);
        if (block == Blocks.AIR) {
            return null;
        }
        return block.getDefaultState();
    }

    /** 把一面里的目标格加进小 schematic；已经完成的格不再加。 */
    private void addBuildTarget(Map<Long, BlockState> targets, int[] bounds, ClientWorld world,
                                BlockPos pos, BlockState desired) {
        BlockState current = world.getBlockState(pos);
        if (current.getBlock() instanceof VaultBlock) {
            return;
        }
        String id = Registries.BLOCK.getId(current.getBlock()).toString();
        if (VaultGuardLogic.isForbiddenBlock(id)) {
            return;
        }
        if (desired.isAir() && current.isAir()) {
            return;
        }
        if (!desired.isAir() && current.getBlock() == desired.getBlock()) {
            return;
        }
        targets.put(pos.asLong(), desired);
        bounds[0] = Math.min(bounds[0], pos.getX());
        bounds[1] = Math.min(bounds[1], pos.getY());
        bounds[2] = Math.min(bounds[2], pos.getZ());
        bounds[3] = Math.max(bounds[3], pos.getX());
        bounds[4] = Math.max(bounds[4], pos.getY());
        bounds[5] = Math.max(bounds[5], pos.getZ());
    }

    /** 用一个动态代理实现 Baritone 的 ISchematic，避免把 FO 绑死在某个 Baritone 编译版本上。 */
    private Object makeFaceSchematic(int width, int height, int length,
                                     Map<Long, BlockState> targets, BlockPos origin) {
        return Proxy.newProxyInstance(
            BaritonePathManager.class.getClassLoader(),
            new Class<?>[]{schematicClass},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "widthX" -> {
                        return width;
                    }
                    case "heightY" -> {
                        return height;
                    }
                    case "lengthZ" -> {
                        return length;
                    }
                    case "inSchematic" -> {
                        return targets.containsKey(BlockPos.asLong(
                            origin.getX() + ((Number) args[0]).intValue(),
                            origin.getY() + ((Number) args[1]).intValue(),
                            origin.getZ() + ((Number) args[2]).intValue()));
                    }
                    case "desiredState" -> {
                        BlockState desired = targets.get(BlockPos.asLong(
                            origin.getX() + ((Number) args[0]).intValue(),
                            origin.getY() + ((Number) args[1]).intValue(),
                            origin.getZ() + ((Number) args[2]).intValue()));
                        if (desired != null) {
                            return desired;
                        }
                        return args[3] == null ? Blocks.AIR.getDefaultState() : args[3];
                    }
                    case "size" -> {
                        Direction.Axis axis = (Direction.Axis) args[0];
                        return switch (axis) {
                            case X -> width;
                            case Y -> height;
                            case Z -> length;
                        };
                    }
                    case "reset" -> {
                        return null;
                    }
                    case "toString" -> {
                        return "FO Face Schematic";
                    }
                    case "hashCode" -> {
                        return System.identityHashCode(proxy);
                    }
                    case "equals" -> {
                        return proxy == args[0];
                    }
                    default -> {
                        return null;
                    }
                }
            });
    }

    // ---- 自动挖矿避让设置（V4.30，移植 misaka AutoMining onActivate/onDeactivate）----
    // 备份对象：{settingsObj, 字段名, 原 value}
    private final List<Object[]> avoidanceBackup = new java.util.ArrayList<>();

    @Override
    public void applyMiningAvoidance(boolean avoidMobs, boolean avoidBlocks) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);

            // 最小挖掘 Y（主世界基岩上 6 格起挖，与 misaka 一致）
            // V4.41 修复：原实现拿 value 字段却对 settings 对象 get/set，抛异常被吞 → 设置从未生效
            backupSetting(settings, "minYLevelWhileMining");
            setSettingValue(settings, "minYLevelWhileMining", 6);

            if (avoidMobs) {
                String[] mobFields = {"avoidance", "mobAvoidanceRadius", "mobAvoidanceCoefficient", "mobSpawnerAvoidanceRadius"};
                for (String name : mobFields) {
                    backupSetting(settings, name);
                }
                setSettingValue(settings, "avoidance", Boolean.TRUE);
                setSettingValue(settings, "mobAvoidanceRadius", 12);
                setSettingValue(settings, "mobAvoidanceCoefficient", 5.0d);
                setSettingValue(settings, "mobSpawnerAvoidanceRadius", 16);
            }

            if (avoidBlocks) {
                backupSetting(settings, "blocksToAvoid");
                List<Block> avoid = new java.util.ArrayList<>();
                avoid.add(net.minecraft.block.Blocks.SCULK_SENSOR);
                avoid.add(net.minecraft.block.Blocks.SCULK);
                avoid.add(net.minecraft.block.Blocks.SCULK_VEIN);
                avoid.add(net.minecraft.block.Blocks.SCULK_CATALYST);
                avoid.add(net.minecraft.block.Blocks.SCULK_SHRIEKER);
                avoid.add(net.minecraft.block.Blocks.TRIAL_SPAWNER);
                avoid.add(net.minecraft.block.Blocks.SPAWNER);
                setSettingValue(settings, "blocksToAvoid", avoid);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** 拿 Settings 上的 Setting 对象（反射，任何失败返回 null） */
    private Object getSettingObject(Object settings, String fieldName) {
        try {
            return settings.getClass().getField(fieldName).get(settings);
        } catch (Exception e) {
            return null;
        }
    }

    /** 备份某个 Setting 当前值（供 resetMiningAvoidance 恢复） */
    private void backupSetting(Object settings, String fieldName) {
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
    private boolean setSettingValue(Object settings, String fieldName, Object value) {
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

    @Override
    public void resetMiningAvoidance() {
        for (Object[] entry : avoidanceBackup) {
            try {
                Object settingObj = entry[0];
                String name = (String) entry[1];
                Object oldValue = entry[2];
                java.lang.reflect.Field vf = settingObj.getClass().getField("value");
                vf.set(settingObj, oldValue);
            } catch (Exception ignored) {
            }
        }
        avoidanceBackup.clear();
    }

    @Override
    public void setAutoTool(boolean enabled) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            Object settingObj = settings.getClass().getField("autoTool").get(settings);
            java.lang.reflect.Field vf = settingObj.getClass().getField("value");
            // 只在首次调用时备份（避免重复开关叠加备份）
            boolean backed = false;
            for (Object[] e : avoidanceBackup) {
                if ("autoTool".equals(e[1])) {
                    backed = true;
                    break;
                }
            }
            if (!backed) {
                avoidanceBackup.add(new Object[]{settingObj, "autoTool", vf.get(settingObj)});
            }
            vf.set(settingObj, enabled);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** V4.42：mine 找不到新矿时把地面掉落物当目标捡起（7.4p1：无条件写 true，不备份、关闭不恢复） */
    @Override
    public void setMineScanDroppedItems(boolean enabled) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            setSettingValue(settings, "mineScanDroppedItems", enabled);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** 7.4p1：假设外部自动工具（彗星 AutoTool），Baritone 自己不换工具；不备份、关闭不恢复 */
    @Override
    public void setAssumeExternalAutoTool(boolean enabled) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            setSettingValue(settings, "assumeExternalAutoTool", enabled);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** V4.60：残骸模式限制挖掘 Y 范围（8~22）；不限制时 6~256（minY 防挖穿基岩）。maxY 只在首次备份，防重复开关叠加 */
    @Override
    public void setMiningYRange(int minY, int maxY) {
        try {
            Class<?> api = Class.forName("baritone.api.BaritoneAPI");
            Object settings = api.getMethod("getSettings").invoke(null);
            backupSettingIfAbsent(settings, "maxYLevelWhileMining");
            setSettingValue(settings, "minYLevelWhileMining", minY);
            setSettingValue(settings, "maxYLevelWhileMining", maxY);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** 备份设置，若 avoidanceBackup 已有同名条目则跳过（防重复备份叠加） */
    private void backupSettingIfAbsent(Object settings, String fieldName) {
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
