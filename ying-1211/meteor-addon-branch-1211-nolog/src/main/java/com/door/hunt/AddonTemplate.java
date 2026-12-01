package com.door.hunt;

import com.door.hunt.commands.CommandExample;
import com.door.hunt.commands.GlassButtCommand;
import com.door.hunt.elytra.ElytraJump;
import com.door.hunt.elytra.ElytraPipeline;
import com.door.hunt.elytra.ElytraSlowFall;
import com.door.hunt.hud.HudExample;
import com.door.hunt.modules.BaritoneFix;
import com.door.hunt.modules.ElytraCollectorModule;
import com.door.hunt.modules.GlassButt;
import com.door.hunt.modules.PullUp;
import com.door.hunt.modules.SearchControl;
import com.door.hunt.modules.UnbreakableElytra;

import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.commands.Commands;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;

public class AddonTemplate extends MeteorAddon {
    public static final Logger LOG = LogUtils.getLogger();
    public static final Category CATEGORY = new Category("ying");
    public static final Category YING_COMBAT = new Category("Ying Combat");
    public static final HudGroup HUD_GROUP = new HudGroup("Example");

    @Override
    public void onInitialize() {
        LOG.info("Initializing Ying Addon");

        // 移动管线事件驱动 (鞘翅/合法移动模块共用)
        ElytraPipeline.ensureSubscribed();

        // Modules
        Modules.get().add(new ElytraCollectorModule());
        Modules.get().add(new PullUp());
        Modules.get().add(new GlassButt());
        Modules.get().add(new ElytraJump());
        Modules.get().add(new ElytraSlowFall());
        Modules.get().add(new UnbreakableElytra());
        Modules.get().add(new SearchControl());
        Modules.get().add(new BaritoneFix());

        // Commands
        Commands.add(new CommandExample());
        Commands.add(new GlassButtCommand());

        // HUD
        Hud.get().register(HudExample.INFO);
    }

    @Override
    public void onRegisterCategories() {
        Modules.registerCategory(CATEGORY);
        Modules.registerCategory(YING_COMBAT);
    }

    @Override
    public String getPackage() {
        return "com.door.hunt";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("MeteorDevelopment", "meteor-addon-template");
    }
}
