package com.fo.addon;

import com.fo.addon.vault.CorridorAnnouncements;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 8.2p11：盾构机默认播报不带坐标；调试模式关闭时详尽原因只输出简短安全说明。 */
public class CorridorAnnouncementsTest {

    private static final String P = "(56805, -29, 103099)";
    private static final String BP = "BlockPos{x=56811, y=-23, z=103108}";

    @Test
    void 所有带坐标的挖掘与放置暂停原因都有不含坐标的正常说明() {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("通道里有其他宝库 " + P + "，不能挖，请手动处理", "通道里有其他宝库挡路，请手动处理");
        cases.put("保护区方块 minecraft:chest " + P + "，请手动处理", "通道里遇到保护区方块，请手动处理");
        cases.put("挖不动 minecraft:obsidian " + P + "，请手动处理", "遇到挖不动的方块，请手动处理");
        cases.put("台阶头顶被宝库挡住 " + P + "，请手动处理", "台阶头顶被宝库挡住，请手动处理");
        cases.put("台阶头顶保护区 minecraft:chest " + P + "，请手动处理", "台阶头顶遇到保护区方块，请手动处理");
        cases.put("台阶头顶挖不动 minecraft:obsidian " + P + "，请手动处理", "台阶头顶有挖不动的方块，请手动处理");
        cases.put("够不到 " + P + "，请走到位或手动挖掉后点「继续」", "目标方块够不到，请走到位或手动挖掉");
        cases.put("液体回流 " + P + "，请手动封堵后点「继续」", "液体回流，请手动封堵");
        cases.put("液体封不住 " + P + "，请手动清掉液体后点「继续」", "液体封不住，请手动清掉液体");
        cases.put("背排支撑位置被保护方块挡住 " + P + "，请手动处理", "背排支撑位置被保护方块挡住，请手动处理");
        cases.put("背排支撑位置有挖不动的方块 " + P + "，请手动处理", "背排支撑位置有挖不动的方块，请手动处理");
        cases.put("地板位置被保护方块挡住 " + P + "，请手动处理", "地板位置被保护方块挡住，请手动处理");
        cases.put("地板位置有挖不动的方块 " + P + "，请手动处理", "地板位置有挖不动的方块，请手动处理");
        cases.put("地板连续 3 次没放上 " + P + "，请手动处理或换个站位后点「继续」",
            "地板连续几次没放上，请手动处理或换个站位");
        cases.put("连续 3 次搭支撑仍没放下 " + P + "，请手动处理或换个站位后点「继续」",
            "连续搭支撑仍没放下地板，请手动处理或换个站位");
        cases.put("地板放不下 " + P + "：服务端拒绝交互 " + P + "。请手动清掉液体/方块或站到能点到边缘的位置，再点「继续」",
            "地板放不下，请手动清掉液体/方块或站到能点到边缘的位置");
        cases.put("走不到 56357（被挡/掉坑/服务端拉回），请手动走到位后点「继续」",
            "前进时被挡、掉坑或被服务端拉回，请手动走到位");
        cases.put("服务端连续拒绝开挖 " + P + "，请手动处理", "服务端连续拒绝开挖，请手动处理");
        cases.put("挖不动 " + P + "（超时 200 tick），请手动挖掉或换个站位后点「继续」",
            "方块挖不动，请手动挖掉或换个站位");

        for (Map.Entry<String, String> e : cases.entrySet()) {
            String brief = CorridorAnnouncements.briefReason(e.getKey());
            assertEquals(e.getValue(), brief, "正常模式说明不对: " + e.getKey());
            assertFalse(CorridorAnnouncements.containsCoordinate(brief), "正常模式说明仍带坐标: " + brief);
        }
    }

    @Test
    void 放置器与自主走位原因的默认说明不含坐标() {
        assertEquals("放置被服务端拒绝，请调整站位", CorridorAnnouncements.briefReason("服务端拒绝交互 " + P));
        assertEquals("放置被服务端拒绝，请调整站位", CorridorAnnouncements.briefReason("服务端拒绝隔墙放置 " + P));
        assertEquals("目标格被占用，请手动处理", CorridorAnnouncements.briefReason("目标格不是空气/液体"));
        assertEquals("目标格没有可用的支撑面，请调整站位",
            CorridorAnnouncements.briefReason("六个方向都没有可用的支撑面"));
        assertEquals("背包里没有可用的地板方块", CorridorAnnouncements.briefReason("背包里没有 minecraft:sea_lantern"));

        assertEquals("手动暂停", CorridorAnnouncements.briefReason("手动暂停：第 3/26 面，平面 103095，脚高 -23"));
        assertEquals("手动暂停", CorridorAnnouncements.briefReason("手动暂停：去起点 " + BP));
        assertEquals("手动暂停", CorridorAnnouncements.briefReason("手动暂停：目标宝库 " + P));
        assertEquals("走不到起点（男中音没路），请先手动靠近或清掉挡路方块",
            CorridorAnnouncements.briefReason("走不到起点 " + BP + "（男中音没路，先手动靠近或清掉挡路方块后点「继续」）"));
        assertEquals("走不到这一面的挖掘位，请手动靠近",
            CorridorAnnouncements.briefReason("走不到这一面的挖掘位 " + BP));
        assertEquals("走不到这一面的起点，请手动靠近",
            CorridorAnnouncements.briefReason("走不到这一面的起点 " + BP));
        assertEquals("走位超时，请手动靠近当前面",
            CorridorAnnouncements.briefReason("走位超时 " + BP));
        assertEquals("已按上次原图纸恢复施工进度，沿原路接着挖",
            CorridorAnnouncements.briefReason("已按上次原图纸恢复施工：第 2/5 段、第 3/26 面，点「继续」沿原路接着挖"));

        assertEquals("世界或玩家不可用", CorridorAnnouncements.briefReason("世界或玩家不可用"));
        assertEquals("界面打开", CorridorAnnouncements.briefReason("界面打开"));
        assertEquals("地板边缘超出 4.5 格", CorridorAnnouncements.briefReason("地板边缘超出 4.5 格"));
        assertEquals("支撑面被挡住，点不到", CorridorAnnouncements.briefReason("支撑面被挡住，点不到"));
        assertEquals("切换地板方块失败", CorridorAnnouncements.briefReason("切换地板方块失败"));
        assertEquals("快捷栏没有空位，换不了镐，请手动整理背包后点「继续」",
            CorridorAnnouncements.briefReason("快捷栏没有空位，换不了镐，请手动整理背包后点「继续」"));
        assertEquals("背包里没有能用的镐", CorridorAnnouncements.briefReason("背包里没有能用的镐"));
        assertEquals("海晶灯不够：背包 3，最少 64", CorridorAnnouncements.briefReason("海晶灯不够：背包 3，最少 64"));
    }

