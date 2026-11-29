package restaurant_pos.checkout;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckoutChargeRepository extends JpaRepository<CheckoutCharge, Long> {

    List<CheckoutCharge> findByCheckoutIdOrderByIdAsc(Long checkoutId);
}
