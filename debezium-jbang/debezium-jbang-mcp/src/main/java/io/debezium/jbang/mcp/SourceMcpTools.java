/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.debezium.jbang.core.platform.source.dto.SourceRequest;
import io.debezium.jbang.core.platform.source.dto.SourceResponse;
import io.debezium.jbang.core.platform.source.service.SourceService;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

import jakarta.inject.Inject;

public class SourceMcpTools {

    @Inject
    SourceService sourceService;

    @Tool(description = "List all source connectors defined on the Debezium Platform. "
            + "Sources capture change events from databases. "
            + "Supported types include: postgresql, mysql, mongodb, sqlserver, oracle, db2, vitess, spanner, cassandra.")
    String listSources() {
        List<SourceResponse> sources = sourceService.listSources();

        if (sources == null || sources.isEmpty()) {
            return "No source connectors are currently defined on the Debezium Platform.";
        }

        return sources.stream()
                .map(SourceMcpTools::formatSource)
                .collect(Collectors.joining("\n---\n"));
    }

    @Tool(description = "Get detailed information about a specific source connector by its ID, "
            + "including its configuration properties.")
    String getSource(@ToolArg(description = "Source connector ID") long id) {
        SourceResponse source = sourceService.getSource(id);
        return formatSource(source);
    }

    @Tool(description = "Create a new source connector on the Debezium Platform. "
            + "A source captures change events from a database using CDC. "
            + "Requires a connection ID for the database connection.")
    String createSource(
            @ToolArg(description = "Name of the source connector") String name,
            @ToolArg(description = "Description of the source") String description,
            @ToolArg(description = "Source type: postgresql, mysql, mongodb, sqlserver, oracle, db2, vitess, spanner, cassandra") String type,
            @ToolArg(description = "Connection ID for the database") long connectionId,
            @ToolArg(description = "Schema identifier for the source") String schema) {

        var request = new SourceRequest(
                name,
                description,
                type,
                schema,
                new SourceRequest.NamedRef(connectionId, null),
                null,
                Map.of());

        SourceResponse source = sourceService.createSource(request);
        return "Source connector created successfully.\n" + formatSource(source);
    }

    @Tool(description = "Delete a source connector by its ID.")
    String deleteSource(@ToolArg(description = "Source connector ID to delete") long id) {
        sourceService.deleteSource(id);
        return "Source connector " + id + " deleted successfully.";
    }

    private static String formatSource(SourceResponse s) {
        var sb = new StringBuilder();
        sb.append("Source: ").append(s.name()).append(" (ID: ").append(s.id()).append(")\n");
        sb.append("Type: ").append(s.type()).append("\n");
        if (s.description() != null) {
            sb.append("Description: ").append(s.description()).append("\n");
        }
        if (s.schema() != null) {
            sb.append("Schema: ").append(s.schema()).append("\n");
        }
        if (s.connection() != null) {
            sb.append("Connection: ").append(s.connection().name())
                    .append(" (ID: ").append(s.connection().id()).append(")\n");
        }
        if (s.config() != null && !s.config().isEmpty()) {
            sb.append("Config: ").append(s.config()).append("\n");
        }
        return sb.toString();
    }
}
