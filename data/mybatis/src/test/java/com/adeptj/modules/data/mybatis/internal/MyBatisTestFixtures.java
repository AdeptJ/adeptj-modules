package com.adeptj.modules.data.mybatis.internal;

import com.adeptj.modules.data.mybatis.api.AbstractMyBatisRepository;
import com.adeptj.modules.data.mybatis.api.BaseMapper;
import org.apache.ibatis.session.SqlSessionFactory;

import java.util.AbstractSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Fixtures for {@code MyBatisLifecycleTest}. They are all package private and deliberately share one file.
 *
 * <p>The mappers are plain {@link BaseMapper} sub-interfaces with no statements, which is all
 * {@code Configuration#addMapper} requires: MyBatis registers the interface and skips every method that
 * carries no SQL annotation. No database, and no XML mapping file, is involved.</p>
 */
interface UserMapper extends BaseMapper<User, Long> {
}

/** A second, unrelated mapper, so that more than one registration can be observed. */
interface AuditMapper extends BaseMapper<User, Long> {
}

/** The entity type parameter; these tests never read it, no database and no result mapping is involved. */
class User {
}

/**
 * Something that is definitely not a mapper: MyBatis' {@code MapperRegistry} silently refuses to register a
 * type that is not an interface.
 */
class NotAMapperInterface {
}

/**
 * The repository shape the lifecycle accepts. {@code AbstractMyBatisRepository} declares no abstract
 * methods, so an empty subclass is a complete implementation.
 */
class TestRepository extends AbstractMyBatisRepository<User, Long> {

    /** Exposes the protected getter the lifecycle itself relies on being available. */
    SqlSessionFactory exposedSessionFactory() {
        return getSessionFactory();
    }
}

/** A {@link Set} whose iterator yields the same element twice, see {@link #duplicated}. */
final class DuplicatedSet extends AbstractSet<Class<?>> {

    private final Class<?> mapper;

    DuplicatedSet(Class<?> mapper) {
        this.mapper = mapper;
    }

    @Override
    public Iterator<Class<?>> iterator() {
        return List.of(mapper, mapper).iterator();
    }

    @Override
    public int size() {
        return 2;
    }
}
