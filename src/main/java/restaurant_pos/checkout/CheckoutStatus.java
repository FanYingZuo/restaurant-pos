package restaurant_pos.checkout;

/** 帳單狀態：結帳中、已完成、已作廢、已放棄（前兩者佔「有效帳單」位置）。 */
public enum CheckoutStatus {
    IN_PROGRESS,
    COMPLETED,
    VOIDED,
    ABANDONED
}
