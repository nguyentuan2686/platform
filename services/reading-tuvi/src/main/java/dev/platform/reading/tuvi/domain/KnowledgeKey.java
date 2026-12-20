package dev.platform.reading.tuvi.domain;

import dev.platform.reading.tuvi.domain.folk.BatHan;
import dev.platform.reading.tuvi.domain.folk.CuuDieu;
import dev.platform.reading.tuvi.domain.folk.HoangOc;
import dev.platform.reading.tuvi.domain.folk.KimLau;
import dev.platform.reading.tuvi.domain.folk.TamTai;
import dev.platform.reading.tuvi.domain.folk.ThaiTueRelation;
import java.util.regex.Pattern;

/**
 * Knowledge lookup key (spec 6.4); the grammar is enforced on construction. {@code so:} keys are
 * the number-check readings (xem số spec §6), e.g. {@code so:que=11}, {@code so:closing}.
 */
public record KnowledgeKey(String value) {

  private static final Pattern GRAMMAR =
      Pattern.compile(
          "^(tuvi:(frame=[a-z_]+|daily:area=(CongViec|DiLai|TienBac|SucKhoe):level=(Thuan|Binh|LuuY)"
              + "|[a-z]+=[A-Za-z]+(:[a-z]+=[A-Za-z]+)*)|so:(closing|[a-z]+=[a-z0-9_]+))$");

  public KnowledgeKey {
    if (!isValid(value)) {
      throw new IllegalArgumentException("invalid knowledge key");
    }
  }

  public static boolean isValid(String value) {
    return value != null && GRAMMAR.matcher(value).matches();
  }

  public static KnowledgeKey star(String star, String palace, String brightness) {
    return new KnowledgeKey(
        "tuvi:star=" + star + ":palace=" + palace + ":brightness=" + brightness);
  }

  public static KnowledgeKey star(String star, String palace) {
    return new KnowledgeKey("tuvi:star=" + star + ":palace=" + palace);
  }

  public static KnowledgeKey star(String star) {
    return new KnowledgeKey("tuvi:star=" + star);
  }

  public static KnowledgeKey palaceTuhoa(String palace, String mutagen) {
    return new KnowledgeKey("tuvi:palace=" + palace + ":tuhoa=" + mutagen);
  }

  public static KnowledgeKey palaceNoMajor(String palace) {
    return new KnowledgeKey("tuvi:palace=" + palace + ":major=none");
  }

  /** {@code mark} is {@code Tuan} or {@code Triet}. */
  public static KnowledgeKey palaceMark(String palace, String mark) {
    return new KnowledgeKey("tuvi:palace=" + palace + ":mark=" + mark);
  }

  /** Mệnh nạp âm reading, e.g. {@code tuvi:napam=SonDauHoa} ({@code NapAm.key}). */
  public static KnowledgeKey napam(String key) {
    return new KnowledgeKey("tuvi:napam=" + key);
  }

  /** Lưu (flow-year) star reading, e.g. {@code tuvi:luu=ThaiTue}. */
  public static KnowledgeKey luu(String star) {
    return new KnowledgeKey("tuvi:luu=" + star);
  }

  /**
   * The folk age omens opening line, {@code tuvi:folk=Intro}; it is also the gate: the folk part is
   * on only while this record is approved.
   */
  public static KnowledgeKey folkIntro() {
    return new KnowledgeKey("tuvi:folk=Intro");
  }

  /** Folk Tam Tai year, e.g. {@code tuvi:folk=TamTai:pos=Dau}. */
  public static KnowledgeKey folk(TamTai.Position position) {
    return new KnowledgeKey("tuvi:folk=TamTai:pos=" + position.key());
  }

  /** Folk Thái Tuế relation by age, e.g. {@code tuvi:folk=ThaiTue:rel=Xung}. */
  public static KnowledgeKey folk(ThaiTueRelation relation) {
    return new KnowledgeKey("tuvi:folk=ThaiTue:rel=" + relation.key());
  }

  /** Folk sao chiếu mệnh (Cửu Diệu), e.g. {@code tuvi:folk=Sao:name=KeDo}. */
  public static KnowledgeKey folk(CuuDieu star) {
    return new KnowledgeKey("tuvi:folk=Sao:name=" + star.key());
  }

  /** Folk bát hạn, e.g. {@code tuvi:folk=Han:name=NguMo}. */
  public static KnowledgeKey folk(BatHan han) {
    return new KnowledgeKey("tuvi:folk=Han:name=" + han.key());
  }

  /** Folk Kim Lâu, e.g. {@code tuvi:folk=KimLau:kind=Than}. */
  public static KnowledgeKey folk(KimLau kimLau) {
    return new KnowledgeKey("tuvi:folk=KimLau:kind=" + kimLau.key());
  }

  /** Folk Hoang Ốc cung, e.g. {@code tuvi:folk=HoangOc:cung=NhatCat}. */
  public static KnowledgeKey folk(HoangOc cung) {
    return new KnowledgeKey("tuvi:folk=HoangOc:cung=" + cung.key());
  }

  public static KnowledgeKey palace(String palace) {
    return new KnowledgeKey("tuvi:palace=" + palace);
  }

  public static KnowledgeKey daily(Area area, Level level) {
    return new KnowledgeKey("tuvi:daily:area=" + area + ":level=" + level);
  }

  public static KnowledgeKey frame(String id) {
    return new KnowledgeKey("tuvi:frame=" + id);
  }

  /** Number-check reading key {@code so:<facet>=<value>}. */
  public static KnowledgeKey number(String facet, String value) {
    return new KnowledgeKey("so:" + facet + "=" + value);
  }

  public static KnowledgeKey numberClosing() {
    return new KnowledgeKey("so:closing");
  }
}
