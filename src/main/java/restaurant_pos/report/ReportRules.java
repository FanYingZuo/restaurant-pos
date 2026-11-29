package restaurant_pos.report;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;

/** 報表純函式（S9）：日期範圍、日結試算、週期分組。無 Spring、無資料庫。 */
public final class ReportRules {

    /** 起訖都算在內，最多 92 個營業日（相差 91 天可以、92 天不行）。 */
    public static final int MAX_DAYS = 92;

    private ReportRules() {
    }

    public enum GroupBy {
        DAY,
        WEEK,
        MONTH
    }

    /** 期間（起訖都含）。 */
    public record Period(LocalDate start, LocalDate end) {
    }

    /** 日結試算結果。 */
    public record DayCloseCalc(long reserveFund, long cashReceived, long expectedCash, long countedCash,
            long difference) {
    }

    /** 起晚於訖或超過 92 個營業日 → INVALID_DATE_RANGE；缺值 → VALIDATION_ERROR。 */
    public static void checkRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new ApiException(ErrorCode.INVALID_DATE_RANGE);
        }
    }

    /** 預期現金 ＝ 備用金 ＋ 現金入帳；差額 ＝ 實點 − 預期。預覽與存檔共用。 */
    public static DayCloseCalc dayClose(long reserveFund, long cashReceived, long countedCash) {
        long expected = reserveFund + cashReceived;
        return new DayCloseCalc(reserveFund, cashReceived, expected, countedCash, countedCash - expected);
    }

    /** 某營業日所屬的期間：日、週（週一起算）、月；再裁切到查詢範圍內。 */
    public static Period periodOf(LocalDate date, GroupBy groupBy, LocalDate from, LocalDate to) {
        LocalDate start;
        LocalDate end;
        switch (groupBy) {
            case WEEK -> {
                start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                end = start.plusDays(6);
            }
            case MONTH -> {
                start = date.withDayOfMonth(1);
                end = date.with(TemporalAdjusters.lastDayOfMonth());
            }
            default -> {
                start = date;
                end = date;
            }
        }
        return new Period(start.isBefore(from) ? from : start, end.isAfter(to) ? to : end);
    }
}
