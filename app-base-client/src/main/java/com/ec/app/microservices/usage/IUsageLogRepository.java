package com.ec.app.microservices.usage;

import com.ec.app.microservices.config.IQueryDslBaseRepository;

/**
 * Storage of usage records. Only {@code save} is needed today; read queries arrive with the feature that needs them.
 */
public interface IUsageLogRepository extends IQueryDslBaseRepository<UsageLogEntity> {
}
