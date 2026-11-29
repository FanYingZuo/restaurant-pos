package restaurant_pos.checkout;

import org.springframework.stereotype.Component;

/** 現金處理器：入帳最多到未付，超出為找零；不足就付多少入多少。確認與作廢恆成功。 */
@Component
public class CashPaymentProcessor implements PaymentProcessor {

    public static final String CODE = "CASH";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public PaymentOutcome pay(long paymentId, long unpaid, long received) {
        BillAmounts.Applied applied = BillAmounts.applyCash(unpaid, received);
        return new PaymentOutcome(true, applied.credited(), applied.change());
    }

    @Override
    public boolean confirm(long paymentId) {
        return true;
    }

    @Override
    public boolean voidPayment(long paymentId) {
        return true;
    }
}
