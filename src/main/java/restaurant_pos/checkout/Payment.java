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

/** 付款：先建待處理，處理器回覆後標成功（記入帳與找零）或失敗；之後可退回或隨帳單作廢。 */
@Entity
@Table(name = "payment")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "checkout_id", nullable = false)
    private Long checkoutId;

    @Column(name = "payment_key", nullable = false, length = 64)
    private String paymentKey;

    @Column(name = "method_code", nullable = false, length = 16)
    private String methodCode;

    @Column(name = "received_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal receivedAmount;

    @Column(name = "applied_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal appliedAmount;

    @Column(name = "change_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal changeAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PaymentStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "refund_reason", length = 255)
    private String refundReason;

    @Column(name = "refunded_by_employee")
    private Long refundedByEmployee;

    protected Payment() {
    }

    public Payment(Long checkoutId, String paymentKey, String methodCode, long receivedAmount, Instant now) {
        this.checkoutId = checkoutId;
        this.paymentKey = paymentKey;
        this.methodCode = methodCode;
        this.receivedAmount = BigDecimal.valueOf(receivedAmount);
        this.appliedAmount = BigDecimal.ZERO;
        this.changeAmount = BigDecimal.ZERO;
        this.status = PaymentStatus.PENDING;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public Long getCheckoutId() {
        return checkoutId;
    }

    public String getPaymentKey() {
        return paymentKey;
    }

    public String getMethodCode() {
        return methodCode;
    }

    public long getReceivedAmount() {
        return receivedAmount.longValue();
    }

    public long getAppliedAmount() {
        return appliedAmount.longValue();
    }

    public long getChangeAmount() {
        return changeAmount.longValue();
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isSuccess() {
        return status == PaymentStatus.SUCCESS;
    }

    public void succeed(long applied, long change) {
        this.status = PaymentStatus.SUCCESS;
        this.appliedAmount = BigDecimal.valueOf(applied);
        this.changeAmount = BigDecimal.valueOf(change);
    }

    public void fail(Instant now) {
        this.status = PaymentStatus.FAILED;
        this.endedAt = now;
    }

    public void refund(Instant now, String reason, Long employeeId) {
        this.status = PaymentStatus.REFUNDED;
        this.endedAt = now;
        this.refundReason = reason;
        this.refundedByEmployee = employeeId;
    }

    public void voidOut(Instant now) {
        this.status = PaymentStatus.VOIDED;
        this.endedAt = now;
    }

    @Override
    public String toString() {
        return "Payment[id=" + id + ", status=" + status + "]";
    }
}
