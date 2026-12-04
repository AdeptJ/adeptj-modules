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

package com.adeptj.modules.data.cayenne.model;

import org.apache.cayenne.BaseDataObject;
import org.apache.cayenne.DataObject;
import org.apache.cayenne.ObjectContext;
import org.apache.cayenne.exp.Property;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Tests for the {@link Users} persistent type and the Cayenne contract its generated base class depends on.
 *
 * <p>Everything runs on a detached object: a {@code BaseDataObject} that was never registered with an
 * {@code ObjectContext} reads and writes its own fields without needing a Cayenne runtime, which keeps these
 * assertions offline and deterministic.</p>
 */
@DisplayName("Users")
class UsersTest {

    private Users user;

    @BeforeEach
    void createADetachedUser() {
        user = new Users();
    }

    static Stream<Arguments> properties() {
        return Stream.of(
                Arguments.of(Users.EMAIL, "email", String.class),
                Arguments.of(Users.FIRST_NAME, "firstName", String.class),
                Arguments.of(Users.LAST_NAME, "lastName", String.class),
                Arguments.of(Users.MOBILE_NO, "mobileNo", String.class),
                Arguments.of(Users.ADDRESSES, "addresses", List.class));
    }

    static Stream<Arguments> stringAttributes() {
        return Stream.of(
                Arguments.of("email", (BiConsumer<Users, String>) Users::setEmail,
                        (Function<Users, String>) Users::getEmail),
                Arguments.of("firstName", (BiConsumer<Users, String>) Users::setFirstName,
                        (Function<Users, String>) Users::getFirstName),
                Arguments.of("lastName", (BiConsumer<Users, String>) Users::setLastName,
                        (Function<Users, String>) Users::getLastName),
                Arguments.of("mobileNo", (BiConsumer<Users, String>) Users::setMobileNo,
                        (Function<Users, String>) Users::getMobileNo));
    }

    @Nested
    @DisplayName("generated property constants")
    class PropertyConstants {

        @ParameterizedTest(name = "{1} is the {2} attribute")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#properties")
        void everyConstantNamesItsOwnAttribute(Property<?> property, String name, Class<?> type) {
            assertEquals(name, property.getName());
            assertEquals(type, property.getType());
        }

        @Test
        @DisplayName("the generated primary key column is ID")
        void declaresThePrimaryKeyColumn() {
            assertEquals("ID", Users.ID_PK_COLUMN);
        }

        @Test
        @DisplayName("the five constants cover five distinct attributes")
        void constantsAreDistinct() {
            assertEquals(5, List.of(Users.EMAIL, Users.FIRST_NAME, Users.LAST_NAME, Users.MOBILE_NO,
                    Users.ADDRESSES).stream().map(Property::getName).distinct().count());
        }

        @Test
        @DisplayName("expressions built from the constants are offline safe")
        void expressionsAreOfflineSafe() {
            assertEquals("email = \"a@adeptj.com\"", Users.EMAIL.eq("a@adeptj.com").toString());
            assertEquals("firstName like \"John%\"", Users.FIRST_NAME.like("John%").toString());
        }
    }

    @Nested
    @DisplayName("attributes")
    class Attributes {

        @ParameterizedTest(name = "{0} round trips")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#stringAttributes")
        void settersAndGettersRoundTrip(String name, BiConsumer<Users, String> setter,
                                        Function<Users, String> getter) {
            assertNull(getter.apply(user), name + " should start out null");

            setter.accept(user, "value-of-" + name);

            assertEquals("value-of-" + name, getter.apply(user));
        }

        @ParameterizedTest(name = "the last write to {0} wins")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#stringAttributes")
        void theLastWriteWins(String name, BiConsumer<Users, String> setter, Function<Users, String> getter) {
            setter.accept(user, "first");

            setter.accept(user, "second");

            assertEquals("second", getter.apply(user));
        }

        @ParameterizedTest(name = "{0} can be cleared again")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#stringAttributes")
        void attributesCanBeCleared(String name, BiConsumer<Users, String> setter, Function<Users, String> getter) {
            setter.accept(user, "value");

            setter.accept(user, null);

            assertNull(getter.apply(user));
        }

        @ParameterizedTest(name = "the {1} setter and the direct write share a field")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#stringAttributes")
        void theSetterAndTheDirectWriteShareAField(String name, BiConsumer<Users, String> setter,
                                                   Function<Users, String> getter) {
            setter.accept(user, "via-setter");

            assertEquals("via-setter", user.readPropertyDirectly(name));

            user.writePropertyDirectly(name, "via-direct-write");

            assertEquals("via-direct-write", getter.apply(user));
        }

        @Test
        @DisplayName("an empty string is a value, not a missing value")
        void emptyStringsAreStored() {
            user.setEmail("");

            assertEquals("", user.getEmail());
        }

        @Test
        @DisplayName("unicode and whitespace survive untouched")
        void valuesAreNotNormalised() {
            user.setFirstName("  Jürgen  ");

            assertEquals("  Jürgen  ", user.getFirstName());
        }

        @Test
        @DisplayName("writeProperty reaches the same field the getter reads")
        void writePropertyUsesTheSameField() {
            user.writeProperty("email", "via-write-property@adeptj.com");

            assertEquals("via-write-property@adeptj.com", user.getEmail());
            assertEquals("via-write-property@adeptj.com", user.readPropertyDirectly("email"));
        }
    }

