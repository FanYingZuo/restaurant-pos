package restaurant_pos.shared.print;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.print.PrintEnums.PrintJobSource;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;
import restaurant_pos.shared.time.BusinessDayService;

/**
 * 列印工作的建立與查詢（S11）。列印監聽器在業務交易提交前呼叫 {@link #enqueue}（MANDATORY：與業務同一交易，
 * 監聽器丟例外時整筆回滾）。列印問題清單<b>不回傳內容</b>。
 */
@Service
public class PrintJobService {

    /** 等待超過這麼久仍未列印就列入列印問題。 */
    static final Duration PROBLEM_AFTER = Duration.ofSeconds(30);

    private final PrintJobRepository jobs;
    private final BusinessDayService time;

    public PrintJobService(PrintJobRepository jobs, BusinessDayService time) {
        this.jobs = jobs;
        this.time = time;
    }

    /** 不含內容的列印工作摘要（合約 PrintJobSummary）。 */
    public record PrintJobSummary(long id, PrintJobType type, String target, PrintEnums.PrintJobStatus status,
            int attempts, Instant nextAttemptAt, String lastError, PrintJobSource source, Long relatedId,
            Instant createdAt, Instant printedAt) {
        static PrintJobSummary of(PrintJob j) {
            return new PrintJobSummary(j.getId(), j.getType(), j.getTarget(), j.getStatus(), j.getAttempts(),
                    j.getNextAttemptAt(), j.getLastError(), j.getSource(), j.getRelatedId(), j.getCreatedAt(),
                    j.getPrintedAt());
        }
    }

    /** 建立一筆待列印工作（業務事件）。必須在業務交易中呼叫。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public PrintJobSummary enqueue(PrintJobType type, String target, String content, Long relatedId) {
        return PrintJobSummary.of(jobs.saveAndFlush(new PrintJob(type, target, content, PrintJobSource.EVENT,
                relatedId, time.now())));
    }

    /** 手動重印時以新內容建立工作（例如重印 QR、重印收據）。 */
    @Transactional
    public PrintJobSummary enqueueReprint(PrintJobType type, String target, String content, Long relatedId) {
        return PrintJobSummary.of(jobs.saveAndFlush(new PrintJob(type, target, content, PrintJobSource.REPRINT,
                relatedId, time.now())));
    }

    /** 重印：建立一筆新工作（原工作保留），內容與原工作完全相同。 */
    @Transactional
    public PrintJobSummary reprint(long jobId) {
        PrintJob original = jobs.findById(jobId).orElseThrow(() -> new ApiException(ErrorCode.PRINT_JOB_NOT_FOUND));
        return enqueueReprint(original.getType(), original.getTarget(), original.getContent(), original.getRelatedId());
    }

    /** 列印問題：失敗，以及等待超過 30 秒仍未列印的工作。 */
    @Transactional(readOnly = true)
    public List<PrintJobSummary> problems() {
        return jobs.findProblems(time.now().minus(PROBLEM_AFTER)).stream().map(PrintJobSummary::of).toList();
    }
}
