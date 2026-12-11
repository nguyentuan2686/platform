package dev.platform.findsvc.domain.post;

/** Looking for people with the same purpose; topic and subtopic are dictionary topic codes. */
public record PurposeAttrs(
    String topic,
    String subtopic,
    Integer peopleNeeded,
    WantGender wantGender,
    Integer ageMin,
    Integer ageMax,
    String level,
    Long budgetMin,
    Long budgetMax,
    String transport,
    String subject,
    String grade)
    implements Attributes {

  @Override
  public PostDomain domain() {
    return PostDomain.PURPOSE;
  }
}
