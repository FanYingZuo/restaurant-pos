package restaurant_pos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import restaurant_pos.report.ReportRules.GroupBy;
import restaurant_pos.report.ReportRules.Period;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;

/** 卡 9.1、9.3、9.4 的純函式：日期範圍、日結試算、週期分組（01-PLAN S9、§4.11）。 */
class ReportRulesTest {

    private static final LocalDate D = LocalDate.of(2026, 3, 2);

    @Test
    void 日期範圍_同一天與相差91天可以() {
        assertThatCode(() -> ReportRules.checkRange(D, D)).doesNotThrowAnyException();
        assertThatCode(() -> ReportRules.checkRange(D, D.plusDays(91))).doesNotThrowAnyException();
    }

    @Test
    void 日期範圍_相差92天或起晚於訖_INVALID_DATE_RANGE() {
        assertCode(() -> ReportRules.checkRange(D, D.plusDays(92)), ErrorCode.INVALID_DATE_RANGE);
        assertCode(() -> ReportRules.checkRange(D.plusDays(1), D), ErrorCode.INVALID_DATE_RANGE);
    }

    @Test
    void 日期範圍_缺值_VALIDATION_ERROR() {
        assertCode(() -> ReportRules.checkRange(null, D), ErrorCode.VALIDATION_ERROR);
        assertCode(() -> ReportRules.checkRange(D, null), ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void 日結_預期現金等於備用金加現金入帳_差額為實點減預期() {
        ReportRules.DayCloseCalc c = ReportRules.dayClose(3000, 440, 3440);
        assertThat(c.expectedCash()).isEqualTo(3440);
        assertThat(c.difference()).isZero();
        assertThat(ReportRules.dayClose(3000, 440, 3400).difference()).isEqualTo(-40);
        assertThat(ReportRules.dayClose(0, 0, 10).difference()).isEqualTo(10);
    }

    @Test
    void 週期_日() {
        assertThat(ReportRules.periodOf(D, GroupBy.DAY, D, D.plusDays(30))).isEqualTo(new Period(D, D));
    }

    @Test
    void 週期_週從週一起算() {
        LocalDate wed = LocalDate.of(2026, 3, 4); // 2026-03-02 為週一
        LocalDate from = LocalDate.of(2026, 2, 1);
        LocalDate to = LocalDate.of(2026, 4, 30);
        assertThat(ReportRules.periodOf(wed, GroupBy.WEEK, from, to))
                .isEqualTo(new Period(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 8)));
        LocalDate sun = LocalDate.of(2026, 3, 8);
        assertThat(ReportRules.periodOf(sun, GroupBy.WEEK, from, to).start()).isEqualTo(LocalDate.of(2026, 3, 2));
    }

    @Test
    void 週期_月() {
        assertThat(ReportRules.periodOf(LocalDate.of(2026, 2, 14), GroupBy.MONTH, LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 3, 31))).isEqualTo(new Period(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)));
    }

    @Test
    void 週期_裁切到查詢範圍() {
        LocalDate from = LocalDate.of(2026, 3, 4);
        LocalDate to = LocalDate.of(2026, 3, 20);
        assertThat(ReportRules.periodOf(LocalDate.of(2026, 3, 5), GroupBy.WEEK, from, to))
                .isEqualTo(new Period(from, LocalDate.of(2026, 3, 8)));
        assertThat(ReportRules.periodOf(LocalDate.of(2026, 3, 18), GroupBy.MONTH, from, to))
                .isEqualTo(new Period(from, to));
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(code));
    }
}
