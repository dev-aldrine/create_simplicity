package dev.sablehinges.client;

import dev.sablehinges.SableHinges;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public final class HingePlacementHud {
    private static boolean actionBarShowing;

    private HingePlacementHud() {
    }

    public static boolean shouldShow(Minecraft mc) {
        if (mc.player == null || mc.options.hideGui || mc.screen != null || mc.gameMode == null) {
            return false;
        }
        if (mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            return false;
        }
        return holdingHinge(mc);
    }

    public static void clientTick(Minecraft mc) {
        if (!shouldShow(mc)) {
            clearActionBarIfShowing(mc.player);
            return;
        }
        if (mc.player == null) {
            return;
        }
        int angle = HingePlacementOutlineClient.displayPreviewYRotationDegrees(mc);
        MutableComponent topRow = Component.translatable("sablehinges.hinge.placement_angle", angle)
                .withStyle(Style.EMPTY.withColor(TextColor.fromRgb(0xFFFFFF)));
        mc.player.displayClientMessage(topRow, true);
        actionBarShowing = true;
    }

    public static void clearOnLevelUnload() {
        actionBarShowing = false;
    }

    private static boolean holdingHinge(Minecraft mc) {
        Item hinge = SableHinges.HINGE.get();
        return mc.player.getMainHandItem().is(hinge) || mc.player.getOffhandItem().is(hinge);
    }

    private static void clearActionBarIfShowing(@Nullable LocalPlayer player) {
        if (player == null || !actionBarShowing) {
            return;
        }
        player.displayClientMessage(Component.empty(), true);
        actionBarShowing = false;
    }
}
