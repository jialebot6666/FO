package com.fo.addon.vault;

/** 盾构机独立面板的纯文案/进度计算，方便单测（不依赖 Minecraft 运行时）。 */
public final class VaultCorridorPanelLogic {
    private VaultCorridorPanelLogic() {
    }

    /** 施工阶段中文标签。 */
    public static String stageLabel(String stageName) {
        if (stageName == null) return "未开始";
        return switch (stageName) {
            case "RECORDING" -> "记录 / 规划中";
            case "READY" -> "等待开始";
            case "TRAVEL" -> "前往起点";
            case "POSITION" -> "走位中";
            case "DIG" -> "自写挖掘 / 铺地板";
            case "BUILD" -> "男中音施工中";
            case "CLEAN" -> "清理宝库周围";
            case "WAIT_CHUNK" -> "等待区块加载";
            case "PAUSED" -> "已暂停";
            case "DONE" -> "全部完成";
            default -> stageName;
        };
    }

    public static String sizeText(int width, int height) {
        return width + " 宽 × " + height + " 高";
    }

    /** 整体完成度 0~1（已完成面数 / 总面数）。 */
    public static double progress(int totalFaces, int doneFaces) {
        if (totalFaces <= 0) return 0;
        double p = (double) doneFaces / totalFaces;
        return Math.max(0, Math.min(1, p));
    }

    public static String progressText(int stepIndex, int stepCount, int faceIndex, int faceCount) {
        if (stepCount <= 0) return "尚未生成图纸";
        if (faceCount <= 0) return "第 " + Math.min(stepIndex + 1, stepCount) + "/" + stepCount + " 段";
        return "第 " + Math.min(stepIndex + 1, stepCount) + "/" + stepCount + " 段 · 第 "
            + Math.min(faceIndex + 1, faceCount) + "/" + faceCount + " 面";
    }
}
