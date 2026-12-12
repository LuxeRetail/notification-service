# LuxeRetail – Notification Service

## Overview

The Notification Service is an event-driven microservice developed for the LuxeRetail Flash Sale platform. It consumes order events through Amazon SQS, retrieves customer contact details from the User Service, generates transactional email notifications, and stores delivery records in Amazon DynamoDB.

## Technology Stack

- Java 17
- Spring Boot
- Spring Security and JWT
- Amazon SQS
- Amazon DynamoDB
- Amazon SES
- Docker and Docker Compose
- Maven
- JUnit 5 and Mockito
- Postman

## Architecture

The service follows Hexagonal Architecture (Ports and Adapters), separating business logic from external infrastructure.

```text
Order Service
      |
      v
Amazon SQS
      |
      v
Notification Service
      |
      +--- User Service
      +--- DynamoDB
      +--- Email Delivery Adapter
```

## Features

- Event-driven notification processing
- Customer contact retrieval
- Transactional email templates
- Notification delivery tracking
- Duplicate event prevention
- Conditional database updates
- Retry handling with three maximum delivery attempts
- Dead Letter Queue support
- JWT-based role authorization
- Application health monitoring

## Supported Order Events

| Event | Template |
|---|---|
| OrderCreated | ORDER_CREATED |
| OrderReserved | ORDER_RESERVED |
| OrderReservationFailed | ORDER_FAILED |
| OrderCancelled | ORDER_CANCELLED |

## Database

Table: `notification_deliveries`

- Partition key: `event_id`
- Sort key: `channel_recipient_key`

Delivery statuses:

- PENDING
- PROCESSING
- SENT
- FAILED

## API Endpoints

| Method | Endpoint | Access |
|---|---|---|
| GET | `/actuator/health` | Public |
| GET | `/health/notification-service` | Public via Gateway |
| GET | `/api/notifications/events/{eventId}` | ADMIN / STAFF |

## Local Development

Start the required services from the infrastructure-service repository:

```bash
docker compose up -d --build user-db notification-db elasticmq user-service notification-service
```

Local development uses DynamoDB Local, ElasticMQ and simulated email delivery.
The standalone local profile connects to Notification's own DynamoDB at `http://localhost:8004`.

The SQS consumer is disabled by default. Configure a valid local User Service token and enable the consumer before processing events.

## Environment Variables

| Variable | Purpose |
|---|---|
| AWS_REGION | AWS region |
| AWS_ACCESS_KEY_ID | Local AWS access key |
| AWS_SECRET_ACCESS_KEY | Local AWS secret key |
| DYNAMODB_ENDPOINT | Local DynamoDB endpoint |
| NOTIFICATION_TABLE | Delivery table name |
| AWS_SQS_ENDPOINT | Local SQS endpoint |
| AWS_SQS_ORDER_QUEUE | Order event queue |
| USER_SERVICE_URL | User Service base URL |
| USER_SERVICE_TOKEN | User Service authentication token |
| LOCAL_JWT_SECRET | Local JWT signing secret |
| NOTIFICATION_CONSUMER_ENABLED | Enable event consumption |
| SES_FROM_EMAIL | Production sender email |
| COGNITO_ISSUER_URI | Production JWT issuer |

Never commit real credentials or authentication tokens.

## Testing

Run automated tests:

```bash
mvn test
```

### Automated Test Results

| Test Class | Passed |
|---|---|
| NotificationTemplateTest | 4/4 |
| NotificationServiceTest | 4/4 |
| NotificationControllerTest | 5/5 |
| Total | 13/13 |

### Local Integration Testing

Successfully verified:

- Application health checks
- JWT authentication and role authorization
- Customer contact retrieval
- OrderCreated and OrderReserved event processing
- Simulated email delivery
- DynamoDB delivery persistence
- Duplicate event prevention
- Three-attempt failure handling
- Dead Letter Queue routing
- Postman API testing

The Postman collection is available in [combined gateway collection](../api-gateway/api-client/collection/LuxeRetail.postman_collection.json) (open the `notification-service` folder).

## Production Deployment

The production profile supports Amazon DynamoDB, Amazon SQS, Amazon SES and Amazon Cognito integration.

Production deployment, service-to-service authentication, token renewal, SES delivery verification and crash recovery testing remain pending.

SQS uses at-least-once delivery. Duplicate external email delivery remains possible if processing fails after the email provider accepts a message but before the delivery status is persisted.

## Project

LuxeRetail Flash Sale Microservices Platform

Cloud Computing – Case Study 4

The Open University of Sri Lanka (OUSL)

## Event contract and delivery reliability

Order v1 envelopes and SQS attributes must agree on event ID, type, Order ID, schema version
and correlation ID. Unsupported/malformed events cannot create deliveries. Notifications use a
stable `(event_id, EMAIL)` idempotency key and reject attempts to reuse an event ID for a different
customer or Order. Work is claimed conditionally before contacting User or sending email.

The consumer uses a 180-second visibility timeout and a 120-second processing lease. Failed
attempts persist a retry deadline. Terminal or third-receive failures are copied to the DLQ before
source acknowledgement; failure to copy retains the source. Broker redrive after five receives
is a fallback. A crash between quarantine copy and source acknowledgement can duplicate the DLQ
copy, which is acceptable for at-least-once recovery. A provider-send/DB-commit crash can similarly
repeat external email; provider-level exactly-once delivery is not claimed.

The infrastructure communication regression checks verify duplicate suppression, quarantine,
broker persistence/recovery and compensation. Local SENT records represent simulated email.
