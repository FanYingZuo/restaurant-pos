package restaurant_pos.shared.print;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.shared.print.PrintJobService.PrintJobSummary;

/** 列印問題清單與重印（合約 tag print）。回應一律不含列印內容。 */
@RestController
@RequestMapping("/api/pos/print")
public class PrintController {

    private final PrintJobService service;

    public PrintController(PrintJobService service) {
        this.service = service;
    }

    @GetMapping("/problems")
    public List<PrintJobSummary> problems() {
        return service.problems();
    }

    @PostMapping("/jobs/{jobId}/reprint")
    @ResponseStatus(HttpStatus.CREATED)
    public PrintJobSummary reprint(@PathVariable long jobId) {
        return service.reprint(jobId);
    }
}
