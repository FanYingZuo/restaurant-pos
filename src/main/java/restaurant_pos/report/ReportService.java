package restaurant_pos.report;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import restaurant_pos.report.ReportDtos.AnomalyRecord;
import restaurant_pos.report.ReportDtos.DayCloseRecord;
import restaurant_pos.report.ReportDtos.DayCloseView;
import restaurant_pos.report.ReportDtos.RevenueDay;
import restaurant_pos.report.ReportDtos.RevenueReport;
import restaurant_pos.report.ReportDtos.RevenueRow;
import restaurant_pos.report.ReportDtos.TodayOverview;
import restaurant_pos.report.ReportDtos.WorkHoursGroup;
import restaurant_pos.report.ReportDtos.WorkHoursReport;
import restaurant_pos.report.ReportDtos.WorkHoursRow;
import restaurant_pos.report.ReportQueries.AnomalyShift;
import restaurant_pos.report.ReportQueries.DayFigures;
import restaurant_pos.report.ReportQueries.ShiftDay;
import restaurant_pos.report.ReportRules.GroupBy;
import restaurant_pos.report.ReportRules.Period;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.security.PinVerifier;
import restaurant_pos.shared.security.VerifiedEmployee;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.staff.employee.EmployeeNames;
import restaurant_pos.staff.shift.ShiftState;

/** 報表與日結（S9）。報表不改任何資料；日結存檔是唯一寫入，不鎖資料。 */
@Service
public class ReportService {

    private final ReportQueries queries;
    private final DayCloseRepository dayCloses;
    private final EmployeeNames names;
    private final PinVerifier pins;
    private final BusinessDayService time;

    public ReportService(ReportQueries queries, DayCloseRepository dayCloses, EmployeeNames names, PinVerifier pins,
            BusinessDayService time) {
        this.queries = queries;
        this.dayCloses = dayCloses;
        this.names = names;
        this.pins = pins;
        this.time = time;
    }

    // ---- 9.1 營業額報表 ----

