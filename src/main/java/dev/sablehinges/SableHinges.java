package dev.sablehinges;

import com.mojang.logging.LogUtils;
import dev.sablehinges.handle.DoorHandleDragManager;
import dev.sablehinges.handle.DoorHandleItem;
import dev.sablehinges.hinge.HingeDisassemblyEnforcer;
import dev.sablehinges.hinge.HingeItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

@Mod(SableHinges.MOD_ID)
public class SableHinges {
    public static final String MOD_ID = "sablehinges";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final DeferredItem<HingeItem> HINGE =
            ITEMS.registerItem("hinge", HingeItem::new, new Item.Properties().stacksTo(64));

    public static final DeferredItem<DoorHandleItem> DOOR_HANDLE =
            ITEMS.registerItem("door_handle", DoorHandleItem::new, new Item.Properties().stacksTo(64));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_CREATIVE_TAB =
            CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.sablehinges"))
                    .icon(() -> new ItemStack(HINGE.get()))
                    .displayItems((params, output) -> {
                        output.accept(HINGE.get());
                        output.accept(DOOR_HANDLE.get());
                    })
                    .build());

    public SableHinges(IEventBus modEventBus, ModContainer modContainer) {
        SableHingesBlocks.BLOCKS.register(modEventBus);
        SableHingesBlocks.BLOCK_ENTITY_TYPES.register(modEventBus);
        ITEMS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);

        modEventBus.addListener(SableHingesPayloads::registerPayloads);
        NeoForge.EVENT_BUS.addListener(HingeDisassemblyEnforcer::onPrePhysicsTick);
        NeoForge.EVENT_BUS.addListener(DoorHandleDragManager::onPrePhysicsTick);
    }
}