    @Nested
    @DisplayName("direct property access")
    class DirectPropertyAccess {

        @ParameterizedTest(name = "readPropertyDirectly(\"{1}\") is null on a fresh object")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#properties")
        void everyKnownPropertyIsReadable(Property<?> property, String name, Class<?> type) {
            assertNull(user.readPropertyDirectly(name));
        }

        @ParameterizedTest(name = "writePropertyDirectly(\"{1}\") reaches the field")
        @MethodSource("com.adeptj.modules.data.cayenne.model.UsersTest#properties")
        void everyKnownPropertyIsWritable(Property<?> property, String name, Class<?> type) {
            user.writePropertyDirectly(name, "raw");

            assertEquals("raw", user.readPropertyDirectly(name));
        }

        @Test
        @DisplayName("the to-many holder is stored verbatim and read back by getAddresses")
        void theToManyHolderIsStoredVerbatim() {
            List<Address> addresses = new ArrayList<>();
            addresses.add(new Address());

            user.writePropertyDirectly("addresses", addresses);

            assertSame(addresses, user.getAddresses());
        }

        @Test
        @DisplayName("an unknown attribute reads back as null")
        void unknownPropertyReadsNull() {
            assertNull(user.readPropertyDirectly("notAnAttribute"));
        }

        @Test
        @DisplayName("writing an unknown attribute is rejected with the Cayenne message")
        void unknownPropertyWriteIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> user.writePropertyDirectly("notAnAttribute", "x"));

            assertEquals("Unknown property: notAnAttribute", thrown.getMessage());
        }

        @Test
        @DisplayName("a null property name is rejected on both sides")
        void nullPropertyNameIsRejected() {
            assertThrows(IllegalArgumentException.class, () -> user.readPropertyDirectly(null));
            assertThrows(IllegalArgumentException.class, () -> user.writePropertyDirectly(null, "x"));
        }

        @Test
        @DisplayName("readProperty on a detached object returns the raw field value")
        void readPropertyReturnsTheRawValue() {
            user.setEmail("raw@adeptj.com");

            assertEquals("raw@adeptj.com", user.readProperty("email"));
            assertNull(user.readProperty("addresses"));
        }
    }

    @Nested
    @DisplayName("relationship helpers")
    class Relationships {

        @Test
        @DisplayName("the to-many holder is null until something is written")
        void addressesAreNullInitially() {
            assertNull(user.getAddresses());
        }

        @Test
        @DisplayName("adding a null address is rejected with an explicit message")
        void addingNullIsRejected() {
            NullPointerException thrown = assertThrows(NullPointerException.class,
                    () -> user.addToAddresses(null));

            assertEquals("Attempt to add null target DataObject.", thrown.getMessage());
        }

        @Test
        @DisplayName("SUSPECTED BUG: the relationship helpers need an ObjectContext, so they NPE on a new object")
        void relationshipHelpersRequireAContext() {
            assertThrows(NullPointerException.class, () -> user.addToAddresses(new Address()));
            assertThrows(NullPointerException.class, () -> user.removeFromAddresses(new Address()));
        }

        @Test
        @DisplayName("the relationship constant is declared as a List property")
        void theRelationshipConstantIsTypedList() {
            assertEquals(List.class, Users.ADDRESSES.getType());
            assertEquals("addresses", Users.ADDRESSES.getName());
        }

        @Test
        @DisplayName("removing an address needs a context too")
        void removingAlsoRequiresAContext() {
            user.writePropertyDirectly("addresses", new ArrayList<>());

            assertThrows(NullPointerException.class, () -> user.removeFromAddresses(new Address()));
        }
    }

    @Nested
    @DisplayName("detached state")
    class DetachedState {

        @Test
        @DisplayName("a new persistent object has neither a context nor an object id")
        void isDetachedWithoutAnId() {
            assertNull(user.getObjectContext());
            assertNull(user.getObjectId());
        }

        @Test
        @DisplayName("the context reference can be assigned and read back")
        void theContextCanBeAssigned() {
            ObjectContext context = mock(ObjectContext.class);

            user.setObjectContext(context);

            assertSame(context, user.getObjectContext());
        }

        @Test
        @DisplayName("it is a Cayenne DataObject and Serializable")
        void isADataObject() {
            assertInstanceOf(DataObject.class, user);
            assertInstanceOf(BaseDataObject.class, user);
            assertInstanceOf(Serializable.class, user);
        }

        @Test
        @DisplayName("the hand written subclass adds nothing but its serial version uid")
        void theSubclassAddsNoFields() {
            assertEquals(1, Users.class.getDeclaredFields().length);
            assertEquals("serialVersionUID", Users.class.getDeclaredFields()[0].getName());
        }

        @Test
        @DisplayName("the generated base class declares a field for every mapped attribute")
        void theGeneratedBaseDeclaresTheMapping() {
            List<String> declared = java.util.Arrays
                    .stream(com.adeptj.modules.data.cayenne.model.auto._Users.class.getDeclaredFields())
                    .filter(field -> !field.isSynthetic())
                    .map(java.lang.reflect.Field::getName)
                    .filter(name -> !"serialVersionUID".equals(name))
                    .toList();

            assertEquals(List.of("ID_PK_COLUMN", "EMAIL", "FIRST_NAME", "LAST_NAME", "MOBILE_NO", "ADDRESSES",
                    "email", "firstName", "lastName", "mobileNo", "addresses"), declared);
        }
    }
}
