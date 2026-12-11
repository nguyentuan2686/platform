package dev.platform.findsvc.application;

import dev.platform.findsvc.domain.ServiceInfo;

/** Sample use case behind {@code GET /v1/info}; replace it with the service's first real one. */
public interface GetInfoUseCase {

  ServiceInfo info();
}
