package restaurant_pos.checkout;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 帳單。所有寫入帳單的流程都先鎖用餐紀錄（§4.6 鎖順序），用餐紀錄鎖已讓同一用餐紀錄的帳單操作序列化，
 * 所以帳單本身用一般查詢即可（鎖住用餐紀錄之後才讀，讀到的是最新資料）。
 */
public interface CheckoutRepository extends JpaRepository<Checkout, Long> {

    /** 該用餐紀錄目前的有效帳單（結帳中或已完成；命中唯一索引）。 */
    @Query("SELECT c FROM Checkout c WHERE c.activeSessionId = :sessionId")
    Optional<Checkout> findActive(@Param("sessionId") Long sessionId);
}
