package net.astrorbits.worldguard

import net.astrorbits.worldguard.bootstrap.WGBootstrap
import net.astrorbits.worldguard.clientsync.SectionFreezePayload
import net.astrorbits.worldguard.i18n.LocaleTranslator
import net.astrorbits.worldguard.network.RegionListPayloads
import net.astrorbits.worldguard.network.RegionListServer
import net.fabricmc.api.ModInitializer
import net.minecraft.resources.Identifier
import org.slf4j.Logger
import org.slf4j.LoggerFactory

object WorldGuardFabricMain : ModInitializer {
    const val MOD_ID = "worldguardfabric"
    val LOGGER: Logger = LoggerFactory.getLogger("WorldGuardFabric")

    fun id(path: String): Identifier = Identifier.fromNamespaceAndPath(MOD_ID, path)

    override fun onInitialize() {
        JulToSlf4jBridge.install()
        LocaleTranslator.ensureLoaded()
        RegionListPayloads.register()
        SectionFreezePayload.register()
        RegionListServer.register()
        WGBootstrap.init()
        LOGGER.info("WorldGuardFabric initialized.")
    }
}
