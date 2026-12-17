/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import java.util.List;
import java.util.stream.Collectors;

import io.debezium.jbang.core.platform.pipeline.dto.PipelineRequest;
import io.debezium.jbang.core.platform.pipeline.dto.PipelineResponse;
import io.debezium.jbang.core.platform.pipeline.dto.SignalRequest;
import io.debezium.jbang.core.platform.pipeline.service.PlatformService;
import io.quarkiverse.mcp.server.Tool;
import io.quarkiverse.mcp.server.ToolArg;

import jakarta.inject.Inject;

public class PipelineMcpTools {

    @Inject
    PlatformService platformService;

    @Tool(description = "List all CDC pipelines defined on the Debezium Platform. "
            + "Returns pipeline names, IDs, sources, destinations, and transforms.")
    String listPipelines() {
        List<PipelineResponse> pipelines = platformService.listPipelines();

        if (pipelines == null || pipelines.isEmpty()) {
            return "No pipelines are currently defined on the Debezium Platform.";
        }

        return pipelines.stream()
                .map(PipelineMcpTools::formatPipeline)
                .collect(Collectors.joining("\n---\n"));
    }

    @Tool(description = "Get detailed information about a specific CDC pipeline by its ID.")
    String getPipeline(@ToolArg(description = "Pipeline ID") long id) {
        PipelineResponse pipeline = platformService.getPipeline(id);
        return formatPipeline(pipeline);
    }

    @Tool(description = "Create a new CDC pipeline connecting a source to a destination. "
            + "Requires a source ID and destination ID that must already exist on the platform.")
    String createPipeline(
            @ToolArg(description = "Name of the pipeline") String name,
            @ToolArg(description = "Description of the pipeline") String description,
            @ToolArg(description = "Source ID to capture changes from") long sourceId,
            @ToolArg(description = "Destination ID to send changes to") long destinationId) {

        var request = new PipelineRequest(
                name,
                description,
                new PipelineRequest.NamedRef(sourceId, null),
                new PipelineRequest.NamedRef(destinationId, null),
                List.of(),
                null,
                null);

        PipelineResponse pipeline = platformService.createPipeline(request);
        return "Pipeline created successfully.\n" + formatPipeline(pipeline);
    }

    @Tool(description = "Delete a CDC pipeline by its ID. This stops change data capture for this pipeline.")
    String deletePipeline(@ToolArg(description = "Pipeline ID to delete") long id) {
        platformService.deletePipeline(id);
        return "Pipeline " + id + " deleted successfully.";
    }

    @Tool(description = "Get the logs of a specific CDC pipeline. Useful for debugging pipeline issues.")
    String getPipelineLogs(@ToolArg(description = "Pipeline ID") long id) {
        String logs = platformService.getLogs(id);
        if (logs == null || logs.isBlank()) {
            return "No logs available for pipeline " + id + ".";
        }
        return logs;
    }

    @Tool(description = "Send a signal to a running CDC pipeline. "
            + "Signals can trigger actions like incremental snapshots. "
            + "For example, to incrementally snapshot a table, use type='execute-snapshot' "
            + "and data='{\"data-collections\": [\"schema.table\"]}'.")
    String sendSignal(
            @ToolArg(description = "Pipeline ID to send the signal to") long pipelineId,
            @ToolArg(description = "Signal type, e.g. 'execute-snapshot', 'stop-snapshot', 'log', 'pause', 'resume'") String type,
            @ToolArg(description = "Signal data as JSON string, e.g. '{\"data-collections\": [\"public.customers\"]}'") String data) {

        var request = new SignalRequest("mcp-signal-" + System.currentTimeMillis(), type, data, null);
        platformService.sendSignal(pipelineId, request);
        return "Signal '" + type + "' sent to pipeline " + pipelineId + " successfully.";
    }

    private static String formatPipeline(PipelineResponse p) {
        var sb = new StringBuilder();
        sb.append("Pipeline: ").append(p.name()).append(" (ID: ").append(p.id()).append(")\n");
        if (p.description() != null) {
            sb.append("Description: ").append(p.description()).append("\n");
        }
        if (p.source() != null) {
            sb.append("Source: ").append(p.source().name())
                    .append(" (ID: ").append(p.source().id()).append(")\n");
        }
        if (p.destination() != null) {
            sb.append("Destination: ").append(p.destination().name())
                    .append(" (ID: ").append(p.destination().id()).append(")\n");
        }
        if (p.transforms() != null && !p.transforms().isEmpty()) {
            sb.append("Transforms: ");
            sb.append(p.transforms().stream()
                    .map(t -> t.name() + " (ID: " + t.id() + ")")
                    .collect(Collectors.joining(", ")));
            sb.append("\n");
        }
        if (p.logLevel() != null) {
            sb.append("Log Level: ").append(p.logLevel()).append("\n");
        }
        return sb.toString();
    }
}