    @Test
    void 未知动态文本兜底脱敏仍不泄露坐标() {
        String[] leaks = {
            "出问题了 " + P + "。",
            "出问题了 " + BP + "。",
            "位置在 56811,-23,103108。",
            "起点区块 (3553,6444) 附近。",
            "第 3/26 面，平面 103095，脚高 -23。",
            "坐标 x=56811, y=-23, z=103108。"
        };
        for (String raw : leaks) {
            assertTrue(CorridorAnnouncements.containsCoordinate(raw), "测试样本应含坐标: " + raw);
            String safe = CorridorAnnouncements.redactCoordinates(raw);
            assertFalse(CorridorAnnouncements.containsCoordinate(safe), "脱敏后仍含坐标: " + safe);
            assertEquals(false, Pattern.compile("-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+|[（(]\\s*-?\\d+\\s*,\\s*-?\\d+").matcher(safe).find(),
                "脱敏后仍含数字坐标: " + safe);
        }
    }

    @Test
    void 普通汇总数字不会被误判或误删() {
        String[] safe = {
            "预先渲染：节点 6（含接驳点）｜通道 317 面｜约挖 1902 块｜海晶灯 951 个｜预计 15 分钟",
            "收工：已连 3 个宝库，放弃 1 个。",
            "海晶灯不够：背包 3，最少 64",
            "已记录 1 号试炼之地：现场实扫确认 3 个真实不祥宝库。",
            "已恢复上次冻结的全局图纸：6 座试炼之地、20 个节点、3 段；路线不会重新计算，点「开始」继续。"
        };
        for (String text : safe) {
            assertFalse(CorridorAnnouncements.containsCoordinate(text), "不应误判为坐标: " + text);
            assertEquals(text, CorridorAnnouncements.redactCoordinates(text), "安全文本不应被改写");
        }
    }

    /**
     * 静态守门：盾构机里允许直接调用的聊天入口只有 notify（正常模式，输出前脱敏）和 debugInfo（仅调试模式）。
     * notify(...) 语句里不得直接出现坐标格式化；坐标/逐面详情只能写进 debugInfo(...)。
     */
    @Test
    void 盾构机正常播报语句里没有坐标格式化() throws IOException {
        Path dir = Paths.get("src/main/java/com/fo/addon/modules");
        List<String> lines = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            for (Path p : stream.filter(p -> {
                String n = p.getFileName().toString();
                return (n.startsWith("FOVaultCorridor") || n.startsWith("VaultCorridor")) && n.endsWith(".java");
            }).sorted().toList()) {
                lines.addAll(Files.readAllLines(p, StandardCharsets.UTF_8));
                lines.add("");
            }
        }
        assertFalse(lines.isEmpty(), "找不到盾构机源码: " + dir.toAbsolutePath());

        Pattern directChat = Pattern.compile("(?<![A-Za-z0-9_])info\\s*\\(");
        List<Integer> directInfoLines = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (directChat.matcher(lines.get(i)).find()) {
                directInfoLines.add(i + 1);
            }
        }
        assertEquals(3, directInfoLines.size(),
            "除 notify(2处)/debugInfo(1处) 内部兜底外，盾构机应统一走 notify/debugInfo，避免裸 info 泄露坐标: "
                + directInfoLines);

        Pattern coordinate = Pattern.compile(
            "toShortString|getX\\(\\)|getY\\(\\)|getZ\\(\\)|getBlockX\\(\\)|getBlockY\\(\\)|getBlockZ\\(\\)|"
                + "startChunkX|startChunkZ|\\.plane\\(\\)|\\.footY\\(\\)|\\.x\\(\\)|\\.y\\(\\)|\\.z\\(\\)|"
                + "%d\\s*,\\s*%d|起点区块\\s*[（(]?\\s*%d|平面\\s*(?:%d|-?\\d)|脚高\\s*(?:%d|-?\\d)|"
                + "→\\s*[（(]\\s*%d|BlockPos\\{");
        Pattern notifyCall = Pattern.compile("(?<![A-Za-z0-9_])notify\\s*\\(");
        List<String> offenders = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!notifyCall.matcher(lines.get(i)).find()) continue;
            StringBuilder stmt = new StringBuilder();
            for (int j = i; j < Math.min(i + 12, lines.size()); j++) {
                stmt.append(lines.get(j)).append('\n');
                if (lines.get(j).contains(";")) break;
            }
            Matcher m = coordinate.matcher(stmt);
            if (m.find()) {
                offenders.add("FOVaultCorridor.java:" + (i + 1) + " 命中 " + m.group());
            }
        }
        assertTrue(offenders.isEmpty(), "notify 正常播报语句里出现坐标/位置细节：\n" + String.join("\n", offenders));
    }
}
