// GitHub Actions (.github/workflows/ci.yml) yedek olarak duruyor; bu dosya Jenkins için.
pipeline {
    agent any

    triggers {
        githubPush()
        pollSCM('H/5 * * * *')      // webhook ulaşamazsa yedek
    }

    environment {
        // Her build'in E2E ortamı ayrıdır ve ana makineye port açmaz: yerel ve başka koşularla çakışmaz
        E2E_PROJE = "teamtime-e2e-jenkins-${env.BUILD_NUMBER}"
        E2E_PORTSUZ = '1'
        E2E_IMAJ = 'teamtime-e2e-jenkins'     // build başına yeni imaj adı birikmesin
    }

    options {
        skipDefaultCheckout()
        buildDiscarder(logRotator(numToKeepStr: '20'))
        disableConcurrentBuilds()   // integration testleri tek bir test veritabanını paylaşır
        timestamps()
        timeout(time: 45, unit: 'MINUTES')
    }

    // Aşamalar: Code Commit (Checkout) -> Build -> Unit -> Run -> Integration -> E2E -> AI Agent Test -> Deploy.
    // Biri başarısız olursa sonrakiler koşulmaz; sonuçlar post bölümünde raporlanır.
    stages {
        stage('Checkout') {
            steps {
                script {
                    // Tam geçmiş çekilir (sığ klon yok): ajan son başarılı build'in commit'iyle karşılaştırır
                    def scmBilgisi = checkout(scm)
                    env.DAL = scmBilgisi.GIT_BRANCH ?: ''
                    sh 'git log -1 --pretty=format:"Commit: %h%n%B"'

                    // Aynı push hem webhook hem pollSCM ile iki build başlatabilir: ikincisi test etmeden biter.
                    // Elle başlatılan build (Build Now) her zaman koşar.
                    def onceki = currentBuild.getBuildCauses('hudson.model.Cause$UserIdCause') ? null
                            : ayniCommitinBuildi(scmBilgisi.GIT_COMMIT)
                    if (onceki) {
                        def durum = onceki.result ? "test edildi (sonuç: ${onceki.result})" : 'test ediliyor'
                        echo "Bu commit zaten #${onceki.number}'de ${durum}; bu build bir şey koşmadan bitiyor."
                        currentBuild.description = "#${onceki.number} ile aynı commit"
                        currentBuild.result = 'NOT_BUILT'
                        env.TEKRAR = '1'
                    } else {
                        env.TEST_EDILEN_COMMIT = scmBilgisi.GIT_COMMIT
                        env.TABAN_COMMIT = scmBilgisi.GIT_PREVIOUS_SUCCESSFUL_COMMIT ?: ''
                    }
                }
            }
        }

        stage('Build') {
            when { not { environment name: 'TEKRAR', value: '1' } }
            steps {
                dir('backend') {
                    sh 'mvn -B clean package -DskipTests'
                }
                archiveArtifacts artifacts: 'backend/target/*.jar', fingerprint: true
                dir('frontend') {
                    sh 'npm ci'
                    withEnv(['VITE_API_BASE_URL=/api']) {
                        sh 'npm run build'
                    }
                }
            }
        }

        stage('Unit Test') {
            when { not { environment name: 'TEKRAR', value: '1' } }
            steps {
                dir('backend') {
                    sh "mvn -B test -Dtest='com/teamtime/unit/**' -Dsurefire.failIfNoSpecifiedTests=false"
                    // AI Agent Test aşaması için: Integration aşaması jacoco.exec'i siler
                    sh 'cp target/jacoco.exec target/jacoco-unit.exec'
                }
                dir('frontend') {
                    // Testler frontend/.env olmadan da API adresine ihtiyaç duyar (.env.example ile aynı)
                    withEnv(['VITE_API_BASE_URL=http://localhost:8085/api']) {
                        // Kapsam (coverage/) AI Agent Test aşamasında okunur
                        sh '''
                            rm -rf reports coverage
                            npm run test:run -- --reporter=default --reporter=junit --outputFile.junit=reports/junit.xml \\
                                --coverage.enabled --coverage.provider=v8 --coverage.reporter=json --coverage.reporter=lcov \\
                                '--coverage.include=src/**/*.{ts,tsx}' '--coverage.exclude=src/**/*.{test,spec}.{ts,tsx}' \\
                                '--coverage.exclude=src/test/**' '--coverage.exclude=src/**/*.d.ts'
                        '''
                    }
                }
            }
            post {
                always {
                    junit testResults: 'backend/target/surefire-reports/TEST-*.xml, frontend/reports/junit.xml', allowEmptyResults: true
                    yayinlaKapsam('unit', 'Unit Test Kapsamı')
                    // Integration aşaması bu klasörü silmeden önce arşivlenir.
                    // Sabit yol (AI ajanı kullanacak): backend/target/site/jacoco/jacoco.xml
                    archiveArtifacts artifacts: 'backend/target/site/jacoco/**', allowEmptyArchive: true
                }
            }
        }

        stage('Run') {
            when { not { environment name: 'TEKRAR', value: '1' } }
            steps {
                // E2E ortamı (teamtime-e2e-jenkins-<build>): kendi db, mailpit, backend, frontend ve selenium'u vardır.
                // run.sh çalıştırma izni kaybetmiş olabilir; bash ile çağrılır.
                // "up", compose --wait ile tüm servislerin sağlık kontrolünün geçmesini bekler.
                // Jenkins'in e2e ağına bağlanması bilerek burada değil, E2E Test aşamasındadır: ağdayken
                // "db" ve "mailpit" adları hem ana hem e2e servisine çözülür ve Integration Test yanlış
                // veritabanına gider.
                sh 'bash e2e/run.sh up'
            }
        }

        stage('Integration Test') {
            when { not { environment name: 'TEKRAR', value: '1' } }
            environment {
                SPRING_MAIL_HOST = 'localhost'
                TEST_DB_NAME = 'teamtime_test'
            }
            steps {
                // Unit aşamasının raporları tekrar sayılmasın
                sh 'rm -rf backend/target/surefire-reports backend/target/site/jacoco backend/target/jacoco.exec'

                // Uygulama veritabanından ayrı test veritabanı; her build'de boş olarak yeniden oluşturulur,
                // şemayı testler Flyway ile kurar (önceki build'in şeması ve geçmişi taşınmaz)
                sh '''
                    set +x   # şifre build loguna yazılmasın
                    export PGPASSWORD="$TEST_DB_PASSWORD"
                    dropdb -h db -U "$TEST_DB_USERNAME" --if-exists --force "$TEST_DB_NAME"
                    createdb -h db -U "$TEST_DB_USERNAME" "$TEST_DB_NAME"
                '''

                // Testler DB_URL, DB_USERNAME, DB_PASSWORD değişkenlerini okur (GitHub Actions ile aynı)
                dir('backend') {
                    sh '''
                        set +x   # şifre build loguna yazılmasın
                        DB_URL="jdbc:postgresql://db:5432/$TEST_DB_NAME" \\
                        DB_USERNAME="$TEST_DB_USERNAME" \\
                        DB_PASSWORD="$TEST_DB_PASSWORD" \\
                            mvn -B test -Dtest='com/teamtime/integration/**' -Dsurefire.failIfNoSpecifiedTests=false
                    '''
                }
            }
            post {
                always {
                    junit testResults: 'backend/target/surefire-reports/TEST-*.xml', allowEmptyResults: true
                    yayinlaKapsam('integration', 'Integration Test Kapsamı')
                }
            }
        }

        stage('E2E Test') {
            when { not { environment name: 'TEKRAR', value: '1' } }
            environment {
                // Tarayıcı (selenium) uygulamayı compose ağındaki adıyla açar; testler ise Jenkins'ten e2e-* adlarıyla bağlanır
                E2E_BASE_URL = 'http://frontend'
                SELENIUM_URL = 'http://e2e-selenium:4444/wd/hub'
                MAILPIT_URL = 'http://e2e-mailpit:8025'
                E2E_API_URL = 'http://e2e-frontend/api'
            }
            steps {
                // Jenkins bir konteyner: 127.0.0.1 portları ona ait değil. E2E ağına bağlanıp
                // e2e-* servis adlarıyla ulaşılır (ana uygulamadaki mailpit/frontend ile karışmasın diye).
                // Yarıda kesilen eski bir build'den kalan ağda e2e-* adları iki yere çözülmesin diye
                // önce eski Jenkins E2E ağlarından ayrılınır (ortamlarına dokunulmaz).
                sh '''
                    for ag in $(docker network ls --format '{{.Name}}' | grep '^teamtime-e2e-jenkins-' || true); do
                        docker network disconnect -f "$ag" "$(hostname)" 2>/dev/null || true
                    done
                    docker network connect "${E2E_PROJE}_default" "$(hostname)"
                    bekle() {
                        for i in $(seq 1 30); do
                            curl -fsS -o /dev/null "$1" && return 0
                            sleep 2
                        done
                        echo "Hazır değil: $1"; return 1
                    }
                    bekle http://e2e-frontend/api/users/username-availability?username=healthcheck
                    bekle http://e2e-mailpit:8025/api/v1/info
                    bekle http://e2e-selenium:4444/status
                '''
                sh 'bash e2e/run.sh test'
            }
            post {
                always {
                    junit testResults: 'e2e/target/surefire-reports/TEST-*.xml', allowEmptyResults: true
                    archiveArtifacts artifacts: 'e2e/target/screenshots/**', allowEmptyArchive: true
                    // Sayfa yükleme süreleri (PerformansTests): JSON ve CSV
                    archiveArtifacts artifacts: 'e2e/target/performans/**', allowEmptyArchive: true
                }
            }
        }

        stage('AI Agent Test') {
            when { not { environment name: 'TEKRAR', value: '1' } }
            environment {
                ONCEKI_OZET = '.onceki/ozet.json'
            }
            steps {
                // K3 tabanı: son başarılı build'in arşivlenmiş ozet.json'u (yoksa K3 atlanır)
                copyArtifacts projectName: env.JOB_NAME, selector: lastSuccessful(), optional: true,
                        filter: 'ai-agent/target/rapor/ozet.json', target: '.onceki', flatten: true
                script {
                    // Testler yeniden koşulmaz. E2E ortamı hâlâ ayakta (post'ta silinir).
                    // Anahtar yalnızca bu adıma verilir; boşsa ajan LLM'siz çalışır.
                    def kesif = 0
                    def karar = 0
                    withCredentials([string(credentialsId: 'gemini-api-key', variable: 'GEMINI_API_KEY')]) {
                        kesif = sh(returnStatus: true, script: 'bash ai-agent/ci.sh kesif')
                        karar = sh(returnStatus: true, script: 'bash ai-agent/ci.sh karar')
                        // 3/3: LLM eksik testleri yazar; testler ağsız, docker.sock'suz ayrı bir konteynerde
                        // çalışır. Sonuç yalnızca raporlanır, karara girmez (K1-K6 verir).
                        // Süre sınırları ci.sh'de. Jenkins'in GitHub'a yazma yetkisi yoktur; PR'ı yalnızca Actions açar.
                        withEnv(["URETIM_KIMLIK=jenkins-${env.BUILD_NUMBER}"]) {
                            sh(returnStatus: true, script: 'bash ai-agent/ci.sh uret')
                        }
                    }
                    if (kesif != 0 || karar != 0) {
                        def nedenler = []
                        if (karar != 0) { nedenler << 'kapsam/test kuralları (K1-K6)' }
                        if (kesif != 0) { nedenler << 'keşif testleri (K6)' }
                        error("AI Agent Test başarısız: ${nedenler.join(' ve ')}. Ayrıntı: build sayfasında 'AI Agent Raporu'.")
                    }
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'ai-agent/target/rapor/**, ai-agent/target/uretilen-testler/**, ai-agent/target/uretim-adaylari/**',
                            allowEmptyArchive: true
                    publishHTML(target: [reportName: 'AI Agent Raporu', reportDir: 'ai-agent/target/rapor',
                            reportFiles: 'rapor.html', keepAll: true, alwaysLinkToLastBuild: true, allowMissing: true])
                }
            }
        }

        // Yalnızca main ve yalnızca önceki tüm aşamalar başarılıysa. Asıl uygulamanın (docker-compose.yml)
        // backend ve frontend'i güncellenir; sağlık kontrolü ya da smoke test kalırsa önceki sürüme dönülür.
        stage('Deploy') {
            when {
                allOf {
                    not { environment name: 'TEKRAR', value: '1' }
                    expression { env.DAL in ['origin/main', 'refs/heads/main', 'main'] }
                    expression { currentBuild.currentResult == 'SUCCESS' }
                }
            }
            steps {
                script { env.DEPLOY_BASLADI = '1' }
                // E2E ortamının işi bitti: bellek açılsın diye geçişten önce kapatılır
                sh '''
                    docker network disconnect -f "${E2E_PROJE}_default" "$(hostname)" 2>/dev/null || true
                    bash e2e/run.sh down
                '''
                // Gizli değerler yalnızca bu adıma verilir ve logda maskelenir
                withCredentials([
                        string(credentialsId: 'deploy-db-password', variable: 'DB_PASSWORD'),
                        string(credentialsId: 'deploy-jwt-secret', variable: 'JWT_SECRET'),
                        string(credentialsId: 'deploy-verification-code-secret', variable: 'VERIFICATION_CODE_SECRET'),
                        string(credentialsId: 'deploy-admin-email', variable: 'ADMIN_EMAIL'),
                        string(credentialsId: 'deploy-admin-username', variable: 'ADMIN_USERNAME'),
                        string(credentialsId: 'deploy-admin-password', variable: 'ADMIN_PASSWORD')
                ]) {
                    // DB kullanıcı adı gizli değildir (proje adıyla aynı olabilir; maskelenirse log okunmaz olur)
                    sh 'DB_USERNAME="$TEST_DB_USERNAME" bash deploy/deploy.sh "$TEST_EDILEN_COMMIT"'
                }
            }
            post {
                always {
                    script {
                        if (fileExists('deploy/target/durum.txt')) {
                            currentBuild.description = readFile('deploy/target/durum.txt').trim()
                        }
                    }
                }
            }
        }
    }

    post {
        // Sıra: failure (E2E ortamı henüz ayakta, logu okunabilir), sonra cleanup.
        failure {
            script {
                // Deploy hatası test hatası değildir: nedeni konsolda (deploy.sh) yazar
                if (env.DEPLOY_BASLADI == '1') {
                    return
                }
                // Hata analizi build sonucunu değiştirmez ve asıl hatayı gizlemez
                try {
                    timeout(time: 10, unit: 'MINUTES') {
                        sh '''
                            mkdir -p ai-agent/target/log
                            docker logs --tail 200 "${E2E_PROJE}-backend-1" > ai-agent/target/log/backend.log 2>&1 \\
                                || rm -f ai-agent/target/log/backend.log
                        '''
                        withCredentials([string(credentialsId: 'gemini-api-key', variable: 'GEMINI_API_KEY')]) {
                            sh 'bash ai-agent/ci.sh hata'
                        }
                    }
                    archiveArtifacts artifacts: 'ai-agent/target/rapor/hata-analizi.md', allowEmptyArchive: true
                } catch (Exception e) {
                    echo "Hata analizi yapılamadı: ${e.getClass().simpleName}"
                }
            }
        }
        cleanup {
            // Başarılı, başarısız veya iptal: bu build'in E2E ortamı (konteynerler, ağ, volume) silinir;
            // başka koşuların ortamına dokunulmaz. Ağ silinebilsin diye önce Jenkins ağdan ayrılır.
            script {
                try {
                    sh '''
                        docker network disconnect -f "${E2E_PROJE}_default" "$(hostname)" 2>/dev/null || true
                        if [ -f e2e/run.sh ]; then
                            bash e2e/run.sh down        # yalnızca bu build'in kurduğu ortam
                        fi
                    '''
                } finally {
                    // Yukarıdaki temizlik hata verse bile çalışma alanı silinir
                    cleanWs()
                }
            }
        }
    }
}

// Aynı commit'i test eden (ya da etmiş) önceki build; yoksa null. İptal edilen build sayılmaz.
def ayniCommitinBuildi(String commit) {
    def b = currentBuild.previousBuild
    for (int i = 0; b != null && i < 10; i++) {
        if (b.result != 'ABORTED' && b.buildVariables?.get('TEST_EDILEN_COMMIT') == commit) {
            return b
        }
        b = b.previousBuild
    }
    return null
}

// Test başarısız olunca Maven jacoco raporuna ulaşmadan durur; rapor burada ayrıca üretilir.
def yayinlaKapsam(String kimlik, String ad) {
    dir('backend') {
        sh 'if [ -f target/jacoco.exec ]; then mvn -B -q jacoco:report@report || true; fi'
    }
    recordCoverage(
        id: "${kimlik}-kapsam",
        name: ad,
        tools: [[parser: 'JACOCO', pattern: 'backend/target/site/jacoco/jacoco.xml']],
        // Kaynaklar depo kökünde değil backend altında; verilmezse "Source file ... not found" yazar
        sourceDirectories: [[path: 'backend/src/main/java']]
    )
}
