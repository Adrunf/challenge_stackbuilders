package com.ec.app.microservices.config;

import org.springframework.data.jpa.repository.support.QuerydslRepositorySupport;
import org.springframework.transaction.annotation.Transactional;

/**
 * Base for QueryDSL repositories. {@code @Transactional} is declared here, not on subclasses: Spring looks for the
 * class-level annotation on the class that declares the method, so a subclass annotation would not cover the
 * inherited {@code save}, {@code update} and {@code delete}.
 */
@Transactional
public class JPAQueryDslBaseRepository<T> extends QuerydslRepositorySupport implements IQueryDslBaseRepository<T> {

    public JPAQueryDslBaseRepository(Class<T> domainClass) {
        super(domainClass);
    }

    public void save(T entity) {
        this.getEntityManager().persist(entity);
    }

    public void update(T entity) {
        this.getEntityManager().merge(entity);
    }

    public void delete(T entity) {
        this.getEntityManager().remove(
                this.getEntityManager().contains(entity) ? entity : this.getEntityManager().merge(entity)
        );
    }

}
