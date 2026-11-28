package dev.sablehinges.client;

import dev.sablehinges.SableHinges;
import dev.sablehinges.SableHingesBlocks;
import dev.sablehinges.client.handle.DoorHandleBlockEntityRenderer;
import dev.sablehinges.client.handle.DoorHandleInteractionClient;
import dev.sablehinges.client.handle.DoorHandlePlacementClient;
import dev.sablehinges.client.hinge.HingePlacementAnimationClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

@Mod(value = SableHinges.MOD_ID, dist = Dist.CLIENT)
public class SableHingesClient {
    public SableHingesClient(IEventBus modEventBus, ModContainer container) {
        modEventBus.addListener(SableHingesClient::onRegisterRenderers);

        NeoForge.EVENT_BUS.addListener(SableHingesClient::onClientTickPost);
        NeoForge.EVENT_BUS.addListener(SableHingesClient::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(SableHingesClient::onRenderGuiLayerPost);

        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, HingePlacementOutlineClient::onUseItemKey);
        NeoForge.EVENT_BUS.addListener(HingePlacementOutlineClient::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, HingeAngleHologramClient::onUseItemKey);
        NeoForge.EVENT_BUS.addListener(HingeAngleHologramClient::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, HingeAngleHologramClient::onMouseScroll);

        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, DoorHandlePlacementClient::onUseItemKey);
        NeoForge.EVENT_BUS.addListener(DoorHandlePlacementClient::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, DoorHandleInteractionClient::onUseItemKey);
        NeoForge.EVENT_BUS.addListener(DoorHandleInteractionClient::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, DoorHandleInteractionClient::onMouseScroll);

        NeoForge.EVENT_BUS.addListener(SableHingesClient::onClientLevelUnload);
    }

    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(SableHingesBlocks.DOOR_HANDLE_BE.get(), DoorHandleBlockEntityRenderer::new);
    }

    private static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        HingePlacementOutlineClient.clientTick(mc);
        HingePlacementHud.clientTick(mc);
        HingeAngleHologramClient.clientTick(mc);
        DoorHandlePlacementClient.clientTick(mc);
        DoorHandleInteractionClient.clientTick(mc);
        HingePlacementAnimationClient.clientTick(mc.level);
    }

    private static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        HingePlacementOutlineClient.renderPreview(mc, event.getPoseStack(), event.getCamera());
        HingeAngleHologramClient.renderWorldHologram(mc, event.getPoseStack(), event.getCamera());
        DoorHandlePlacementClient.renderPreview(mc, event.getPoseStack(), event.getCamera());
        DoorHandleInteractionClient.renderHighlight(mc, event.getPoseStack(), event.getCamera());
    }

    private static void onRenderGuiLayerPost(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.CROSSHAIR)) {
            return;
        }
        HingeAngleHologramClient.renderHud(Minecraft.getInstance(), event.getGuiGraphics());
    }

    private static void onClientLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel) {
            HingePlacementHud.clearOnLevelUnload();
            HingePlacementOutlineClient.clearOnLevelUnload();
            HingeAngleHologramClient.clearOnLevelUnload();
            DoorHandlePlacementClient.clearOnLevelUnload();
            DoorHandleInteractionClient.clearOnLevelUnload();
            HingePlacementAnimationClient.clearAll();
        }
    }
}
