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

package com.adeptj.modules.data.mongodb.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mongojack.ObjectId;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link BaseDocument}, the id holder every mongojack mapped document extends.
 *
 * <p>The mapping contract mongojack relies on (a bean property named {@code _id} whose read accessor carries
 * {@code @ObjectId}) is asserted through reflection because a wrong annotation target silently breaks id
 * mapping at runtime.</p>
 */
@DisplayName("BaseDocument")
class BaseDocumentTest {

    /**
     * The only concrete shape mongojack can map, mirrors what real documents look like.
     */
    static class SampleDocument extends BaseDocument {
    }

    @Nested
    @DisplayName("#get_id() / #set_id(String)")
    class Accessors {

        @Test
        @DisplayName("a freshly created document has no id yet")
        void idStartsNull() {
            assertNull(new SampleDocument().get_id());
        }

        @ParameterizedTest(name = "set_id(\"{0}\") then get_id() returns \"{0}\"")
        @CsvSource(delimiter = '|', value = {
                "507f1f77bcf86cd799439011",
                "abc",
                "a|b",
                "' '"
        })
        void storesAndReturnsTheId(String id) {
            SampleDocument document = new SampleDocument();

            document.set_id(id);

            assertEquals(id, document.get_id());
        }

        @Test
        void emptyStringIdIsStoredAsIs() {
            SampleDocument document = new SampleDocument();

            document.set_id("");

            assertEquals("", document.get_id());
        }

        @Test
        @DisplayName("the setter is not write-once, it simply overwrites")
        void overwritesThePreviousId() {
            SampleDocument document = new SampleDocument();
            document.set_id("first");

            document.set_id("second");

            assertEquals("second", document.get_id());
        }

        @Test
        @DisplayName("the id can be cleared back to null")
        void canBeClearedToNull() {
            SampleDocument document = new SampleDocument();
            document.set_id("first");

            document.set_id(null);

            assertNull(document.get_id());
        }

        @Test
        @DisplayName("each instance owns its own id")
        void instancesAreIndependent() {
            SampleDocument first = new SampleDocument();
            SampleDocument second = new SampleDocument();

            first.set_id("only-first");

            assertEquals("only-first", first.get_id());
            assertNull(second.get_id());
            assertNotSame(first, second);
        }
    }

    @Nested
    @DisplayName("mongojack mapping contract")
    class MappingContract {

        @Test
        @DisplayName("the getter carries @ObjectId, which is what makes mongojack read the _id field")
        void getterIsAnnotatedWithObjectId() throws Exception {
            Method getter = BaseDocument.class.getMethod("get_id");

            assertNotNull(getter.getAnnotation(ObjectId.class));
        }

        @Test
        @DisplayName("the setter is deliberately NOT annotated with @ObjectId")
        void setterIsNotAnnotated() throws Exception {
            Method setter = BaseDocument.class.getMethod("set_id", String.class);

            assertNull(setter.getAnnotation(ObjectId.class));
        }

        @Test
        @DisplayName("the backing field is a private String named _id")
        void backingFieldIsAPrivateStringNamedId() throws Exception {
            Field field = BaseDocument.class.getDeclaredField("_id");

            assertEquals("_id", field.getName());
            assertEquals(String.class, field.getType());
            assertTrue(Modifier.isPrivate(field.getModifiers()));
        }

        @Test
        @DisplayName("the accessor pair is a valid bean property so Jackson can map it")
        void accessorsFollowTheBeanConvention() throws Exception {
            Method getter = BaseDocument.class.getMethod("get_id");
            Method setter = BaseDocument.class.getMethod("set_id", String.class);

            assertEquals(String.class, getter.getReturnType());
            assertEquals(void.class, setter.getReturnType());
            assertTrue(Modifier.isPublic(getter.getModifiers()));
            assertTrue(Modifier.isPublic(setter.getModifiers()));
        }

        @Test
        @DisplayName("the class stays abstract so it can only be used as a base")
        void isAbstract() {
            assertTrue(Modifier.isAbstract(BaseDocument.class.getModifiers()));
        }

        @Test
        @DisplayName("@ObjectId is retained at runtime, otherwise the annotation is invisible to mongojack")
        void objectIdAnnotationIsRetained() {
            assertNotNull(ObjectId.class.getAnnotation(java.lang.annotation.Retention.class));
            assertEquals(java.lang.annotation.RetentionPolicy.RUNTIME,
                    ObjectId.class.getAnnotation(java.lang.annotation.Retention.class).value());
        }
    }

    @Nested
    @DisplayName("identity semantics")
    class Identity {

        @Test
        @DisplayName("BaseDocument overrides neither equals nor hashCode, so identity semantics apply")
        void equalsAndHashCodeAreNotOverridden() {
            List<String> declared = Arrays.stream(BaseDocument.class.getDeclaredMethods())
                    .map(Method::getName)
                    .toList();

            assertEquals(Set.of("get_id", "set_id"), Set.copyOf(declared));
        }

        @Test
        @DisplayName("a document is only equal to itself even when another holds the same id")
        void equalityIsReferenceIdentity() {
            SampleDocument first = new SampleDocument();
            first.set_id("same");
            SampleDocument second = new SampleDocument();
            second.set_id("same");

            assertEquals(first.get_id(), second.get_id());
            assertTrue(first.equals(first));
            assertTrue(!first.equals(second), "documents are not value-equal, they are identity-equal");
        }

        @Test
        @DisplayName("adding the same document twice by reference yields one Set entry")
        void setUsesReferenceIdentity() {
            SampleDocument document = new SampleDocument();
            document.set_id("x");

            Set<SampleDocument> set = new HashSet<>(Arrays.asList(document, document));

            assertEquals(1, set.size());
        }

        @Test
        @DisplayName("two documents with the same id are two distinct Set entries")
        void sameIdDoesNotDeduplicate() {
            SampleDocument first = new SampleDocument();
            first.set_id("dup");
            SampleDocument second = new SampleDocument();
            second.set_id("dup");

            assertEquals(2, new HashSet<>(Arrays.asList(first, second)).size());
        }
    }
}
