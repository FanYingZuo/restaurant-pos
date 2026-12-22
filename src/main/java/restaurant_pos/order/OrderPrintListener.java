package restaurant_pos.order;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import restaurant_pos.order.TicketFormatter.Header;
import restaurant_pos.order.TicketFormatter.TicketItem;
import restaurant_pos.order.TicketFormatter.TicketModifier;
import restaurant_pos.shared.model.Station;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;
import restaurant_pos.shared.print.PrintJobService;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.table.SessionMovedEvent;
import restaurant_pos.table.TableDtos.SessionSummary;
import restaurant_pos.table.TableSessionService;

/**
 * order 模組的列印監聽器（S11 卡 11.3，只新增、不改第一部分業務程式）。交易<b>提交前</b>執行，只用純函式
 * {@link TicketFormatter} 產生內容寫入 print_job；丟例外時整個業務交易回滾（§4.7）。
 * <ul>
 *   <li>訂單送出 → 依站別分組的廚房單（表頭時間為送出時間）。</li>
 *   <li>品項修改 → 修改單（標註「修改後」，表頭時間為修改當下）。</li>
 *   <li>品項取消 → 取消單（加取消原因，表頭時間為取消時間）。</li>
 * </ul>
 */
@Component
public class OrderPrintListener {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final DiningOrderRepository orders;
    private final OrderItemRepository items;
    private final OrderItemSupport support;
    private final TableSessionService sessions;
    private final PrintJobService printJobs;
    private final BusinessDayService time;

    public OrderPrintListener(DiningOrderRepository orders, OrderItemRepository items, OrderItemSupport support,
            TableSessionService sessions, PrintJobService printJobs, BusinessDayService time) {
        this.orders = orders;
        this.items = items;
        this.support = support;
        this.sessions = sessions;
        this.printJobs = printJobs;
        this.time = time;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onSubmitted(OrderSubmittedEvent e) {
        DiningOrder order = orders.findById(e.orderId()).orElseThrow();
        List<OrderItem> orderItems = items.findByOrder(order.getId());
        Map<Long, List<OrderItemModifier>> mods = support.modifiersOf(orderItems.stream().map(OrderItem::getId).toList());
        Map<Station, List<TicketItem>> byStation = new LinkedHashMap<>();
        orderItems.stream().sorted((a, b) -> Long.compare(a.getId(), b.getId())).forEach(i ->
                byStation.computeIfAbsent(i.getStation(), k -> new java.util.ArrayList<>())
                        .add(ticketItem(i, mods.getOrDefault(i.getId(), List.of()), null)));
        Header header = header(order, order.getSubmittedAt());
        byStation.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry ->
                printJobs.enqueue(PrintJobType.KITCHEN, entry.getKey().name(),
                        TicketFormatter.kitchenTicket(header, entry.getValue(), order.getNote()), order.getId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onModified(ItemModifiedEvent e) {
        OrderItem item = items.findById(e.orderItemId()).orElseThrow();
        DiningOrder order = orders.findById(item.getOrderId()).orElseThrow();
        TicketItem ticket = ticketItem(item, support.modifiersOf(List.of(item.getId())).getOrDefault(item.getId(), List.of()), null);
        printJobs.enqueue(PrintJobType.MODIFY, item.getStation().name(),
                TicketFormatter.modifyTicket(header(order, time.now()), List.of(ticket), order.getNote()), order.getId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onCancelled(ItemCancelledEvent e) {
        OrderItem item = items.findById(e.orderItemId()).orElseThrow();
        DiningOrder order = orders.findById(item.getOrderId()).orElseThrow();
        TicketItem ticket = ticketItem(item, support.modifiersOf(List.of(item.getId())).getOrDefault(item.getId(), List.of()),
                item.getCancelReason());
        Instant at = item.getCancelledAt() == null ? time.now() : item.getCancelledAt();
        printJobs.enqueue(PrintJobType.CANCEL, item.getStation().name(),
                TicketFormatter.cancelTicket(header(order, at), List.of(ticket), order.getNote()), order.getId());
    }

    /** 用餐換桌（卡 16.7）→ 有未完成品項的站別各一張換桌單；沒有就不印。 */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onSessionMoved(SessionMovedEvent e) {
        List<Station> stations = items.findUnfinishedStations(e.sessionId()).stream().sorted().toList();
        if (stations.isEmpty()) {
            return;
        }
        SessionSummary session = sessions.summary(e.sessionId());
        String text = TicketFormatter.moveTicket(e.fromTableNo(), session.tableNo(), session.billNo(),
                time.inBusinessZone(time.now()).format(HHMM));
        stations.forEach(station -> printJobs.enqueue(PrintJobType.MOVE, station.name(), text, e.sessionId()));
    }

    private Header header(DiningOrder order, Instant at) {
        String tableNo = sessions.kitchenViews(Set.of(order.getSessionId())).get(order.getSessionId()).tableNo();
        return new Header(tableNo, order.getBatchNo() == null ? 0 : order.getBatchNo(),
                time.inBusinessZone(at).format(HHMM));
    }

    private static TicketItem ticketItem(OrderItem i, List<OrderItemModifier> mods, String cancelReason) {
        return new TicketItem(i.getQuantity(), i.getName(),
                mods.stream().map(m -> new TicketModifier(m.getName(), m.getQuantity())).toList(), i.getNote(),
                cancelReason);
    }
}
