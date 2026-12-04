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

package com.adeptj.modules.data.jpa.wrapper;

import jakarta.persistence.EntityGraph;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQueryReference;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaDelete;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.CriteriaUpdate;
import jakarta.persistence.metamodel.Metamodel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link EntityManagerWrapper}.
 *
 * <p>The wrapper is handed to the {@code Function} of
 * {@link com.adeptj.modules.data.jpa.core.AbstractJpaRepository#doWithEntityManager} so that caller
 * code can neither close the pooled {@link EntityManager} nor tell that it is wrapped. The bulk of the
 * class is pure delegation, which is verified exhaustively through reflection: every declared method
 * must be seen by the delegate, and no method may add behaviour of its own.</p>
 */
@DisplayName("EntityManagerWrapper")
class EntityManagerWrapperTest {

    /**
     * {@code close()} is the single operation the wrapper deliberately does not pass on.
     */
    private static final Set<String> NOT_DELEGATED = Set.of("close");

    private EntityManager delegate;

    private EntityManagerWrapper wrapper;

    @BeforeEach
    void setUp() {
        this.delegate = mock(EntityManager.class);
        this.wrapper = new EntityManagerWrapper(this.delegate);
    }

    private static List<Method> wrapperMethods() {
        return Arrays.stream(EntityManagerWrapper.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !method.isSynthetic() && !method.isBridge())
                .collect(Collectors.toList());
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type.isArray()) {
            return Array.newInstance(type.getComponentType(), 0);
        }
        if (type == String.class) {
            return "ql";
        }
        if (type == Class.class) {
            return String.class;
        }
        return null;
    }

    private static Object[] argumentsFor(Method method) {
        return Arrays.stream(method.getParameterTypes()).map(EntityManagerWrapperTest::defaultValue).toArray();
    }

    /**
     * Invokes every public method of the wrapper with placeholder arguments and returns the names the
     * delegate actually saw.
     */
    private Set<String> invokeEverythingAndCollectDelegateCalls() throws Exception {
        Set<String> invokedOnDelegate = new TreeSet<>();
        for (Method method : wrapperMethods()) {
            try {
                method.invoke(this.wrapper, argumentsFor(method));
            } catch (InvocationTargetException ex) {
                throw new AssertionError(method.getName() + " must not fail with placeholder arguments",
                        ex.getTargetException());
            }
            mockingDetails(this.delegate).getInvocations()
                    .forEach(invocation -> invokedOnDelegate.add(invocation.getMethod().getName()));
        }
        return invokedOnDelegate;
    }

    @Nested
    @DisplayName("delegation")
    class Delegation {

        @Test
        @DisplayName("every public operation that is not close() reaches the delegate")
        void everythingElseIsPassedThrough() throws Exception {
            Set<String> reached = invokeEverythingAndCollectDelegateCalls();

            Set<String> missing = new LinkedHashSet<>();
            for (Method method : wrapperMethods()) {
                if (!NOT_DELEGATED.contains(method.getName()) && !reached.contains(method.getName())) {
                    missing.add(method.getName());
                }
            }
            assertTrue(missing.isEmpty(), "operations swallowed by the wrapper: " + missing);
        }

        @Test
        @DisplayName("the wrapper adds no public method that EntityManager does not already declare")
        void itAddsNoExtraApi() throws Exception {
            for (Method method : wrapperMethods()) {
                Method sameOnInterface = Arrays.stream(EntityManager.class.getMethods())
                        .filter(candidate -> candidate.getName().equals(method.getName()))
                        .filter(candidate -> Arrays.equals(candidate.getParameterTypes(),
                                method.getParameterTypes()))
                        .findFirst()
                        .orElse(null);
                assertTrue(sameOnInterface != null, method + " is not part of the EntityManager contract");
            }
        }

        @Test
        @DisplayName("find returns whatever the delegate produced, without copying")
        void findReturnsTheDelegateResult() {
            SampleHolder entity = new SampleHolder();
            when(delegate.find(Object.class, 1L)).thenReturn(entity);

            assertSame(entity, wrapper.find(Object.class, 1L));
            verify(delegate).find(Object.class, 1L);
        }

        @Test
        @DisplayName("the five find overloads are all forwarded")
        void findOverloadsAreForwarded() {
            wrapper.find(String.class, 1L);
            wrapper.find(String.class, 1L, Map.of("a", 1));
            wrapper.find(String.class, 1L, LockModeType.OPTIMISTIC);
            wrapper.find(String.class, 1L, LockModeType.OPTIMISTIC, Map.of("a", 1));
            wrapper.find(String.class, 1L, new jakarta.persistence.FindOption[0]);
            wrapper.find(mock(EntityGraph.class), 1L, new jakarta.persistence.FindOption[0]);

            assertEquals(6, mockingDetails(delegate).getInvocations().size());
        }

        @Test
        @DisplayName("query factories are forwarded, including the criteria and named variants")
        void queryFactoriesAreForwarded() {
            wrapper.createQuery("select x");
            wrapper.createQuery("select x", String.class);
            wrapper.createNamedQuery("name");
            wrapper.createNamedQuery("name", String.class);
            wrapper.<String>createQuery(mock(CriteriaQuery.class));
            wrapper.createQuery(mock(CriteriaUpdate.class));
            wrapper.createQuery(mock(CriteriaDelete.class));
            wrapper.<String>createQuery(mock(TypedQueryReference.class));
            wrapper.createNativeQuery("select 1");
            wrapper.createNativeQuery("select 1", String.class);
            wrapper.createNativeQuery("select 1", "mapping");
            wrapper.createNamedStoredProcedureQuery("p");
            wrapper.createStoredProcedureQuery("p");
            wrapper.createStoredProcedureQuery("p", new Class<?>[0]);
            wrapper.createStoredProcedureQuery("p", new String[0]);

            assertEquals(15, mockingDetails(delegate).getInvocations().size());
            verify(delegate).createNamedQuery("name", String.class);
        }

        @Test
        @DisplayName("state queries pass through unchanged")
        void stateQueriesPassThrough() {
            EntityTransaction tx = mock(EntityTransaction.class);
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            CriteriaBuilder cb = mock(CriteriaBuilder.class);
            Metamodel metamodel = mock(Metamodel.class);
            SampleHolder entity = new SampleHolder();
            when(delegate.isOpen()).thenReturn(true);
            when(delegate.getTransaction()).thenReturn(tx);
            when(delegate.getEntityManagerFactory()).thenReturn(factory);
            when(delegate.getCriteriaBuilder()).thenReturn(cb);
            when(delegate.getMetamodel()).thenReturn(metamodel);
            when(delegate.contains(entity)).thenReturn(true);
            when(delegate.getProperties()).thenReturn(Map.of("key", "value"));
            when(delegate.getFlushMode()).thenReturn(FlushModeType.AUTO);
            when(delegate.getLockMode(entity)).thenReturn(LockModeType.PESSIMISTIC_WRITE);
            when(delegate.isJoinedToTransaction()).thenReturn(true);

            assertTrue(wrapper.isOpen());
            assertSame(tx, wrapper.getTransaction());
            assertSame(factory, wrapper.getEntityManagerFactory());
            assertSame(cb, wrapper.getCriteriaBuilder());
            assertSame(metamodel, wrapper.getMetamodel());
            assertTrue(wrapper.contains(entity));
            assertEquals(Map.of("key", "value"), wrapper.getProperties());
            assertEquals(FlushModeType.AUTO, wrapper.getFlushMode());
            assertEquals(LockModeType.PESSIMISTIC_WRITE, wrapper.getLockMode(entity));
            assertTrue(wrapper.isJoinedToTransaction());
        }

        @Test
        @DisplayName("unwrap and getDelegate are the delegate's answers, not the wrapper's")
        void unwrapAndDelegatePassThrough() {
            Object raw = new Object();
            when(delegate.getDelegate()).thenReturn(raw);
            when(delegate.unwrap(String.class)).thenReturn("unwrapped");

            assertSame(raw, wrapper.getDelegate());
            assertEquals("unwrapped", wrapper.unwrap(String.class));
        }

        @Test
        @DisplayName("a failure from the delegate is not swallowed by the wrapper")
        void delegateFailuresPropagate() {
            RuntimeException failure = new IllegalStateException("session is closed");
            when(delegate.createQuery("select x")).thenThrow(failure);

            IllegalStateException thrown =
                    assertThrows(IllegalStateException.class, () -> wrapper.createQuery("select x"));

            assertSame(failure, thrown);
        }

        @Test
        @DisplayName("void operations are forwarded, not skipped")
        void voidOperationsAreForwarded() {
            SampleHolder entity = new SampleHolder();
            wrapper.persist(entity);
            wrapper.remove(entity);
            wrapper.flush();
            wrapper.clear();
            wrapper.detach(entity);
            wrapper.joinTransaction();
            wrapper.setFlushMode(FlushModeType.COMMIT);
            wrapper.setProperty("hibernate.batch", 10);

            verify(delegate).persist(entity);
            verify(delegate).remove(entity);
            verify(delegate).flush();
            verify(delegate).clear();
            verify(delegate).detach(entity);
            verify(delegate).joinTransaction();
            verify(delegate).setFlushMode(FlushModeType.COMMIT);
            verify(delegate).setProperty("hibernate.batch", 10);
        }

        @Test
        @DisplayName("entity-graph and connection-callback entry points are forwarded")
        void entityGraphsAndConnectionCallbacksAreForwarded() {
            EntityGraph<?> graph = mock(EntityGraph.class);
            doReturn(graph).when(delegate).getEntityGraph("full");

            assertSame(graph, wrapper.getEntityGraph("full"));
            wrapper.createEntityGraph(String.class);
            wrapper.createEntityGraph("partial");
            wrapper.getEntityGraphs(String.class);
            wrapper.runWithConnection(null);
            wrapper.callWithConnection(null);

            verify(delegate).runWithConnection(null);
            verify(delegate).callWithConnection(null);
        }
    }

    @Nested
    @DisplayName("close")
    class Close {

        @Test
        @DisplayName("close() is a NOOP: the caller must not be able to close the pooled EntityManager")
        void closeIsNeverDelegated() {
            wrapper.close();

            verifyNoInteractions(delegate);
        }

        @Test
        @DisplayName("isOpen() still reflects the delegate, so a caller can see the real state")
        void isOpenStillReportsTheTruth() {
            when(delegate.isOpen()).thenReturn(false);

            assertFalse(wrapper.isOpen());
            wrapper.close();
            assertFalse(wrapper.isOpen(), "close() must not pretend to have closed anything");
        }

        @Test
        @DisplayName("the only non-delegating operation is close()")
        void closeIsTheOnlyException() throws Exception {
            Set<String> reached = invokeEverythingAndCollectDelegateCalls();

            assertTrue(reached.containsAll(wrapperMethods().stream()
                    .map(Method::getName)
                    .filter(name -> !NOT_DELEGATED.contains(name))
                    .collect(Collectors.toSet())));
            assertFalse(reached.contains("close"), "the delegate must never see close()");
        }
    }

    @Nested
    @DisplayName("type contract")
    class TypeContract {

        @Test
        @DisplayName("is itself an EntityManager, so callers cannot tell the difference")
        void implementsEntityManager() {
            assertInstanceOf(EntityManager.class, wrapper);
            assertInstanceOf(EntityManager.class, delegate);
        }

        @Test
        @DisplayName("declares exactly the public methods of the interface it wraps")
        void hasNoUndeclaredPublicApi() {
            Set<String> interfaceNames = Arrays.stream(EntityManager.class.getMethods())
                    .map(Method::getName)
                    .collect(Collectors.toSet());
            Set<String> wrapperNames = wrapperMethods().stream()
                    .map(Method::getName)
                    .collect(Collectors.toSet());

            // If EntityManager ever gains a method with a default implementation, the wrapper would
            // inherit it instead of delegating, so the two name sets must stay identical.
            assertEquals(interfaceNames, wrapperNames);
        }

        @Test
        @DisplayName("the delegate is held, not the entity manager factory")
        void holdsOnlyTheDelegate() throws Exception {
            var fields = EntityManagerWrapper.class.getDeclaredFields();
            assertEquals(1, fields.length);
            assertEquals(EntityManager.class, fields[0].getType());
            assertTrue(Modifier.isPrivate(fields[0].getModifiers()));
            assertTrue(Modifier.isFinal(fields[0].getModifiers()));
        }
    }

    /**
     * Stand-in for a managed entity; {@code equals} is deliberately identity so that Mockito argument
     * matching observes distinct instances.
     */
    private static final class SampleHolder {
    }
}
