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

package com.adeptj.modules.data.jpa.eclipselink.internal;

import com.adeptj.modules.commons.jdbc.DataSourceService;
import com.adeptj.modules.commons.validator.ValidatorService;
import com.adeptj.modules.data.jpa.JpaRepository;
import com.adeptj.modules.data.jpa.PersistenceInfoProvider;
import com.adeptj.modules.data.jpa.core.AbstractJpaRepository;
import com.adeptj.modules.data.jpa.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.validation.ValidatorFactory;
import org.eclipse.persistence.config.PersistenceUnitProperties;
import org.eclipse.persistence.logging.AbstractSessionLog;
import org.eclipse.persistence.logging.DefaultSessionLog;
import org.eclipse.persistence.logging.SessionLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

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
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link EntityManagerFactoryLifecycle}.
 *
 * <p><b>No database is involved.</b> Every construction test uses a persistence unit name that is not
 * present in {@code src/test/resources/META-INF/persistence.xml}, so EclipseLink's provider returns a
 * {@code null} factory in a few milliseconds and the component's own {@code Validate.validState} guard
 * rejects it. That is precisely the failure path the production code documents: a bootstrap failure has
 * to surface as {@link JpaBootstrapException} so that SCR never registers the component.</p>
 *
 * <p>The successful path cannot be exercised without a real database, so the JPA property map the
 * constructor builds is verified through the private {@code toJpaProperties} method on an instance
 * created without running the constructor, and {@code stop()} is verified against a factory whose
 * private field was injected reflectively.</p>
 */
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("EntityManagerFactoryLifecycle")
class EntityManagerFactoryLifecycleTest {

    /**
     * Deliberately absent from META-INF/persistence.xml: bootstrapping it returns a null factory
     * immediately instead of contacting a database.
     */
    private static final String ABSENT_PU = "AdeptJ_PU_Does_Not_Exist_In_persistence_xml";

    private static final String PU_NAME_NULL_EX_MSG =
            "PersistenceInfoProvider [%s]#getPersistenceUnitName must return a non null unit name!!";

    private static final String EMF_NULL_EX_MSG = "Couldn't create EntityManagerFactory, please check server "
            + "logs for exceptions or probably inspect your persistence.xml for any discrepancies!!";

    // <<------------------------------------------------ fixtures ------------------------------------------------>>

    private static PersistenceInfoProvider provider(String unitName) {
        PersistenceInfoProvider provider = mock(PersistenceInfoProvider.class);
        when(provider.getPersistenceUnitName()).thenReturn(unitName);
        return provider;
    }

    private static DataSourceService dataSourceService(DataSource dataSource) {
        DataSourceService service = mock(DataSourceService.class);
        when(service.getDataSource()).thenReturn(dataSource);
        return service;
    }

    /**
     * A metatype mock with every accessor the production code reads stubbed, because annotation
     * defaults are not applied to a mocked {@code @interface}.
     */
    private static EntityManagerFactoryConfig config() {
        EntityManagerFactoryConfig config = mock(EntityManagerFactoryConfig.class);
        when(config.ddl_generation()).thenReturn("create-or-extend-tables");
        when(config.ddl_generation_output_mode()).thenReturn("both");
        when(config.query_retry_attempt_count()).thenReturn(3);
        when(config.deploy_on_startup()).thenReturn("true");
        when(config.logging_level()).thenReturn("FINE");
        when(config.eclipselink_slf4j_logger_fqcn())
                .thenReturn("com.adeptj.modules.data.jpa.eclipselink.extension.SLF4JLogger");
        when(config.log_query_parameters()).thenReturn(true);
        when(config.eclipselink_loggers()).thenReturn(new String[]{"eclipselink.logging.level.sql", ""});
        when(config.persistence_unit_transaction_type()).thenReturn("RESOURCE_LOCAL");
        when(config.shared_cache_mode()).thenReturn("ENABLE_SELECTIVE");
        when(config.validation_mode()).thenReturn("NONE");
        when(config.use_exception_handler()).thenReturn(true);
        when(config.exception_handler_fqcn())
                .thenReturn("com.adeptj.modules.data.jpa.eclipselink.extension.JpaExceptionHandler");
        when(config.jpa_properties()).thenReturn(new String[0]);
        return config;
    }

    private static EntityManagerFactoryLifecycle activate(PersistenceInfoProvider provider,
                                                          DataSourceService dataSourceService,
                                                          ValidatorService validatorService,
                                                          EntityManagerFactoryConfig config) {
        return new EntityManagerFactoryLifecycle(dataSourceService, validatorService, provider, config);
    }

