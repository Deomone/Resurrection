package com.ankh.registry;

import com.ankh.AnkhResurrection;
import com.ankh.screen.CorpseAnkhScreenHandler;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;

public final class ModScreenHandlers {

    private ModScreenHandlers() {}

    public static ScreenHandlerType<CorpseAnkhScreenHandler> CORPSE_ANKH;

    public static void register() {
        CORPSE_ANKH = Registry.register(
                Registries.SCREEN_HANDLER,
                AnkhResurrection.id("corpse_ankh"),
                new ScreenHandlerType<>(CorpseAnkhScreenHandler::new, FeatureFlags.VANILLA_FEATURES));
    }
}
