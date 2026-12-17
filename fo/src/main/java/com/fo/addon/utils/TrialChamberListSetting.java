package com.fo.addon.utils;

import meteordevelopment.meteorclient.settings.IVisible;
import meteordevelopment.meteorclient.settings.Setting;
import net.minecraft.nbt.NbtCompound;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * 「试炼之地列表」展示 + 按钮（8.2p1）。
 *
 * <p>和 {@link VaultOpenedSetting} 类似：本身不承载配置，只是给
 * {@code SettingsWidgetFactory} 一个挂载点——设置页里显示 1~10 号列表、
 * 每一号右侧单独的「删除」按钮（任意号可删）、「确定当前位置（记录下一号）」
 * 「删除最后一号」「清空列表」按钮。
 * save/load 全空，不往配置里写任何键。
 */
public class TrialChamberListSetting extends Setting<Boolean> {

    private final Supplier<String> headerText;
    private final Supplier<List<String>> rowLines;
    private final Supplier<String> footerText;
    private final Runnable confirmAction;
    private final IntConsumer removeAtAction;
    private final Runnable removeLastAction;
    private final Runnable clearAction;

    public TrialChamberListSetting(String name, String description,
                                   Supplier<String> headerText,
                                   Supplier<List<String>> rowLines,
                                   Supplier<String> footerText,
                                   Runnable confirmAction,
                                   IntConsumer removeAtAction,
                                   Runnable removeLastAction,
                                   Runnable clearAction,
                                   IVisible visible) {
        super(name, description, Boolean.FALSE, value -> { }, null, visible);
        this.headerText = headerText;
        this.rowLines = rowLines;
        this.footerText = footerText;
        this.confirmAction = confirmAction;
        this.removeAtAction = removeAtAction;
        this.removeLastAction = removeLastAction;
        this.clearAction = clearAction;
    }

    public String headerText() {
        return headerText.get();
    }

    public List<String> rowLines() {
        return rowLines.get();
    }

    public String footerText() {
        return footerText.get();
    }

    public void confirmCurrent() {
        confirmAction.run();
    }

    public void removeLast() {
        removeLastAction.run();
    }

    /** 删除指定编号（0 基）的试炼之地。 */
    public void removeAt(int index) {
        removeAtAction.accept(index);
    }

    public void clearAll() {
        clearAction.run();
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

    public static class Builder extends Setting.SettingBuilder<Builder, Boolean, TrialChamberListSetting> {
        private Supplier<String> headerText = () -> "";
        private Supplier<List<String>> rowLines = List::of;
        private Supplier<String> footerText = () -> "";
        private Runnable confirmAction = () -> { };
        private IntConsumer removeAtAction = index -> { };
        private Runnable removeLastAction = () -> { };
        private Runnable clearAction = () -> { };

        public Builder() {
            super(false);
        }

        public Builder headerText(Supplier<String> headerText) {
            this.headerText = headerText;
            return this;
        }

        public Builder rowLines(Supplier<List<String>> rowLines) {
            this.rowLines = rowLines;
            return this;
        }

        public Builder footerText(Supplier<String> footerText) {
            this.footerText = footerText;
            return this;
        }

        public Builder confirmAction(Runnable confirmAction) {
            this.confirmAction = confirmAction;
            return this;
        }

        public Builder removeAtAction(IntConsumer removeAtAction) {
            this.removeAtAction = removeAtAction;
            return this;
        }

        public Builder removeLastAction(Runnable removeLastAction) {
            this.removeLastAction = removeLastAction;
            return this;
        }

        public Builder clearAction(Runnable clearAction) {
            this.clearAction = clearAction;
            return this;
        }

        @Override
        public TrialChamberListSetting build() {
            return new TrialChamberListSetting(name, description, headerText, rowLines, footerText,
                confirmAction, removeAtAction, removeLastAction, clearAction, visible);
        }
    }
}
