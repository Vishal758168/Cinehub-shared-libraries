// vars/ciPipeline.groovy
def call(String dockerBase) {
  node {
    try {
      stage('Checkout') {
        checkout scm
      }

      stage('Build Images') {
        sh "docker-compose build --pull --no-cache"
      }

      stage('Push Images') {
        withCredentials([usernamePassword(credentialsId: 'dockerhub_creds', usernameVariable: 'DH_USER', passwordVariable: 'DH_PASS')]) {
          sh 'echo $DH_PASS | docker login -u $DH_USER --password-stdin'
        }
        // tag & push backend
        sh "docker tag cinehub-backend ${dockerBase}-backend:${env.BUILD_NUMBER}"
        sh "docker push ${dockerBase}-backend:${env.BUILD_NUMBER}"
        // tag & push frontend
        sh "docker tag cinehub-frontend ${dockerBase}-frontend:${env.BUILD_NUMBER}"
        sh "docker push ${dockerBase}-frontend:${env.BUILD_NUMBER}"
      }

      stage('Deploy to EC2') {
        sshagent(['ec2_ssh']) {
          def remote = "${env.EC2_USER ?: 'ubuntu'}@${env.EC2_HOST}"
          sh """
            ssh -o StrictHostKeyChecking=no ${remote} '
              docker pull ${dockerBase}-backend:${env.BUILD_NUMBER} || true &&
              docker pull ${dockerBase}-frontend:${env.BUILD_NUMBER} || true &&
              docker stop cinehub-backend || true &&
              docker rm cinehub-backend || true &&
              docker run -d --name cinehub-backend -p 5000:5000 --restart unless-stopped ${dockerBase}-backend:${env.BUILD_NUMBER} &&
              docker stop cinehub-frontend || true &&
              docker rm cinehub-frontend || true &&
              docker run -d --name cinehub-frontend -p 80:80 --restart unless-stopped ${dockerBase}-frontend:${env.BUILD_NUMBER}
            '
          """
        }
      }
    } catch (err) {
      error "Pipeline failed: ${err}"
    }
  }
}

