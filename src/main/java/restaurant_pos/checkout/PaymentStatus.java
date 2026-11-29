package restaurant_pos.checkout;

/** 付款狀態：待處理、成功、失敗、已作廢、已退回。 */
public enum PaymentStatus {
    PENDING,
    SUCCESS,
    FAILED,
    VOIDED,
    REFUNDED
}
