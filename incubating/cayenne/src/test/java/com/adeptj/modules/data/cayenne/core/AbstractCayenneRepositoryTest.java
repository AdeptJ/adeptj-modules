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

package com.adeptj.modules.data.cayenne.core;

import com.adeptj.modules.data.cayenne.CayenneRepository;
import com.adeptj.modules.data.cayenne.model.Address;
import com.adeptj.modules.data.cayenne.model.Users;
import org.apache.cayenne.ObjectContext;
import org.apache.cayenne.configuration.server.ServerRuntime;
import org.apache.cayenne.exp.Expression;
import org.apache.cayenne.query.ObjectSelect;
import org.apache.cayenne.query.SelectById;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AbstractCayenneRepository}.
 *
 * <p>Neither Cayenne nor a database is involved. The {@link ServerRuntime} and its {@link ObjectContext} are mocks
 * and the queries the repository builds ({@link ObjectSelect}, {@link SelectById}) are intercepted at construction
 * time, which turns the entity type, the qualifier expression and the context handed to Cayenne into observable
 * assertions.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@SuppressWarnings({"rawtypes", "unchecked"})
@DisplayName("AbstractCayenneRepository")
class AbstractCayenneRepositoryTest {

    private static final String RUNTIME_MISSING_MESSAGE = "Cayenne ServerRuntime is null!!";

    @Mock
    private ServerRuntime runtime;

    @Mock
    private ObjectContext context;

    private final List<ObjectSelect> createdSelects = new ArrayList<>();

    private final List<SelectById> createdSelectByIds = new ArrayList<>();

    /**
     * What the next intercepted {@code ObjectSelect#select} call returns.
     */
    private List<Object> selectedRows;

    /**
     * What the next intercepted {@code selectOne} call returns.
     */
    private Object singleRow;

    private MockedConstruction<ObjectSelect> selectQueries;

    private MockedConstruction<SelectById> byIdQueries;

    private TestCayenneRepository repository;

    @BeforeEach
    void wireTheRepository() {
        repository = new TestCayenneRepository();
        repository.setCayenne(runtime);
        when(runtime.newContext()).thenReturn(context);
        // The production code chains query(..).entityType(..).where(..), so the builder links have to hand
        // back the mock itself while the terminal select stays programmable per test.
        selectQueries = mockConstruction(ObjectSelect.class, (query, info) -> {
            createdSelects.add(query);
            when(query.entityType(any(Class.class))).thenReturn(query);
            when(query.where(any(Expression.class))).thenReturn(query);
            when(query.select(any())).thenReturn(selectedRows);
            when(query.selectOne(any())).thenReturn(singleRow);
        });
        byIdQueries = mockConstruction(SelectById.class, (query, info) -> {
            createdSelectByIds.add(query);
            when(query.selectOne(any())).thenReturn(singleRow);
        });
    }

    @AfterEach
    void releaseTheQueryInterceptors() {
        selectQueries.close();
        byIdQueries.close();
    }

    /**
     * The last intercepted {@code ObjectSelect}: also the one the repository just executed.
     */
    private ObjectSelect lastSelect() {
        return createdSelects.get(createdSelects.size() - 1);
    }

    private SelectById lastSelectById() {
        return createdSelectByIds.get(createdSelectByIds.size() - 1);
    }

    private Users user(String email) {
        Users user = new Users();
        user.setEmail(email);
        return user;
    }

    /**
     * Exposes the protected collaborators of the repository under test to this package.
     */
    static class TestCayenneRepository extends AbstractCayenneRepository<Users> {

        ServerRuntime exposedRuntime() {
            return getCayenne();
        }

        ObjectContext exposedContext() {
            return newContext();
        }
    }

    /**
     * Proves that the {@code Class} arguments, not the type parameter, drive Cayenne.
     */
    static class TestAddressRepository extends AbstractCayenneRepository<Address> {
    }

    @Nested
    @DisplayName("runtime wiring")
    class RuntimeWiring {

        @Test
        @DisplayName("an unwired repository refuses to work with a precise message")
        void guardRejectsAMissingRuntime() {
            TestCayenneRepository unwired = new TestCayenneRepository();

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, unwired::exposedRuntime);

