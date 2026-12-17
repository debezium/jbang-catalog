/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.mcp;

import java.net.URI;

import io.debezium.jbang.configuration.Configuration;
import io.debezium.jbang.core.platform.catalog.service.CatalogService;
import io.debezium.jbang.core.platform.catalog.service.HttpCatalogService;
import io.debezium.jbang.core.platform.connection.service.ConnectionService;
import io.debezium.jbang.core.platform.connection.service.HttpConnectionService;
import io.debezium.jbang.core.platform.destination.service.DestinationService;
import io.debezium.jbang.core.platform.destination.service.HttpDestinationService;
import io.debezium.jbang.core.platform.pipeline.service.HttpPlatformService;
import io.debezium.jbang.core.platform.pipeline.service.PlatformService;
import io.debezium.jbang.core.platform.source.service.HttpSourceService;
import io.debezium.jbang.core.platform.source.service.SourceService;
import io.debezium.jbang.core.platform.transform.service.HttpTransformService;
import io.debezium.jbang.core.platform.transform.service.TransformService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class PlatformServiceProducer {

    @ConfigProperty(name = "debezium.platform.url", defaultValue = Configuration.DEFAULT_PLATFORM_URL)
    String platformUrl;

    private URI platformUri() {
        return URI.create(platformUrl);
    }

    @Produces
    @ApplicationScoped
    PlatformService platformService() {
        return new HttpPlatformService(platformUri());
    }

    @Produces
    @ApplicationScoped
    SourceService sourceService() {
        return new HttpSourceService(platformUri());
    }

    @Produces
    @ApplicationScoped
    DestinationService destinationService() {
        return new HttpDestinationService(platformUri());
    }

    @Produces
    @ApplicationScoped
    ConnectionService connectionService() {
        return new HttpConnectionService(platformUri());
    }

    @Produces
    @ApplicationScoped
    TransformService transformService() {
        return new HttpTransformService(platformUri());
    }

    @Produces
    @ApplicationScoped
    CatalogService catalogService() {
        return new HttpCatalogService(platformUri());
    }
}
