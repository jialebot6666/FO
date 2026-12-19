package com.fo.addon.utils;

import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import net.minecraft.nbt.NbtCompound;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * 「手动接驳」设置页控件（8.2p13）：手动出发点 P0 / 手动接入点 P1 两张操作卡 + 当前路线摘要。
 *
 * <p>本身不承载配置（save/load 全空），锚点由模块按服务器+维度单独持久化；
 * 这里只是给设置页工厂提供状态读取和按钮回调。
 */
public class ManualDockSetting extends Setting<Boolean> {

    private final BooleanSupplier startSelected;
    private final BooleanSupplier endSelected;
    private final Supplier<String> startStatus;
    private final Supplier<String> endStatus;
    private final Supplier<String> summary;
    private final Runnable recordStart;
    private final Runnable clearStart;
    private final Runnable recordEnd;
    private final Runnable clearEnd;

    public ManualDockSetting(String name, String description,
                             BooleanSupplier startSelected, BooleanSupplier endSelected,
                             Supplier<String> startStatus, Supplier<String> endStatus,
                             Supplier<String> summary,
                             Runnable recordStart, Runnable clearStart,
                             Runnable recordEnd, Runnable clearEnd,
                             IVisible visible) {
        super(name, description, Boolean.FALSE, value -> { }, null, visible);
        this.startSelected = startSelected;
        this.endSelected = endSelected;
        this.startStatus = startStatus;
        this.endStatus = endStatus;
        this.summary = summary;
        this.recordStart = recordStart;
        this.clearStart = clearStart;
        this.recordEnd = recordEnd;
        this.clearEnd = clearEnd;
    }

    public boolean startSelected() {
        return startSelected.getAsBoolean();
    }

    public boolean endSelected() {
        return endSelected.getAsBoolean();
    }

    public String startStatus() {
        return startStatus.get();
    }

    public String endStatus() {
        return endStatus.get();
    }

    public String summary() {
        return summary.get();
    }

    public void recordStart() {
        recordStart.run();
    }

    public void clearStart() {
        clearStart.run();
    }

    public void recordEnd() {
        recordEnd.run();
    }

    public void clearEnd() {
        clearEnd.run();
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

    public static class Builder extends Setting.SettingBuilder<Builder, Boolean, ManualDockSetting> {
        private BooleanSupplier startSelected = () -> false;
        private BooleanSupplier endSelected = () -> false;
        private Supplier<String> startStatus = () -> "未选择";
        private Supplier<String> endStatus = () -> "未选择";
        private Supplier<String> summary = () -> "";
        private Runnable recordStart = () -> { };
        private Runnable clearStart = () -> { };
        private Runnable recordEnd = () -> { };
        private Runnable clearEnd = () -> { };

        public Builder() {
            super(false);
        }

        public Builder startSelected(BooleanSupplier value) {
            startSelected = value;
            return this;
        }

        public Builder endSelected(BooleanSupplier value) {
            endSelected = value;
            return this;
        }

        public Builder startStatus(Supplier<String> value) {
            startStatus = value;
            return this;
        }

        public Builder endStatus(Supplier<String> value) {
            endStatus = value;
            return this;
        }

        public Builder summary(Supplier<String> value) {
            summary = value;
            return this;
        }

        public Builder recordStart(Runnable value) {
            recordStart = value;
            return this;
        }

        public Builder clearStart(Runnable value) {
            clearStart = value;
            return this;
        }

        public Builder recordEnd(Runnable value) {
            recordEnd = value;
            return this;
        }

        public Builder clearEnd(Runnable value) {
            clearEnd = value;
            return this;
        }

        @Override
        public ManualDockSetting build() {
            return new ManualDockSetting(name, description, startSelected, endSelected,
                startStatus, endStatus, summary, recordStart, clearStart, recordEnd, clearEnd, visible);
        }
    }
}
