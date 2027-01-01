package com.fo.addon.utils;

/** 独立面板点「原生设置页」时临时绕开 GuiThemeMixin 的面板接管，回到 Meteor 默认设置页。 */
public final class NativeSettingsBridge {
    public static boolean bypass;

    private NativeSettingsBridge() {
    }
}
