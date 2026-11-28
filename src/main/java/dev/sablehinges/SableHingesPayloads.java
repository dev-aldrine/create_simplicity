package dev.sablehinges;

import dev.sablehinges.handle.DoorHandleInteractPayload;
import dev.sablehinges.handle.DoorHandlePlacePayload;
import dev.sablehinges.hinge.HingeMaxAnglePayload;
import dev.sablehinges.hinge.HingePlaceAnimPayload;
import dev.sablehinges.hinge.HingePlacePayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class SableHingesPayloads {
    private SableHingesPayloads() {
    }

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(
                HingePlacePayload.TYPE,
                HingePlacePayload.STREAM_CODEC,
                HingePlacePayload::handleOnServer
        );
        registrar.playToServer(
                HingeMaxAnglePayload.TYPE,
                HingeMaxAnglePayload.STREAM_CODEC,
                HingeMaxAnglePayload::handleOnServer
        );
        registrar.playToServer(
                DoorHandlePlacePayload.TYPE,
                DoorHandlePlacePayload.STREAM_CODEC,
                DoorHandlePlacePayload::handleOnServer
        );
        registrar.playToServer(
                DoorHandleInteractPayload.TYPE,
                DoorHandleInteractPayload.STREAM_CODEC,
                DoorHandleInteractPayload::handleOnServer
        );
        registrar.playToClient(
                HingePlaceAnimPayload.TYPE,
                HingePlaceAnimPayload.STREAM_CODEC,
                HingePlaceAnimPayload::handleOnClient
        );
    }
}
