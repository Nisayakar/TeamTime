package com.teamtime.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.teamtime.DatabaseMigrationRunner;
import com.teamtime.entity.MailOutbox;
import com.teamtime.repository.MailOutboxRepository;
import com.teamtime.service.MailOutboxScheduler;
import com.teamtime.service.MailOutboxService;
import com.teamtime.testsupport.GidenKutusu;
import com.teamtime.testsupport.IntegrationTest;

/** Giden mail kutusu: transaction bağlılığı, yeniden deneme, temizlik ve eşzamanlı göndericiler. */
@IntegrationTest
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "spring.mail.username=noreply@teamtime.test")
class MailOutboxTests {

    private static final String ALICI = "outbox@ornek.com";
    private static final String KOD = "483920";

    @Autowired
    private MailOutboxService servis;

    @Autowired
    private MailOutboxRepository depo;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSourceProperties veriKaynagi;

    @Autowired
    private ApplicationContext baglam;

    @MockitoBean
    private JavaMailSender postaGonderici;

    @BeforeEach
    void temizle() {
        depo.deleteAll();
    }

    @Test
    @DisplayName("Test bağlamında zamanlanmış gönderici yoktur")
    void zamanlayiciTestteKapali() {
        assertThat(baglam.getBeanNamesForType(MailOutboxScheduler.class)).isEmpty();
    }

    @Test
    @DisplayName("Gönderilen kayıt hemen silinir")
    void gonderilenSilinir() {
        kuyrugaYaz(Instant.now().plusSeconds(600));
        verify(postaGonderici, never()).send(any(SimpleMailMessage.class));

        GidenKutusu.bosalt(servis);

        verify(postaGonderici).send(argThat((SimpleMailMessage m) -> ALICI.equals(m.getTo()[0])
                && m.getText().contains(KOD)));
        assertThat(depo.count()).isZero();
    }

    @Test
    @DisplayName("İsteğin transaction'ı geri alınırsa mail de yazılmaz")
    void geriAlinanIslemMailBirakmaz() {
        new TransactionTemplate(transactionManager).executeWithoutResult(durum -> {
            servis.enqueuePasswordResetCode(ALICI, KOD, Instant.now().plusSeconds(600));
            durum.setRollbackOnly();
        });

        assertThat(depo.count()).isZero();
    }

