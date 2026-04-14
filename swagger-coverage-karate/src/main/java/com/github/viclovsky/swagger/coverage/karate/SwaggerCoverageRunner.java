package com.github.viclovsky.swagger.coverage.karate;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import com.github.viclovsky.swagger.coverage.SwaggerCoverageConstants;
import com.github.viclovsky.swagger.coverage.core.generator.Generator;
import com.intuit.karate.Results;
import com.intuit.karate.Runner;
import com.intuit.karate.core.MockServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Swagger Coverage runner for Karate v2.
 * Uses delegation around Runner.Builder (Runner is final in Karate v2).
 */
public class SwaggerCoverageRunner {

    private static final Logger logger = LoggerFactory.getLogger(SwaggerCoverageRunner.class);

    private static MockServer mockServer;

    private static int startProxy(boolean oas3, String workingDir) {
        mockServer = MockServer
                .feature("classpath:httpProxy.feature")
                .arg("oas3", oas3)
                .arg("workingDir", workingDir)
                .http(0).build();
        return mockServer.getPort();
    }

    private static void stopProxy() {
        if (mockServer != null) {
            mockServer.stop();
        }
    }

    public static class SwaggerCoverageBuilder {

        private static final String SPECIFICATION_NAME = "swagger-specification";
        private static final String CONFIG_NAME = "swagger-coverage-config.json";

        private final Runner.Builder delegate;

        private boolean oas3;
        private URI specificationPath;
        private String configPath;
        private String coverageDir;
        private boolean backupCoverageOutput;

        private SwaggerCoverageBuilder(Runner.Builder delegate) {
            this.delegate = delegate;
        }

        // ---- Swagger Coverage specific methods ----

        public SwaggerCoverageBuilder swagger() {
            oas3 = false;
            return this;
        }

        public SwaggerCoverageBuilder oas3() {
            oas3 = true;
            return this;
        }

        public SwaggerCoverageBuilder swaggerSpec(URI path) {
            specificationPath = path;
            return this;
        }

        public SwaggerCoverageBuilder swaggerCoverageConfig(String configPath) {
            this.configPath = configPath;
            return this;
        }

        public SwaggerCoverageBuilder coverageDir(String coverageDir) {
            this.coverageDir = coverageDir;
            return this;
        }

        public SwaggerCoverageBuilder backupCoverageOutput(boolean value) {
            this.backupCoverageOutput = value;
            return this;
        }

        // ---- Delegated Karate Runner.Builder methods ----

        public SwaggerCoverageBuilder tags(String... tags) {
            delegate.tags(tags);
            return this;
        }

        public SwaggerCoverageBuilder tags(List<String> tags) {
            delegate.tags(tags);
            return this;
        }

        public SwaggerCoverageBuilder karateEnv(String env) {
            delegate.karateEnv(env);
            return this;
        }

        public SwaggerCoverageBuilder reportDir(String dir) {
            delegate.reportDir(dir);
            return this;
        }

        public SwaggerCoverageBuilder outputDir(String dir) {
            delegate.outputDir(dir);
            return this;
        }

        public SwaggerCoverageBuilder backupReportDir(boolean value) {
            delegate.backupReportDir(value);
            return this;
        }

        public SwaggerCoverageBuilder backupOutputDir(boolean value) {
            delegate.backupOutputDir(value);
            return this;
        }

        public SwaggerCoverageBuilder scenarioName(String name) {
            delegate.scenarioName(name);
            return this;
        }

        public SwaggerCoverageBuilder configDir(String dir) {
            delegate.configDir(dir);
            return this;
        }

        public SwaggerCoverageBuilder outputHtmlReport(boolean value) {
            delegate.outputHtmlReport(value);
            return this;
        }

        public SwaggerCoverageBuilder outputCucumberJson(boolean value) {
            delegate.outputCucumberJson(value);
            return this;
        }

        public SwaggerCoverageBuilder systemProperty(String name, String value) {
            delegate.systemProperty(name, value);
            return this;
        }

        // ---- Lifecycle ----

        public Results parallel(int threadCount) {
            prepareTests();
            Results results = delegate.parallel(threadCount);
            generateReport();
            stopProxy();
            return results;
        }

        private void prepareTests() {
            if (backupCoverageOutput) {
                backupCoverageOutput();
            }

            File outputDir = new File(coverageDir, SwaggerCoverageConstants.OUTPUT_DIRECTORY);
            if (outputDir.exists()) {
                try {
                    Files.walk(outputDir.toPath())
                            .sorted(Comparator.reverseOrder())
                            .map(Path::toFile)
                            .forEach(File::delete);
                } catch (IOException e) {
                    logger.warn("Failed to clean coverage output dir: {}", e.getMessage());
                }
            }

            int proxyPort = startProxy(oas3, coverageDir);
            delegate.systemProperty("proxy.port", String.valueOf(proxyPort));
            logger.info("Started proxy at port: {}", proxyPort);
        }

        private void backupCoverageOutput() {
            File file = new File(coverageDir, SwaggerCoverageConstants.OUTPUT_DIRECTORY);
            if (file.exists()) {
                File newDir = new File(coverageDir, SwaggerCoverageConstants.OUTPUT_DIRECTORY + "_" + System.currentTimeMillis());
                if (file.renameTo(newDir)) {
                    logger.info("backed up existing swagger-coverage-output dir to: {}", newDir);
                } else {
                    logger.warn("failed to backup existing swagger-coverage-output dir: {}", file);
                }
            }
        }

        private void generateReport() {
            if (coverageDir == null) coverageDir = "";

            Path inputPath = Paths.get(coverageDir, SwaggerCoverageConstants.OUTPUT_DIRECTORY);

            if (!inputPath.toFile().exists()) {
                try {
                    Files.createDirectory(inputPath);
                } catch (IOException e) {
                    logger.warn("Failed to create empty directory for coverage input: {}. Report could not be generated.", inputPath);
                    return;
                }
            }

            Generator generator = new Generator().setInputPath(inputPath);

            if (specificationPath != null) {
                generator.setSpecPath(specificationPath);
            } else {
                File specFile = Optional.of(Paths.get(coverageDir, SPECIFICATION_NAME + ".json").toFile())
                        .filter(File::exists)
                        .orElseGet(() -> Paths.get(coverageDir, SPECIFICATION_NAME + ".yaml").toFile());

                if (!specFile.exists()) {
                    throw new NoSuchElementException("Swagger specification file not found in: " + coverageDir);
                }
                generator.setSpecPath(specFile.toURI());
            }

            if (configPath != null) {
                generator.setConfigurationPath(Paths.get(configPath));
            } else {
                File configFile = Paths.get(coverageDir, CONFIG_NAME).toFile();
                if (configFile.exists()) {
                    generator.setConfigurationPath(configFile.toPath());
                }
            }

            generator.run();
        }
    }

    public static SwaggerCoverageBuilder path(String... paths) {
        return new SwaggerCoverageBuilder(Runner.path(paths));
    }

    public static SwaggerCoverageBuilder path(List<String> paths) {
        return new SwaggerCoverageBuilder(Runner.path(paths));
    }

    public static SwaggerCoverageBuilder builder() {
        return new SwaggerCoverageBuilder(Runner.builder());
    }
}
