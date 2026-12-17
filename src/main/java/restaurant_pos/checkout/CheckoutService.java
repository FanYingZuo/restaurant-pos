package restaurant_pos.checkout;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import restaurant_pos.checkout.CheckoutDtos.ChargeView;
import restaurant_pos.checkout.CheckoutDtos.CheckoutLineView;
import restaurant_pos.checkout.CheckoutDtos.CheckoutListView;
import restaurant_pos.checkout.CheckoutDtos.CheckoutSummaryView;
import restaurant_pos.checkout.CheckoutDtos.CheckoutView;
import restaurant_pos.checkout.CheckoutDtos.PaymentView;
import restaurant_pos.checkout.CheckoutDtos.ReceiptLineView;
import restaurant_pos.checkout.CheckoutDtos.ReceiptPaymentView;
import restaurant_pos.checkout.CheckoutDtos.ReceiptView;
import restaurant_pos.checkout.CheckoutDtos.StartResult;
import restaurant_pos.order.ItemStatus;
import restaurant_pos.order.OrderDtos.ItemModifierView;
import restaurant_pos.order.OrderDtos.OrderItemView;
import restaurant_pos.order.OrderDtos.OrderView;
import restaurant_pos.order.OrderDtos.SessionDetail;
import restaurant_pos.order.SessionDetailService;
import restaurant_pos.shared.audit.AuditEntry;
import restaurant_pos.shared.audit.AuditService;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.security.PinVerifier;
import restaurant_pos.shared.security.VerifiedEmployee;
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.setting.Setting;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.table.SessionStatus;
import restaurant_pos.table.SessionView;
import restaurant_pos.table.TableDtos.SessionSummary;
import restaurant_pos.table.TableSessionService;

/**
 * 結帳與付款（S7）：開始結帳、付款、退回付款、放棄結帳、作廢、結束不收費、收據預覽。
 *
 * <p>鎖順序（§4.6）：用餐紀錄 → 桌位 → … → 帳單 → 付款。每個寫入流程交易內第一個動作都是鎖用餐紀錄
 * （REPEATABLE READ：鎖之後才讀，讀到最新資料）；需要先查才知道用餐紀錄編號的，先在交易外做不鎖查詢。
 * 用餐紀錄鎖讓同一用餐紀錄的帳單與付款操作完全序列化（同時付足額只一筆完成、不超收）。
 */
@Service
public class CheckoutService {

    private static final Pattern PAYMENT_KEY = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final DateTimeFormatter RECEIPT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final CheckoutRepository checkouts;
    private final CheckoutLineRepository lines;
    private final CheckoutChargeRepository charges;
    private final PaymentRepository payments;
    private final PaymentMethodRepository methods;
    private final PaymentProcessorRegistry processors;
    private final TableSessionService sessions;
    private final SessionDetailService details;
    private final PinVerifier pins;
    private final AuditService audit;
    private final AppSettingService settings;
    private final BusinessDayService time;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public CheckoutService(CheckoutRepository checkouts, CheckoutLineRepository lines,
            CheckoutChargeRepository charges, PaymentRepository payments, PaymentMethodRepository methods,
            PaymentProcessorRegistry processors, TableSessionService sessions, SessionDetailService details,
            PinVerifier pins, AuditService audit, AppSettingService settings, BusinessDayService time,
            ApplicationEventPublisher events, TransactionTemplate tx) {
        this.checkouts = checkouts;
        this.lines = lines;
        this.charges = charges;
        this.payments = payments;
        this.methods = methods;
        this.processors = processors;
        this.sessions = sessions;
        this.details = details;
        this.pins = pins;
        this.audit = audit;
        this.settings = settings;
        this.time = time;
        this.events = events;
        this.tx = tx;
    }

    // ---- 7.3 開始結帳 ----

