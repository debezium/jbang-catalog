/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.debezium.jbang.core.platform.connection.dto.CollectionTree;
import io.debezium.jbang.core.platform.connection.dto.ConnectionRequest;
import io.debezium.jbang.core.platform.connection.dto.ConnectionResponse;
import io.debezium.jbang.core.platform.connection.dto.ConnectionValidationResult;
import io.debezium.jbang.core.platform.connection.service.ConnectionService;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

import jakarta.inject.Inject;

public class ConnectionMcpTools {

    @Inject
    ConnectionService connectionService;

    @Tool(description = "List all database connections defined on the Debezium Platform. "
            + "Connections store database credentials and connectivity details used by source connectors.")
    String listConnections() {
        List<ConnectionResponse> connections = connectionService.listConnections();

        if (connections == null || connections.isEmpty()) {
            return "No connections are currently defined on the Debezium Platform.";
        }

        return connections.stream()
                .map(ConnectionMcpTools::formatConnection)
                .collect(Collectors.joining("\n---\n"));
    }

    @Tool(description = "Get detailed information about a specific database connection by its ID.")
    String getConnection(@ToolArg(description = "Connection ID") long id) {
        ConnectionResponse connection = connectionService.getConnection(id);
        return formatConnection(connection);
    }

    @Tool(description = "Validate a database connection configuration without creating it. "
            + "Returns validation results indicating if the connection parameters are correct.")
    String validateConnection(
            @ToolArg(description = "Connection name") String name,
            @ToolArg(description = "Database type: postgresql, mysql, mongodb, sqlserver, oracle, db2") String type,
            @ToolArg(description = "Database hostname") String hostname,
            @ToolArg(description = "Database port") int port,
            @ToolArg(description = "Database username") String username,
            @ToolArg(description = "Database password") String password,
            @ToolArg(description = "Database name") String dbname) {

        Map<String, Object> config = Map.of(
                "database.hostname", hostname,
                "database.port", port,
                "database.user", username,
                "database.password", password,
                "database.dbname", dbname);

        var request = new ConnectionRequest(name, type, config);
        ConnectionValidationResult result = connectionService.validateConnection(request);
        return "Validation result: " + result;
    }

    @Tool(description = "List available collections (tables/schemas) for a database connection. "
            + "Useful for discovering what data can be captured.")
    String listAvailableCollections(@ToolArg(description = "Connection ID") long id) {
        CollectionTree tree = connectionService.listAvailableCollections(id);
        return "Available collections:\n" + tree;
    }

    @Tool(description = "Delete a database connection by its ID.")
    String deleteConnection(@ToolArg(description = "Connection ID to delete") long id) {
        connectionService.deleteConnection(id);
        return "Connection " + id + " deleted successfully.";
    }

    @Tool(description = "Get the JSON schema for connection configuration, "
            + "describing all available configuration properties.")
    String getConnectionSchemas() {
        return connectionService.connectionSchemas();
    }

    private static String formatConnection(ConnectionResponse c) {
        var sb = new StringBuilder();
        sb.append("Connection: ").append(c.name()).append(" (ID: ").append(c.id()).append(")\n");
        sb.append("Type: ").append(c.type()).append("\n");
        if (c.config() != null && !c.config().isEmpty()) {
            sb.append("Config: ").append(c.config()).append("\n");
        }
        return sb.toString();
    }
}
