package restaurant_pos.checkout;

/**
 * 付款處理器介面（01-PLAN S7）：有付款、確認、作廢三個動作，以代碼註冊。
 * 本規劃只有現金處理器；之後要加付款方式，新增實作並在 payment_method 加一列即可。
 */
public interface PaymentProcessor {

    /** 對應 payment_method.code。 */
    String code();

    /**
     * 付款。
     *
     * @param paymentId 付款編號（供外部處理器對帳用）
     * @param unpaid    伺服器計算的未付金額
     * @param received  實收金額
     */
    PaymentOutcome pay(long paymentId, long unpaid, long received);

    /** 確認付款；成功回 true。 */
    boolean confirm(long paymentId);

    /** 作廢（退回、作廢帳單時呼叫）；成功回 true，失敗呼叫端整筆回滾。 */
    boolean voidPayment(long paymentId);

    /** 付款結果：成功與否、入帳金額、找零。 */
    record PaymentOutcome(boolean success, long credited, long change) {
    }
}
