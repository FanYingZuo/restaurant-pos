package restaurant_pos.print;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.EntityStatistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.shared.print.PrintJob;
import restaurant_pos.shared.print.PrintJobService;
import restaurant_pos.shared.print.PrintJobService.PrintJobSummary;

/** 健檢 P2-7：列印問題清單只查摘要欄位，列出的工作與欄位值不變（01-PLAN S11「列印問題 API」）。 */
class PrintProblemsQueryTest extends PrintTestBase {

    @Autowired
    EntityManagerFactory emf;

    @Autowired
    PrintJobService printJobs;

    private List<Long> problemIds() throws Exception {
        List<Long> ids = new ArrayList<>();
        body(call(get("/api/pos/print/problems"))).forEach(n -> ids.add(n.get("id").asLong()));
        return ids;
    }

    private static Instant utc(Object value) {
        return value == null ? null : ((LocalDateTime) value).toInstant(ZoneOffset.UTC);
    }

    @Test
    void 重印成功後_原失敗工作仍列在問題清單_重印工作不列() throws Exception {
        openSession();
        long failed = lastJobId("QR");
        jdbc.update("UPDATE print_job SET status = 'FAILED', attempts = 5, last_error = 'IOException', "
                + "next_attempt_at = NULL WHERE id = ?", failed);
        MvcResult r = call(post("/api/pos/print/jobs/" + failed + "/reprint"));
        assertThat(status(r)).isEqualTo(201);
        long reprint = body(r).get("id").asLong();

        assertThat(worker.runOnce()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM print_job WHERE id = ?", String.class, reprint))
                .isEqualTo("PRINTED");
        clock.set(clock.instant().plusSeconds(60));
        assertThat(problemIds()).containsExactly(failed);
    }

    @Test
    void 問題清單只查摘要欄位_不載入列印工作實體_各欄位與資料表相同() throws Exception {
        openSession();
        long failed = lastJobId("QR");
        jdbc.update("UPDATE print_job SET status = 'FAILED', attempts = 5, last_error = 'IOException', "
                + "next_attempt_at = NULL WHERE id = ?", failed);
        openSession();
        long waiting = lastJobId("QR");
        jdbc.update("UPDATE print_job SET attempts = 2, last_error = 'TimeoutException', "
                + "next_attempt_at = DATE_ADD(created_at, INTERVAL 7 SECOND) WHERE id = ?", waiting);
        clock.set(clock.instant().plusSeconds(31));

        EntityStatistics jobStats = emf.unwrap(SessionFactory.class).getStatistics()
                .getEntityStatistics(PrintJob.class.getName());
        long loadsBefore = jobStats.getLoadCount();
        List<PrintJobSummary> problems = printJobs.problems();
        long loads = jobStats.getLoadCount() - loadsBefore;

        assertThat(problems).extracting(PrintJobSummary::id).containsExactly(failed, waiting);
        for (PrintJobSummary p : problems) {
            Map<String, Object> row = jdbc.queryForMap("SELECT job_type, target, status, attempts, next_attempt_at, "
                    + "last_error, source, related_id, created_at, printed_at FROM print_job WHERE id = ?", p.id());
            assertThat(p.type().name()).isEqualTo(row.get("job_type"));
            assertThat(p.target()).isEqualTo(row.get("target"));
            assertThat(p.status().name()).isEqualTo(row.get("status"));
            assertThat(p.attempts()).isEqualTo(((Number) row.get("attempts")).intValue());
            assertThat(p.nextAttemptAt()).isEqualTo(utc(row.get("next_attempt_at")));
            assertThat(p.lastError()).isEqualTo(row.get("last_error"));
            assertThat(p.source().name()).isEqualTo(row.get("source"));
            assertThat(p.relatedId())
                    .isEqualTo(row.get("related_id") == null ? null : ((Number) row.get("related_id")).longValue());
            assertThat(p.createdAt()).isEqualTo(utc(row.get("created_at")));
            assertThat(p.printedAt()).isEqualTo(utc(row.get("printed_at")));
        }
        assertThat(loads).as("只查摘要欄位，不載入含內容的列印工作").isZero();
    }
}
