# HTTP API сервиса найма

Базовый путь — `/api`. Запросы с телом и обычные ответы используют JSON в UTF-8. Поля записываются в camelCase, роли, решения и статусы — строчными буквами. Время истории — ISO 8601 в UTC. ID — строки. При создании ID возвращается в поле `id`.

Передайте `X-Role: recruiter` для рекрутера либо `X-Role: company` и `X-Company-Id` с ID существующей компании. Компания берётся из заголовка. Принадлежность объектов, допустимость переходов и область видимости результатов проверяет реализация `HiringService`.

## Подключение и проверка

Сборка и тестирование: `mvn clean verify` на JDK 17. HTTP-тесты запускают сервер на свободном локальном порту и передают ему тестовый сервис.

В точке сборки приложения передайте готовый экземпляр `HiringService` в HTTP-адаптер:

```java
var address = new java.net.InetSocketAddress("127.0.0.1", 8080);
var server = ru.team.hiring.http.HiringHttpServer.create(address, hiringService);
server.start();
// При остановке приложения вызовите server.stop(0).
```

Следующие примеры предназначены для сервера с подключёнными сервисом и БД. Для краткости определите в Bash или Zsh:

```sh
api() {
  local role="$1" method="$2" api_path="$3"
  shift 3
  local headers=(-H "X-Role: $role")
  if [ "$role" = company ]; then headers+=(-H "X-Company-Id: ${API_COMPANY_ID:-C1}"); fi
  curl -sS -X "$method" "http://127.0.0.1:8080/api$api_path" "${headers[@]}" "$@"
}
```

## Вакансии, кандидаты и подбор

Примеры показывают одну компанию, одну вакансию и одного кандидата. ID в примерах условны. При повторении подставьте ID из ответов создания.

```sh
api company POST /vacancies --json '{"title":"Java-разработчик","specialization":"Java","minExperienceYears":3,"salaryBudgetMax":200000}'
# 201
# {"id":"V1","companyId":"C1","title":"Java-разработчик","specialization":"Java","minExperienceYears":3,"salaryBudgetMax":200000,"status":"open"}

api recruiter GET /vacancies
# 200
# [{"id":"V1","companyId":"C1","title":"Java-разработчик","specialization":"Java","minExperienceYears":3,"salaryBudgetMax":200000,"status":"open"}]

api company GET /vacancies/V1
# 200 — тот же объект вакансии, что в ответе создания.

api recruiter POST /candidates --json '{"name":"Иван","specialization":"Java","experienceYears":4,"salaryExpectation":180000}'
# 201
# {"id":"K1","name":"Иван","specialization":"Java","experienceYears":4,"salaryExpectation":180000}

api recruiter GET /candidates/K1
# 200 — тот же объект кандидата, что в ответе создания.

api recruiter GET /vacancies/V1/matches
# 200
# [{"candidate":{"id":"K1","name":"Иван","specialization":"Java","experienceYears":4,"salaryExpectation":180000},"score":3,"criteria":[{"criterion":"specialization","passed":true,"explanation":"Специализации совпадают"},{"criterion":"experience","passed":true,"explanation":"4 года при минимуме 3"},{"criterion":"salary","passed":true,"explanation":"180000 в пределах бюджета 200000"}]}]
```

## Доступ к чужой вакансии

На тестовых данных с существующими компаниями C1 и C2 запросите одну и ту же вакансию V1, принадлежащую C1. Параметр `-i` покажет HTTP-статус вместе с ответом.

```sh
API_COMPANY_ID=C1 api company GET /vacancies/V1 -i
# 200, карточка V1 с companyId равным C1
API_COMPANY_ID=C2 api company GET /vacancies/V1 -i
# 403, JSON с полем error
```

## Кандидатуры, решения и история

```sh
api recruiter POST /applications --json '{"vacancyId":"V1","candidateId":"K1"}'
# 201
# {"id":"A1","vacancyId":"V1","candidateId":"K1","status":"proposed"}

api company GET /vacancies/V1/applications
# 200
# [{"application":{"id":"A1","vacancyId":"V1","candidateId":"K1","status":"proposed"},"candidate":{"id":"K1","name":"Иван","specialization":"Java","experienceYears":4,"salaryExpectation":180000}}]

api company POST /applications/A1/confirm-offer
# 409 при попытке подтвердить из proposed
# {"error":"Подтвердить офер можно только после принятия кандидатуры"}

api company POST /applications/A1/decision --json '{"decision":"accept"}'
# 200
# {"id":"A1","vacancyId":"V1","candidateId":"K1","status":"accepted"}

api company POST /applications/A1/confirm-offer
# 200
# {"id":"A1","vacancyId":"V1","candidateId":"K1","status":"offer_confirmed"}
```

