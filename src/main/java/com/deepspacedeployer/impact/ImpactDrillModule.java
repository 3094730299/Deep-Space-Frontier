package com.deepspacedeployer.impact;

import net.neoforged.bus.api.IEventBus;

/**
 * Create: Impact Drill - a rotary impact drill for Create 6 that smashes a 3x3
 * face of blocks and is compatible with Sable / Create Aeronautics physics
 * structures (SubLevels).
 */
public final class ImpactDrillModule {

    public static final String MOD_ID = "deepspacedeployer";
    public static final org.slf4j.Logger LOGGER2 = org.slf4j.LoggerFactory.getLogger("deepspacedeployer-impact");

    

    private ImpactDrillModule() {
    }

    public static void init(IEventBus modEventBus) {
        ImpactDrillRegistry.register(modEventBus);
    }
}
