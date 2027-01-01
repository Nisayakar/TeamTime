package com.teamtime.testsupport;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** Her test sınıfından önce tüm tabloları boşaltır ve kimlik sayaçlarını sıfırlar. */
public class DatabaseCleanupExtension implements BeforeAllCallback {

    private static final Logger log = LoggerFactory.getLogger(DatabaseCleanupExtension.class);

    @Override
    public void beforeAll(ExtensionContext context) throws SQLException {
        DataSource dataSource = SpringExtension.getApplicationContext(context).getBean(DataSource.class);

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            String database = connection.getCatalog();
            if (!database.endsWith("_test")) {
                throw new IllegalStateException("Test veritabanı değil, temizlenmeyecek: " + database);
            }

            List<String> tables = new ArrayList<>();
            try (ResultSet result = statement.executeQuery(
                    "SELECT quote_ident(tablename) FROM pg_tables WHERE schemaname = current_schema() "
                            // Şema geçmişi veri değildir: boşaltılırsa Flyway V1'i yeniden uygulamaya kalkar
                            + "AND tablename <> 'flyway_schema_history'")) {
                while (result.next()) {
                    tables.add(result.getString(1));
                }
            }
            if (!tables.isEmpty()) {
                statement.execute("TRUNCATE TABLE " + String.join(", ", tables) + " RESTART IDENTITY CASCADE");
            }

            log.info("[test-db] {} | {} | Database version: {} | veritabanı: {} | {} tablo temizlendi",
                    context.getRequiredTestClass().getSimpleName(),
                    connection.unwrap(Connection.class).getClass().getName(),
                    connection.getMetaData().getDatabaseProductVersion(),
                    database,
                    tables.size());
        }
    }
}