    @Test
    @DisplayName("Aynı alıcıya yeni kod, bekleyen eski maili kaldırır")
    void yeniKodEskisiniKaldirir() {
        kuyrugaYaz(Instant.now().plusSeconds(600));
        kuyrugaYaz(Instant.now().plusSeconds(600));

        assertThat(depo.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Hata olursa artan beklemeyle denenir, sınırda işaretlenip bırakılır; kod loga yazılmaz")
    void yenidenDenerVeVazgecer(CapturedOutput cikti) {
        doThrow(new MailSendException("sunucu yaniti " + KOD)).when(postaGonderici).send(any(SimpleMailMessage.class));
        kuyrugaYaz(Instant.now().plusSeconds(600));
        long oncekiBekleme = 0;

        for (int deneme = 1; deneme <= MailOutboxService.MAX_ATTEMPTS; deneme++) {
            Instant once = Instant.now();
            GidenKutusu.bosalt(servis);
            MailOutbox kayit = depo.findAll().get(0);
            assertThat(kayit.getAttempts()).isEqualTo(deneme);
            assertThat(kayit.getLastError()).startsWith("EmailDeliveryException").doesNotContain(KOD);
            if (deneme < MailOutboxService.MAX_ATTEMPTS) {
                long bekleme = kayit.getNextAttemptAt().getEpochSecond() - once.getEpochSecond();
                assertThat(bekleme).isGreaterThan(oncekiBekleme);
                oncekiBekleme = bekleme;
                assertThat(kayit.getFailedAt()).isNull();
                // Bekleme dolmadan yeniden denenmez
                assertThat(servis.processDue()).isZero();
                GidenKutusu.siradakiniHemenDene(depo);
            } else {
                assertThat(kayit.getFailedAt()).isNotNull();
            }
        }

        GidenKutusu.siradakiniHemenDene(depo);
        GidenKutusu.bosalt(servis);
        verify(postaGonderici, times(MailOutboxService.MAX_ATTEMPTS)).send(any(SimpleMailMessage.class));
        assertThat(cikti.getAll()).contains("vazgeçildi").doesNotContain(KOD);
    }

    @Test
    @DisplayName("Kodun süresi dolunca gönderilememiş ve bırakılmış kayıtlar silinir, gönderilmez")
    void suresiDolanSilinir() {
        kuyrugaYaz(Instant.now().minusSeconds(1));

        GidenKutusu.bosalt(servis);

        assertThat(depo.count()).isZero();
        verify(postaGonderici, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    @DisplayName("Bir örnek gönderirken ikincisi aynı kaydı almaz (SKIP LOCKED)")
    void esZamanliGondericilerAyniMailiIkiKezGondermez() throws Exception {
        CountDownLatch gonderimde = new CountDownLatch(1);
        CountDownLatch devam = new CountDownLatch(1);
        doAnswer(cagri -> {
            gonderimde.countDown();
            devam.await(10, TimeUnit.SECONDS);
            return null;
        }).when(postaGonderici).send(any(SimpleMailMessage.class));
        kuyrugaYaz(Instant.now().plusSeconds(600));

        CompletableFuture<Integer> ilk = CompletableFuture.supplyAsync(servis::processDue);
        try {
            assertThat(gonderimde.await(10, TimeUnit.SECONDS)).isTrue();
            // İlk gönderici kaydı kilitli tutuyor: ikincisi beklemeden boş döner
            assertThat(CompletableFuture.supplyAsync(servis::processDue).get(5, TimeUnit.SECONDS)).isZero();
        } finally {
            devam.countDown();
        }

        assertThat(ilk.get(10, TimeUnit.SECONDS)).isEqualTo(1);
        verify(postaGonderici, times(1)).send(any(SimpleMailMessage.class));
        assertThat(depo.count()).isZero();
    }

    /*
     * Migration ayrı ve boş bir şemada denenir. Ortak tablolar silinip yeniden kurulmamalı: migration'ın sütun
     * sırası Hibernate'inkinden farklıdır ve önbellekteki context'lerin havuzlarındaki hazır INSERT ... RETURNING *
     * planları bozulur ("cached plan must not change result type").
     */
    @Test
    @DisplayName("Migration SQL'i tabloyu bulunmayan bir veritabanında da kurar")
    void migrationTabloyuKurar() {
        jdbc.execute("DROP SCHEMA IF EXISTS migration_deneme CASCADE");
        jdbc.execute("CREATE SCHEMA migration_deneme");
        // Havuz dışı tek bağlantı: search_path değişikliği başka testlere taşınmaz
        SingleConnectionDataSource tekBaglanti = new SingleConnectionDataSource(
                veriKaynagi.determineUrl(), veriKaynagi.determineUsername(), veriKaynagi.determinePassword(), true);
        try {
            JdbcTemplate denemeJdbc = new JdbcTemplate(tekBaglanti);
            // public yolda kalır: migration'ın diğer adımları users, tasks ve notifications tablolarını bekler
            denemeJdbc.execute("SET search_path TO migration_deneme, public");

            new DatabaseMigrationRunner(denemeJdbc).run();

            // Entity eşlemesiyle (Hibernate'in public'te kurduğu tabloyla) aynı sütunlar kurulmalı
            for (String tablo : new String[] {"mail_outbox", "invitation_send_log"}) {
                assertThat(sutunlar("migration_deneme", tablo))
                        .as(tablo)
                        .isNotEmpty()
                        .isEqualTo(sutunlar("public", tablo));
            }
        } finally {
            tekBaglanti.destroy();
            jdbc.execute("DROP SCHEMA migration_deneme CASCADE");
        }
    }

    private List<Map<String, Object>> sutunlar(String sema, String tablo) {
        return jdbc.queryForList("SELECT column_name, data_type, character_maximum_length, datetime_precision, "
                + "is_nullable, is_identity, identity_generation FROM information_schema.columns "
                + "WHERE table_schema = ? AND table_name = ? ORDER BY column_name", sema, tablo);
    }

    private void kuyrugaYaz(Instant sonGecerlilik) {
        new TransactionTemplate(transactionManager).executeWithoutResult(
                durum -> servis.enqueuePasswordResetCode(ALICI, KOD, sonGecerlilik));
    }
}
