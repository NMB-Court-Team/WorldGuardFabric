-- WorldGuard region database schema for PostgreSQL.
--
-- Fresh installations only: this script already has the shape the MySQL branch
-- reaches after V2__Bug_fix_and_UUID.sql (UUID column, owner included in the
-- primary keys), so a PostgreSQL database starts and stays at version 1.
--
-- Flyway replaces ${tablePrefix} with the configured table prefix. Reserved
-- words (group, user) must stay double-quoted here and quoted with the active
-- dialect's quote character by the SQL layer.
--
-- Differences from the MySQL schema, all forced by PostgreSQL:
--   * BIGSERIAL replaces INT AUTO_INCREMENT / TINYINT(1); "owner" is BOOLEAN.
--   * "type" is VARCHAR(16) + CHECK instead of ENUM.
--   * region.parent has no foreign key: a PostgreSQL foreign key must reference
--     a unique key, while (region.id) alone is only unique per world. The column
--     keeps its index and WorldGuard tolerates a missing parent on load.
--   * Text columns are case sensitive by default, matching utf8_bin on MySQL.

CREATE TABLE "${tablePrefix}group" (
    id BIGSERIAL NOT NULL,
    name VARCHAR(64) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT "${tablePrefix}group_name_key" UNIQUE (name)
);

CREATE TABLE "${tablePrefix}world" (
    id BIGSERIAL NOT NULL,
    name VARCHAR(128) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT "${tablePrefix}world_name_key" UNIQUE (name)
);

CREATE TABLE "${tablePrefix}region" (
    id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    type VARCHAR(16) NOT NULL,
    priority SMALLINT NOT NULL DEFAULT 0,
    parent VARCHAR(128) NULL DEFAULT NULL,
    PRIMARY KEY (id, world_id),
    CONSTRAINT "${tablePrefix}region_type_check" CHECK (type IN ('cuboid', 'poly2d', 'global')),
    CONSTRAINT "${tablePrefix}region_world_fk" FOREIGN KEY (world_id)
        REFERENCES "${tablePrefix}world" (id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE INDEX "${tablePrefix}region_parent_idx" ON "${tablePrefix}region" (parent);

CREATE TABLE "${tablePrefix}region_cuboid" (
    region_id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    min_x BIGINT NOT NULL,
    min_y BIGINT NOT NULL,
    min_z BIGINT NOT NULL,
    max_x BIGINT NOT NULL,
    max_y BIGINT NOT NULL,
    max_z BIGINT NOT NULL,
    PRIMARY KEY (region_id, world_id),
    CONSTRAINT "${tablePrefix}region_cuboid_region_fk" FOREIGN KEY (region_id, world_id)
        REFERENCES "${tablePrefix}region" (id, world_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE TABLE "${tablePrefix}region_flag" (
    id BIGSERIAL NOT NULL,
    region_id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    flag VARCHAR(45) NOT NULL,
    value VARCHAR(512) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT "${tablePrefix}region_flag_region_fk" FOREIGN KEY (region_id, world_id)
        REFERENCES "${tablePrefix}region" (id, world_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE INDEX "${tablePrefix}region_flag_region_idx" ON "${tablePrefix}region_flag" (region_id, world_id);

CREATE TABLE "${tablePrefix}region_groups" (
    region_id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    owner BOOLEAN NOT NULL,
    PRIMARY KEY (region_id, world_id, group_id, owner),
    CONSTRAINT "${tablePrefix}region_groups_group_fk" FOREIGN KEY (group_id)
        REFERENCES "${tablePrefix}group" (id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT "${tablePrefix}region_groups_region_fk" FOREIGN KEY (region_id, world_id)
        REFERENCES "${tablePrefix}region" (id, world_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE INDEX "${tablePrefix}region_groups_group_idx" ON "${tablePrefix}region_groups" (group_id);

CREATE TABLE "${tablePrefix}user" (
    id BIGSERIAL NOT NULL,
    name VARCHAR(64) NULL DEFAULT NULL,
    uuid CHAR(36) NULL DEFAULT NULL,
    PRIMARY KEY (id),
    CONSTRAINT "${tablePrefix}user_name_key" UNIQUE (name),
    CONSTRAINT "${tablePrefix}user_uuid_key" UNIQUE (uuid)
);

CREATE TABLE "${tablePrefix}region_players" (
    region_id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    owner BOOLEAN NOT NULL,
    PRIMARY KEY (region_id, world_id, user_id, owner),
    CONSTRAINT "${tablePrefix}region_players_region_fk" FOREIGN KEY (region_id, world_id)
        REFERENCES "${tablePrefix}region" (id, world_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE,
    CONSTRAINT "${tablePrefix}region_players_user_fk" FOREIGN KEY (user_id)
        REFERENCES "${tablePrefix}user" (id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE INDEX "${tablePrefix}region_players_user_idx" ON "${tablePrefix}region_players" (user_id);

CREATE TABLE "${tablePrefix}region_poly2d" (
    region_id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    min_y INT NOT NULL,
    max_y INT NOT NULL,
    PRIMARY KEY (region_id, world_id),
    CONSTRAINT "${tablePrefix}region_poly2d_region_fk" FOREIGN KEY (region_id, world_id)
        REFERENCES "${tablePrefix}region" (id, world_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE TABLE "${tablePrefix}region_poly2d_point" (
    id BIGSERIAL NOT NULL,
    region_id VARCHAR(128) NOT NULL,
    world_id BIGINT NOT NULL,
    x BIGINT NOT NULL,
    z BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT "${tablePrefix}region_poly2d_point_poly2d_fk" FOREIGN KEY (region_id, world_id)
        REFERENCES "${tablePrefix}region_poly2d" (region_id, world_id)
        ON DELETE CASCADE
        ON UPDATE CASCADE
);

CREATE INDEX "${tablePrefix}region_poly2d_point_region_idx" ON "${tablePrefix}region_poly2d_point" (region_id, world_id);
