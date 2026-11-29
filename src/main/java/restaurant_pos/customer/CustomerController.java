package restaurant_pos.customer;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.customer.CustomerDtos.CustomerOrderRequest;
import restaurant_pos.customer.CustomerDtos.CustomerOrders;
import restaurant_pos.customer.CustomerDtos.CustomerSession;
import restaurant_pos.customer.CustomerDtos.CustomerSubmitResult;
import restaurant_pos.order.OrderDtos.SubmitResult;

/**
 * 顧客端帶用餐紀錄的 API（S8）：驗證用餐紀錄、送單、查看訂單。token 放標頭 {@code X-Session-Token}。
 * 菜單與圖片（無驗證）由 menu 模組的 CustomerMenuController 提供。
 */
@RestController
@RequestMapping("/api/customer/sessions/{sessionId}")
public class CustomerController {

    static final String TOKEN_HEADER = "X-Session-Token";

    private final CustomerService service;

    public CustomerController(CustomerService service) {
        this.service = service;
    }

    @GetMapping
    public CustomerSession verify(@PathVariable long sessionId,
            @RequestHeader(value = TOKEN_HEADER, required = false) String token) {
        return service.verify(sessionId, token);
    }

    @PostMapping("/orders")
    public ResponseEntity<CustomerSubmitResult> submit(@PathVariable long sessionId,
            @RequestHeader(value = TOKEN_HEADER, required = false) String token,
            @RequestBody CustomerOrderRequest body) {
        SubmitResult r = service.submit(sessionId, token, body);
        return ResponseEntity.status(r.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(new CustomerSubmitResult(r.batchNo(), r.itemCount(), r.replayed()));
    }

    @GetMapping("/orders")
    public CustomerOrders orders(@PathVariable long sessionId,
            @RequestHeader(value = TOKEN_HEADER, required = false) String token) {
        return service.orders(sessionId, token);
    }
}