    @Transactional(readOnly = true)
    public RevenueReport revenue(LocalDate from, LocalDate to) {
        ReportRules.checkRange(from, to);
        Map<LocalDate, DayFigures> byDay = queries.revenueByDay(from, to);
        List<RevenueDay> days = new ArrayList<>();
        DayFigures sum = new DayFigures();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            DayFigures f = byDay.getOrDefault(d, new DayFigures());
            days.add(new RevenueDay(d, f.tableCount, f.guestCount, f.revenue, f.subtotal, f.serviceCharge, f.voidCount,
                    f.abandonCount, f.refundCount, f.cancelledItemCount));
            sum.tableCount += f.tableCount;
            sum.guestCount += f.guestCount;
            sum.revenue += f.revenue;
            sum.subtotal += f.subtotal;
            sum.serviceCharge += f.serviceCharge;
            sum.voidCount += f.voidCount;
            sum.abandonCount += f.abandonCount;
            sum.refundCount += f.refundCount;
            sum.cancelledItemCount += f.cancelledItemCount;
        }
        return new RevenueReport(from, to, days, new RevenueRow(sum.tableCount, sum.guestCount, sum.revenue,
                sum.subtotal, sum.serviceCharge, sum.voidCount, sum.abandonCount, sum.refundCount,
                sum.cancelledItemCount));
    }

    // ---- 9.2 今日總覽（即時、不快取） ----

    @Transactional(readOnly = true)
    public TodayOverview today() {
        LocalDate today = time.today();
        return new TodayOverview(today, queries.revenueOf(today), queries.openTableCount(), queries.onDutyCount(today));
    }

    // ---- 9.3 日結 ----

    /** 預覽（免 PIN）。不能日結未來。 */
    @Transactional(readOnly = true)
    public DayCloseView preview(LocalDate date, Long reserveFund, Long countedCash) {
        checkAmounts(date, reserveFund, countedCash);
        requireNotFuture(date);
        ReportRules.DayCloseCalc c = calc(date, reserveFund, countedCash);
        return new DayCloseView(date, c.reserveFund(), c.cashReceived(), c.expectedCash(), c.countedCash(),
                c.difference());
    }

    /** 存檔（PIN）：先檢查日期再驗 PIN；同一天可多筆、最新為準；不鎖資料。 */
    @Transactional
    public DayCloseRecord save(LocalDate date, Long reserveFund, Long countedCash, String pin) {
        checkAmounts(date, reserveFund, countedCash);
        if (!PinVerifier.isValidFormat(pin)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        requireNotFuture(date);
        VerifiedEmployee who = pins.verify(pin);
        ReportRules.DayCloseCalc c = calc(date, reserveFund, countedCash);
        Instant now = time.now();
        DayClose saved = dayCloses.saveAndFlush(new DayClose(date, c, who.id(), now));
        return new DayCloseRecord(date, c.reserveFund(), c.cashReceived(), c.expectedCash(), c.countedCash(),
                c.difference(), saved.getId(), saved.getClosedAt(), who.id(), who.name());
    }

    private ReportRules.DayCloseCalc calc(LocalDate date, long reserveFund, long countedCash) {
        return ReportRules.dayClose(reserveFund, queries.cashReceived(date), countedCash);
    }

    private static void checkAmounts(LocalDate date, Long reserveFund, Long countedCash) {
        if (date == null || reserveFund == null || countedCash == null || reserveFund < 0 || countedCash < 0) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private void requireNotFuture(LocalDate date) {
        if (date.isAfter(time.today())) {
            throw new ApiException(ErrorCode.DAY_CLOSE_FUTURE_DATE);
        }
    }

    // ---- 9.4 工時報表 ----

    @Transactional(readOnly = true)
    public WorkHoursReport workHours(LocalDate from, LocalDate to, GroupBy groupBy, Long employeeId) {
        ReportRules.checkRange(from, to);
        GroupBy by = groupBy == null ? GroupBy.DAY : groupBy;
        if (employeeId != null && names.namesByIds(List.of(employeeId)).isEmpty()) {
            throw new ApiException(ErrorCode.EMPLOYEE_NOT_FOUND);
        }
        LocalDate today = time.today();
        List<ShiftDay> days = queries.completeShiftsByDay(from, to, employeeId);
        List<AnomalyShift> anomalies = queries.anomalies(from, to, employeeId, today);

        Set<Long> ids = new HashSet<>();
        days.forEach(d -> ids.add(d.employeeId()));
        anomalies.forEach(a -> ids.add(a.employeeId()));
        Map<Long, String> nameOf = names.namesByIds(ids);

        // 期間 → 員工 → 累計
        Map<Period, Map<Long, long[]>> grouped = new TreeMap<>((a, b) -> a.start().compareTo(b.start()));
        Map<Period, Set<Long>> corrected = new LinkedHashMap<>();
        for (ShiftDay d : days) {
            Period p = ReportRules.periodOf(d.businessDate(), by, from, to);
            long[] acc = grouped.computeIfAbsent(p, k -> new TreeMap<>()).computeIfAbsent(d.employeeId(), k -> new long[2]);
            acc[0] += d.minutes();
            acc[1] += d.shiftCount();
            if (d.corrected()) {
                corrected.computeIfAbsent(p, k -> new HashSet<>()).add(d.employeeId());
            }
        }
        List<WorkHoursGroup> groups = new ArrayList<>();
        for (Map.Entry<Period, Map<Long, long[]>> g : grouped.entrySet()) {
            List<WorkHoursRow> rows = new ArrayList<>();
            for (Map.Entry<Long, long[]> e : g.getValue().entrySet()) {
                rows.add(new WorkHoursRow(e.getKey(), nameOf.getOrDefault(e.getKey(), ""), e.getValue()[0],
                        e.getValue()[1], corrected.getOrDefault(g.getKey(), Set.of()).contains(e.getKey())));
            }
            groups.add(new WorkHoursGroup(g.getKey().start(), g.getKey().end(), rows));
        }
        List<AnomalyRecord> anomalyViews = anomalies.stream().map(a -> new AnomalyRecord(a.shiftId(),
                a.businessDate(), a.clockInAt(), a.clockOutAt(), null,
                a.clockInAt() == null ? ShiftState.MISSING_CLOCK_IN : ShiftState.MISSING_CLOCK_OUT, a.corrected(),
                a.employeeId(), nameOf.getOrDefault(a.employeeId(), ""))).toList();
        return new WorkHoursReport(by, groups, anomalyViews);
    }
}
