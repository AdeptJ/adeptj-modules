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

package com.adeptj.modules.data.mongodb.internal;

import com.adeptj.modules.data.mongodb.api.AbstractMongoRepository;
import com.adeptj.modules.data.mongodb.api.BaseDocument;
import com.adeptj.modules.data.mongodb.api.MongoRepository;
import com.mongodb.client.MongoClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mongojack.JacksonMongoCollection;
import org.mongojack.MongoCollection;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Tests for {@link AnyServiceUseCase}.
 *
 * <p>The component is a "accept whatever SCR hands me and log it" holder, so the contract under test is that its
 * dynamic bind/unbind callbacks never throw and never touch the collaborator: a dynamic bind method that throws
 * would abort the injection of every other matching service.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AnyServiceUseCase")
class AnyServiceUseCaseTest {

    private AnyServiceUseCase useCase;

    @BeforeEach
    void createComponent() {
        useCase = new AnyServiceUseCase();
    }

    private static Map<String, Object> properties(String database, String collection) {
        Map<String, Object> properties = new HashMap<>();
        properties.put("mongodb.database.name", database);
        properties.put("mongodb.collection.name", collection);
        return properties;
    }

    /**
     * Everything SCR can deliver through the {@code AnyService} reference that must be ignored quietly.
     */
    static List<Object> nonRepositoryCandidates() {
        return List.of("a plain string", 42, new HashMap<>(), new Object(), UUID.randomUUID(),
                Runnable.class, AnyServiceUseCase.class);
    }

    @Nested
    @DisplayName("#bindMongoRepository(Object, Map)")
    class Bind {

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("an AbstractMongoRepository passes the instanceof guard and is not touched")
        void acceptsAnAbstractMongoRepository() {
            AbstractMongoRepository<TestDocument> repository = mock(AbstractMongoRepository.class);

            useCase.bindMongoRepository(repository, properties("db", "coll"));

            verifyNoInteractions(repository);
        }

        @ParameterizedTest(name = "binding a {0} is ignored without throwing")
        @MethodSource("com.adeptj.modules.data.mongodb.internal.AnyServiceUseCaseTest#nonRepositoryCandidates")
        void ignoresEverythingElse(Object candidate) {
            assertDoesNotThrow(() -> useCase.bindMongoRepository(candidate, properties("db", "coll")));
        }

        @Test
        @DisplayName("the properties map is never read")
        void doesNotReadTheProperties() {
            Map<String, Object> failOnRead = new HashMap<>() {
                @Override
                public Object get(Object key) {
                    throw new IllegalStateException("the properties map must not be read");
                }
            };

            assertDoesNotThrow(() -> useCase.bindMongoRepository(new TestRepository(), failOnRead));
        }

        @Test
        @DisplayName("a null properties map is tolerated")
        void toleratesNullProperties() {
            assertDoesNotThrow(() -> useCase.bindMongoRepository(new TestRepository(), null));
        }

        @Test
        @DisplayName("a null repository is tolerated by the instanceof guard")
        void toleratesANullRepository() {
            assertDoesNotThrow(() -> useCase.bindMongoRepository(null, properties("db", "coll")));
        }

        @Test
        @DisplayName("binding does not wire the repository, unlike MongoClientLifecycle")
        void leavesTheRepositoryUnwired() {
            TestRepository repository = new TestRepository();

            useCase.bindMongoRepository(repository, properties("db", "coll"));

            assertThrows(IllegalStateException.class, repository::collection);
            assertThrows(IllegalStateException.class, repository::client);
        }

        @Test
        @DisplayName("binding the same repository repeatedly never fails")
        void repeatedBindsAreIdempotent() {
            TestRepository repository = new TestRepository();

            useCase.bindMongoRepository(repository, properties("db", "coll"));
            useCase.bindMongoRepository(repository, properties("db", "other"));
        }
    }

    @Nested
    @DisplayName("#unbindMongoRepository(Object)")
    class Unbind {

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("an AbstractMongoRepository is unbound without being touched")
        void acceptsAnAbstractMongoRepository() {
            AbstractMongoRepository<TestDocument> repository = mock(AbstractMongoRepository.class);

            useCase.unbindMongoRepository(repository);

            verifyNoInteractions(repository);
        }

        @Test
        @DisplayName("a repository that was never bound can still be unbound")
        void unbindWithoutBind() {
            assertDoesNotThrow(() -> useCase.unbindMongoRepository(new TestRepository()));
        }

        @ParameterizedTest(name = "unbinding a {0} is ignored without throwing")
        @MethodSource("com.adeptj.modules.data.mongodb.internal.AnyServiceUseCaseTest#nonRepositoryCandidates")
        void ignoresEverythingElse(Object candidate) {
            assertDoesNotThrow(() -> useCase.unbindMongoRepository(candidate));
        }

        @Test
        @DisplayName("a null repository is tolerated")
        void toleratesANullRepository() {
            assertDoesNotThrow(() -> useCase.unbindMongoRepository(null));
        }

        @Test
        @DisplayName("unbinding leaves an already unwired repository unwired")
        void leavesTheRepositoryUnwired() {
            TestRepository repository = new TestRepository();

            useCase.unbindMongoRepository(repository);

            assertThrows(IllegalStateException.class, repository::collection);
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("a MongoRepository that is not an AbstractMongoRepository is ignored too")
        void ignoresARawMongoRepository() {
            MongoRepository<TestDocument> repository = mock(MongoRepository.class);

            assertDoesNotThrow(() -> useCase.unbindMongoRepository(repository));
            verifyNoInteractions(repository);
        }

        @Test
        @DisplayName("bind and unbind can be interleaved without state")
        void bindUnbindInterleaved() {
            TestRepository repository = new TestRepository();

            useCase.bindMongoRepository(repository, properties("db", "coll"));
            useCase.unbindMongoRepository(repository);
            useCase.bindMongoRepository(repository, properties("db", "coll"));

            assertThrows(IllegalStateException.class, repository::collection);
        }
    }

    @Nested
    @DisplayName("component shape")
    class ComponentShape {

        @Test
        @DisplayName("the component is instantiable through a public no-arg constructor as SCR requires")
        void hasAPublicNoArgConstructor() throws Exception {
            var constructor = AnyServiceUseCase.class.getDeclaredConstructor();

            assertEquals(0, constructor.getParameterCount());
            assertInstanceOf(AnyServiceUseCase.class, constructor.newInstance());
        }
    }

    // ------------------------------------------------------------- fixtures

    @MongoCollection(name = "anyservice_documents")
    static class TestDocument extends BaseDocument {
    }

    static class TestRepository extends AbstractMongoRepository<TestDocument> {

        /**
         * {@code getMongoCollection()} is protected in the API package, so the fixture widens it.
         */
        JacksonMongoCollection<TestDocument> collection() {
            return getMongoCollection();
        }

        MongoClient client() {
            return getMongoClient();
        }
    }
}
