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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.annotation.Annotation;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Freezes the shape of the exported {@code com.adeptj.modules.data.mybatis.api} package.
 *
 * <p>This package is a {@code @ConsumerType} API: bundles compiled against it will break the moment a
 * signature moves. The behaviour itself is covered by {@code AbstractMyBatisRepositoryTest}, so what is
 * asserted here is the surface - the exact method set, the erased overload pairs that make
 * {@code findById(String, ID)} and {@code findById(Class, ID)} distinguishable, and the fact that the
 * versioning annotations are build-time only.</p>
 */
@DisplayName("the mybatis-api surface")
class MyBatisApiContractTest {

    /** {@code name(erasedParameterTypes)} for every declared method, sorted. */
    private static List<String> signatures(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .map(method -> method.getName() + "(" + Arrays.stream(method.getParameterTypes())
                        .map(Class::getName)
                        .collect(Collectors.joining(", ")) + ")")
                .sorted()
                .toList();
    }

    /** Resolves the short parameter names used by the return-type table. */
    private static Class<?> typeOf(String simpleName) {
        return switch (simpleName) {
            case "String" -> String.class;
            case "Class" -> Class.class;
            case "Map" -> java.util.Map.class;
            case "Function" -> Function.class;
            case "Object" -> Object.class;
            default -> throw new IllegalArgumentException("unknown parameter type " + simpleName);
        };
    }

    @Nested
    @DisplayName("MyBatisRepository")
    class RepositoryInterface {

        @Test
        @DisplayName("the published method set, exactly")
        void methodSet() {
            assertEquals(List.of(
                    "deleteById(java.lang.Class, java.lang.Object)",
                    "deleteById(java.lang.String, java.lang.Object)",
                    "doInSession(java.util.function.Function)",
                    "findAll(java.lang.Class)",
                    "findAll(java.lang.String)",
                    "findById(java.lang.Class, java.lang.Object)",
                    "findById(java.lang.String, java.lang.Object)",
                    "findOne(java.lang.Class, java.util.Map)",
                    "insert(java.lang.Class, java.lang.Object)",
                    "insert(java.lang.String, java.lang.Object)",
                    "update(java.lang.Class, java.lang.Object)",
                    "update(java.lang.String, java.lang.Object)"),
                    signatures(MyBatisRepository.class));
        }

        @Test
        @DisplayName("the statement based and mapper based overloads survive erasure as distinct methods")
        void overloadsSurviveErasure() throws Exception {
            // both ID parameters erase to Object, so what tells the pair apart is the first parameter
            assertNotNull(MyBatisRepository.class.getMethod("findById", String.class, Object.class));
            assertNotNull(MyBatisRepository.class.getMethod("findById", Class.class, Object.class));
            assertNotNull(MyBatisRepository.class.getMethod("insert", String.class, Object.class));
            assertNotNull(MyBatisRepository.class.getMethod("insert", Class.class, Object.class));
        }

        @ParameterizedTest(name = "{0}({1}) returns {2}")
        @CsvSource(delimiter = '|', value = {
                "findById|String,Object|Object",
                "findById|Class,Object|Object",
                "findOne|Class,Map|Object",
                "findAll|String|List",
                "findAll|Class|List",
                "insert|String,Object|void",
                "insert|Class,Object|void",
                "update|String,Object|void",
                "update|Class,Object|void",
                "deleteById|String,Object|void",
                "deleteById|Class,Object|void",
                "doInSession|Function|Object"
        })
        @DisplayName("reads return a value and writes return nothing, which is why a write cannot report rows")
        void returnTypes(String name, String parameters, String returnType) throws Exception {
            Class<?>[] parameterTypes = Arrays.stream(parameters.split(","))
                    .map(MyBatisApiContractTest::typeOf)
                    .toArray(Class[]::new);

            assertEquals(returnType, MyBatisRepository.class.getMethod(name, parameterTypes)
                    .getReturnType().getSimpleName());
        }


        @Test
        @DisplayName("it is an interface with two type parameters and no static or default methods")
        void shape() {
            assertTrue(MyBatisRepository.class.isInterface());
            assertArrayEquals(new String[]{"T", "ID"}, Arrays.stream(MyBatisRepository.class.getTypeParameters())
                    .map(java.lang.reflect.TypeVariable::getName)
                    .toArray(String[]::new));
            assertTrue(Arrays.stream(MyBatisRepository.class.getDeclaredMethods())
                    .noneMatch(m -> Modifier.isStatic(m.getModifiers()) || m.isDefault()));
        }

        @Test
        @DisplayName("doInSession takes a Function, so the caller decides what the session is for")
        void doInSessionParameter() throws Exception {
            assertEquals(Function.class,
                    MyBatisRepository.class.getMethod("doInSession", Function.class)
                            .getParameterTypes()[0]);
        }
    }

