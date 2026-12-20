/*
 * Copyright (C) 2011-2026 Flow Logix, Inc. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.flowlogix.util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.StringWriter;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import java.util.logging.ConsoleHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.LogRecord;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.experimental.Delegate;
import lombok.extern.slf4j.Slf4j;
import org.jboss.shrinkwrap.api.Archive;
import org.jboss.shrinkwrap.api.ArchivePath;
import org.jboss.shrinkwrap.api.Filter;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.container.ClassContainer;
import org.jboss.shrinkwrap.api.container.ResourceContainer;
import org.jboss.shrinkwrap.api.importer.ExplodedImporter;
import org.jboss.shrinkwrap.api.spec.EnterpriseArchive;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.jboss.shrinkwrap.api.spec.ResourceAdapterArchive;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.jboss.shrinkwrap.resolver.api.maven.Maven;
import org.jboss.shrinkwrap.resolver.api.maven.archive.importer.MavenImporter;
import org.jboss.shrinkwrap.resolver.impl.maven.MavenWorkingSessionContainer;
import org.omnifaces.util.Lazy;
import org.slf4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Node;

/**
 * modifies xml files inside the archive according to xpath and function.
 * <p>
 * <em>Examples:</em>
 * {@snippet class="com.flowlogix.demo.util.ShrinkWrapDemo" region="productionMode"}
 * {@snippet class="com.flowlogix.demo.util.ShrinkWrapDemo" region="persistence"}
 *
 * @author lprimak
 */
@Slf4j
@SuppressWarnings("checkstyle:MethodCount")
public class ShrinkWrapManipulator {
    @RequiredArgsConstructor
    public static class Action {
        private final String path;
        private final Consumer<Node> func;
        private final boolean optional;

        public Action(String path, Consumer<Node> func) {
            this(path, func, false);
        }
    }

    static final String DEFAULT_SSL_PROPERTY = "httpsPort";
    @SuppressWarnings("checkstyle:ConstantName")
    static final AtomicBoolean mavenWarningsRemoved = new AtomicBoolean();
    @SuppressWarnings("checkstyle:ConstantName")
    static final Supplier<Path> defaultPomFilePath = () -> Path.of("pom.xml");

    final Lazy<DocumentBuilder> builder = new Lazy<>(this::createDocumentBuilder);
    final Lazy<Transformer> transformer = new Lazy<>(this::createTransformer);

    /**
     * Creates ShrinkWrap (Arquillian) archive from the existing {@code pom.xml},
     * with the archive type automatically determined by the POM's {@code <packaging>}:
     * {@code war} - {@link WebArchive}, {@code jar} and {@code ejb} - {@link JavaArchive},
     * {@code ear} - {@link EnterpriseArchive}, {@code rar} - {@link ResourceAdapterArchive}.
     * The return type is inferred from the caller, a mismatch results in {@link ClassCastException}.
     *
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     * @throws IllegalStateException if the packaging is not supported
     */
    public static <TT extends Archive<TT>> TT createDeployment() {
        return createDeployment(name -> name, defaultPomFilePath.get());
    }

    /**
     * Same as {@link #createDeployment()}, with the specified name transformer.
     *
     * @param nameTransformer transforms the UUID to a more suitable name
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     * @throws IllegalStateException if the packaging is not supported
     */
    public static <TT extends Archive<TT>> TT createDeployment(UnaryOperator<String> nameTransformer) {
        return createDeployment(nameTransformer, defaultPomFilePath.get());
    }

    /**
     * Same as {@link #createDeployment()}, with the specified name transformer and POM file.
     *
     * @param nameTransformer transforms the UUID to a more suitable name
     * @param pomFilePath Path to the Maven POM file
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     * @throws IllegalStateException if the packaging is not supported
     */
    public static <TT extends Archive<TT>> TT createDeployment(UnaryOperator<String> nameTransformer,
                                                               Path pomFilePath) {
        Class<TT> archiveType = inferArchiveType(pomFilePath);
        return createDeployment(archiveType, nameTransformer, pomFilePath);
    }