    /**
     * 鎖用餐紀錄 → 已有結帳中帳單就直接回傳 → 使用中 → 草稿有品項拒絕 → 沒有可結帳品項拒絕 →
     * 建立帳單（含未完成品項）、計算服務費 → 結帳旗標為真。待重新結帳的用餐紀錄可正常開始結帳。
     */
    public StartResult start(long sessionId) {
        return tx.execute(status -> {
            SessionView session = sessions.lockById(sessionId);
            Optional<Checkout> active = checkouts.findActive(sessionId).filter(Checkout::isInProgress);
            if (active.isPresent()) {
                return new StartResult(view(active.get()), false);
            }
            if (session.status() != SessionStatus.OPEN) {
                throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
            }
            SessionDetail detail = details.detail(sessionId);
            if (detail.draft() != null && !detail.draft().items().isEmpty()) {
                throw new ApiException(ErrorCode.UNSENT_ITEMS_EXIST);
            }
            List<OrderItemView> billable = new ArrayList<>();
            for (OrderView o : detail.orders()) {
                for (OrderItemView i : o.items()) {
                    if (i.status() != ItemStatus.CANCELLED) {
                        billable.add(i);
                    }
                }
            }
            if (billable.isEmpty()) {
                throw new ApiException(ErrorCode.NOTHING_TO_CHECKOUT);
            }
            billable.sort((a, b) -> Long.compare(a.id(), b.id()));

            BigDecimal rate = session.serviceChargeEnabled() ? settings.getRate(Setting.SERVICE_CHARGE_RATE)
                    : BigDecimal.ZERO;
            BillAmounts.Totals totals = BillAmounts.totals(billable.stream().map(OrderItemView::lineTotal).toList(), rate);
            Instant now = time.now();
            Checkout checkout = checkouts.saveAndFlush(new Checkout(sessionId, time.businessDateOf(now),
                    totals.subtotal(), totals.discount(), totals.total(), now));
            for (OrderItemView i : billable) {
                lines.save(new CheckoutLine(checkout.getId(), i.id(), i.name(), i.quantity(), i.unitPrice(),
                        i.lineTotal()));
            }
            if (session.serviceChargeEnabled()) {
                charges.save(new CheckoutCharge(checkout.getId(), settings.getString(Setting.SERVICE_CHARGE_NAME),
                        rate, totals.serviceCharge()));
            }
            lines.flush();
            sessions.setCheckoutInProgress(sessionId, true);
            return new StartResult(view(checkout), true);
        });
    }

    // ---- 7.4 付款 ----

    /** 付款結果：{@code failed} 為真時交易已提交，由呼叫端回 PAYMENT_FAILED。 */
    private record PayOutcome(CheckoutView view, boolean failed) {
    }

