package restaurant_pos.customer;

import java.time.Instant;
import java.util.List;
import restaurant_pos.order.ItemStatus;
import restaurant_pos.order.OrderDtos.ItemInput;
import restaurant_pos.table.SessionStatus;

/**
 * 顧客端的請求與回應物件（欄位與 docs/contract/openapi.yaml 的 Customer* 一致）。
 * <b>不含</b>顧客 token、內部編號、版本、取消原因、價格。
 */
public final class CustomerDtos {

    private CustomerDtos() {
    }

    public record CustomerSession(long sessionId, SessionStatus status, String tableNo, Instant qrExpiresAt,
            boolean expired, boolean canOrder, boolean serviceChargeEnabled) {
    }

    public record CustomerOrderRequest(String requestId, List<ItemInput> items, String note) {
    }

    public record CustomerSubmitResult(int batchNo, int itemCount, boolean replayed) {
    }

    public record CustomerModifier(String name, int quantity) {
    }

    public record CustomerOrderItem(String name, int quantity, List<CustomerModifier> modifiers, String note,
            ItemStatus status) {
    }

    public record CustomerOrder(int batchNo, Instant submittedAt, String note, List<CustomerOrderItem> items) {
    }

    public record CustomerOrders(List<CustomerOrder> orders) {
    }
}
