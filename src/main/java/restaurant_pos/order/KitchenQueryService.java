package restaurant_pos.order;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import restaurant_pos.shared.model.Station;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.table.SessionStatus;
import restaurant_pos.table.TableSessionService;
import restaurant_pos.table.TableSessionService.KitchenSessionView;

/**
 * 廚房站別清單查詢（S6 卡 6.1），供 KDS 模組使用。
 *
 * <p>清單規則：站別符合；待處理或製作中；屬於正式單（草稿不列）；用餐紀錄為使用中，或<b>今天營業日已結束</b>
 * （先付後吃）；已取消不列；依品項編號遞增。
 * 先向 table 模組取會列出的用餐紀錄編號，在 SQL 裡就篩掉前幾個營業日留下的品項；
 * 再一次查詢取回品項與訂單、一次取選項、批次取桌號——固定次數，不在迴圈內逐筆查詢。
 */
@Service
public class KitchenQueryService {

    public record KitchenModifier(String name, int quantity) {
    }

    /** 廚房清單的一個品項（欄位與合約 KdsItem 一致）。 */
    public record KitchenItem(long orderItemId, long orderId, long sessionId, String tableNo, int batchNo, String name,
            int quantity, String note, List<KitchenModifier> modifiers, ItemStatus status, int version,
            Instant submittedAt, String orderNote) {
    }

    /** 品項與它所屬的站別（站別只用於決定推播主題，不屬於對外的 JSON 欄位）。 */
    public record StationItem(Station station, KitchenItem item) {
    }

    private static final List<ItemStatus> ON_BOARD = List.of(ItemStatus.PENDING, ItemStatus.IN_PROGRESS);

    private final OrderItemRepository items;
    private final OrderItemModifierRepository modifiers;
    private final TableSessionService sessions;
    private final BusinessDayService time;

    public KitchenQueryService(OrderItemRepository items, OrderItemModifierRepository modifiers,
            TableSessionService sessions, BusinessDayService time) {
        this.items = items;
        this.modifiers = modifiers;
        this.sessions = sessions;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public List<KitchenItem> list(Station station) {
        LocalDate today = time.today(); // 只算一次：SQL 篩選與 onBoard() 用同一個營業日
        List<Long> sessionIds = sessions.kitchenSessionIds(today);
        if (sessionIds.isEmpty()) {
            return List.of();
        }
        return build(items.findKitchenRows(station, ON_BOARD, sessionIds), today).stream().map(StationItem::item)
                .toList();
    }

    /**
     * 單一品項目前是否在廚房清單上；不在（已完成、已取消、用餐已取消、讀不到）回空。
     * 推播監聽器在「提交後」呼叫：沿用原交易仍綁定的同一條連線讀取已提交的資料，不另開交易，
     * 所以一個請求同一時間只佔一條連線（待決 #31）。這裡只讀不寫（提交後的寫入不會被提交）。
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<StationItem> findOnBoard(long orderItemId) {
        return build(items.findKitchenRow(orderItemId)).stream().findFirst();
    }

    /** 某張訂單目前在廚房清單上的品項（推播「訂單送出」用；連線與交易同 {@link #findOnBoard}）。 */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<StationItem> findOnBoardByOrder(long orderId) {
        List<Long> ids = items.findByOrder(orderId).stream().map(OrderItem::getId).toList();
        return ids.isEmpty() ? List.of() : build(ids.stream().flatMap(id -> items.findKitchenRow(id).stream()).toList());
    }

    private List<StationItem> build(List<Object[]> rows) {
        return rows.isEmpty() ? List.of() : build(rows, time.today());
    }

    private List<StationItem> build(List<Object[]> rows, LocalDate today) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> itemIds = rows.stream().map(r -> ((OrderItem) r[0]).getId()).toList();
        Map<Long, List<OrderItemModifier>> mods = modifiers.findByItems(itemIds).stream()
                .collect(Collectors.groupingBy(OrderItemModifier::getOrderItemId));
        Map<Long, KitchenSessionView> sessionViews = sessions.kitchenViews(
                rows.stream().map(r -> ((OrderItem) r[0]).getSessionId()).distinct().toList());

        return rows.stream().map(r -> {
            OrderItem i = (OrderItem) r[0];
            DiningOrder o = (DiningOrder) r[1];
            KitchenSessionView s = sessionViews.get(i.getSessionId());
            if (s == null || !onBoard(s, i, today)) {
                return null;
            }
            List<KitchenModifier> kitchenMods = mods.getOrDefault(i.getId(), List.of()).stream()
                    .map(m -> new KitchenModifier(m.getName(), m.getQuantity())).toList();
            return new StationItem(i.getStation(), new KitchenItem(i.getId(), o.getId(), i.getSessionId(), s.tableNo(), o.getBatchNo(), i.getName(),
                    i.getQuantity(), i.getNote(), kitchenMods, i.getStatus(), i.getVersion(), o.getSubmittedAt(),
                    o.getNote()));
        }).filter(java.util.Objects::nonNull).toList();
    }

    /** 用餐紀錄使用中，或今天營業日已結束；且品項待處理或製作中。 */
    private static boolean onBoard(KitchenSessionView s, OrderItem item, LocalDate today) {
        boolean statusOk = item.getStatus() == ItemStatus.PENDING || item.getStatus() == ItemStatus.IN_PROGRESS;
        boolean sessionOk = s.status() == SessionStatus.OPEN
                || (s.status() == SessionStatus.CLOSED && today.equals(s.businessDate()));
        return statusOk && sessionOk;
    }
}