            assertEquals(RUNTIME_MISSING_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("the guard also protects newContext(), so no method can NPE")
        void guardProtectsNewContext() {
            TestCayenneRepository unwired = new TestCayenneRepository();

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, unwired::exposedContext);

            assertEquals(RUNTIME_MISSING_MESSAGE, thrown.getMessage());
        }

        @ParameterizedTest(name = "{0} hits the guard before Cayenne is touched")
        @ValueSource(strings = {"insert", "findAll", "findById", "deleteById"})
        void everyOperationIsGuarded(String operation) {
            TestCayenneRepository unwired = new TestCayenneRepository();

            switch (operation) {
                case "insert" -> assertThrows(IllegalArgumentException.class, () -> unwired.insert(new Users()));
                case "findAll" -> assertThrows(IllegalArgumentException.class, () -> unwired.findAll(Users.class));
                case "findById" ->
                        assertThrows(IllegalArgumentException.class, () -> unwired.findById(1, Users.class));
                default -> assertThrows(IllegalArgumentException.class, () -> unwired.deleteById(1, Users.class));
            }

            verifyNoInteractions(context);
        }

        @Test
        @DisplayName("the injected runtime is handed out unwrapped")
        void theRuntimeIsHandedOutUnwrapped() {
            assertSame(runtime, repository.exposedRuntime());
        }

        @Test
        @DisplayName("SUSPECTED BUG: setCayenne(null) is accepted, silently disabling the repository")
        void theSetterAcceptsNull() {
            repository.setCayenne(null);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, repository::exposedRuntime);

            assertEquals(RUNTIME_MISSING_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("the runtime can be swapped and every later call uses the new one")
        void theRuntimeCanBeReplaced() {
            ServerRuntime replacement = mock(ServerRuntime.class);
            when(replacement.newContext()).thenReturn(mock(ObjectContext.class));

            repository.setCayenne(replacement);
            repository.findAll(Users.class);

            verify(replacement).newContext();
            verify(runtime, never()).newContext();
        }

        @Test
        @DisplayName("a context is requested from the runtime on every call, never cached")
        void aFreshContextIsRequestedPerCall() {
            when(runtime.newContext()).thenReturn(context, mock(ObjectContext.class));

            repository.findAll(Users.class);
            repository.findAll(Users.class);

            verify(runtime, times(2)).newContext();
        }

        @Test
        @DisplayName("newContext() returns exactly what the runtime produced")
        void newContextDelegatesToTheRuntime() {
            assertSame(context, repository.exposedContext());
        }
    }

    @Nested
    @DisplayName("#insert(T)")
    class InsertEntity {

        @Test
        @DisplayName("the entity is registered and the context committed, in that order")
        void registersThenCommits() {
            Users user = user("john@adeptj.com");

            Users returned = repository.insert(user);

            assertSame(user, returned);
            var order = inOrder(context);
            order.verify(context).registerNewObject(user);
            order.verify(context).commitChanges();
        }

        @Test
        @DisplayName("exactly one context is used for register plus commit")
        void usesASingleContext() {
            repository.insert(user("a@adeptj.com"));

            verify(runtime, times(1)).newContext();
        }

        @Test
        @DisplayName("a failed registration never reaches the commit")
        void aFailedRegistrationAbortsTheCommit() {
            Users user = user("a@adeptj.com");
            RuntimeException failure = new RuntimeException("mapping failure");
            doThrow(failure).when(context).registerNewObject(user);

            RuntimeException thrown = assertThrows(RuntimeException.class, () -> repository.insert(user));

            assertSame(failure, thrown);
            verify(context, never()).commitChanges();
        }

        @Test
        @DisplayName("a failed commit propagates out of the repository")
        void aFailedCommitPropagates() {
            RuntimeException failure = new RuntimeException("data store down");
            doThrow(failure).when(context).commitChanges();

            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> repository.insert(user("a@adeptj.com")));

            assertSame(failure, thrown);
        }
    }

    @Nested
    @DisplayName("#insert(Class, Consumer)")
    class InsertWithConsumer {

        @Test
        @DisplayName("the object Cayenne created is what gets returned")
        void returnsTheObjectCayenneCreated() {
            Users created = user("created@adeptj.com");
            when(context.newObject(Users.class)).thenReturn(created);

            assertSame(created, repository.insert(Users.class, user -> {
            }));
        }

