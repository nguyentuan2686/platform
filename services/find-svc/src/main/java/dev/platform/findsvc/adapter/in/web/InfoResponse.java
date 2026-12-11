package dev.platform.findsvc.adapter.in.web;

import dev.platform.findsvc.domain.ServiceInfo;

public record InfoResponse(String service) {

  static InfoResponse from(ServiceInfo info) {
    return new InfoResponse(info.service());
  }
}
