package restaurant_pos.report;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.report.ReportDtos.DayCloseRecord;
import restaurant_pos.report.ReportDtos.DayCloseRequest;
import restaurant_pos.report.ReportDtos.DayCloseView;
import restaurant_pos.report.ReportDtos.RevenueReport;
import restaurant_pos.report.ReportDtos.TodayOverview;
import restaurant_pos.report.ReportDtos.WorkHoursReport;
import restaurant_pos.report.ReportRules.GroupBy;

/** 報表 API（合約 tag report）。 */
@RestController
@RequestMapping("/api/pos/reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping("/revenue")
    public RevenueReport revenue(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return service.revenue(from, to);
    }

    @GetMapping("/today")
    public TodayOverview today() {
        return service.today();
    }

    @GetMapping("/day-close/preview")
    public DayCloseView preview(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate date,
            @RequestParam Long reserveFund, @RequestParam Long countedCash) {
        return service.preview(date, reserveFund, countedCash);
    }

    @PostMapping("/day-close")
    @ResponseStatus(HttpStatus.CREATED)
    public DayCloseRecord save(@RequestBody DayCloseRequest body) {
        return service.save(body.date(), body.reserveFund(), body.countedCash(), body.pin());
    }

    @GetMapping("/work-hours")
    public WorkHoursReport workHours(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) GroupBy groupBy, @RequestParam(required = false) Long employeeId) {
        return service.workHours(from, to, groupBy, employeeId);
    }
}