    @Nested
    @DisplayName("BaseMapper")
    class MapperInterface {

        @Test
        @DisplayName("the published method set, exactly")
        void methodSet() {
            assertEquals(List.of(
                    "deleteById(java.lang.Object)",
                    "deleteMany(java.util.Map)",
                    "findAll()",
                    "findById(java.lang.Object)",
                    "findMany(java.util.Map)",
                    "findOne(java.util.Map)",
                    "insert(java.lang.Object)",
                    "update(java.lang.Object)",
                    "updateMany(java.util.Map)",
                    "updateMany(java.util.Map, java.util.Map)"),
                    signatures(BaseMapper.class));
        }

        @Test
        @DisplayName("findMany and findOne differ only in their return type")
        void findManyDiffersByReturnType() throws Exception {
            assertEquals(List.class, BaseMapper.class.getMethod("findMany", java.util.Map.class)
                    .getReturnType());
            assertEquals(Object.class, BaseMapper.class.getMethod("findOne", java.util.Map.class)
                    .getReturnType());
        }

        @Test
        @DisplayName("updateMany is overloaded on arity, not on type")
        void updateManyOverloads() throws Exception {
            assertNotNull(BaseMapper.class.getMethod("updateMany", java.util.Map.class));
            assertNotNull(BaseMapper.class.getMethod("updateMany", java.util.Map.class, java.util.Map.class));
        }

        @Test
        @DisplayName("it is an interface with two type parameters, and MyBatis implements it at runtime")
        void shape() {
            assertTrue(BaseMapper.class.isInterface());
            assertEquals(2, BaseMapper.class.getTypeParameters().length);
            // MyBatis supplies the implementation through a MapperProxy, so nothing here may be final
            assertTrue(Arrays.stream(BaseMapper.class.getDeclaredMethods())
                    .allMatch(m -> Modifier.isAbstract(m.getModifiers())));
        }
    }

    @Nested
    @DisplayName("MyBatisInfoProvider")
    class InfoProviderInterface {

        @Test
        @DisplayName("it has exactly one method, getMappers")
        void methodSet() {
            assertEquals(List.of("getMappers()"), signatures(MyBatisInfoProvider.class));
        }

        @Test
        @DisplayName("getMappers returns a Set of raw classes, not mapper instances")
        void returnType() throws Exception {
            assertEquals(java.util.Set.class, MyBatisInfoProvider.class.getMethod("getMappers")
                    .getReturnType());
        }

        @Test
        @DisplayName("a provider with no mappers returns an empty Set, not null, by convention")
        void anEmptyProviderIsLegal() {
            MyBatisInfoProvider provider = java.util.Set::of;

            assertTrue(provider.getMappers().isEmpty());
        }
    }

    @Nested
    @DisplayName("the versioning annotations")
    class Versioning {

        @ParameterizedTest(name = "{0} is CLASS retained")
        @CsvSource({"com.adeptj.modules.data.mybatis.api.MyBatisRepository",
                "com.adeptj.modules.data.mybatis.api.MyBatisInfoProvider",
                "com.adeptj.modules.data.mybatis.api.AbstractMyBatisRepository"})
        @DisplayName("the @ConsumerType marker cannot be seen at runtime, only bnd can read it")
        void consumerTypeIsBuildTimeOnly(String typeName) throws Exception {
            Class<?> type = Class.forName(typeName);

            assertNotNull(type);
            assertNull(type.getAnnotation(org.osgi.annotation.versioning.ConsumerType.class));
        }

        @Test
        @DisplayName("the annotation type itself is CLASS retained, which is the reason")
        void annotationRetention() {
            Retention retention = org.osgi.annotation.versioning.ConsumerType.class
                    .getAnnotation(Retention.class);

            assertNotNull(retention);
            assertEquals(RetentionPolicy.CLASS, retention.value());
        }

        @Test
        @DisplayName("every exported type is an interface except the repository base class")
        void typeKinds() {
            assertTrue(MyBatisRepository.class.isInterface());
            assertTrue(BaseMapper.class.isInterface());
            assertTrue(MyBatisInfoProvider.class.isInterface());
            assertTrue(Modifier.isAbstract(AbstractMyBatisRepository.class.getModifiers()));
        }

        @Test
        @DisplayName("nothing in the package carries runtime annotations that consumers could rely on")
        void noRuntimeAnnotations() {
            for (Class<?> type : List.of(MyBatisRepository.class, BaseMapper.class,
                    MyBatisInfoProvider.class, AbstractMyBatisRepository.class)) {
                List<? extends Annotation> runtime = Arrays.stream(type.getAnnotations())
                        .filter(a -> a.annotationType().getAnnotation(Retention.class) != null
                                && a.annotationType().getAnnotation(Retention.class).value()
                                == RetentionPolicy.RUNTIME)
                        .toList();

                assertEquals(List.of(), runtime, type.getName());
            }
        }
    }
}
