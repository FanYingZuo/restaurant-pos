package restaurant_pos.table;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import restaurant_pos.shared.audit.AuditEntry;
import restaurant_pos.shared.audit.AuditService;
import restaurant_pos.shared.config.PosProperties;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.setting.Setting;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.table.TableDtos.SessionSummary;

/**
 * 用餐紀錄（S4）：開桌、QR、修改人數與服務費、待重新結帳清單，以及供其他模組使用的生命週期方法。
 *
 * <p>開桌流程（§4.6、S4）：鎖桌位 → 檢查未使用 → 鎖並遞增當日流水 → 建立用餐紀錄（token、QR 到期＝開桌＋4 小時、
 * 服務費預設值）→ 桌位使用中 → 發佈「用餐開始」→ 回傳（**不含 token**）。同時開同一桌只有一個成功。
 * 交易內第一個動作就是鎖（REPEATABLE READ，§4.6）。
 */
@Service
public class TableSessionService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final DiningTableRepository tables;
    private final TableSessionRepository sessions;
    private final DailySequenceService sequences;
    private final BusinessDayService time;
    private final AppSettingService settings;
    private final AuditService audit;
    private final QrImageService qr;
    private final PosProperties properties;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public TableSessionService(DiningTableRepository tables, TableSessionRepository sessions,
            DailySequenceService sequences, BusinessDayService time, AppSettingService settings, AuditService audit,
            QrImageService qr, PosProperties properties, ApplicationEventPublisher events,
            TransactionTemplate tx) {
        this.tables = tables;
        this.sessions = sessions;
        this.sequences = sequences;
        this.time = time;
        this.settings = settings;
        this.audit = audit;
        this.qr = qr;
        this.properties = properties;
        this.events = events;
        this.tx = tx;
    }

    // ---- 開桌 ----

    public SessionSummary open(long tableId, Integer guestCount) {
        int guests = requireGuestCount(guestCount);
        return tx.execute(status -> {
            DiningTable table = tables.lockLiveById(tableId)
                    .orElseThrow(() -> new ApiException(ErrorCode.TABLE_NOT_FOUND));
            if (sessions.findOccupying(tableId).isPresent()) {
                throw new ApiException(ErrorCode.TABLE_OCCUPIED);
            }
            Instant now = time.now();
            LocalDate today = time.businessDateOf(now);
            int billNo = sequences.nextBillNo(today);
            int qrHours = settings.getPositiveInt(Setting.QR_VALIDITY_HOURS);
            TableSession session = sessions.saveAndFlush(new TableSession(tableId, today, billNo, guests,
                    newToken(), now.plus(Duration.ofHours(qrHours)),
                    settings.getBoolean(Setting.SERVICE_CHARGE_DEFAULT_ENABLED), now));
            events.publishEvent(new SessionStartedEvent(session.getId()));
            return SessionSummary.of(session, table.getTableNo(), now);
        });
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static int requireGuestCount(Integer count) {
        if (count == null || count < 1 || count > 99) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        return count;
    }

    // ---- 查詢 ----

    @Transactional(readOnly = true)
    public SessionSummary summary(long sessionId) {
        TableSession s = sessions.findById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        return toSummary(s, time.now());
    }

    @Transactional(readOnly = true)
    public List<SessionSummary> pendingRecheckout() {
        Instant now = time.now();
        return sessions.findPendingRecheckout().stream().map(s -> toSummary(s, now)).toList();
    }

    private SessionSummary toSummary(TableSession s, Instant now) {
        String tableNo = tables.findById(s.getTableId()).map(DiningTable::getTableNo).orElse("");
        return SessionSummary.of(s, tableNo, now);
    }

    /**
     * 批次取得用餐紀錄摘要（固定 2 次查詢）。供 checkout 模組的今日帳單取桌號與帳單號；
     * 已刪除桌位的桌號仍會回傳；不存在的編號不在結果中。
     */
    @Transactional(readOnly = true)
    public Map<Long, SessionSummary> summaries(Collection<Long> sessionIds) {
        Instant now = time.now();
        return withTableNos(sessionIds, (s, tableNo) -> SessionSummary.of(s, tableNo, now));
    }

    /** QR 圖片：網址＝公開基底網址（去結尾斜線）＋訂單路徑＋用餐紀錄編號＋「#t=」token。只有使用中可取得。 */
    @Transactional(readOnly = true)
    public byte[] qrImage(long sessionId) {
        TableSession s = sessions.findById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        if (!s.isOpen()) {
            throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
        }
        return qr.png(qrUrl(s));
    }

    /** 顧客點餐網址（含 token）。機密：只給 QR 圖片與 QR 列印單使用，不寫入日誌。 */
    String qrUrl(TableSession s) {
        String base = properties.baseUrl() == null ? "" : properties.baseUrl().trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/customer/order/" + s.getId() + "#t=" + s.getToken();
    }

    // ---- 修改人數與服務費 ----

    public SessionSummary updateGuestCount(long sessionId, Integer guestCount) {
        int guests = requireGuestCount(guestCount);
        return tx.execute(status -> {
            TableSession s = lockEditableEntity(sessionId);
            s.changeGuestCount(guests);
            sessions.saveAndFlush(s);
            return toSummary(s, time.now());
        });
    }

    /** 服務費開關：免 PIN；值有變才寫稽核（只記裝置）。 */
    public SessionSummary setServiceCharge(long sessionId, Boolean enabled) {
        if (enabled == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        return tx.execute(status -> {
            TableSession s = lockEditableEntity(sessionId);
            boolean before = s.isServiceChargeEnabled();
            s.changeServiceCharge(enabled);
            sessions.saveAndFlush(s);
            if (before != enabled) {
                audit.record(AuditEntry.of("SERVICE_CHARGE_CHANGED", "table_session", sessionId)
                        .withChange(before, enabled));
            }
            return toSummary(s, time.now());
        });
    }

    // ---- 換桌（卡 16.7，待決 #37） ----

    /**
     * 換到另一張空桌：免 PIN；寫稽核（只記裝置，前後桌號）；發佈用餐換桌。
     * 鎖順序（§4.6）：用餐紀錄 → 目標桌位。鎖到目標桌位之後才做一般查詢，才看得到別人剛提交的開桌或換桌；
     * 占桌欄位的唯一索引是最後防線（衝突轉 CONCURRENT_MODIFICATION）。
     */
    public SessionSummary move(long sessionId, Long tableId) {
        if (tableId == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        return tx.execute(status -> {
            TableSession s = lockEditableEntity(sessionId);
            if (tableId.equals(s.getTableId())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR);
            }
            DiningTable target = tables.lockLiveById(tableId)
                    .orElseThrow(() -> new ApiException(ErrorCode.TABLE_NOT_FOUND));
            if (sessions.findOccupying(tableId).isPresent()) {
                throw new ApiException(ErrorCode.TABLE_OCCUPIED);
            }
            String fromTableNo = tables.findById(s.getTableId()).map(DiningTable::getTableNo).orElse("");
            s.moveTo(tableId);
            sessions.saveAndFlush(s);
            audit.record(AuditEntry.of("SESSION_MOVED", "table_session", sessionId)
                    .withChange(fromTableNo, target.getTableNo()));
            events.publishEvent(new SessionMovedEvent(sessionId, fromTableNo));
            return SessionSummary.of(s, target.getTableNo(), time.now());
        });
    }

    /** 鎖定用餐紀錄並檢查「使用中且非結帳中、非待重新結帳」。 */
    private TableSession lockEditableEntity(long sessionId) {
        TableSession s = sessions.lockById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        requireEditable(s);
        return s;
    }

    private static void requireEditable(TableSession s) {
        if (!s.isOpen()) {
            throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
        }
        if (s.isPendingRecheckout()) {
            throw new ApiException(ErrorCode.SESSION_PENDING_RECHECKOUT);
        }
        if (s.isCheckoutInProgress()) {
            throw new ApiException(ErrorCode.CHECKOUT_IN_PROGRESS);
        }
    }

    /** 廚房清單需要的用餐紀錄資訊（桌號、狀態、營業日）。 */
    public record KitchenSessionView(String tableNo, SessionStatus status, LocalDate businessDate) {
    }

    /**
     * 廚房清單會列出的用餐紀錄編號：使用中，或該營業日已結束（先付後吃）。一次查詢。
     * 供 order 模組在 SQL 裡先篩掉前幾個營業日留下的品項。
     */
    @Transactional(readOnly = true)
    public List<Long> kitchenSessionIds(LocalDate businessDate) {
        return sessions.findKitchenSessionIds(businessDate);
    }

    /**
     * 批次取得廚房清單需要的用餐紀錄資訊（固定 2 次查詢）。
     * 供 order 模組組合廚房清單；已刪除桌位的桌號仍會回傳。
     */
    @Transactional(readOnly = true)
    public Map<Long, KitchenSessionView> kitchenViews(Collection<Long> sessionIds) {
        return withTableNos(sessionIds,
                (s, tableNo) -> new KitchenSessionView(tableNo, s.getStatus(), s.getBusinessDate()));
    }

    /**
     * 批次讀用餐紀錄與它們的桌號（固定 2 次查詢，不在迴圈內逐筆查詢），再由 toView 組成每一筆。
     * 已刪除桌位的桌號仍會回傳；不存在的編號不在結果中。
     */
    private <T> Map<Long, T> withTableNos(Collection<Long> sessionIds, BiFunction<TableSession, String, T> toView) {
        Map<Long, T> result = new HashMap<>();
        if (sessionIds.isEmpty()) {
            return result;
        }
        List<TableSession> found = sessions.findAllById(sessionIds);
        Map<Long, String> tableNos = new HashMap<>();
        tables.findAllById(found.stream().map(TableSession::getTableId).distinct().toList())
                .forEach(t -> tableNos.put(t.getId(), t.getTableNo()));
        for (TableSession s : found) {
            result.put(s.getId(), toView.apply(s, tableNos.getOrDefault(s.getTableId(), "")));
        }
        return result;
    }

    // ---- 顧客 token 驗證（S8 卡 8.1，供 customer、order 模組使用） ----

    /** token 為 32 位元組的網址安全 base64（無補位）＝ 43 字元。 */
    private static final int TOKEN_LENGTH = 43;

    /**
     * 驗證顧客 token。缺 token 或長度不符、用餐紀錄不存在、token 不符，一律回<b>完全相同</b>的
     * SESSION_TOKEN_INVALID；常數時間比對；驗證本身不檢查狀態與過期。
     */
    @Transactional(readOnly = true)
    public SessionView verifyCustomerToken(long sessionId, String token) {
        return SessionView.of(checkToken(sessions.findById(sessionId), token));
    }

    /** 鎖定用餐紀錄並重新比對顧客 token（顧客送單用）。錯誤同 {@link #verifyCustomerToken}。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public SessionView lockAndVerifyCustomerToken(long sessionId, String token) {
        return SessionView.of(checkToken(sessions.lockById(sessionId), token));
    }

    private static TableSession checkToken(java.util.Optional<TableSession> found, String token) {
        boolean formatOk = token != null && token.length() == TOKEN_LENGTH;
        // 不存在時也與一個固定長度字串比對，讓兩種情況花費相近的時間
        String expected = found.map(TableSession::getToken).orElse("x".repeat(TOKEN_LENGTH));
        String given = formatOk ? token : "y".repeat(TOKEN_LENGTH);
        boolean equal = java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                given.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!formatOk || found.isEmpty() || !equal) {
            throw new ApiException(ErrorCode.SESSION_TOKEN_INVALID);
        }
        return found.get();
    }

    // ---- 供其他模組使用（呼叫者必須已在交易中；以下方法都要求既有交易） ----

    /** 依編號查詢並鎖定用餐紀錄。不存在回 SESSION_NOT_FOUND。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public SessionView lockById(long sessionId) {
        return SessionView.of(sessions.lockById(sessionId)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND)));
    }

    /** 鎖定並要求可編輯：依序檢查使用中、非待重新結帳、非結帳中。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public SessionView lockEditable(long sessionId) {
        return SessionView.of(lockEditableEntity(sessionId));
    }

    /** 結束用餐（結帳完成）：釋放桌位。呼叫者先持有該用餐紀錄的鎖。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void close(long sessionId) {
        TableSession s = requireOpenForLifecycle(sessionId);
        s.close(time.now());
        sessions.saveAndFlush(s);
    }

    /** 取消用餐（取消開桌、結束不收費）：釋放桌位、帳單號不回收，並發佈「用餐取消」。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancel(long sessionId) {
        TableSession s = requireOpenForLifecycle(sessionId);
        s.cancel(time.now());
        sessions.saveAndFlush(s);
        events.publishEvent(new SessionCancelledEvent(sessionId));
    }

    /**
     * 重開（作廢結帳後）：原桌空著 → 占桌重開；原桌已被使用或已刪除 → 不占桌重開並標記「待重新結帳」。
     * 鎖順序：用餐紀錄（呼叫者已鎖）→ 桌位。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SessionView reopen(long sessionId) {
        TableSession s = sessions.findById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        if (s.getStatus() != SessionStatus.CLOSED) {
            throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
        }
        boolean tableFree = tables.lockLiveById(s.getTableId()).isPresent()
                && sessions.findOccupying(s.getTableId()).isEmpty();
        if (tableFree) {
            s.reopenOccupying();
        } else {
            s.reopenWithoutTable();
        }
        return SessionView.of(sessions.saveAndFlush(s));
    }

    /** 結帳旗標：開始結帳時為真，放棄或完成時為假。結帳中訂單、人數、服務費都被鎖住。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void setCheckoutInProgress(long sessionId, boolean inProgress) {
        TableSession s = sessions.findById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        s.setCheckoutInProgress(inProgress);
        sessions.saveAndFlush(s);
    }

    private TableSession requireOpenForLifecycle(long sessionId) {
        TableSession s = sessions.findById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        if (!s.isOpen()) {
            throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
        }
        return s;
    }
}
