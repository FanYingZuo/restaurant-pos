package restaurant_pos.checkout;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;

/**
 * 依代碼註冊付款處理器，並提供「啟用且有處理器」的取用檢查。
 * 付款方式停用、不存在、沒有處理器三種情況一律回 PAYMENT_METHOD_DISABLED，不洩漏差異。
 */
@Component
public class PaymentProcessorRegistry {

    private final Map<String, PaymentProcessor> processors = new HashMap<>();
    private final PaymentMethodRepository methods;

    public PaymentProcessorRegistry(List<PaymentProcessor> all, PaymentMethodRepository methods) {
        for (PaymentProcessor p : all) {
            if (processors.putIfAbsent(p.code(), p) != null) {
                throw new IllegalStateException("付款處理器代碼重複：" + p.code());
            }
        }
        this.methods = methods;
    }

    /** 依代碼取處理器，不檢查付款方式是否仍啟用（退回與作廢已成功的付款時使用）。 */
    public java.util.Optional<PaymentProcessor> find(String code) {
        return java.util.Optional.ofNullable(code == null ? null : processors.get(code));
    }

    @Transactional(readOnly = true)
    public PaymentProcessor requireUsable(String code) {
        PaymentProcessor processor = code == null || code.isBlank() ? null : processors.get(code);
        if (processor == null || !methods.findByCode(code).map(PaymentMethod::isEnabled).orElse(false)) {
            throw new ApiException(ErrorCode.PAYMENT_METHOD_DISABLED);
        }
        return processor;
    }
}
