package restaurant_pos.checkout;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** 帳單費用（服務費）：建立帳單時的名稱、費率、金額。 */
@Entity
@Table(name = "checkout_charge")
public class CheckoutCharge {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "checkout_id", nullable = false)
    private Long checkoutId;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, precision = 6, scale = 4)
    private BigDecimal rate;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    protected CheckoutCharge() {
    }

    public CheckoutCharge(Long checkoutId, String name, BigDecimal rate, long amount) {
        this.checkoutId = checkoutId;
        this.name = name;
        this.rate = rate;
        this.amount = BigDecimal.valueOf(amount);
    }

    public String getName() {
        return name;
    }

    public BigDecimal getRate() {
        return rate.stripTrailingZeros();
    }

    public long getAmount() {
        return amount.longValue();
    }
}
