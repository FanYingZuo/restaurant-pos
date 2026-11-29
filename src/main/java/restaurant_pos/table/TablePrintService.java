package restaurant_pos.table;

import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.print.PrintEnums;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;
import restaurant_pos.shared.print.PrintJobService;
import restaurant_pos.shared.print.PrintJobService.PrintJobSummary;
import restaurant_pos.shared.time.BusinessDayService;

/**
 * table 模組的列印（S11，只新增、不改第一部分業務程式）：
 * <ul>
 *   <li>列印監聽器：用餐開始 → QR 單。交易<b>提交前</b>執行；丟例外時整筆開桌回滾（§4.7）。</li>
 *   <li>重印 QR：不產生新 token；用餐紀錄非使用中 → SESSION_NOT_OPEN。</li>
 * </ul>
 */
@Service
public class TablePrintService {

    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final TableSessionRepository sessions;
    private final DiningTableRepository tables;
    private final TableSessionService sessionService;
    private final PrintJobService printJobs;
    private final BusinessDayService time;

    public TablePrintService(TableSessionRepository sessions, DiningTableRepository tables,
            TableSessionService sessionService, PrintJobService printJobs, BusinessDayService time) {
        this.sessions = sessions;
        this.tables = tables;
        this.sessionService = sessionService;
        this.printJobs = printJobs;
        this.time = time;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onSessionStarted(SessionStartedEvent event) {
        TableSession s = sessions.findById(event.sessionId()).orElseThrow();
        printJobs.enqueue(PrintJobType.QR, PrintEnums.RECEIPT_PRINTER, content(s), s.getId());
    }

    @Transactional
    public PrintJobSummary reprintQr(long sessionId) {
        TableSession s = sessions.findById(sessionId).orElseThrow(() -> new ApiException(ErrorCode.SESSION_NOT_FOUND));
        if (!s.isOpen()) {
            throw new ApiException(ErrorCode.SESSION_NOT_OPEN);
        }
        return printJobs.enqueueReprint(PrintJobType.QR, PrintEnums.RECEIPT_PRINTER, content(s), s.getId());
    }

    private String content(TableSession s) {
        String tableNo = tables.findById(s.getTableId()).map(DiningTable::getTableNo).orElse("");
        return QrTicketFormatter.format(tableNo, TableDtos.billNoText(s.getBillNo()),
                time.inBusinessZone(s.getOpenedAt()).format(MINUTE), sessionService.qrUrl(s));
    }
}
