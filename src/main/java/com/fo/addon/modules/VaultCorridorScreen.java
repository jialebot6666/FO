package com.fo.addon.modules;

import com.fo.addon.utils.NativeSettingsBridge;
import com.fo.addon.vault.CorridorGeometry;
import com.fo.addon.vault.VaultCorridorMidStartLogic;
import com.fo.addon.vault.VaultCorridorPanelLogic;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.containers.WSection;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.containers.WVerticalList;
import meteordevelopment.meteorclient.gui.widgets.input.WDoubleEdit;
import meteordevelopment.meteorclient.gui.widgets.input.WIntEdit;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WMinus;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPlus;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.MinecraftClient;

import java.util.List;

/**
 * FO 不详宝库盾构机独立控制面板：状态总览 + 运行按钮 + 分页设置。
 * 所有控件直接读写原模块的 Setting 对象，不改设置名/组名/配置键，老配置不受影响。
 */
public class VaultCorridorScreen extends WindowScreen {
    private static final Color COLOR_ACTIVE = new Color(124, 227, 180);
    private static final Color COLOR_ACCENT = new Color(255, 159, 98);
    private static final Color COLOR_MUTED = new Color(150, 145, 155);
    private static final Color PROGRESS_BG = new Color(48, 42, 48);
    private static final Color PROGRESS_FILL = new Color(255, 159, 98);

    public enum Tab {
        OVERVIEW("总览"),
        TRIALS("试炼之地"),
        DOCK("手动接驳"),
        TUNNEL("通道"),
        RENDER("渲染"),
        SEED("种子");

        private final String label;

