/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.debezium.jbang.core.platform.destination.dto.DestinationRequest;
import io.debezium.jbang.core.platform.destination.dto.DestinationResponse;
import io.debezium.jbang.core.platform.destination.service.DestinationService;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

import jakarta.inject.Inject;

public class DestinationMcpTools {

    @Inject
    DestinationService destinationService;

    @Tool(description = "List all destination connectors defined on the Debezium Platform. "
            + "Destinations receive change events from sources via pipelines. "
            + "Supported types include: kafka, http, elasticsearch, redis, pubsub, kinesis, nats, pulsar, pravega, infinispan.")
    String listDestinations() {
        List<DestinationResponse> destinations = destinationService.listDestinations();

        if (destinations == null || destinations.isEmpty()) {
            return "No destination connectors are currently defined on the Debezium Platform.";
        }

        return destinations.stream()
                .map(DestinationMcpTools::formatDestination)
                .collect(Collectors.joining("\n---\n"));
    }

    @Tool(description = "Get detailed information about a specific destination connector by its ID, "
            + "including its configuration properties.")
    String getDestination(@ToolArg(description = "Destination connector ID") long id) {
        DestinationResponse destination = destinationService.getDestination(id);
        return formatDestination(destination);
    }

    @Tool(description = "Create a new destination connector on the Debezium Platform. "
            + "A destination receives change events from CDC sources via pipelines.")
    String createDestination(
            @ToolArg(description = "Name of the destination connector") String name,
            @ToolArg(description = "Description of the destination") String description,
            @ToolArg(description = "Destination type: kafka, http, elasticsearch, redis, pubsub, kinesis, nats, pulsar, pravega, infinispan") String type,
            @ToolArg(description = "Schema identifier for the destination") String schema) {

        var request = new DestinationRequest(
                name,
                description,
                type,
                schema,
                null,
                null,
                Map.of());

        DestinationResponse destination = destinationService.createDestination(request);
        return "Destination connector created successfully.\n" + formatDestination(destination);
    }

    @Tool(description = "Delete a destination connector by its ID.")
    String deleteDestination(@ToolArg(description = "Destination connector ID to delete") long id) {
        destinationService.deleteDestination(id);
        return "Destination connector " + id + " deleted successfully.";
    }

    private static String formatDestination(DestinationResponse d) {
        var sb = new StringBuilder();
        sb.append("Destination: ").append(d.name()).append(" (ID: ").append(d.id()).append(")\n");
        sb.append("Type: ").append(d.type()).append("\n");
        if (d.description() != null) {
            sb.append("Description: ").append(d.description()).append("\n");
        }
        if (d.schema() != null) {
            sb.append("Schema: ").append(d.schema()).append("\n");
        }
        if (d.config() != null && !d.config().isEmpty()) {
            sb.append("Config: ").append(d.config()).append("\n");
        }
        return sb.toString();
    }
}
