package restaurant_pos.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.MySQLContainer;

/**
 * 讓原本自備 MySQL 容器的測試改用共用容器（健檢 P2-8）：在共用容器裡建立一個全新的空資料庫，
 * 把 Spring 的資料來源指向它。只有建立資料庫這一步用管理帳號，測試本身仍用共用容器的一般帳號。
 */
public final class SharedMySql {

    private SharedMySql() {
    }

    /** 建立名為 {@code database} 的空資料庫（已存在就先刪除），並讓這個測試類別的 Spring context 連到它。 */
    public static void useFreshDatabase(DynamicPropertyRegistry registry, String database) {
        String url = createEmptyDatabase(database);
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", AbstractIntegrationTest.MYSQL::getUsername);
        registry.add("spring.datasource.password", AbstractIntegrationTest.MYSQL::getPassword);
    }

    private static synchronized String createEmptyDatabase(String database) {
        if (!database.matches("[a-z][a-z0-9_]{0,40}")) {
            throw new IllegalArgumentException("資料庫名稱只能用小寫英文、數字與底線");
        }
        MySQLContainer<?> mysql = AbstractIntegrationTest.MYSQL;
        String server = "jdbc:mysql://" + mysql.getHost() + ":" + mysql.getMappedPort(MySQLContainer.MYSQL_PORT) + "/";
        // Testcontainers 的 MySQL 容器中，管理帳號的密碼與一般帳號相同
        try (Connection c = DriverManager.getConnection(server, "root", mysql.getPassword());
                Statement s = c.createStatement()) {
            s.execute("DROP DATABASE IF EXISTS " + database);
            s.execute("CREATE DATABASE " + database);
            s.execute("GRANT ALL PRIVILEGES ON " + database + ".* TO '" + mysql.getUsername() + "'@'%'");
        } catch (SQLException e) {
            throw new IllegalStateException("無法在共用容器建立測試資料庫（" + e.getClass().getSimpleName() + "）");
        }
        return server + database;
    }
}
