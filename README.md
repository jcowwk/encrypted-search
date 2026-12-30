# encrypted-search

암호화해서 저장한 생년월일을 연령대로 검색하는 방식들을 비교하는 프로젝트입니다. 가짜 데이터만 사용합니다.

- Java 21, Spring Boot 3, JdbcTemplate, Spring Batch, PostgreSQL 16, JUnit 5, Prometheus, Grafana

## 측정 결과

회원 10만 명, 힙 512MB, 한 페이지 100명

| 방식 | 인원 많은 연령대(40대) 첫 페이지 | 인원 많은 연령대(40대) 마지막 페이지 | 인원 적은 연령대(90대 이상) 마지막 페이지 | 동시 요청 5개일 때 앱 힙 최고 |
|---|---|---|---|---|
| pgcrypto | 0.107초 | 8.747초 | 9.992초 | 약 114MB |
| memory | 0.315초 | 0.470초 | 0.277초 | 456MB |
| offset | 0.008초 | 0.750초 | 0.765초 | 137MB |
| keyset | 0.006초 | 0.391초 | 0.358초 | 151MB |
| hmac | 0.007초 | 0.093초 | 0.012초 | 153MB |

- 응답 시간은 하나씩 호출한 5회(pgcrypto 3회)의 중앙값
- 힙은 40대 마지막 페이지를 동시에 5개씩, 방식마다 약 20초 호출한 1회 결과
- 개인 노트북에서 측정해 환경에 따라 달라질 수 있음

![회원 10만 명에서 다섯 방식을 차례로 호출한 Grafana 화면](docs/grafana-100000.png)

왼쪽부터 memory, keyset, offset, hmac, pgcrypto 순서로 호출

## 1. Docker와 DB 켜기

Java 21과 Docker가 필요합니다. Docker Desktop을 켠 뒤 실행합니다.

```bash
docker compose down -v
docker compose up -d
```

`down -v`는 이 프로젝트 DB에 저장한 데이터를 모두 지웁니다. 회원 수나 키를 바꿀 때도 DB를 비우고 다시 시작합니다.

## 2. 앱 켜기

키는 환경변수로만 받습니다. 저장한 데이터는 넣을 때 쓴 키로만 읽을 수 있으므로, 앱과 백필은 키를 만든 터미널에서 실행합니다.

```bash
export ENC_KEY=$(openssl rand -base64 32)
export HMAC_KEY=$(openssl rand -base64 32)
./gradlew bootJar
java -Xmx512m -Xlog:gc -jar build/libs/encrypted-search-0.0.1-SNAPSHOT.jar --app.seed.count=100000
```

`member_aes에 가짜 회원 100000명을 넣었습니다.`가 나오면 준비가 끝난 것입니다. `[gc]` 줄은 앱이 메모리를 정리한 기록입니다.

## 3. 검색 방식 비교하기

앱은 켜 두고, 다른 터미널에서 실행합니다. 다섯 가지 방식을 5번씩 호출해 상태 코드와 걸린 시간을 보여 줍니다.

```bash
AGE=FORTIES
PAGE=1
for M in pgcrypto memory offset keyset hmac; do
  for i in 1 2 3 4 5; do
    curl -s -o /dev/null -w "$M %{http_code} %{time_total}s\n" "http://localhost:8080/$M/members?ageGroups=$AGE&page=$PAGE&size=100"
  done
done
```

`AGE`와 `PAGE`를 바꿔 가며 비교합니다. 처음 몇 번은 앱이 준비되는 시간이 섞여 느릴 수 있습니다.

| 조건 | `AGE` | 첫 페이지 | 다음 페이지 | 마지막 페이지 |
|---|---|---|---|---|
| 인원이 많은 40대 | `FORTIES` | 1 | 2 | 인원수 ÷ 100을 올림 |
| 인원이 적은 90대 이상 | `NINETIES_AND_OVER` | 1 | 2 | 인원수 ÷ 100을 올림 |

인원수와 실제 검색 결과는 이렇게 확인합니다.

```bash
curl "http://localhost:8080/keyset/members/count?ageGroups=FORTIES"
curl "http://localhost:8080/keyset/members?ageGroups=FORTIES&page=1&size=100"
```

