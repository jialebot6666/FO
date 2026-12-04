package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.utils.AirspaceScanLogic;
import com.fo.addon.utils.FlightLootSample;
import com.fo.addon.utils.FlightRoute;
import com.fo.addon.utils.FlightRoutePoint;
import com.fo.addon.utils.RouteRecordLogic;
import com.fo.addon.utils.WaypointFollowLogic;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * FO 古城平飞航线 —— 录制、扫描、回放古城内的手动平飞路线。
 *
 * <p>核心前提：SLM 的简单鞘翅控制是「按住前进 = 按朝向飞，松手 = 当刻停住」，
 * 所以一条航线可以被压成「一串航点 + 停顿刻数」，回放时只要逐段复刻偏航、俯仰和按键，
 * 就能得到与本人手动飞几乎一致的运动，不需要任何速度或转弯半径的物理推算。
 *
 * <p>三种工作模式：
 * <ul>
 *   <li>空域扫描：逐层统计古城空腔、幽匿尖啸体与传感器的分布，算出最开阔的巡航层；</li>
 *   <li>航线录制：逐刻记录偏航/俯仰/按键/坐标，压缩成航点表，开箱时另记一条样本；</li>
 *   <li>航线回放：按航点表逐段飞，到点松手、限速转向、再加速，卡住自动停。</li>
 * </ul>
 *
 * <p>本模块只写玩家朝向与按键，不读、不反射任何其它模组的内部状态；
 * SLM 的鞘翅控制在它自己那边开着即可。
 */
public class FOAncientFlightRoute extends Module {

    /** 工作模式。 */
    public enum Mode {
        录制("航线录制"),
        扫描("空域扫描"),
        回放("航线回放");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgScan = settings.createGroup("空域扫描");
    private final SettingGroup sgRecord = settings.createGroup("航线录制");
    private final SettingGroup sgReplay = settings.createGroup("航线回放");

    // ==================== 通用 ====================

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("工作模式")
        .description("航线录制 / 空域扫描 / 航线回放，同一时间只做一件事。")
        .defaultValue(Mode.录制)
        .build()
    );

    private final Setting<Integer> cityRadius = sgGeneral.add(new IntSetting.Builder()
        .name("古城半径")
        .description("以玩家为中心认定古城范围的半径，扫描与航线都按它划范围。")
        .defaultValue(96)
        .min(32)
        .sliderRange(32, 192)
        .build()
    );

    private final Setting<Integer> safeDistance = sgGeneral.add(new IntSetting.Builder()
        .name("安全距离")
        .description("航线与幽匿尖啸体的最小间距，小于此值判为危险。")
        .defaultValue(10)
        .min(4)
        .sliderRange(4, 24)
        .build()
    );

