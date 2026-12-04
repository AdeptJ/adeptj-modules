package com.adeptj.modules.data.mybatis.api;

import org.apache.ibatis.session.SqlSessionFactory;

/**
 * Fixtures for the {@code mybatis-api} tests. They are all package private and deliberately share one file.
 *
 * <p>Nothing here touches a database: the sessions come from a mocked {@link SqlSessionFactory}.</p>
 */
interface UserMapper extends BaseMapper<User, Long> {
}

/** A second mapper, so that "which mapper was asked for" is observable. */
interface AuditMapper extends BaseMapper<User, Long> {
}

/** A trivial entity used as the type parameter. */
class User {

    private Long id;

    private String name;

    User() {
    }

    User(Long id, String name) {
        this.id = id;
        this.name = name;
    }

    @Override
    public String toString() {
        return "User[" + this.id + ", " + this.name + "]";
    }
}

/**
 * The repository under test. {@link AbstractMyBatisRepository} declares no abstract methods, so an empty
 * subclass is a complete implementation of {@link MyBatisRepository}.
 */
class TestRepository extends AbstractMyBatisRepository<User, Long> {

    /** Exposes the protected getter so tests can call it directly. */
    SqlSessionFactory exposedSessionFactory() {
        return getSessionFactory();
    }
}