    /**
     * Same as {@link #createDeployment()}, with the specified archive name and POM file.
     *
     * @param archiveName Name of the archive
     * @param pomFilePath Path to the Maven POM file
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     * @throws IllegalStateException if the packaging is not supported
     */
    public static <TT extends Archive<TT>> TT createDeployment(@NonNull String archiveName, Path pomFilePath) {
        Class<TT> archiveType = inferArchiveType(pomFilePath);
        return createDeployment(archiveType, archiveName, pomFilePath);
    }

    /**
     * Determines the archive type from the packaging of the Maven POM file.
     *
     * @param pomFilePath Path to the Maven POM file
     * @return archive type
     * @throws IllegalStateException if the packaging is not supported
     */
    public static Class<? extends Archive<?>> detectArchiveType(Path pomFilePath) {
        removeMavenWarningsFromLogging();
        MavenWorkingSessionContainer container = getMavenSessionContainer(pomFilePath);
        var packaging = container.getMavenWorkingSession().getParsedPomFile().getPackagingType();
        return archiveType(packaging.getId());
    }

    public static Class<? extends Archive<?>> archiveType(String packaging) {
        return switch (packaging) {
            case "war" -> WebArchive.class;
            case "jar", "ejb" -> JavaArchive.class;
            case "ear" -> EnterpriseArchive.class;
            case "rar" -> ResourceAdapterArchive.class;
            default -> throw new IllegalStateException(String.format(
                    "Cannot create deployment: unsupported packaging '%s'", packaging));
        };
    }

    static MavenWorkingSessionContainer getMavenSessionContainer(Path pomFilePath) {
        if (!(Maven.configureResolver().loadPomFromFile(pomFilePath.toFile())
                instanceof MavenWorkingSessionContainer container)) {
            throw new IllegalStateException("Unsupported Maven resolver implementation");
        }
        return container;
    }

    @SuppressWarnings("unchecked")
    private static <TT extends Archive<TT>> Class<TT> inferArchiveType(Path pomFilePath) {
        return (Class<TT>) detectArchiveType(pomFilePath);
    }

    /**
     * Simple method to create ShrinkWrap (Arquillian) archive from existing maven POM file.
     *
     * @param archiveType Archive type to create
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT createDeployment(Class<TT> archiveType) {
        return createDeployment(archiveType, name -> name);
    }

    /**
     * Simple method to create ShrinkWrap (Arquillian) archive from existing maven POM file.
     *
     * @param archiveType Archive type to create
     * @param pomFilePath Path to the Maven POM file
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT createDeployment(Class<TT> archiveType, Path pomFilePath) {
        return createDeployment(archiveType, name -> name, pomFilePath);
    }

    /**
     * Simple method to create ShrinkWrap (Arquillian) archive from existing maven POM file.
     *
     * @param archiveType Archive type to create
     * @param nameTransformer transforms the UUID to a more suitable name
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>>
    TT createDeployment(Class<TT> archiveType, UnaryOperator<String> nameTransformer) {
        return createDeployment(archiveType, nameTransformer, defaultPomFilePath.get());
    }

    /**
     * Simple method to create ShrinkWrap (Arquillian) archive from existing maven POM file.
     *
     * @param archiveType Archive type to create
     * @param nameTransformer transforms the UUID to a more suitable name
     * @param pomFilePath Path to the Maven POM file
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>>
    TT createDeployment(Class<TT> archiveType, UnaryOperator<String> nameTransformer, Path pomFilePath) {
        char firstLetter = archiveType.getSimpleName().toLowerCase().charAt(0);
        return createDeployment(archiveType, String.format("s%s.%car",
                nameTransformer.apply(UUID.randomUUID().toString()), firstLetter), pomFilePath);
    }

    /**
     * Simple method to create ShrinkWrap (Arquillian) archive from existing maven POM file.
     *
     * @param archiveType Archive type to create
     * @param archiveName Name of the archive
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT createDeployment(Class<TT> archiveType, @NonNull String archiveName) {
        return createDeployment(archiveType, archiveName, defaultPomFilePath.get());
    }

    /**
     * Simple method to create ShrinkWrap (Arquillian) archive from existing maven POM file.
     *
     * @param archiveType Archive type to create
     * @param archiveName Name of the archive
     * @param pomFilePath Path to the Maven POM file
     * @return new archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT createDeployment(Class<TT> archiveType, @NonNull String archiveName,
                                                               Path pomFilePath) {
        removeMavenWarningsFromLogging();
        return packageTestRequirements(ShrinkWrap.create(MavenImporter.class, archiveName)
                .loadPomFromFile(pomFilePath.toFile()).importBuildOutput()
                .as(archiveType));
    }

    /**
     * Adds compiled test classes using the default POM location, excluding client-only tests.
     * Test resources and additional test dependencies are not imported.
     *
     * @param archive archive to modify
     * @param <TT> ShrinkWrap archive type
     * @return the same archive
     */
    public static <TT extends Archive<?>> TT addTestClasses(TT archive) {
        return addTestClasses(archive, defaultPomFilePath.get());
    }

