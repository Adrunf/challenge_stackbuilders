package com.ec.app.microservices.usage;

import com.ec.app.microservices.config.JPAQueryDslBaseRepository;
import org.springframework.stereotype.Repository;

@Repository
public class UsageLogRepository extends JPAQueryDslBaseRepository<UsageLogEntity> implements IUsageLogRepository {

    public UsageLogRepository() {
        super(UsageLogEntity.class);
    }
}
