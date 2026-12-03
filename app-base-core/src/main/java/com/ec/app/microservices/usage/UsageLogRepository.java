package com.ec.app.microservices.usage;

import com.ec.app.microservices.config.JPAQueryDslBaseRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** {@code save} runs in its own transaction, so logging never depends on (or affects) the caller's. */
@Repository
@Transactional
public class UsageLogRepository extends JPAQueryDslBaseRepository<UsageLogEntity> implements IUsageLogRepository {

    public UsageLogRepository() {
        super(UsageLogEntity.class);
    }
}