Для независимой проверки отказа возьмите другую предложенную кандидатуру:

```sh
api company POST /applications/A2/decision --json '{"decision":"reject","reason":"Позиция требует другого опыта"}'
# 200
# {"id":"A2","vacancyId":"V1","candidateId":"K2","status":"rejected"}

api company GET /applications/A2/history
# 200
# [{"id":"H1","applicationId":"A2","fromStatus":null,"toStatus":"proposed","actorRole":"recruiter","changedAt":"2026-01-01T10:00:00Z","reason":null},{"id":"H2","applicationId":"A2","fromStatus":"proposed","toStatus":"rejected","actorRole":"company","changedAt":"2026-01-01T10:05:00Z","reason":"Позиция требует другого опыта"}]
```

## Релокация, выход и сводка

```sh
api recruiter GET /applications/A1/checklist
# 200
# [{"id":"I1","applicationId":"A1","itemName":"разрешение на работу","completed":false},{"id":"I2","applicationId":"A1","itemName":"виза","completed":false},{"id":"I3","applicationId":"A1","itemName":"жильё","completed":false},{"id":"I4","applicationId":"A1","itemName":"первичное обустройство","completed":false}]

api recruiter POST /applications/A1/start
# 200
# {"id":"A1","vacancyId":"V1","candidateId":"K1","status":"started"}

api recruiter POST /vacancies/V1/close
# 200
# {"id":"V1","companyId":"C1","title":"Java-разработчик","specialization":"Java","minExperienceYears":3,"salaryBudgetMax":200000,"status":"closed"}

api recruiter PUT /applications/A1/checklist/I1 --json '{"completed":true}'
# 200
# {"id":"I1","applicationId":"A1","itemName":"разрешение на работу","completed":true}

api company GET /analytics
# 200 (пример с A1 и A2)
# {"vacancies":{"open":0,"closed":1},"applications":{"proposed":0,"accepted":0,"rejected":1,"offer_confirmed":0,"started":1}}
```

## Проверка сохранности после перезапуска

После выхода кандидата и отметки пункта чек-листа сохраните оба ответа. Укажите фактический ID кандидатуры. Для сравнения JSON понадобится `jq`.

```sh
application_id=A1
snapshot_dir=$(mktemp -d)
snapshot() {
  local phase="$1" resource
  for resource in history checklist; do
    api recruiter GET "/applications/$application_id/$resource" --fail \
      -o "$snapshot_dir/$phase-$resource.raw" || return 1
    jq -eS 'select(type == "array" and length > 0) | sort_by(.id)' \
      "$snapshot_dir/$phase-$resource.raw" > "$snapshot_dir/$phase-$resource.json" || return 1
  done
}
snapshot before
```

Остановите сервер и запустите его с той же базой данных без повторной загрузки исходных данных. В прежней сессии терминала выполните:

```sh
snapshot after &&
  diff -u "$snapshot_dir/before-history.json" "$snapshot_dir/after-history.json" &&
  diff -u "$snapshot_dir/before-checklist.json" "$snapshot_dir/after-checklist.json"
```

Ожидаемый результат — обе команды `diff` завершаются с кодом 0 и ничего не выводят. Сравнение учитывает все поля, включая время переходов и отметки выполнения.

## Ошибки

Ответ имеет форму `{"error":"Описание причины"}`. Неверный формат полей или заголовков даёт 400, действие чужой роли или доступ к чужой вакансии — 403, неизвестный объект — 404, повторное предложение или недопустимый переход — 409. Для известного пути с неподдерживаемым HTTP-методом возвращается 405 и заголовок `Allow`.

## Дополнительные операции

При реализации соответствующих методов сервиса доступны:

```sh
api recruiter GET /vacancies/V1/applications/export
# 200, text/csv; скачиваемый файл applications.csv со строками кандидатур и их статусами.

api company GET /analytics/vacancies
# 200
# [{"vacancyId":"V1","applicationCount":2}]
```
