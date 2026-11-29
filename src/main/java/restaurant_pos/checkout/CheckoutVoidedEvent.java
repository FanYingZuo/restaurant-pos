package restaurant_pos.checkout;

/** 結帳作廢（§4.7）：不推播、不列印。只帶識別碼。 */
public record CheckoutVoidedEvent(long checkoutId, long sessionId) {
}
