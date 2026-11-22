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

package com.sk89q.worldguard.util.sql;

import java.util.Locale;

/**
 * 区域库支持的 SQL 方言。
 *
 * <p>方言由 JDBC DSN 的协议前缀决定；无法识别时按 PostgreSQL 处理，因为
 * 本项目默认使用 PostgreSQL。方言只影响两件事：迁移脚本目录名，以及标识符
 * 的引用字符（PostgreSQL 用双引号，MySQL 用反引号）。</p>
 */
public enum SqlDialect {

    /** PostgreSQL，默认方言。 */
    POSTGRES("postgres", '"'),

    /** MySQL（MariaDB 同理），需要服务端或其它模组额外提供 JDBC 驱动。 */
    MYSQL("mysql", '`');

    private final String migrationFolder;
    private final char quoteChar;

    SqlDialect(String migrationFolder, char quoteChar) {
        this.migrationFolder = migrationFolder;
        this.quoteChar = quoteChar;
    }

    /**
     * 由 DSN 推断方言。
     *
     * <p>只认协议前缀：{@code jdbc:postgresql:} 与 {@code jdbc:mysql:}。
     * 其它取值（含空串）一律回落到 {@link #POSTGRES}。</p>
     *
     * @param dsn JDBC DSN，可为 {@code null}
     * @return 推断出的方言，永不为 {@code null}
     */
    public static SqlDialect fromDsn(String dsn) {
        if (dsn != null) {
            String lower = dsn.toLowerCase(Locale.ROOT);
            if (lower.startsWith("jdbc:mysql:")) {
                return MYSQL;
            }
        }
        return POSTGRES;
    }

    /**
     * 迁移脚本所在的子目录名（{@code migrations/region/} 之下）。
     *
     * @return 目录名
     */
    public String getMigrationFolder() {
        return migrationFolder;
    }

    /**
     * 引用一个标识符（表名、列名）。
     *
     * @param identifier 待引用的标识符
     * @return 已加引号的标识符
     */
    public String quote(String identifier) {
        return quoteChar + identifier + quoteChar;
    }

}
