package restaurant_pos.support;

import org.springframework.stereotype.Component;
import restaurant_pos.checkout.BillAmounts;
import restaurant_pos.checkout.PaymentProcessor;

/**
 * 測試專用付款處理器（代碼 FAKE）：行為與現金相同，但可設定付款失敗或作廢失敗。只存在於 src/test。
 * 使用前測試需在 payment_method 插入 FAKE 一列。
 */
@Component
public class FakePaymentProcessor implements PaymentProcessor {

    public static final String CODE = "FAKE";

    public volatile boolean failPay;
    public volatile boolean failVoid;

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public PaymentOutcome pay(long paymentId, long unpaid, long received) {
        if (failPay) {
            return new PaymentOutcome(false, 0, 0);
        }
        BillAmounts.Applied a = BillAmounts.applyCash(unpaid, received);
        return new PaymentOutcome(true, a.credited(), a.change());
    }

    @Override
    public boolean confirm(long paymentId) {
        return true;
    }

    @Override
    public boolean voidPayment(long paymentId) {
        return !failVoid;
    }

    public void reset() {
        failPay = false;
        failVoid = false;
    }
}
