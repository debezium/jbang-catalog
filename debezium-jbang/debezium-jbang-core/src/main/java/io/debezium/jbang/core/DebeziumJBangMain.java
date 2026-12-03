/*
 * Copyright Debezium Authors.
 *
 * Licensed under the Apache Software License version 2.0, available at http://www.apache.org/licenses/LICENSE-2.0
 */
package io.debezium.jbang.core;

import java.util.concurrent.Callable;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import io.debezium.jbang.configuration.Configuration;
import io.debezium.jbang.configuration.ConfigurationManager;
import io.debezium.jbang.core.auth.CredentialStore;
import io.debezium.jbang.core.commands.SwitchCommand;
import io.debezium.jbang.core.commands.auth.AuthCommand;
import io.debezium.jbang.core.commands.auth.AuthLogin;
import io.debezium.jbang.core.commands.auth.AuthLogout;
import io.debezium.jbang.core.commands.auth.AuthStatus;
import io.debezium.jbang.core.commands.build.BuildCommand;
import io.debezium.jbang.core.commands.build.PushCommand;
import io.debezium.jbang.core.commands.catalog.CatalogCommand;
import io.debezium.jbang.core.commands.catalog.CatalogGet;
import io.debezium.jbang.core.commands.catalog.CatalogList;
import io.debezium.jbang.core.commands.config.ConfigCommand;
import io.debezium.jbang.core.commands.config.ConfigGet;
import io.debezium.jbang.core.commands.config.ConfigSet;
import io.debezium.jbang.core.commands.connection.ConnectionCollections;
import io.debezium.jbang.core.commands.connection.ConnectionCommand;
import io.debezium.jbang.core.commands.connection.ConnectionCreate;
import io.debezium.jbang.core.commands.connection.ConnectionDelete;
import io.debezium.jbang.core.commands.connection.ConnectionGet;
import io.debezium.jbang.core.commands.connection.ConnectionList;
import io.debezium.jbang.core.commands.connection.ConnectionSchemas;
import io.debezium.jbang.core.commands.connection.ConnectionUpdate;
import io.debezium.jbang.core.commands.connection.ConnectionValidate;
import io.debezium.jbang.core.commands.destination.DestinationCommand;
import io.debezium.jbang.core.commands.destination.DestinationCreate;
import io.debezium.jbang.core.commands.destination.DestinationDelete;
import io.debezium.jbang.core.commands.destination.DestinationGet;
import io.debezium.jbang.core.commands.destination.DestinationList;
import io.debezium.jbang.core.commands.destination.DestinationUpdate;
import io.debezium.jbang.core.commands.init.InitCommand;
import io.debezium.jbang.core.commands.pipeline.PipelineCommand;
import io.debezium.jbang.core.commands.pipeline.PipelineCreate;
import io.debezium.jbang.core.commands.pipeline.PipelineDelete;
import io.debezium.jbang.core.commands.pipeline.PipelineGet;
import io.debezium.jbang.core.commands.pipeline.PipelineList;
import io.debezium.jbang.core.commands.pipeline.PipelineLogs;
import io.debezium.jbang.core.commands.pipeline.PipelineSignal;
import io.debezium.jbang.core.commands.pipeline.PipelineUpdate;
import io.debezium.jbang.core.commands.source.SourceCommand;
import io.debezium.jbang.core.commands.source.SourceCreate;
import io.debezium.jbang.core.commands.source.SourceDelete;
import io.debezium.jbang.core.commands.source.SourceGet;
import io.debezium.jbang.core.commands.source.SourceList;
import io.debezium.jbang.core.commands.source.SourceUpdate;
import io.debezium.jbang.core.commands.source.SourceVerifySignals;
import io.debezium.jbang.core.commands.transform.TransformCommand;
import io.debezium.jbang.core.commands.transform.TransformCreate;
import io.debezium.jbang.core.commands.transform.TransformDelete;
import io.debezium.jbang.core.commands.transform.TransformGet;
import io.debezium.jbang.core.commands.transform.TransformList;
import io.debezium.jbang.core.commands.transform.TransformUpdate;
import io.debezium.jbang.core.commands.validate.ValidateCommand;
import io.debezium.jbang.core.commands.version.DebeziumVersionProvider;
import io.debezium.jbang.core.commands.version.VersionCommand;
import io.debezium.jbang.core.common.Printer;
import io.quarkiverse.oras.runtime.OrasRegistry;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;

import land.oras.Registry;
import picocli.AutoComplete;
import picocli.CommandLine;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

@QuarkusMain
@CommandLine.Command(name = "debezium", description = "Debezium CLI", mixinStandardHelpOptions = true)
public class DebeziumJBangMain implements Callable<Integer>, QuarkusApplication {

    private static CommandLine commandLine;

    @Inject
    CommandLine.IFactory factory;

    @OrasRegistry("default")
    Instance<Registry> registry;

    @Inject
    ObjectMapper jsonMapper;

    private Printer out = new Printer.SystemOutPrinter();

    private final YAMLMapper yamlMapper = new YAMLMapper();

    private final ConfigurationManager configurationManager = new ConfigurationManager(yamlMapper,
            message -> out.println(message));

