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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link MyRepository}, the demo {@link AbstractCayenneRepository} of the bundle.
 *
 * <p>The point of these tests is the mapping from each convenience method to the exact Cayenne call it makes,
 * including the hard coded query values, so a change of a query or of a fixture value is caught here instead of
 * against a live database.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@SuppressWarnings({"rawtypes", "unchecked"})
@DisplayName("MyRepository")
class MyRepositoryTest {

    private static final String RUNTIME_MISSING_MESSAGE = "Cayenne ServerRuntime is null!!";

    @Mock
    private ServerRuntime runtime;

    @Mock
    private ObjectContext context;

    private final List<ObjectSelect> createdSelects = new ArrayList<>();

    private final List<SelectById> createdSelectByIds = new ArrayList<>();

    private List<Object> selectedRows;

    private Object singleRow;

    private MockedConstruction<ObjectSelect> selectQueries;

    private MockedConstruction<SelectById> byIdQueries;

    private MyRepository repository;

    @BeforeEach
    void wireTheRepository() {
        repository = new MyRepository();
        repository.setCayenne(runtime);
        when(runtime.newContext()).thenReturn(context);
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

    private ObjectSelect lastSelect() {
        return createdSelects.get(createdSelects.size() - 1);
    }

    /**
     * The qualifier the repository just handed to {@code ObjectSelect.where(..)}.
     */
    private Expression capturedQualifier() {
        ArgumentCaptor<Expression> captor = ArgumentCaptor.forClass(Expression.class);
        verify(lastSelect()).where(captor.capture());
        return captor.getValue();
    }

    @Nested
    @DisplayName("#getUserById(Object)")
    class GetUserById {

        @Test
        @DisplayName("delegates to a select-by-id of the Users entity")
        void selectsTheUserById() {
            Users stored = new Users();
            singleRow = stored;

            assertSame(stored, repository.getUserById(7));

            assertEquals(1, createdSelectByIds.size());
            verify(createdSelectByIds.get(0)).selectOne(context);
        }

        @Test
        @DisplayName("an unknown id is reported as null")
        void anUnknownIdIsNull() {
            assertNull(repository.getUserById(404));
        }

        @Test
        @DisplayName("a read never commits")
        void neverCommits() {
            repository.getUserById(7);

            verify(context, never()).commitChanges();
        }
    }

    @Nested
    @DisplayName("#getAllUsers()")
    class GetAllUsers {

        @Test
        @DisplayName("selects every Users row without a qualifier")
        void selectsEveryRow() {
            Users stored = new Users();
            selectedRows = List.of(stored);

            assertEquals(List.of(stored), repository.getAllUsers());

            verify(lastSelect()).entityType(Users.class);
            verify(lastSelect(), never()).where(any(Expression.class));
            verify(lastSelect()).select(context);
        }

        @Test
        @DisplayName("an empty table comes back as an empty list")
        void emptyTableIsEmptyList() {
            selectedRows = List.of();

            assertEquals(List.of(), repository.getAllUsers());
        }
    }

    @Nested
    @DisplayName("#getAllUsersByExpression()")
    class GetAllUsersByExpression {

        @Test
        @DisplayName("qualifies on firstName like John%")
        void qualifiesOnTheFirstName() {
            repository.getAllUsersByExpression();

            String qualifier = capturedQualifier().toString();

            assertTrue(qualifier.contains("firstName"), qualifier);
            assertTrue(qualifier.contains("John%"), qualifier);
        }

        @Test
        @DisplayName("returns every match")
        void returnsEveryMatch() {
            Users stored = new Users();
            selectedRows = List.of(stored);

            assertEquals(List.of(stored), repository.getAllUsersByExpression());
            verify(lastSelect()).select(context);
        }

        @Test
        @DisplayName("the entity is Users, not a data row query")
        void selectsUsersEntities() {
            repository.getAllUsersByExpression();

            verify(lastSelect()).entityType(Users.class);
        }
    }

    @Nested
    @DisplayName("#getUsersByExpression()")
    class GetUsersByExpression {

        @Test
        @DisplayName("looks up the hard coded e-mail address")
        void looksUpTheHardCodedEmail() {
            repository.getUsersByExpression();

            String qualifier = capturedQualifier().toString();

            assertTrue(qualifier.startsWith("email = "), qualifier);
            assertTrue(qualifier.contains("john.doe4@johndoe.com"), qualifier);
        }

        @Test
        @DisplayName("returns the single match")
        void returnsTheSingleMatch() {
            Users stored = new Users();
            singleRow = stored;

            assertSame(stored, repository.getUsersByExpression());
            verify(lastSelect()).selectOne(context);
        }

        @Test
        @DisplayName("a miss is reported as null")
        void aMissIsNull() {
            assertNull(repository.getUsersByExpression());
        }
    }

    @Nested
    @DisplayName("#createNewUser()")
    class CreateNewUser {

        @Test
        @DisplayName("registers a detached Users carrying the three fixture values")
        void registersTheFixtureUser() {
            Users created = repository.createNewUser();

            assertEquals("John.Rees33@johnreese.com", created.getEmail());
            assertEquals("John33", created.getFirstName());
            assertEquals("Reese33", created.getLastName());
        }

        @Test
        @DisplayName("the registered object is the returned object and the context is committed")
        void registersAndCommitsTheSameInstance() {
            Users created = repository.createNewUser();

            verify(context).registerNewObject(created);
            verify(context, times(1)).commitChanges();
        }

        @Test
        @DisplayName("no ObjectSelect is built for an insert")
        void buildsNoQuery() {
            repository.createNewUser();

            assertEquals(0, createdSelects.size());
            assertEquals(0, createdSelectByIds.size());
        }

        @Test
        @DisplayName("a failed registration propagates and skips the commit")
        void aFailedRegistrationSkipsTheCommit() {
            doThrow(new RuntimeException("mapping failure")).when(context).registerNewObject(any());

            assertThrows(RuntimeException.class, repository::createNewUser);

            verify(context, never()).commitChanges();
        }
    }

    @Nested
    @DisplayName("#createUser()")
    class CreateUser {

        @Test
        @DisplayName("the object Cayenne created is populated with the three fixture values")
        void populatesTheObjectContextCreatedUser() {
            Users created = new Users();
            when(context.newObject(Users.class)).thenReturn(created);

            assertSame(created, repository.createUser());
            assertEquals("John.Rees33@johnreese.com", created.getEmail());
            assertEquals("John33", created.getFirstName());
            assertEquals("Reese33", created.getLastName());
        }

        @Test
        @DisplayName("the new object is created for the Users class and committed")
        void createsThroughTheContextAndCommits() {
            when(context.newObject(Users.class)).thenReturn(new Users());

            repository.createUser();

            verify(context).newObject(Users.class);
            verify(context).commitChanges();
        }

        @Test
        @DisplayName("SUSPECTED BUG: a null from newObject becomes a NullPointerException inside the consumer")
        void aNullNewObjectBlowsUpInTheConsumer() {
            assertThrows(NullPointerException.class, repository::createUser);

            verify(context, never()).commitChanges();
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("it is a concrete CayenneRepository of Users")
        void isAConcreteUsersRepository() {
            assertInstanceOf(AbstractCayenneRepository.class, repository);
            assertInstanceOf(CayenneRepository.class, repository);
            assertTrue(Modifier.isPublic(MyRepository.class.getModifiers()));
            assertFalse(Modifier.isAbstract(MyRepository.class.getModifiers()));
        }

        @Test
        @DisplayName("every operation needs an injected runtime")
        void everyOperationNeedsTheRuntime() {
            MyRepository unwired = new MyRepository();

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, unwired::getAllUsers);

            assertEquals(RUNTIME_MISSING_MESSAGE, thrown.getMessage());
            verifyNoInteractions(context);
        }

        @Test
        @DisplayName("detaching the runtime disables the repository again")
        void detachingTheRuntimeDisablesIt() {
            repository.setCayenne(null);

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, repository::getAllUsers);

            assertEquals(RUNTIME_MISSING_MESSAGE, thrown.getMessage());
        }
    }
}
