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

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;

import static com.google.common.base.Preconditions.checkNotNull;

/**
 * Describes a data source.
 */
public class DataSourceConfig {

    /**
     * 缺少 MySQL JDBC 驱动时写入连接异常的说明。
     */
    public static final String MYSQL_DRIVER_MISSING =
            "没有找到 MySQL JDBC 驱动。请服主自行提供（例如 com.mysql.cj.jdbc.Driver），本模组不附带该驱动。";

    private final String dsn;
    private final String username;
    private final String password;
    private final String tablePrefix;
    private final SqlDialect dialect;

    /**
     * Create a new instance.
     *
     * @param dsn the DSN
     * @param username the username
     * @param password the password
     * @param tablePrefix the table prefix
     */
    public DataSourceConfig(String dsn, String username, String password, String tablePrefix) {
        checkNotNull(dsn);
        checkNotNull(username);
        checkNotNull(password);
        checkNotNull(tablePrefix);

        this.dsn = dsn;
        this.username = username;
        this.password = password;
        this.tablePrefix = tablePrefix;
        this.dialect = SqlDialect.fromDsn(dsn);
    }

    /**
     * 获取由 DSN 推断出的 SQL 方言。
     *
     * @return 方言，永不为 {@code null}
     */
    public SqlDialect getDialect() {
        return dialect;
    }

    /**
     * 按当前方言引用一个标识符（表名或列名）。
     *
     * @param identifier 标识符
     * @return 已加引号的标识符
     */
    public String quote(String identifier) {
        return dialect.quote(identifier);
    }

    /**
     * Get the DSN.
     *
     * @return the DSN
     */
    public String getDsn() {
        return dsn;
    }

    /**
     * Get the username.
     *
     * @return the username
     */
    public String getUsername() {
        return username;
    }

    /**
     * Get the password.
     *
     * @return the password
     */
    public String getPassword() {
        return password;
    }

    /**
     * Get the table prefix.
     *
     * @return the table prefix
     */
    public String getTablePrefix() {
        return tablePrefix;
    }

    /**
     * Create a new instance with a new DSN.
     *
     * @param dsn a new DSN string
     * @return a new instance
     */
    public DataSourceConfig setDsn(String dsn) {
        return new DataSourceConfig(dsn, username, password, tablePrefix);
    }

    /**
     * Create a new instance with a new username.
     *
     * @param username a new username
     * @return a new instance
     */
    public DataSourceConfig setUsername(String username) {
        return new DataSourceConfig(dsn, username, password, tablePrefix);
    }

    /**
     * Create a new instance with a new password.
     *
     * @param password a new password
     * @return a new instance
     */
    public DataSourceConfig setPassword(String password) {
        return new DataSourceConfig(dsn, username, password, tablePrefix);
    }

    /**
     * Create a new instance with a new table prefix.
     *
     * @param tablePrefix the new table prefix
     * @return a new instance
     */
    public DataSourceConfig setTablePrefix(String tablePrefix) {
        return new DataSourceConfig(dsn, username, password, tablePrefix);
    }

    /**
     * 打开一条 JDBC 连接。
     *
     * <p>SQLite 只按 DSN 连接，不传账号和密码。
     * MySQL 且异常链中出现 {@code No suitable driver} 时，新异常的消息是
     * {@link #MYSQL_DRIVER_MISSING}，原因保留原来的 {@link SQLException}。
     * 其它方言把账号和密码交给驱动。</p>
     *
     * @return 新连接
     * @throws SQLException 连接无法建立，或 MySQL 驱动缺失时抛出
     */
    public Connection getConnection() throws SQLException {
        try {
            if (dialect == SqlDialect.SQLITE) {
                return DriverManager.getConnection(dsn);
            }
            return DriverManager.getConnection(dsn, username, password);
        } catch (SQLException e) {
            if (dialect == SqlDialect.MYSQL && isMissingJdbcDriver(e)) {
                throw new SQLException(MYSQL_DRIVER_MISSING, e);
            }
            throw e;
        }
    }

    /**
     * 异常链里是否出现 JDBC 找不到驱动的说明。
     *
     * @param error 连接或迁移抛出的异常，可以为 {@code null}
     * @return 某一层消息包含 {@code No suitable driver} 时返回 {@code true}
     */
    public static boolean isMissingJdbcDriver(Throwable error) {
        Throwable current = error;
        for (int depth = 0; current != null && depth < 8; depth++) {
            String message = current.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains("no suitable driver")) {
                return true;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                break;
            }
            current = cause;
        }
        return false;
    }

}