    /**
     * Adds compiled test classes from the POM's configured test-output directory.
     * Classes with class-level {@code @RunAsClient}, their subclasses and nested classes are excluded.
     * Method-level {@code @RunAsClient} does not exclude the declaring class.
     * Classes are loaded through the context classloader without static initialization;
     * class-loading failures propagate to the caller.
     * EARs receive a library JAR; other supported archives use their resource location.
     * Test resources and additional test dependencies are not imported.
     *
     * @param archive archive to modify
     * @param pomFilePath Path to the Maven POM file
     * @param <TT> ShrinkWrap archive type
     * @return the same archive
     */
    public static <TT extends Archive<?>> TT addTestClasses(TT archive, Path pomFilePath) {
        var testOutput = getMavenSessionContainer(pomFilePath)
                .getMavenWorkingSession().getParsedPomFile().getTestOutputDirectory();
        var testClasses = ShrinkWrap.create(ExplodedImporter.class).importDirectory(testOutput).as(JavaArchive.class);
        var classLoader = Thread.currentThread().getContextClassLoader();
        Filter<ArchivePath> classesOnly = path -> isInContainerTestClass(path, classLoader);
        if (archive instanceof EnterpriseArchive enterpriseArchive) {
            enterpriseArchive.addAsLibrary(ShrinkWrap.create(JavaArchive.class).merge(testClasses, classesOnly));
        } else if (archive instanceof ResourceContainer<?> resources) {
            testClasses.getContent(classesOnly).forEach((path, node) -> resources.addAsResource(node.getAsset(), path));
        } else {
            throw new IllegalStateException("Cannot add test classes to archive " + archive.getName());
        }
        return archive;
    }

    static boolean isInContainerTestClass(ArchivePath path, ClassLoader classLoader) {
        return Stream.of(path.get()).filter(name -> name.endsWith(".class"))
                .map(name -> name.replaceFirst("^/", "").replaceFirst("\\.class$", "").replace('/', '.'))
                .map(name -> loadTestClass(name, classLoader)).anyMatch(type ->
                        Stream.<Class<?>>iterate(type, Objects::nonNull, Class::getEnclosingClass)
                                .noneMatch(enclosing -> enclosing.isAnnotationPresent(RunAsClient.class)));
    }

    @SneakyThrows(ClassNotFoundException.class)
    static Class<?> loadTestClass(String name, ClassLoader classLoader) {
        return Class.forName(name, false, classLoader);
    }

