package com.fo.addon.utils;

import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import net.minecraft.nbt.NbtCompound;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 「扫描初始化」展示型设置（8.7p1）：一个按钮 + 识别结果摘要，本身不承载配置
 * （save/load 全空，不往配置里写键）。按钮回调与摘要由模块提供，控件工厂在 {@code AddonTemplate} 注册。
 */
public class StashInitSetting extends Setting<Boolean> {

    private final Runnable scan;
    private final Supplier<String> status;

    public StashInitSetting(String name, String description, Boolean defaultValue,
                            Consumer<Boolean> onChanged,
                            Consumer<Setting<Boolean>> onModuleActivated,
                            IVisible visible,
                            Runnable scan, Supplier<String> status) {
        super(name, description, defaultValue, onChanged, onModuleActivated, visible);
        this.scan = scan;
        this.status = status;
    }

    public void scan() {
        scan.run();
    }

    public String status() {
        return status.get();
    }

    @Override
    public void resetImpl() {
        value = defaultValue;
    }

    @Override
    protected Boolean parseImpl(String str) {
        return defaultValue;
    }

    @Override
    protected boolean isValueValid(Boolean value) {
        return true;
    }

    @Override
    public NbtCompound save(NbtCompound tag) {
        return tag;
    }

    @Override
    public Boolean load(NbtCompound tag) {
        return get();
    }

    public static class Builder extends SettingBuilder<Builder, Boolean, StashInitSetting> {
        private Runnable scan = () -> { };
        private Supplier<String> status = () -> "";

        public Builder() {
            super(false);
        }

        public Builder scan(Runnable scan) {
            this.scan = scan;
            return this;
        }

        public Builder status(Supplier<String> status) {
            this.status = status;
            return this;
        }

        @Override
        public StashInitSetting build() {
            return new StashInitSetting(name, description, defaultValue, onChanged, onModuleActivated, visible, scan, status);
        }
    }
}