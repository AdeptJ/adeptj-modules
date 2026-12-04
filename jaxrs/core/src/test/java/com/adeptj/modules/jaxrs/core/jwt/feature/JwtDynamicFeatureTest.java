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

package com.adeptj.modules.jaxrs.core.jwt.feature;

import com.adeptj.modules.jaxrs.core.jwt.filter.JwtClaimsIntrospectionFilter;
import jakarta.ws.rs.container.DynamicFeature;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.FeatureContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;

import static jakarta.ws.rs.Priorities.AUTHORIZATION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link JwtDynamicFeature}, whose whole job is the resource-class/method mapping lookup.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("JwtDynamicFeature")
class JwtDynamicFeatureTest {

    /** Placeholder used inside filterMapping rows, replaced by the real resource FQCN. */
    private static final String CLS = "%CLS%";

    @Mock
    private JwtClaimsIntrospectionFilter introspectionFilter;

    @Mock
    private JwtDynamicFeatureConfig config;

    @Mock
    private ResourceInfo resourceInfo;

    @Mock
    private FeatureContext context;

    @Nested
    @DisplayName("#configure(ResourceInfo, FeatureContext)")
    class Configure {

        @ParameterizedTest(name = "mapping [{0}] for method [{1}] registers = {2}")
        @CsvSource(delimiter = '|', value = {
                "'%CLS%=getFoo'|getFoo|true",
                "'%CLS%=getFoo,getAll'|getAll|true",
                "'%CLS%=getFoo,getAll'|getFoo|true",
                "'%CLS%=*'|getFoo|true",
                "'%CLS%=*'|anythingElse|true",
                "'%CLS%=getFoo'|getAll|false",
                "'%CLS%=getFoo,getAll'|delete|false",
                "'%OTHER%=getFoo'|getFoo|false",
                "'%OTHER%=*'|getFoo|false",
                "'%CLS%'|getFoo|false",
                "'%CLS%='|getFoo|false",
                "'=getFoo'|getFoo|false",
                "'%CLS%=a=b'|getFoo|false",
                "''|getFoo|false",
                "'%CLS%=getFoo,%CLS%=getAll'|getAll|false"
        })
        @DisplayName("only a fully matching FQCN=method row registers the filter")
        void registersOnlyForExactMapping(String rawMapping, String methodName, boolean expectsRegistration) {
            String mapping = rawMapping.replace(CLS, SampleResource.class.getName())
                    .replace("%OTHER%", OtherResource.class.getName());
            JwtDynamicFeature feature = feature(mapping);
            givenResource(SampleResource.class, methodName);

            feature.configure(resourceInfo, context);

            if (expectsRegistration) {
                verify(context).register(introspectionFilter, AUTHORIZATION);
            } else {
                verify(context, never()).register(any(), anyInt());
            }
        }

        @Test
        @DisplayName("the registered filter is the injected dynamic variant, at AUTHORIZATION priority")
        void registersTheInjectedFilterAtAuthorizationPriority() {
            JwtDynamicFeature feature = feature(SampleResource.class.getName() + "=getFoo");
            givenResource(SampleResource.class, "getFoo");

            feature.configure(resourceInfo, context);

            ArgumentCaptor<Object> component = ArgumentCaptor.forClass(Object.class);
            ArgumentCaptor<Integer> ranking = ArgumentCaptor.forClass(Integer.class);
            verify(context).register(component.capture(), ranking.capture());
            assertSame(introspectionFilter, component.getValue());
            assertEquals(AUTHORIZATION, ranking.getValue());
        }

        @Test
        @DisplayName("every matching row registers the filter once")
        void registersOncePerMatchingRow() {
            String fqcn = SampleResource.class.getName();
            JwtDynamicFeature feature = feature(fqcn + "=*", fqcn + "=getFoo,getAll", fqcn + "=getAll");
            givenResource(SampleResource.class, "getAll");

            feature.configure(resourceInfo, context);

            verify(context, times(3)).register(introspectionFilter, AUTHORIZATION);
        }

        @Test
        @DisplayName("an empty mapping array touches neither ResourceInfo nor FeatureContext")
        void emptyMappingIsInert() {
            JwtDynamicFeature feature = feature();

            feature.configure(resourceInfo, context);

            verifyNoInteractions(resourceInfo, context);
        }

        @Test
        @DisplayName("a null mapping array is treated as empty")
        void nullMappingIsInert() {
            when(config.filterMapping()).thenReturn(null);
            JwtDynamicFeature feature = new JwtDynamicFeature(introspectionFilter, config);

            feature.configure(resourceInfo, context);

            verifyNoInteractions(resourceInfo, context);
        }

