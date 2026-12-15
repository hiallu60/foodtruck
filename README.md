# 오후 트럭
VS Code에서 이 폴더를 열고 PowerShell로 `powershell -File .\run.ps1` 실행 후 이번 실행에 쓸 PIN을 입력합니다. 다른 PC에는 JDK 21이 필요합니다.
손님 http://localhost:8080/ · 운영자 http://localhost:8080/admin

운영자 화면의 조회 버튼으로 모바일 주문을 확인합니다. 주문 내역은 서울 날짜 기준이며 영업 종료 후에도 조회됩니다. 가격은 Truck.java의 seed에서 정하며 첫 실행에만 반영됩니다. 로컬 DB는 data/에 저장됩니다. 실제 결제는 없습니다.

## EC2
JDK 21로 gradlew.bat bootJar 실행 후 build/libs의 plain이 아닌 jar를 EC2에 전송합니다. EC2에서 다음을 실행합니다.
```bash
export DB_HOST='RDS엔드포인트'
export DB_USER=admin
read -rs -p 'DB password: ' DB_PASSWORD
export DB_PASSWORD
read -rs -p 'Admin PIN: ' ADMIN_PIN
export ADMIN_PIN
java -jar foodtruck-0.0.1-SNAPSHOT.jar --spring.profiles.active=rds
```
RDS의 초기 DB 이름은 foodtruck입니다. H2 데이터는 RDS로 복사되지 않습니다. 시연용 간단 인증만 적용했으므로 테스트 IP로 접근을 제한하고 공개 운영 전 HTTPS와 인증 보강이 필요합니다.
