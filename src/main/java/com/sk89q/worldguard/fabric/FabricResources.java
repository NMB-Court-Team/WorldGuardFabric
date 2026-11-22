/*
 * WorldGuard, a suite of tools for Minecraft
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldGuard team and contributors
 *
 * This program is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License
 * for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */

package com.sk89q.worldguard.fabric;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 访问模组 jar 内打包资源的工具类。
 *
 * <p>Fabric 没有 Bukkit 的 {@code JavaPlugin#createDefaultConfiguration}，因此默认配置文件、黑名单、
 * 数据库迁移脚本都直接从 jar 根目录复制到磁盘。资源缺失属于打包错误，直接抛异常暴露问题。</p>
 */
public final class FabricResources {

    private FabricResources() {
    }

    /**
     * 判断某个 jar 内资源是否存在。
     *
     * @param resourcePath jar 内绝对路径（以 {@code /} 开头）
     * @return 存在返回 true
     */
    public static boolean exists(String resourcePath) {
        return FabricResources.class.getResource(resourcePath) != null;
    }

    /**
     * 若目标文件不存在则从 jar 内复制一份过去，已存在则不覆盖。
     *
     * @param target 目标文件
     * @param resourcePath jar 内绝对路径（以 {@code /} 开头）
     * @return 本次确实复制了新文件时返回 true
     * @throws IOException 读取资源或写入磁盘失败
     */
    public static boolean copyIfMissing(Path target, String resourcePath) throws IOException {
        if (Files.exists(target)) {
            return false;
        }
        try (InputStream in = FabricResources.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new FileNotFoundException("Missing bundled resource: " + resourcePath);
            }
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            return true;
        }
    }
}