    // <<------------------------------------------------ unit name ------------------------------------------------>>

    @Nested
    @DisplayName("persistence unit name validation")
    class PersistenceUnitName {

        @Test
        @DisplayName("a null unit name aborts bootstrap with the documented message")
        void nullUnitName() {
            PersistenceInfoProvider provider = provider(null);
            DataSourceService dataSourceService = dataSourceService(mock(DataSource.class));
            ValidatorService validatorService = mock(ValidatorService.class);

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider, dataSourceService, validatorService, config()));

            assertEquals(String.format(PU_NAME_NULL_EX_MSG, provider), thrown.getMessage());
            assertTrue(thrown.getMessage().contains("#getPersistenceUnitName must return a non null unit name!!"),
                    thrown.getMessage());
        }

        @Test
        @DisplayName("an empty unit name aborts bootstrap the same way")
        void emptyUnitName() {
            PersistenceInfoProvider provider = provider("");

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider, dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config()));

            assertEquals(String.format(PU_NAME_NULL_EX_MSG, provider), thrown.getMessage());
        }

        @Test
        @DisplayName("the message names the offending PersistenceInfoProvider implementation")
        void messageIdentifiesTheProvider() {
            PersistenceInfoProvider provider = new PersistenceInfoProvider() {
                @Override
                public String getPersistenceUnitName() {
                    return null;
                }

                @Override
                public String toString() {
                    return "MyProvider";
                }
            };

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider, dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config()));

            assertEquals("PersistenceInfoProvider [MyProvider]#getPersistenceUnitName "
                    + "must return a non null unit name!!", thrown.getMessage());
        }

        @Test
        @DisplayName("bootstrap is aborted before the DataSource or Validator are even read")
        void failsBeforeAnyReferenceIsUsed() {
            DataSourceService dataSourceService = dataSourceService(mock(DataSource.class));
            ValidatorService validatorService = mock(ValidatorService.class);

            assertThrows(JpaBootstrapException.class,
                    () -> activate(provider(null), dataSourceService, validatorService, config()));

            verify(dataSourceService, never()).getDataSource();
            verify(validatorService, never()).getValidatorFactory();
        }

        @Test
        @DisplayName("a whitespace-only unit name is NOT rejected: StringUtils.isEmpty is not isBlank")
        void blankUnitNameIsNotRejectedByTheGuard() {
            // StringUtils.isEmpty(" ") is false, so the guard lets it through and the failure surfaces
            // later as the generic "couldn't create EntityManagerFactory" bootstrap exception
            DataSourceService dataSourceService = dataSourceService(mock(DataSource.class));

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider("   "), dataSourceService, mock(ValidatorService.class), config()));

            assertEquals("java.lang.IllegalStateException: " + EMF_NULL_EX_MSG, thrown.getMessage());
            assertInstanceOf(IllegalStateException.class, thrown.getCause());
        }
    }

    // <<------------------------------------------------ bootstrap failure --------------------------------------->>

    @Nested
    @DisplayName("bootstrap failure handling")
    class BootstrapFailure {

        @Test
        @DisplayName("a null EntityManagerFactory is turned into JpaBootstrapException")
        void nullFactoryFromProvider() {
            DataSourceService dataSourceService = dataSourceService(mock(DataSource.class));

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider(ABSENT_PU), dataSourceService, mock(ValidatorService.class), config()));

            assertEquals("java.lang.IllegalStateException: " + EMF_NULL_EX_MSG, thrown.getMessage());
            IllegalStateException cause = assertInstanceOf(IllegalStateException.class, thrown.getCause());
            assertEquals(EMF_NULL_EX_MSG, cause.getMessage());
        }

        @Test
        @DisplayName("an unparsable validation mode is reported as the wrapped IllegalArgumentException")
        void invalidValidationMode() {
            EntityManagerFactoryConfig config = config();
            when(config.validation_mode()).thenReturn("BOGUS");

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider(ABSENT_PU), dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config));

            IllegalArgumentException cause = assertInstanceOf(IllegalArgumentException.class, thrown.getCause());
            assertEquals("No enum constant jakarta.persistence.ValidationMode.BOGUS", cause.getMessage());
        }

        @ParameterizedTest(name = "validationMode=''{0}'' is a real ValidationMode constant")
        @CsvSource({"NONE", "AUTO", "CALLBACK"})
        @DisplayName("every supported validation mode is accepted by the enum lookup")
        void supportedValidationModes(String validationMode) {
            EntityManagerFactoryConfig config = config();
            when(config.validation_mode()).thenReturn(validationMode);
            ValidatorService validatorService = mock(ValidatorService.class);
            when(validatorService.getValidatorFactory()).thenReturn(mock(ValidatorFactory.class));

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider(ABSENT_PU), dataSourceService(mock(DataSource.class)),
                            validatorService, config));

            // the enum lookup succeeded, so the failure is the null factory, not an IllegalArgumentException
            assertInstanceOf(IllegalStateException.class, thrown.getCause());
        }

        @Test
        @DisplayName("with validation_mode NONE the ValidatorService reference is never read")
        void validatorServiceUnusedWhenValidationIsOff() {
            EntityManagerFactoryConfig config = config();
            when(config.validation_mode()).thenReturn("NONE");
            ValidatorService validatorService = mock(ValidatorService.class);

            assertThrows(JpaBootstrapException.class, () -> activate(provider(ABSENT_PU),
                    dataSourceService(mock(DataSource.class)), validatorService, config));

            verifyNoInteractions(validatorService);
        }

        @ParameterizedTest(name = "validationMode=''{0}'' pulls the ValidatorFactory from the reference")
        @CsvSource({"AUTO", "CALLBACK"})
        void validatorServiceUsedWhenValidationIsOn(String validationMode) {
            EntityManagerFactoryConfig config = config();
            when(config.validation_mode()).thenReturn(validationMode);
            ValidatorFactory validatorFactory = mock(ValidatorFactory.class);
            ValidatorService validatorService = mock(ValidatorService.class);
            when(validatorService.getValidatorFactory()).thenReturn(validatorFactory);

            assertThrows(JpaBootstrapException.class, () -> activate(provider(ABSENT_PU),
                    dataSourceService(mock(DataSource.class)), validatorService, config));

            verify(validatorService).getValidatorFactory();
        }

        @Test
        @DisplayName("a DataSource lookup that explodes is wrapped, not leaked")
        void dataSourceFailureIsWrapped() {
            DataSourceService dataSourceService = mock(DataSourceService.class);
            when(dataSourceService.getDataSource()).thenThrow(new IllegalStateException("no pool yet"));

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider(ABSENT_PU), dataSourceService, mock(ValidatorService.class), config()));

            IllegalStateException cause = assertInstanceOf(IllegalStateException.class, thrown.getCause());
            assertEquals("no pool yet", cause.getMessage());
        }

        @Test
        @DisplayName("a ValidatorFactory lookup that explodes is wrapped too")
        void validatorFactoryFailureIsWrapped() {
            EntityManagerFactoryConfig config = config();
            when(config.validation_mode()).thenReturn("AUTO");
            ValidatorService validatorService = mock(ValidatorService.class);
            when(validatorService.getValidatorFactory()).thenThrow(new IllegalStateException("no validator"));

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider(ABSENT_PU), dataSourceService(mock(DataSource.class)),
                            validatorService, config));

            assertEquals("no validator", thrown.getCause().getMessage());
        }

        @Test
        @DisplayName("a provider that rejects getPersistenceUnitProperties is wrapped")
        void providerPropertiesFailureIsWrapped() {
            PersistenceInfoProvider provider = mock(PersistenceInfoProvider.class);
            when(provider.getPersistenceUnitName()).thenReturn(ABSENT_PU);
            when(provider.getPersistenceUnitProperties()).thenThrow(new IllegalArgumentException("bad props"));

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider, dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config()));

            assertEquals("bad props", thrown.getCause().getMessage());
        }

        @ParameterizedTest(name = "provider properties of size {0} are merged without error")
        @ValueSource(ints = {0, 1, 5})
        void providerPropertiesAreMerged(int size) {
            PersistenceInfoProvider provider = mock(PersistenceInfoProvider.class);
            when(provider.getPersistenceUnitName()).thenReturn(ABSENT_PU);
            Map<String, Object> extra = new HashMap<>();
            for (int i = 0; i < size; i++) {
                extra.put("eclipselink.extra." + i, i);
            }
            when(provider.getPersistenceUnitProperties()).thenReturn(extra);

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider, dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config()));

            assertInstanceOf(IllegalStateException.class, thrown.getCause());
        }

        @Test
        @DisplayName("null provider properties are tolerated by MapUtil.isNotEmpty")
        void nullProviderPropertiesAreTolerated() {
            PersistenceInfoProvider provider = mock(PersistenceInfoProvider.class);
            when(provider.getPersistenceUnitName()).thenReturn(ABSENT_PU);
            when(provider.getPersistenceUnitProperties()).thenReturn(null);

            JpaBootstrapException thrown = assertThrows(JpaBootstrapException.class,
                    () -> activate(provider, dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config()));

            assertInstanceOf(IllegalStateException.class, thrown.getCause());
        }

        @Test
        @DisplayName("the DataSource from the reference is the one handed to EclipseLink")
        void dataSourceIsReadExactlyOnce() {
            DataSource dataSource = mock(DataSource.class);
            DataSourceService dataSourceService = dataSourceService(dataSource);

            assertThrows(JpaBootstrapException.class, () -> activate(provider(ABSENT_PU),
                    dataSourceService, mock(ValidatorService.class), config()));

            verify(dataSourceService).getDataSource();
            verifyNoInteractions(dataSource);
        }

        @Test
        @DisplayName("provider properties that override the validation mode do not rescue bootstrap")
        void providerPropertiesOverrideButCannotFixAMissingUnit() {
            PersistenceInfoProvider provider = mock(PersistenceInfoProvider.class);
            when(provider.getPersistenceUnitName()).thenReturn(ABSENT_PU);
            Map<String, Object> overrides = new HashMap<>();
            overrides.put("eclipselink.deploy-on-startup", "false");
            when(provider.getPersistenceUnitProperties()).thenReturn(overrides);

            assertThrows(JpaBootstrapException.class, () -> activate(provider,
                    dataSourceService(mock(DataSource.class)), mock(ValidatorService.class), config()));
        }

        @Test
        @DisplayName("the exception is unchecked so SCR sees a plain activation failure")
        void bootstrapExceptionIsUnchecked() {
            assertInstanceOf(RuntimeException.class, new JpaBootstrapException("x"));
            assertDoesNotThrow(() -> {
                try {
                    activate(provider(null), dataSourceService(mock(DataSource.class)),
                            mock(ValidatorService.class), config());
                } catch (JpaBootstrapException expected) {
                    // swallowing it here proves it needs no declaration
                }
            });
        }
    }

    // <<------------------------------------------- JPA property map -------------------------------------------->>

    @Nested
    @DisplayName("#toJpaProperties(EntityManagerFactoryConfig)")
    class ToJpaProperties {

        @ParameterizedTest(name = "{0} = ''{1}''")
        @CsvSource(delimiter = '|', value = {
                "eclipselink.ddl-generation|create-or-extend-tables",
                "eclipselink.ddl-generation.output-mode|both",
                "eclipselink.deploy-on-startup|true",
                "eclipselink.logging.level|FINE",
                "jakarta.persistence.transactionType|RESOURCE_LOCAL",
                "jakarta.persistence.sharedCache.mode|ENABLE_SELECTIVE",
                "jakarta.persistence.validation.mode|NONE"
        })
        void scalarMembersAreMapped(String key, String expectedValue) throws Exception {
            Map<String, Object> properties = toJpaProperties(config());
            assertEquals(expectedValue, properties.get(key));
        }

        @Test
        @DisplayName("the SLF4J logger FQCN is mapped to eclipselink.logging.logger")
        void loggerFqcnIsMapped() throws Exception {
            assertEquals("com.adeptj.modules.data.jpa.eclipselink.extension.SLF4JLogger",
                    toJpaProperties(config()).get(PersistenceUnitProperties.LOGGING_LOGGER));
        }

        @ParameterizedTest(name = "log_query_parameters={0} -> ''{1}''")
        @CsvSource(delimiter = '|', value = {"true|true", "false|false"})
        @DisplayName("query parameter logging is converted to its String form")
        void logQueryParametersIsStringified(boolean flag, String expected) throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.log_query_parameters()).thenReturn(flag);

            assertEquals(expected, toJpaProperties(config).get(PersistenceUnitProperties.LOGGING_PARAMETERS));
        }

        @Test
        @DisplayName("each configured logger becomes its own key holding the logging level")
        void loggersBecomeKeys() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.eclipselink_loggers()).thenReturn(new String[]{
                    "eclipselink.logging.level.sql", "eclipselink.logging.level.query"});

            Map<String, Object> properties = toJpaProperties(config);

            assertEquals("FINE", properties.get("eclipselink.logging.level.sql"));
            assertEquals("FINE", properties.get("eclipselink.logging.level.query"));
        }

        @Test
        @DisplayName("blank logger entries are filtered out instead of creating an empty key")
        void blankLoggersAreFiltered() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.eclipselink_loggers()).thenReturn(new String[]{"", null, "eclipselink.logging.level.sql"});

            Map<String, Object> properties = toJpaProperties(config);

            assertFalse(properties.containsKey(""));
            assertFalse(properties.containsKey("null"));
            assertEquals("FINE", properties.get("eclipselink.logging.level.sql"));
        }

        @Test
        @DisplayName("an empty logger list adds no logger keys at all")
        void emptyLoggerListAddsNothing() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.eclipselink_loggers()).thenReturn(new String[0]);

            Map<String, Object> properties = toJpaProperties(config);

            assertEquals(SCALAR_KEYS, keySubset(properties));
        }

        @Test
        @DisplayName("a per-logger key can override the global logging level via jpa_properties")
        void jpaPropertiesWinOverLoggers() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.eclipselink_loggers()).thenReturn(new String[]{"eclipselink.logging.level.sql"});
            when(config.jpa_properties()).thenReturn(new String[]{"eclipselink.logging.level.sql=SEVERE"});

            assertEquals("SEVERE", toJpaProperties(config).get("eclipselink.logging.level.sql"));
        }

        @Test
        @DisplayName("the exception handler is registered when the mechanism is enabled")
        void exceptionHandlerEnabled() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.use_exception_handler()).thenReturn(true);

            assertEquals("com.adeptj.modules.data.jpa.eclipselink.extension.JpaExceptionHandler",
                    toJpaProperties(config).get(PersistenceUnitProperties.EXCEPTION_HANDLER_CLASS));
        }

        @Test
        @DisplayName("the exception handler key is absent when the mechanism is disabled")
        void exceptionHandlerDisabled() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.use_exception_handler()).thenReturn(false);

            assertFalse(toJpaProperties(config).containsKey(PersistenceUnitProperties.EXCEPTION_HANDLER_CLASS));
        }

        @Test
        @DisplayName("a QueryRetryCustomizer carrying the configured count is installed as session customizer")
        void sessionCustomizerCarriesTheCount() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.query_retry_attempt_count()).thenReturn(11);

            Object customizer = toJpaProperties(config).get(PersistenceUnitProperties.SESSION_CUSTOMIZER);

            QueryRetryCustomizer queryRetryCustomizer =
                    assertInstanceOf(QueryRetryCustomizer.class, customizer);
            Field count = QueryRetryCustomizer.class.getDeclaredField("queryRetryAttemptCount");
            count.setAccessible(true);
            assertEquals(11, count.getInt(queryRetryCustomizer));
        }

        @Test
        @DisplayName("the customizer is a fresh instance per call, so two factories never share one")
        void sessionCustomizerIsNotShared() throws Exception {
            assertNotSame(toJpaProperties(config()).get(PersistenceUnitProperties.SESSION_CUSTOMIZER),
                    toJpaProperties(config()).get(PersistenceUnitProperties.SESSION_CUSTOMIZER));
        }

        @ParameterizedTest(name = "''{0}'' -> ''{1}''=''{2}''")
        @CsvSource(delimiter = '|', value = {
                "k=v|k|v",
                "k = v|k|v",
                "eclipselink.jdbc.batch-writing=JDBC|eclipselink.jdbc.batch-writing|JDBC",
                "a.b.c=1|a.b.c|1"
        })
        @DisplayName("jpa_properties rows of the form key=value are trimmed and split")
        void jpaPropertyRowsAreParsed(String row, String key, String value) throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.jpa_properties()).thenReturn(new String[]{row});

            assertEquals(value, toJpaProperties(config).get(key));
        }

        @ParameterizedTest(name = "''{0}'' is silently dropped")
        @ValueSource(strings = {"novalue", "k=", "a=b=c"})
        @DisplayName("SUSPECTED BUG: rows without exactly one '=' separator are dropped without a warning")
        void malformedJpaPropertyRowsAreDroppedSilently(String row) throws Exception {
            // ArrayUtils.getLength(row.split("=")) == 2 rejects "k=" (trailing empty token is removed by
            // String.split) and "a=b=c" alike, and nothing at all is logged about the discarded row.
            EntityManagerFactoryConfig config = config();
            when(config.jpa_properties()).thenReturn(new String[]{row});

            Map<String, Object> properties = toJpaProperties(config);

            assertEquals(BASE_KEYS, keySubset(properties), "unexpected property added for row: " + row);
        }

        @Test
        @DisplayName("SUSPECTED BUG: ''=value'' is accepted and creates a property with an empty key")
        void emptyKeyJpaPropertyIsAccepted() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.jpa_properties()).thenReturn(new String[]{"=value"});

            assertEquals("value", toJpaProperties(config).get(""));
        }

        @Test
        @DisplayName("a null element inside jpa_properties is filtered out by StringUtils.isNotEmpty")
        void nullJpaPropertyRowIsFiltered() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.jpa_properties()).thenReturn(new String[]{null, "k=v"});

            assertEquals("v", toJpaProperties(config).get("k"));
        }

        @Test
        @DisplayName("an empty jpa_properties array is a no-op")
        void emptyJpaPropertiesIsANoOp() throws Exception {
            EntityManagerFactoryConfig config = config();
            when(config.jpa_properties()).thenReturn(new String[0]);

            assertEquals(BASE_KEYS, keySubset(toJpaProperties(config)));
        }

        @Test
        @DisplayName("the constructor-only properties are NOT added by toJpaProperties")
        void constructorPropertiesAreNotAddedHere() throws Exception {
            Map<String, Object> properties = toJpaProperties(config());

            assertFalse(properties.containsKey(PersistenceUnitProperties.NON_JTA_DATASOURCE));
            assertFalse(properties.containsKey(PersistenceUnitProperties.CLASSLOADER));
            assertFalse(properties.containsKey(PersistenceUnitProperties.ECLIPSELINK_PERSISTENCE_XML));
            assertFalse(properties.containsKey(PersistenceUnitProperties.VALIDATOR_FACTORY));
        }

        @Test
        @DisplayName("the returned map is a mutable HashMap so the constructor can keep filling it")
        void returnedMapIsMutable() throws Exception {
            Map<String, Object> properties = toJpaProperties(config());
            assertInstanceOf(HashMap.class, properties);
            assertDoesNotThrow(() -> properties.put("extra", "value"));
        }
    }

    // <<------------------------------------------------ stop() ------------------------------------------------->>

    @Nested
    @DisplayName("#stop()")
    class Stop {

        private SessionLog originalLog;

        @BeforeEach
        void captureSessionLog() throws Exception {
            this.originalLog = (SessionLog) sessionLogField().get(null);
        }

        @AfterEach
        void restoreSessionLog() throws Exception {
            sessionLogField().set(null, this.originalLog);
        }

        @Test
        @DisplayName("an open EntityManagerFactory is closed")
        void closesAnOpenFactory() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            when(emf.isOpen()).thenReturn(true);

            lifecycleWith(emf, "AdeptJ_PU").stop();

            verify(emf).close();
        }

        @Test
        @DisplayName("an already closed EntityManagerFactory is not closed a second time")
        void doesNotCloseAClosedFactory() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            when(emf.isOpen()).thenReturn(false);

            lifecycleWith(emf, "AdeptJ_PU").stop();

            verify(emf, never()).close();
        }

        @Test
        @DisplayName("a close failure inside JpaUtil is swallowed, so deactivation always completes")
        void closeFailureDoesNotBreakDeactivation() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            when(emf.isOpen()).thenReturn(true);
            org.mockito.Mockito.doThrow(new IllegalStateException("already closed")).when(emf).close();

            assertDoesNotThrow(lifecycleWith(emf, "AdeptJ_PU")::stop);
        }

        @Test
        @DisplayName("stop is only truly idempotent because JpaUtil re-checks isOpen")
        void secondStopReliesOnIsOpen() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            // a real factory reports isOpen() == false after close(); a mock has to be told to behave
            when(emf.isOpen()).thenReturn(true, false);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");

            lifecycle.stop();
            lifecycle.stop();

            verify(emf, times(1)).close();
        }

        @Test
        @DisplayName("a null factory field, as left behind by a failed activation, is tolerated")
        void nullFactoryIsTolerated() throws Exception {
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(null, "AdeptJ_PU");
            assertDoesNotThrow(lifecycle::stop);
        }

        @Test
        @DisplayName("the EclipseLink session log is unset, which is the documented memory-leak guard")
        void unsetsTheEclipseLinkSessionLog() throws Exception {
            sessionLogField().set(null, new DefaultSessionLog());
            assertNotNull(sessionLogField().get(null));

            lifecycleWith(null, "AdeptJ_PU").stop();

            assertNull(sessionLogField().get(null));
        }

        @Test
        @DisplayName("stop is independent of the unit name, which is only used for logging")
        void unitNameIsOnlyUsedForLogging() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            when(emf.isOpen()).thenReturn(true);

            lifecycleWith(emf, null).stop();

            verify(emf).close();
        }
    }

    // <<------------------------------------------ JpaRepository binding ----------------------------------------->>

    @Nested
    @DisplayName("#bindJpaRepository / #unbindJpaRepository")
    class JpaRepositoryBinding {

        @Test
        @DisplayName("an AbstractJpaRepository receives a wrapping EntityManagerFactory")
        void bindsAnAbstractRepository() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            when(emf.getName()).thenReturn("AdeptJ_PU");
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();

            lifecycle.bindJpaRepository(repository);

            EntityManagerFactory injected = repository.current();
            assertInstanceOf(EntityManagerFactoryWrapper.class, injected);
            assertEquals("AdeptJ_PU", injected.getName());
        }

        @Test
        @DisplayName("the injected factory refuses to be closed by the repository")
        void injectedFactoryCannotBeClosedByTheRepository() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();

            lifecycle.bindJpaRepository(repository);

            UnsupportedOperationException thrown =
                    assertThrows(UnsupportedOperationException.class, repository.current()::close);
            assertEquals("Managed EntityManagerFactory can't be closed by consumer code!", thrown.getMessage());
            verify(emf, never()).close();
        }

        @Test
        @DisplayName("the injected factory still delegates entity manager creation")
        void injectedFactoryStillCreatesEntityManagers() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            EntityManager em = mock(EntityManager.class);
            when(emf.createEntityManager()).thenReturn(em);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();

            lifecycle.bindJpaRepository(repository);

            assertSame(em, repository.current().createEntityManager());
        }

        @Test
        @DisplayName("binding twice replaces the wrapper but keeps the same underlying factory")
        void bindingTwiceRewrapsTheSameFactory() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            when(emf.getName()).thenReturn("PU1", "PU2");
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();

            lifecycle.bindJpaRepository(repository);
            EntityManagerFactory first = repository.current();
            lifecycle.bindJpaRepository(repository);
            EntityManagerFactory second = repository.current();

            assertNotSame(first, second);
            assertEquals("PU1", first.getName());
            assertEquals("PU2", second.getName());
        }

        @Test
        @DisplayName("a repository that is not an AbstractJpaRepository is rejected")
        void rejectsANonAbstractRepository() throws Exception {
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(mock(EntityManagerFactory.class), "AdeptJ_PU");
            JpaRepository<?, ?> foreign = mock(JpaRepository.class);

            JpaRepositoryBindException thrown =
                    assertThrows(JpaRepositoryBindException.class, () -> lifecycle.bindJpaRepository(foreign));

            assertEquals("The repository instance must extend AbstractJpaRepository!", thrown.getMessage());
            verifyNoInteractions(foreign);
        }

        @Test
        @DisplayName("the bind failure carries no cause, it is a plain message")
        void bindFailureHasNoCause() throws Exception {
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(mock(EntityManagerFactory.class), "AdeptJ_PU");

            assertNull(assertThrows(JpaRepositoryBindException.class,
                    () -> lifecycle.bindJpaRepository(mock(JpaRepository.class))).getCause());
        }

        @Test
        @DisplayName("unbind clears the EntityManagerFactory from the repository")
        void unbindClearsTheFactory() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();
            lifecycle.bindJpaRepository(repository);
            assertNotNull(repository.current());

            lifecycle.unbindJpaRepository(repository);

            IllegalStateException thrown = assertThrows(IllegalStateException.class, repository::current);
            assertEquals("EntityManagerFactory is null!!", thrown.getMessage());
        }

        @Test
        @DisplayName("unbinding a repository that never received the factory is a no-op")
        void unbindOfAnUntouchedRepositoryIsANoOp() throws Exception {
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(mock(EntityManagerFactory.class), "AdeptJ_PU");
            TestRepository repository = new TestRepository();

            assertDoesNotThrow(() -> lifecycle.unbindJpaRepository(repository));

            assertThrows(IllegalStateException.class, repository::current);
        }

        @Test
        @DisplayName("unbinding a foreign repository is silently ignored, unlike bind")
        void unbindIgnoresAForeignRepository() throws Exception {
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(mock(EntityManagerFactory.class), "AdeptJ_PU");
            JpaRepository<?, ?> foreign = mock(JpaRepository.class);

            assertDoesNotThrow(() -> lifecycle.unbindJpaRepository(foreign));

            verifyNoInteractions(foreign);
        }

        @Test
        @DisplayName("unbinding does not close the underlying factory")
        void unbindDoesNotCloseTheFactory() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();
            lifecycle.bindJpaRepository(repository);

            lifecycle.unbindJpaRepository(repository);

            verify(emf, never()).close();
        }

        @Test
        @DisplayName("one repository being unbound leaves another bound repository alone")
        void unbindIsPerRepository() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository first = new TestRepository();
            TestRepository second = new TestRepository();
            lifecycle.bindJpaRepository(first);
            lifecycle.bindJpaRepository(second);

            lifecycle.unbindJpaRepository(first);

            assertThrows(IllegalStateException.class, first::current);
            assertInstanceOf(EntityManagerFactoryWrapper.class, second.current());
        }

        @Test
        @DisplayName("re-binding after unbind restores a working factory")
        void rebindAfterUnbind() throws Exception {
            EntityManagerFactory emf = mock(EntityManagerFactory.class);
            EntityManagerFactoryLifecycle lifecycle = lifecycleWith(emf, "AdeptJ_PU");
            TestRepository repository = new TestRepository();
            lifecycle.bindJpaRepository(repository);
            lifecycle.unbindJpaRepository(repository);

            lifecycle.bindJpaRepository(repository);

            assertInstanceOf(EntityManagerFactoryWrapper.class, repository.current());
        }
    }

    // <<------------------------------------------------ fixtures ----------------------------------------------->>

    /**
     * The keys {@code toJpaProperties} always produces from the {@link #config()} fixture: the eleven
     * scalar/logger entries plus the session customizer. Used to assert that negative cases add nothing.
     */
    private static final Set<String> BASE_KEYS = Set.of(
            "eclipselink.ddl-generation",
            "eclipselink.ddl-generation.output-mode",
            "eclipselink.session.customizer",
            "eclipselink.deploy-on-startup",
            "eclipselink.logging.level",
            "eclipselink.logging.logger",
            "eclipselink.logging.parameters",
            "eclipselink.logging.level.sql",
            "jakarta.persistence.transactionType",
            "jakarta.persistence.sharedCache.mode",
            "jakarta.persistence.validation.mode",
            "eclipselink.exception-handler");

    /**
     * The same set without the single logger entry the {@link #config()} fixture contributes, for the
     * cases that replace the logger array.
     */
    private static final Set<String> SCALAR_KEYS = Set.of(
            "eclipselink.ddl-generation",
            "eclipselink.ddl-generation.output-mode",
            "eclipselink.session.customizer",
            "eclipselink.deploy-on-startup",
            "eclipselink.logging.level",
            "eclipselink.logging.logger",
            "eclipselink.logging.parameters",
            "jakarta.persistence.transactionType",
            "jakarta.persistence.sharedCache.mode",
            "jakarta.persistence.validation.mode",
            "eclipselink.exception-handler");

    private static Set<String> keySubset(Map<String, Object> properties) {
        // the logger fixture contributes one blank entry, which must not appear as a key
        return properties.keySet().stream()
                .filter(Objects::nonNull)
                .filter(k -> !k.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Invokes the private {@code toJpaProperties} on an instance created without running the
     * {@code @Activate} constructor, which is the only way to inspect the property map without a
     * database. The method body only reads its argument, never an instance field.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> toJpaProperties(EntityManagerFactoryConfig config) throws Exception {
        EntityManagerFactoryLifecycle instance = mock(EntityManagerFactoryLifecycle.class);
        Method method = EntityManagerFactoryLifecycle.class.getDeclaredMethod("toJpaProperties",
                EntityManagerFactoryConfig.class);
        method.setAccessible(true);
        return (Map<String, Object>) method.invoke(instance, config);
    }

    /**
     * An instance whose private fields are populated directly, standing in for a successfully
     * activated component.
     *
     * <p>{@code CALLS_REAL_METHODS} is essential: a plain mock would intercept {@code stop()} and
     * {@code bindJpaRepository()} and turn them into no-ops, so nothing would be observable.</p>
     */
    private static EntityManagerFactoryLifecycle lifecycleWith(EntityManagerFactory emf, String unitName)
            throws Exception {
        EntityManagerFactoryLifecycle instance = mock(EntityManagerFactoryLifecycle.class, CALLS_REAL_METHODS);
        writeField(instance, "entityManagerFactory", emf);
        writeField(instance, "unitName", unitName);
        return instance;
    }

    private static void writeField(Object target, String name, Object value) throws Exception {
        Field field = EntityManagerFactoryLifecycle.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Field sessionLogField() throws NoSuchFieldException {
        Field field = AbstractSessionLog.class.getDeclaredField("defaultLog");
        field.setAccessible(true);
        return field;
    }

    /**
     * Minimal concrete repository; {@code AbstractJpaRepository} has no abstract methods, so only the
     * protected getter has to be widened for the assertions.
     */
    static class TestRepository extends AbstractJpaRepository<User, Long> {
        EntityManagerFactory current() {
            return getEntityManagerFactory();
        }
    }

}
