package net.astrorbits.worldguard

import org.slf4j.LoggerFactory
import java.text.MessageFormat
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogManager
import java.util.logging.LogRecord

/**
 * 把 `java.util.logging` 的输出转交给 SLF4J。
 *
 * WorldGuard 本体（以及 squirrelid）全部用 `java.util.logging` 打日志，而 JUL 默认的 `ConsoleHandler`
 * 写的是标准错误流，IDE 会把这些正常日志标成红色。这里替换掉根 logger 的默认处理器，
 * 按级别映射到 SLF4J 的 error/warn/info，输出与模组自身的日志走同一条通道；
 * 低于 INFO 的记录（FINE/FINER 等调试级别）不转发，避免刷屏。
 */
object JulToSlf4jBridge {
    /** 幂等安装：重复调用不会叠加处理器。 */
    fun install() {
        val root = LogManager.getLogManager().getLogger("") ?: return
        root.handlers.toList().forEach { handler ->
            root.removeHandler(handler)
            handler.close()
        }
        root.level = Level.ALL
        root.addHandler(BridgeHandler())
    }

    private class BridgeHandler : Handler() {
        override fun publish(record: LogRecord) {
            if (record.level.intValue() < Level.INFO.intValue()) return
            val logger = LoggerFactory.getLogger(record.loggerName ?: "WorldGuard")
            val message = format(record)
            when {
                record.level.intValue() >= Level.SEVERE.intValue() -> logger.error(message, record.thrown)
                record.level.intValue() >= Level.WARNING.intValue() -> logger.warn(message, record.thrown)
                else -> logger.info(message, record.thrown)
            }
        }

        private fun format(record: LogRecord): String {
            val raw = record.message ?: return ""
            val parameters = record.parameters
            if (parameters.isNullOrEmpty()) return raw
            return runCatching { MessageFormat.format(raw, *parameters) }.getOrDefault(raw)
        }

        override fun flush() = Unit

        override fun close() = Unit
    }
}