        @Test
        @DisplayName("the consumer is handed the very object Cayenne created")
        void theConsumerSeesTheNewObject() {
            Users created = user("created@adeptj.com");
            when(context.newObject(Users.class)).thenReturn(created);
            AtomicReference<Users> seen = new AtomicReference<>();

            repository.insert(Users.class, seen::set);

            assertSame(created, seen.get());
        }

        @Test
        @DisplayName("the class argument, not the type parameter, decides what Cayenne creates")
        void theClassArgumentDrivesCayenne() {
            TestAddressRepository addressRepository = new TestAddressRepository();
            addressRepository.setCayenne(runtime);
            Address created = new Address();
            when(context.newObject(Address.class)).thenReturn(created);

            addressRepository.insert(Address.class, address -> address.setCity("Bengaluru"));

            verify(context).newObject(Address.class);
            verify(context, never()).newObject(Users.class);
            assertEquals("Bengaluru", created.getCity());
        }

        @Test
        @DisplayName("the consumer runs before the commit")
        void theConsumerRunsBeforeTheCommit() {
            when(context.newObject(Users.class)).thenReturn(user("a@adeptj.com"));

            repository.insert(Users.class, user -> user.setFirstName("John"));

            var order = inOrder(context);
            order.verify(context).newObject(Users.class);
            order.verify(context).commitChanges();
        }

        @Test
        @DisplayName("a throwing consumer aborts the commit and the failure propagates unchanged")
        void aThrowingConsumerAbortsTheCommit() {
            when(context.newObject(Users.class)).thenReturn(user("a@adeptj.com"));
            IllegalStateException failure = new IllegalStateException("validation failed");

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.insert(Users.class, user -> {
                        throw failure;
                    }));

            assertSame(failure, thrown);
            verify(context, never()).commitChanges();
        }

