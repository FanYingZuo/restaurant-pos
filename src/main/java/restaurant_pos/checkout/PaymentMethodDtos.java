package restaurant_pos.checkout;

/** 付款方式回應物件（欄位與 docs/contract 的 PaymentMethod 一致）。 */
public final class PaymentMethodDtos {

    private PaymentMethodDtos() {
    }

    public record PaymentMethodDto(String code, String name, boolean enabled, int displayOrder) {
        static PaymentMethodDto of(PaymentMethod m) {
            return new PaymentMethodDto(m.getCode(), m.getName(), m.isEnabled(), m.getDisplayOrder());
        }
    }
}
