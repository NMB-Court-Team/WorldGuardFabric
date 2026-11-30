package net.astrorbits.worldguard.client

import net.astrorbits.worldguard.clientsync.SectionFreezeClient
import net.fabricmc.api.ClientModInitializer

object WorldGuardFabricClient : ClientModInitializer {

    override fun onInitializeClient() {
        SectionFreezeClient.register()
        RegionGuiClient.init()
    }
}