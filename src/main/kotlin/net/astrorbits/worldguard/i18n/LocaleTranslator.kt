package net.astrorbits.worldguard.i18n

import com.google.gson.JsonParser
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.server.level.ServerPlayer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 服务端就地取词的翻译器。
 *
 * 语言文件随模组 jar 打包（`assets/worldguardfabric/lang/<locale>.json`），由服务端自行读取并按玩家语言渲染成
 * 普通文本组件，因此未安装本模组的客户端也能看到正确文案。当前提供 `en_us` 与 `zh_cn`，未提供对应文件的
 * 语言统一回落到 `en_us`。
 */
object LocaleTranslator {
    /** 默认语言，也是所有回落链的终点。 */
    const val DEFAULT_LOCALE: String = "en_us"

    private const val LANG_PATH_PATTERN = "assets/worldguardfabric/lang/%s.json"

    /** 已加载的语言表：locale → (键 → 文案)。空表表示该语言文件不存在。 */
    private val tables: MutableMap<String, Map<String, String>> = ConcurrentHashMap()

    /**
     * 预加载默认语言表；读不到时只记录一条警告并继续（翻译关闭，不影响功能）。
     */
    fun ensureLoaded() {
        val table = table(DEFAULT_LOCALE)
        if (table.isEmpty()) {
            WorldGuardFabricMain.LOGGER.warn("Locale file {} is missing; translations are disabled.", LANG_PATH_PATTERN.format(DEFAULT_LOCALE))
        } else {
            WorldGuardFabricMain.LOGGER.info("Loaded {} translation keys for {}.", table.size, DEFAULT_LOCALE)
        }
    }

    /**
     * 把任意语言标签归一化为本模组使用的语言文件键。
     *
     * 规则：小写、`-` 换成 `_`；空值回落 [DEFAULT_LOCALE]；`zh_*` 归一到 `zh_cn`（文件不存在时仍会回落）。
     */
    fun normalize(locale: String?): String {
        val raw = locale?.trim()?.lowercase()?.replace('-', '_').orEmpty()
        if (raw.isEmpty()) {
            return DEFAULT_LOCALE
        }
        return if (raw.startsWith("zh")) "zh_cn" else DEFAULT_LOCALE
    }

    /**
     * 读取玩家客户端语言并归一化为受支持的语言；语言字段为空时回落到 [DEFAULT_LOCALE]。
     */
    fun localeOf(player: ServerPlayer): String = normalize(player.clientInformation().language)

    /**
     * 控制台与无玩家的出口使用的语言，可用 `-Dworldguardfabric.locale` 覆盖。
     */
    fun consoleLocale(): String = normalize(System.getProperty("worldguardfabric.locale", DEFAULT_LOCALE))

    /**
     * 按语言表取词并格式化占位符。
     *
     * 查找顺序：目标语言 → [DEFAULT_LOCALE] → 键名本身。格式化失败时返回未格式化的原文。
     */
    fun translate(locale: String?, key: String, vararg args: Any?): String {
        val normalized = normalize(locale)
        val template = table(normalized)[key]
            ?: table(DEFAULT_LOCALE)[key]
            ?: key
        if (args.isEmpty()) {
            return template
        }
        return try {
            String.format(Locale.ROOT, template, *args)
        } catch (_: IllegalArgumentException) {
            template
        }
    }

    /**
     * 读取并缓存某语言的语言表；文件不存在或解析失败时返回空表。
     */
    private fun table(locale: String): Map<String, String> = tables.computeIfAbsent(locale) { load(it) }

    private fun load(locale: String): Map<String, String> {
        val path = LANG_PATH_PATTERN.format(locale)
        val container = FabricLoader.getInstance().getModContainer(WorldGuardFabricMain.MOD_ID).orElse(null)
            ?: return emptyMap()
        val file = container.findPath(path).orElse(null) ?: return emptyMap()
        return try {
            Files.newBufferedReader(file, StandardCharsets.UTF_8).use { reader ->
                val root = JsonParser.parseReader(reader)
                if (!root.isJsonObject) {
                    emptyMap()
                } else {
                    root.asJsonObject.entrySet().associate { (key, value) ->
                        key to if (value.isJsonPrimitive) value.asString else value.toString()
                    }
                }
            }
        } catch (e: Exception) {
            WorldGuardFabricMain.LOGGER.warn("Failed to read locale file {}: {}", path, e.message)
            emptyMap()
        }
    }
}