    /**
     * 冪等（付款鍵）→ 帳單結帳中 → 付款方式啟用且有處理器 → 實收 > 0 且為整數 → 先建待處理付款 →
     * 伺服器計算未付並呼叫處理器 → 失敗：標失敗、交易仍提交、回 PAYMENT_FAILED → 成功：記入帳與找零；
     * 已付 ≥ 總額就完成帳單、結束用餐紀錄、發佈結帳完成。
     */
    public CheckoutView pay(long checkoutId, String paymentKey, String methodCode, BigDecimal receivedAmount) {
        if (paymentKey == null || !PAYMENT_KEY.matcher(paymentKey).matches() || methodCode == null
                || methodCode.isBlank() || methodCode.length() > 32 || receivedAmount == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        String code = methodCode.trim();
        long sessionId = peekSessionId(checkoutId);
        PayOutcome outcome = tx.execute(status -> {
            sessions.lockById(sessionId);
            Checkout checkout = reload(checkoutId);
            Optional<Payment> existing = payments.findByCheckoutIdAndPaymentKey(checkoutId, paymentKey);
            if (existing.isPresent()) {
                Payment p = existing.get();
                if (p.getMethodCode().equals(code) && isSameAmount(p.getReceivedAmount(), receivedAmount)) {
                    return new PayOutcome(view(checkout), false);
                }
                throw new ApiException(ErrorCode.PAYMENT_IDEMPOTENCY_CONFLICT);
            }
            if (!checkout.isInProgress()) {
                throw new ApiException(ErrorCode.CHECKOUT_NOT_IN_PROGRESS);
            }
            PaymentProcessor processor = processors.requireUsable(code);
            long received = requirePositiveWhole(receivedAmount);

            Instant now = time.now();
            Payment payment = payments.saveAndFlush(new Payment(checkoutId, paymentKey, code, received, now));
            long unpaid = BillAmounts.unpaid(checkout.getTotal(), paidOf(checkoutId));
            PaymentProcessor.PaymentOutcome result = processor.pay(payment.getId(), unpaid, received);
            if (!result.success()) {
                payment.fail(now);
                payments.saveAndFlush(payment);
                return new PayOutcome(null, true);
            }
            payment.succeed(result.credited(), result.change());
            payments.saveAndFlush(payment);
            if (paidOf(checkoutId) >= checkout.getTotal()) {
                checkout.complete(now);
                checkouts.saveAndFlush(checkout);
                sessions.close(sessionId);
                events.publishEvent(new CheckoutCompletedEvent(checkoutId, sessionId));
            }
            return new PayOutcome(view(checkout), false);
        });
        if (outcome.failed()) {
            throw new ApiException(ErrorCode.PAYMENT_FAILED);
        }
        return outcome.view();
    }

    private static boolean isSameAmount(long stored, BigDecimal requested) {
        return requested.compareTo(BigDecimal.valueOf(stored)) == 0;
    }

    private static long requirePositiveWhole(BigDecimal amount) {
        if (amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 0) {
            throw new ApiException(ErrorCode.PAYMENT_AMOUNT_INVALID);
        }
        try {
            return amount.longValueExact();
        } catch (ArithmeticException e) {
            throw new ApiException(ErrorCode.PAYMENT_AMOUNT_INVALID);
        }
    }

    // ---- 7.5 退回付款（PIN） ----

    /** 帳單結帳中、付款成功 → 驗 PIN 與理由 → 處理器作廢（失敗整筆回滾）→ 付款已退回、扣回已付與找零 → 稽核。 */
    public CheckoutView refund(long checkoutId, long paymentId, String pin, String reason) {
        String cleanReason = checkPinAndReason(pin, reason);
        long sessionId = peekSessionId(checkoutId);
        return tx.execute(status -> {
            sessions.lockById(sessionId);
            Checkout checkout = reload(checkoutId);
            if (!checkout.isInProgress()) {
                throw new ApiException(ErrorCode.CHECKOUT_NOT_IN_PROGRESS);
            }
            Payment payment = payments.findById(paymentId).filter(p -> p.getCheckoutId().equals(checkoutId))
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
            if (!payment.isSuccess()) {
                throw new ApiException(ErrorCode.PAYMENT_NOT_REFUNDABLE);
            }
            VerifiedEmployee who = pins.verify(pin);
            voidWithProcessor(payment);
            payment.refund(time.now(), cleanReason, who.id());
            payments.saveAndFlush(payment);
            audit.record(AuditEntry.of("PAYMENT_REFUNDED", "payment", paymentId)
                    .withChange(PaymentStatus.SUCCESS, PaymentStatus.REFUNDED).byEmployee(who.id())
                    .withReason(cleanReason));
            return view(checkout);
        });
    }

    /** 呼叫處理器作廢；處理器不存在或回失敗 → VOID_FAILED（丟例外，整筆回滾）。不檢查付款方式是否仍啟用。 */
    private void voidWithProcessor(Payment payment) {
        PaymentProcessor processor = processors.find(payment.getMethodCode())
                .orElseThrow(() -> new ApiException(ErrorCode.VOID_FAILED));
        if (!processor.voidPayment(payment.getId())) {
            throw new ApiException(ErrorCode.VOID_FAILED);
        }
    }

    // ---- 7.6 放棄結帳 ----

    /** 還有成功付款就拒絕（先退回）；帳單標已放棄、紀錄全部保留、清除結帳旗標、寫稽核。不需 PIN。 */
    public CheckoutView abandon(long checkoutId) {
        long sessionId = peekSessionId(checkoutId);
        return tx.execute(status -> {
            sessions.lockById(sessionId);
            Checkout checkout = reload(checkoutId);
            if (!checkout.isInProgress()) {
                throw new ApiException(ErrorCode.CHECKOUT_NOT_IN_PROGRESS);
            }
            if (payments.findByCheckoutIdOrderByIdAsc(checkoutId).stream().anyMatch(Payment::isSuccess)) {
                throw new ApiException(ErrorCode.CHECKOUT_HAS_PAYMENTS);
            }
            checkout.abandon(time.now());
            checkouts.saveAndFlush(checkout);
            sessions.setCheckoutInProgress(sessionId, false);
            audit.record(AuditEntry.of("CHECKOUT_ABANDONED", "checkout", checkoutId)
                    .withChange(CheckoutStatus.IN_PROGRESS, CheckoutStatus.ABANDONED));
            return view(checkout);
        });
    }

    // ---- 7.7 作廢（PIN） ----

    /**
     * 必須已完成且為今天營業日 → 驗 PIN 與理由 → 用餐紀錄重開（S4 兩種重開；鎖順序用餐紀錄 → 桌位）→
     * 每筆成功付款呼叫作廢（任一失敗整筆回滾）→ 帳單與付款已作廢 → 發佈結帳作廢。
     */
    public CheckoutView voidCheckout(long checkoutId, String pin, String reason) {
        String cleanReason = checkPinAndReason(pin, reason);
        long sessionId = peekSessionId(checkoutId);
        return tx.execute(status -> {
            sessions.lockById(sessionId);
            Checkout checkout = reload(checkoutId);
            ErrorCode blocker = voidBlocker(checkout, time::today);
            if (blocker != null) {
                throw new ApiException(blocker);
            }
            VerifiedEmployee who = pins.verify(pin);
            sessions.reopen(sessionId);
            Instant now = time.now();
            for (Payment p : payments.findByCheckoutIdOrderByIdAsc(checkoutId)) {
                if (p.isSuccess()) {
                    voidWithProcessor(p);
                    p.voidOut(now);
                    payments.save(p);
                }
            }
            payments.flush();
            checkout.voidOut(now, cleanReason, who.id());
            checkouts.saveAndFlush(checkout);
            events.publishEvent(new CheckoutVoidedEvent(checkoutId, sessionId));
            return view(checkout);
        });
    }

    // ---- 7.8 結束不收費（PIN） ----

    /**
     * 只用於待重新結帳、且沒有結帳中帳單的用餐紀錄；PIN＋理由＋稽核，狀態改為已取消。
     * 不是待重新結帳 → SESSION_NOT_OPEN；有結帳中帳單 → CHECKOUT_IN_PROGRESS。狀態檢查之後才驗 PIN。
     */
    public SessionSummary closeWithoutPayment(long sessionId, String pin, String reason) {
        String cleanReason = checkPinAndReason(pin, reason);
        return tx.execute(status -> {
            SessionView session = sessions.lockById(sessionId);
            if (session.status() != SessionStatus.OPEN || !session.pendingRecheckout()) {
                throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
            }
            if (checkouts.findActive(sessionId).filter(Checkout::isInProgress).isPresent()) {
                throw new ApiException(ErrorCode.CHECKOUT_IN_PROGRESS);
            }
            VerifiedEmployee who = pins.verify(pin);
            sessions.cancel(sessionId);
            audit.record(AuditEntry.of("SESSION_CLOSED_WITHOUT_PAYMENT", "table_session", sessionId)
                    .withChange(SessionStatus.OPEN, SessionStatus.CANCELLED).byEmployee(who.id())
                    .withReason(cleanReason));
            return sessions.summary(sessionId);
        });
    }

    // ---- 7.9 收據預覽 ----

    /** 任何狀態都可預覽；未完成時省略付款區塊（payments、change 為 null）。 */
    @Transactional(readOnly = true)
    public ReceiptView receipt(long checkoutId) {
        Checkout checkout = checkouts.findById(checkoutId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHECKOUT_NOT_FOUND));
        SessionDetail detail = details.detail(checkout.getSessionId());
        Map<Long, OrderItemView> items = itemsById(detail);

        List<ReceiptFormatter.Line> fmtLines = new ArrayList<>();
        List<ReceiptLineView> lineViews = new ArrayList<>();
        for (CheckoutLine l : lines.findByCheckoutIdOrderByIdAsc(checkoutId)) {
            OrderItemView item = items.get(l.getOrderItemId());
            List<ReceiptFormatter.Modifier> mods = item == null ? List.of()
                    : item.modifiers().stream()
                            .map(m -> new ReceiptFormatter.Modifier(m.name(), m.quantity(), m.priceDelta())).toList();
            fmtLines.add(new ReceiptFormatter.Line(l.getName(), l.getQuantity(), l.getUnitPrice(), l.getLineTotal(), mods));
            lineViews.add(new ReceiptLineView(l.getName(), l.getQuantity(), l.getUnitPrice(), l.getLineTotal(),
                    mods.stream().map(ReceiptFormatter::modifierText).toList()));
        }
        List<CheckoutCharge> chargeRows = charges.findByCheckoutIdOrderByIdAsc(checkoutId);
        List<ReceiptFormatter.Charge> fmtCharges = chargeRows.stream()
                .map(c -> new ReceiptFormatter.Charge(c.getName(), c.getRate(), c.getAmount())).toList();

        boolean completed = checkout.getStatus() == CheckoutStatus.COMPLETED;
        List<ReceiptFormatter.PaymentRow> fmtPayments = null;
        Long change = null;
        String completedText = null;
        if (completed) {
            Map<String, String> methodNames = new HashMap<>();
            methods.findAll().forEach(m -> methodNames.put(m.getCode(), m.getName()));
            List<Payment> success = payments.findByCheckoutIdOrderByIdAsc(checkoutId).stream()
                    .filter(Payment::isSuccess).toList();
            fmtPayments = success.stream().map(p -> new ReceiptFormatter.PaymentRow(
                    methodNames.getOrDefault(p.getMethodCode(), p.getMethodCode()), p.getReceivedAmount(),
                    p.getAppliedAmount())).toList();
            change = success.stream().mapToLong(Payment::getChangeAmount).sum();
            completedText = time.inBusinessZone(checkout.getCompletedAt()).format(RECEIPT_TIME);
        }
        String storeName = settings.getString(Setting.STORE_NAME);
        String tableNo = detail.session().tableNo();
        String billNo = detail.session().billNo();
        String text = ReceiptFormatter.text(new ReceiptFormatter.Data(storeName, tableNo, billNo, completedText,
                fmtLines, checkout.getSubtotal(), fmtCharges, checkout.getTotal(), fmtPayments, change));
        List<ReceiptPaymentView> paymentViews = fmtPayments == null ? null
                : fmtPayments.stream()
                        .map(p -> new ReceiptPaymentView(p.methodName(), p.receivedAmount(), p.appliedAmount()))
                        .toList();
        return new ReceiptView(storeName, tableNo, billNo, checkout.getStatus(), checkout.getCompletedAt(),
                lineViews, checkout.getSubtotal(), chargeRows.stream().map(ChargeView::of).toList(),
                checkout.getTotal(), paymentViews, change, text);
    }