        @Test
        @DisplayName("the mapping is snapshotted at activation and the config is never consulted again")
        void mappingIsSnapshotAtActivation() {
            JwtDynamicFeatureConfig snapshot = mock(JwtDynamicFeatureConfig.class);
            when(snapshot.filterMapping()).thenReturn(new String[]{SampleResource.class.getName() + "=getFoo"});
            JwtDynamicFeature feature = new JwtDynamicFeature(introspectionFilter, snapshot);
            givenResource(SampleResource.class, "getFoo");

            feature.configure(resourceInfo, context);

            verify(context).register(introspectionFilter, AUTHORIZATION);
            // configure() worked off the array captured above: the config itself was read exactly once.
            verify(snapshot, times(1)).filterMapping();
        }

        @Test
        @DisplayName("SUSPECTED BUG: the method list is matched with containsAny, so a prefix of a "
                + "configured method name also matches")
        void substringOfConfiguredMethodAlsoMatches() {
            JwtDynamicFeature feature = feature(SampleResource.class.getName() + "=getFooBar");
            // 'getFoo' is not a configured method, yet it is a substring of 'getFooBar'.
            givenResource(SampleResource.class, "getFoo");

            feature.configure(resourceInfo, context);

            verify(context).register(introspectionFilter, AUTHORIZATION);
        }

        @Test
        @DisplayName("a '*' method list covers every method of the mapped resource class")
        void starMappingCoversEveryMethod() {
            JwtDynamicFeature feature = feature(SampleResource.class.getName() + "=*");
            givenResource(SampleResource.class, "deleteAll");

            feature.configure(resourceInfo, context);

            verify(context).register(introspectionFilter, AUTHORIZATION);
        }

        @Test
        @DisplayName("a mapping row is matched literally, surrounding spaces are not trimmed")
        void mappingIsNotTrimmed() {
            JwtDynamicFeature feature = feature(" " + SampleResource.class.getName() + "=getFoo");
            givenResource(SampleResource.class, "getFoo");

            feature.configure(resourceInfo, context);

            verify(context, never()).register(any(), anyInt());
        }

        @Test
        @DisplayName("a null ResourceInfo raises NullPointerException when a mapping is configured")
        void nullResourceInfoRaisesNpe() {
            JwtDynamicFeature feature = feature(SampleResource.class.getName() + "=getFoo");

            assertThrows(NullPointerException.class, () -> feature.configure(null, context));
        }

        @Test
        @DisplayName("a ResourceInfo without a resource method raises NullPointerException")
        void nullResourceMethodRaisesNpe() {
            JwtDynamicFeature feature = feature(SampleResource.class.getName() + "=getFoo");
            doReturn(SampleResource.class).when(resourceInfo).getResourceClass();

            assertThrows(NullPointerException.class, () -> feature.configure(resourceInfo, context));
        }

        private void givenResource(Class<?> resourceClass, String methodName) {
            // getResourceClass() is declared as Class<?>, so doReturn avoids a capture conversion error.
            doReturn(resourceClass).when(resourceInfo).getResourceClass();
            when(resourceInfo.getResourceMethod()).thenReturn(methodOf(resourceClass, methodName));
        }
    }

    @Nested
    @DisplayName("feature shape")
    class FeatureShape {

        @Test
        @DisplayName("is a JAX-RS DynamicFeature")
        void isADynamicFeature() {
            assertInstanceOf(DynamicFeature.class, feature(SampleResource.class.getName() + "=*"));
        }

        @Test
        @DisplayName("the component property name is feature.name=JwtDynamicFeature")
        void componentProperty() {
            assertEquals("feature.name=JwtDynamicFeature", JwtDynamicFeature.FEATURE_NAME);
        }

        @Test
        @DisplayName("reads filterMapping exactly once at activation")
        void readsMappingOnceAtActivation() {
            new JwtDynamicFeature(introspectionFilter, config);

            verify(config).filterMapping();
            verifyNoInteractions(introspectionFilter);
        }

        @Test
        @DisplayName("the ocd element is a String[] filterMapping defaulting to an empty array")
        void ocdElementShape() throws Exception {
            Method element = JwtDynamicFeatureConfig.class.getDeclaredMethod("filterMapping");

            assertEquals(String[].class, element.getReturnType());
            assertEquals(0, ((String[]) element.getDefaultValue()).length);
        }
    }

    private JwtDynamicFeature feature(String... mappings) {
        when(config.filterMapping()).thenReturn(mappings);
        return new JwtDynamicFeature(introspectionFilter, config);
    }

    private static Method methodOf(Class<?> resourceClass, String methodName) {
        for (Method method : resourceClass.getMethods()) {
            if (method.getName().equals(methodName)) {
                return method;
            }
        }
        throw new IllegalArgumentException("no such method: " + methodName);
    }

    @SuppressWarnings("unused")
    public static class SampleResource {

        public String getFoo() {
            return "foo";
        }

        public String getAll() {
            return "all";
        }

        public String getFooBar() {
            return "fooBar";
        }

        public String delete() {
            return "deleted";
        }

        public String deleteAll() {
            return "deletedAll";
        }

        public String anythingElse() {
            return "anything";
        }
    }

    @SuppressWarnings("unused")
    public static class OtherResource {

        public String getFoo() {
            return "foo";
        }
    }
}