    /**
     * Logs the contents of the archive to the consumer.
     *
     * @param archive to log
     * @param consumer to log the contents
     * @return the same archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT logArchiveContents(TT archive, Consumer<String> consumer) {
        consumer.accept(archive.toString(true));
        return archive;
    }

    /**
     * Adds payara-web.xml to the archive with the specified class delegation.
     *
     * @param archive to modify
     * @param delegate whether to delegate or not
     * @return the same archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT payaraClassDelegation(TT archive, boolean delegate) {
        if (archive instanceof WebArchive webArchive) {
            webArchive.addAsWebInfResource(
                    new StringAsset("<payara-web-app><class-loader delegate=\"%s\"/></payara-web-app>"
                            .formatted(delegate)), "payara-web.xml");
        } else {
            getLogger().warn("Cannot add payara-web.xml to non-WebArchive");
        }
        return archive;
    }

    /**
     * Adds SLF4J to the archive.
     *
     * @param archive to modify
     * @return the same archive
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT packageSlf4j(TT archive) {
        payaraClassDelegation(archive, false);
        if (archive instanceof WebArchive webArchive) {
            String slf4jServiceProvider = "services/org.slf4j.spi.SLF4JServiceProvider";
            webArchive.addPackages(true, Logger.class.getPackage())
                    .addAsWebInfResource(String.format("META-INF/%s", slf4jServiceProvider),
                            String.format("classes/META-INF/%s", slf4jServiceProvider));
        } else {
            getLogger().warn("Cannot add SLF4J to non-WebArchive");
        }
        return archive;
    }

    /**
     * Adds test requirements to the deployment,
     * Currently adds AppServerLifecycleExtension and org.assertj packages.

     * @param deployment to modify
     * @return the same deployment
     * @param <TT> ShrinkWrap archive type
     */
    public static <TT extends Archive<TT>> TT packageTestRequirements(TT deployment) {
        if (deployment instanceof ClassContainer<?> containerDeployment) {
            optionalDeploymentOp(() -> containerDeployment
                    .addClass("com.flowlogix.testcontainers.AppServerLifecycleExtension"));
            optionalDeploymentOp(() -> containerDeployment
                    .addClass("com.flowlogix.test.AppServerLifecycle"));
            optionalDeploymentOp(() -> containerDeployment
                    .addClass("com.flowlogix.testcontainers.PayaraServerLifecycleExtension"));
            optionalDeploymentOp(() -> containerDeployment
                    .addClass("com.flowlogix.test.PayaraServerLifecycle"));
            containerDeployment.addPackages(true, "org.assertj");
        }
        return deployment;
    }

    /**
     * modifies web.xml according to xpath and method.
     *
     * @param archive to modify
     * @param actions list of actions to perform
     */
    public WebArchive webXmlXPath(WebArchive archive, List<Action> actions) {
        var asset = "WEB-INF/web.xml";
        archive.setWebXML(new StringAsset(manipulateXml(archive, actions, asset)));
        return archive;
    }

    /**
     * modifies persistence.xml according to xpath and method.
     *
     * @param archive to modify
     * @param actions list of actions to perform
     */
    @SuppressWarnings("unchecked")
    public <TT extends Archive<TT>> Archive<TT> persistenceXmlXPath(Archive<TT> archive, List<Action> actions) {
        var asset = "META-INF/persistence.xml";
        ((ResourceContainer<TT>) archive).addAsResource(new StringAsset(manipulateXml(archive, actions,
                "WEB-INF/classes/" + asset)), asset);
        return archive;
    }

    /**
     * Transform http to https URL using {@code sslPort} system property,
     * and default port 8181 if system property is not defined.
     *
     * @param httpUrl http URL
     * @return https URL
     */
    @SuppressWarnings("MagicNumber")
    public static URL toHttpsURL(URL httpUrl) {
        return toHttpsURL(httpUrl, DEFAULT_SSL_PROPERTY, -1);
    }

    /**
     * Transform http to https URL using the specified system property and default port,
     * if the system property is not defined.
     *
     * @param httpUrl http URL
     * @param sslPortPropertyName Name of the system property for the SSL port
     * @param defaultPort Default port to use if the system property is not defined
     * @return https URL
     */
    @SneakyThrows({URISyntaxException.class, MalformedURLException.class})
    public static URL toHttpsURL(URL httpUrl, String sslPortPropertyName, int defaultPort) {
        if (httpUrl.getProtocol().endsWith("s")) {
            return httpUrl;
        }
        int sslPort = Integer.getInteger(sslPortPropertyName, defaultPort);
        // try the backup system property
        if (sslPort == defaultPort) {
            sslPort = Integer.getInteger("sslPort", defaultPort);
        }
        return new URI(httpUrl.getProtocol() + "s", null, httpUrl.getHost(), sslPort,
                httpUrl.getPath(), null, null).toURL();
    }

    /**
     * Constructs XPath for web.xml context param.
     *
     * @param paramName context param name
     * @return XPath for web.xml context param
     */
    public static String getContextParamValue(String paramName) {
        return String.format("//web-app/context-param[param-name = '%s']/param-value", paramName);
    }