    // ---- 13.12 今日帳單（待決 #25 選 A） ----

    /**
     * 指定營業日（null 為今天）的所有帳單，四種狀態都列出、依編號遞增；桌號與帳單號由 table 模組批次取得。
     * 查詢次數固定，不隨帳單數增加。{@code voidable} 與作廢 API 共用 {@link #voidBlocker} 的規則。
     */
    @Transactional(readOnly = true)
    public CheckoutListView list(LocalDate businessDate) {
        LocalDate today = time.today();
        LocalDate date = businessDate == null ? today : businessDate;
        List<Checkout> found = checkouts.findByBusinessDateOrderByIdAsc(date);
        Map<Long, SessionSummary> summaries = sessions.summaries(
                found.stream().map(Checkout::getSessionId).distinct().toList());
        List<CheckoutSummaryView> rows = found.stream().map(c -> {
            SessionSummary s = summaries.get(c.getSessionId());
            return new CheckoutSummaryView(c.getId(), c.getSessionId(), s == null ? "" : s.tableNo(),
                    s == null ? "" : s.billNo(), c.getStatus(), c.getTotal(), c.getCreatedAt(), c.getCompletedAt(),
                    voidBlocker(c, () -> today) == null);
        }).toList();
        return new CheckoutListView(date, rows);
    }

