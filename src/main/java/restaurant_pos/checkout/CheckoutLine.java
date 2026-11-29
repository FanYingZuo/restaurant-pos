package restaurant_pos.checkout;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/** 帳單明細：建立帳單時的品項名稱、數量、單價、小計快照。 */
@Entity
@Table(name = "checkout_line")
public class CheckoutLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "checkout_id", nullable = false)
    private Long checkoutId;

    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal;

    protected CheckoutLine() {
    }

    public CheckoutLine(Long checkoutId, Long orderItemId, String name, int quantity, long unitPrice, long lineTotal) {
        this.checkoutId = checkoutId;
        this.orderItemId = orderItemId;
        this.name = name;
        this.quantity = quantity;
        this.unitPrice = BigDecimal.valueOf(unitPrice);
        this.lineTotal = BigDecimal.valueOf(lineTotal);
    }

    public Long getId() {
        return id;
    }

    public Long getOrderItemId() {
        return orderItemId;
    }

    public String getName() {
        return name;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getUnitPrice() {
        return unitPrice.longValue();
    }

    public long getLineTotal() {
        return lineTotal.longValue();
    }
}
