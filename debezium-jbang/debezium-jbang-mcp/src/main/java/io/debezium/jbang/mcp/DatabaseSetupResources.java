/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import io.quarkiverse.mcp.server.Resource;
import io.quarkiverse.mcp.server.TextResourceContents;

public class DatabaseSetupResources {

    @Resource(uri = "debezium://docs/setup/postgresql", name = "PostgreSQL CDC Setup",
            description = "Steps to configure PostgreSQL for Debezium Change Data Capture (CDC). "
                    + "Covers WAL level, replication slots, and user permissions.")
    TextResourceContents postgresSetup() {
        return TextResourceContents.create("debezium://docs/setup/postgresql", POSTGRES_SETUP);
    }

    @Resource(uri = "debezium://docs/setup/mysql", name = "MySQL CDC Setup",
            description = "Steps to configure MySQL for Debezium Change Data Capture (CDC). "
                    + "Covers binary log, GTID, and user permissions.")
    TextResourceContents mysqlSetup() {
        return TextResourceContents.create("debezium://docs/setup/mysql", MYSQL_SETUP);
    }

    @Resource(uri = "debezium://docs/setup/mongodb", name = "MongoDB CDC Setup",
            description = "Steps to configure MongoDB for Debezium Change Data Capture (CDC). "
                    + "Covers replica sets and change streams.")
    TextResourceContents mongoSetup() {
        return TextResourceContents.create("debezium://docs/setup/mongodb", MONGODB_SETUP);
    }

    @Resource(uri = "debezium://docs/setup/sqlserver", name = "SQL Server CDC Setup",
            description = "Steps to configure SQL Server for Debezium Change Data Capture (CDC). "
                    + "Covers enabling CDC on database and tables.")
    TextResourceContents sqlServerSetup() {
        return TextResourceContents.create("debezium://docs/setup/sqlserver", SQLSERVER_SETUP);
    }

    @Resource(uri = "debezium://docs/setup/oracle", name = "Oracle CDC Setup",
            description = "Steps to configure Oracle for Debezium Change Data Capture (CDC). "
                    + "Covers LogMiner setup, supplemental logging, and user permissions.")
    TextResourceContents oracleSetup() {
        return TextResourceContents.create("debezium://docs/setup/oracle", ORACLE_SETUP);
    }

    @Resource(uri = "debezium://docs/signals", name = "Debezium Signaling Reference",
            description = "Reference for Debezium signals: incremental snapshots, "
                    + "blocking snapshots, log signals, and custom signals.")
    TextResourceContents signalsReference() {
        return TextResourceContents.create("debezium://docs/signals", SIGNALS_REFERENCE);
    }

    private static final String POSTGRES_SETUP = """
            # PostgreSQL CDC Setup for Debezium

            ## 1. Set WAL Level
            In postgresql.conf:
              wal_level = logical

            ## 2. Create Replication Slot (Debezium creates one automatically, but you can pre-create)
              SELECT pg_create_logical_replication_slot('debezium', 'pgoutput');

            ## 3. Create User with Replication Privileges
              CREATE ROLE debezium WITH LOGIN REPLICATION PASSWORD 'secret';
              GRANT SELECT ON ALL TABLES IN SCHEMA public TO debezium;

            ## 4. Configure pg_hba.conf
              host replication debezium 0.0.0.0/0 md5

            ## 5. Restart PostgreSQL

            Documentation: https://debezium.io/documentation/reference/stable/connectors/postgresql.html
            """;

    private static final String MYSQL_SETUP = """
            # MySQL CDC Setup for Debezium

            ## 1. Enable Binary Logging
            In my.cnf or my.ini:
              server-id = 1
              log_bin = mysql-bin
              binlog_format = ROW
              binlog_row_image = FULL
              expire_logs_days = 3

            ## 2. Enable GTIDs (recommended)
              gtid_mode = ON
              enforce_gtid_consistency = ON

            ## 3. Create User
              CREATE USER 'debezium'@'%' IDENTIFIED BY 'secret';
              GRANT SELECT, RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'debezium'@'%';
              FLUSH PRIVILEGES;

            ## 4. Restart MySQL

            Documentation: https://debezium.io/documentation/reference/stable/connectors/mysql.html
            """;

