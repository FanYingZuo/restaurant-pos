package restaurant_pos.report;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** 日結存檔（day_close）：同一天可多筆，最新為準；只新增。 */
@Entity
@Table(name = "day_close")
public class DayClose {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "reserve_fund", nullable = false, precision = 12, scale = 2)
    private BigDecimal reserveFund;

    @Column(name = "cash_received", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashReceived;

    @Column(name = "expected_cash", nullable = false, precision = 12, scale = 2)
    private BigDecimal expectedCash;

    @Column(name = "counted_cash", nullable = false, precision = 12, scale = 2)
    private BigDecimal countedCash;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal difference;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "closed_at", nullable = false)
    private Instant closedAt;

    protected DayClose() {
    }

    public DayClose(LocalDate businessDate, ReportRules.DayCloseCalc calc, Long employeeId, Instant closedAt) {
        this.businessDate = businessDate;
        this.reserveFund = BigDecimal.valueOf(calc.reserveFund());
        this.cashReceived = BigDecimal.valueOf(calc.cashReceived());
        this.expectedCash = BigDecimal.valueOf(calc.expectedCash());
        this.countedCash = BigDecimal.valueOf(calc.countedCash());
        this.difference = BigDecimal.valueOf(calc.difference());
        this.employeeId = employeeId;
        this.closedAt = closedAt;
    }

    public Long getId() {
        return id;
    }

    public Instant getClosedAt() {
        return closedAt;
    }
}
