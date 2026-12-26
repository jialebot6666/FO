package com.fo.addon.modules;

import com.fo.addon.elytra.hell.HellFlightLogic;
import com.fo.addon.elytra.hell.HellFlightPanelLogic;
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
import meteordevelopment.meteorclient.gui.widgets.input.WDropdown;
import meteordevelopment.meteorclient.gui.widgets.input.WIntEdit;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.gui.widgets.pressable.WCheckbox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WMinus;
import meteordevelopment.meteorclient.gui.widgets.pressable.WPlus;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.MinecraftClient;

import java.util.Locale;

/**
 * FO 地狱飞行的独立控制面板：状态总览、目的地、启停按钮与分区设置。
 *
 * <p>通过 {@code GuiTheme.moduleScreen} 混入接管右键模块入口；所有控件读写原有 Setting，
 * 不改设置名与分组配置键，老配置不受影响。
 */
public class HellFlightScreen extends WindowScreen {
    private static final Color COLOR_ACTIVE = new Color(124, 227, 180);
    private static final Color COLOR_ACCENT = new Color(255, 159, 98);
    private static final Color COLOR_MUTED = new Color(150, 145, 155);
    private static final Color PROGRESS_BG = new Color(48, 42, 48);
    private static final Color PROGRESS_FILL = new Color(255, 159, 98);

    public enum Tab {
        BASIC("基础"),
        SUPPLY("补给"),
        SAFETY("安全"),
        FLIGHT("飞行");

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

    private final FOHellFlight module;
    private Tab tab = Tab.BASIC;
    private int refreshTicks;

    private WLabel badge;
    private WLabel segmentLabel;
    private WLabel statusValue;
    private WLabel segmentValue;
    private WLabel distanceValue;
    private WLabel remainingValue;
    private WLabel speedValue;
    private WLabel etaValue;
    private WLabel percentLabel;
    private WLabel coordLabel;
    private WProgressBar progressBar;

    public HellFlightScreen(GuiTheme theme, FOHellFlight module) {
        super(theme, "FO 地狱飞行");
        this.module = module;
    }

    @Override
    public void initWidgets() {
        WVerticalList root = add(theme.verticalList()).minWidth(780).expandX().widget();
        root.spacing = 6;

        buildOverview(root);

        WHorizontalList columns = root.add(theme.horizontalList()).expandX().widget();
        columns.spacing = 6;

        WVerticalList left = columns.add(theme.verticalList()).minWidth(292).widget();
        left.spacing = 6;
        WVerticalList right = columns.add(theme.verticalList()).expandX().widget();
        right.spacing = 6;

        buildDestination(left);
        buildFlightControl(left);
        buildTabs(right);
        buildTabContent(right);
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

    private void buildOverview(WVerticalList root) {
        WSection section = root.add(theme.section("飞行概览", true)).expandX().widget();

        WHorizontalList top = section.add(theme.horizontalList()).expandX().widget();
        badge = top.add(theme.label("○ 空闲")).widget();
        badge.color(COLOR_MUTED);
        segmentLabel = top.add(theme.label("当前段数：1")).expandCellX().right().widget();
        segmentLabel.color(COLOR_MUTED);

        WHorizontalList progressRow = section.add(theme.horizontalList()).expandX().widget();
        progressBar = progressRow.add(new WProgressBar()).expandX().widget();
        percentLabel = progressRow.add(theme.label("0%")).widget();
        percentLabel.color(COLOR_ACCENT);

        WTable metrics = section.add(theme.table()).expandX().widget();
        statusValue = addMetric(metrics, "当前状态", "空闲");
        segmentValue = addMetric(metrics, "当前段数", "1");
        distanceValue = addMetric(metrics, "已飞距离", "0 格");
        distanceValue.color(COLOR_ACCENT);
        remainingValue = addMetric(metrics, "剩余距离", "0 格");
        speedValue = addMetric(metrics, "平均速度", "0.0 格/秒");
        etaValue = addMetric(metrics, "预计剩余", "未知");
        metrics.row();
    }

    private WLabel addMetric(WTable table, String name, String value) {
        WVerticalList column = table.add(theme.verticalList()).minWidth(112).widget();
        WLabel key = column.add(theme.label(name)).widget();
        key.color(COLOR_MUTED);
        return column.add(theme.label(value)).widget();
    }

    private void buildDestination(WVerticalList left) {
        WSection section = left.add(theme.section("目的地", true)).expandX().widget();

        WTable table = section.add(theme.table()).expandX().widget();

        table.add(theme.label("目的地 X")).widget();
        WIntEdit xEdit = table.add(theme.intEdit(module.targetX.get(), -30000000, 30000000, true))
            .minWidth(130).expandCellX().widget();
        xEdit.action = () -> module.targetX.set(xEdit.get());
        table.row();

        table.add(theme.label("目的地 Z")).widget();
        WIntEdit zEdit = table.add(theme.intEdit(module.targetZ.get(), -30000000, 30000000, true))
            .minWidth(130).expandCellX().widget();
        zEdit.action = () -> module.targetZ.set(zEdit.get());
        table.row();

        coordLabel = section.add(theme.label("当前坐标：未进入游戏")).expandX().widget();
        coordLabel.color(COLOR_MUTED);

        WButton fill = section.add(theme.button("填入当前 XZ")).expandX().widget();
        fill.action = () -> {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.player == null) return;
            int x = client.player.getBlockPos().getX();
            int z = client.player.getBlockPos().getZ();
            module.targetX.set(x);
            module.targetZ.set(z);
            xEdit.set(x);
            zEdit.set(z);
        };
    }