    private final Setting<Boolean> notify = sgGeneral.add(new BoolSetting.Builder()
        .name("提示消息")
        .description("在聊天栏报告开始、结束与关键节点。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> debugMode = sgGeneral.add(new BoolSetting.Builder()
        .name("调试消息")
        .description("报告航点编号、距离与坐标，仅排查时打开。")
        .defaultValue(false)
        .build()
    );

    // ==================== 空域扫描 ====================

    private final Setting<Integer> scanMinY = sgScan.add(new IntSetting.Builder()
        .name("竖直下界")
        .description("扫描的最低一层，古城底部通常在这一层附近。")
        .defaultValue(-55)
        .min(-64)
        .sliderRange(-64, 0)
        .build()
    );

    private final Setting<Integer> scanMaxY = sgScan.add(new IntSetting.Builder()
        .name("竖直上界")
        .description("扫描的最高一层，洞顶通常在古城上方。")
        .defaultValue(-5)
        .min(-32)
        .sliderRange(-32, 64)
        .build()
    );

    private final Setting<String> scanName = sgScan.add(new StringSetting.Builder()
        .name("扫描结果名")
        .description("结果写入游戏目录下的航线文件夹，同名会覆盖。")
        .defaultValue("古城空域")
        .build()
    );

    private final Setting<Boolean> scanNow = sgScan.add(new BoolSetting.Builder()
        .name("立即扫描一次")
        .description("打开即执行，执行完自动关闭本开关。")
        .defaultValue(false)
        .build()
    );

    // ==================== 航线录制 ====================

    private final Setting<String> recordName = sgRecord.add(new StringSetting.Builder()
        .name("录制名")
        .description("录制结果的文件名，同名会覆盖。")
        .defaultValue("一号航线")
        .build()
    );

    private final Setting<Boolean> autoSegment = sgRecord.add(new BoolSetting.Builder()
        .name("自动分段")
        .description("停顿超过 5 刻或转向超过 20 度就切一个新航点。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> recordLoot = sgRecord.add(new BoolSetting.Builder()
        .name("记录开箱")
        .description("记录开箱站位、箱子坐标与进入方向，作为样本。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> recordFirework = sgRecord.add(new BoolSetting.Builder()
        .name("记录烟花")
        .description("记录放烟花的时刻，回放时按原节奏照做。")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> recordSave = sgRecord.add(new BoolSetting.Builder()
        .name("结束并保存")
        .description("打开即收尾保存，执行完自动关闭本开关。")
        .defaultValue(false)
        .build()
    );

    // ==================== 航线回放 ====================

    private final Setting<String> replayName = sgReplay.add(new StringSetting.Builder()
        .name("回放名")
        .description("要回放的航线文件名，填录制时用的名字。")
        .defaultValue("一号航线")
        .build()
    );

    private final Setting<Double> cruiseSpeed = sgReplay.add(new DoubleSetting.Builder()
        .name("巡航速度")
        .description("直线段的目标速度，超过就松手降速，按实测手感调。")
        .defaultValue(1.2)
        .min(0.2)
        .sliderRange(0.2, 2.0)
        .build()
    );

    private final Setting<Double> turnSpeed = sgReplay.add(new DoubleSetting.Builder()
        .name("转向限速")
        .description("每刻最多转多少度，数值越小越像真人。")
        .defaultValue(15.0)
        .min(2)
        .sliderRange(2, 45)
        .build()
    );

    private final Setting<Double> arriveTolerance = sgReplay.add(new DoubleSetting.Builder()
        .name("到点容差")
        .description("离航点小于该距离即算到达并松手。")
        .defaultValue(0.4)
        .min(0.1)
        .sliderRange(0.1, 2.0)
        .build()
    );

    private final Setting<Integer> holdTicksFallback = sgReplay.add(new IntSetting.Builder()
        .name("悬停刻数")
        .description("航点没记录停留时长时用这个值，默认 3 刻。")
        .defaultValue(3)
        .min(0)
        .sliderRange(0, 40)
        .build()
    );

    private final Setting<Integer> stuckTicksLimit = sgReplay.add(new IntSetting.Builder()
        .name("卡住判定")
        .description("位置连续多少刻没变化就判定卡住并停下。")
        .defaultValue(40)
        .min(10)
        .sliderRange(10, 200)
        .build()
    );

    private final Setting<Boolean> replayStart = sgReplay.add(new BoolSetting.Builder()
        .name("开始回放")
        .description("打开即从第一个航点开始，执行完自动关闭本开关。")
        .defaultValue(false)
        .build()
    );

    private final Setting<Boolean> replayStop = sgReplay.add(new BoolSetting.Builder()
        .name("停止回放")
        .description("打开即中断，松开所有按键并停下。")
        .defaultValue(false)
        .build()
    );

    // ==================== 运行时状态 ====================

    private final RouteRecordLogic recorder = new RouteRecordLogic();
    private FlightRoute recordingRoute = new FlightRoute();
    private boolean recording;

    private boolean scanning;
    private int scanY;
    private int scanX;
    private int scanZ;
    private int scanRadius;
    private int scanMin;
    private int scanMax;
    private int[] airByLayer = new int[0];
    private final List<double[]> shriekers = new ArrayList<>();
    private int sensorCount;
    private long scannedBlocks;

    private FlightRoute replayRoute;
    private boolean replaying;
    private int replayIndex;
    private int holdLeft = -1;
    private int stillTicks;
    private Vec3d lastTickPos;
    private int replayTicks;
    private boolean fireworkPending;
    private boolean fireworkHold;

    private Mode lastMode;

    public FOAncientFlightRoute() {
        super(AddonTemplate.CATEGORY, "FO 古城平飞航线",
            "录制你在古城里的手动平飞路线并自动重放，也能扫描城内空域与尖啸体分布。");
    }

    @Override
    public void onActivate() {
        resetAll();
        lastMode = mode.get();
        switch (lastMode) {
            case 录制 -> beginRecord();
            case 扫描 -> {
                if (notify.get()) info("【航线】已切到空域扫描，打开「立即扫描一次」开始。");
            }
            case 回放 -> {
                if (notify.get()) info("【航线】已切到航线回放，打开「开始回放」开始。");
            }
            default -> {
            }
        }
    }

    @Override
    public void onDeactivate() {
        if (recording) {
            saveRecording(false);
        }
        releaseKeys();
        resetAll();
        if (notify.get()) info("【航线】已关闭。");
    }

    @Override
    public String getInfoString() {
        if (mode.get() == Mode.录制) return "录制 " + recorder.pointCount() + " 点";
        if (mode.get() == Mode.扫描) {
            if (!scanning) return "待扫描";
            int total = Math.max(1, airByLayer.length);
            int done = Math.min(total, Math.max(0, scanY - scanMin));
            return String.format(Locale.ROOT, "扫描 %d%%", done * 100 / total);
        }
        if (!replaying || replayRoute == null) return "待回放";
        return "回放 " + Math.min(replayIndex + 1, replayRoute.points.size()) + "/" + replayRoute.points.size();
    }

    // ==================== 主循环 ====================

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.world == null) return;

        if (mode.get() != lastMode) {
            // 换模式：先把上一件事收干净，再开新的一件事
            if (recording) saveRecording(false);
            releaseKeys();
            resetAll();
            lastMode = mode.get();
            if (lastMode == Mode.录制) beginRecord();
        }

        if (scanNow.get()) {
            scanNow.set(false);
            beginScan();
        }
        if (recordSave.get()) {
            recordSave.set(false);
            saveRecording(true);
        }
        if (replayStart.get()) {
            replayStart.set(false);
            beginReplay();
        }
        if (replayStop.get()) {
            replayStop.set(false);
            stopReplay("手动停止");
        }

        switch (mode.get()) {
            case 录制 -> tickRecord();
            case 扫描 -> tickScan();
            case 回放 -> tickReplay();
            default -> {
            }
        }
        tickFirework();
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (!recording || !recordLoot.get()) return;
        if (mc.player == null || mc.world == null) return;
        BlockHitResult result = event.result;
        if (result == null) return;
        BlockPos pos = result.getBlockPos();
        BlockState state = mc.world.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock)) return;

        for (FlightLootSample sample : recordingRoute.samples) {
            if (sample.chestX == pos.getX() && sample.chestY == pos.getY() && sample.chestZ == pos.getZ()) {
                return;
            }
        }
        recordingRoute.samples.add(new FlightLootSample(
            pos.getX(), pos.getY(), pos.getZ(),
            mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            mc.player.getYaw(), 2));
        if (debugMode.get()) {
            info("【航线】记录开箱样本：第 %d 个，箱子 %d %d %d。",
                recordingRoute.samples.size(), pos.getX(), pos.getY(), pos.getZ());
        }
    }

