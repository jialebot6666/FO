package com.fo.addon;

import com.fo.addon.ancient.core.AncientStealStats;
import com.fo.addon.ancient.core.StealStatsFile;
import com.fo.addon.ancient.modules.FOAncientCitySearch;
import com.fo.addon.gui.EnchantLevelMapSettingScreen;
import com.fo.addon.modules.AutoLog;
import com.fo.addon.modules.FOVaultCorridor;
import com.fo.addon.modules.AutoMineSand;
import com.fo.addon.modules.AutoMining;
import com.fo.addon.modules.AutoTrash;
import com.fo.addon.modules.AutoTree;
import com.fo.addon.modules.ElytraCollector;
import com.fo.addon.modules.FOEnchantedGoldCollector;
import com.fo.addon.modules.FOHellFlight;
import com.fo.addon.modules.FOKillAura;
import com.fo.addon.modules.FOVaultEsp;
import com.fo.addon.modules.FOVaultLoot;
import com.fo.addon.modules.StashMover;
import com.fo.addon.utils.EnchantLevelMapSetting;
import com.fo.addon.utils.FoSectionSetting;
import com.fo.addon.utils.FoCrosshairPosSetting;
import com.fo.addon.utils.StashInitSetting;
import com.fo.addon.utils.StashStats;
import com.fo.addon.utils.StashStatsSetting;
import com.fo.addon.utils.StealStatsSetting;
import com.fo.addon.utils.TrialChamberListSetting;
import com.fo.addon.utils.ManualDockSetting;
import com.fo.addon.utils.VaultOpenedSetting;
import com.fo.addon.utils.StringMapSetting;
import com.fo.addon.vault.TrialChamberStore;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.gui.utils.CharFilter;
import meteordevelopment.meteorclient.gui.utils.SettingsWidgetFactory;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.settings.Setting;
import com.fo.addon.modules.FOAutoMinecart;
import com.fo.addon.modules.FOPitch40Fix;
import com.fo.addon.modules.FOChorusFarmPrinter;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

