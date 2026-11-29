package restaurant_pos.checkout;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 帳單（checkout）。「有效帳單」＝結帳中或已完成，此時 {@code activeSessionId} 有值，
 * 唯一索引保證同一用餐紀錄同時只有一張有效帳單。已付、找零、未付不存欄位，一律由成功付款計算。
 */
@Entity
@Table(name = "checkout")
public class Checkout {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "active_session_id")
    private Long activeSessionId;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private CheckoutStatus status;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal discount;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "void_reason", length = 255)
    private String voidReason;

    @Column(name = "voided_by_employee")
    private Long voidedByEmployee;

    protected Checkout() {
    }

    public Checkout(Long sessionId, LocalDate businessDate, long subtotal, long discount, long total, Instant now) {
        this.sessionId = sessionId;
        this.activeSessionId = sessionId;
        this.businessDate = businessDate;
        this.status = CheckoutStatus.IN_PROGRESS;
        this.subtotal = BigDecimal.valueOf(subtotal);
        this.discount = BigDecimal.valueOf(discount);
        this.total = BigDecimal.valueOf(total);
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public CheckoutStatus getStatus() {
        return status;
    }

    public long getSubtotal() {
        return subtotal.longValue();
    }

    public long getDiscount() {
        return discount.longValue();
    }

    public long getTotal() {
        return total.longValue();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public boolean isInProgress() {
        return status == CheckoutStatus.IN_PROGRESS;
    }

    /** 已付 ≥ 總額：完成帳單（仍佔有效帳單位置）。 */
    public void complete(Instant now) {
        this.status = CheckoutStatus.COMPLETED;
        this.completedAt = now;
    }

    /** 放棄：紀錄保留、讓出有效帳單位置。 */
    public void abandon(Instant now) {
        this.status = CheckoutStatus.ABANDONED;
        this.activeSessionId = null;
        this.endedAt = now;
    }

    /** 作廢：紀錄保留、讓出有效帳單位置，記理由與操作員工。 */
    public void voidOut(Instant now, String reason, Long employeeId) {
        this.status = CheckoutStatus.VOIDED;
        this.activeSessionId = null;
        this.endedAt = now;
        this.voidReason = reason;
        this.voidedByEmployee = employeeId;
    }

    @Override
    public String toString() {
        return "Checkout[id=" + id + ", status=" + status + "]";
    }
}
