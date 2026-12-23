package restaurant_pos.table;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DiningTableRepository extends JpaRepository<DiningTable, Long> {

    @Query("SELECT t FROM DiningTable t WHERE t.deletedAt IS NULL")
    List<DiningTable> findAllLive();

    @Query("SELECT t FROM DiningTable t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<DiningTable> findLiveById(@Param("id") Long id);

    /** 依編號查詢並鎖定（命中主鍵）。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM DiningTable t WHERE t.id = :id AND t.deletedAt IS NULL")
    Optional<DiningTable> lockLiveById(@Param("id") Long id);

    /**
     * 鎖住全部未刪除桌位（依編號）：新增桌位或改桌號時先鎖再比對桌號，同時進行的新增或改名會排隊，
     * 不會各自以為沒重複而留下兩張同桌號（抓 bug 迴圈 #1）。REPEATABLE READ 下這個鎖也擋住同時新增的列。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM DiningTable t WHERE t.deletedAt IS NULL ORDER BY t.id")
    List<DiningTable> lockAllLive();
}
