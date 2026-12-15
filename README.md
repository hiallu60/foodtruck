# 오후 트럭
VS Code에서 이 폴더를 열고 PowerShell로 `.\run.bat` 실행 후 이번 실행에 쓸 PIN을 입력합니다. 다른 PC에는 JDK 21이 필요합니다.
손님 http://localhost:8080/ · 운영자 http://localhost:8080/admin

운영자 화면은 4초마다 변경을 확인합니다. 미접수와 조리중 탭에서는 각각 맨 앞 주문만 처리합니다. 완료 탭과 날짜별 내역은 조회 전용입니다. 영업 종료 후 미처리 주문은 그대로 남으며 당일 재개하면 처리 가능합니다. 주문 내역은 서울 날짜 기준이며 영업 종료 후에도 조회됩니다. 가격은 Truck.java의 seed에서 정하며 첫 실행에만 반영됩니다. 로컬 DB는 data/에 저장됩니다. 실제 결제는 없습니다.

손님은 현재 브라우저의 30일 쿠키로 오늘·어제 주문과 미처리 주문을 확인합니다. 쿠키 삭제 시 번호 조회만 가능합니다. 화면이 보일 때 5초마다 상태를 확인합니다. 취소는 해당 브라우저의 당일 모바일 미접수 주문만 영업 중 가능합니다. 판매 수량과 매출은 완료 기준입니다.
메뉴 사진은 HTTPS 주소 또는 1MB 이하 JPG/PNG 파일을 사용합니다. 파일은 DB에 저장됩니다. 소스를 변경한 뒤에는 기존 서버를 종료하고 .\run.bat build 로 실행하세요.

## EC2
JDK 21로 gradlew.bat bootJar 실행 후 build/libs의 plain이 아닌 jar를 EC2에 전송합니다. EC2에서 다음을 실행합니다.
```bash
export DB_HOST='RDS엔드포인트'
export DB_USER=admin
read -rs -p 'DB password: ' DB_PASSWORD
export DB_PASSWORD
read -rs -p 'Admin PIN: ' ADMIN_PIN
export ADMIN_PIN
java -jar foodtruck-0.0.6-SNAPSHOT.jar --spring.profiles.active=rds
```
RDS의 초기 DB 이름은 foodtruck입니다. H2 데이터는 RDS로 복사되지 않습니다. 시연용 간단 인증만 적용했으므로 테스트 IP로 접근을 제한하고 공개 운영 전 HTTPS와 인증 보강이 필요합니다.
