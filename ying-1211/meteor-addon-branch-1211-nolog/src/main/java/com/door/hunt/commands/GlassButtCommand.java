package com.door.hunt.commands;

import com.door.hunt.modules.GlassButt;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import meteordevelopment.meteorclient.commands.Command;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.command.CommandSource;

import static com.mojang.brigadier.Command.SINGLE_SUCCESS;

public class GlassButtCommand extends Command {
    public GlassButtCommand() {
        super("glassbutt", "glass-butt 调试：.glassbutt export 导出 debug 日志，.glassbutt clear 清空。", "gb");
    }

    @Override
    public void build(LiteralArgumentBuilder<CommandSource> builder) {
        builder.then(literal("export").executes(ctx -> {
            GlassButt m = Modules.get().get(GlassButt.class);
            if (m != null) m.exportDebug();
            return SINGLE_SUCCESS;
        }));
        builder.then(literal("clear").executes(ctx -> {
            GlassButt m = Modules.get().get(GlassButt.class);
            if (m != null) m.clearDebug();
            return SINGLE_SUCCESS;
        }));
    }
}
