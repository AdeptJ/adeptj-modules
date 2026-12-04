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
import com.adeptj.modules.data.mongodb.api.DocumentInfo;
import com.adeptj.modules.data.mongodb.api.MongoRepository;
import com.mongodb.MongoClientSettings;
import com.mongodb.MongoCredential;
import com.mongodb.MongoNamespace;
import com.mongodb.ServerAddress;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import org.bson.UuidRepresentation;
import org.bson.codecs.configuration.CodecRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.mongojack.JacksonCodecRegistry;
import org.mongojack.JacksonMongoCollection;
import org.mongojack.MongoCollection;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link MongoClientLifecycle}.
 *
 * <p>No MongoDB server is contacted. {@link MongoClients#create(MongoClientSettings)} is statically mocked so the
 * real configuration code runs against a mock client and the captured {@link MongoClientSettings} become the
 * observable result of the address/credential/TLS mapping. A mocked
 * {@code getDatabase -> getCollection -> withDocumentClass -> withCodecRegistry} chain lets the real
 * {@link JacksonMongoCollection} be constructed with zero I/O.</p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("MongoClientLifecycle")
class MongoClientLifecycleTest {

    private static final String DB_KEY = "mongodb.database.name";

    private static final String COLLECTION_KEY = "mongodb.collection.name";

    private static final String EMPTY_PROPERTIES_MESSAGE =
            "MongoRepository service properties [" + DB_KEY + "] and [" + COLLECTION_KEY
                    + "] can't be empty, please provide the mandatory non empty attributes of @DocumentInfo annotation!";

    @Mock
    private MongoClientConfig config;

    @Mock
    private MongoClient mongoClient;

    @Mock
    private MongoDatabase mongoDatabase;

    @Mock
    private com.mongodb.client.MongoCollection<TestDocument> rawCollection;

    private MockedStatic<MongoClients> mongoClients;

    @BeforeEach
    void interceptTheClientFactory() {
        mongoClients = mockStatic(MongoClients.class);
        mongoClients.when(() -> MongoClients.create(any(MongoClientSettings.class))).thenReturn(mongoClient);
    }

    @AfterEach
    void releaseTheClientFactory() {
        mongoClients.close();
    }

    /**
     * Stubs every metatype attribute: annotation defaults are not applied to mocks.
     */
    private void configure(String[] addresses, String username, String password, String authDb, boolean tls) {
        when(config.server_addresses()).thenReturn(addresses);
        when(config.auth_username()).thenReturn(username);
        when(config.auth_password()).thenReturn(password);
        when(config.auth_database()).thenReturn(authDb);
        when(config.tls_enabled()).thenReturn(tls);
    }

    private void noAuth(String... addresses) {
        configure(addresses, null, null, null, false);
    }

    private void noAuthTls(String... addresses) {
        configure(addresses, null, null, null, true);
    }

    private MongoClientLifecycle newLifecycle() {
        return new MongoClientLifecycle(config);
    }

    /**
     * Runs the real activation and returns the settings that were handed to the client factory.
     */
    private MongoClientSettings activate() {
        new MongoClientLifecycle(config);
        ArgumentCaptor<MongoClientSettings> captor = ArgumentCaptor.forClass(MongoClientSettings.class);
        mongoClients.verify(() -> MongoClients.create(captor.capture()));
        return captor.getValue();
    }

    private static List<String> hostAndPort(MongoClientSettings settings) {
        List<String> values = new ArrayList<>();
        for (ServerAddress address : settings.getClusterSettings().getHosts()) {
            values.add(address.getHost() + ":" + address.getPort());
        }
        return values;
    }

    /**
     * Makes the real mongojack builder succeed on top of mocks.
     */
    private void stubCollectionChain(String databaseName, String collectionName) {
        when(mongoClient.getDatabase(databaseName)).thenReturn(mongoDatabase);
        when(mongoDatabase.getCollection(collectionName, TestDocument.class)).thenReturn(rawCollection);
        when(rawCollection.withDocumentClass(TestDocument.class)).thenReturn(rawCollection);
        when(rawCollection.getCodecRegistry()).thenReturn(MongoClientSettings.getDefaultCodecRegistry());
        when(rawCollection.withCodecRegistry(any(CodecRegistry.class))).thenReturn(rawCollection);
    }

    private Map<String, Object> properties(String database, String collection) {
        Map<String, Object> properties = new java.util.HashMap<>();
        properties.put(DB_KEY, database);
        properties.put(COLLECTION_KEY, collection);
        return properties;
    }

    @Nested
    @DisplayName("activation and cluster addresses")
    class ClusterAddresses {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', value = {
                "127.0.0.1:27017|127.0.0.1:27017",
                "mongo:27017|mongo:27017",
                "10.0.0.1:1,10.0.0.2:2|10.0.0.1:1,10.0.0.2:2",
                "host:27017,other:27018|host:27017,other:27018",
                "0.0.0.0:0|0.0.0.0:0"
        })
        void splitsEachAddressOnTheColon(String configured, String expected) {
            noAuth(configured.split(","));

            assertEquals(List.of(expected.split(",")), hostAndPort(activate()));
        }

        @Test
        @DisplayName("the configured order of the seed list is preserved")
        void preservesTheConfiguredOrder() {
            noAuth("10.0.0.3:27017", "10.0.0.1:27017", "10.0.0.2:27017");

            assertEquals(List.of("10.0.0.3:27017", "10.0.0.1:27017", "10.0.0.2:27017"),
                    hostAndPort(activate()));
        }

        @Test
        @DisplayName("the addresses are handed to the driver as ServerAddress values")
        void buildsRealServerAddresses() {
            noAuth("10.0.0.1:27018");

            assertEquals(List.of(new ServerAddress("10.0.0.1", 27018)), activate().getClusterSettings().getHosts());
        }

        @Test
        @DisplayName("a duplicated seed entry is deduplicated by the driver")
        void duplicateAddressesAreDeduplicated() {
            noAuth("127.0.0.1:27017", "127.0.0.1:27017");

            assertEquals(1, activate().getClusterSettings().getHosts().size());
        }

        @Test
        @DisplayName("host names are lower cased by the driver")
        void hostNamesAreLowerCased() {
            noAuth("MongoDB-Primary:27017");

            assertEquals("mongodb-primary", activate().getClusterSettings().getHosts().get(0).getHost());
        }

        @Test
        @DisplayName("a configured port of 0 is accepted rather than rejected")
        void acceptsPortZero() {
            noAuth("127.0.0.1:0");

            assertEquals(0, activate().getClusterSettings().getHosts().get(0).getPort());
        }

        @Test
        @DisplayName("SUSPECTED BUG: an address without a port dies with ArrayIndexOutOfBoundsException")
        void addressWithoutPortFailsWithArrayIndexOutOfBounds() {
            noAuth("127.0.0.1");

            assertThrows(ArrayIndexOutOfBoundsException.class, () -> newLifecycle());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a non numeric port dies with NumberFormatException")
        void nonNumericPortFailsWithNumberFormatException() {
            noAuth("127.0.0.1:notaport");

            assertThrows(NumberFormatException.class, () -> newLifecycle());
        }

        @Test
        @DisplayName("SUSPECTED BUG: an empty address dies with ArrayIndexOutOfBoundsException")
        void emptyAddressFailsWithArrayIndexOutOfBounds() {
            noAuth("");

            assertThrows(ArrayIndexOutOfBoundsException.class, () -> newLifecycle());
        }

        @Test
        @DisplayName("SUSPECTED BUG: an IPv6 address is shredded by the naive colon split")
        void ipv6AddressIsNotSupported() {
            noAuth("[::1]:27017");

            assertThrows(NumberFormatException.class, () -> newLifecycle());
        }

        @Test
        @DisplayName("SUSPECTED BUG: everything after the second colon is silently ignored")
        void extraColonSegmentsAreIgnored() {
            noAuth("127.0.0.1:27017:99");

            assertEquals(List.of("127.0.0.1:27017"), hostAndPort(activate()));
        }

        @Test
        @DisplayName("an empty server_addresses array is rejected by the driver with a clear message")
        void emptyAddressListIsRejectedByTheDriver() {
            noAuth();

            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () -> newLifecycle());

            assertEquals("hosts list may not be empty", thrown.getMessage());
        }

        @Test
        @DisplayName("the client is created exactly once per activation")
        void createsTheClientOnce() {
            noAuth("127.0.0.1:27017");

            newLifecycle();

            mongoClients.verify(() -> MongoClients.create(any(MongoClientSettings.class)));
        }

        @Test
        @DisplayName("activation does not close anything")
        void activationNeverCloses() {
            noAuth("127.0.0.1:27017");

            newLifecycle();

            verify(mongoClient, never()).close();
        }
    }

    @Nested
    @DisplayName("credentials")
    class Credentials {

        @Test
        @DisplayName("username, database and password produce a MongoCredential")
        void buildsACredentialFromAllThreeValues() {
            configure(new String[]{"127.0.0.1:27017"}, "adeptj", "secret", "adeptjAuthDb", false);

            MongoCredential credential = activate().getCredential();

            assertEquals("adeptj", credential.getUserName());
            assertEquals("adeptjAuthDb", credential.getSource());
            assertArrayEquals("secret".toCharArray(), credential.getPassword());
        }

        @Test
        @DisplayName("no credential at all when every auth attribute is null")
        void noCredentialWithoutAnyAuth() {
            noAuth("127.0.0.1:27017");

            assertNull(activate().getCredential());
        }

        @Test
        @DisplayName("an empty username disables authentication")
        void emptyUsernameDisablesAuthentication() {
            configure(new String[]{"127.0.0.1:27017"}, "", "secret", "adeptjAuthDb", false);

            assertNull(activate().getCredential());
        }

        @Test
        @DisplayName("an empty password disables authentication")
        void emptyPasswordDisablesAuthentication() {
            configure(new String[]{"127.0.0.1:27017"}, "adeptj", "", "adeptjAuthDb", false);

            assertNull(activate().getCredential());
        }

        @Test
        @DisplayName("an empty auth database disables authentication")
        void emptyAuthDatabaseDisablesAuthentication() {
            configure(new String[]{"127.0.0.1:27017"}, "adeptj", "secret", "", false);

            assertNull(activate().getCredential());
        }

        @Test
        @DisplayName("a null username with a real password and database is still no authentication")
        void nullUsernameDisablesAuthentication() {
            configure(new String[]{"127.0.0.1:27017"}, null, "secret", "adeptjAuthDb", false);

            assertNull(activate().getCredential());
        }

        @Test
        @DisplayName("a null password with a real user and database is still no authentication")
        void nullPasswordDisablesAuthentication() {
            configure(new String[]{"127.0.0.1:27017"}, "adeptj", null, "adeptjAuthDb", false);

            assertNull(activate().getCredential());
        }

        @Test
        @DisplayName("SUSPECTED BUG: whitespace is a value, so ' ' silently enables authentication")
        void whitespaceIsNotTreatedAsEmpty() {
            configure(new String[]{"127.0.0.1:27017"}, " ", " ", " ", false);

            MongoCredential credential = activate().getCredential();

            assertEquals(" ", credential.getUserName());
            assertEquals(" ", credential.getSource());
            assertArrayEquals(" ".toCharArray(), credential.getPassword());
        }

        @Test
        @DisplayName("the password is converted with toCharArray, so a unicode password survives")
        void unicodePasswordIsPreserved() {
            configure(new String[]{"127.0.0.1:27017"}, "adeptj", "pässwörd", "adeptjAuthDb", false);

            assertArrayEquals("pässwörd".toCharArray(), activate().getCredential().getPassword());
        }

        @Test
        @DisplayName("authentication is applied together with the seed list, not instead of it")
        void credentialAndHostsCoexist() {
            configure(new String[]{"10.0.0.1:27017"}, "adeptj", "secret", "adeptjAuthDb", false);

            MongoClientSettings settings = activate();

            assertEquals(List.of("10.0.0.1:27017"), hostAndPort(settings));
            assertEquals("adeptj", settings.getCredential().getUserName());
        }
    }

    @Nested
    @DisplayName("TLS")
    class Tls {

        @Test
        void enablesSslWhenConfigured() {
            noAuthTls("127.0.0.1:27017");

            assertTrue(activate().getSslSettings().isEnabled());
        }

        @Test
        void disablesSslWhenNotConfigured() {
            noAuth("127.0.0.1:27017");

            assertEquals(false, activate().getSslSettings().isEnabled());
        }

        @Test
        @DisplayName("TLS and authentication are independent switches")
        void tlsIsIndependentFromCredentials() {
            configure(new String[]{"127.0.0.1:27017"}, "adeptj", "secret", "adeptjAuthDb", true);

            MongoClientSettings settings = activate();

            assertEquals("adeptj", settings.getCredential().getUserName());
            assertTrue(settings.getSslSettings().isEnabled());
        }
    }

    @Nested
    @DisplayName("#getMongoClient()")
    class GetMongoClient {

        @Test
        @DisplayName("hands out a defensive MongoClientWrapper, never the raw client")
        void handsOutAWrapper() {
            noAuth("127.0.0.1:27017");

            assertInstanceOf(MongoClientWrapper.class, newLifecycle().getMongoClient());
        }

        @Test
        @DisplayName("the wrapper delegates to the very client that was created")
        void theWrapperDelegatesToTheCreatedClient() {
            noAuth("127.0.0.1:27017");
            MongoDatabase database = mock(MongoDatabase.class);
            when(mongoClient.getDatabase("anything")).thenReturn(database);

            assertSame(database, newLifecycle().getMongoClient().getDatabase("anything"));
        }

        @Test
        @DisplayName("a new wrapper instance is created on every call")
        void wrapsOnEveryCall() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            assertNotSame(lifecycle.getMongoClient(), lifecycle.getMongoClient());
        }

        @Test
        @DisplayName("the handed out client cannot be closed by the consumer")
        void handedOutClientCannotBeClosed() {
            noAuth("127.0.0.1:27017");

            assertThrows(UnsupportedOperationException.class, () -> newLifecycle().getMongoClient().close());
            verify(mongoClient, never()).close();
        }
    }

    @Nested
    @DisplayName("#stop()")
    class Deactivation {

        @Test
        void closesTheUnderlyingClient() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            lifecycle.stop();

            verify(mongoClient).close();
        }

        @Test
        @DisplayName("stop() bypasses the wrapper: the real client is closed directly")
        void stopBypassesTheWrapper() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            MongoClient handedOut = lifecycle.getMongoClient();

            assertThrows(UnsupportedOperationException.class, handedOut::close);

            lifecycle.stop();

            verify(mongoClient).close();
        }

        @Test
        @DisplayName("stop() is not idempotent: every call closes the client again")
        void stopIsNotIdempotent() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            lifecycle.stop();
            lifecycle.stop();

            verify(mongoClient, times(2)).close();
        }

        @Test
        @DisplayName("stop() does not null anything out, getMongoClient still works afterwards")
        void getMongoClientStillWorksAfterStop() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            lifecycle.stop();

            assertInstanceOf(MongoClientWrapper.class, lifecycle.getMongoClient());
        }
    }

    @Nested
    @DisplayName("#bindMongoRepository(MongoRepository, Map)")
    class Bind {

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("a MongoRepository that is not an AbstractMongoRepository is rejected")
        void rejectsARawMongoRepository() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            MongoRepositoryBindException thrown = assertThrows(MongoRepositoryBindException.class,
                    () -> lifecycle.bindMongoRepository(mock(MongoRepository.class), properties("db", "coll")));

            assertEquals("The repository instance must extend AbstractMongoRepository!", thrown.getMessage());
        }

        @ParameterizedTest(name = "database=[{0}] collection=[{1}] is rejected")
        @CsvSource(delimiter = '|', value = {"db|", "|coll", "|"})
        void rejectsEmptyNames(String database, String collection) {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            MongoRepositoryBindException thrown = assertThrows(MongoRepositoryBindException.class,
                    () -> lifecycle.bindMongoRepository(new TestRepository(), properties(database, collection)));

            assertEquals(EMPTY_PROPERTIES_MESSAGE, thrown.getMessage());
            verify(mongoClient, never()).getDatabase(anyString());
        }

        @Test
        @DisplayName("both service properties missing is rejected with the same guidance message")
        void rejectsAbsentProperties() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            MongoRepositoryBindException thrown = assertThrows(MongoRepositoryBindException.class,
                    () -> lifecycle.bindMongoRepository(new TestRepository(),
                            properties(null, null)));

            assertEquals(EMPTY_PROPERTIES_MESSAGE, thrown.getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: a blank name is not 'empty', so it is used as a real database name")
        void acceptsWhitespaceOnlyNames() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain(" ", " ");
            TestRepository repository = new TestRepository();

            lifecycle.bindMongoRepository(repository, properties(" ", " "));

            verify(mongoClient).getDatabase(" ");
            verify(mongoDatabase).getCollection(" ", TestDocument.class);
        }

        @Test
        @DisplayName("SUSPECTED BUG: a non String property value dies with ClassCastException, not a bind error")
        void rejectsANonStringPropertyWithAClassCastException() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            Map<String, Object> properties = new java.util.HashMap<>(properties("db", "coll"));
            properties.put(DB_KEY, 42);

            assertThrows(ClassCastException.class,
                    () -> lifecycle.bindMongoRepository(new TestRepository(), properties));
        }

        @Test
        @DisplayName("a valid bind builds a JacksonMongoCollection for the exact names from the properties")
        void bindsARealJacksonMongoCollection() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("adeptjDb", "adeptjColl");
            TestRepository repository = new TestRepository();

            lifecycle.bindMongoRepository(repository, properties("adeptjDb", "adeptjColl"));

            verify(mongoClient).getDatabase("adeptjDb");
            verify(mongoDatabase).getCollection("adeptjColl", TestDocument.class);
            assertInstanceOf(JacksonMongoCollection.class, repository.collection());
        }

        @Test
        @DisplayName("the injected collection is typed to the repository document class")
        void injectedCollectionIsTypedToTheDocument() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            when(rawCollection.getDocumentClass()).thenReturn(TestDocument.class);
            TestRepository repository = new TestRepository();

            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            assertEquals(TestDocument.class, repository.collection().getDocumentClass());
        }

        @Test
        @DisplayName("the collection name comes from the service property, not from @MongoCollection")
        void servicePropertiesWinOverTheAnnotation() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("propertyDb", "propertyColl");
            when(rawCollection.getNamespace()).thenReturn(new MongoNamespace("propertyDb", "propertyColl"));
            TestRepository repository = new TestRepository();

            lifecycle.bindMongoRepository(repository, properties("propertyDb", "propertyColl"));

            assertEquals("propertyDb.propertyColl", repository.collection().getNamespace().getFullName());
            verify(mongoDatabase).getCollection("propertyColl", TestDocument.class);
        }

        @Test
        @DisplayName("the collection is built with the standard UUID representation and a Jackson codec registry")
        void theCollectionAdoptsTheStandardUuidRepresentation() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            ArgumentCaptor<CodecRegistry> captor = ArgumentCaptor.forClass(CodecRegistry.class);

            lifecycle.bindMongoRepository(new TestRepository(), properties("db", "coll"));

            verify(rawCollection).withCodecRegistry(captor.capture());
            assertInstanceOf(JacksonCodecRegistry.class, captor.getValue());
            assertEquals(UuidRepresentation.STANDARD, ((JacksonCodecRegistry) captor.getValue())
                    .getUuidRepresentation());
        }

        @Test
        @DisplayName("the repository also receives the wrapped client")
        void bindAlsoInjectsTheWrappedClient() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            TestRepository repository = new TestRepository();

            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            assertInstanceOf(MongoClientWrapper.class, repository.client());
        }

        @Test
        @DisplayName("the injected client cannot be closed by the repository")
        void injectedClientCannotBeClosed() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            TestRepository repository = new TestRepository();
            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            assertThrows(UnsupportedOperationException.class, () -> repository.client().close());

            verify(mongoClient, never()).close();
        }

        @Test
        @DisplayName("binding twice with different names re-resolves the collection")
        void bindingTwiceReplacesTheCollection() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "first");
            when(mongoDatabase.getCollection("second", TestDocument.class)).thenReturn(rawCollection);
            TestRepository repository = new TestRepository();

            lifecycle.bindMongoRepository(repository, properties("db", "first"));
            lifecycle.bindMongoRepository(repository, properties("db", "second"));

            verify(mongoDatabase).getCollection("first", TestDocument.class);
            verify(mongoDatabase).getCollection("second", TestDocument.class);
        }

        @Test
        @DisplayName("a failed bind leaves the repository completely unwired")
        void aFailedBindDoesNotHalfWireTheRepository() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            TestRepository repository = new TestRepository();

            assertThrows(MongoRepositoryBindException.class,
                    () -> lifecycle.bindMongoRepository(repository, properties("db", null)));

            assertThrows(IllegalStateException.class, repository::collection);
            assertThrows(IllegalStateException.class, repository::client);
        }

        @Test
        @DisplayName("the SCR property keys are derived from DocumentInfo.PREFIX_")
        void usesTheDocumentInfoPropertyKeys() {
            assertEquals("mongodb.", DocumentInfo.PREFIX_);
            assertEquals(DB_KEY, DocumentInfo.PREFIX_ + "database.name");
            assertEquals(COLLECTION_KEY, DocumentInfo.PREFIX_ + "collection.name");
        }
    }

    @Nested
    @DisplayName("#unbindMongoRepository(MongoRepository)")
    class Unbind {

        @Test
        @DisplayName("the collection and the client are nulled out so the repository cannot keep using them")
        void nullsOutBothCollaborators() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            TestRepository repository = new TestRepository();
            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            lifecycle.unbindMongoRepository(repository);

            assertThrows(IllegalStateException.class, repository::collection);
            assertThrows(IllegalStateException.class, repository::client);
        }

        @Test
        @DisplayName("unbinding a repository that was never bound is a no-op")
        void unbindingAnUnboundRepositoryIsANoOp() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            TestRepository repository = new TestRepository();

            lifecycle.unbindMongoRepository(repository);

            assertThrows(IllegalStateException.class, repository::collection);
            verify(mongoClient, never()).close();
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("a non AbstractMongoRepository is silently ignored instead of throwing")
        void ignoresARawMongoRepository() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            lifecycle.unbindMongoRepository(mock(MongoRepository.class));

            verify(mongoClient, never()).getDatabase(anyString());
        }

        @Test
        @DisplayName("a null repository is tolerated by the instanceof guard")
        void ignoresANullRepository() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();

            lifecycle.unbindMongoRepository(null);

            verify(mongoClient, never()).getDatabase(anyString());
        }

        @Test
        @DisplayName("unbinding does not close the shared client")
        void unbindingDoesNotCloseTheClient() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            TestRepository repository = new TestRepository();
            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            lifecycle.unbindMongoRepository(repository);

            verify(mongoClient, never()).close();
        }

        @Test
        @DisplayName("unbinding twice is harmless")
        void unbindTwiceIsHarmless() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            TestRepository repository = new TestRepository();
            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            lifecycle.unbindMongoRepository(repository);
            lifecycle.unbindMongoRepository(repository);

            assertThrows(IllegalStateException.class, repository::collection);
        }

        @Test
        @DisplayName("a repository can be bound again after being unbound")
        void rebindAfterUnbind() {
            noAuth("127.0.0.1:27017");
            MongoClientLifecycle lifecycle = newLifecycle();
            stubCollectionChain("db", "coll");
            TestRepository repository = new TestRepository();
            lifecycle.bindMongoRepository(repository, properties("db", "coll"));
            lifecycle.unbindMongoRepository(repository);

            lifecycle.bindMongoRepository(repository, properties("db", "coll"));

            assertInstanceOf(JacksonMongoCollection.class, repository.collection());
        }
    }

    // ------------------------------------------------------------- fixtures

    @MongoCollection(name = "annotated_collection_name")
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
