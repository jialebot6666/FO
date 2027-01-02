package com.fo.addon.printer;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.World;

import java.lang.reflect.Method;

/**
 * Litematica 可选适配层：全部走反射，不引入编译依赖，也不把投影模组打进 FO。
 *
 * <p>读取的两个接口已对照 Litematica 1.21.11-0.26.18 / MaLiLib 1.21.11-0.27.22 核对：
 * {@code SchematicWorldHandler.getSchematicWorld()} 与
 * {@code DataManager.getRenderLayerRange().getLayerMax()}。
 */
public final class LitematicaBridge {
    private static final String HANDLER_CLASS = "fi.dy.masa.litematica.world.SchematicWorldHandler";
    private static final String DATA_MANAGER_CLASS = "fi.dy.masa.litematica.data.DataManager";

    private static boolean initTried;
    private static boolean available;
    private static Method getSchematicWorldMethod;
    private static Method getRenderLayerRangeMethod;
    private static Method getLayerMaxMethod;
    private static String lastError = "";

    private LitematicaBridge() {
    }

    private static synchronized void init() {
        if (initTried) return;
        initTried = true;
        if (!FabricLoader.getInstance().isModLoaded("litematica")
            || !FabricLoader.getInstance().isModLoaded("malilib")) {
            lastError = "未检测到投影模组 Litematica 或前置 MaLiLib";
            return;
        }
        try {
            Class<?> handler = Class.forName(HANDLER_CLASS);
            getSchematicWorldMethod = handler.getMethod("getSchematicWorld");
            Class<?> dataManager = Class.forName(DATA_MANAGER_CLASS);
            getRenderLayerRangeMethod = dataManager.getMethod("getRenderLayerRange");
            available = true;
        } catch (Throwable t) {
            available = false;
            lastError = "读取 Litematica 接口失败：" + t.getClass().getSimpleName();
        }
    }

    public static boolean isAvailable() {
        init();
        return available;
    }

    public static String lastError() {
        init();
        return lastError;
    }

    /** 当前加载的投影世界；未加载投影时返回 null。 */
    public static World getSchematicWorld() {
        if (!isAvailable()) return null;
        try {
            Object world = getSchematicWorldMethod.invoke(null);
            return world instanceof World w ? w : null;
        } catch (Throwable t) {
            lastError = "读取投影世界失败：" + t.getClass().getSimpleName();
            return null;
        }
    }

    /** 当前投影渲染层的最大 Y（min/max 模式取 max）；失败时返回 320 不超过世界高度。 */
    public static int getLayerMax() {
        if (!isAvailable()) return 320;
        try {
            Object range = getRenderLayerRangeMethod.invoke(null);
            if (range == null) return 320;
            if (getLayerMaxMethod == null || getLayerMaxMethod.getDeclaringClass() != range.getClass()) {
                getLayerMaxMethod = range.getClass().getMethod("getLayerMax");
            }
            Object value = getLayerMaxMethod.invoke(range);
            return value instanceof Number n ? n.intValue() : 320;
        } catch (Throwable t) {
            lastError = "读取投影渲染层失败：" + t.getClass().getSimpleName();
            return 320;
        }
    }
}
