package com.fo.addon.utils;

import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import org.lwjgl.glfw.GLFW;

/**
 * FO 通用「急停键」。
 *
 * <p>每个模块在构造函数末尾调一次 {@link #install(Module)}，设置页末尾会多出一个「急停」分组，
 * 里面只有一条「快捷关闭键」，默认 ESC，动作是 {@code module.toggle()}（关掉本模块）。
 *
 * <p>Meteor 的 {@code KeybindSetting#onKey} 判定是「按键<b>松开</b> + 键位匹配 + 模块正在运行」，
 * 所以这是<b>单向急停</b>：关掉之后再按 ESC 不会把模块重新打开，要恢复得从 GUI 或模块自身的键位开。
 *
 * <p>选 ESC 的代价：开游戏菜单、关聊天栏、关箱子界面都是 ESC，挂机时容易误触；
 * 想换键就在设置页点「快捷关闭键」重绑（键盘任意键 + Ctrl/Alt/Shift 组合、鼠标中键/侧键都行）。
 * 注意 Meteor 的 {@code Keybind.canBindTo} 屏蔽了 ESC 本身，界面里改掉之后<b>选不回 ESC</b>，
 * 只能点重置回默认值。
 */
public final class FoStopKey {
    /** 分组名（同时是配置里的组键，不要改名）。 */
    public static final String GROUP = "急停";
    /** 设置名（同时是配置里的设置键，不要改名）。 */
    public static final String NAME = "快捷关闭键";

    private FoStopKey() {
    }

    /** 给模块挂一条默认 ESC 的急停键；一个模块只调一次，重复调会多出一条同名设置。 */
    public static void install(Module module) {
        SettingGroup sg = module.settings.createGroup(GROUP);
        sg.add(new KeybindSetting.Builder()
            .name(NAME)
            .description("按下立即停止并关闭本模块，默认 ESC，可在设置里改绑。")
            .defaultValue(Keybind.fromKey(GLFW.GLFW_KEY_ESCAPE))
            .action(module::toggle)
            .build());
    }
}