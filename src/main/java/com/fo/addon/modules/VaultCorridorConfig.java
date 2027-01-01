package com.fo.addon.modules;

import com.fo.addon.AddonTemplate;
import com.fo.addon.ancient.core.AncientSearchLogic;
import com.fo.addon.ancient.core.AncientSeedStore;
import com.fo.addon.pathing.IPathManager;
import com.fo.addon.pathing.PathManagers;
import com.fo.addon.utils.FoStopKey;
import com.fo.addon.utils.ManualDockSetting;
import com.fo.addon.utils.TrialChamberListSetting;
import com.fo.addon.utils.VaultEspLogic;
import com.fo.addon.utils.VaultPreviewLogic;
import com.fo.addon.vault.CorridorDigger;
import com.fo.addon.vault.CorridorAnnouncements;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.CorridorNetwork;
import com.fo.addon.vault.CorridorPlan;
import com.fo.addon.vault.FaceRetryLogic;
import com.fo.addon.vault.ManualDockStore;
import com.fo.addon.vault.TrialChainPlan;
import com.fo.addon.vault.TrialChamberRecord;
import com.fo.addon.vault.TrialChamberFieldScan;
import com.fo.addon.vault.TrialChamberStore;
import com.fo.addon.vault.TrialChamberVaultPredictor;
import com.fo.addon.vault.VaultCorridorCheckpointStore;
import com.fo.addon.vault.VaultConnectionEvidence;
import com.fo.addon.vault.VaultCorridorStore;
import com.fo.addon.vault.VaultGuardLogic;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.VaultBlock;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.EmptyChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

