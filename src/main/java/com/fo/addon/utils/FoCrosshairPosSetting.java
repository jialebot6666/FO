package com.fo.addon.utils;

import meteordevelopment.meteorclient.settings.BlockPosSetting;
import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import net.minecraft.util.math.BlockPos;

import java.util.function.Consumer;

/**
 * 搬运专用坐标设置（8.7p1）：继承 {@link BlockPosSetting}，配置键与存储格式完全不变
 * （老配置照常读回），只是设置页控件换成「x/y/z 手填 + 设置准星坐标按钮」，
 * 替掉彗星端原生的「加载脚底 / Click」按钮。控件工厂在 {@code AddonTemplate} 注册。
 */
public class FoCrosshairPosSetting extends BlockPosSetting {

    public FoCrosshairPosSetting(String name, String description, BlockPos defaultValue,
                                 Consumer<BlockPos> onChanged,
                                 Consumer<Setting<BlockPos>> onModuleActivated,
                                 IVisible visible) {
        super(name, description, defaultValue, onChanged, onModuleActivated, visible);
    }

    public static class Builder extends SettingBuilder<Builder, BlockPos, FoCrosshairPosSetting> {
        public Builder() {
            super(new BlockPos(0, 0, 0));
        }

        @Override
        public FoCrosshairPosSetting build() {
            return new FoCrosshairPosSetting(name, description, defaultValue, onChanged, onModuleActivated, visible);
        }
    }
}