    // ==================== 录制 ====================

    private void beginRecord() {
        recorder.clear();
        recordingRoute = new FlightRoute();
        recordingRoute.anchorX = mc.player.getX();
        recordingRoute.anchorY = mc.player.getY();
        recordingRoute.anchorZ = mc.player.getZ();
        recording = true;
        if (notify.get()) {
            info("【航线】开始录制，飞完记得打开「结束并保存」。");
        }
    }

    private void tickRecord() {
        if (!recording) return;
        recorder.setAutoSegment(autoSegment.get());
        boolean firework = recordFirework.get() && mc.player.isGliding() && mc.options.useKey.isPressed();
        recorder.accept(new RouteRecordLogic.Tick(
            mc.player.getX(), mc.player.getY(), mc.player.getZ(),
            mc.player.getYaw(), mc.player.getPitch(),
            mc.options.forwardKey.isPressed(),
            mc.options.jumpKey.isPressed(),
            mc.options.sneakKey.isPressed(),
            firework));
    }

    private void saveRecording(boolean announce) {
        if (!recording) return;
        recording = false;
        List<FlightRoutePoint> points = recorder.finish();
        if (points.isEmpty()) {
            if (announce && notify.get()) warning("【航线】这段没有录到任何航点，未保存。");
            return;
        }
        recordingRoute.points.clear();
        recordingRoute.points.addAll(points);
        String name = sanitize(recordName.get());
        boolean ok = writeRoute(name, recordingRoute);
        if (notify.get() || announce) {
            if (ok) {
                info("【航线】已保存：%s（%d 个航点，%d 个开箱样本）。",
                    name, points.size(), recordingRoute.samples.size());
            } else {
                error("【航线】保存失败，检查游戏目录下的 fo/routes 是否有写权限。");
            }
        }
    }

    // ==================== 扫描 ====================

