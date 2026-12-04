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

package com.adeptj.modules.data.cayenne.internal;

import com.adeptj.modules.commons.jdbc.DataSourceService;
import com.adeptj.modules.data.cayenne.CayenneRepository;
import com.adeptj.modules.data.cayenne.core.AbstractCayenneRepository;
import com.adeptj.modules.data.cayenne.core.MyRepository;
import com.adeptj.modules.data.cayenne.model.Users;
import org.apache.cayenne.ObjectContext;
import org.apache.cayenne.configuration.server.ServerRuntime;
import org.apache.cayenne.configuration.server.ServerRuntimeBuilder;
import org.apache.cayenne.exp.Expression;
import org.apache.cayenne.query.ObjectSelect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link CayenneLifeCycle}.
 *
 * <p>The Cayenne bootstrapping is intercepted instead of executed: {@link ServerRuntimeBuilder} construction is
 * mocked, so the real builder chain of the activate method runs against a mock and the arguments it is given
 * become assertions. {@link ObjectSelect} construction is intercepted as well, which keeps the bootstrap query and
 * all repository reads of the bind callback offline.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@SuppressWarnings({"rawtypes", "unchecked"})
@DisplayName("CayenneLifeCycle")
class CayenneLifeCycleTest {

    private static final String MAPPING = "cayenne-adeptj.xml";

    private static final String RUNTIME_MISSING_MESSAGE = "Cayenne ServerRuntime is null!!";

    @Mock
    private DataSourceService dataSourceService;

    @Mock
    private DataSource dataSource;

    @Mock
    private ServerRuntime runtime;

    @Mock
    private ObjectContext context;

    private final List<ServerRuntimeBuilder> createdBuilders = new ArrayList<>();

    private final List<ObjectSelect> createdSelects = new ArrayList<>();

    /**
     * What every intercepted select returns; Cayenne really returns an empty list, never null.
     */
    private List<Object> selectedRows;

    /**
     * If set, {@code ServerRuntimeBuilder#build()} throws it instead of returning the runtime.
     */
    private Throwable buildFailure;

    private ClassLoader classLoaderDuringBuild;

    private MockedConstruction<ServerRuntimeBuilder> builders;

    private MockedConstruction<ObjectSelect> selects;

    @BeforeEach
    void interceptTheRuntimeBuilder() {
        when(dataSourceService.getDataSource()).thenReturn(dataSource);
        when(runtime.newContext()).thenReturn(context);
        // Cayenne never hands out null from newObject, so the mock is made realistic.
        when(context.newObject(Users.class)).thenAnswer(invocation -> new Users());
        selectedRows = List.of();
        builders = mockConstruction(ServerRuntimeBuilder.class, (builder, info) -> {
            createdBuilders.add(builder);
            when(builder.dataSource(any())).thenReturn(builder);
            when(builder.disableModulesAutoLoading()).thenReturn(builder);
            when(builder.addConfig(anyString())).thenReturn(builder);
            when(builder.build()).thenAnswer(invocation -> {
                classLoaderDuringBuild = Thread.currentThread().getContextClassLoader();
                if (buildFailure != null) {
                    throw buildFailure;
                }
                return runtime;
            });
        });
        selects = mockConstruction(ObjectSelect.class, (query, info) -> {
            createdSelects.add(query);
            when(query.entityType(any(Class.class))).thenReturn(query);
            when(query.where(any(Expression.class))).thenReturn(query);
            when(query.select(any())).thenReturn(selectedRows);
            when(query.selectOne(any())).thenReturn(null);
        });
    }

    @AfterEach
    void releaseTheInterceptors() {
        builders.close();
        selects.close();
    }

    private ServerRuntimeBuilder builder() {
        return createdBuilders.get(0);
    }

    /**
     * A {@link MyRepository} that remembers what the component injected into it.
     */
    static class TestRepository extends MyRepository {

        ServerRuntime injected() {
            return getCayenne();
        }
    }

    /**
     * A Cayenne repository which is deliberately not the demo {@link MyRepository}.
     */
    static class PlainRepository extends AbstractCayenneRepository<Users> {

        ServerRuntime injected() {
            return getCayenne();
        }
    }

    @Nested
    @DisplayName("activation")
    class Activation {

        @Test
        @DisplayName("exactly one runtime is built per activation")
        void buildsExactlyOneRuntime() {
            new CayenneLifeCycle(dataSourceService);

            assertEquals(1, createdBuilders.size());
        }

        @Test
        @DisplayName("the runtime is bootstrapped on the DataSource of the injected service")
        void usesTheDataSourceOfTheInjectedService() {
            new CayenneLifeCycle(dataSourceService);

            verify(builder()).dataSource(dataSource);
        }

