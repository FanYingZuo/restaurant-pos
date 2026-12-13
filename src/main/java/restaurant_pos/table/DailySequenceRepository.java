package restaurant_pos.table;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailySequenceRepository extends JpaRepository<DailySequence, LocalDate> {

    /**
     * 把某營業日的帳單號加 1；當天還沒有流水列就建立並從 1 開始。
     * 一句 INSERT … ON DUPLICATE KEY UPDATE 在呼叫者的交易裡完成建立與遞增，並鎖住該列直到交易結束；
     * 不另開交易、不佔第二條連線（待決 #31）。同時第一次開桌時，後到的請求等前一筆提交後再遞增。
     */
    @Modifying
    @Query(value = "INSERT INTO daily_sequence (business_date, last_no) VALUES (:date, 1) "
            + "ON DUPLICATE KEY UPDATE last_no = last_no + 1", nativeQuery = true)
    void increment(@Param("date") LocalDate date);

    /** 讀出剛遞增的帳單號（本交易已持有該列的鎖）。 */
    @Query(value = "SELECT last_no FROM daily_sequence WHERE business_date = :date FOR UPDATE", nativeQuery = true)
    int lockedLastNo(@Param("date") LocalDate date);
}