    private static final String MONGODB_SETUP = """
            # MongoDB CDC Setup for Debezium

            ## 1. Configure Replica Set
            MongoDB CDC requires a replica set or sharded cluster. Standalone instances must be converted:
              mongod --replSet rs0 --bind_ip_all
              rs.initiate()

            ## 2. Create User with Read Privileges
              db.createUser({
                user: 'debezium',
                pwd: 'secret',
                roles: [
                  { role: 'read', db: 'mydb' },
                  { role: 'read', db: 'config' }
                ]
              })

            ## 3. For Sharded Clusters
            Debezium uses change streams, available from MongoDB 3.6+ (replica set) or 4.0+ (sharded).

            Documentation: https://debezium.io/documentation/reference/stable/connectors/mongodb.html
            """;

    private static final String SQLSERVER_SETUP = """
            # SQL Server CDC Setup for Debezium

            ## 1. Enable CDC on Database
              USE mydb;
              EXEC sys.sp_cdc_enable_db;

            ## 2. Enable CDC on Tables
              EXEC sys.sp_cdc_enable_table
                @source_schema = N'dbo',
                @source_name = N'customers',
                @role_name = NULL,
                @supports_net_changes = 1;

            ## 3. Verify SQL Server Agent is Running
            CDC requires SQL Server Agent to be running for the capture and cleanup jobs.

            ## 4. Create Login
              CREATE LOGIN debezium WITH PASSWORD = 'secret';
              CREATE USER debezium FOR LOGIN debezium;
              GRANT SELECT ON SCHEMA::dbo TO debezium;
              EXEC sp_addrolemember 'db_datareader', 'debezium';

            Documentation: https://debezium.io/documentation/reference/stable/connectors/sqlserver.html
            """;

    private static final String ORACLE_SETUP = """
            # Oracle CDC Setup for Debezium

            ## 1. Enable Archive Logging
              SHUTDOWN IMMEDIATE;
              STARTUP MOUNT;
              ALTER DATABASE ARCHIVELOG;
              ALTER DATABASE OPEN;

            ## 2. Enable Supplemental Logging
              ALTER DATABASE ADD SUPPLEMENTAL LOG DATA;
              ALTER DATABASE ADD SUPPLEMENTAL LOG DATA (ALL) COLUMNS;

            ## 3. Create LogMiner User
              CREATE TABLESPACE logminer_tbs DATAFILE '/opt/oracle/logminer_tbs.dbf'
                SIZE 25M REUSE AUTOEXTEND ON MAXSIZE UNLIMITED;

              CREATE USER debezium IDENTIFIED BY secret
                DEFAULT TABLESPACE logminer_tbs
                QUOTA UNLIMITED ON logminer_tbs;

              GRANT CREATE SESSION, SET CONTAINER, SELECT ANY TRANSACTION,
                LOGMINING, SELECT_CATALOG_ROLE TO debezium;
              GRANT EXECUTE_CATALOG_ROLE TO debezium;
              GRANT SELECT ON V_$LOG TO debezium;
              GRANT SELECT ON V_$LOGFILE TO debezium;
              GRANT SELECT ON V_$ARCHIVED_LOG TO debezium;

            ## 4. For CDB/PDB (Container Database)
              ALTER SESSION SET CONTAINER = CDB$ROOT;
              -- Grants go at CDB level
              ALTER SESSION SET CONTAINER = ORCLPDB1;
              -- Table grants go at PDB level

            Documentation: https://debezium.io/documentation/reference/stable/connectors/oracle.html
            """;

    private static final String SIGNALS_REFERENCE = """
            # Debezium Signaling Reference

            ## Incremental Snapshot
            Signal type: execute-snapshot
            Data: {"data-collections": ["schema.table1", "schema.table2"], "type": "incremental"}

            Incrementally snapshots specified tables while streaming continues.
            No downtime, no locks on the full table.

            ## Blocking Snapshot
            Signal type: execute-snapshot
            Data: {"data-collections": ["schema.table1"], "type": "blocking"}

            Performs a full re-snapshot. Streaming pauses during the snapshot.

            ## Stop Snapshot
            Signal type: stop-snapshot
            Data: {"data-collections": ["schema.table1"], "type": "incremental"}

            Stops an in-progress incremental snapshot for the given tables.

            ## Log Signal
            Signal type: log
            Data: {"message": "Custom log message"}

            Writes a message to the connector log. Useful for debugging.

            ## Schema Changes
            Signal type: schema-changes
            Data: {"database": "mydb", "changes": [{"type": "ALTER", "id": "schema.table", "ddl": "ALTER TABLE ..."}]}

            Documentation: https://debezium.io/documentation/reference/stable/configuration/signalling.html
            """;
}
