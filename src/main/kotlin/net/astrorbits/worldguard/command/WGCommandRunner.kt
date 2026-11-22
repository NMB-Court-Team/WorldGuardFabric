package net.astrorbits.worldguard.command

import com.sk89q.minecraft.util.commands.CommandException
import com.sk89q.minecraft.util.commands.CommandPermissionsException
import com.sk89q.minecraft.util.commands.CommandUsageException
import net.astrorbits.worldguard.WorldGuardFabricMain
import net.astrorbits.worldguard.actor.FabricActors
import net.minecraft.commands.CommandSourceStack

/**
 * Brigadier 根命令的执行体：把贪婪字符串参数切词后交给 legacy 命令管理器。
 */
object WGCommandRunner {

    /**
     * 执行 `/&lt;root&gt; &lt;raw&gt;`。
     *
     * @param manager 命令管理器
     * @param root 根命令名（region / worldguard / ...）
     * @param raw 根命令之后的原始参数，可以为空字符串
     * @param source Brigadier 命令来源
     * @return Brigadier 结果码：1 表示已执行，0 表示参数或权限错误
     */
    fun execute(manager: WGCommandsManager, root: String, raw: String, source: CommandSourceStack): Int {
        val tokens = WGTokens.tokenize(raw)
        val actor = FabricActors.fromSource(source)

        return try {
            // 第二个 actor 是注入参数：命令方法的签名统一为 (CommandContext, Actor)。
            manager.execute(arrayOf(root) + tokens, actor, actor)
            1
        } catch (e: CommandPermissionsException) {
            // 旧命令框架抛出的权限异常没有消息文本，这里补一句稳定的提示。
            actor.printError("You do not have permission to use this command.")
            0
        } catch (e: CommandUsageException) {
            actor.printError(e.message ?: "Invalid usage.")
            actor.printError(e.usage)
            0
        } catch (e: CommandException) {
            actor.printError(e.message ?: "Command failed.")
            0
        } catch (e: Exception) {
            WorldGuardFabricMain.LOGGER.error("Unhandled error while executing /{} {}", root, raw, e)
            actor.printError("An internal error occurred while executing the command; see the server log.")
            0
        }
    }
}
