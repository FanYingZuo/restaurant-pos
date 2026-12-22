package restaurant_pos.order;

import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.order.OrderDtos.DraftView;
import restaurant_pos.order.OrderDtos.ItemInput;
import restaurant_pos.order.OrderDtos.OrderItemView;
import restaurant_pos.order.OrderDtos.OrderView;
import restaurant_pos.order.OrderDtos.SessionDetail;
import restaurant_pos.order.OrderDtos.SessionSubtotal;
import restaurant_pos.order.OrderDtos.SubmitResult;
import restaurant_pos.order.SelectionValidator.Selection;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.table.TableDtos.SessionSummary;

/**
 * 訂單 API（合約 order 標籤）：用餐詳情、草稿、送出、修改、取消。Controller 只做格式轉換與驗證、呼叫 Service、回 DTO。
 */
@RestController
@RequestMapping("/api/pos")
public class OrderController {

    public record SubmitDraftRequest(String requestId, String note) {
    }

    public record ModifyItemRequest(Integer expectedVersion, Integer quantity, java.util.List<Selection> modifiers,
            String note) {
    }

    public record UpdateNoteRequest(Integer expectedVersion, String note) {
    }

    public record ReasonRequest(String reason) {
    }

    private final SessionDetailService detail;
    private final DraftService drafts;
    private final OrderEditService edits;

    public OrderController(SessionDetailService detail, DraftService drafts, OrderEditService edits) {
        this.detail = detail;
        this.drafts = drafts;
        this.edits = edits;
    }

    /** 看板小計一次最多查詢的用餐紀錄數（合約 1.3.0）。 */
    static final int MAX_SUBTOTAL_IDS = 100;

    @GetMapping("/sessions/subtotals")
    public List<SessionSubtotal> sessionSubtotals(@RequestParam List<Long> ids) {
        if (ids.isEmpty() || ids.size() > MAX_SUBTOTAL_IDS || ids.stream().anyMatch(Objects::isNull)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        return detail.subtotals(ids);
    }

    @GetMapping("/sessions/{sessionId}")
    public SessionDetail sessionDetail(@PathVariable long sessionId) {
        return detail.detail(sessionId);
    }

    // ---- 草稿 ----

    @PostMapping("/sessions/{sessionId}/draft/items")
    public ResponseEntity<DraftView> addDraftItem(@PathVariable long sessionId, @RequestBody ItemInput request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(drafts.add(sessionId, request));
    }

    @PutMapping("/sessions/{sessionId}/draft/items/{draftItemId}")
    public DraftView replaceDraftItem(@PathVariable long sessionId, @PathVariable long draftItemId,
            @RequestBody ItemInput request) {
        return drafts.replace(sessionId, draftItemId, request);
    }

    @DeleteMapping("/sessions/{sessionId}/draft/items/{draftItemId}")
    public DraftView deleteDraftItem(@PathVariable long sessionId, @PathVariable long draftItemId) {
        return drafts.delete(sessionId, draftItemId);
    }

    /** 新建立回 201；同請求編號重播回 200。 */
    @PostMapping("/sessions/{sessionId}/draft/submit")
    public ResponseEntity<SubmitResult> submit(@PathVariable long sessionId, @RequestBody SubmitDraftRequest request) {
        SubmitResult result = drafts.submit(sessionId, request.requestId(), request.note());
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    // ---- 修改與取消 ----

    @PatchMapping("/order-items/{orderItemId}")
    public OrderItemView modifyItem(@PathVariable long orderItemId, @RequestBody ModifyItemRequest request) {
        return edits.modifyItem(orderItemId, request.expectedVersion(),
                new ItemInput(null, request.quantity(), request.modifiers(), request.note()));
    }

    @PostMapping("/order-items/{orderItemId}/cancel")
    public OrderItemView cancelItem(@PathVariable long orderItemId, @RequestBody ReasonRequest request) {
        return edits.cancelItem(orderItemId, request.reason());
    }

    @PatchMapping("/orders/{orderId}/note")
    public OrderView updateNote(@PathVariable long orderId, @RequestBody UpdateNoteRequest request) {
        return edits.updateOrderNote(orderId, request.expectedVersion(), request.note());
    }

    @PostMapping("/orders/{orderId}/cancel")
    public OrderView cancelOrder(@PathVariable long orderId, @RequestBody ReasonRequest request) {
        return edits.cancelOrder(orderId, request.reason());
    }

    @PostMapping("/sessions/{sessionId}/cancel")
    public SessionSummary cancelSession(@PathVariable long sessionId,
            @RequestBody(required = false) ReasonRequest request) {
        return edits.cancelSession(sessionId, request == null ? null : request.reason()); // 卡 16.3：理由可不帶
    }
}
