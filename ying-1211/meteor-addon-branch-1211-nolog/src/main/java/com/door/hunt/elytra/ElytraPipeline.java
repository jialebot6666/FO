package com.door.hunt.elytra;

import com.door.hunt.utils.TickCounter;
import com.door.hunt.utils.entity.LegalMovementManager;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.SendMovementPacketsEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;

/**
 * 移动管线事件驱动 (非模块单例)：把 LegalMovementManager 的钩子挂到 Meteor 事件上。
 * 在 AddonTemplate.onInitialize 调用 ensureSubscribed()。
 */
public class ElytraPipeline {
    private static final ElytraPipeline INSTANCE = new ElytraPipeline();
    private static boolean subscribed = false;

    public static void ensureSubscribed() {
        if (!subscribed) {
            MeteorClient.EVENT_BUS.subscribe(INSTANCE);
            subscribed = true;
        }
    }

    @EventHandler
    private void onTickPre(TickEvent.Pre event) {
        LegalMovementManager.get().onTickPre();
    }

    @EventHandler
    private void onSendPre(SendMovementPacketsEvent.Pre event) {
        LegalMovementManager.get().onSendMovementPre();
    }

    @EventHandler
    private void onTickPost(TickEvent.Post event) {
        TickCounter.tick++; // 全局 tick 计数 (原由 PositionPredict 自增，删除后移到移动管线统一维护)
        LegalMovementManager.get().onTickPost();
    }
}
