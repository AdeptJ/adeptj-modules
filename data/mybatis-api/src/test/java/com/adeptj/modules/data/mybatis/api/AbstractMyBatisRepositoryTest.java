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

package com.adeptj.modules.data.mybatis.api;

import org.apache.ibatis.exceptions.PersistenceException;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link AbstractMyBatisRepository}, the convenience base class every consumer repository extends.
 *
 * <p>Everything is driven through a mocked {@link SqlSessionFactory} that hands out a mocked
 * {@link SqlSession}, so the contract under test is exactly the one this class owns: which SqlSession method
 * each repository method calls, whether the write methods commit, whether the read methods do not, and
 * whether the session is closed even when the work fails. No database is involved.</p>
 */
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AbstractMyBatisRepository")
class AbstractMyBatisRepositoryTest {

    private static final String STATEMENT = "com.adeptj.modules.data.mybatis.api.UserMapper.selectById";

    private static final String LIST_STATEMENT = "com.adeptj.modules.data.mybatis.api.UserMapper.selectAll";

    private static final String NULL_FACTORY = "SqlSessionFactory is null!";

    private SqlSessionFactory factory;

    private SqlSession session;

    private TestRepository repository;

    private final User rakesh = new User(1L, "Rakesh");

    @BeforeEach
    void setUp() {
        factory = mock(SqlSessionFactory.class);
        session = mock(SqlSession.class);
        when(factory.openSession()).thenReturn(session);
        repository = new TestRepository();
        repository.setSessionFactory(factory);
    }

    private UserMapper userMapper() {
        UserMapper mapper = mock(UserMapper.class);
        when(session.getMapper(UserMapper.class)).thenReturn(mapper);
        return mapper;
    }

    private AuditMapper auditMapper() {
        AuditMapper mapper = mock(AuditMapper.class);
        when(session.getMapper(AuditMapper.class)).thenReturn(mapper);
        return mapper;
    }

    @Nested
    @DisplayName("the session factory")
    class SessionFactoryAccess {

        @Test
        @DisplayName("an unbound repository refuses to work with exactly this message")
        void unsetFactoryThrows() {
            TestRepository unbound = new TestRepository();

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    unbound::exposedSessionFactory);

            assertEquals(NULL_FACTORY, thrown.getMessage());
        }

        @Test
        @DisplayName("setSessionFactory is the seam the lifecycle uses, and it accepts null")
        void setterAcceptsNull() {
            assertSame(factory, repository.exposedSessionFactory());

            repository.setSessionFactory(null);

            assertEquals(NULL_FACTORY,
                    assertThrows(IllegalStateException.class, repository::exposedSessionFactory).getMessage());
        }

        @Test
        @DisplayName("the setter performs no validation of any kind")
        void setterDoesNotValidate() {
            assertDoesNotThrow(() -> repository.setSessionFactory(null));
            assertDoesNotThrow(() -> repository.setSessionFactory(mock(SqlSessionFactory.class)));
        }

        @ParameterizedTest(name = "{0} fails before any session is opened")
        @CsvSource({"findById", "findAll", "insert", "update", "deleteById", "doInSession"})
        @DisplayName("every operation fails on an unbound repository, and the factory is never touched")
        void everyOperationNeedsTheFactory(String operation) {
            TestRepository unbound = new TestRepository();

            assertThrows(IllegalStateException.class, () -> run(unbound, operation));

            verifyNoInteractions(factory);
        }

        private void run(TestRepository target, String operation) {
            switch (operation) {
                case "findById" -> target.findById(STATEMENT, 1L);
                case "findAll" -> target.findAll(LIST_STATEMENT);
                case "insert" -> target.insert(STATEMENT, new User());
                case "update" -> target.update(STATEMENT, new User());
                case "deleteById" -> target.deleteById(STATEMENT, 1L);
                default -> target.doInSession(Function.identity());
            }
        }

        @Test
        @DisplayName("the getter is protected, so only subclasses and this package can reach it")
        void getterIsProtected() throws Exception {
            var getter = AbstractMyBatisRepository.class.getDeclaredMethod("getSessionFactory");

            assertTrue(java.lang.reflect.Modifier.isProtected(getter.getModifiers()));
            assertEquals(SqlSessionFactory.class, getter.getReturnType());
        }

