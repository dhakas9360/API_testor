# PulseWatch

API monitoring and failure detection platform. Spring Boot 4.2, Java 17+, MySQL, Flyway.

## How it works

1. **Monitor:** you register an endpoint.
2. **Engine:** every second it picks up the monitors that are due and sends each one a request. The schedule is in the
   database, so it survives restarts and several running instances share the work.
3. **Incident:** 3 failed checks in a row open an incident. The next successful check resolves it.
4. **Notification:** opening and resolving each queue an email per recipient. Failed emails are retried
   after 1, 2, 4 and 8 minutes, then marked `FAILED`.

A check fails on an unexpected status code, a connection error or a timeout. Redirects are not followed.

## Run

**Without MySQL:** run `LocalPulseWatchApplication` (in `src/test/java`) from the IDE, or `mvnw spring-boot:test-run`.
It uses an in-memory H2 database, so data is lost on shutdown.

**With MySQL 8.4:** create the database and user, then run `PulseWatchApplication`. Flyway creates the tables.

```sql
CREATE DATABASE pulsewatch CHARACTER SET utf8mb4;
CREATE USER 'pulsewatch'@'localhost' IDENTIFIED BY '<your password>';
GRANT ALL PRIVILEGES ON pulsewatch.* TO 'pulsewatch'@'localhost';
```

## Settings

| Environment variable                              | Default                                  | Purpose                                          |
| ------------------------------------------------- | ---------------------------------------- | ------------------------------------------------ |
| `DB_URL`                                          | `jdbc:mysql://localhost:3306/pulsewatch` |                                                  |
| `DB_USERNAME`                                     | `pulsewatch`                             |                                                  |
| `DB_PASSWORD`                                     | (empty)                                  |                                                  |
| `ALERT_EMAILS`                                    | (empty)                                  | Comma-separated recipients; empty turns email off |
| `ALERT_FROM`                                      | (empty)                                  | Sender address, required with `ALERT_EMAILS`     |
| `SPRING_MAIL_HOST`                                | (empty)                                  | SMTP server, required with `ALERT_EMAILS`        |
| `SPRING_MAIL_PORT`                                | 25                                       | Usually 587                                      |
| `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`    | (empty)                                  | SMTP login                                       |
| `PULSEWATCH_INCIDENTS_FAILURETHRESHOLD`           | 3                                        | Failures in a row that open an incident          |
| `PULSEWATCH_ENGINE_WORKERS`                       | 10                                       | Checks that can run at the same time             |

## API

| Request                                   | Purpose                                            |
| ----------------------------------------- | -------------------------------------------------- |
| `POST /api/v1/monitors`                   | Register an endpoint                               |
| `GET /api/v1/monitors`                    | List monitors                                      |
| `GET /api/v1/monitors/{id}`               | Get one monitor                                    |
| `GET /api/v1/monitors/{id}/checks`        | Latest checks, newest first (`limit`, 50 by default) |
| `GET /api/v1/incidents`                   | Latest incidents, newest first (`openOnly`, `limit`) |

Fields for registering:

| Field             | Required | Default | Allowed                          |
| ----------------- | -------- | ------- | -------------------------------- |
| `name`            | yes      |         | up to 100 characters             |
| `url`             | yes      |         | full http(s) URL, no credentials |
| `method`          | no       | `GET`   | `GET`, `HEAD`                    |
| `expectedStatus`  | no       | `200`   | 100 to 599                       |
| `intervalSeconds` | no       | `60`    | 60 to 86400                      |
| `timeoutMs`       | no       | `5000`  | 100 to 30000                     |

## Test

`mvnw test`, or run `postman/PulseWatch.postman_collection.json` against a running app.

## Before hosting it

There is no login yet, and monitors may point at internal addresses. Add authentication and block private
networks before other people can reach it. Check history also grows without limit.
