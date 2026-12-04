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

package com.adeptj.modules.jaxrs.api;

import jakarta.ws.rs.NameBinding;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for the {@link RequiresAuthentication} name binding. It is RUNTIME visible, so the same lookup a
 * JAX-RS implementation performs can be reproduced here.
 */
@DisplayName("RequiresAuthentication")
class RequiresAuthenticationTest {

    @Nested
    @DisplayName("annotation declaration")
    class Declaration {

        @Test
        @DisplayName("is an annotation type")
        void isAnAnnotationType() {
            assertTrue(RequiresAuthentication.class.isAnnotation());
            assertTrue(Annotation.class.isAssignableFrom(RequiresAuthentication.class));
        }

        @Test
        @DisplayName("is retained at RUNTIME so filters can be matched at request time")
        void isRuntimeRetained() {
            Retention retention = RequiresAuthentication.class.getAnnotation(Retention.class);

            assertNotNull(retention);
            assertEquals(RetentionPolicy.RUNTIME, retention.value());
        }

        @Test
        @DisplayName("can be applied to a resource class and to a resource method")
        void targetsTypesAndMethods() {
            Target target = RequiresAuthentication.class.getAnnotation(Target.class);

            assertNotNull(target);
            assertTrue(Arrays.asList(target.value()).contains(ElementType.TYPE));
            assertTrue(Arrays.asList(target.value()).contains(ElementType.METHOD));
            assertEquals(2, target.value().length);
        }

        @Test
        @DisplayName("is a JAX-RS @NameBinding, which is itself a RUNTIME marker for annotation types")
        void isANameBinding() {
            NameBinding nameBinding = RequiresAuthentication.class.getAnnotation(NameBinding.class);
            assertNotNull(nameBinding);

            // @NameBinding has no members at all: the binding name is the annotation type itself.
            assertEquals(0, NameBinding.class.getDeclaredMethods().length);
            assertEquals(RetentionPolicy.RUNTIME, NameBinding.class.getAnnotation(Retention.class).value());
            assertArrayEquals(new ElementType[] {ElementType.ANNOTATION_TYPE},
                    NameBinding.class.getAnnotation(Target.class).value());
        }

        @Test
        @DisplayName("declares no members, it is a pure marker")
        void isAMarkerAnnotation() {
            assertEquals(0, RequiresAuthentication.class.getDeclaredMethods().length);
        }

        @Test
        @DisplayName("is not @Inherited, a subclass resource must declare it again")
        void isNotInherited() {
            assertFalse(RequiresAuthentication.class.isAnnotationPresent(Inherited.class));
            assertFalse(SubClass.class.isAnnotationPresent(RequiresAuthentication.class));
        }
    }

    @Nested
    @DisplayName("lookup the way a JAX-RS implementation does it")
    class Lookup {

        @Test
        @DisplayName("found on an annotated resource class")
        void foundOnAnnotatedClass() {
            assertNotNull(AnnotatedClass.class.getAnnotation(RequiresAuthentication.class));
        }

        @Test
        @DisplayName("found on an annotated resource method")
        void foundOnAnnotatedMethod() throws Exception {
            Method method = AnnotatedClass.class.getMethod("annotated");

            assertNotNull(method.getAnnotation(RequiresAuthentication.class));
        }

        @Test
        @DisplayName("not found on a plain resource class or method")
        void notFoundOnPlainResource() throws Exception {
            assertNull(PlainClass.class.getAnnotation(RequiresAuthentication.class));
            assertNull(PlainClass.class.getMethod("get").getAnnotation(RequiresAuthentication.class));
        }

        @Test
        @DisplayName("a class level binding is visible on the class but not on its methods")
        void classBindingIsNotCopiedToMethods() throws Exception {
            assertNotNull(AnnotatedClass.class.getAnnotation(RequiresAuthentication.class));
            assertNull(AnnotatedClass.class.getMethod("notAnnotated")
                    .getAnnotation(RequiresAuthentication.class));
        }

        @Test
        @DisplayName("an annotated method carries exactly the marker and nothing else")
        void bindingIsTheOnlyExtraAnnotation() throws Exception {
            Annotation[] annotations = AnnotatedClass.class.getMethod("annotated").getAnnotations();

            assertEquals(1, annotations.length);
            assertSame(RequiresAuthentication.class, annotations[0].annotationType());
        }
    }

    @RequiresAuthentication
    public static class AnnotatedClass {

        @RequiresAuthentication
        public String annotated() {
            return "protected";
        }

        public String notAnnotated() {
            return "public";
        }
    }

    public static class SubClass extends AnnotatedClass {
    }

    public static class PlainClass {

        public String get() {
            return "open";
        }
    }
}
