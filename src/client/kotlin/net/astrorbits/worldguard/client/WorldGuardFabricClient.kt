package net.astrorbits.worldguard.client

import net.fabricmc.api.ClientModInitializer

object WorldGuardFabricClient : ClientModInitializer {

    override fun onInitializeClient() {
        RegionGuiClient.init()
    }
}