        @Test
        @DisplayName("the mapping file of this bundle is loaded")
        void loadsTheBundlesMappingFile() {
            new CayenneLifeCycle(dataSourceService);

            verify(builder()).addConfig(MAPPING);
        }

        @Test
        @DisplayName("module auto loading is disabled")
        void disablesModuleAutoLoading() {
            new CayenneLifeCycle(dataSourceService);

            verify(builder()).disableModulesAutoLoading();
        }

        @Test
        @DisplayName("activation runs under the bundle class loader, which Cayenne needs to find the mapping")
        void activationRunsUnderTheBundleClassLoader() {
            new CayenneLifeCycle(dataSourceService);

            assertEquals(CayenneLifeCycle.class.getClassLoader(), classLoaderDuringBuild);
        }

        @Test
        @DisplayName("a bootstrap query for all users is issued against a fresh context")
        void issuesABootstrapQuery() {
            new CayenneLifeCycle(dataSourceService);

            assertEquals(1, createdSelects.size());
            verify(createdSelects.get(0)).entityType(Users.class);
            verify(createdSelects.get(0)).select(context);
            verify(runtime).newContext();
        }

        @Test
        @DisplayName("the bootstrap read is read only")
        void theBootstrapIsReadOnly() {
            new CayenneLifeCycle(dataSourceService);

            verify(context, never()).commitChanges();
            verify(context, never()).registerNewObject(any());
        }

        @Test
        @DisplayName("a bootstrap query that returns rows is logged and does not fail activation")
        void logsTheBootstrapRows() {
            Users user = new Users();
            user.setEmail("bootstrap@adeptj.com");
            selectedRows = List.of(user);
            // The select mock is created during activation and reads this field at construction time.

            assertDoesNotThrow(() -> new CayenneLifeCycle(dataSourceService));
        }

        @Test
        @DisplayName("a failing runtime build aborts activation with the original failure")
        void aFailingBuildAbortsActivation() {
            buildFailure = new IllegalStateException("no mapping found for " + MAPPING);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> new CayenneLifeCycle(dataSourceService));

            assertSame(buildFailure, thrown);
        }

