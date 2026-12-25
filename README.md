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
Live event streams (`text/event-stream`) are judged by their status alone, because they never end.

## Run

**Without MySQL:** run `LocalPulseWatchApplication` (in `src/test/java`) from the IDE, or `mvnw spring-boot:test-run`.
It uses an in-memory H2 database, so data is lost on shutdown.

**With MySQL 8.4:** create the database and user, then run `PulseWatchApplication`. Flyway creates the tables.

```sql
CREATE DATABASE pulsewatch CHARACTER SET utf8mb4;
CREATE USER 'pulsewatch'@'localhost' IDENTIFIED BY '<your password>';
GRANT ALL PRIVILEGES ON pulsewatch.* TO 'pulsewatch'@'localhost';
```

Then open <http://localhost:8080> for the dashboard, where you can register APIs and watch their checks and incidents.
Paste a cURL command there, for example from Postman, to fill in the URL, method and headers.

## Settings

| Environment variable                              | Default                                  | Purpose                                          |
| ------------------------------------------------- | ---------------------------------------- | ------------------------------------------------ |
| `SERVER_ADDRESS`                                  | `127.0.0.1`                              | Only this computer can connect; see Hosting      |
| `PORT`                                            | 8080                                     |                                                  |
| `LOGIN_USERNAME`                                  | `admin`                                  |                                                  |
| `LOGIN_PASSWORD`                                  | (empty)                                  | At least 12 characters; empty turns the login off |
| `DB_URL`                                          | `jdbc:mysql://localhost:3306/pulsewatch` |                                                  |
| `DB_USERNAME`                                     | `pulsewatch`                             |                                                  |
| `DB_PASSWORD`                                     | (empty)                                  |                                                  |
| `ENCRYPTION_KEY`                                  | (empty)                                  | Encrypts login headers; required to save any     |
| `ALERT_EMAILS`                                    | (empty)                                  | Comma-separated recipients; empty turns email off |
| `ALERT_FROM`                                      | (empty)                                  | Sender address, required with `ALERT_EMAILS`     |
| `SPRING_MAIL_HOST`                                | (empty)                                  | SMTP server, required with `ALERT_EMAILS`        |
| `SPRING_MAIL_PORT`                                | 25                                       | Usually 587                                      |
| `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`    | (empty)                                  | SMTP login                                       |
| `PULSEWATCH_INCIDENTS_FAILURETHRESHOLD`           | 3                                        | Failures in a row that open an incident          |
| `PULSEWATCH_ENGINE_WORKERS`                       | 10                                       | Checks that can run at the same time             |

`ENCRYPTION_KEY` is 32 random bytes in Base64. Create one in PowerShell and keep it safe: without it, saved headers
cannot be read and must be entered again.

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

## API

| Request                                   | Purpose                                            |
| ----------------------------------------- | -------------------------------------------------- |
| `POST /api/v1/monitors`                   | Register an endpoint                               |
| `GET /api/v1/monitors`                    | List monitors                                      |
| `GET /api/v1/monitors/{id}`               | Get one monitor                                    |
| `PUT /api/v1/monitors/{id}`               | Edit a monitor; send every field                   |
| `PUT /api/v1/monitors/{id}/enabled`       | Pause or resume with `{"enabled": false}`          |
| `DELETE /api/v1/monitors/{id}`            | Delete a monitor and its history                   |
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
| `headers`         | no       | none    | up to 20 header names and values |

Header values are encrypted in the database and never returned; responses only list `headerNames`. When editing,
`null` as a value keeps the saved one, a header left out is removed, and leaving out `headers` changes none of them.
Values must be entered again when the URL moves to another server.

## Test

`mvnw test`, or run `postman/PulseWatch.postman_collection.json` against a running app.

## Hosting

The `Dockerfile` builds an image that accepts connections from other computers. In that case PulseWatch:

- does not start without `LOGIN_PASSWORD`
- does not check private addresses, so a monitor cannot be used to reach the network behind the server

Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `LOGIN_PASSWORD` and `ENCRYPTION_KEY` in the hosting platform, never in this
repository. For a database reached over the internet, end `DB_URL` with `?sslMode=VERIFY_IDENTITY`. Use a long, random
password and serve PulseWatch over HTTPS, because login attempts are not limited.

`render.yaml` sets PulseWatch up on Render's free plan with a MySQL-compatible database such as TiDB Cloud Starter. That plan
blocks the SMTP ports 25, 465 and 587, so email alerts need a mail provider that accepts port 2525.

The host must keep the application running: nothing is checked while it is asleep. `/login` answers without a login, so it
works as the health check path. Check history grows without limit.