public abstract class VaultCorridorConfig extends meteordevelopment.meteorclient.systems.modules.Module {
    protected VaultCorridorConfig(meteordevelopment.meteorclient.systems.modules.Category category, String name, String description) {
        super(category, name, description);
    }

enum Stage {
    RECORDING, READY, TRAVEL, POSITION, DIG, BUILD, CLEAN, WAIT_CHUNK, PAUSED, DONE
}

SettingGroup sgGeneral = settings.getDefaultGroup();
SettingGroup sgTrials = settings.createGroup("试炼之地");
SettingGroup sgDock = settings.createGroup("手动接驳");
SettingGroup sgDig = settings.createGroup("挖掘");
SettingGroup sgSeed = settings.createGroup("种子");
SettingGroup sgRender = settings.createGroup("渲染");

Setting<Integer> scanRadius = sgGeneral.add(new IntSetting.Builder()
    .name("扫描半径")
    .description("搜索宝库的范围（格）。默认 128，只扫已加载区块。")
    .defaultValue(128)
    .range(32, 500)
    .sliderRange(32, 500)
    .visible(() -> false)
    .build());

Setting<Double> rescanInterval = sgGeneral.add(new DoubleSetting.Builder()
    .name("重扫间隔")
    .description("多久重新扫描一遍已加载区块（秒）。")
    .defaultValue(2.0)
    .min(0.5)
    .max(10.0)
    .sliderMin(0.5)
    .sliderMax(10.0)
    .visible(() -> false)
    .build());

Setting<Boolean> preview = sgGeneral.add(new BoolSetting.Builder()
    .name("预先渲染")
    .description("先画出整条通道；关掉只隐藏蓝色规划线，宝库和当前面照常显示。")
    .defaultValue(true)
    .build());

Setting<Boolean> start = sgGeneral.add(new BoolSetting.Builder()
    .name("开始")
    .description("第一次渲染完成后点一下，男中音才出发挖掘；暂停后只认继续。")
    .defaultValue(false)
    .build());

Setting<Boolean> pause = sgGeneral.add(new BoolSetting.Builder()
    .name("暂停")
    .description("立即暂停当前挖掘和走位，方便看卡在哪里；点「继续」接着干。")
    .defaultValue(false)
    .build());

Setting<Boolean> resume = sgGeneral.add(new BoolSetting.Builder()
    .name("继续")
    .description("暂停后打开这一项，回到当前面接着挖；会自动复位。")
    .defaultValue(false)
    .build());

Setting<Boolean> clearAbandoned = sgGeneral.add(new BoolSetting.Builder()
    .name("清空放弃记录")
    .description("清掉当前服务器记下的放弃宝库，重新预演；会自动复位。")
    .defaultValue(false)
    .build());

Setting<Boolean> clearConnected = sgGeneral.add(new BoolSetting.Builder()
    .name("清空已连")
    .description("清掉当前服务器记下的已连宝库，重新预演；会自动复位。")
    .defaultValue(false)
    .build());

Setting<Boolean> debugMode = sgGeneral.add(new BoolSetting.Builder()
    .name("调试模式")
    .description("默认关闭：所有播报和试炼之地列表都不显示坐标，只保留简短结果和操作提示。打开后才显示坐标、平面/脚高、具体方块、逐面施工与重试原因等详细播报；只在排查问题时开。")
    .defaultValue(false)
    .build());

Setting<Integer> corridorWidth = sgDig.add(new IntSetting.Builder()
    .name("通道宽度")
    .description("通道横向格数，2~3，默认 3；宝库永远在前进方向最右列，2 宽时宝库紧贴玩家右侧。")
    .defaultValue(CorridorGeometry.WIDTH)
    .range(CorridorGeometry.MIN_WIDTH, CorridorGeometry.MAX_WIDTH)
    .sliderRange(CorridorGeometry.MIN_WIDTH, CorridorGeometry.MAX_WIDTH)
    .build());

Setting<Integer> corridorHeight = sgDig.add(new IntSetting.Builder()
    .name("通道高度")
    .description("通道净高（脚层起算），2~3，默认 2；3 高时台阶头顶净空自动加到 5 格。")
    .defaultValue(CorridorGeometry.HEIGHT)
    .range(CorridorGeometry.MIN_HEIGHT, CorridorGeometry.MAX_HEIGHT)
    .sliderRange(CorridorGeometry.MIN_HEIGHT, CorridorGeometry.MAX_HEIGHT)
    .build());

Setting<String> floorBlock = sgDig.add(new StringSetting.Builder()
    .name("地板方块")
    .description("铺地板用的方块 id，必须是完整方块，默认海晶灯。")
    .defaultValue("minecraft:sea_lantern")
    .build());

Setting<Boolean> cleanAround = sgDig.add(new BoolSetting.Builder()
    .name("清理宝库周围")
    .description("每段挖到宝库后，把 26 邻格里的蜡烛、花盆、灯笼、铜格栅等全部挖掉；宝库本体和容器不动。")
    .defaultValue(true)
    .build());

Setting<Boolean> useBaritone = sgDig.add(new BoolSetting.Builder()
    .name("用男中音施工")
    .description("交给男中音 Builder 挖通道和铺地板；没有男中音时自动回退自写放置器。")
    .defaultValue(true)
    .build());

Setting<Integer> autoRetries = sgDig.add(new IntSetting.Builder()
    .name("自动重试次数")
    .description("男中音一面没做完、暂停或超时后自动重试几次；0 = 直接暂停等人。")
    .defaultValue(FaceRetryLogic.DEFAULT_RETRIES)
    .range(0, 10)
    .sliderRange(0, 10)
    .build());

Setting<Integer> minFloor = sgDig.add(new IntSetting.Builder()
    .name("最少地板")
    .description("背包里至少要有多少个地板方块才开工。")
    .defaultValue(64)
    .range(0, 512)
    .sliderRange(0, 512)
    .build());

Setting<Integer> pickPercent = sgDig.add(new IntSetting.Builder()
    .name("镐耐久下限")
    .description("镐剩余耐久低于这个百分比就换下一把。")
    .defaultValue(20)
    .range(5, 80)
    .sliderRange(5, 80)
    .build());

Setting<Double> reach = sgDig.add(new DoubleSetting.Builder()
    .name("可及距离")
    .description("挖和放的最大距离，硬夹 4.5 格，超过服务端不认。")
    .defaultValue(4.5)
    .min(3.0)
    .max(5.0)
    .sliderMin(3.0)
    .sliderMax(5.0)
    .build());

Setting<Integer> stuckTicks = sgDig.add(new IntSetting.Builder()
    .name("卡住判定")
    .description("连续多少游戏刻没有一块挖掉就判卡住。")
    .defaultValue(60)
    .range(20, 200)
    .sliderRange(20, 200)
    .build());

Setting<Boolean> autoWalk = sgDig.add(new BoolSetting.Builder()
    .name("自动前进")
    .description("一面挖完自动往前走一格。")
    .defaultValue(true)
    .build());

Setting<Boolean> stepMode = sgDig.add(new BoolSetting.Builder()
    .name("单步")
    .description("每挖一块停一下，方便盯着看。")
    .defaultValue(false)
    .build());

Setting<String> seedSetting = sgSeed.add(new StringSetting.Builder()
    .name("种子")
    .description("试炼之地推演用的世界种子，和古城同一个种子。")
    .defaultValue("-7346913998703726680")
    .build());

Setting<Boolean> applySeed = sgSeed.add(new BoolSetting.Builder()
    .name("应用种子")
    .description("保存输入框里的种子，之后开模块自动使用；会自动复位。")
    .defaultValue(false)
    .build());

Setting<Boolean> predict = sgSeed.add(new BoolSetting.Builder()
    .name("种子推演")
    .description("用种子推算未加载区块里整座试炼之地的不详宝库。")
    .defaultValue(true)
    .visible(() -> false)
    .build());

Setting<SettingColor> vaultColor = sgRender.add(new ColorSetting.Builder()
    .name("宝库颜色")
    .description("还没连上的宝库颜色。")
    .defaultValue(new SettingColor(255, 210, 40, 220))
    .build());

Setting<SettingColor> predictedColor = sgRender.add(new ColorSetting.Builder()
    .name("预测颜色")
    .description("全量种子推演出来、还没实地确认的宝库颜色。")
    .defaultValue(new SettingColor(255, 240, 120, 180))
    .visible(() -> false)
    .build());

Setting<SettingColor> targetColor = sgRender.add(new ColorSetting.Builder()
    .name("当前目标")
    .description("正在挖向的宝库颜色。")
    .defaultValue(new SettingColor(255, 120, 30, 240))
    .build());

Setting<SettingColor> startColor = sgRender.add(new ColorSetting.Builder()
    .name("起点颜色")
    .description("起点宝库的颜色，额外带一个 3×3×3 白框。")
    .defaultValue(new SettingColor(255, 255, 255, 240))
    .build());

Setting<SettingColor> connectedColor = sgRender.add(new ColorSetting.Builder()
    .name("已连颜色")
    .description("已经连上的宝库颜色。")
    .defaultValue(new SettingColor(80, 255, 120, 220))
    .build());

Setting<SettingColor> abandonedColor = sgRender.add(new ColorSetting.Builder()
    .name("放弃颜色")
    .description("放弃的宝库颜色。")
    .defaultValue(new SettingColor(255, 70, 70, 220))
    .build());

Setting<Boolean> renderVault = sgRender.add(new BoolSetting.Builder()
    .name("渲染宝库")
    .description("把所有宝库画成实心方块；关掉只隐藏方块，不影响扫描和施工。")
    .defaultValue(true)
    .build());

Setting<Boolean> renderRoute = sgRender.add(new BoolSetting.Builder()
    .name("渲染路线")
    .description("画通道轮廓；每个面只画一个整框，不再逐格小方块。")
    .defaultValue(true)
    .build());

Setting<SettingColor> routeColor = sgRender.add(new ColorSetting.Builder()
    .name("路线颜色")
    .description("预先渲染的通道轮廓颜色。")
    .defaultValue(new SettingColor(255, 255, 255, 230))
    .visible(renderRoute::get)
    .build());

Setting<Boolean> renderFace = sgRender.add(new BoolSetting.Builder()
    .name("渲染当前面")
    .description("把正在挖的那一面方块画成白框。")
    .defaultValue(true)
    .build());

Setting<Boolean> renderFloor = sgRender.add(new BoolSetting.Builder()
    .name("渲染地板")
    .description("画海晶灯地板带。默认开，这是判断路线走向的主要参照。")
    .defaultValue(true)
    .build());

Setting<SettingColor> floorColor = sgRender.add(new ColorSetting.Builder()
    .name("地板颜色")
    .description("预先渲染画的海晶灯地板带。")
    .defaultValue(new SettingColor(0, 160, 255, 120))
    .visible(renderFloor::get)
    .build());

Setting<SettingColor> faceColor = sgRender.add(new ColorSetting.Builder()
    .name("当前面颜色")
    .description("正在挖的那一面方块框。")
    .defaultValue(new SettingColor(255, 255, 255, 200))
    .build());
}
