package restaurant_pos.checkout;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.shared.print.PrintEnums;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;
import restaurant_pos.shared.print.PrintJobService;
import restaurant_pos.shared.print.PrintJobService.PrintJobSummary;

/**
 * checkout 模組的列印（S11，只新增、不改第一部分業務程式）：
 * <ul>
 *   <li>列印監聽器：結帳完成 → 收據（S7 收據純函式的文字）。交易提交前執行，丟例外整筆回滾。</li>
 *   <li>重印收據：以收據純函式重新產生內容並建立新工作。</li>
 * </ul>
 */
@Service
public class CheckoutPrintService {

    private final CheckoutService checkouts;
    private final PrintJobService printJobs;

    public CheckoutPrintService(CheckoutService checkouts, PrintJobService printJobs) {
        this.checkouts = checkouts;
        this.printJobs = printJobs;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onCompleted(CheckoutCompletedEvent e) {
        printJobs.enqueue(PrintJobType.RECEIPT, PrintEnums.RECEIPT_PRINTER, checkouts.receipt(e.checkoutId()).text(),
                e.checkoutId());
    }

    @Transactional
    public PrintJobSummary reprintReceipt(long checkoutId) {
        String text = checkouts.receipt(checkoutId).text(); // 不存在回 CHECKOUT_NOT_FOUND
        return printJobs.enqueueReprint(PrintJobType.RECEIPT, PrintEnums.RECEIPT_PRINTER, text, checkoutId);
    }

    /** 重印收據 API（合約 reprintReceipt）。 */
    @RestController
    static class Controller {

        private final CheckoutPrintService service;

        Controller(CheckoutPrintService service) {
            this.service = service;
        }

        @PostMapping("/api/pos/checkouts/{checkoutId}/reprint-receipt")
        @ResponseStatus(HttpStatus.CREATED)
        public PrintJobSummary reprint(@PathVariable long checkoutId) {
            return service.reprintReceipt(checkoutId);
        }
    }
}
