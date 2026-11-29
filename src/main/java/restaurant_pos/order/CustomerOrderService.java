package restaurant_pos.order;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import restaurant_pos.menu.ItemSnapshot;
import restaurant_pos.menu.MenuQueryService;
import restaurant_pos.order.CustomerOrderHash.HashItem;
import restaurant_pos.order.OrderDtos.ItemInput;
import restaurant_pos.order.OrderDtos.SubmitResult;
import restaurant_pos.order.SelectionValidator.Selection;
import restaurant_pos.order.SelectionValidator.Validated;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.setting.Setting;
import restaurant_pos.table.SessionStatus;
import restaurant_pos.table.SessionView;
import restaurant_pos.table.TableSessionService;

/**
 * 顧客送單（S8 卡 8.2）。商業規則放在 order 模組，customer 模組只做 token 驗證與轉呼叫。
 *
 * <p>流程：token 驗證 → 鎖用餐紀錄並重新比對 token 與狀態 → 冪等（內容雜湊）→ 過期 → 結帳中（含待重新結帳）→
 * 送單間隔 → 單張超過 30 項或正式單已達 50 張（同一步）→ 每項可售與選項驗證 → 建立正式單（來源顧客）→
 * 寫歷史 → 發佈訂單送出。同時送同一請求編號只建立一張單（用餐紀錄鎖序列化）。
 */
@Service
public class CustomerOrderService {

    private static final Pattern REQUEST_ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    static final int MAX_ITEMS_PER_ORDER = 30;
    static final int MAX_FORMAL_ORDERS = 50;

    private final TableSessionService sessions;
    private final MenuQueryService menu;
    private final DiningOrderRepository orders;
    private final OrderItemRepository items;
    private final OrderItemSupport support;
    private final OrderHistoryRepository histories;
    private final AppSettingService settings;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public CustomerOrderService(TableSessionService sessions, MenuQueryService menu, DiningOrderRepository orders,
            OrderItemRepository items, OrderItemSupport support, OrderHistoryRepository histories,
            AppSettingService settings, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.sessions = sessions;
        this.menu = menu;
        this.orders = orders;
        this.items = items;
        this.support = support;
        this.histories = histories;
        this.settings = settings;
        this.events = events;
        this.tx = tx;
    }

    public SubmitResult submit(long sessionId, String token, String requestId, List<ItemInput> inputs,
            String orderNote) {
        // 格式（先格式後業務）
        if (requestId == null || !REQUEST_ID.matcher(requestId).matches() || inputs == null || inputs.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        List<HashItem> hashItems = new ArrayList<>();
        for (ItemInput in : inputs) {
            if (in == null || in.menuItemId() == null || in.quantity() == null) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR);
            }
            List<Selection> mods = in.modifiers() == null ? List.of() : in.modifiers();
            for (Selection s : mods) {
                if (s == null || s.modifierId() == null || s.quantity() == null) {
                    throw new ApiException(ErrorCode.VALIDATION_ERROR);
                }
            }
            hashItems.add(new HashItem(in.menuItemId(), in.quantity(), DraftService.cleanNote(in.note()), mods));
        }
        String note = DraftService.cleanNote(orderNote);
        String hash = CustomerOrderHash.sha256(hashItems, note);

        sessions.verifyCustomerToken(sessionId, token);
        return tx.execute(status -> {
            SessionView view = sessions.lockAndVerifyCustomerToken(sessionId, token);
            if (view.status() != SessionStatus.OPEN) {
                throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
            }
            Optional<DiningOrder> replay = orders.findByRequest(sessionId, requestId);
            if (replay.isPresent()) {
                DiningOrder o = replay.get();
                if (!hash.equals(o.getContentHash())) {
                    throw new ApiException(ErrorCode.DUPLICATE_REQUEST);
                }
                return new SubmitResult(o.getId(), o.getBatchNo(), items.findByOrder(o.getId()).size(), true);
            }
            Instant now = support.now();
            if (!now.isBefore(view.qrExpiresAt())) {
                throw new ApiException(ErrorCode.QR_EXPIRED);
            }
            if (view.checkoutInProgress()) {
                throw new ApiException(ErrorCode.CHECKOUT_IN_PROGRESS);
            }
            if (view.pendingRecheckout()) {
                throw new ApiException(ErrorCode.SESSION_PENDING_RECHECKOUT);
            }
            Instant last = orders.lastCustomerSubmittedAt(sessionId);
            int minInterval = settings.getPositiveInt(Setting.CUSTOMER_ORDER_MIN_INTERVAL_SECONDS);
            if (last != null && Duration.between(last, now).compareTo(Duration.ofSeconds(minInterval)) < 0) {
                throw new ApiException(ErrorCode.CUSTOMER_ORDER_TOO_FAST);
            }
            if (inputs.size() > MAX_ITEMS_PER_ORDER || orders.countFormal(sessionId) >= MAX_FORMAL_ORDERS) {
                throw new ApiException(ErrorCode.CUSTOMER_ORDER_LIMIT);
            }

            List<ItemSnapshot> snapshots = new ArrayList<>();
            List<Validated> validated = new ArrayList<>();
            for (ItemInput in : inputs) {
                ItemSnapshot snapshot = menu.sellableItem(in.menuItemId());
                snapshots.add(snapshot);
                validated.add(SelectionValidator.validate(snapshot, in.quantity(), in.modifiers()));
            }

            int batchNo = orders.maxBatchNo(sessionId) + 1;
            DiningOrder order = orders.saveAndFlush(DiningOrder.newSubmitted(sessionId, batchNo, requestId, hash,
                    OrderSource.CUSTOMER, note, now));
            List<OrderItem> created = new ArrayList<>();
            for (int i = 0; i < inputs.size(); i++) {
                created.add(support.create(order.getId(), sessionId, snapshots.get(i), validated.get(i),
                        hashItems.get(i).note()));
            }
            Map<Long, List<OrderItemModifier>> mods = support.modifiersOf(created.stream().map(OrderItem::getId).toList());
            String summary = created.stream().map(i -> support.summary(i, mods.getOrDefault(i.getId(), List.of())))
                    .collect(Collectors.joining("；"));
            histories.save(new OrderHistory(sessionId, order.getId(), null, "SUBMITTED", null,
                    truncate("顧客批次 " + batchNo + "：" + summary), null, null, now));
            events.publishEvent(new OrderSubmittedEvent(order.getId(), sessionId, batchNo));
            return new SubmitResult(order.getId(), batchNo, created.size(), false);
        });
    }

    /** 歷史摘要欄位上限 1000 字。 */
    private static String truncate(String text) {
        return text.length() <= 1000 ? text : text.substring(0, 1000);
    }
}