    // ---- 共用 ----

    /**
     * 作廢的前提：已完成，且是今天營業日。可以作廢回 null，否則回擋下來的錯誤碼。
     * 作廢 API 與今日帳單的 {@code voidable} 共用這一條規則；today 只在狀態符合時才取（取營業日要讀設定）。
     */
    private static ErrorCode voidBlocker(Checkout checkout, Supplier<LocalDate> today) {
        if (checkout.getStatus() != CheckoutStatus.COMPLETED) {
            return ErrorCode.CHECKOUT_NOT_VOIDABLE;
        }
        return checkout.getBusinessDate().equals(today.get()) ? null : ErrorCode.CHECKOUT_VOID_NOT_SAME_DAY;
    }

    /** 交易外的不鎖查詢：取得帳單所屬用餐紀錄編號（不變的欄位）。不存在回 CHECKOUT_NOT_FOUND。 */
    private long peekSessionId(long checkoutId) {
        return checkouts.findById(checkoutId).map(Checkout::getSessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHECKOUT_NOT_FOUND));
    }

    /** 鎖住用餐紀錄之後重新載入帳單。 */
    private Checkout reload(long checkoutId) {
        return checkouts.findById(checkoutId).orElseThrow(() -> new ApiException(ErrorCode.CHECKOUT_NOT_FOUND));
    }

    private long paidOf(long checkoutId) {
        return payments.findByCheckoutIdOrderByIdAsc(checkoutId).stream().filter(Payment::isSuccess)
                .mapToLong(Payment::getAppliedAmount).sum();
    }

    private static Map<Long, OrderItemView> itemsById(SessionDetail detail) {
        Map<Long, OrderItemView> map = new HashMap<>();
        for (OrderView o : detail.orders()) {
            for (OrderItemView i : o.items()) {
                map.put(i.id(), i);
            }
        }
        return map;
    }

    /** 帳單回應：明細的名稱、數量、金額取自帳單快照；品項狀態與選項取自目前的訂單品項。 */
    private CheckoutView view(Checkout c) {
        SessionDetail detail = details.detail(c.getSessionId());
        Map<Long, OrderItemView> items = itemsById(detail);
        List<CheckoutLineView> lineViews = lines.findByCheckoutIdOrderByIdAsc(c.getId()).stream().map(l -> {
            OrderItemView item = items.get(l.getOrderItemId());
            List<ItemModifierView> mods = item == null ? List.of() : item.modifiers();
            ItemStatus itemStatus = item == null ? null : item.status();
            return new CheckoutLineView(l.getOrderItemId(), l.getName(), l.getQuantity(), l.getUnitPrice(),
                    l.getLineTotal(), itemStatus, mods);
        }).toList();
        List<Payment> all = payments.findByCheckoutIdOrderByIdAsc(c.getId());
        long paid = all.stream().filter(Payment::isSuccess).mapToLong(Payment::getAppliedAmount).sum();
        long change = all.stream().filter(Payment::isSuccess).mapToLong(Payment::getChangeAmount).sum();
        long unpaid = BillAmounts.unpaid(c.getTotal(), paid);
        return new CheckoutView(c.getId(), c.getSessionId(), detail.session().billNo(), c.getStatus(), lineViews,
                c.getSubtotal(), charges.findByCheckoutIdOrderByIdAsc(c.getId()).stream().map(ChargeView::of).toList(),
                c.getDiscount(), c.getTotal(), paid, change, unpaid, BillAmounts.quickAmounts(unpaid),
                all.stream().map(PaymentView::of).toList(), c.getCreatedAt(), c.getCompletedAt());
    }

    private static String checkPinAndReason(String pin, String reason) {
        if (!PinVerifier.isValidFormat(pin)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty() || trimmed.length() > 255) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        return trimmed;
    }
}
