# Architecture Decision Records


| ADR | Decision |
|---|---|
| [ADR001](ADR001.md) | Web application architecture (React, surfaces, offline cache, PWA) |
| [ADR002](ADR002.md) | Six microservices in a monorepo |
| [ADR003](ADR003.md) | Java 25 and Spring Boot 4 for the backend services |
| [ADR004](ADR004.md) | Clean Architecture in every service, enforced by ArchUnit |
| [ADR005](ADR005.md) | Contract-first integration with OpenAPI, AsyncAPI and JSON Schema |
| [ADR006](ADR006.md) | PostgreSQL with a schema and a user per service |
| [ADR007](ADR007.md) | MQTT with Eclipse Mosquitto as the message broker |
| [ADR008](ADR008.md) | Local environment with Docker Compose and a Gradle version catalog |
| [ADR009](ADR009.md) | Git workflow with task branches and pull requests |
| [ADR010](ADR010.md) | Edge hub with a local broker, a SQLite outbox and acknowledged delivery |
| [ADR011](ADR011.md) | `MatchCompleted` event published by match through a transactional outbox |
| [ADR012](ADR012.md) | Game type, tournament link and tenant carried by match events |
| [ADR013](ADR013.md) | Kiosk and console served by the venue hub |
| [ADR014](ADR014.md) | Cloud broker with one certificate per hub |
| [ADR015](ADR015.md) | Several copies of the match service: shared subscription and one lock per match |
| [ADR016](ADR016.md) | `MatchCompleted` through SNS and SQS on AWS, with a dead letter queue per service |
| [ADR017](ADR017.md) | Live score shared between the copies of match with Postgres `NOTIFY` |
| [ADR018](ADR018.md) | The platform on AWS: ECS on EC2, load balancer, RDS, broker on EC2, no NAT |
| [ADR019](ADR019.md) | Deploy from GitHub Actions with OIDC |
