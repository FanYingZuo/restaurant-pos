package restaurant_pos.checkout;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CheckoutLineRepository extends JpaRepository<CheckoutLine, Long> {

    List<CheckoutLine> findByCheckoutIdOrderByIdAsc(Long checkoutId);
}