    private void beginScan() {
        if (mc.player == null) return;
        scanMin = Math.min(scanMinY.get(), scanMaxY.get());
        scanMax = Math.max(scanMinY.get(), scanMaxY.get());
        scanRadius = Math.max(1, cityRadius.get());
        airByLayer = AirspaceScanLogic.layers(scanMin, scanMax);
        shriekers.clear();
        sensorCount = 0;
        scannedBlocks = 0;
        scanY = scanMin;
        scanX = -scanRadius;
        scanZ = -scanRadius;
        scanning = true;
        if (notify.get()) {
            info("【航线】开始扫描：半径 %d 格，高度 %d 到 %d。", scanRadius, scanMin, scanMax);
        }
    }

    private void tickScan() {
        if (!scanning) return;
        int budget = 6000;
        int centerX = (int) Math.floor(mc.player.getX());
        int centerZ = (int) Math.floor(mc.player.getZ());

        while (budget-- > 0) {
            if (scanY > scanMax) {
                finishScan();
                return;
            }
            BlockPos pos = new BlockPos(centerX + scanX, scanY, centerZ + scanZ);
            scannedBlocks++;
            if (isChunkLoaded(pos)) {
                BlockState state = mc.world.getBlockState(pos);
                if (state.isAir()) {
                    airByLayer[scanY - scanMin]++;
                } else if (state.isOf(Blocks.SCULK_SHRIEKER)) {
                    shriekers.add(new double[]{pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5});
                } else if (state.isOf(Blocks.SCULK_SENSOR) || state.isOf(Blocks.CALIBRATED_SCULK_SENSOR)) {
                    sensorCount++;
                }
            }
            // 游标推进：z 最快，其次 x，最后 y
            scanZ++;
            if (scanZ > scanRadius) {
                scanZ = -scanRadius;
                scanX++;
                if (scanX > scanRadius) {
                    scanX = -scanRadius;
                    scanY++;
                }
            }
        }
    }

    private void finishScan() {
        scanning = false;
        int bestLayer = AirspaceScanLogic.bestLayer(airByLayer, scanMin);
        int openVolume = AirspaceScanLogic.openVolume(airByLayer);
        String name = sanitize(scanName.get());
        boolean ok = writeScan(name, bestLayer, openVolume);
        if (notify.get()) {
            if (ok) {
                info("【航线】扫描完成：可用空域 %d 层，最开阔层 %d，尖啸体 %d 个，传感器 %d 个。",
                    airByLayer.length, bestLayer, shriekers.size(), sensorCount);
            } else {
                error("【航线】扫描结果保存失败，检查游戏目录下的 fo/routes。");
            }
        }
    }

    private boolean writeScan(String name, int bestLayer, int openVolume) {
        StringBuilder sb = new StringBuilder(512 + shriekers.size() * 48);
        sb.append(String.format(Locale.ROOT, "{\"version\":%d,", FlightRoute.VERSION));
        sb.append(String.format(Locale.ROOT, "\"center\":[%.3f,%.3f,%.3f],",
            mc.player.getX(), mc.player.getY(), mc.player.getZ()));
        sb.append(String.format(Locale.ROOT, "\"radius\":%d,\"minY\":%d,\"maxY\":%d,",
            scanRadius, scanMin, scanMax));
        sb.append(String.format(Locale.ROOT, "\"openVolume\":%d,\"bestLayer\":%d,\"sensors\":%d,",
            openVolume, bestLayer, sensorCount));

        sb.append("\"layers\":[");
        for (int i = 0; i < airByLayer.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(airByLayer[i]);
        }
        sb.append("],\"shriekers\":[");
        for (int i = 0; i < shriekers.size(); i++) {
            if (i > 0) sb.append(',');
            double[] p = shriekers.get(i);
            sb.append(String.format(Locale.ROOT, "[%.1f,%.1f,%.1f]", p[0], p[1], p[2]));
        }
        sb.append("]}");
        return writeFile(name, sb.toString());
    }

    // ==================== 回放 ====================

    private void beginReplay() {
        String name = sanitize(replayName.get());
        replayRoute = readRoute(name);
        if (replayRoute == null || replayRoute.isEmpty()) {
            error("【航线】找不到航线「%s」，先去录制一遍。", name);
            replayStop.set(false);
            return;
        }
        replayIndex = 0;
        holdLeft = -1;
        stillTicks = 0;
        replayTicks = 0;
        lastTickPos = mc.player.getEntityPos();
        replaying = true;
        if (notify.get()) {
            info("【航线】开始回放：%s（%d 个航点）。", name, replayRoute.points.size());
        }
    }

