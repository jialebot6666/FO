package com.fo.addon.vault;

import java.util.regex.Pattern;

/**
 * 盾构机聊天播报的脱敏与“正常模式简短说明”（8.2p11）。
 *
 * <p>默认（调试模式关闭）时，所有聊天播报都不能出现坐标；坐标、平面/脚高、
 * 具体方块 ID、逐面细节只允许在调试模式打开时播报。本类是不依赖 Minecraft 的纯逻辑，
 * 集中处理来自自写挖掘器/放置器的动态暂停原因，并作为输出前的最后一道坐标脱敏兜底。
 */
public final class CorridorAnnouncements {

    private static final Pattern BLOCK_POS = Pattern.compile("BlockPos\\{[^}]*}");
    private static final Pattern TRIPLE_PAREN = Pattern.compile("[（(]\\s*-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+\\s*[）)]");
    private static final Pattern TRIPLE_PLAIN = Pattern.compile("-?\\d+\\s*,\\s*-?\\d+\\s*,\\s*-?\\d+");
    private static final Pattern CHUNK_PAREN = Pattern.compile("(?<=起点区块)\\s*[（(]\\s*-?\\d+\\s*,\\s*-?\\d+\\s*[）)]");
    private static final Pattern PAIR_PAREN = Pattern.compile("[（(]\\s*-?\\d+\\s*,\\s*-?\\d+\\s*[）)]");
    private static final Pattern PLANE_FOOT = Pattern.compile("(?:平面|脚高)\\s*-?\\d+");
    private static final Pattern AXIS_EQ = Pattern.compile("\\b[xyzXYZ]\\s*=\\s*-?\\d+");

    private CorridorAnnouncements() {
    }

    /**
     * 正常模式给暂停/停止原因用的简短安全说明：
     * 对已知原因类别只保留“哪里出问题 + 怎么处理”，去掉坐标、内部方块 ID、重试次数等调试细节；
     * 对未知文本先脱敏坐标再返回，绝不让动态原因把坐标带进默认播报。
     */
    public static String briefReason(String raw) {
        if (raw == null || raw.isBlank()) {
            return "未知原因";
        }
        if (raw.startsWith("手动暂停")) {
            return "手动暂停";
        }
        if (raw.startsWith("已按上次原图纸恢复施工")) {
            return "已按上次原图纸恢复施工进度，沿原路接着挖";
        }
        if (raw.startsWith("通道里有其他宝库")) {
            return "通道里有其他宝库挡路，请手动处理";
        }
        if (raw.startsWith("台阶头顶被宝库挡住")) {
            return "台阶头顶被宝库挡住，请手动处理";
        }
        if (raw.startsWith("台阶头顶保护区")) {
            return "台阶头顶遇到保护区方块，请手动处理";
        }
        if (raw.startsWith("台阶头顶挖不动")) {
            return "台阶头顶有挖不动的方块，请手动处理";
        }
        if (raw.startsWith("保护区方块")) {
            return "通道里遇到保护区方块，请手动处理";
        }
        if (raw.startsWith("背排支撑位置被保护方块挡住")) {
            return "背排支撑位置被保护方块挡住，请手动处理";
        }
        if (raw.startsWith("背排支撑位置有挖不动的方块")) {
            return "背排支撑位置有挖不动的方块，请手动处理";
        }
        if (raw.startsWith("地板位置被保护方块挡住")) {
            return "地板位置被保护方块挡住，请手动处理";
        }
        if (raw.startsWith("地板位置有挖不动的方块")) {
            return "地板位置有挖不动的方块，请手动处理";
        }
        if (raw.startsWith("地板连续")) {
            return "地板连续几次没放上，请手动处理或换个站位";
        }
        if (raw.startsWith("地板放不下")) {
            return "地板放不下，请手动清掉液体/方块或站到能点到边缘的位置";
        }
        if (raw.startsWith("连续 ") && raw.contains("搭支撑")) {
            return "连续搭支撑仍没放下地板，请手动处理或换个站位";
        }
        if (raw.startsWith("挖不动 ") && raw.contains("超时")) {
            return "方块挖不动，请手动挖掉或换个站位";
        }
        if (raw.startsWith("挖不动 ")) {
            return "遇到挖不动的方块，请手动处理";
        }
        if (raw.startsWith("够不到")) {
            return "目标方块够不到，请走到位或手动挖掉";
        }
        if (raw.startsWith("液体回流")) {
            return "液体回流，请手动封堵";
        }
        if (raw.startsWith("液体封不住")) {
            return "液体封不住，请手动清掉液体";
        }
        if (raw.startsWith("服务端连续拒绝开挖")) {
            return "服务端连续拒绝开挖，请手动处理";
        }
        if (raw.startsWith("走不到起点")) {
            return "走不到起点（男中音没路），请先手动靠近或清掉挡路方块";
        }
        if (raw.startsWith("走不到这一面的挖掘位")) {
            return "走不到这一面的挖掘位，请手动靠近";
        }
        if (raw.startsWith("走不到这一面的起点")) {
            return "走不到这一面的起点，请手动靠近";
        }
        if (raw.startsWith("走位超时")) {
            return "走位超时，请手动靠近当前面";
        }
        if (raw.startsWith("走不到 ") && raw.contains("被挡/掉坑")) {
            return "前进时被挡、掉坑或被服务端拉回，请手动走到位";
        }
        if (raw.startsWith("服务端拒绝交互") || raw.startsWith("服务端拒绝隔墙放置")) {
            return "放置被服务端拒绝，请调整站位";
        }
        if (raw.equals("目标格不是空气/液体")) {
            return "目标格被占用，请手动处理";
        }
        if (raw.equals("六个方向都没有可用的支撑面")) {
            return "目标格没有可用的支撑面，请调整站位";
        }
        if (raw.startsWith("背包里没有 ") && raw.contains(":")) {
            return "背包里没有可用的地板方块";
        }
        return redactCoordinates(raw);
    }

    /** 兜底坐标脱敏：移除 BlockPos、三轴/区块坐标对、平面/脚高数值以及 x=/y=/z= 片段。 */
    public static String redactCoordinates(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String out = BLOCK_POS.matcher(text).replaceAll("");
        out = TRIPLE_PAREN.matcher(out).replaceAll("");
        out = TRIPLE_PLAIN.matcher(out).replaceAll("");
        out = CHUNK_PAREN.matcher(out).replaceAll("");
        out = PAIR_PAREN.matcher(out).replaceAll("");
        out = PLANE_FOOT.matcher(out).replaceAll("");
        out = AXIS_EQ.matcher(out).replaceAll("");
        out = out.replaceAll("[ \\t]{2,}", " ");
        out = out.replaceAll("[ \\t]+([，。；：、）])", "$1");
        out = out.replaceAll("([（])[ \\t]+", "$1");
        out = out.replaceAll("，\\s*(?=[，。；）])", "");
        out = out.replaceAll("；\\s*(?=[；。）])", "");
        out = out.replaceAll("[（(]\\s*[）)]", "");
        return out.trim();
    }

    /** 是否仍含绝对坐标特征（x/y/z 三轴、BlockPos、区块坐标对、平面/脚高或轴等值）。 */
    public static boolean containsCoordinate(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return BLOCK_POS.matcher(text).find()
            || TRIPLE_PAREN.matcher(text).find()
            || TRIPLE_PLAIN.matcher(text).find()
            || CHUNK_PAREN.matcher(text).find()
            || PAIR_PAREN.matcher(text).find()
            || PLANE_FOOT.matcher(text).find()
            || AXIS_EQ.matcher(text).find()
            || text.contains("toShortString");
    }
}
