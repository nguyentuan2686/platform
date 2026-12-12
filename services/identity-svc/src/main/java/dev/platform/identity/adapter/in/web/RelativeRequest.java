package dev.platform.identity.adapter.in.web;

import dev.platform.identity.application.RelativeCommand;
import dev.platform.identity.domain.BirthData;
import dev.platform.identity.domain.Calendar;
import dev.platform.identity.domain.Relation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Body of {@code POST /me/relatives} and {@code PUT /me/relatives/{id}}. The relation is its wire
 * form ({@code con_trai}...); field rules beyond presence live in the domain. Redacted.
 */
public record RelativeRequest(
    @NotNull String relation,
    @NotNull String label,
    @NotNull @Valid ProfileRequest.BirthRequest birth,
    @NotNull Calendar calendar) {

  RelativeCommand toCommand() {
    return new RelativeCommand(
        Relation.fromWire(relation),
        label,
        new BirthData(birth.birth(), birth.zone(), birth.gender()),
        calendar);
  }

  @Override
  public String toString() {
    return "RelativeRequest[redacted]";
  }
}