        @Test
        @DisplayName("the factory field is private and not final, which is what makes rebinding possible")
        void factoryFieldIsNotFinal() throws Exception {
            var field = AbstractMyBatisRepository.class.getDeclaredField("sessionFactory");

            assertTrue(java.lang.reflect.Modifier.isPrivate(field.getModifiers()));
            assertTrue(!java.lang.reflect.Modifier.isFinal(field.getModifiers()),
                    "a final field could not be reset by unbindMyBatisRepository");
        }
    }

    @Nested
    @DisplayName("reads")
    class Reads {

        @Test
        @DisplayName("findById(String, ID) is a selectOne with the statement and the id")
        void findByIdByStatement() {
            when(session.selectOne(STATEMENT, 7L)).thenReturn(rakesh);

            User found = repository.findById(STATEMENT, 7L);

            assertSame(rakesh, found);
            verify(session).selectOne(STATEMENT, 7L);
        }

        @Test
        @DisplayName("findById(String, ID) returns whatever the driver returns, null included")
        void findByIdMayReturnNull() {
            assertNull(repository.findById(STATEMENT, 404L));
        }

        @Test
        @DisplayName("findById(mapper, ID) goes through the mapper rather than a statement id")
        void findByIdByMapper() {
            UserMapper mapper = userMapper();
            when(mapper.findById(7L)).thenReturn(rakesh);

            assertSame(rakesh, repository.findById(UserMapper.class, 7L));

            verify(session).getMapper(UserMapper.class);
            verify(mapper).findById(7L);
            verify(session, never()).selectOne(anyString(), any());
        }

        @Test
        @DisplayName("the mapper passed in is the mapper that is looked up, not some other one")
        void theRightMapperIsUsed() {
            UserMapper users = userMapper();
            AuditMapper audits = auditMapper();
            when(audits.findById(9L)).thenReturn(new User(9L, "Audit"));

            repository.findById(AuditMapper.class, 9L);

            verify(session).getMapper(AuditMapper.class);
            verify(session, never()).getMapper(UserMapper.class);
            verify(users, never()).findById(9L);
            verify(audits).findById(9L);
        }

        @Test
        @DisplayName("findOne hands the very same map to the mapper")
        void findOnePassesTheMapThrough() {
            UserMapper mapper = userMapper();
            Map<String, Object> params = Map.of("name", "Rakesh");
            when(mapper.findOne(params)).thenReturn(rakesh);

            assertSame(rakesh, repository.findOne(UserMapper.class, params));

            ArgumentCaptor<Map<String, Object>> captured = ArgumentCaptor.captor();
            verify(mapper).findOne(captured.capture());
            assertSame(params, captured.getValue());
        }

        @Test
        @DisplayName("findAll(String) is a selectList with only the statement")
        void findAllByStatement() {
            when(session.selectList(LIST_STATEMENT)).thenReturn(List.of(rakesh));

            List<User> all = repository.findAll(LIST_STATEMENT);

            assertEquals(1, all.size());
            assertSame(rakesh, all.get(0));
            verify(session).selectList(LIST_STATEMENT);
        }

        @Test
        @DisplayName("findAll(mapper) goes through the mapper")
        void findAllByMapper() {
            UserMapper mapper = userMapper();
            when(mapper.findAll()).thenReturn(List.of(rakesh));

            assertEquals(List.of(rakesh), repository.findAll(UserMapper.class));

            verify(mapper).findAll();
            verify(session, never()).selectList(anyString());
        }

        @ParameterizedTest(name = "{0} does not commit")
        @CsvSource(delimiter = '|', value = {"findById(statement, id)", "findById(mapper, id)", "findOne",
                "findAll(statement)", "findAll(mapper)"})
        @DisplayName("no read commits, so a read-only call cannot end a transaction early")
        void readsDoNotCommit(String operation) {
            runRead(operation);

            verify(session, never()).commit();
        }

        private void runRead(String operation) {
            // the mapper-based methods need the mapper stubbed, or getMapper would hand back null
            userMapper();
            switch (operation) {
                case "findById(statement, id)" -> repository.findById(STATEMENT, 1L);
                case "findById(mapper, id)" -> repository.findById(UserMapper.class, 1L);
                case "findOne" -> repository.findOne(UserMapper.class, Map.of("a", 1));
                case "findAll(statement)" -> repository.findAll(LIST_STATEMENT);
                default -> repository.findAll(UserMapper.class);
            }
        }

        @Test
        @DisplayName("a read still opens exactly one session and closes it")
        void readsOpenAndCloseOneSession() {
            repository.findById(STATEMENT, 1L);

            verify(factory, times(1)).openSession();
            verify(session).close();
        }

        @Test
        @DisplayName("a mapper read also closes the session it borrowed the mapper from")
        void mapperReadsCloseTheSession() {
            userMapper();

            repository.findById(UserMapper.class, 1L);

            verify(session).close();
        }
    }

    @Nested
    @DisplayName("writes")
    class Writes {

        @Test
        @DisplayName("insert(String, T) inserts and then commits")
        void insertByStatement() {
            repository.insert(STATEMENT, rakesh);

            InOrder inOrder = inOrder(session);
            inOrder.verify(session).insert(STATEMENT, rakesh);
            inOrder.verify(session).commit();
            inOrder.verify(session).close();
        }

        @Test
        @DisplayName("insert(mapper, T) goes through the mapper and then commits")
        void insertByMapper() {
            UserMapper mapper = userMapper();

            repository.insert(UserMapper.class, rakesh);

            verify(mapper).insert(rakesh);
            verify(session).commit();
            verify(session, never()).insert(anyString(), any());
        }

        @Test
        @DisplayName("update(String, T) updates and then commits")
        void updateByStatement() {
            repository.update(STATEMENT, rakesh);

            InOrder inOrder = inOrder(session);
            inOrder.verify(session).update(STATEMENT, rakesh);
            inOrder.verify(session).commit();
        }

        @Test
        @DisplayName("update(mapper, T) goes through the mapper and then commits")
        void updateByMapper() {
            UserMapper mapper = userMapper();

            repository.update(UserMapper.class, rakesh);

            verify(mapper).update(rakesh);
            verify(session).commit();
            verify(session, never()).update(anyString(), any());
        }

        @Test
        @DisplayName("deleteById(String, ID) deletes and then commits")
        void deleteByIdByStatement() {
            repository.deleteById(STATEMENT, 7L);

            InOrder inOrder = inOrder(session);
            inOrder.verify(session).delete(STATEMENT, 7L);
            inOrder.verify(session).commit();
        }

        @Test
        @DisplayName("deleteById(mapper, ID) goes through the mapper and then commits")
        void deleteByIdByMapper() {
            UserMapper mapper = userMapper();

            repository.deleteById(UserMapper.class, 7L);

            verify(mapper).deleteById(7L);
            verify(session).commit();
            verify(session, never()).delete(anyString(), any());
        }

        @ParameterizedTest(name = "{0} commits exactly once")
        @CsvSource(delimiter = '|', value = {"insert(statement, entity)", "insert(mapper, entity)",
                "update(statement, entity)", "update(mapper, entity)", "deleteById(statement, id)",
                "deleteById(mapper, id)"})
        @DisplayName("every write commits exactly once, and the session is opened exactly once")
        void writesCommitOnce(String operation) {
            userMapper();
            runWrite(operation);

            verify(session, times(1)).commit();
            verify(factory, times(1)).openSession();
            verify(session, times(1)).close();
        }

        private void runWrite(String operation) {
            switch (operation) {
                case "insert(statement, entity)" -> repository.insert(STATEMENT, rakesh);
                case "insert(mapper, entity)" -> repository.insert(UserMapper.class, rakesh);
                case "update(statement, entity)" -> repository.update(STATEMENT, rakesh);
                case "update(mapper, entity)" -> repository.update(UserMapper.class, rakesh);
                case "deleteById(statement, id)" -> repository.deleteById(STATEMENT, 7L);
                default -> repository.deleteById(UserMapper.class, 7L);
            }
        }

        @Test
        @DisplayName("SUSPECTED BUG: a write is never rolled back, so a failed commit leaves work in flight")
        void nothingIsRolledBack() {
            doThrow(new PersistenceException("commit failed")).when(session).commit();

            assertThrows(PersistenceException.class, () -> repository.insert(STATEMENT, rakesh));

            verify(session, never()).rollback();
            verify(session).close();
        }

        @Test
        @DisplayName("SUSPECTED BUG: the write methods ignore the affected-row count MyBatis returns")
        void writeResultsAreDiscarded() {
            when(session.update(STATEMENT, rakesh)).thenReturn(0);

            // an update that matched no rows is silently reported as success, because update() returns void
            assertDoesNotThrow(() -> repository.update(STATEMENT, rakesh));
            assertDoesNotThrow(() -> repository.deleteById(STATEMENT, 999L));
        }
    }

    @Nested
    @DisplayName("failure handling")
    class Failures {

        @Test
        @DisplayName("a failing read propagates and still closes the session")
        void readFailureStillCloses() {
            when(session.selectOne(anyString(), any())).thenThrow(new PersistenceException("db is down"));

            PersistenceException thrown = assertThrows(PersistenceException.class,
                    () -> repository.findById(STATEMENT, 1L));

            assertEquals("db is down", thrown.getMessage());
            verify(session).close();
        }

        @Test
        @DisplayName("a failing write propagates, without committing, and still closes the session")
        void writeFailureDoesNotCommit() {
            doThrow(new PersistenceException("insert failed")).when(session).insert(anyString(), any());

            assertThrows(PersistenceException.class, () -> repository.insert(STATEMENT, rakesh));

            verify(session, never()).commit();
            verify(session).close();
        }

        @Test
        @DisplayName("a failing commit propagates after the write already happened")
        void commitFailurePropagates() {
            UserMapper mapper = userMapper();
            doThrow(new PersistenceException("commit failed")).when(session).commit();

            assertThrows(PersistenceException.class, () -> repository.insert(UserMapper.class, rakesh));

            verify(mapper).insert(rakesh);
            verify(session).close();
        }

        @Test
        @DisplayName("a mapper that throws is propagated unchanged")
        void mapperFailurePropagates() {
            UserMapper mapper = userMapper();
            IllegalStateException original = new IllegalStateException("no statement found");
            when(mapper.findAll()).thenThrow(original);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.findAll(UserMapper.class));

            assertSame(original, thrown);
            verify(session).close();
        }

        @Test
        @DisplayName("a failure while opening the session leaves nothing to close")
        void openFailureIsNotMasked() {
            when(factory.openSession()).thenThrow(new PersistenceException("cannot open"));

            assertThrows(PersistenceException.class, () -> repository.findById(STATEMENT, 1L));

            verify(session, never()).close();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a failure during close replaces the real error")
        void closeFailureOverridesTheWork() {
            // try-with-resources reports a close failure as a suppressed exception of the body failure, but
            // when the body succeeded the close failure is all the caller ever sees
            doThrow(new PersistenceException("close failed")).when(session).close();

            PersistenceException thrown = assertThrows(PersistenceException.class,
                    () -> repository.findById(STATEMENT, 1L));

            assertEquals("close failed", thrown.getMessage());
        }

        @Test
        @DisplayName("a body failure plus a close failure keeps both, the close one as suppressed")
        void bothFailuresAreReported() {
            when(session.selectOne(anyString(), any())).thenThrow(new PersistenceException("body failed"));
            doThrow(new PersistenceException("close failed")).when(session).close();

            PersistenceException thrown = assertThrows(PersistenceException.class,
                    () -> repository.findById(STATEMENT, 1L));

            assertEquals("body failed", thrown.getMessage());
            assertEquals(1, thrown.getSuppressed().length);
            assertEquals("close failed", thrown.getSuppressed()[0].getMessage());
        }
    }

    @Nested
    @DisplayName("#doInSession")
    class DoInSession {

        @Test
        @DisplayName("the function receives the open session and its result is returned verbatim")
        void returnsTheFunctionResult() {
            Object result = repository.doInSession(session -> "handed back");

            assertEquals("handed back", result);
            verify(session).close();
        }

        @Test
        @DisplayName("the session handed to the function is the one the factory produced")
        void receivesTheFactorySession() {
            SqlSession seen = repository.doInSession(session -> session);

            assertSame(session, seen);
        }

        @Test
        @DisplayName("the function may return null and that is not treated as a failure")
        void nullResultIsFine() {
            assertNull(repository.doInSession(session -> null));

            verify(session).close();
        }

        @Test
        @DisplayName("a throwing function still gets its session closed, and the exception escapes unchanged")
        void functionFailureStillCloses() {
            IllegalStateException original = new IllegalStateException("boom");

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> repository.doInSession(session -> {
                        throw original;
                    }));

            assertSame(original, thrown);
            verify(session).close();
        }

        @Test
        @DisplayName("SUSPECTED BUG: the @NotNull on the function parameter is documentation only")
        void nullFunctionIsNotChecked() {
            assertThrows(NullPointerException.class, () -> repository.doInSession(null));

            verify(session).close();
        }

        @Test
        @DisplayName("each call opens its own session, so two calls cannot share one")
        void eachCallOpensItsOwnSession() {
            SqlSession first = mock(SqlSession.class);
            SqlSession second = mock(SqlSession.class);
            when(factory.openSession()).thenReturn(first, second);

            repository.doInSession(session -> null);
            repository.doInSession(session -> null);

            verify(factory, times(2)).openSession();
            verify(first).close();
            verify(second).close();
        }

        @Test
        @DisplayName("the return type is the function's, so any result survives")
        void genericResultIsPreserved() {
            List<User> users = repository.doInSession(session -> List.of(rakesh));

            assertEquals(1, users.size());
            assertInstanceOf(User.class, users.get(0));
        }
    }

    @Nested
    @DisplayName("the type contract")
    class TypeContract {

        @Test
        @DisplayName("it is an abstract consumer type that implements MyBatisRepository")
        void isAConsumerType() {
            assertTrue(java.lang.reflect.Modifier.isAbstract(
                    AbstractMyBatisRepository.class.getModifiers()));
            assertTrue(MyBatisRepository.class.isAssignableFrom(AbstractMyBatisRepository.class));
            assertEquals(2, AbstractMyBatisRepository.class.getTypeParameters().length);
        }

        @Test
        @DisplayName("it implements every MyBatisRepository method, so subclasses have nothing to write")
        void implementsEveryInterfaceMethod() {
            for (var method : MyBatisRepository.class.getDeclaredMethods()) {
                assertDoesNotThrow(() -> AbstractMyBatisRepository.class.getMethod(
                                method.getName(), method.getParameterTypes()),
                        "not implemented: " + method);
            }
        }

        @Test
        @DisplayName("the @ConsumerType annotation is CLASS retained, so it cannot be read here")
        void consumerTypeIsNotRuntimeVisible() {
            var retention = org.osgi.annotation.versioning.ConsumerType.class
                    .getAnnotation(java.lang.annotation.Retention.class);

            assertNotNull(retention);
            assertEquals(java.lang.annotation.RetentionPolicy.CLASS, retention.value());
            assertNull(AbstractMyBatisRepository.class
                    .getAnnotation(org.osgi.annotation.versioning.ConsumerType.class));
        }

        @Test
        @DisplayName("it declares no state beyond the session factory")
        void declaresOneField() {
            assertEquals(1, AbstractMyBatisRepository.class.getDeclaredFields().length);
            assertEquals("sessionFactory",
                    AbstractMyBatisRepository.class.getDeclaredFields()[0].getName());
        }

        @Test
        @DisplayName("it has only the default constructor, so subclasses are free to have their own")
        void hasOnlyTheDefaultConstructor() throws Exception {
            var constructors = AbstractMyBatisRepository.class.getDeclaredConstructors();

            assertEquals(1, constructors.length);
            assertEquals(0, constructors[0].getParameterCount());
        }

        @Test
        @DisplayName("two repositories do not share a session factory")
        void instancesAreIndependent() {
            TestRepository other = new TestRepository();
            other.setSessionFactory(mock(SqlSessionFactory.class));

            assertSame(factory, repository.exposedSessionFactory());
            assertNotSame(other.exposedSessionFactory(), factory);
        }
    }
}