    /**
     * Parse XML file from the archive, perform actions to modify the file,
     * and return a string representing the modified XML file.

     * @param archive to retrieve the XML file from
     * @param actions to perform on the XML file
     * @param xmlFileName XML file name to retrieve from the archive
     * @return string representation of the modified XML file
     */
    @SneakyThrows
    public <TT extends Archive<TT>> String manipulateXml(Archive<TT> archive, List<Action> actions, String xmlFileName) {
        Document xmlDocument;
        try (InputStream strm = archive.get(xmlFileName).getAsset().openStream()) {
            xmlDocument = builder.get().parse(strm);
        }
        var xpath = XPathFactory.newInstance().newXPath();
        for (Action action : actions) {
            var expr = xpath.compile(action.path);
            Node node = (Node) expr.evaluate(xmlDocument, XPathConstants.NODE);
            runActionOnNode(action, node);
        }
        StringWriter writer = new StringWriter();
        transformer.get().transform(new DOMSource(xmlDocument), new StreamResult(writer));
        return writer.getBuffer().toString();
    }

    static void runActionOnNode(Action action, Node node) {
        if (node == null && action.optional) {
            log.debug("Optional path {} ignored", action.path);
        } else {
            action.func.accept(node);
        }
    }

    static Logger getLogger() {
        return log;
    }

    @SneakyThrows(ParserConfigurationException.class)
    private DocumentBuilder createDocumentBuilder() {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder();
    }

    @SneakyThrows(TransformerConfigurationException.class)
    private Transformer createTransformer() {
        return TransformerFactory.newInstance().newTransformer();
    }

    private static void optionalDeploymentOp(Runnable operator) {
        try {
            operator.run();
        } catch (Throwable e) {
            log.debug("Could not add optional class to deployment", e);
        }
    }

    @SneakyThrows(IOException.class)
    static void removeMavenWarningsFromLogging() {
        if (!mavenWarningsRemoved.get() && !Boolean.getBoolean("com.flowlogix.maven.resolver.warn")) {
            mavenWarningsRemoved.set(true);
            LogManager.getLogManager().updateConfiguration(
                    // first one is the maven rc-3 and later
                    // second one is the pre-rc-3 logger
                    // third one is the "cached from a remote repository ID that is unavailable" INFO message
                    // fourth one is Open Liberty looking for servlets in test classes that it cannot load
                    new ByteArrayInputStream("""
                            org.apache.maven.impl.resolver.DefaultArtifactDescriptorReader.level=SEVERE
                            org.apache.maven.internal.impl.resolver.DefaultArtifactDescriptorReader.level=SEVERE
                            org.eclipse.aether.internal.impl.DefaultArtifactResolver.level=WARNING
                            io.openliberty.arquillian.managed.WLPManagedContainer.level=SEVERE
                            """.getBytes()),
                    key -> (oldValue, newValue) -> newValue != null ? newValue : oldValue);
            redirectConsoleLoggingToStdout();
        }
    }

    /**
     * JUL {@link ConsoleHandler} always writes to {@code System.err}, which Maven reports as errors.
     * Replace root console handlers with handlers that write records below {@link Level#WARNING}
     * to {@code System.out}, while {@code WARNING} and {@code SEVERE} still go to {@code System.err}.
     */
    private static void redirectConsoleLoggingToStdout() {
        var rootLogger = java.util.logging.Logger.getLogger("");
        for (Handler handler : rootLogger.getHandlers()) {
            if (handler instanceof ConsoleHandler) {
                rootLogger.removeHandler(handler);
                rootLogger.addHandler(new ConsoleStreamHandler(handler,
                        level -> level.intValue() >= Level.WARNING.intValue()
                                ? System.err : System.out));
            }
        }
    }

    /**
     * Level, filter and formatter come from the original console handler via {@link Delegate}.
     */
    @RequiredArgsConstructor
    private static final class ConsoleStreamHandler extends Handler {
        @Delegate
        private final Handler consoleHandler;
        private final Function<Level, PrintStream> streamSelector;

        @Override
        public void publish(LogRecord logRecord) {
            if (isLoggable(logRecord)) {
                var stream = streamSelector.apply(logRecord.getLevel());
                stream.print(getFormatter().format(logRecord));
                stream.flush();
            }
        }

        @Override
        public void flush() {
            System.out.flush();
            System.err.flush();
        }

        @Override
        public void close() {
            // do not close System.out / System.err
            flush();
        }
    }

    static void resetMavenWarningsRemovalFlag() {
        mavenWarningsRemoved.set(false);
    }
}
