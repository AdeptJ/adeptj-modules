package com.adeptj.modules.data.mybatis.internal;

import com.adeptj.modules.data.mybatis.api.MyBatisInfoProvider;

import java.util.Set;

/**
 * A real (not mocked) {@link MyBatisInfoProvider} used by {@code MyBatisLifecycleTest}.
 *
 * <p>It exists as a standalone top level class because one test defines it again inside its own
 * {@link ClassLoader} on purpose: {@code MyBatisLifecycle#doInitConfiguration} resolves
 * {@code META-INF/mybatis-config.xml} under {@code provider.getClass().getClassLoader()}, so the only way
 * to reach the XML branch at all is to hand the lifecycle a provider whose own class loader can see that
 * resource. Mockito cannot help there, because a mock's class loader is Mockito's own.</p>
 *
 * <p>Nothing in this class refers to a database, and the mappers are passed in rather than hard coded so
 * that the class remains trivially redefinable in a second class loader.</p>
 */
public class FixtureMyBatisInfoProvider implements MyBatisInfoProvider {

    private final Set<Class<?>> mappers;

    public FixtureMyBatisInfoProvider(Set<Class<?>> mappers) {
        this.mappers = mappers;
    }

    @Override
    public Set<Class<?>> getMappers() {
        return this.mappers;
    }
}
