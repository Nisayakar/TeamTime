package com.teamtime.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;

import com.teamtime.BackendApplication;
import com.teamtime.entity.AssignmentStatus;
import com.teamtime.entity.NotificationType;
import com.teamtime.entity.SystemRole;
import com.teamtime.entity.TaskAssignmentHistoryEventType;
import com.teamtime.entity.TaskPriority;
import com.teamtime.entity.TeamInvitationStatus;
import com.teamtime.testsupport.IntegrationTest;

/**
 * Flyway: boş ve mevcut veritabanında açılış. Her deneme ayrı bir şemada yapılır; ortak (public) tablolar
 * ve önbellekteki context'lerin hazır sorgu planları etkilenmez.
 */
@IntegrationTest
@SpringBootTest
class FlywayMigrationTests {

    private static final String SEMA = "flyway_deneme";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSourceProperties veriKaynagi;

    @BeforeEach
    void bosSemaKur() {
        jdbc.execute("DROP SCHEMA IF EXISTS " + SEMA + " CASCADE");
        jdbc.execute("CREATE SCHEMA " + SEMA);
    }

    @AfterEach
    void semayiSil() {
        jdbc.execute("DROP SCHEMA IF EXISTS " + SEMA + " CASCADE");
    }

    @Test
    @DisplayName("Boş veritabanında V1 uygulanır ve validate geçer")
    void bosVeritabanindaV1Uygulanir() {
        uygulamayiAcipKapat();

        assertThat(gecmis()).containsExactly(Map.of("version", "1", "type", "SQL", "success", true));
    }

    @Test
    @DisplayName("Flyway geçmişi olmayan mevcut veritabanı baseline alır: V1 çalışmaz, veri korunur")
    void mevcutVeritabaniBaselineAlir() {
        mevcutSemayiKur();
        jdbc.update("INSERT INTO " + SEMA + ".users (username, email) VALUES ('eski_kayit', 'eski@ornek.com')");

        uygulamayiAcipKapat();

        assertThat(gecmis()).containsExactly(Map.of("version", "1", "type", "BASELINE", "success", true));
        assertThat(jdbc.queryForList("SELECT username FROM " + SEMA + ".users", String.class))
                .containsExactly("eski_kayit");
    }

    @Test
    @DisplayName("Veritabanında uygulamadan yeni bir migration varsa (geri alınan deploy) uygulama yine açılır")
    void yeniSemadaEskiSurumAcilir() {
        uygulamayiAcipKapat();
        jdbc.execute("ALTER TABLE " + SEMA + ".users ADD COLUMN sonradan_eklenen VARCHAR(20)");
        jdbc.update("INSERT INTO " + SEMA + ".flyway_schema_history "
                + "(installed_rank, version, description, type, script, installed_by, execution_time, success) "
                + "VALUES (2, '999', 'gelecek', 'SQL', 'V999__gelecek.sql', 'test', 0, TRUE)");

        uygulamayiAcipKapat();

        assertThat(gecmis()).extracting(satir -> satir.get("version")).containsExactly("1", "999");
    }

    @Test
    @DisplayName("Şema entity'lerle uyuşmuyorsa uygulama açılmaz")
    void semaUyusmazsaAcilmaz() {
        mevcutSemayiKur();
        jdbc.execute("ALTER TABLE " + SEMA + ".users DROP COLUMN profile_image_path");

        assertThatThrownBy(this::uygulamayiAcipKapat)
                .hasStackTraceContaining("Schema-validation: missing column [profile_image_path]");
    }

    /* validate CHECK kısıtlarına bakmaz: yeni bir enum değeri migration'sız eklenirse burada yakalanır. */
    @Test
    @DisplayName("Enum değerlerinin tümü CHECK kısıtlarında izinlidir")
    void enumDegerleriKisitlardaIzinli() {
        kisitKapsar("notifications_type_check", NotificationType.values());
        kisitKapsar("task_assignment_history_event_type_check", TaskAssignmentHistoryEventType.values());
        kisitKapsar("tasks_assignment_status_check", AssignmentStatus.values());
        kisitKapsar("tasks_priority_check", TaskPriority.values());
        kisitKapsar("team_invitations_status_check", TeamInvitationStatus.values());
        kisitKapsar("users_system_role_check", SystemRole.values());
    }

    private void kisitKapsar(String kisit, Enum<?>[] degerler) {
        String tanim = jdbc.queryForObject("SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                + "WHERE conname = ? AND connamespace = 'public'::regnamespace", String.class, kisit);
        for (Enum<?> deger : degerler) {
            assertThat(tanim).as(kisit).contains("'" + deger.name() + "'");
        }
    }

    /** Flyway öncesi veritabanı: tablolar var, flyway_schema_history yok. */
    private void mevcutSemayiKur() {
        SingleConnectionDataSource tekBaglanti = new SingleConnectionDataSource(
                veriKaynagi.determineUrl(), veriKaynagi.determineUsername(), veriKaynagi.determinePassword(), true);
        try {
            new JdbcTemplate(tekBaglanti).execute("SET search_path TO " + SEMA);
            calistir(tekBaglanti);
        } finally {
            tekBaglanti.destroy();
        }
    }

    private void calistir(DataSource hedef) {
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__baslangic_semasi.sql")).execute(hedef);
    }

    private void uygulamayiAcipKapat() {
        try (ConfigurableApplicationContext baglam = new SpringApplicationBuilder(BackendApplication.class)
                .profiles("test")
                .run("--server.port=0",
                        "--spring.flyway.default-schema=" + SEMA,
                        "--spring.datasource.hikari.schema=" + SEMA,
                        "--spring.jpa.properties.hibernate.default_schema=" + SEMA)) {
            assertThat(baglam.isActive()).isTrue();
        }
    }

    private List<Map<String, Object>> gecmis() {
        return jdbc.queryForList("SELECT version, type, success FROM " + SEMA
                + ".flyway_schema_history ORDER BY installed_rank");
    }
}
