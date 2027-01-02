package com.fo.addon.printer;

/**
 * FO 投影打印机的模式枚举（默认值照 GGBOY；toString 为中文显示名）。
 */
public final class PrinterOptions {
    private PrinterOptions() {
    }

    /** 对应 GGBOY PrinterMode。 */
    public enum PlaceMode {
        STRICT("严格"),
        LEGIT("常规");

        private final String label;

        PlaceMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** 对应 GGBOY PlacementOriginMode。 */
    public enum PointMode {
        CENTER("中心"),
        NEARBY("最近点");

        private final String label;

        PointMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** 对应 GGBOY SwingMode。 */
    public enum SwingMode {
        ALL("全部"),
        CLIENT("客户端"),
        SERVER("服务端"),
        NONE("无");

        private final String label;

        SwingMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** 对应 GGBOY AntiCheatMode。 */
    public enum SneakMode {
        PACKET("包潜行"),
        TRUTH("真潜行"),
        NONE("不处理");

        private final String label;

        SneakMode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }
}