        Tab(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final FOVaultCorridor module;
    private Tab tab = Tab.OVERVIEW;
    private boolean showAdvanced;
    private int refreshTicks;

    private WLabel badge;
    private WLabel statusValue;
    private WLabel progressValue;
    private WLabel connectedValue;
    private WLabel routeValue;
    private WLabel sizeValue;
    private WLabel hintValue;
    private WLabel midStatusValue;
    private WProgressBar progressBar;
    private WLabel percentLabel;

    public VaultCorridorScreen(GuiTheme theme, FOVaultCorridor module) {
        super(theme, "FO 不详宝库盾构机");
        this.module = module;
    }

    @Override
    public void initWidgets() {
        WVerticalList root = add(theme.verticalList()).minWidth(780).expandX().widget();
        root.spacing = 6;

        buildOverviewCard(root);
        buildTabs(root);
        WVerticalList content = root.add(theme.verticalList()).expandX().widget();
        content.spacing = 4;
        buildTabContent(content);
        buildFooter(root);

        updateOverview();
    }

    @Override
    public void tick() {
        super.tick();
        if (++refreshTicks >= 4) {
            refreshTicks = 0;
            updateOverview();
        }
    }

    private void buildOverviewCard(WVerticalList root) {
        WSection section = root.add(theme.section("施工概览", true)).expandX().widget();

        WHorizontalList top = section.add(theme.horizontalList()).expandX().widget();
        badge = top.add(theme.label("○ 未开始")).widget();
        badge.color(COLOR_MUTED);
        sizeValue = top.add(theme.label("通道：3 宽 × 2 高")).expandCellX().right().widget();
        sizeValue.color(COLOR_MUTED);

        WHorizontalList progressRow = section.add(theme.horizontalList()).expandX().widget();
        progressBar = progressRow.add(new WProgressBar()).expandX().widget();
        percentLabel = progressRow.add(theme.label("0%")).widget();
        percentLabel.color(COLOR_ACCENT);

        WTable metrics = section.add(theme.table()).expandX().widget();
        statusValue = addMetric(metrics, "当前状态", "未开始");
        progressValue = addMetric(metrics, "当前进度", "未生成图纸");
        connectedValue = addMetric(metrics, "宝库进度", "已连 0 · 放弃 0");
        routeValue = addMetric(metrics, "图纸", "尚未生成");
        metrics.row();
    }

    private WLabel addMetric(WTable table, String name, String value) {
        WVerticalList column = table.add(theme.verticalList()).minWidth(120).widget();
        WLabel key = column.add(theme.label(name)).widget();
        key.color(COLOR_MUTED);
        return column.add(theme.label(value)).widget();
    }

    private void buildTabs(WVerticalList root) {
        WHorizontalList tabs = root.add(theme.horizontalList()).expandX().widget();
        tabs.spacing = 3;
        for (Tab value : Tab.values()) {
            WButton button = tabs.add(theme.button(value == tab ? "● " + value.label() : value.label()))
                .expandX().widget();
            button.action = () -> {
                if (tab != value) {
                    tab = value;
                    reload();
                }
            };
        }
    }

    private void buildTabContent(WVerticalList content) {
        switch (tab) {
            case OVERVIEW -> buildOverviewTab(content);
            case TRIALS -> buildTrialsTab(content);
            case DOCK -> buildDockTab(content);
            case TUNNEL -> buildTunnelTab(content);
            case RENDER -> buildRenderTab(content);
            case SEED -> buildSeedTab(content);
        }
    }

    // ==================== 总览 ====================

    private void buildOverviewTab(WVerticalList content) {
        WSection run = content.add(theme.section("运行控制", true)).expandX().widget();

        WHorizontalList actions = run.add(theme.horizontalList()).expandX().widget();
        actions.spacing = 4;
        WButton start = actions.add(theme.button("▶ 开始")).expandX().widget();
        start.action = () -> module.start.set(true);
        WButton pause = actions.add(theme.button("Ⅱ 暂停")).expandX().widget();
        pause.action = () -> module.pause.set(true);
        WButton resume = actions.add(theme.button("▶ 继续")).expandX().widget();
        resume.action = () -> module.resume.set(true);

        WTable switches = run.add(theme.table()).expandX().widget();
        addCheckbox(switches, "预先渲染", "先画出整条通道；关掉只隐藏蓝色规划线，宝库和当前面照常显示。", module.preview);
        addCheckbox(switches, "调试模式", "打开后聊天播报和列表显示坐标与逐面施工细节，只在排查问题时开。", module.debugMode);

        WHorizontalList clears = run.add(theme.horizontalList()).expandX().widget();
        clears.spacing = 4;
        WButton clearConnected = clears.add(theme.button("清空已连")).expandX().widget();
        clearConnected.action = () -> module.clearConnected.set(true);
        WButton clearAbandoned = clears.add(theme.button("清空放弃记录")).expandX().widget();
        clearAbandoned.action = () -> module.clearAbandoned.set(true);

        WSection midSection = content.add(theme.section("中途启动", true)).expandX().widget();
        midStatusValue = midSection.add(theme.label("未设置：从图纸起点正常施工。", 520)).expandX().widget();
        midStatusValue.color(COLOR_MUTED);
        WHorizontalList midActions = midSection.add(theme.horizontalList()).expandX().widget();
        midActions.spacing = 4;
        WButton recordMid = midActions.add(theme.button("记录当前位置为中途启动点")).expandX().widget();
        recordMid.action = () -> {
            module.recordMidStart();
            reload();
        };
        WButton clearMid = midActions.add(theme.button("取消中途启动点")).expandX().widget();
        clearMid.action = () -> {
            module.clearMidStart();
            reload();
        };
        WLabel midTip = midSection.add(theme.label(
            "站在预演路线附近（16 格内）记录：自动对齐最近路线面，只从该面往前挖，前面不挖。想换点请先取消再重新记录。", 520))
            .expandX().widget();
        midTip.color(COLOR_MUTED);

        WSection hintSection = content.add(theme.section("当前提示", true)).expandX().widget();
        hintValue = hintSection.add(theme.label("等待记录试炼之地。", 520)).expandX().widget();
        hintValue.color(COLOR_MUTED);

        WSection flow = content.add(theme.section("流程", true)).expandX().widget();
        WLabel step = flow.add(theme.label(
            "1. 在「试炼之地」加载区块后点「记录当前位置」，可记 1~10 座（每行可单独删除）。\n"
            + "2. 需要接力旧隧道时，在「手动接驳」站到海晶灯上记录出发点 / 接入点。\n"
            + "3. 在「通道」选好宽度、高度和地板方块，等预演完成后回到起点附近点「开始」。\n"
            + "4. 施工中随时可「暂停 / 继续」；改过宽度或高度会作废旧图纸并重新预演。", 520))
            .expandX().widget();
        step.color(COLOR_MUTED);
    }

    // ==================== 试炼之地 ====================

    private void buildTrialsTab(WVerticalList content) {
        WSection section = content.add(theme.section("试炼之地列表", true)).expandX().widget();

        WLabel header = section.add(theme.label(module.trialList.headerText(), 520)).expandX().widget();
        header.color(COLOR_MUTED);

        List<String> rows = module.trialList.rowLines();
        if (rows.isEmpty()) {
            WLabel empty = section.add(theme.label("还没有记录任何试炼之地：走到试炼之地里加载区块后点下面的「记录当前位置」。", 520))
                .expandX().widget();
            empty.color(COLOR_MUTED);
        } else {
            WTable table = section.add(theme.table()).expandX().widget();
            for (int i = 0; i < rows.size(); i++) {
                table.add(theme.label(rows.get(i))).expandCellX().widget();
                WButton delete = table.add(theme.button("删除")).widget();
                int index = i;
                delete.action = () -> {
                    module.trialList.removeAt(index);
                    reload();
                };
                table.row();
            }
        }

        WLabel footer = section.add(theme.label(module.trialList.footerText(), 520)).expandX().widget();
        footer.color(COLOR_MUTED);

        WHorizontalList actions = section.add(theme.horizontalList()).expandX().widget();
        actions.spacing = 4;
        WButton confirm = actions.add(theme.button("记录当前位置（下一号）")).expandX().widget();
        confirm.action = () -> {
            module.trialList.confirmCurrent();
            reload();
        };
        WButton removeLast = actions.add(theme.button("删除最后一号")).expandX().widget();
        removeLast.action = () -> {
            module.trialList.removeLast();
            reload();
        };
        WButton clear = actions.add(theme.button("清空列表")).expandX().widget();
        clear.action = () -> {
            module.trialList.clearAll();
            reload();
        };
    }

    // ==================== 手动接驳 ====================

    private void buildDockTab(WVerticalList content) {
        WSection section = content.add(theme.section("手动接驳点", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addDockRow(table, "手动出发点", module.manualDock.startStatus(), module.manualDock.startSelected(),
            () -> module.manualDock.recordStart(), () -> module.manualDock.clearStart());
        addDockRow(table, "手动接入点", module.manualDock.endStatus(), module.manualDock.endSelected(),
            () -> module.manualDock.recordEnd(), () -> module.manualDock.clearEnd());

        WLabel summary = section.add(theme.label("当前路线：" + module.manualDock.summary(), 520))
            .expandX().widget();
        summary.color(COLOR_ACCENT);

        WLabel tip = section.add(theme.label(
            "站在当前地板方块（默认海晶灯）上记录；手动点按服务器 + 维度保存，并随冻结图纸与断点一起恢复。", 520))
            .expandX().widget();
        tip.color(COLOR_MUTED);
    }

    private void addDockRow(WTable table, String name, String status, boolean selected,
                            Runnable record, Runnable clear) {
        WVerticalList info = table.add(theme.verticalList()).expandCellX().widget();
        info.add(theme.label(name)).widget();
        WLabel desc = info.add(theme.label(status, 280)).widget();
        desc.color(COLOR_MUTED);

        WButton recordBtn = table.add(theme.button(selected ? "重新记录" : "记录脚下地板")).widget();
        recordBtn.action = () -> {
            record.run();
            reload();
        };
        WButton clearBtn = table.add(theme.button("清除")).widget();
        clearBtn.action = () -> {
            clear.run();
            reload();
        };
        table.row();
    }

    // ==================== 通道 ====================

    private void buildTunnelTab(WVerticalList content) {
        WSection shape = content.add(theme.section("通道尺寸", true)).expandX().widget();
        WTable shapeTable = shape.add(theme.table()).expandX().widget();
        addStepper(shapeTable, "通道宽度", "通道横向格数，2~3，默认 3；宝库永远在前进方向最右列。",
            module.corridorWidth, CorridorGeometry.MIN_WIDTH, CorridorGeometry.MAX_WIDTH, "格");
        addStepper(shapeTable, "通道高度", "通道净高（脚层起算），2~3，默认 2；3 高时台阶头顶净空加到 5 格。",
            module.corridorHeight, CorridorGeometry.MIN_HEIGHT, CorridorGeometry.MAX_HEIGHT, "格");
        WLabel sizeTip = shape.add(theme.label(
            "改宽度或高度会作废旧尺寸的冻结图纸与断点，自动重新预演；已挖好的旧通道不会被拆。", 520))
            .expandX().widget();
        sizeTip.color(COLOR_MUTED);

        WSection material = content.add(theme.section("材料与施工", true)).expandX().widget();
        WTable table = material.add(theme.table()).expandX().widget();

        addInfo(table, "地板方块", "铺地板用的方块 id，必须是完整方块，默认 minecraft:sea_lantern。");
        WTextBox floorBox = table.add(theme.textBox(module.floorBlock.get())).minWidth(220).widget();
        floorBox.actionOnUnfocused = () -> {
            String text = floorBox.get().trim();
            if (!text.isEmpty()) module.floorBlock.set(text);
        };
        table.row();

        addCheckbox(table, "用男中音施工", "交给男中音 Builder 挖通道和铺地板；没有男中音时自动回退自写放置器。", module.useBaritone);
        addCheckbox(table, "清理宝库周围", "每段挖到宝库后，把 26 邻格里的蜡烛、花盆、灯笼、铜格栅等全部挖掉。", module.cleanAround);
        addStepper(table, "自动重试次数", "男中音一面没做完、暂停或超时后自动重试几次；0 = 直接暂停等人。",
            module.autoRetries, 0, 10, "次");

        WSection advanced = content.add(theme.section("高级设置", true)).expandX().widget();
        WHorizontalList advRow = advanced.add(theme.horizontalList()).expandX().widget();
        WCheckbox toggle = advRow.add(theme.checkbox(showAdvanced)).widget();
        WLabel toggleLabel = advRow.add(theme.label("显示高级设置（默认收起）")).expandCellX().widget();
        toggleLabel.color(COLOR_MUTED);
        toggle.action = () -> {
            showAdvanced = toggle.checked;
            reload();
        };
        if (showAdvanced) {
            WTable advTable = advanced.add(theme.table()).expandX().widget();
            addStepper(advTable, "最少地板", "背包里至少要有多少个地板方块才开工。", module.minFloor, 0, 512, "个");
            addStepper(advTable, "镐耐久下限", "镐剩余耐久低于这个百分比就换下一把。", module.pickPercent, 5, 80, "%");
            addInfo(advTable, "可及距离", "挖和放的最大距离，硬夹 4.5 格，超过服务端不认。");
            WDoubleEdit reachEdit = advTable.add(theme.doubleEdit(module.reach.get(), 3.0, 5.0, 3.0, 5.0, 1, false))
                .minWidth(160).widget();
            reachEdit.action = () -> module.reach.set(reachEdit.get());
            advTable.row();
            addCheckbox(advTable, "自动前进", "一面挖完自动往前走一格。", module.autoWalk);
            addCheckbox(advTable, "单步", "每挖一块停一下，方便盯着看。", module.stepMode);
            addStepper(advTable, "卡住判定", "连续多少游戏刻没有一块挖掉就判卡住。", module.stuckTicks, 20, 200, "刻");
        }
    }

    // ==================== 渲染 ====================

    private void buildRenderTab(WVerticalList content) {
        WSection section = content.add(theme.section("渲染开关", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addCheckbox(table, "渲染宝库", "把所有宝库画成实心方块；关掉只隐藏方块，不影响扫描和施工。", module.renderVault);
        addCheckbox(table, "渲染路线", "画通道轮廓；每个面只画一个整框，不再逐格小方块。", module.renderRoute);
        addCheckbox(table, "渲染当前面", "把正在挖的那一面方块画成白框。", module.renderFace);
        addCheckbox(table, "渲染地板", "画海晶灯地板带。默认开，这是判断路线走向的主要参照。", module.renderFloor);

        WLabel note = section.add(theme.label(
            "宝库、目标、起点、已连、放弃、路线、地板和当前面的颜色在原生设置页里调（点底部「原生设置页」）。", 520))
            .expandX().widget();
        note.color(COLOR_MUTED);
    }

    // ==================== 种子 ====================

    private void buildSeedTab(WVerticalList content) {
        WSection section = content.add(theme.section("世界种子", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addInfo(table, "种子", "试炼之地推演用的世界种子，和古城同一个种子。");
        WTextBox seedBox = table.add(theme.textBox(module.seedSetting.get())).minWidth(260).widget();
        seedBox.actionOnUnfocused = () -> module.seedSetting.set(seedBox.get().trim());
        table.row();

        WButton apply = section.add(theme.button("应用种子并重新预演")).expandX().widget();
        apply.action = () -> {
            module.seedSetting.set(seedBox.get().trim());
            module.applySeed.set(true);
        };

        WLabel tip = section.add(theme.label("应用种子会清空当前预演并重新生成图纸；和已记录试炼之地时用的种子不一致会拒绝规划。", 520))
            .expandX().widget();
        tip.color(COLOR_MUTED);
    }

    // ==================== 底部 ====================

    private void buildFooter(WVerticalList root) {
        root.add(theme.horizontalSeparator()).expandX();
        WHorizontalList footer = root.add(theme.horizontalList()).expandX().widget();
        WLabel live = footer.add(theme.label("修改即时生效，自动保存到模块配置")).expandCellX().widget();
        live.color(COLOR_MUTED);

        WButton nativeBtn = footer.add(theme.button("原生设置页")).widget();
        nativeBtn.action = () -> {
            MinecraftClient client = MinecraftClient.getInstance();
            NativeSettingsBridge.bypass = true;
            try {
                client.setScreen(theme.moduleScreen(module));
            } finally {
                NativeSettingsBridge.bypass = false;
            }
        };

        WButton reset = footer.add(theme.button("恢复默认")).widget();
        reset.action = this::resetDefaults;

        WButton done = footer.add(theme.button("完成")).widget();
        done.action = this::close;
    }

    private void resetDefaults() {
        module.preview.reset();
        module.debugMode.reset();
        module.corridorWidth.reset();
        module.corridorHeight.reset();
        module.floorBlock.reset();
        module.useBaritone.reset();
        module.cleanAround.reset();
        module.autoRetries.reset();
        module.minFloor.reset();
        module.pickPercent.reset();
        module.reach.reset();
        module.autoWalk.reset();
        module.stepMode.reset();
        module.stuckTicks.reset();
        module.renderVault.reset();
        module.renderRoute.reset();
        module.renderFace.reset();
        module.renderFloor.reset();
        module.seedSetting.reset();
        reload();
    }

    // ==================== 控件辅助 ====================

    private void addInfo(WTable table, String name, String description) {
        WVerticalList info = table.add(theme.verticalList()).expandCellX().widget();
        info.add(theme.label(name)).widget();
        WLabel desc = info.add(theme.label(description, 260)).widget();
        desc.color(COLOR_MUTED);
    }

    private void addCheckbox(WTable table, String name, String description, Setting<Boolean> setting) {
        addInfo(table, name, description);
        WCheckbox checkbox = table.add(theme.checkbox(setting.get())).centerY().widget();
        checkbox.action = () -> setting.set(checkbox.checked);
        table.row();
    }

    private void addStepper(WTable table, String name, String description, Setting<Integer> setting,
                            int min, int max, String unit) {
        addInfo(table, name, description);

        WHorizontalList controls = table.add(theme.horizontalList()).centerY().widget();
        controls.spacing = 2;
        WMinus minus = controls.add(theme.minus()).widget();
        WLabel value = controls.add(theme.label(String.valueOf(setting.get()))).minWidth(30).centerY().widget();
        value.color(COLOR_ACCENT);
        WPlus plus = controls.add(theme.plus()).widget();
        controls.add(theme.label(unit)).centerY().widget();

        minus.action = () -> {
            setting.set(step(setting.get(), -1, min, max));
            value.set(String.valueOf(setting.get()));
        };
        plus.action = () -> {
            setting.set(step(setting.get(), 1, min, max));
            value.set(String.valueOf(setting.get()));
        };
        table.row();
    }

    private static int step(int value, int delta, int min, int max) {
        return Math.max(min, Math.min(max, value + delta));
    }

    // ==================== 动态刷新 ====================

    private void updateOverview() {
        if (badge == null) {
            return;
        }
        String stage = module.stage == null ? "RECORDING" : module.stage.name();
        String label = VaultCorridorPanelLogic.stageLabel(stage);
        boolean busy = stage.equals("TRAVEL") || stage.equals("POSITION") || stage.equals("DIG")
            || stage.equals("BUILD") || stage.equals("CLEAN");
        String badgeText = (busy ? "● " : stage.equals("PAUSED") ? "Ⅱ " : "○ ") + label;
        badge.set(badgeText);
        badge.color(stage.equals("DONE") || busy ? COLOR_ACTIVE : stage.equals("PAUSED") ? COLOR_ACCENT : COLOR_MUTED);

        statusValue.set(label);
        statusValue.color(busy ? COLOR_ACTIVE : theme.textColor());
        sizeValue.set("通道：" + VaultCorridorPanelLogic.sizeText(module.corridorWidth.get(), module.corridorHeight.get()));

        String scope = module.currentScope();
        connectedValue.set("已连 " + module.store.connectedCount(scope) + " · 放弃 " + module.store.abandonedCount(scope));

        int totalFaces = 0;
        int doneFaces = 0;
        int routeCount = 0;
        for (int i = 0; i < module.plannedRoutes.size(); i++) {
            CorridorGeometry.Route r = module.plannedRoutes.get(i);
            if (r == null) continue;
            routeCount++;
            int n = r.faces().size();
            totalFaces += n;
            if (i < module.stepIndex) {
                doneFaces += n;
            } else if (i == module.stepIndex) {
                doneFaces += Math.max(0, Math.min(module.faceIndex, n));
            }
        }
        if (stage.equals("DONE")) {
            doneFaces = totalFaces;
        }
        progressValue.set(VaultCorridorPanelLogic.progressText(module.stepIndex, module.steps.size(),
            module.faceIndex, module.faces == null ? 0 : module.faces.size()));
        routeValue.set(totalFaces > 0 ? routeCount + " 段 · " + totalFaces + " 面" : "尚未生成");
        progressBar.setProgress(VaultCorridorPanelLogic.progress(totalFaces, doneFaces));
        percentLabel.set(Math.round(VaultCorridorPanelLogic.progress(totalFaces, doneFaces) * 100) + "%");

        if (midStatusValue != null) {
            if (module.midStartActive && VaultCorridorMidStartLogic.validFace(
                module.plannedRoutes, module.midStartStep, module.midStartFace)) {
                CorridorGeometry.Route midRoute = module.plannedRoutes.get(module.midStartStep);
                int faceCount = midRoute.faces().size();
                int totalFacesMid = VaultCorridorMidStartLogic.totalFaces(module.plannedRoutes);
                int before = 0;
                for (int i = 0; i < module.midStartStep; i++) {
                    CorridorGeometry.Route r = module.plannedRoutes.get(i);
                    if (r != null) before += r.faces().size();
                }
                before += module.midStartFace;
                int pct = totalFacesMid <= 0 ? 0 : (int) Math.round(before * 100.0 / totalFacesMid);
                midStatusValue.set("已设置：第 " + (module.midStartStep + 1) + "/" + module.plannedRoutes.size()
                    + " 段 · 第 " + (module.midStartFace + 1) + "/" + faceCount + " 面（总进度约 " + pct
                    + "%，前面 " + before + " 面不挖，只向前挖）");
                midStatusValue.color(COLOR_ACCENT);
            } else {
                midStatusValue.set("未设置：从图纸起点正常施工。");
                midStatusValue.color(COLOR_MUTED);
            }
        }
        if (hintValue != null) {
            String hint = module.manualBrief == null ? "" : module.manualBrief.trim();
            if (hint.isEmpty()) {
                hint = switch (stage) {
                    case "READY" -> "图纸已就绪：回到起点附近点「开始」。";
                    case "PAUSED" -> "已暂停：处理完毕后点「继续」沿原路接着挖。";
                    case "DONE" -> "全部宝库已处理完毕。";
                    case "RECORDING" -> "等待记录试炼之地或生成预演。";
                    default -> "正在施工，可随时暂停。";
                };
            }
            hintValue.set(hint);
        }
    }

    private static final class WProgressBar extends WWidget {
        private double progress;

        void setProgress(double progress) {
            this.progress = Math.max(0, Math.min(1, progress));
        }

        @Override
        protected void onCalculateSize() {
            width = theme.scale(240);
            height = theme.scale(7);
        }

        @Override
        protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
            renderer.quad(x, y, width, height, PROGRESS_BG);
            double fill = width * progress;
            if (fill > 0) renderer.quad(x, y, fill, height, PROGRESS_FILL);
        }
    }
}
