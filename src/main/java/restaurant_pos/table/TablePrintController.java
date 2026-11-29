package restaurant_pos.table;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.shared.print.PrintJobService.PrintJobSummary;

/** 重印 QR 單（合約 reprintQr）。 */
@RestController
public class TablePrintController {

    private final TablePrintService service;

    public TablePrintController(TablePrintService service) {
        this.service = service;
    }

    @PostMapping("/api/pos/sessions/{sessionId}/reprint-qr")
    @ResponseStatus(HttpStatus.CREATED)
    public PrintJobSummary reprintQr(@PathVariable long sessionId) {
        return service.reprintQr(sessionId);
    }
}