    private void buildFlightControl(WVerticalList left) {
        WSection section = left.add(theme.section("飞行控制", true)).expandX().widget();

        WHorizontalList actions = section.add(theme.horizontalList()).expandX().widget();
        actions.spacing = 4;

        WButton start = actions.add(theme.button("▶ 开始飞行")).expandX().widget();
        start.action = () -> module.start.set(true);

        WButton stop = actions.add(theme.button("■ 停止飞行")).expandX().widget();
        stop.action = () -> module.stop.set(true);

        WLabel tip = section.add(theme.label("启动前会检查三把鞘翅、精准采集镐、末影箱与补给物资；缺少物资会直接提示缺口。", 260))
            .expandX().widget();
        tip.color(COLOR_MUTED);
    }

    private void buildTabs(WVerticalList right) {
        WHorizontalList tabs = right.add(theme.horizontalList()).expandX().widget();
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

    private void buildTabContent(WVerticalList right) {
        switch (tab) {
            case BASIC -> buildBasic(right);
            case SUPPLY -> buildSupply(right);
            case SAFETY -> buildSafety(right);
            case FLIGHT -> buildFlight(right);
        }
    }

    private void buildBasic(WVerticalList right) {
        WSection section = right.add(theme.section("基础设置", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addInfo(table, "食物", "自动进食和补给使用的食物，默认金苹果。");
        WDropdown<HellFlightLogic.Food> food = table.add(theme.dropdown(HellFlightLogic.Food.values(), module.food.get()))
            .widget();
        food.action = () -> module.food.set(food.get());
        table.row();

        addInfo(table, "调试日志", "输出状态切换和超时诊断信息。");
        WCheckbox debug = table.add(theme.checkbox(module.debug.get())).widget();
        debug.action = () -> module.debug.set(debug.checked);
        table.row();

        WSection hint = right.add(theme.section("说明", true)).expandX().widget();
        WLabel text = hint.add(theme.label("本面板直接读写原有设置，修改即时生效并自动保存。\n"
            + "快捷栏固定布局：0 剑 / 1 精准采集镐 / 2 末影箱 / 3、4 图腾 / 5 金苹果 / 6、7 经验瓶 / 8 补给空位。", 460))
            .expandX().widget();
        text.color(COLOR_MUTED);
    }

    private void buildSupply(WVerticalList right) {
        WSection section = right.add(theme.section("补给目标", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addStepper(table, "烟花组数", "目标烟花库存；背包给两把备用鞘翅留位后最多按 25 组计算。",
            module.fireworkStacks, 0, 64, "组");
        addStepper(table, "经验瓶组数", "目标经验瓶库存；默认 2 组，用于落地修复三把鞘翅。",
            module.xpStacks, 0, 64, "组");
        addStepper(table, "食物组数", "目标食物库存，自动进食与补给共用同一种食物。",
            module.foodStacks, 0, 64, "组");
        addStepper(table, "图腾数量", "目标不死图腾数量，图腾每组只有 1 个。",
            module.totemTarget, 0, 64, "个");

        WLabel hint = section.add(theme.label("提示：烟花实际可用组数还受背包空位限制，面板和目标值以外的设置仍可在原模块配置中查看。", 460))
            .expandX().widget();
        hint.color(COLOR_MUTED);
    }

    private void buildSafety(WVerticalList right) {
        WSection section = right.add(theme.section("安全选项", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addCheckbox(table, "自动退出", "后续段失败时断开服务器，避免角色继续遇险。", module.autoLog);
        addCheckbox(table, "第一段自动退出", "第一段失败时也断开服务器。", module.firstSegmentAutoLog);
        addCheckbox(table, "火球保护", "补给时自动击退靠近的恶魂火球。", module.fireballProtect);
    }

    private void buildFlight(WVerticalList right) {
        WSection section = right.add(theme.section("飞行选项", true)).expandX().widget();
        WTable table = section.add(theme.table()).expandX().widget();

        addInfo(table, "鞘翅耐久阈值", "鞘翅剩余耐久低于此值时切换备用，全部低于后落地修复。");
        WIntEdit threshold = table.add(theme.intEdit(module.elytraThreshold.get(),
                HellFlightLogic.MIN_ELYTRA_THRESHOLD, HellFlightLogic.MAX_ELYTRA_THRESHOLD,
                HellFlightLogic.MIN_ELYTRA_THRESHOLD, HellFlightLogic.MAX_ELYTRA_THRESHOLD))
            .minWidth(175).widget();
        threshold.action = () -> module.elytraThreshold.set(threshold.get());
        table.row();

        addInfo(table, "烟花速度阈值", "水平速度平方低于此值时补烟花。");
        WDoubleEdit speed = table.add(theme.doubleEdit(module.fireworkSpeed.get(), 0.1, 5.0, 0.1, 3.0, 1, false))
            .minWidth(175).widget();
        speed.action = () -> module.fireworkSpeed.set(speed.get());
        table.row();

        addCheckbox(table, "防撞墙损伤", "预测到撞墙时临时调整朝向，降低动能伤害。", module.kineticProtection);
        addCheckbox(table, "动态计时", "区块加载缓慢时降低计时倍率，恢复后逐步回升。", module.dynamicTimer);
    }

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
            setting.set(HellFlightPanelLogic.step(setting.get(), -1, min, max));
            value.set(String.valueOf(setting.get()));
        };
        plus.action = () -> {
            setting.set(HellFlightPanelLogic.step(setting.get(), 1, min, max));
            value.set(String.valueOf(setting.get()));
        };
        table.row();
    }

    private void buildFooter(WVerticalList root) {
        root.add(theme.horizontalSeparator()).expandX();
        WHorizontalList footer = root.add(theme.horizontalList()).expandX().widget();
        WLabel live = footer.add(theme.label("修改即时生效，自动保存到模块配置")).expandCellX().widget();
        live.color(COLOR_MUTED);

        WButton reset = footer.add(theme.button("恢复默认")).widget();
        reset.action = this::resetDefaults;

        WButton done = footer.add(theme.button("完成")).widget();
        done.action = this::close;
    }

    private void resetDefaults() {
        module.targetX.reset();
        module.targetZ.reset();
        module.debug.reset();
        module.food.reset();
        module.autoLog.reset();
        module.firstSegmentAutoLog.reset();
        module.fireballProtect.reset();
        module.fireworkStacks.reset();
        module.xpStacks.reset();
        module.foodStacks.reset();
        module.totemTarget.reset();
        module.elytraThreshold.reset();
        module.fireworkSpeed.reset();
        module.kineticProtection.reset();
        module.dynamicTimer.reset();
        reload();
    }

    private void updateOverview() {
        if (badge == null) return;

        MinecraftClient client = MinecraftClient.getInstance();
        boolean active = module.machine.active();
        String status = module.machine.statusText();
        double remaining = module.destination == null || client.player == null
            ? 0 : FOHellFlightUtil.horizontalDistance(client.player.getEntityPos(), module.destination);
        double seconds = Math.max(1.0 / 20.0, module.totalTicks / 20.0);
        double averageSpeed = module.distanceTraveled / seconds;

        badge.set((active ? "● " : "○ ") + status);
        badge.color(active ? COLOR_ACTIVE : COLOR_MUTED);
        statusValue.set(status);
        statusValue.color(active ? COLOR_ACTIVE : theme.textColor());
        segmentLabel.set("当前段数：" + (module.machine.segment() + 1));
        segmentValue.set(String.valueOf(module.machine.segment() + 1));
        distanceValue.set(HellFlightPanelLogic.formatDistance(module.distanceTraveled));
        remainingValue.set(HellFlightPanelLogic.formatDistance(remaining));
        speedValue.set(HellFlightPanelLogic.formatSpeed(averageSpeed));
        etaValue.set(HellFlightPanelLogic.formatEta(remaining, averageSpeed));
        progressBar.setProgress(HellFlightPanelLogic.progress(module.distanceTraveled, remaining));
        percentLabel.set(HellFlightPanelLogic.progressPercent(module.distanceTraveled, remaining) + "%");

        if (coordLabel != null) {
            if (client.player == null) coordLabel.set("当前坐标：未进入游戏");
            else coordLabel.set(String.format(Locale.CHINA, "当前坐标：%d, %d（XZ）",
                client.player.getBlockPos().getX(), client.player.getBlockPos().getZ()));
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
