package restaurant_pos.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import restaurant_pos.checkout.CheckoutCompletedEvent;
import restaurant_pos.checkout.CheckoutVoidedEvent;

/** 測試專用：收集結帳完成與結帳作廢事件（提交後），記錄帳單編號。只存在於 src/test。 */
@Component
public class CheckoutEventProbe {

    public final List<Long> completed = new CopyOnWriteArrayList<>();
    public final List<Long> voided = new CopyOnWriteArrayList<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(CheckoutCompletedEvent e) {
        completed.add(e.checkoutId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(CheckoutVoidedEvent e) {
        voided.add(e.checkoutId());
    }

    public void clear() {
        completed.clear();
        voided.clear();
    }
}
