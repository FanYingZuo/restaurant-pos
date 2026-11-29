package restaurant_pos.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import restaurant_pos.report.ReportRules.GroupBy;
import restaurant_pos.staff.shift.ShiftState;

/** 報表的請求與回應物件（欄位與 docs/contract/openapi.yaml 的 Revenue*、TodayOverview、DayClose*、WorkHours* 一致）。 */
public final class ReportDtos {

    private ReportDtos() {
    }

    public record RevenueRow(long tableCount, long guestCount, long revenue, long subtotal, long serviceCharge,
            long voidCount, long abandonCount, long refundCount, long cancelledItemCount) {
    }

    public record RevenueDay(LocalDate businessDate, long tableCount, long guestCount, long revenue, long subtotal,
            long serviceCharge, long voidCount, long abandonCount, long refundCount, long cancelledItemCount) {
    }

    public record RevenueReport(LocalDate from, LocalDate to, List<RevenueDay> days, RevenueRow total) {
    }

    public record TodayOverview(LocalDate businessDate, long revenue, long openTableCount, long onDutyCount) {
    }

    public record DayCloseRequest(LocalDate date, Long reserveFund, Long countedCash, String pin) {
    }

    public record DayCloseView(LocalDate businessDate, long reserveFund, long cashReceived, long expectedCash,
            long countedCash, long difference) {
    }

    public record DayCloseRecord(LocalDate businessDate, long reserveFund, long cashReceived, long expectedCash,
            long countedCash, long difference, long id, Instant closedAt, long employeeId, String employeeName) {
    }

    public record WorkHoursRow(long employeeId, String employeeName, long minutes, long shiftCount,
            boolean includesCorrected) {
    }

    public record WorkHoursGroup(LocalDate periodStart, LocalDate periodEnd, List<WorkHoursRow> rows) {
    }

    public record AnomalyRecord(long shiftId, LocalDate businessDate, Instant clockInAt, Instant clockOutAt,
            Integer minutes, ShiftState state, boolean corrected, long employeeId, String employeeName) {
    }

    public record WorkHoursReport(GroupBy groupBy, List<WorkHoursGroup> groups, List<AnomalyRecord> anomalies) {
    }
}
