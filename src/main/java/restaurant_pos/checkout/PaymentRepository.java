package restaurant_pos.checkout;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 付款。與帳單相同：先鎖用餐紀錄後才讀寫（見 {@link CheckoutRepository}）。 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    List<Payment> findByCheckoutIdOrderByIdAsc(Long checkoutId);

    Optional<Payment> findByCheckoutIdAndPaymentKey(Long checkoutId, String paymentKey);
}
