/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import java.util.List;
import java.util.stream.Collectors;

import io.debezium.jbang.core.platform.transform.dto.TransformResponse;
import io.debezium.jbang.core.platform.transform.service.TransformService;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

import jakarta.inject.Inject;

public class TransformMcpTools {

    @Inject
    TransformService transformService;

    @Tool(description = "List all transforms (SMTs - Single Message Transforms) defined on the Debezium Platform. "
            + "Transforms modify change events in-flight between source and destination.")
    String listTransforms() {
        List<TransformResponse> transforms = transformService.listTransforms();

        if (transforms == null || transforms.isEmpty()) {
            return "No transforms are currently defined on the Debezium Platform.";
        }

        return transforms.stream()
                .map(TransformMcpTools::formatTransform)
                .collect(Collectors.joining("\n---\n"));
    }

    @Tool(description = "Get detailed information about a specific transform by its ID.")
    String getTransform(@ToolArg(description = "Transform ID") long id) {
        TransformResponse transform = transformService.getTransform(id);
        return formatTransform(transform);
    }

    @Tool(description = "Delete a transform by its ID.")
    String deleteTransform(@ToolArg(description = "Transform ID to delete") long id) {
        transformService.deleteTransform(id);
        return "Transform " + id + " deleted successfully.";
    }

    private static String formatTransform(TransformResponse t) {
        var sb = new StringBuilder();
        sb.append("Transform: ").append(t.name()).append(" (ID: ").append(t.id()).append(")\n");
        sb.append("Type: ").append(t.type()).append("\n");
        if (t.description() != null) {
            sb.append("Description: ").append(t.description()).append("\n");
        }
        if (t.predicate() != null) {
            sb.append("Predicate: ").append(t.predicate()).append("\n");
        }
        if (t.config() != null && !t.config().isEmpty()) {
            sb.append("Config: ").append(t.config()).append("\n");
        }
        return sb.toString();
    }
}
