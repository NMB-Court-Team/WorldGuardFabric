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

package com.sk89q.worldguard.protection.managers.storage;

/**
 * 区域存储驱动。
 *
 * <p>{@link #SQLITE} 把区域写进 SQLite 文件，迁移脚本在 {@code migrations/region/sqlite}。
 * {@link #MYSQL} 与 {@link #POSTGRES} 共用配置里的 JDBC 地址，方言由该地址的前缀决定。</p>
 */
public enum DriverType {

    YAML,
    POSTGRES,
    MYSQL,
    SQLITE

}
