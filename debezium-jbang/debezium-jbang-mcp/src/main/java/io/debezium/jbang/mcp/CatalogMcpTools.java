/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import io.debezium.jbang.core.platform.catalog.service.CatalogService;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

import jakarta.inject.Inject;

public class CatalogMcpTools {

    @Inject
    CatalogService catalogService;

    @Tool(description = "Get the Debezium connector catalog. Lists all available connector types "
            + "and their supported configurations. Use this to discover what database systems "
            + "Debezium can capture changes from and what destinations are supported.")
    String getCatalog(
            @ToolArg(description = "Component type to filter by: 'source', 'destination', 'transform', or null for all") String type) {

        String catalog = catalogService.getCatalog(type);
        if (catalog == null || catalog.isBlank()) {
            return "Catalog is empty or unavailable.";
        }
        return catalog;
    }

    @Tool(description = "Get detailed configuration descriptor for a specific connector type. "
            + "Returns all configuration properties, their types, defaults, and descriptions. "
            + "Essential for understanding how to configure a database for CDC.")
    String getConnectorDescriptor(
            @ToolArg(description = "Component type: 'source', 'destination', or 'transform'") String type,
            @ToolArg(description = "Connector class, e.g. 'io.debezium.connector.postgresql.PostgresConnector'") String componentClass) {

        var descriptor = catalogService.getComponentDescriptor(type, componentClass);
        if (descriptor == null) {
            return "No descriptor found for " + componentClass + " of type " + type + ".";
        }
        return descriptor.toString();
    }
}
