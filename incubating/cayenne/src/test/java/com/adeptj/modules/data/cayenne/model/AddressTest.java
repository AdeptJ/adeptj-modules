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
import org.apache.cayenne.exp.Property;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.Serializable;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for the {@link Address} persistent type, the to-one side of the users relationship.
 */
@DisplayName("Address")
class AddressTest {

    private Address address;

    @BeforeEach
    void createADetachedAddress() {
        address = new Address();
    }

    static Stream<Arguments> properties() {
        return Stream.of(
                Arguments.of(Address.CITY, "city", String.class),
                Arguments.of(Address.COUNTRY, "country", String.class),
                Arguments.of(Address.PIN, "pin", String.class),
                Arguments.of(Address.STATE, "state", String.class),
                Arguments.of(Address.USER, "user", Users.class));
    }

    static Stream<Arguments> stringAttributes() {
        return Stream.of(
                Arguments.of("city", (BiConsumer<Address, String>) Address::setCity,
                        (Function<Address, String>) Address::getCity),
                Arguments.of("country", (BiConsumer<Address, String>) Address::setCountry,
                        (Function<Address, String>) Address::getCountry),
                Arguments.of("pin", (BiConsumer<Address, String>) Address::setPin,
                        (Function<Address, String>) Address::getPin),
                Arguments.of("state", (BiConsumer<Address, String>) Address::setState,
                        (Function<Address, String>) Address::getState));
    }

    @Nested
    @DisplayName("generated property constants")
    class PropertyConstants {

        @ParameterizedTest(name = "{1} is the {2} attribute")
        @MethodSource("com.adeptj.modules.data.cayenne.model.AddressTest#properties")
        void everyConstantNamesItsOwnAttribute(Property<?> property, String name, Class<?> type) {
            assertEquals(name, property.getName());
            assertEquals(type, property.getType());
        }

        @Test
        @DisplayName("the generated primary key column is ID")
        void declaresThePrimaryKeyColumn() {
            assertEquals("ID", Address.ID_PK_COLUMN);
        }

        @Test
        @DisplayName("the to-one constant targets the Users entity")
        void theUserConstantTargetsUsers() {
            assertEquals(Users.class, Address.USER.getType());
        }

        @Test
        @DisplayName("expressions built from the constants are offline safe")
        void expressionsAreOfflineSafe() {
            assertEquals("city = \"Bengaluru\"", Address.CITY.eq("Bengaluru").toString());
        }

        @Test
        @DisplayName("two expressions on the same property are independent objects")
        void expressionsAreIndependentPerCall() {
            assertNotSame(Address.CITY.eq("a"), Address.CITY.eq("a"));
            assertEquals(Address.CITY.eq("a").toString(), Address.CITY.eq("a").toString());
        }
    }

    @Nested
    @DisplayName("attributes")
    class Attributes {

        @ParameterizedTest(name = "{0} round trips")
        @MethodSource("com.adeptj.modules.data.cayenne.model.AddressTest#stringAttributes")
        void settersAndGettersRoundTrip(String name, BiConsumer<Address, String> setter,
                                        Function<Address, String> getter) {
            assertNull(getter.apply(address), name + " should start out null");

            setter.accept(address, "value-of-" + name);

            assertEquals("value-of-" + name, getter.apply(address));
        }

        @ParameterizedTest(name = "the {1} setter and the direct write share a field")
        @MethodSource("com.adeptj.modules.data.cayenne.model.AddressTest#stringAttributes")
        void theSetterAndTheDirectWriteShareAField(String name, BiConsumer<Address, String> setter,
                                                   Function<Address, String> getter) {
            setter.accept(address, "via-setter");

            assertEquals("via-setter", address.readPropertyDirectly(name));

            address.writePropertyDirectly(name, "via-direct-write");

            assertEquals("via-direct-write", getter.apply(address));
        }

        @ParameterizedTest(name = "{0} can be cleared again")
        @MethodSource("com.adeptj.modules.data.cayenne.model.AddressTest#stringAttributes")
        void attributesCanBeCleared(String name, BiConsumer<Address, String> setter,
                                    Function<Address, String> getter) {
            setter.accept(address, "value");

            setter.accept(address, null);

            assertNull(getter.apply(address));
        }

        @Test
        @DisplayName("values are stored verbatim")
        void valuesAreNotNormalised() {
            address.setPin("  560 001  ");

            assertEquals("  560 001  ", address.getPin());
        }
    }

    @Nested
    @DisplayName("the to-one relationship")
    class ToOneRelationship {

        @Test
        @DisplayName("the owner is null until it is set")
        void ownerIsNullInitially() {
            assertNull(address.getUser());
        }

