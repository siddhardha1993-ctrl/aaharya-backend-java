pipeline {
  agent { label 'java21-docker' }
  options {
    timestamps()
    timeout(time: 40, unit: 'MINUTES')
    disableConcurrentBuilds()
    skipDefaultCheckout(true)
  }
  stages {
    stage('Checkout') {
      steps { checkout scm }
    }
    stage('Verify Java and Maven') {
      steps {
        sh 'java -version'
        sh 'mvn -version'
      }
    }
    stage('Compile and unit tests') {
      steps { sh 'mvn -B -ntp clean verify -DskipITs' }
    }
    stage('PostgreSQL integration tests') {
      steps { sh 'mvn -B -ntp -Pintegration verify' }
    }
  }
  post {
    always {
      junit testResults: '**/target/surefire-reports/*.xml,**/target/failsafe-reports/*.xml', allowEmptyResults: true
      archiveArtifacts artifacts: '**/target/*.jar', allowEmptyArchive: true, fingerprint: true
    }
  }
}
