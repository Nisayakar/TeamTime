// GitHub Actions (.github/workflows/ci.yml) yedek olarak duruyor; bu dosya Jenkins için.
pipeline {
    agent any

    triggers {
        githubPush()
        pollSCM('H/5 * * * *')      // webhook ulaşamazsa yedek
    }

    options {
        skipDefaultCheckout()
        buildDiscarder(logRotator(numToKeepStr: '20'))
        disableConcurrentBuilds()   // integration testleri tek bir test veritabanını paylaşır
        timestamps()
        timeout(time: 30, unit: 'MINUTES')
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                sh 'git log -1 --pretty=format:"Commit: %h%n%B"'
            }
        }

        stage('Build') {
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
            steps {
                dir('backend') {
                    sh "mvn -B test -Dtest='com/teamtime/unit/**' -Dsurefire.failIfNoSpecifiedTests=false"
                }
                dir('frontend') {
                    // Testler frontend/.env olmadan da API adresine ihtiyaç duyar (.env.example ile aynı)
                    withEnv(['VITE_API_BASE_URL=http://localhost:8085/api']) {
                        sh 'rm -rf reports && npm run test:run -- --reporter=default --reporter=junit --outputFile.junit=reports/junit.xml'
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

        stage('Integration Test') {
            environment {
                SPRING_MAIL_HOST = 'localhost'
                TEST_DB_NAME = 'teamtime_test'
            }
            steps {
                // Unit aşamasının raporları tekrar sayılmasın
                sh 'rm -rf backend/target/surefire-reports backend/target/site/jacoco backend/target/jacoco.exec'

                // Uygulama veritabanından ayrı test veritabanı (yoksa oluşturulur)
                sh '''
                    set +x   # şifre build loguna yazılmasın
                    export PGPASSWORD="$TEST_DB_PASSWORD"
                    if ! psql -h db -U "$TEST_DB_USERNAME" -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = '$TEST_DB_NAME'" | grep -q 1; then
                        createdb -h db -U "$TEST_DB_USERNAME" "$TEST_DB_NAME"
                    fi
                '''

                // Kodunda H2 adresi sabit olan sınıflar ortam değişkeniyle PostgreSQL'e
                // yönlendirilemez; bu yüzden iki grup ayrı ayrı çalıştırılır. Bir sınıftan
                // H2 ayarı kaldırılınca kendiliğinden PostgreSQL grubuna geçer.
                dir('backend') {
                    sh '''
                        set +x   # şifre build loguna yazılmasın
                        cd src/test/java
                        pg=$(grep -L 'jdbc:h2' com/teamtime/integration/*.java | sed 's/\\.java$//' | paste -sd, -)
                        h2=$(grep -l 'jdbc:h2' com/teamtime/integration/*.java | sed 's/\\.java$//' | paste -sd, -)
                        cd ../../..
                        sonuc=0

                        if [ -n "$pg" ]; then
                            echo "PostgreSQL ($TEST_DB_NAME) ile çalışan sınıflar: $pg"
                            SPRING_DATASOURCE_URL="jdbc:postgresql://db:5432/$TEST_DB_NAME" \\
                            SPRING_DATASOURCE_USERNAME="$TEST_DB_USERNAME" \\
                            SPRING_DATASOURCE_PASSWORD="$TEST_DB_PASSWORD" \\
                            SPRING_DATASOURCE_DRIVERCLASSNAME=org.postgresql.Driver \\
                            SPRING_JPA_DATABASE_PLATFORM=org.hibernate.dialect.PostgreSQLDialect \\
                                mvn -B test -Dtest="$pg" -Dsurefire.failIfNoSpecifiedTests=false || sonuc=1
                        fi

                        if [ -n "$h2" ]; then
                            echo "Kodunda H2 sabit olan sınıflar: $h2"
                            mvn -B test -Dtest="$h2" -Dsurefire.failIfNoSpecifiedTests=false || sonuc=1
                        fi

                        exit $sonuc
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
    }

    post {
        always {
            cleanWs()
        }
    }
}

// Test başarısız olunca Maven jacoco raporuna ulaşmadan durur; rapor burada ayrıca üretilir.
def yayinlaKapsam(String kimlik, String ad) {
    dir('backend') {
        sh 'if [ -f target/jacoco.exec ]; then mvn -B -q jacoco:report@report || true; fi'
    }
    recordCoverage(
        id: "${kimlik}-kapsam",
        name: ad,
        tools: [[parser: 'JACOCO', pattern: 'backend/target/site/jacoco/jacoco.xml']]
    )
}
