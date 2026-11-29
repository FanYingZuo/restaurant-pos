package restaurant_pos.checkout;

/** 結帳完成（§4.7）：不推播；S11 列印收據。只帶識別碼，監聽器自己重新讀取。 */
public record CheckoutCompletedEvent(long checkoutId, long sessionId) {
}
