package com.ec.app.microservices.config;

import org.springframework.data.jpa.repository.support.QuerydslRepositorySupport;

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
