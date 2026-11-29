package restaurant_pos.customer;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import restaurant_pos.customer.CustomerDtos.CustomerModifier;
import restaurant_pos.customer.CustomerDtos.CustomerOrder;
import restaurant_pos.customer.CustomerDtos.CustomerOrderItem;
import restaurant_pos.customer.CustomerDtos.CustomerOrderRequest;
import restaurant_pos.customer.CustomerDtos.CustomerOrders;
import restaurant_pos.customer.CustomerDtos.CustomerSession;
import restaurant_pos.order.CustomerOrderService;
import restaurant_pos.order.OrderDtos.SessionDetail;
import restaurant_pos.order.OrderDtos.SubmitResult;
import restaurant_pos.order.SessionDetailService;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.table.SessionStatus;
import restaurant_pos.table.SessionView;
import restaurant_pos.table.TableDtos.SessionSummary;
import restaurant_pos.table.TableSessionService;

/**
 * 顧客端（S8）：只做 token 驗證與轉呼叫，不擁有資料表、不含商業規則（§4.1）。
 * 「可點餐」＝使用中、未過期、非結帳中、不是待重新結帳。
 */
@Service
public class CustomerService {

    private final TableSessionService sessions;
    private final CustomerOrderService customerOrders;
    private final SessionDetailService details;
    private final BusinessDayService time;

    public CustomerService(TableSessionService sessions, CustomerOrderService customerOrders,
            SessionDetailService details, BusinessDayService time) {
        this.sessions = sessions;
        this.customerOrders = customerOrders;
        this.details = details;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public CustomerSession verify(long sessionId, String token) {
        SessionView v = sessions.verifyCustomerToken(sessionId, token);
        SessionSummary summary = sessions.summary(sessionId);
        Instant now = time.now();
        boolean expired = !now.isBefore(v.qrExpiresAt());
        boolean canOrder = v.status() == SessionStatus.OPEN && !expired && !v.checkoutInProgress()
                && !v.pendingRecheckout();
        return new CustomerSession(v.id(), v.status(), summary.tableNo(), v.qrExpiresAt(), expired, canOrder,
                v.serviceChargeEnabled());
    }

    public SubmitResult submit(long sessionId, String token, CustomerOrderRequest body) {
        if (body == null) {
            throw new restaurant_pos.shared.error.ApiException(restaurant_pos.shared.error.ErrorCode.VALIDATION_ERROR);
        }
        return customerOrders.submit(sessionId, token, body.requestId(), body.items(), body.note());
    }

    /** 該用餐紀錄所有正式單（含服務員送的），已取消品項標示 CANCELLED；過期後仍可查看。 */
    @Transactional(readOnly = true)
    public CustomerOrders orders(long sessionId, String token) {
        sessions.verifyCustomerToken(sessionId, token);
        SessionDetail detail = details.detail(sessionId);
        List<CustomerOrder> list = detail.orders().stream().map(o -> new CustomerOrder(o.batchNo(), o.submittedAt(),
                o.note(), o.items().stream().map(i -> new CustomerOrderItem(i.name(), i.quantity(),
                        i.modifiers().stream().map(m -> new CustomerModifier(m.name(), m.quantity())).toList(),
                        i.note(), i.status())).toList())).toList();
        return new CustomerOrders(list);
    }
}
