package restaurant_pos.checkout;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import restaurant_pos.order.ItemStatus;
import restaurant_pos.order.OrderDtos.ItemModifierView;

/** 結帳的請求與回應物件（欄位與 docs/contract/openapi.yaml 的 Checkout、Payment、Receipt 一致）。金額一律為整數元。 */
public final class CheckoutDtos {

    private CheckoutDtos() {
    }

    public record PayRequest(String paymentKey, String methodCode, BigDecimal receivedAmount) {
    }

    public record PinReasonRequest(String pin, String reason) {
    }

    public record CheckoutLineView(long orderItemId, String name, int quantity, long unitPrice, long lineTotal,
            ItemStatus itemStatus, List<ItemModifierView> modifiers) {
    }

    public record ChargeView(String name, BigDecimal rate, long amount) {
        static ChargeView of(CheckoutCharge c) {
            return new ChargeView(c.getName(), c.getRate(), c.getAmount());
        }
    }

    public record PaymentView(long id, String paymentKey, String methodCode, long receivedAmount, long appliedAmount,
            long changeAmount, PaymentStatus status, Instant createdAt) {
        static PaymentView of(Payment p) {
            return new PaymentView(p.getId(), p.getPaymentKey(), p.getMethodCode(), p.getReceivedAmount(),
                    p.getAppliedAmount(), p.getChangeAmount(), p.getStatus(), p.getCreatedAt());
        }
    }

    public record CheckoutView(long id, long sessionId, String billNo, CheckoutStatus status,
            List<CheckoutLineView> lines, long subtotal, List<ChargeView> charges, long discount, long total,
            long paid, long change, long unpaid, List<Long> quickAmounts, List<PaymentView> payments,
            Instant createdAt, Instant completedAt) {
    }

    /** 開始結帳的結果：{@code created} 為真回 201，已有結帳中帳單回 200。 */
    public record StartResult(CheckoutView checkout, boolean created) {
    }

    public record ReceiptLineView(String name, int quantity, long unitPrice, long lineTotal, List<String> modifiers) {
    }

    public record ReceiptPaymentView(String methodName, long receivedAmount, long appliedAmount) {
    }

    public record ReceiptView(String storeName, String tableNo, String billNo, CheckoutStatus status,
            Instant completedAt, List<ReceiptLineView> lines, long subtotal, List<ChargeView> charges, long total,
            List<ReceiptPaymentView> payments, Long change, String text) {
    }
}