        @Test
        @DisplayName("activation never closes the DataSource it was handed")
        void neverClosesTheDataSource() {
            new CayenneLifeCycle(dataSourceService);

            verifyNoInteractions(dataSource);
        }
    }

    @Nested
    @DisplayName("#bindCayenneRepository(CayenneRepository)")
    class Bind {

        private CayenneLifeCycle lifecycle;

        @BeforeEach
        void activate() {
            lifecycle = new CayenneLifeCycle(dataSourceService);
        }

        @Test
        @DisplayName("the runtime is injected into an AbstractCayenneRepository")
        void injectsTheRuntime() {
            TestRepository repository = new TestRepository();

            lifecycle.bindCayenneRepository(repository);

            assertSame(runtime, repository.injected());
        }

        @Test
        @DisplayName("binding seeds exactly four user queries: bootstrap, all, all by expression, one by expression")
        void seedsFourQueries() {
            lifecycle.bindCayenneRepository(new TestRepository());

            assertEquals(4, createdSelects.size());
        }

        @Test
        @DisplayName("both user factories are attempted during binding")
        void attemptsBothUserFactories() {
            lifecycle.bindCayenneRepository(new TestRepository());

            verify(context).registerNewObject(any());
            verify(context).newObject(Users.class);
        }

        @Test
        @DisplayName("both seeded inserts are committed")
        void commitsTheSeededInserts() {
            lifecycle.bindCayenneRepository(new TestRepository());

            verify(context, times(2)).commitChanges();
        }

        @Test
        @DisplayName("a repository which is not a Cayenne one is ignored entirely")
        @SuppressWarnings("unchecked")
        void ignoresForeignRepositories() {
            CayenneRepository<Users> foreign = mock(CayenneRepository.class);

            lifecycle.bindCayenneRepository(foreign);

            verifyNoInteractions(foreign);
            verifyNoInteractions(context);
        }

        @Test
        @DisplayName("SUSPECTED BUG: any other AbstractCayenneRepository dies with a ClassCastException")
        void castsEveryCayenneRepositoryToMyRepository() {
            PlainRepository repository = new PlainRepository();

            assertThrows(ClassCastException.class, () -> lifecycle.bindCayenneRepository(repository));
        }

        @Test
        @DisplayName("SUSPECTED BUG: a failing seed read escapes the bind method and aborts injection")
        void aFailingSeedReadEscapesTheBind() {
            when(runtime.newContext()).thenReturn(context)
                    .thenThrow(new RuntimeException("data store unreachable"));

            assertThrows(RuntimeException.class, () -> lifecycle.bindCayenneRepository(new TestRepository()));
        }

        @Test
        @DisplayName("a failing user creation is swallowed, but the rest of the seed block is skipped")
        void aFailingCreateIsSwallowed() {
            doThrow(new RuntimeException("mapping failure")).when(context).registerNewObject(any());

            assertDoesNotThrow(() -> lifecycle.bindCayenneRepository(new TestRepository()));

            verify(context).registerNewObject(any());
            verify(context, never()).newObject(Users.class);
        }

        @Test
        @DisplayName("null results from the optional reads are tolerated")
        void toleratesNullFromTheOptionalReads() {
            TestRepository repository = new TestRepository();

            assertDoesNotThrow(() -> lifecycle.bindCayenneRepository(repository));

            assertSame(runtime, repository.injected());
        }

        @Test
        @DisplayName("binding a second repository injects the same shared runtime")
        void bindsMultipleRepositories() {
            TestRepository first = new TestRepository();
            TestRepository second = new TestRepository();

            lifecycle.bindCayenneRepository(first);
            lifecycle.bindCayenneRepository(second);

            assertSame(first.injected(), second.injected());
        }

        @Test
        @DisplayName("binding never shuts the runtime down")
        void neverShutsDown() {
            lifecycle.bindCayenneRepository(new TestRepository());

            verify(runtime, never()).shutdown();
        }
    }

    @Nested
    @DisplayName("#unbindCayenneRepository(CayenneRepository)")
    class Unbind {

        private CayenneLifeCycle lifecycle;

        @BeforeEach
        void activate() {
            lifecycle = new CayenneLifeCycle(dataSourceService);
        }

        @Test
        @DisplayName("the injected runtime is taken away again")
        void nullsTheInjectedRuntime() {
            TestRepository repository = new TestRepository();
            lifecycle.bindCayenneRepository(repository);

            lifecycle.unbindCayenneRepository(repository);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, repository::injected);

            assertEquals(RUNTIME_MISSING_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("a repository which is not a Cayenne one is ignored")
        @SuppressWarnings("unchecked")
        void ignoresForeignRepositories() {
            CayenneRepository<Users> foreign = mock(CayenneRepository.class);

            assertDoesNotThrow(() -> lifecycle.unbindCayenneRepository(foreign));

            verifyNoInteractions(foreign);
        }

        @Test
        @DisplayName("unbinding a repository that was never bound is harmless")
        void unbindWithoutBind() {
            PlainRepository repository = new PlainRepository();

            assertDoesNotThrow(() -> lifecycle.unbindCayenneRepository(repository));

            assertThrows(IllegalArgumentException.class, repository::injected);
        }

        @Test
        @DisplayName("unbinding never shuts the shared runtime down")
        void neverShutsDown() {
            TestRepository repository = new TestRepository();
            lifecycle.bindCayenneRepository(repository);

            lifecycle.unbindCayenneRepository(repository);

            verify(runtime, never()).shutdown();
        }

        @Test
        @DisplayName("unbinding twice is harmless")
        void unbindTwice() {
            TestRepository repository = new TestRepository();
            lifecycle.bindCayenneRepository(repository);

            lifecycle.unbindCayenneRepository(repository);
            lifecycle.unbindCayenneRepository(repository);

            assertThrows(IllegalArgumentException.class, repository::injected);
        }
    }

    @Nested
    @DisplayName("#stop()")
    class Deactivation {

        private CayenneLifeCycle lifecycle;

        @BeforeEach
        void activate() {
            lifecycle = new CayenneLifeCycle(dataSourceService);
        }

        @Test
        @DisplayName("the runtime is shut down")
        void shutsTheRuntimeDown() {
            lifecycle.stop();

            verify(runtime).shutdown();
        }

        @Test
        @DisplayName("SUSPECTED BUG: stop() is not idempotent, every call shuts the runtime down again")
        void stopIsNotIdempotent() {
            lifecycle.stop();
            lifecycle.stop();

            verify(runtime, times(2)).shutdown();
        }

        @Test
        @DisplayName("deactivation does not close the DataSource, its own service owns it")
        void leavesTheDataSourceAlone() {
            lifecycle.stop();

            verifyNoInteractions(dataSource);
        }

        @Test
        @DisplayName("stop() does not unbind the repositories it wired")
        void leavesBoundRepositoriesAlone() {
            TestRepository repository = new TestRepository();
            lifecycle.bindCayenneRepository(repository);

            lifecycle.stop();

            assertSame(runtime, repository.injected());
        }
    }
}
