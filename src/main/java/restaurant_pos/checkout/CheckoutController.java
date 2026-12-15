package restaurant_pos.checkout;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.checkout.CheckoutDtos.CheckoutListView;
import restaurant_pos.checkout.CheckoutDtos.CheckoutView;
import restaurant_pos.checkout.CheckoutDtos.PayRequest;
import restaurant_pos.checkout.CheckoutDtos.PinReasonRequest;
import restaurant_pos.checkout.CheckoutDtos.ReceiptView;
import restaurant_pos.checkout.CheckoutDtos.StartResult;
import restaurant_pos.table.TableDtos.SessionSummary;

/** 結帳 API（合約 tag checkout）。只做格式轉換、呼叫 Service、回 DTO。 */
@RestController
@RequestMapping("/api/pos")
public class CheckoutController {

    private final CheckoutService service;

    public CheckoutController(CheckoutService service) {
        this.service = service;
    }

    @PostMapping("/sessions/{sessionId}/checkout")
    public ResponseEntity<CheckoutView> start(@PathVariable long sessionId) {
        StartResult r = service.start(sessionId);
        return ResponseEntity.status(r.created() ? HttpStatus.CREATED : HttpStatus.OK).body(r.checkout());
    }

    @PostMapping("/checkouts/{checkoutId}/payments")
    public CheckoutView pay(@PathVariable long checkoutId, @RequestBody PayRequest body) {
        return service.pay(checkoutId, body.paymentKey(), body.methodCode(), body.receivedAmount());
    }

    @PostMapping("/checkouts/{checkoutId}/payments/{paymentId}/refund")
    public CheckoutView refund(@PathVariable long checkoutId, @PathVariable long paymentId,
            @RequestBody PinReasonRequest body) {
        return service.refund(checkoutId, paymentId, body.pin(), body.reason());
    }

    @PostMapping("/checkouts/{checkoutId}/abandon")
    public CheckoutView abandon(@PathVariable long checkoutId) {
        return service.abandon(checkoutId);
    }

    @PostMapping("/checkouts/{checkoutId}/void")
    public CheckoutView voidCheckout(@PathVariable long checkoutId, @RequestBody PinReasonRequest body) {
        return service.voidCheckout(checkoutId, body.pin(), body.reason());
    }

    @PostMapping("/sessions/{sessionId}/close-without-payment")
    public SessionSummary closeWithoutPayment(@PathVariable long sessionId, @RequestBody PinReasonRequest body) {
        return service.closeWithoutPayment(sessionId, body.pin(), body.reason());
    }

    @GetMapping("/checkouts/{checkoutId}/receipt")
    public ReceiptView receipt(@PathVariable long checkoutId) {
        return service.receipt(checkoutId);
    }

    /** 今日帳單：不給或空白為今天營業日；格式錯誤由全域錯誤處理回 VALIDATION_ERROR。 */
    @GetMapping("/checkouts")
    public CheckoutListView list(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate businessDate) {
        return service.list(businessDate);
    }
}