public class AddonTemplate extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("FO");

    @Override
    public void onInitialize() {
        LOG.info("Initializing FO Addon");

        // V6.22：附魔书列表（附魔ID→等级映射）的自定义设置控件——
        // 设置页里一个「选择」按钮，点开全附魔配等级界面（公开 API registerCustomFactory）
        SettingsWidgetFactory.registerCustomFactory(EnchantLevelMapSetting.class, theme -> (table, setting) -> {
            // factory 入参是 Setting<?>，这里确定只会收到 EnchantLevelMapSetting（按键就是它的 Class）
            @SuppressWarnings("unchecked")
            Setting<Object2IntMap<String>> cast = (Setting<Object2IntMap<String>>) setting;
            WButton button = table.add(theme.button("选择")).expandCellX().widget();
            button.action = () -> MinecraftClient.getInstance()
                .setScreen(new EnchantLevelMapSettingScreen(theme, cast));
        });

        // V6.27 新增；V6.29/V6.30 反复调样式，V6.31 定稿：
        //   内容用 WTable 排成「名称 | 只读黑框(数值)」两列 —— 框自动对齐；
        //   框用 theme.textBox(文本, 过滤器)，过滤器一律返回 false → 看得见、点不进、改不动
        //   （即「高亮半径 [256]」「种子 [...]」同款原生框，不是自己画的野框）。
        //   ⚠️ 曾经用 WSection 当框，但它的标题走**大号字体**，嵌在设置行里会盖住左侧标签
        //   （实机截图确认"卡成一团"），所以改用 WTable + 只读文本框。
        //   V6.31：框架会在调工厂前往本行加左侧标题标签（取 Setting.title），这里把该行
        //   整行删掉（WTable.removeRow）——「战果」左标签不再显示，内容顶到最左；
        //   原本挂在左标签上的 tooltip（设置 description）转移到抬头「您已使用本插件…」上，
        //   悬停抬头即可查看说明。
        SettingsWidgetFactory.registerCustomFactory(StealStatsSetting.class, theme -> (table, setting) -> {
            AncientStealStats stats = AncientStealStats.get();
            // 一律拒绝输入的过滤器 = 只读（CharFilter.filter(当前文本, 待输入字符)）
            CharFilter readOnly = (text, c) -> false;

            // 框架刚给本行加了左侧标题标签（当前行只有这一个控件），摘下它的 tooltip 后整行删除。
            // ⚠️ removeRow 内部会把行游标 rowI 减一（本分组首个设置时变成 -1，下一句 add 直接越界崩溃，
            //   实机 6.31 crash 已踩过），所以删完必须补一次 row() 把游标移回来；
            //   框架在工厂返回后还会再调一次 row()，两下正好恢复到"本行已结束"的原始节奏。
            String tooltip = table.getRow(table.rowI()).get(0).widget().tooltip;
            table.removeRow(table.rowI());
            table.row();

            WTable grid = table.add(theme.table()).expandCellX().marginTop(6).widget();
            WLabel header = grid.add(theme.label(stats.displayHeader())).expandCellX().widget();
            header.tooltip = tooltip;
            grid.row();
            for (AncientStealStats.StatRow row : stats.displayRows()) {
                grid.add(theme.label(row.name()));
                grid.add(theme.textBox(row.value(), readOnly)).expandCellX().widget();
                grid.row();
            }
        });

        // V6.9p25：不祥宝库 ESP 的「已打开记录」——显示条数 + 一键清理按钮。
        //   记录文件是 <游戏目录>/fo/vault-opened.json，右键点过不祥宝库就记一笔。
        SettingsWidgetFactory.registerCustomFactory(VaultOpenedSetting.class, theme -> (table, setting) -> {
            VaultOpenedSetting s = (VaultOpenedSetting) setting;
            WLabel label = table.add(theme.label(s.statusText())).expandCellX().widget();
            WButton clear = table.add(theme.button("清理记录")).widget();
            clear.action = () -> {
                s.clearRecords();
                label.set(s.statusText());
            };
        });

        // 8.2p1：手动选择试炼之地 —— 1~10 号列表 + 记录/删除/清空按钮。
        SettingsWidgetFactory.registerCustomFactory(TrialChamberListSetting.class, theme -> (table, setting) -> {
            TrialChamberListSetting s = (TrialChamberListSetting) setting;
            String tooltip = table.getRow(table.rowI()).get(0).widget().tooltip;
            table.removeRow(table.rowI());
            // removeRow 会把行游标减一，删完必须补一次 row() 把游标移回来（6.31 崩溃教训）。
            table.row();

            WTable grid = table.add(theme.table()).expandCellX().marginTop(6).widget();
            // 8.2p8：每一号单独带「删除」按钮，任意中间号都能删；删后重新编号并重画整张表。
            Runnable[] refresh = new Runnable[1];
            refresh[0] = () -> {
                grid.clear();
                WLabel header = grid.add(theme.label(s.headerText())).expandCellX().widget();
                header.tooltip = tooltip;
                grid.row();

                List<String> lines = s.rowLines();
                for (int i = 0; i < lines.size(); i++) {
                    grid.add(theme.label(lines.get(i))).expandCellX().widget();
                    WButton delete = grid.add(theme.button("删除")).widget();
                    int index = i;
                    delete.action = () -> {
                        s.removeAt(index);
                        refresh[0].run();
                    };
                    grid.row();
                }

                WLabel footer = grid.add(theme.label(s.footerText())).expandCellX().widget();
                footer.tooltip = tooltip;
                grid.row();

                WButton confirm = grid.add(theme.button("确定当前位置（记录下一号）")).widget();
                WButton removeLast = grid.add(theme.button("删除最后一号")).widget();
                WButton clear = grid.add(theme.button("清空列表")).widget();
                grid.row();

                confirm.action = () -> {
                    s.confirmCurrent();
                    refresh[0].run();
                };
                removeLast.action = () -> {
                    s.removeLast();
                    refresh[0].run();
                };
                clear.action = () -> {
                    s.clearAll();
                    refresh[0].run();
                };
            };
            refresh[0].run();
        });

        // 8.2p13：手动出发点 / 手动接入点 —— 两张操作卡 + 实时路线摘要。
        SettingsWidgetFactory.registerCustomFactory(ManualDockSetting.class, theme -> (table, setting) -> {
            ManualDockSetting s = (ManualDockSetting) setting;
            String tooltip = table.getRow(table.rowI()).get(0).widget().tooltip;
            table.removeRow(table.rowI());
            // 同 TrialChamberListSetting：removeRow 会让行游标减一，删完必须补一次 row()。
            table.row();
            WTable grid = table.add(theme.table()).expandCellX().marginTop(6).widget();
            Runnable[] refresh = new Runnable[1];
            refresh[0] = () -> {
                grid.clear();

                WLabel startLabel = grid.add(theme.label("手动出发点  ·  " + s.startStatus())).expandCellX().widget();
                startLabel.tooltip = "新隧道从这里出发：站在旧隧道的海晶灯上点记录，P0 外侧一格才开始新格。";
                WButton recordStart = grid.add(theme.button(s.startSelected() ? "重新记录" : "记录脚下地板")).widget();
                WButton clearStart = grid.add(theme.button("清除")).widget();
                grid.row();
                recordStart.action = () -> {
                    s.recordStart();
                    refresh[0].run();
                };
                clearStart.action = () -> {
                    s.clearStart();
                    refresh[0].run();
                };

                WLabel endLabel = grid.add(theme.label("手动接入点  ·  " + s.endStatus())).expandCellX().widget();
                endLabel.tooltip = "新隧道最后接到这里：P1 是最后一面中心地板，走进旧隧道后停止，不重挖不清理。";
                WButton recordEnd = grid.add(theme.button(s.endSelected() ? "重新记录" : "记录脚下地板")).widget();
                WButton clearEnd = grid.add(theme.button("清除")).widget();
                grid.row();
                recordEnd.action = () -> {
                    s.recordEnd();
                    refresh[0].run();
                };
                clearEnd.action = () -> {
                    s.clearEnd();
                    refresh[0].run();
                };

                WLabel summary = grid.add(theme.label("当前路线：" + s.summary())).expandCellX().widget();
                summary.tooltip = tooltip;
                grid.row();
            };
            refresh[0].run();
        });

        // V6.7：珍珠点映射设置（miku 珍珠大管家同款表格：用户名 | 坐标 | 删除；底部 重置 | 加号）
        SettingsWidgetFactory.registerCustomFactory(StringMapSetting.class, theme -> (table, setting) ->
            StringMapSetting.fillTable(theme, table, (StringMapSetting) setting));

        // V6.7p37 界面改版：组内小标题（只读，不占配置键）。
        //   一个分组里设置项太多时，用一条横线在组内切出「坐标 / 参数 / 危险」三段，
        //   比改设置名安全 —— Meteor 用组名+设置名当配置键，改名会让老配置静默回落默认值。
        //   ⚠️ 这里**不删**框架已画好的左侧标题行：小标题就用它显示，右侧补一条横线即可
        //     （p37 首版把标题塞进 horizontalSeparator(text)，该控件自身宽度只有 1px、
        //      文字以 x=0 为中心绘制，结果只剩最后一个字可见）。
        SettingsWidgetFactory.registerCustomFactory(FoSectionSetting.class, theme -> (table, setting) -> {
            table.add(theme.horizontalSeparator()).expandX().centerY();
        });

        // V6.7p37 界面改版：本次搬运统计重画 —— 抬头「本次搬运」+ 重置按钮，下面两行「名称 | 只读框」。
        //   ⚠️ 直接复用设置表自己的两列（左名称 / 右控件），不要另起 WTable：嵌套表格只能占第 1 列，
        //     撑不满整行，p37 首版就是这么把「重置」挤到「本次搬运」旁边的。
        SettingsWidgetFactory.registerCustomFactory(StashStatsSetting.class, theme -> (table, setting) -> {
            StashStats stats = StashStats.get();

            String tooltip = table.getRow(table.rowI()).get(0).widget().tooltip;
            table.removeRow(table.rowI());
            // ⚠️ removeRow 会把行游标减一（本分组首个设置时 -1，下一句 add 直接越界崩溃，6.31 实机踩过），
            //   删完必须补一次 row() 把游标移回来。
            table.row();

            CharFilter readOnly = (text, c) -> false;

            WLabel header = table.add(theme.label("本次搬运")).widget();
            header.tooltip = tooltip;
            WButton reset = table.add(theme.button("重置")).widget();
            table.row();

            table.add(theme.label("趟数"));
            WTextBox tripsBox = table.add(theme.textBox(String.valueOf(stats.trips()), readOnly)).widget();
            table.row();

            table.add(theme.label("潜影盒"));
            WTextBox shulkerBox = table.add(theme.textBox(String.valueOf(stats.shulkers()), readOnly)).widget();

            reset.action = () -> {
                stats.reset();
                tripsBox.set("0");
                shulkerBox.set("0");
            };
        });

        SettingsWidgetFactory.registerCustomFactory(FoCrosshairPosSetting.class, theme -> (table, setting) -> {
            FoCrosshairPosSetting s = (FoCrosshairPosSetting) setting;
            BlockPos v = s.get();
            CharFilter digit = (text, c) -> {
                if (c == '-' && text.isEmpty()) return true;
                if (!Character.isDigit(c)) return false;
                try {
                    Integer.parseInt(text + c);
                    return true;
                } catch (NumberFormatException e) {
                    return false;
                }
            };
            WTextBox bx = table.add(theme.textBox(Integer.toString(v.getX()), digit)).minWidth(55).widget();
            WTextBox by = table.add(theme.textBox(Integer.toString(v.getY()), digit)).minWidth(55).widget();
            WTextBox bz = table.add(theme.textBox(Integer.toString(v.getZ()), digit)).minWidth(55).widget();
            WButton aim = table.add(theme.button("设置准星坐标")).widget();
            Runnable commit = () -> {
                BlockPos cur = s.get();
                s.set(new BlockPos(parseCoord(bx.get(), cur.getX()), parseCoord(by.get(), cur.getY()), parseCoord(bz.get(), cur.getZ())));
            };
            bx.actionOnUnfocused = commit;
            by.actionOnUnfocused = commit;
            bz.actionOnUnfocused = commit;
            aim.action = () -> {
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                    BlockPos p = hit.getBlockPos();
                    s.set(p);
                    bx.set(Integer.toString(p.getX()));
                    by.set(Integer.toString(p.getY()));
                    bz.set(Integer.toString(p.getZ()));
                } else if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("【搬运】准星没有指着方块，先对准目标方块再点。"), false);
                }
            };
        });

        // 8.7p1：扫描初始化按钮 + 识别结果摘要（不承载配置）。
        // 8.7p3：改紧凑两列——左「扫描初始化」（框架标题）| 右「扫描展示框」按钮，
        //   下面单行左对齐结果；去掉嵌套表与居中抬头，避免和「模式」行风格不一致的大横幅。
        SettingsWidgetFactory.registerCustomFactory(StashInitSetting.class, theme -> (table, setting) -> {
            StashInitSetting s = (StashInitSetting) setting;
            WButton scan = table.add(theme.button("扫描展示框")).widget();
            table.row();
            WLabel status = table.add(theme.label(s.status().replace("\n", "；"))).expandCellX().widget();
            scan.action = () -> {
                s.scan();
                status.set(s.status().replace("\n", "；"));
            };
        });

        // V6.27：累计统计要在模块启动前就能被设置页读到，所以加载期先读一次文件
        AncientStealStats.get().replaceWith(StealStatsFile.load());

        // Modules
        Modules.get().add(new ElytraCollector());
        Modules.get().add(new AutoTree());
        Modules.get().add(new AutoTrash());
        Modules.get().add(new AutoLog());
        Modules.get().add(new AutoMineSand());
        Modules.get().add(new AutoMining());
        Modules.get().add(new FOKillAura());
        Modules.get().add(new FOAncientCitySearch());
        Modules.get().add(new FOEnchantedGoldCollector());
        Modules.get().add(new StashMover());
        Modules.get().add(new com.fo.addon.modules.FOStructureSearch());
        Modules.get().add(new com.fo.addon.modules.FOMushroomFinder());
        Modules.get().add(new com.fo.addon.modules.FOThreeCNewbieCheck());
        Modules.get().add(new com.fo.addon.modules.FOEatLift());
        Modules.get().add(new FOVaultEsp());
        Modules.get().add(new FOVaultLoot());
        Modules.get().add(new FOVaultCorridor());
        Modules.get().add(new FOHellFlight());
        Modules.get().add(new com.fo.addon.modules.FOAutoBrewer());
        Modules.get().add(new FOChorusFarmPrinter());
        Modules.get().add(new FOAutoMinecart());
        Modules.get().add(new FOPitch40Fix());
        Modules.get().add(new com.fo.addon.modules.FOWindBurstSynthesis());
        Modules.get().add(new com.fo.addon.modules.FOSearchHighlight());
        Modules.get().add(new com.fo.addon.modules.FOAutoRepair());
        Modules.get().add(new com.fo.addon.modules.FONetherrackCollector());
        Modules.get().add(new com.fo.addon.modules.FODickHighway());
        Modules.get().add(new com.fo.addon.modules.FOAutoPlaceMap());
        Modules.get().add(new com.fo.addon.modules.FOPrinter());
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.fo.addon";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("jialebot6666", "FO");
    }

    /** 坐标输入框解析：空/非法回退当前值（8.7p1 准星坐标控件用）。 */
    private static int parseCoord(String text, int fallback) {
        if (text == null || text.isEmpty() || text.equals("-")) return fallback;
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
