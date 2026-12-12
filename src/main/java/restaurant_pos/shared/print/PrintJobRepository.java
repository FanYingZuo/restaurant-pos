package restaurant_pos.shared.print;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrintJobRepository extends JpaRepository<PrintJob, Long> {

    /** 待列印且到了下次嘗試時間的工作，依建立順序。 */
    @Query("SELECT j FROM PrintJob j WHERE j.status = restaurant_pos.shared.print.PrintEnums.PrintJobStatus.PENDING "
            + "AND j.nextAttemptAt <= :now ORDER BY j.id")
    List<PrintJob> findDue(@Param("now") Instant now);

    /**
     * 列印問題：失敗，或建立後超過指定時間仍未列印。只查摘要欄位，不讀內容（TEXT，可能含顧客 token），
     * 也不載入實體。
     */
    @Query("SELECT new restaurant_pos.shared.print.PrintJobService$PrintJobSummary(j.id, j.type, j.target, j.status, "
            + "j.attempts, j.nextAttemptAt, j.lastError, j.source, j.relatedId, j.createdAt, j.printedAt) "
            + "FROM PrintJob j WHERE j.status = restaurant_pos.shared.print.PrintEnums.PrintJobStatus.FAILED "
            + "OR (j.status = restaurant_pos.shared.print.PrintEnums.PrintJobStatus.PENDING AND j.createdAt < :before) "
            + "ORDER BY j.id")
    List<PrintJobService.PrintJobSummary> findProblems(@Param("before") Instant before);
}