주소의 `keyset` 자리에 검색 방식을 넣습니다.

| 값 | 방식 |
|---|---|
| `pgcrypto` | DB에서 복호화 |
| `memory` | 전부 읽어 앱에서 복호화 |
| `offset` | OFFSET으로 나눠 읽어 앱에서 복호화 |
| `keyset` | 마지막 id 다음부터 나눠 읽어 앱에서 복호화 |
| `hmac` | 출생 연도 HMAC으로 고른 후보만 앱에서 복호화 |

## 4. 기존 회원의 HMAC 백필하기

HMAC 검색을 도입하면 이미 가입한 회원의 값도 따로 채워야 합니다. 이 상황을 만들어, 백필이 중간에 실패해도 이어서 처리되는지 확인합니다. 회원 10만 명을 넣은 상태에서 앱을 `Ctrl+C`로 끄고 같은 터미널에서 실행합니다.

HMAC을 모두 비우고, 50,500번 회원의 암호문을 일부러 망가뜨립니다. 원래 값은 `batch_answer`에 남겨 둡니다.

```bash
DB="docker exec encrypted-search-postgres psql -U local -d encsearch"
$DB -c "create table batch_answer as select * from member_aes"
$DB -c "update member_aes set birth_year_hmac = null"
$DB -c "update member_aes set birth_date_enc = decode('00', 'hex') where id = 50500"
```

백필을 실행합니다. 중간에 실패하는 것이 정상입니다.

```bash
java -Xmx512m -jar build/libs/encrypted-search-0.0.1-SNAPSHOT.jar --spring.profiles.active=batch run=1
```

암호문을 되돌리고 같은 `run` 값으로 다시 실행하면, 실패한 곳부터 이어서 채웁니다.

```bash
$DB -c "update member_aes m set birth_date_enc = a.birth_date_enc from batch_answer a where m.id = a.id and m.id = 50500"
java -Xmx512m -jar build/libs/encrypted-search-0.0.1-SNAPSHOT.jar --spring.profiles.active=batch run=1
```

실행마다 읽고 저장한 수와, 원래 값과 다른 회원 수를 확인합니다. 다른 회원은 0명이어야 합니다.

```bash
$DB -c "select status, read_count, write_count from batch_step_execution order by step_execution_id"
$DB -c "select count(*) from member_aes m join batch_answer a using (id) where m.birth_year_hmac is distinct from a.birth_year_hmac"
$DB -c "drop table batch_answer"
```

완료된 백필을 처음부터 다시 실행하려면 `run` 값을 바꿉니다.

## 5. 그래프로 보기 (Prometheus, Grafana)

앱을 8080 포트로 켜 둔 상태에서 실행합니다.

```bash
docker compose --profile monitoring up -d
```

http://localhost:3000/d/encrypted-search 에서 힙 메모리, 방식별 응답 시간, GC로 멈춘 시간, DB 커넥션을 봅니다.

한 번만 호출하면 그래프에 잘 보이지 않으므로, 20초 동안 5개씩 동시에 호출합니다. `M`을 바꿔 가며 비교합니다.

```bash
(
  M=memory
  END=$((SECONDS + 20))
  while [ $SECONDS -lt $END ]; do
    for i in 1 2 3 4 5; do
      curl -s -o /dev/null "http://localhost:8080/$M/members?ageGroups=FORTIES&page=221&size=100" &
    done
    wait
  done
)
```

`page=221`은 회원이 10만 명일 때 40대의 마지막 페이지입니다. 그래프에는 아직 치우지 않은 메모리도 포함되므로, 톱니 모양의 바닥 높이를 비교합니다.

끝나면 두 프로그램만 끕니다.

```bash
docker compose --profile monitoring stop prometheus grafana
```

## 테스트 코드

```bash
./gradlew test
```

## 자동 측정

비어 있는 DB에서 실행하면 회원을 넣고 방식별 시간과 메모리를 표로 보여 줍니다. `benchmark-app`은 앱에서 복호화하는 방식을, `benchmark`는 `pgcrypto`를 측정합니다.

```bash
java -Xmx512m -jar build/libs/encrypted-search-0.0.1-SNAPSHOT.jar --spring.profiles.active=benchmark-app --app.seed.count=10000
```
