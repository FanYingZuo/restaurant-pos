package restaurant_pos.report;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 報表的唯讀聚合查詢（S9「聚合在 DB 完成；報表不改任何資料」）。只讀 table、order、checkout、staff 的資料表，
 * 不經過、也不修改它們的實體（§4.1：report 對這些模組只讀）。依營業日聚合時一律用資料建立時寫入的營業日欄位。
 */
@Repository
public class ReportQueries {

    private final JdbcTemplate jdbc;

    public ReportQueries(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 某營業日的營業額各項（可變物件，供逐日填入）。 */
    public static final class DayFigures {
        public long tableCount;
        public long guestCount;
        public long revenue;
        public long subtotal;
        public long serviceCharge;
        public long voidCount;
        public long abandonCount;
        public long refundCount;
        public long cancelledItemCount;
    }

    /** 範圍內每個有資料的營業日的營業額各項。沒有資料的日子不在結果中（由呼叫端補 0）。 */
    public Map<LocalDate, DayFigures> revenueByDay(LocalDate from, LocalDate to) {
        Map<LocalDate, DayFigures> map = new HashMap<>();
        // 已完成帳單：桌數、人數、營業額（含服務費）、小計
        jdbc.query("SELECT c.business_date, COUNT(*), COALESCE(SUM(s.guest_count), 0), COALESCE(SUM(c.total), 0), "
                + "COALESCE(SUM(c.subtotal), 0) FROM checkout c JOIN table_session s ON s.id = c.session_id "
                + "WHERE c.status = 'COMPLETED' AND c.business_date BETWEEN ? AND ? GROUP BY c.business_date",
                rs -> {
                    DayFigures f = map.computeIfAbsent(rs.getDate(1).toLocalDate(), d -> new DayFigures());
                    f.tableCount = rs.getLong(2);
                    f.guestCount = rs.getLong(3);
                    f.revenue = rs.getBigDecimal(4).longValue();
                    f.subtotal = rs.getBigDecimal(5).longValue();
                }, from, to);
        // 已完成帳單的服務費
        jdbc.query("SELECT c.business_date, COALESCE(SUM(cc.amount), 0) FROM checkout_charge cc "
                + "JOIN checkout c ON c.id = cc.checkout_id WHERE c.status = 'COMPLETED' "
                + "AND c.business_date BETWEEN ? AND ? GROUP BY c.business_date",
                rs -> {
                    map.computeIfAbsent(rs.getDate(1).toLocalDate(), d -> new DayFigures()).serviceCharge =
                            rs.getBigDecimal(2).longValue();
                }, from, to);
        // 作廢數、放棄數（依帳單營業日）
        jdbc.query("SELECT business_date, SUM(status = 'VOIDED'), SUM(status = 'ABANDONED') FROM checkout "
                + "WHERE status IN ('VOIDED', 'ABANDONED') AND business_date BETWEEN ? AND ? GROUP BY business_date",
                rs -> {
                    DayFigures f = map.computeIfAbsent(rs.getDate(1).toLocalDate(), d -> new DayFigures());
                    f.voidCount = rs.getLong(2);
                    f.abandonCount = rs.getLong(3);
                }, from, to);
        // 退回付款數（依帳單營業日）
        jdbc.query("SELECT c.business_date, COUNT(*) FROM payment p JOIN checkout c ON c.id = p.checkout_id "
                + "WHERE p.status = 'REFUNDED' AND c.business_date BETWEEN ? AND ? GROUP BY c.business_date",
                rs -> {
                    map.computeIfAbsent(rs.getDate(1).toLocalDate(), d -> new DayFigures()).refundCount = rs.getLong(2);
                }, from, to);
        // 取消品項數（正式單的品項筆數，依用餐紀錄營業日）
        jdbc.query("SELECT s.business_date, COUNT(*) FROM order_item i JOIN orders o ON o.id = i.order_id "
                + "JOIN table_session s ON s.id = i.session_id WHERE i.status = 'CANCELLED' AND o.batch_no IS NOT NULL "
                + "AND s.business_date BETWEEN ? AND ? GROUP BY s.business_date",
                rs -> {
                    map.computeIfAbsent(rs.getDate(1).toLocalDate(), d -> new DayFigures()).cancelledItemCount =
                            rs.getLong(2);
                }, from, to);
        return map;
    }

    /** 某營業日已完成帳單的營業額（含服務費）。 */
    public long revenueOf(LocalDate date) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(total), 0) FROM checkout WHERE status = 'COMPLETED' "
                + "AND business_date = ?", java.math.BigDecimal.class, date).longValue();
    }

    /** 使用中桌數：目前占用桌位的使用中用餐紀錄數。 */
    public long openTableCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM table_session WHERE status = 'OPEN' "
                + "AND occupying_table_id IS NOT NULL", Long.class);
    }

    /** 上班中人數：有開著的班次（已上班未下班）且班次屬於今天營業日（含之後）的員工數。 */
    public long onDutyCount(LocalDate today) {
        return jdbc.queryForObject("SELECT COUNT(DISTINCT employee_id) FROM work_shift WHERE clock_in_at IS NOT NULL "
                + "AND clock_out_at IS NULL AND business_date >= ?", Long.class, today);
    }

    /** 日結的現金入帳：該營業日已完成帳單的成功現金付款入帳金額（不含找零）。 */
    public long cashReceived(LocalDate date) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(p.applied_amount), 0) FROM payment p "
                + "JOIN checkout c ON c.id = p.checkout_id WHERE c.status = 'COMPLETED' AND c.business_date = ? "
                + "AND p.status = 'SUCCESS' AND p.method_code = 'CASH'", java.math.BigDecimal.class, date).longValue();
    }

    /** 完整班次依員工與營業日彙總：分鐘（每班次無條件捨去後加總）、班次數、是否含已更正。 */
    public record ShiftDay(long employeeId, LocalDate businessDate, long minutes, long shiftCount, boolean corrected) {
    }

    public List<ShiftDay> completeShiftsByDay(LocalDate from, LocalDate to, Long employeeId) {
        String sql = "SELECT employee_id, business_date, SUM(TIMESTAMPDIFF(MINUTE, clock_in_at, clock_out_at)), "
                + "COUNT(*), MAX(corrected) FROM work_shift WHERE clock_in_at IS NOT NULL AND clock_out_at IS NOT NULL "
                + "AND business_date BETWEEN ? AND ?" + (employeeId == null ? "" : " AND employee_id = ?")
                + " GROUP BY employee_id, business_date ORDER BY business_date, employee_id";
        Object[] args = employeeId == null ? new Object[] {from, to} : new Object[] {from, to, employeeId};
        return jdbc.query(sql, (rs, n) -> new ShiftDay(rs.getLong(1), rs.getDate(2).toLocalDate(), rs.getLong(3),
                rs.getLong(4), rs.getBoolean(5)), args);
    }

    /** 異常班次：上班未打卡，或下班未打卡（開著且屬於今天之前的營業日）。 */
    public record AnomalyShift(long shiftId, long employeeId, LocalDate businessDate, Instant clockInAt,
            Instant clockOutAt, boolean corrected) {
    }

    public List<AnomalyShift> anomalies(LocalDate from, LocalDate to, Long employeeId, LocalDate today) {
        String sql = "SELECT id, employee_id, business_date, clock_in_at, clock_out_at, corrected FROM work_shift "
                + "WHERE business_date BETWEEN ? AND ? AND (clock_in_at IS NULL OR (clock_out_at IS NULL "
                + "AND business_date < ?))" + (employeeId == null ? "" : " AND employee_id = ?") + " ORDER BY id";
        Object[] args = employeeId == null ? new Object[] {from, to, today} : new Object[] {from, to, today, employeeId};
        return jdbc.query(sql, (rs, n) -> new AnomalyShift(rs.getLong(1), rs.getLong(2), rs.getDate(3).toLocalDate(),
                instant(rs.getObject(4, LocalDateTime.class)), instant(rs.getObject(5, LocalDateTime.class)), rs.getBoolean(6)), args);
    }

    /** 資料庫存 UTC 牆上時間（§4.3），直接以 UTC 轉回瞬時點，不受 JVM 時區影響。 */
    private static Instant instant(LocalDateTime t) {
        return t == null ? null : t.toInstant(ZoneOffset.UTC);
    }
}
