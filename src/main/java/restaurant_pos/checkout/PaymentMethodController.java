package restaurant_pos.checkout;

import java.util.List;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.checkout.PaymentMethodDtos.PaymentMethodDto;

/** 付款方式清單（合約 listPaymentMethods）：依排序，停用的仍列出。 */
@RestController
@RequestMapping("/api/pos/payment-methods")
public class PaymentMethodController {

    private final PaymentMethodRepository methods;

    public PaymentMethodController(PaymentMethodRepository methods) {
        this.methods = methods;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<PaymentMethodDto> list() {
        return methods.findAllByOrderByDisplayOrderAscIdAsc().stream().map(PaymentMethodDto::of).toList();
    }
}