        @Test
        @DisplayName("clearing an already empty owner is a no-op, not a failure")
        void clearingAnEmptyOwnerIsANoOp() {
            address.setUser(null);

            assertNull(address.getUser());
        }

        @Test
        @DisplayName("SUSPECTED BUG: setting an owner needs an ObjectContext, so it NPEs on a new object")
        void settingAnOwnerRequiresAContext() {
            assertThrows(NullPointerException.class, () -> address.setUser(new Users()));
        }

        @Test
        @DisplayName("the owner can be written directly and is read back by getUser")
        void theOwnerCanBeWrittenDirectly() {
            Users owner = new Users();

            address.writePropertyDirectly("user", owner);

            assertSame(owner, address.getUser());
        }

        @Test
        @DisplayName("a detached owner written directly is not linked back to the addresses list")
        void directWritesDoNotMaintainTheReverseSide() {
            Users owner = new Users();
            address.writePropertyDirectly("user", owner);

            assertNull(owner.readPropertyDirectly("addresses"));
        }
    }

    @Nested
    @DisplayName("direct property access")
    class DirectPropertyAccess {

        @ParameterizedTest(name = "readPropertyDirectly(\"{1}\") is null on a fresh object")
        @MethodSource("com.adeptj.modules.data.cayenne.model.AddressTest#properties")
        void everyKnownPropertyIsReadable(Property<?> property, String name, Class<?> type) {
            assertNull(address.readPropertyDirectly(name));
        }

        @Test
        @DisplayName("every known attribute accepts a direct write")
        void everyKnownPropertyIsWritable() {
            address.writePropertyDirectly("city", "Bengaluru");
            address.writePropertyDirectly("country", "India");
            address.writePropertyDirectly("pin", "560001");
            address.writePropertyDirectly("state", "KA");

            assertEquals("Bengaluru", address.readPropertyDirectly("city"));
            assertEquals("India", address.readPropertyDirectly("country"));
            assertEquals("560001", address.readPropertyDirectly("pin"));
            assertEquals("KA", address.readPropertyDirectly("state"));
        }

        @Test
        @DisplayName("an unknown attribute reads back as null")
        void unknownPropertyReadsNull() {
            assertNull(address.readPropertyDirectly("notAnAttribute"));
        }

        @Test
        @DisplayName("writing an unknown attribute is rejected with the Cayenne message")
        void unknownPropertyWriteIsRejected() {
            IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                    () -> address.writePropertyDirectly("notAnAttribute", "x"));

            assertEquals("Unknown property: notAnAttribute", thrown.getMessage());
        }

        @Test
        @DisplayName("a null property name is rejected on both sides")
        void nullPropertyNameIsRejected() {
            assertThrows(IllegalArgumentException.class, () -> address.readPropertyDirectly(null));
            assertThrows(IllegalArgumentException.class, () -> address.writePropertyDirectly(null, "x"));
        }

        @Test
        @DisplayName("writing a non String into a String attribute fails with a ClassCastException")
        void wrongValueTypeIsRejectedByTheCast() {
            assertThrows(ClassCastException.class, () -> address.writePropertyDirectly("city", 42));
        }
    }

    @Nested
    @DisplayName("class shape")
    class ClassShape {

        @Test
        @DisplayName("it is a Cayenne DataObject and Serializable")
        void isADataObject() {
            assertInstanceOf(DataObject.class, address);
            assertInstanceOf(BaseDataObject.class, address);
            assertInstanceOf(Serializable.class, address);
        }

        @Test
        @DisplayName("a new persistent object has neither a context nor an object id")
        void isDetachedWithoutAnId() {
            assertNull(address.getObjectContext());
            assertNull(address.getObjectId());
        }

        @Test
        @DisplayName("the hand written subclass adds nothing but its serial version uid")
        void theSubclassAddsNoFields() {
            assertEquals(1, Address.class.getDeclaredFields().length);
            assertEquals("serialVersionUID", Address.class.getDeclaredFields()[0].getName());
        }

        @Test
        @DisplayName("the generated base class declares a field for every mapped attribute")
        void theGeneratedBaseDeclaresTheMapping() {
            List<String> declared = Arrays.stream(com.adeptj.modules.data.cayenne.model.auto._Address.class
                            .getDeclaredFields())
                    .filter(field -> !field.isSynthetic())
                    .map(Field::getName)
                    .filter(name -> !"serialVersionUID".equals(name))
                    .toList();

            assertEquals(List.of("ID_PK_COLUMN", "CITY", "COUNTRY", "PIN", "STATE", "USER", "city", "country",
                    "pin", "state", "user"), declared);
        }
    }
}
