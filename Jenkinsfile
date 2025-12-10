pipeline {
  agent any
  tools {
    jdk 'JAVA_HOME'
  }
  environment {
    DOCKER_IMAGE       = "sns-backend"
    CONTAINER_NAME     = "sns-backend"
    JAR_FILE_NAME      = "app.jar"
    PORT               = "80"                 // 외부 포트
    INTERNAL_PORT      = "80"                 // 컨테이너 내부 포트 (server.port=80)
    REMOTE_USER        = "ec2-user"
    REMOTE_HOST        = "13.125.141.217"     // 스프링 EC2 퍼블릭 IP
    REMOTE_DIR         = "/home/ec2-user/deploy"
    SSH_CREDENTIALS_ID = "899928c6-c147-49c3-975d-7a7f3f52f431"
    SPRING_DB_URL      = "jdbc:mysql://sns-db.clssuga8kydl.ap-northeast-2.rds.amazonaws.com:3306/sns_db?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Seoul"
  }

  stages {
    stage('Checkout') {
      steps { checkout scm }
    }

    stage('Build Jar') {
      steps {
        dir('backend') {
          sh 'chmod +x gradlew'
          sh 'sed -i "s/\\r$//" gradlew || true'
          sh './gradlew bootJar -x test'
        }
      }
    }

    stage('Prepare Artifact') {
      steps {
        dir('backend') {
          sh 'cp build/libs/*.jar ${JAR_FILE_NAME}'
        }
      }
    }

    stage('Copy to Remote') {
      steps {
        sshagent (credentials: [env.SSH_CREDENTIALS_ID]) {
          sh """
            ssh -o StrictHostKeyChecking=no ${REMOTE_USER}@${REMOTE_HOST} "mkdir -p ${REMOTE_DIR}"
            scp -o StrictHostKeyChecking=no backend/${JAR_FILE_NAME} backend/Dockerfile ${REMOTE_USER}@${REMOTE_HOST}:${REMOTE_DIR}/
          """
        }
      }
    }

    stage('Remote Docker Build & Run') {
      steps {
        withCredentials([
          usernamePassword(credentialsId: 'db-cred',       usernameVariable: 'DB_USERNAME', passwordVariable: 'DB_PASSWORD'),
          string(credentialsId: 'jwt-secret',              variable: 'JWT_SECRET'),
          string(credentialsId: 'kakao-client-id',         variable: 'KAKAO_CLIENT_ID'),
          string(credentialsId: 'kakao-client-secret',     variable: 'KAKAO_CLIENT_SECRET'),
          string(credentialsId: 'google-client-id',        variable: 'GOOGLE_CLIENT_ID'),
          string(credentialsId: 'google-client-secret',    variable: 'GOOGLE_CLIENT_SECRET')
        ]) {
          sshagent (credentials: [env.SSH_CREDENTIALS_ID]) {
            // 여기서부터는 Groovy 보간 없음(보안 경고 X). 반드시 '''로 열고 EOSSH로 닫기.
            sh '''#!/bin/bash
set -e
ssh -o StrictHostKeyChecking=no ${REMOTE_USER}@${REMOTE_HOST} <<EOSSH
  set -e
  cd ${REMOTE_DIR}
  docker rm -f ${CONTAINER_NAME} || true
  docker build -t ${DOCKER_IMAGE} .
  docker run -d --name ${CONTAINER_NAME} -p ${PORT}:${INTERNAL_PORT} \
    -e SPRING_PROFILES_ACTIVE=prod \
    -e SERVER_PORT=80 \
    -e SPRING_DATASOURCE_URL="${SPRING_DB_URL}" \
    -e SPRING_DATASOURCE_USERNAME="${DB_USERNAME}" \
    -e SPRING_DATASOURCE_PASSWORD="${DB_PASSWORD}" \
    -e JWT_SECRET="${JWT_SECRET}" \
    -e JWT_EXPIRATION_IN_MS=3600000 \
    -e JWT_REFRESH_EXPIRATION_IN_MS=1209600000 \
    -e SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_KAKAO_CLIENT_ID="${KAKAO_CLIENT_ID}" \
    -e SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_KAKAO_CLIENT_SECRET="${KAKAO_CLIENT_SECRET}" \
    -e SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_GOOGLE_CLIENT_ID="${GOOGLE_CLIENT_ID}" \
    -e SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_GOOGLE_CLIENT_SECRET="${GOOGLE_CLIENT_SECRET}" \
    ${DOCKER_IMAGE}
EOSSH
'''
          }
        }
      }
    }
  }

  post {
    always { cleanWs() }
  }
}