    private void tickReplay() {
        if (!replaying || replayRoute == null) return;
        if (replayRoute.points.isEmpty()) {
            stopReplay("航线是空的");
            return;
        }
        if (replayIndex >= replayRoute.points.size()) {
            stopReplay("航线已走完");
            return;
        }
        replayTicks++;

        FlightRoutePoint point = replayRoute.points.get(replayIndex);
        double dx = point.x - mc.player.getX();
        double dy = point.y - mc.player.getY();
        double dz = point.z - mc.player.getZ();

        if (WaypointFollowLogic.reached(dx, dy, dz, arriveTolerance.get())) {
            releaseMoveKeys();
            if (holdLeft < 0) {
                holdLeft = Math.max(1, point.holdTicks > 0 ? point.holdTicks : holdTicksFallback.get());
            }
            holdLeft--;
            if (holdLeft <= 0) {
                replayIndex++;
                holdLeft = -1;
                if (debugMode.get()) {
                    info("【航线】到达第 %d 个航点。", replayIndex);
                }
            }
        } else {
            float targetYaw = WaypointFollowLogic.yawTo(dx, dz);
            float nextYaw = WaypointFollowLogic.stepYaw(mc.player.getYaw(), targetYaw, turnSpeed.get().floatValue());
            mc.player.setYaw(nextYaw);
            mc.player.setPitch(Math.max(-90.0f, Math.min(90.0f, point.pitch)));

            double speed = lastTickPos == null ? 0.0 : lastTickPos.distanceTo(mc.player.getEntityPos());
            mc.options.forwardKey.setPressed(speed <= cruiseSpeed.get());

            if (point.firework && replayTicks % 12 == 0) {
                fireworkPending = true;
            }
        }

        // 卡住判定
        double moved = lastTickPos == null ? 0.0 : lastTickPos.distanceTo(mc.player.getEntityPos());
        if (WaypointFollowLogic.barelyMoved(moved, 0.01)) {
            stillTicks++;
        } else {
            stillTicks = 0;
        }
        if (WaypointFollowLogic.stuck(stillTicks, stuckTicksLimit.get())) {
            stopReplay(String.format(Locale.ROOT, "第 %d 段超过 %d 刻没有移动", replayIndex + 1, stuckTicksLimit.get()));
            return;
        }
        lastTickPos = mc.player.getEntityPos();
    }

    private void stopReplay(String reason) {
        releaseKeys();
        replaying = false;
        replayIndex = 0;
        holdLeft = -1;
        stillTicks = 0;
        if (notify.get()) {
            warning("【航线】回放结束：%s。", reason);
        }
    }

    private void tickFirework() {
        if (fireworkPending) {
            mc.options.useKey.setPressed(true);
            fireworkPending = false;
            fireworkHold = true;
        } else if (fireworkHold) {
            mc.options.useKey.setPressed(false);
            fireworkHold = false;
        }
    }

    // ==================== 工具 ====================

    private void resetAll() {
        recording = false;
        scanning = false;
        replaying = false;
        replayRoute = null;
        replayIndex = 0;
        holdLeft = -1;
        stillTicks = 0;
        lastTickPos = null;
        replayTicks = 0;
        fireworkPending = false;
        fireworkHold = false;
        recorder.clear();
        recordingRoute = new FlightRoute();
        airByLayer = new int[0];
        shriekers.clear();
        sensorCount = 0;
        scannedBlocks = 0;
    }

    private void releaseMoveKeys() {
        mc.options.forwardKey.setPressed(false);
        mc.options.jumpKey.setPressed(false);
        mc.options.sneakKey.setPressed(false);
    }

    private void releaseKeys() {
        releaseMoveKeys();
        mc.options.useKey.setPressed(false);
    }

    private boolean isChunkLoaded(BlockPos pos) {
        return mc.world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static String sanitize(String raw) {
        if (raw == null) return "未命名";
        String name = raw.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
        return name.isEmpty() ? "未命名" : name;
    }

    private static Path routeDir() {
        return FabricLoader.getInstance().getGameDir().resolve("fo").resolve("routes");
    }

    private static Path routePath(String name) {
        return routeDir().resolve(name + ".json");
    }

    private static boolean writeFile(String name, String content) {
        try {
            Files.createDirectories(routeDir());
            Files.writeString(routePath(name), content, StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean writeRoute(String name, FlightRoute route) {
        return writeFile(name, route.toJson());
    }

    private static FlightRoute readRoute(String name) {
        Path path = routePath(name);
        try {
            if (!Files.exists(path)) return null;
            return FlightRoute.fromJson(Files.readString(path, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
