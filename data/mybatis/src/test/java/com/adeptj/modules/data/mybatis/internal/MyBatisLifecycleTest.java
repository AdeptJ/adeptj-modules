/*
###############################################################################
#                                                                             #
#    Copyright 2016, AdeptJ (http://www.adeptj.com)                           #
#                                                                             #
#    Licensed under the Apache License, Version 2.0 (the "License");          #
#    you may not use this file except in compliance with the License.         #
#    You may obtain a copy of the License at                                  #
#                                                                             #
#        http://www.apache.org/licenses/LICENSE-2.0                           #
#                                                                             #
#    Unless required by applicable law or agreed to in writing, software      #
#    distributed under the License is distributed on an "AS IS" BASIS,        #
#    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. #
#    See the License for the specific language governing permissions and      #
#    limitations under the License.                                           #
#                                                                             #
###############################################################################
*/

package com.adeptj.modules.data.mybatis.internal;

import com.adeptj.modules.commons.jdbc.DataSourceService;
import com.adeptj.modules.data.mybatis.api.MyBatisInfoProvider;
import com.adeptj.modules.data.mybatis.api.MyBatisRepository;
import org.apache.ibatis.builder.xml.XMLConfigBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Reference;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.sql.DataSource;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link MyBatisLifecycle}, the DS component that builds the {@code SqlSessionFactory} and hands
 * it to every bound repository.
 *
 * <h2>Why no database is needed</h2>
 * The activation path can be exercised for real. {@code SqlSessionFactoryBuilder#build(Configuration)} only
 * stores the configuration, and a {@code DataSource} is required to <em>build</em> an {@code Environment}
 * but is never contacted until a connection is opened, so a Mockito mock is enough. Even
 * {@code repository.doInSession(...)} runs, because {@code JdbcTransaction} is lazy about connections.
 *
 * <h2>The two configuration branches</h2>
 * With {@code disable_xml_configuration=true} the lifecycle uses {@code new Configuration()}. Otherwise it
 * parses {@code META-INF/mybatis-config.xml} under the <em>provider's</em> class loader. This module ships
 * no such file, which keeps the failure branch easy to reach, and {@link XmlProvidingClassLoader} serves a
 * fixture under exactly that name so the success branch is reachable too.
 */
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("MyBatisLifecycle")
class MyBatisLifecycleTest {

    /** The resource the lifecycle looks for, copied from its private constant. */
    private static final String CONFIG_XML = "META-INF/mybatis-config.xml";

    /** The fixture, deliberately not on the {@code META-INF} path. */
    private static final String CONFIG_XML_FIXTURE = "/mybatis-config-fixture.xml";

    private static final String BIND_MESSAGE =
            "The repository instance must extend AbstractMyBatisRepository!";

    // -----------------------------------------------------------------------------------------------------------------
    // fixtures
    // -----------------------------------------------------------------------------------------------------------------

    private static DataSource dataSource() {
        return mock(DataSource.class);
    }

    private static DataSourceService dataSourceService(DataSource dataSource) {
        DataSourceService service = mock(DataSourceService.class);
        when(service.getDataSource()).thenReturn(dataSource);
        return service;
    }

    private static DataSourceService dataSourceService() {
        return dataSourceService(dataSource());
    }

    private static MyBatisInfoProvider provider(Class<?>... mappers) {
        return provider(new LinkedHashSet<>(List.of(mappers)));
    }

    private static MyBatisInfoProvider provider(Set<Class<?>> mappers) {
        MyBatisInfoProvider provider = mock(MyBatisInfoProvider.class);
        when(provider.getMappers()).thenReturn(mappers);
        return provider;
    }

    private static MyBatisConfig config(boolean disableXmlConfiguration, String environmentId) {
        MyBatisConfig config = mock(MyBatisConfig.class);
        when(config.disable_xml_configuration()).thenReturn(disableXmlConfiguration);
        when(config.environment_id()).thenReturn(environmentId);
        return config;
    }

    /** The metatype as an administrator would leave it: XML disabled, the default environment id. */
    private static MyBatisConfig config() {
        return config(true, MyBatisConfig.DEFAULT_ENV_ID);
    }

    private static MyBatisLifecycle lifecycle(MyBatisConfig config, MyBatisInfoProvider provider,
                                              DataSourceService dataSourceService) {
        return new MyBatisLifecycle(provider, dataSourceService, config);
    }

    /** Activates with the XML branch disabled and the given mappers. */
    private static MyBatisLifecycle activated(Class<?>... mappers) {
        return lifecycle(config(), provider(mappers), dataSourceService());
    }

    private static Configuration configurationOf(MyBatisLifecycle lifecycle) {
        return factoryOf(lifecycle).getConfiguration();
    }

    /** The DS descriptor bnd generated from the annotations; it is on the test classpath. */
    private static final String DS_DESCRIPTOR =
            "/OSGI-INF/com.adeptj.modules.data.mybatis.internal.MyBatisLifecycle.xml";

    private static Element descriptorRoot() {
        try (InputStream in = MyBatisLifecycleTest.class.getResourceAsStream(DS_DESCRIPTOR)) {
            assertNotNull(in, "the generated DS descriptor must be on the test classpath: " + DS_DESCRIPTOR);
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            // nothing in this document may reach out to the network
            builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            return builder.parse(in).getDocumentElement();
        } catch (Exception e) {
            throw new AssertionError("could not read " + DS_DESCRIPTOR, e);
        }
    }

    private static Element child(Element parent, String tagName) {
        NodeList matches = parent.getElementsByTagName(tagName);
        for (int i = 0; i < matches.getLength(); i++) {
            Node node = matches.item(i);
            if (node instanceof Element element && parent.equals(element.getParentNode())) {
                return element;
            }
        }
        throw new AssertionError("no <" + tagName + "> child of <" + parent.getTagName() + ">");
    }

    /** The {@code reference} element for the given service interface. */
    private static Element referenceTo(String interfaceName) {
        Element component = descriptorRoot();
        NodeList references = component.getElementsByTagName("reference");
        for (int i = 0; i < references.getLength(); i++) {
            Element element = (Element) references.item(i);
            if (interfaceName.equals(element.getAttribute("interface"))) {
                return element;
            }
        }
        throw new AssertionError("no reference to " + interfaceName + " in the DS descriptor");
    }

    private static Element propertyNamed(String name) {
        Element component = descriptorRoot();
        NodeList properties = component.getElementsByTagName("property");
        for (int i = 0; i < properties.getLength(); i++) {
            Element element = (Element) properties.item(i);
            if (name.equals(element.getAttribute("name"))) {
                return element;
            }
        }
        throw new AssertionError("no property named " + name + " in the DS descriptor");
    }

    /** Reads the private final session factory the constructor built. */
    private static SqlSessionFactory factoryOf(MyBatisLifecycle lifecycle) {
        try {
            Field field = MyBatisLifecycle.class.getDeclaredField("sessionFactory");
            field.setAccessible(true);
            return (SqlSessionFactory) field.get(lifecycle);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // activation
    // -----------------------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("activation with the XML configuration disabled")
    class Activation {

        @Test
        @DisplayName("a SqlSessionFactory is built, without any database being contacted")
        void buildsASqlSessionFactory() {
            SqlSessionFactory factory = factoryOf(activated());

            assertInstanceOf(DefaultSqlSessionFactory.class, factory);
        }

        @Test
        @DisplayName("the DataSource from DataSourceService is the one the Environment holds")
        void passesTheDataSourceThrough() {
            DataSource dataSource = dataSource();
            MyBatisLifecycle lifecycle = lifecycle(config(), provider(), dataSourceService(dataSource));

            assertSame(dataSource, configurationOf(lifecycle).getEnvironment().getDataSource());
        }

        @Test
        @DisplayName("the transaction factory is always JdbcTransactionFactory, whatever the configuration says")
        void usesJdbcTransactions() {
            assertInstanceOf(JdbcTransactionFactory.class,
                    configurationOf(activated()).getEnvironment().getTransactionFactory());
        }

        @ParameterizedTest(name = "environment_id ''{0}'' reaches the Environment")
        @CsvSource({"development", "production", "test", "''"})
        @DisplayName("environment_id becomes the Environment's id")
        void environmentIdIsUsed(String environmentId) {
            MyBatisLifecycle lifecycle = lifecycle(config(true, environmentId), provider(), dataSourceService());

            assertEquals(environmentId, configurationOf(lifecycle).getEnvironment().getId());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null environment_id is not checked by the component, MyBatis rejects it instead")
        void nullEnvironmentIdIsRejectedByMyBatis() {
            // Nothing in MyBatisLifecycle validates environment_id, so the failure surfaces from deep inside
            // MyBatis' Environment, unwrapped and unexplained, rather than as a configuration problem.
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> lifecycle(config(true, null), provider(), dataSourceService()));

            assertEquals("Parameter 'id' must not be null", thrown.getMessage());
        }

        @Test
        @DisplayName("the Configuration really is the minimal one, so no XML setting is in effect")
        void minimalDefaultsAreLeftAlone() {
            Configuration configuration = configurationOf(activated());

            assertFalse(configuration.isMapUnderscoreToCamelCase());
            assertTrue(configuration.isCacheEnabled(), "MyBatis' own default");
            assertNull(configuration.getDefaultStatementTimeout());
        }

        @Test
        @DisplayName("no mapper is known when the provider has none")
        void noMappersByDefault() {
            Configuration configuration = configurationOf(activated());

            assertFalse(configuration.hasMapper(UserMapper.class));
            assertTrue(configuration.getMapperRegistry().getMappers().isEmpty());
        }

        @Test
        @DisplayName("two activations produce two independent session factories and configurations")
        void activationsAreIndependent() {
            MyBatisLifecycle first = activated(UserMapper.class);
            MyBatisLifecycle second = activated(AuditMapper.class);

            assertNotSame(factoryOf(first), factoryOf(second));
            assertTrue(configurationOf(first).hasMapper(UserMapper.class));
            assertFalse(configurationOf(first).hasMapper(AuditMapper.class));
            assertTrue(configurationOf(second).hasMapper(AuditMapper.class));
        }

        @Test
        @DisplayName("a bound repository can open a real session without a connection being requested")
        void theFactoryOpensSessionsWithoutAConnection() throws SQLException {
            DataSource dataSource = dataSource();
            MyBatisLifecycle lifecycle = lifecycle(config(), provider(UserMapper.class),
                    dataSourceService(dataSource));
            TestRepository repository = new TestRepository();
            lifecycle.bindMyBatisRepository(repository);

            Boolean wiredToTheSameConfiguration = repository.doInSession(session ->
                    session.getConfiguration() == repository.exposedSessionFactory().getConfiguration());

            assertTrue(Boolean.TRUE.equals(wiredToTheSameConfiguration));
            // JdbcTransaction defers getConnection, so the session above never touched the DataSource
            verify(dataSource, never()).getConnection();
        }

        @Test
        @DisplayName("the session is closed again, and each call gets a fresh one")
        void theSessionIsClosed() {
            MyBatisLifecycle lifecycle = activated();
            TestRepository repository = new TestRepository();
            lifecycle.bindMyBatisRepository(repository);

            List<SqlSession> seen = new ArrayList<>();
            String first = repository.doInSession(session -> {
                seen.add(session);
                return "first";
            });
            String second = repository.doInSession(session -> {
                seen.add(session);
                return "second";
            });

            // the function's result is handed straight back
            assertEquals("first", first);
            assertEquals("second", second);
            assertEquals(2, seen.size());
            assertNotSame(seen.get(0), seen.get(1), "every call opens its own session");
            // and the repository's try-with-resources closed both of them: the executor underneath a
            // DefaultSqlSession reports itself closed once close() has run
            for (SqlSession session : seen) {
                assertTrue(executorOf(session).isClosed(), "the session was left open");
            }
        }

        /** Reaches the executor behind a {@code DefaultSqlSession}, which is where closure is recorded. */
        private org.apache.ibatis.executor.Executor executorOf(SqlSession session) {
            try {
                Field executor = session.getClass().getDeclaredField("executor");
                executor.setAccessible(true);
                return assertInstanceOf(org.apache.ibatis.executor.Executor.class, executor.get(session));
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // mappers
    // -----------------------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("mapper registration")
    class Mappers {

        @Test
        @DisplayName("every mapper the provider reports is registered with the Configuration")
        void registersEveryProvidedMapper() {
            Configuration configuration = configurationOf(activated(UserMapper.class, AuditMapper.class));

            assertTrue(configuration.hasMapper(UserMapper.class));
            assertTrue(configuration.hasMapper(AuditMapper.class));
            assertEquals(2, configuration.getMapperRegistry().getMappers().size());
        }

        @Test
        @DisplayName("a null mapper set is treated as no mappers at all")
        void nullMappersAreIgnored() {
            MyBatisInfoProvider provider = mock(MyBatisInfoProvider.class);
            when(provider.getMappers()).thenReturn(null);

            MyBatisLifecycle lifecycle = assertDoesNotThrow(
                    () -> lifecycle(config(), provider, dataSourceService()));

            assertTrue(configurationOf(lifecycle).getMapperRegistry().getMappers().isEmpty());
        }

        @Test
        @DisplayName("an empty mapper set is fine")
        void emptyMappersAreIgnored() {
            MyBatisLifecycle lifecycle = lifecycle(config(), provider(new LinkedHashSet<>()), dataSourceService());

            assertTrue(configurationOf(lifecycle).getMapperRegistry().getMappers().isEmpty());
        }

        @Test
        @DisplayName("a mapper reported twice is registered once, the guard skips the duplicate")
        void duplicateMappersAreSkipped() {
            // Without the hasMapper() guard the second addMapper would fail the whole component, so this is
            // the guard being load bearing. A real Set cannot produce duplicates; DuplicatedSet can.
            MyBatisInfoProvider provider = provider(new DuplicatedSet(UserMapper.class));

            MyBatisLifecycle lifecycle = assertDoesNotThrow(
                    () -> lifecycle(config(), provider, dataSourceService()));

            Configuration configuration = configurationOf(lifecycle);
            assertTrue(configuration.hasMapper(UserMapper.class));
            assertEquals(1, configuration.getMapperRegistry().getMappers().size());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a provided type that is not an interface is silently not registered")
        void nonInterfaceMappersAreSilentlyIgnored() {
            MyBatisLifecycle lifecycle = lifecycle(config(), provider(NotAMapperInterface.class),
                    dataSourceService());

            Configuration configuration = configurationOf(lifecycle);

            // MyBatis' MapperRegistry only registers interfaces and says nothing about the rest, and the
            // lifecycle does not check either, so a typo in a provider is undetectable at activation.
            assertFalse(configuration.hasMapper(NotAMapperInterface.class));
            assertTrue(configuration.getMapperRegistry().getMappers().isEmpty());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a provider whose mappers are all unusable still activates happily")
        void aProviderWithOnlyBadEntriesStillActivates() {
            assertDoesNotThrow(() -> activated(NotAMapperInterface.class, Object.class, String.class));
        }

        @Test
        @DisplayName("mappers are registered even when the XML branch is taken, and the Environment survives too")
        void mappersAndEnvironmentCoexist() {
            MyBatisInfoProvider provider = ProviderFixtures.withOwnLoader(new LinkedHashSet<>(
                    List.of(UserMapper.class)));

            MyBatisLifecycle lifecycle = lifecycle(config(false, "prod"), provider, dataSourceService());

            Configuration configuration = configurationOf(lifecycle);
            assertTrue(configuration.hasMapper(UserMapper.class));
            assertEquals("prod", configuration.getEnvironment().getId());
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // the XML branch
    // -----------------------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("activation with the XML configuration enabled")
    class XmlConfiguration {

        @Test
        @DisplayName("the module ships no META-INF/mybatis-config.xml, which is what makes the next test work")
        void theResourceIsNotOnTheClasspath() {
            assertNull(MyBatisLifecycleTest.class.getClassLoader().getResource(CONFIG_XML));
            assertNull(ClassLoader.getSystemClassLoader().getResource(CONFIG_XML));
        }

        @Test
        @DisplayName("a missing config XML becomes a MyBatisBootstrapException wrapping the IOException")
        void missingResourceIsWrapped() {
            MyBatisBootstrapException thrown = assertThrows(MyBatisBootstrapException.class,
                    () -> lifecycle(config(false, MyBatisConfig.DEFAULT_ENV_ID), provider(), dataSourceService()));

            IOException cause = assertInstanceOf(IOException.class, thrown.getCause());
            assertTrue(cause.getMessage().contains(CONFIG_XML), cause.getMessage());
        }

        @Test
        @DisplayName("the lookup happens under the provider's own class loader, and the XML really is parsed")
        void usesTheProviderClassLoader() {
            XmlProvidingClassLoader loader = new XmlProvidingClassLoader();
            MyBatisInfoProvider provider = ProviderFixtures.withOwnLoader(loader, Set.of(UserMapper.class));

            // the precondition that makes this test mean anything
            assertSame(loader, provider.getClass().getClassLoader());
            assertTrue(provider.getClass() != FixtureMyBatisInfoProvider.class,
                    "the provider must be a redefinition, not the class from the test classpath");

            MyBatisLifecycle lifecycle = lifecycle(config(false, "development"), provider, dataSourceService());

            assertEquals(1, loader.lookupCount);
            assertSame(loader, loader.contextClassLoaderDuringLookup,
                    "the provider's loader must have been the context loader while parsing");
            Configuration configuration = configurationOf(lifecycle);
            assertTrue(configuration.isMapUnderscoreToCamelCase(), "the fixture XML sets it to true");
            assertFalse(configuration.isCacheEnabled());
            assertEquals(Integer.valueOf(30), configuration.getDefaultStatementTimeout());
        }

        @Test
        @DisplayName("the context class loader is restored once the component is activated")
        void contextClassLoaderIsRestored() {
            ClassLoader before = Thread.currentThread().getContextClassLoader();
            MyBatisInfoProvider provider = ProviderFixtures.withOwnLoader(new XmlProvidingClassLoader(),
                    Set.of(UserMapper.class));

            lifecycle(config(false, "development"), provider, dataSourceService());

            assertSame(before, Thread.currentThread().getContextClassLoader());
        }

        @Test
        @DisplayName("the Environment from the XML is always replaced by the injected DataSource's")
        void theXmlEnvironmentIsAlwaysReplaced() {
            DataSource dataSource = dataSource();
            MyBatisInfoProvider provider = ProviderFixtures.withOwnLoader(new XmlProvidingClassLoader(),
                    Set.of());

            MyBatisLifecycle lifecycle = lifecycle(config(false, "development"), provider,
                    dataSourceService(dataSource));

            Environment environment = configurationOf(lifecycle).getEnvironment();
            // the lifecycle calls setEnvironment unconditionally after parsing, so anything an XML author
            // configured there, including a DataSource, is discarded
            assertEquals("development", environment.getId());
            assertSame(dataSource, environment.getDataSource());
        }

        @Test
        @DisplayName("SUSPECTED BUG: only IOException is wrapped, so a malformed document escapes unwrapped")
        void malformedXmlIsNotWrapped() {
            XmlProvidingClassLoader loader = new XmlProvidingClassLoader();
            loader.body = "<configuration><settings>";

            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> lifecycle(config(false, "development"),
                            ProviderFixtures.withOwnLoader(loader, Set.of()), dataSourceService()));

            assertFalse(MyBatisBootstrapException.class.isInstance(thrown),
                    "expected the parse failure to escape unwrapped, got " + thrown);
            assertTrue(thrown instanceof org.apache.ibatis.exceptions.PersistenceException
                            || thrown instanceof IllegalArgumentException,
                    "unexpected exception type " + thrown.getClass().getName() + ": " + thrown.getMessage());
        }

        @Test
        @DisplayName("the environment_id the lifecycle passes to XMLConfigBuilder is only consulted for environments")
        void environmentIdReachesTheParser() throws Exception {
            // checked against the very API the lifecycle uses: a document without an <environments> element
            // yields no Environment at all, which is why the lifecycle has to install its own.
            try (InputStream in = MyBatisLifecycleTest.class.getResourceAsStream(CONFIG_XML_FIXTURE)) {
                Configuration parsed = new XMLConfigBuilder(in, "anything").parse();

                assertNull(parsed.getEnvironment());
                assertTrue(parsed.isMapUnderscoreToCamelCase());
            }
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // binding
    // -----------------------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("#bindMyBatisRepository")
    class Binding {

        @Test
        @DisplayName("an AbstractMyBatisRepository is handed the session factory")
        void injectsTheSessionFactory() {
            MyBatisLifecycle lifecycle = activated(UserMapper.class);
            TestRepository repository = new TestRepository();

            lifecycle.bindMyBatisRepository(repository);

            assertSame(factoryOf(lifecycle), repository.exposedSessionFactory());
        }

        @Test
        @DisplayName("every bound repository shares one session factory")
        void oneFactoryForAll() {
            MyBatisLifecycle lifecycle = activated();
            TestRepository first = new TestRepository();
            TestRepository second = new TestRepository();

            lifecycle.bindMyBatisRepository(first);
            lifecycle.bindMyBatisRepository(second);

            assertSame(first.exposedSessionFactory(), second.exposedSessionFactory());
        }

        @Test
        @DisplayName("a repository that does not extend AbstractMyBatisRepository is refused by type")
        void refusesAForeignRepository() {
            MyBatisLifecycle lifecycle = activated();
            MyBatisRepository<User, Long> foreign = mockRepository();

            MyBatisRepositoryBindException thrown = assertThrows(MyBatisRepositoryBindException.class,
                    () -> lifecycle.bindMyBatisRepository(foreign));

            assertEquals(BIND_MESSAGE, thrown.getMessage());
            assertNull(thrown.getCause());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null repository is refused with the same misleading message")
        void refusesNull() {
            MyBatisLifecycle lifecycle = activated();

            MyBatisRepositoryBindException thrown = assertThrows(MyBatisRepositoryBindException.class,
                    () -> lifecycle.bindMyBatisRepository(null));

            // "must extend AbstractMyBatisRepository" is not what went wrong with null
            assertEquals(BIND_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("the repository is unusable before binding and usable after it")
        void bindIsWhatMakesTheRepositoryUsable() {
            TestRepository repository = new TestRepository();
            MyBatisLifecycle lifecycle = activated();

            IllegalStateException before = assertThrows(IllegalStateException.class,
                    repository::exposedSessionFactory);
            assertEquals("SqlSessionFactory is null!", before.getMessage());

            lifecycle.bindMyBatisRepository(repository);

            assertNotNull(repository.exposedSessionFactory());
        }

        @SuppressWarnings("unchecked")
        private MyBatisRepository<User, Long> mockRepository() {
            return mock(MyBatisRepository.class);
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // unbinding
    // -----------------------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("#unbindMyBatisRepository")
    class Unbinding {

        @Test
        @DisplayName("the session factory is taken back, and the repository then refuses to work")
        void takesTheFactoryBack() {
            MyBatisLifecycle lifecycle = activated();
            TestRepository repository = new TestRepository();
            lifecycle.bindMyBatisRepository(repository);

            lifecycle.unbindMyBatisRepository(repository);

            assertEquals("SqlSessionFactory is null!",
                    assertThrows(IllegalStateException.class, repository::exposedSessionFactory).getMessage());
        }

        @Test
        @DisplayName("unbinding twice is harmless")
        void twiceIsHarmless() {
            MyBatisLifecycle lifecycle = activated();
            TestRepository repository = new TestRepository();
            lifecycle.bindMyBatisRepository(repository);
            lifecycle.unbindMyBatisRepository(repository);

            assertDoesNotThrow(() -> lifecycle.unbindMyBatisRepository(repository));
        }

        @Test
        @DisplayName("a foreign repository is ignored instead of throwing, unlike bind")
        void ignoresAForeignRepository() {
            MyBatisLifecycle lifecycle = activated();

            assertDoesNotThrow(() -> lifecycle.unbindMyBatisRepository(mockRepository()));
        }

        @Test
        @DisplayName("SUSPECTED BUG: bind rejects null while unbind silently accepts it")
        void bindAndUnbindDisagreeAboutNull() {
            MyBatisLifecycle lifecycle = activated();

            assertThrows(MyBatisRepositoryBindException.class, () -> lifecycle.bindMyBatisRepository(null));
            assertDoesNotThrow(() -> lifecycle.unbindMyBatisRepository(null));
        }

        @Test
        @DisplayName("rebinding after an unbind hands out the same factory again")
        void rebindAfterUnbind() {
            MyBatisLifecycle lifecycle = activated();
            TestRepository repository = new TestRepository();

            lifecycle.bindMyBatisRepository(repository);
            lifecycle.unbindMyBatisRepository(repository);
            lifecycle.bindMyBatisRepository(repository);

            assertSame(factoryOf(lifecycle), repository.exposedSessionFactory());
        }

        @Test
        @DisplayName("unbinding one repository leaves the others alone")
        void unbindingOneLeavesTheOthers() {
            MyBatisLifecycle lifecycle = activated();
            TestRepository kept = new TestRepository();
            TestRepository dropped = new TestRepository();
            lifecycle.bindMyBatisRepository(kept);
            lifecycle.bindMyBatisRepository(dropped);

            lifecycle.unbindMyBatisRepository(dropped);

            assertNotNull(kept.exposedSessionFactory());
            assertThrows(IllegalStateException.class, dropped::exposedSessionFactory);
        }

        @SuppressWarnings("unchecked")
        private MyBatisRepository<User, Long> mockRepository() {
            return mock(MyBatisRepository.class);
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // the DS component contract
    // -----------------------------------------------------------------------------------------------------------------

    @Nested
    @DisplayName("the DS component contract")
    class ComponentContract {

        @Test
        @DisplayName("SUSPECTED LIMITATION: the DS annotations are CLASS retained, so reflection sees none of them")
        void annotationsAreNotRuntimeVisible() {
            // Reading @Component, @Activate or @Reference from the class is impossible: the OSGi annotation
            // types are CLASS retained and bnd turns them into the descriptor below at build time. The rest
            // of this nested class therefore asserts against the generated descriptor, which is the thing
            // the framework actually reads.
            for (Class<? extends Annotation> type : List.of(Component.class, Activate.class, Reference.class)) {
                Retention retention = type.getAnnotation(Retention.class);

                assertNotNull(retention, type.getName());
                assertEquals(RetentionPolicy.CLASS, retention.value(), type.getName());
                assertNull(MyBatisLifecycle.class.getAnnotation(Component.class));
            }
        }

        @Test
        @DisplayName("bnd generated a descriptor for this class, and it names the implementation")
        void descriptorExists() {
            Element component = descriptorRoot();

            assertEquals("scr:component", component.getTagName());
            assertEquals("com.adeptj.modules.data.mybatis.internal.MyBatisLifecycle",
                    component.getAttribute("name"));
            assertEquals("com.adeptj.modules.data.mybatis.internal.MyBatisLifecycle",
                    child(component, "implementation").getAttribute("class"));
        }

        @Test
        @DisplayName("it is public, as a @ProviderType component must be")
        void isPublic() {
            assertTrue(Modifier.isPublic(MyBatisLifecycle.class.getModifiers()));
        }

        @Test
        @DisplayName("it is an immediate component that requires its configuration")
        void componentAttributes() {
            Element component = descriptorRoot();

            assertEquals("true", component.getAttribute("immediate"));
            assertEquals("require", component.getAttribute("configuration-policy"));
        }

        @Test
        @DisplayName("the repository reference is multiple and dynamic, and its bind and unbind methods exist")
        void repositoryReference() throws Exception {
            Element reference = referenceTo(MyBatisRepository.class.getName());

            assertEquals("0..n", reference.getAttribute("cardinality"), "MULTIPLE");
            assertEquals("dynamic", reference.getAttribute("policy"));
            // the names in the descriptor must be real methods, or DS fails at activation
            String bind = reference.getAttribute("bind");
            String unbind = reference.getAttribute("unbind");
            assertEquals("bindMyBatisRepository", bind);
            assertEquals("unbindMyBatisRepository", unbind);
            assertNotNull(MyBatisLifecycle.class.getDeclaredMethod(bind, MyBatisRepository.class));
            assertNotNull(MyBatisLifecycle.class.getDeclaredMethod(unbind, MyBatisRepository.class));
        }

        @Test
        @DisplayName("the two constructor services are referenced by parameter index")
        void constructorReferences() {
            Element provider = referenceTo(MyBatisInfoProvider.class.getName());
            Element dataSourceService = referenceTo(DataSourceService.class.getName());

            assertEquals("0", provider.getAttribute("parameter"));
            assertEquals("1", dataSourceService.getAttribute("parameter"));
            assertEquals("provider", provider.getAttribute("name"));
            assertEquals("dataSourceService", dataSourceService.getAttribute("name"));
        }

        @Test
        @DisplayName("SUSPECTED BUG: the two constructor references keep the DS defaults, so they are static unary")
        void constructorReferencesAreStaticUnary() {
            // @Reference on a constructor parameter takes the defaults: cardinality 1..1 and policy static,
            // which DS records by omitting the attributes entirely. A provider swap after activation is
            // therefore impossible, unlike the repository reference above.
            Element provider = referenceTo(MyBatisInfoProvider.class.getName());

            assertEquals("", provider.getAttribute("cardinality"), "absent means DS default 1..1");
            assertEquals("", provider.getAttribute("policy"), "absent means DS default static");
        }

        @Test
        @DisplayName("the metatype default is contributed as a component property")
        void metatypeDefaultBecomesAProperty() {
            Element property = propertyNamed("environment.id");

            assertEquals("String", property.getAttribute("type"));
            assertEquals(MyBatisConfig.DEFAULT_ENV_ID, property.getAttribute("value"));
        }

        @Test
        @DisplayName("the constructor takes exactly the three collaborators, in the referenced order")
        void activateConstructor() throws Exception {
            Constructor<?>[] constructors = MyBatisLifecycle.class.getDeclaredConstructors();

            assertEquals(1, constructors.length);
            Constructor<?> constructor = constructors[0];
            assertTrue(Modifier.isPublic(constructor.getModifiers()));
            assertArrayEquals(new Class<?>[]{MyBatisInfoProvider.class, DataSourceService.class,
                    MyBatisConfig.class}, constructor.getParameterTypes());
            // the descriptor's parameter indices agree with that order
            assertEquals("0", referenceTo(MyBatisInfoProvider.class.getName()).getAttribute("parameter"));
            assertEquals("1", referenceTo(DataSourceService.class.getName()).getAttribute("parameter"));
        }

        @Test
        @DisplayName("bind and unbind are protected, take one repository and return void")
        void bindMethodShapes() throws Exception {
            for (String name : new String[]{"bindMyBatisRepository", "unbindMyBatisRepository"}) {
                Method method = MyBatisLifecycle.class.getDeclaredMethod(name, MyBatisRepository.class);

                assertTrue(Modifier.isProtected(method.getModifiers()), name);
                assertEquals(void.class, method.getReturnType(), name);
                assertEquals(1, method.getParameterCount(), name);
            }
        }


        @Test
        @DisplayName("the session factory is a private final field, so it is fixed at activation")
        void sessionFactoryIsFinal() throws Exception {
            Field field = MyBatisLifecycle.class.getDeclaredField("sessionFactory");

            assertTrue(Modifier.isPrivate(field.getModifiers()));
            assertTrue(Modifier.isFinal(field.getModifiers()));
            assertEquals(SqlSessionFactory.class, field.getType());
        }

        @Test
        @DisplayName("the private resource path constant points at the bundle's META-INF entry")
        void resourcePathConstant() throws Exception {
            Field field = MyBatisLifecycle.class.getDeclaredField("MYBATIS_CONFIG_XML_PATH");
            field.setAccessible(true);

            assertEquals(CONFIG_XML, field.get(null));
            assertTrue(Modifier.isStatic(field.getModifiers()));
        }

        @Test
        @DisplayName("the private helpers keep the signatures this test reflects over")
        void privateHelpersExist() throws Exception {
            Method init = MyBatisLifecycle.class.getDeclaredMethod("initConfiguration",
                    MyBatisInfoProvider.class, DataSourceService.class, MyBatisConfig.class);
            Method doInit = MyBatisLifecycle.class.getDeclaredMethod("doInitConfiguration",
                    MyBatisInfoProvider.class, MyBatisConfig.class);
            Method addMappers = MyBatisLifecycle.class.getDeclaredMethod("addMappersFromMyBatisInfoProvider",
                    Collection.class, Configuration.class);

            for (Method method : new Method[]{init, doInit, addMappers}) {
                assertTrue(Modifier.isPrivate(method.getModifiers()), method.getName());
            }
            assertEquals(Configuration.class, init.getReturnType());
            assertEquals(Configuration.class, doInit.getReturnType());
        }

        @Test
        @DisplayName("SUSPECTED BUG: there is no deactivate method, so nothing releases the session factory")
        void noDeactivateMethod() {
            boolean hasDeactivate = Arrays.stream(MyBatisLifecycle.class.getDeclaredMethods())
                    .map(Method::getName)
                    .anyMatch(name -> name.toLowerCase().contains("deactivate")
                            || name.toLowerCase().contains("dispose"));

            assertFalse(hasDeactivate, "MyBatisLifecycle leaves the SqlSessionFactory to garbage collection");
        }
    }

    // -----------------------------------------------------------------------------------------------------------------
    // helpers shared by the nested classes
    // -----------------------------------------------------------------------------------------------------------------

    /** Builds providers that own their {@link ClassLoader}, which the XML branch requires. */
    private static final class ProviderFixtures {

        private ProviderFixtures() {
        }

        static MyBatisInfoProvider withOwnLoader(Set<Class<?>> mappers) {
            return withOwnLoader(new XmlProvidingClassLoader(), mappers);
        }

        static MyBatisInfoProvider withOwnLoader(XmlProvidingClassLoader loader, Set<Class<?>> mappers) {
            try {
                Class<?> type = loader.loadClass(FixtureMyBatisInfoProvider.class.getName());
                return (MyBatisInfoProvider) type.getConstructor(Set.class).newInstance(mappers);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
    }

    /**
     * A {@link ClassLoader} that (a) defines {@link FixtureMyBatisInfoProvider} a second time, so a provider
     * instance can have a class loader of its very own, and (b) answers the lookup for
     * {@code META-INF/mybatis-config.xml} with a fixture, recording the context class loader it was asked
     * under. Everything else is delegated to the application class loader unchanged.
     */
    private static final class XmlProvidingClassLoader extends ClassLoader {

        /** When set, this is served instead of the fixture file, to feed the parser a broken document. */
        String body;

        int lookupCount;

        ClassLoader contextClassLoaderDuringLookup;

        XmlProvidingClassLoader() {
            super(XmlProvidingClassLoader.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!FixtureMyBatisInfoProvider.class.getName().equals(name)) {
                return super.loadClass(name, resolve);
            }
            Class<?> local = findLoadedClass(name);
            if (local == null) {
                String resource = name.replace('.', '/') + ".class";
                try (InputStream in = getParent().getResourceAsStream(resource)) {
                    assertNotNull(in, "the fixture class file must be on the test classpath");
                    byte[] bytes = in.readAllBytes();
                    local = defineClass(name, bytes, 0, bytes.length);
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
            if (resolve) {
                resolveClass(local);
            }
            return local;
        }

        @Override
        public InputStream getResourceAsStream(String name) {
            if (!CONFIG_XML.equals(name)) {
                return super.getResourceAsStream(name);
            }
            lookupCount++;
            contextClassLoaderDuringLookup = Thread.currentThread().getContextClassLoader();
            if (body != null) {
                return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
            }
            return XmlProvidingClassLoader.class.getResourceAsStream(CONFIG_XML_FIXTURE);
        }
    }
}