    public int run(String... args) {
        try {
            long pid = ProcessHandle.current().pid();
            System.setProperty("pid", Long.toString(pid));
        }
        catch (Exception e) {
            // ignore
        }
        loadConfiguration();

        commandLine = new CommandLine(this, factory)
                .addSubcommand("version", new CommandLine(new VersionCommand(this)))
                .addSubcommand("switch", new CommandLine(new SwitchCommand(this)))
                .addSubcommand("config", new CommandLine(new ConfigCommand(this))
                        .addSubcommand("get", new CommandLine(new ConfigGet(this)))
                        .addSubcommand("set", new CommandLine(new ConfigSet(this))))
                .addSubcommand("auth", new CommandLine(new AuthCommand(this))
                        .addSubcommand("login", new CommandLine(new AuthLogin(this)))
                        .addSubcommand("status", new CommandLine(new AuthStatus(this)))
                        .addSubcommand("logout", new CommandLine(new AuthLogout(this))))
                .addSubcommand("pipeline", new CommandLine(new PipelineCommand(this))
                        .addSubcommand("list", new CommandLine(new PipelineList(this)))
                        .addSubcommand("get", new CommandLine(new PipelineGet(this)))
                        .addSubcommand("create", new CommandLine(new PipelineCreate(this)))
                        .addSubcommand("update", new CommandLine(new PipelineUpdate(this)))
                        .addSubcommand("delete", new CommandLine(new PipelineDelete(this)))
                        .addSubcommand("logs", new CommandLine(new PipelineLogs(this)))
                        .addSubcommand("signal", new CommandLine(new PipelineSignal(this))))
                .addSubcommand("source", new CommandLine(new SourceCommand(this))
                        .addSubcommand("list", new CommandLine(new SourceList(this)))
                        .addSubcommand("get", new CommandLine(new SourceGet(this)))
                        .addSubcommand("create", new CommandLine(new SourceCreate(this)))
                        .addSubcommand("update", new CommandLine(new SourceUpdate(this)))
                        .addSubcommand("delete", new CommandLine(new SourceDelete(this)))
                        .addSubcommand("verify-signals", new CommandLine(new SourceVerifySignals(this))))
                .addSubcommand("destination", new CommandLine(new DestinationCommand(this))
                        .addSubcommand("list", new CommandLine(new DestinationList(this)))
                        .addSubcommand("get", new CommandLine(new DestinationGet(this)))
                        .addSubcommand("create", new CommandLine(new DestinationCreate(this)))
                        .addSubcommand("update", new CommandLine(new DestinationUpdate(this)))
                        .addSubcommand("delete", new CommandLine(new DestinationDelete(this))))
                .addSubcommand("connection", new CommandLine(new ConnectionCommand(this))
                        .addSubcommand("list", new CommandLine(new ConnectionList(this)))
                        .addSubcommand("get", new CommandLine(new ConnectionGet(this)))
                        .addSubcommand("create", new CommandLine(new ConnectionCreate(this)))
                        .addSubcommand("update", new CommandLine(new ConnectionUpdate(this)))
                        .addSubcommand("delete", new CommandLine(new ConnectionDelete(this)))
                        .addSubcommand("validate", new CommandLine(new ConnectionValidate(this)))
                        .addSubcommand("schemas", new CommandLine(new ConnectionSchemas(this)))
                        .addSubcommand("collections", new CommandLine(new ConnectionCollections(this))))
                .addSubcommand("transform", new CommandLine(new TransformCommand(this))
                        .addSubcommand("list", new CommandLine(new TransformList(this)))
                        .addSubcommand("get", new CommandLine(new TransformGet(this)))
                        .addSubcommand("create", new CommandLine(new TransformCreate(this)))
                        .addSubcommand("update", new CommandLine(new TransformUpdate(this)))
                        .addSubcommand("delete", new CommandLine(new TransformDelete(this))))
                .addSubcommand("catalog", new CommandLine(new CatalogCommand(this))
                        .addSubcommand("list", new CommandLine(new CatalogList(this, registry.get())))
                        .addSubcommand("get", new CommandLine(new CatalogGet(this, registry.get()))))
                .addSubcommand("init", new CommandLine(new InitCommand(this)))
                .addSubcommand("validate", new CommandLine(new ValidateCommand(this, registry.get())))
                .addSubcommand("build", new CommandLine(new BuildCommand(this)))
                .addSubcommand("push", new CommandLine(new PushCommand(this)))
                .addSubcommand(new CommandLine(new AutoComplete.GenerateCompletion()));

        commandLine.getCommandSpec().versionProvider(new DebeziumVersionProvider());

        return commandLine.execute(args);
    }

    @Override
    public Integer call() {
        commandLine.execute("--help");
        return 0;
    }

    public Printer getOut() {
        return out;
    }

    public Configuration configuration() {
        return loadConfiguration();
    }

    private Configuration loadConfiguration() {
        Configuration configuration = configurationManager.load();
        CredentialStore.configure(configuration);
        return configuration;
    }

    public void save(Configuration configuration) {
        configurationManager.save(configuration);
    }

    public YAMLMapper getYamlMapper() {
        return yamlMapper;
    }

    public ObjectMapper getJsonMapper() {
        return jsonMapper;
    }
}