        @Test
        @DisplayName("SUSPECTED BUG: what Cayenne hands out is never null checked")
        void aNullNewObjectIsHandedToTheConsumer() {
            AtomicReference<Users> seen = new AtomicReference<>(user("placeholder"));

            assertNull(repository.insert(Users.class, seen::set));
            assertNull(seen.get());
            verify(context).commitChanges();
        }
    }

    @Nested
    @DisplayName("#updateById(Object, Class, Consumer)")
    class UpdateById {

        @Test
        @DisplayName("the loaded record is mutated and committed")
        void mutatesAndCommits() {
            Users stored = user("stored@adeptj.com");
            singleRow = stored;

            Users returned = repository.updateById(7, Users.class, user -> user.setFirstName("John"));

            assertSame(stored, returned);
            assertEquals("John", stored.getFirstName());
            verify(context).commitChanges();
            verify(lastSelectById()).selectOne(context);
        }

        @Test
        @DisplayName("the record is loaded through a context of the injected runtime")
        void theReadUsesAContextOfTheRuntime() {
            singleRow = user("stored@adeptj.com");

            repository.updateById(7, Users.class, user -> {
            });

            verify(runtime).newContext();
            verify(lastSelectById()).selectOne(context);
        }

        @Test
        @DisplayName("a missing record reports the entity and the id")
        void reportsAMissingRecord() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.updateById(7, Users.class, user -> user.setFirstName("John")));

            assertEquals("No record found for entity (com.adeptj.modules.data.cayenne.model.Users) with id (7)",
                    thrown.getMessage());
        }

        @ParameterizedTest(name = "id {0} is echoed verbatim in the failure message")
        @CsvSource(delimiter = '|', value = {"1", "42", "-3", "abc", "0"})
        void theIdIsEchoedInTheMessage(String id) {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.updateById(id, Users.class, user -> {
                    }));

            assertEquals("No record found for entity (com.adeptj.modules.data.cayenne.model.Users) with id ("
                    + id + ")", thrown.getMessage());
        }

        @Test
        @DisplayName("a missing record never commits and never calls the consumer")
        void aMissingRecordDoesNotCommit() {
            AtomicInteger calls = new AtomicInteger();

            assertThrows(IllegalStateException.class,
                    () -> repository.updateById(7, Users.class, user -> calls.incrementAndGet()));

            assertEquals(0, calls.get());
            verify(context, never()).commitChanges();
        }

        @Test
        @DisplayName("a throwing consumer aborts the commit")
        void aThrowingConsumerAbortsTheCommit() {
            singleRow = user("stored@adeptj.com");
            IllegalStateException failure = new IllegalStateException("validation failed");

            assertThrows(IllegalStateException.class, () -> repository.updateById(7, Users.class, user -> {
                throw failure;
            }));

            verify(context, never()).commitChanges();
        }

        @Test
        @DisplayName("exactly one SelectById query is built per attempt")
        void buildsOneQueryPerAttempt() {
            singleRow = user("stored@adeptj.com");

            repository.updateById(1, Users.class, user -> {
            });

            assertEquals(1, createdSelectByIds.size());
        }
    }

    @Nested
    @DisplayName("#updateByExpression(Class, Expression, Consumer)")
    class UpdateByExpression {

        private final Expression expression = Users.EMAIL.eq("john.doe@johndoe.com");

        @Test
        @DisplayName("the expression becomes the qualifier of the select")
        void theExpressionBecomesTheQualifier() {
            singleRow = user("john.doe@johndoe.com");

            repository.updateByExpression(Users.class, expression, user -> {
            });

            verify(lastSelect()).entityType(Users.class);
            verify(lastSelect()).where(same(expression));
        }

        @Test
        @DisplayName("the loaded record is mutated and committed")
        void mutatesAndCommits() {
            Users stored = user("john.doe@johndoe.com");
            singleRow = stored;

            assertSame(stored, repository.updateByExpression(Users.class, expression,
                    user -> user.setLastName("Doe")));

            assertEquals("Doe", stored.getLastName());
            verify(context).commitChanges();
        }

        @Test
        @DisplayName("a missing record reports the entity and the expression")
        void reportsAMissingRecord() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.updateByExpression(Users.class, expression, user -> {
                    }));

            assertTrue(thrown.getMessage().startsWith("No record found for entity "
                    + "(com.adeptj.modules.data.cayenne.model.Users) with expression ("), thrown.getMessage());
            assertTrue(thrown.getMessage().contains("john.doe@johndoe.com"), thrown.getMessage());
        }

        @Test
        @DisplayName("a missing record never commits")
        void aMissingRecordDoesNotCommit() {
            assertThrows(IllegalStateException.class,
                    () -> repository.updateByExpression(Users.class, expression, user -> {
                    }));

            verify(context, never()).commitChanges();
        }

        @Test
        @DisplayName("the select is executed on a context of the injected runtime")
        void theReadUsesTheContext() {
            singleRow = user("john.doe@johndoe.com");

            repository.updateByExpression(Users.class, expression, user -> {
            });

            verify(lastSelect()).selectOne(context);
        }

        @Test
        @DisplayName("a throwing consumer aborts the commit")
        void aThrowingConsumerAbortsTheCommit() {
            singleRow = user("john.doe@johndoe.com");

            assertThrows(IllegalStateException.class,
                    () -> repository.updateByExpression(Users.class, expression, user -> {
                        throw new IllegalStateException("validation failed");
                    }));

            verify(context, never()).commitChanges();
        }
    }

    @Nested
    @DisplayName("#findById(Object, Class)")
    class FindById {

        @Test
        @DisplayName("returns the record Cayenne selected")
        void returnsTheSelectedRecord() {
            Users stored = user("stored@adeptj.com");
            singleRow = stored;

            assertSame(stored, repository.findById(7, Users.class));
        }

        @Test
        @DisplayName("a miss is reported as null, not as an exception")
        void aMissIsNull() {
            assertNull(repository.findById(404, Users.class));
        }

        @Test
        @DisplayName("exactly one SelectById query is built per call")
        void buildsOneQueryPerCall() {
            repository.findById(1, Users.class);
            repository.findById(2, Users.class);

            assertEquals(2, createdSelectByIds.size());
        }

        @Test
        @DisplayName("a read never registers, deletes or commits")
        void readsAreSideEffectFree() {
            repository.findById(7, Users.class);

            verify(context, never()).commitChanges();
            verify(context, never()).registerNewObject(any());
            verify(context, never()).deleteObject(any());
        }
    }

    @Nested
    @DisplayName("#findOneByExpression(Class, Expression)")
    class FindOneByExpression {

        private final Expression expression = Users.FIRST_NAME.eq("John");

        @Test
        @DisplayName("returns the single match")
        void returnsTheMatch() {
            Users stored = user("john@adeptj.com");
            singleRow = stored;

            assertSame(stored, repository.findOneByExpression(Users.class, expression));
        }

        @Test
        @DisplayName("the entity type and the expression are both pushed into the query")
        void theQueryIsBuiltFromTheArguments() {
            repository.findOneByExpression(Users.class, expression);

            verify(lastSelect()).entityType(Users.class);
            verify(lastSelect()).where(same(expression));
            verify(lastSelect()).selectOne(context);
        }

        @Test
        @DisplayName("a miss is reported as null")
        void aMissIsNull() {
            assertNull(repository.findOneByExpression(Users.class, expression));
        }
    }

    @Nested
    @DisplayName("#findManyByExpression(Class, Expression)")
    class FindManyByExpression {

        private final Expression expression = Users.FIRST_NAME.like("John%");

        @Test
        @DisplayName("returns every match in the order Cayenne produced them")
        void returnsEveryMatch() {
            Users first = user("one@adeptj.com");
            Users second = user("two@adeptj.com");
            selectedRows = List.of(first, second);

            assertEquals(List.of(first, second), repository.findManyByExpression(Users.class, expression));
        }

        @Test
        @DisplayName("an empty result is passed through, not turned into null")
        void emptyResultsArePassedThrough() {
            selectedRows = List.of();

            assertEquals(List.of(), repository.findManyByExpression(Users.class, expression));
        }

        @Test
        @DisplayName("the same expression instance reaches the query")
        void theExpressionIsNotCopied() {
            repository.findManyByExpression(Users.class, expression);

            verify(lastSelect()).where(same(expression));
            verify(lastSelect()).select(context);
        }
    }

    @Nested
    @DisplayName("#findAll(Class)")
    class FindAll {

        @Test
        @DisplayName("selects every row of the entity")
        void selectsEveryRow() {
            Users stored = user("stored@adeptj.com");
            selectedRows = List.of(stored);

            assertEquals(List.of(stored), repository.findAll(Users.class));
            verify(lastSelect()).entityType(Users.class);
            verify(lastSelect()).select(context);
        }

        @Test
        @DisplayName("no qualifier is added at all")
        void addsNoQualifier() {
            repository.findAll(Users.class);

            verify(lastSelect(), never()).where(any(Expression.class));
        }

        @Test
        @DisplayName("a null result from Cayenne is passed through as null")
        void aNullResultIsPassedThrough() {
            assertNull(repository.findAll(Users.class));
        }
    }

    @Nested
    @DisplayName("#deleteById(Object, Class)")
    class DeleteById {

        @Test
        @DisplayName("the loaded record is deleted and then committed")
        void deletesThenCommits() {
            Users stored = user("stored@adeptj.com");
            singleRow = stored;

            repository.deleteById(7, Users.class);

            var order = inOrder(context);
            order.verify(context).deleteObject(stored);
            order.verify(context).commitChanges();
        }

        @Test
        @DisplayName("the deleted object is exactly the one Cayenne returned")
        void deletesTheSelectedObject() {
            Users stored = user("stored@adeptj.com");
            singleRow = stored;

            repository.deleteById(7, Users.class);

            verify(context).deleteObject(same(stored));
        }

        @Test
        @DisplayName("a missing record reports the entity and the id")
        void reportsAMissingRecord() {
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.deleteById(404, Users.class));

            assertEquals("No record found for entity (com.adeptj.modules.data.cayenne.model.Users) "
                    + "with id (404)", thrown.getMessage());
        }

        @Test
        @DisplayName("a missing record deletes nothing and commits nothing")
        void aMissingRecordDeletesNothing() {
            assertThrows(IllegalStateException.class, () -> repository.deleteById(404, Users.class));

            verify(context, never()).deleteObject(any());
            verify(context, never()).commitChanges();
        }

        @Test
        @DisplayName("a failed commit propagates after the delete was queued")
        void aFailedCommitPropagates() {
            Users stored = user("stored@adeptj.com");
            singleRow = stored;
            doThrow(new RuntimeException("constraint violated")).when(context).commitChanges();

            assertThrows(RuntimeException.class, () -> repository.deleteById(7, Users.class));

            verify(context).deleteObject(stored);
        }
    }

    @Nested
    @DisplayName("#doInCayenne")
    class DoInCayenne {

        @Test
        @DisplayName("the function receives the injected runtime and its result is returned verbatim")
        void theFunctionSeesTheRuntime() {
            AtomicReference<ServerRuntime> seen = new AtomicReference<>();
            Function<ServerRuntime, String> function = cayenne -> {
                seen.set(cayenne);
                return "result";
            };

            assertEquals("result", repository.doInCayenne(function));
            assertSame(runtime, seen.get());
        }

        @Test
        @DisplayName("the consumer receives the injected runtime")
        void theConsumerSeesTheRuntime() {
            AtomicReference<ServerRuntime> seen = new AtomicReference<>();
            Consumer<ServerRuntime> consumer = seen::set;

            repository.doInCayenne(consumer);

            assertSame(runtime, seen.get());
        }

        @Test
        @DisplayName("a null result from the function is returned as null")
        void aNullResultIsReturnedAsNull() {
            Function<ServerRuntime, String> function = cayenne -> null;

            assertNull(repository.doInCayenne(function));
        }

        @Test
        @DisplayName("failures inside the function propagate unchanged")
        void functionFailuresPropagate() {
            RuntimeException failure = new RuntimeException("query failed");

            RuntimeException thrown = assertThrows(RuntimeException.class,
                    () -> repository.doInCayenne((Function<ServerRuntime, String>) cayenne -> {
                        throw failure;
                    }));

            assertSame(failure, thrown);
        }

        @Test
        @DisplayName("failures inside the consumer propagate unchanged")
        void consumerFailuresPropagate() {
            RuntimeException failure = new RuntimeException("query failed");
            Consumer<ServerRuntime> consumer = cayenne -> {
                throw failure;
            };

            assertSame(failure, assertThrows(RuntimeException.class, () -> repository.doInCayenne(consumer)));
        }

        @Test
        @DisplayName("both overloads are guarded when the runtime is missing")
        void bothOverloadsAreGuarded() {
            TestCayenneRepository unwired = new TestCayenneRepository();

            assertThrows(IllegalArgumentException.class,
                    () -> unwired.doInCayenne((Function<ServerRuntime, String>) cayenne -> "x"));
            assertThrows(IllegalArgumentException.class,
                    () -> unwired.doInCayenne((Consumer<ServerRuntime>) cayenne -> {
                    }));
        }

        @Test
        @DisplayName("doInCayenne opens no context and commits nothing by itself")
        void opensNoContext() {
            repository.doInCayenne((Function<ServerRuntime, String>) cayenne -> "x");

            verify(runtime, never()).newContext();
            verifyNoInteractions(context);
        }
    }

    @Nested
    @DisplayName("class contract")
    class Contract {

        @Test
        @DisplayName("it is the abstract implementation of the CayenneRepository contract")
        void implementsTheRepositoryContract() {
            assertInstanceOf(CayenneRepository.class, repository);
            assertTrue(Modifier.isAbstract(AbstractCayenneRepository.class.getModifiers()));
        }

        @Test
        @DisplayName("SUSPECTED BUG: the type parameter is decorative, every operation needs the class again")
        void theTypeParameterIsNeverConsulted() {
            TestAddressRepository addressRepository = new TestAddressRepository();
            addressRepository.setCayenne(runtime);

            addressRepository.findAll(Address.class);

            verify(lastSelect()).entityType(Address.class);
            verify(runtime).newContext();
        }

        @Test
        @DisplayName("the same read twice builds two independent query instances")
        void queriesAreNotReused() {
            repository.findById(1, Users.class);
            repository.findById(1, Users.class);

            assertEquals(2, createdSelectByIds.size());
            assertNotSame(createdSelectByIds.get(0), createdSelectByIds.get(1));
        }
    }
}
