# LuxeRetail – Notification Service

## Overview

The Notification Service is an event-driven microservice developed for the LuxeRetail Flash Sale platform. It consumes order events through Amazon SQS, retrieves customer contact details from the User Service, generates transactional email notifications, and stores delivery records in Amazon DynamoDB.

## Technology Stack

- Java 17
- Spring Boot
- Spring Security and JWT
- Amazon Cognito
- Amazon SQS
- Amazon DynamoDB
- Amazon SES
- Amazon EC2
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
      +--- Amazon Cognito (M2M Authentication)
      +--- User Service (Customer Contact Retrieval)
      +--- DynamoDB (Delivery Persistence)
      +--- Email Delivery Adapter
               |
               +--- Amazon SES
               +--- Simulated Email
```

## Features

- Event-driven notification processing
- Versioned order event validation
- Customer contact retrieval and validation
- Transactional email templates
- Notification delivery tracking
- Duplicate event prevention
- Conditional database updates
- Processing lease and recovery handling
- Retry handling with three maximum delivery attempts
- Dead Letter Queue support
- Cognito M2M authentication
- Access token caching and automatic renewal
- Production JWT validation
- Role-based API authorization
- Configurable SES and simulated email delivery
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

- Partition key: `event_id` (String)
- Sort key: `channel_recipient_key` (String)

The current email idempotency key is `(event_id, EMAIL)`.

### Delivery Statuses

| Status | Description |
|---|---|
| PENDING | Notification awaiting processing |
| PROCESSING | Notification claimed by a worker |
| SENT | Email provider accepted the request or simulated delivery completed |
| FAILED | Notification delivery attempt failed |

### Database Provisioning

Database schema history is maintained in:

- `db/migration/V001__baseline.json`
- `db/migration/V002__uncertain_delivery_reconciliation.json`

V001 defines the baseline DynamoDB table and key schema.

V002 documents uncertain delivery reconciliation behavior.
No existing key changes or data backfill are required by V002.

Local automatic table creation is controlled by
`app.dynamodb.auto-create-tables`.

Production database provisioning must be completed
before enabling the notification consumer.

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

Local authentication uses `USER_SERVICE_TOKEN`. Production authentication uses Cognito M2M client credentials instead.

## Environment Variables

| Variable | Purpose |
|---|---|
| SPRING_PROFILES_ACTIVE | Application profile: local or prod |
| AWS_REGION | AWS region; production defaults to ap-southeast-2 |
| AWS_ACCESS_KEY_ID | Local AWS access key only |
| AWS_SECRET_ACCESS_KEY | Local AWS secret key only |
| DYNAMODB_ENDPOINT | Local DynamoDB endpoint |
| NOTIFICATION_TABLE | Delivery table name |
| AWS_SQS_ENDPOINT | Local SQS endpoint |
| AWS_SQS_ORDER_QUEUE | Order event queue name |
| USER_SERVICE_URL | User Service base URL |
| USER_SERVICE_TOKEN | Local User Service authentication token only |
| LOCAL_JWT_SECRET | Local JWT signing secret |
| NOTIFICATION_CONSUMER_ENABLED | Enable event consumption; default false |
| NOTIFICATION_EMAIL_MODE | Production email mode: ses or mock |
| SES_FROM_EMAIL | Verified sender email for SES mode |
| COGNITO_ISSUER_URI | Production Cognito JWT issuer |
| COGNITO_USER_CLIENT_ID | Authorized user-facing Cognito app client ID |
| COGNITO_TOKEN_URL | Cognito M2M OAuth token endpoint |
| COGNITO_CLIENT_ID | Notification M2M app client ID |
| COGNITO_CLIENT_SECRET | Notification M2M client secret |
| COGNITO_SCOPE | Required customer lookup scope |

Never commit real credentials, client secrets or authentication tokens.

Production AWS access must use the EC2 runtime IAM role rather than hardcoded AWS access keys.

## Testing

Run automated tests:

```bash
mvn test
```

Alternatively, run tests using Docker:

```powershell
docker run --rm `
  -v "${PWD}:/app" `
  -v notification-maven-cache:/root/.m2 `
  -w /app `
  maven:3.9-eclipse-temurin-17 `
  mvn -B -ntp clean test
```

### Automated Test Results

| Test Class | Passed |
|---|---|
| NotificationTemplateTest | 4/4 |
| NotificationServiceTest | 8/8 |
| NotificationControllerTest | 5/5 |
| EventContractTest | 2/2 |
| CognitoTokenProviderTest | 5/5 |
| HostedMockNotificationSenderTest | 3/3 |
| EmailModeConfigTest | 3/3 |
| UserServiceClientTest | 5/5 |
| ProductionJwtValidatorTest | 5/5 |
| **Total** | **40/40** |

Latest verified test result:

```text
Tests run: 40, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

### Local Integration Testing

Successfully verified during local development:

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

The Postman collection is available in the [combined gateway collection](../api-gateway/api-client/collection/LuxeRetail.postman_collection.json). Open the `notification-service` folder.

### Production Preparation Testing

Successfully verified:

- Cognito M2M token retrieval using a mock HTTP endpoint
- Client credentials authentication request
- Access token caching
- Automatic token renewal
- Invalid token response handling
- Hosted mock email delivery
- SES and mock sender selection
- User Service bearer token forwarding
- Customer ID and email validation
- Authentication failure handling
- JWT issuer validation
- JWT client ID validation
- JWT token type validation
- JWT expiration validation
- Expired processing lease recovery
- Active processing lease protection
- Concurrent delivery claim protection

These automated tests do not require live AWS resources.

## Event Contract and Delivery Reliability

Order v1 envelopes and SQS attributes must agree on event ID, type, Order ID, schema version and correlation ID. Unsupported/malformed events cannot create deliveries.

Notifications use a stable `(event_id, EMAIL)` idempotency key and reject attempts to reuse an event ID for a different customer or Order. Work is claimed conditionally before contacting User or sending email.

The consumer uses a 180-second visibility timeout and a 120-second processing lease. Failed attempts persist a retry deadline.

Terminal or third-receive failures are copied to the DLQ before source acknowledgement; failure to copy retains the source. Broker redrive after five receives is a fallback.

A crash between quarantine copy and source acknowledgement can duplicate the DLQ copy, which is acceptable for at-least-once recovery.

A provider-send/DB-commit crash can similarly repeat external email; provider-level exactly-once delivery is not claimed.

The infrastructure communication regression checks verify duplicate suppression, quarantine, broker persistence/recovery and compensation. Local SENT records represent simulated email.

Expired processing leases and ambiguous provider send
outcomes are marked as FAILED with the error code
DELIVERY_OUTCOME_UNKNOWN and quarantined.

These deliveries are not automatically resent.
Provider evidence must be reconciled before an
explicitly authorized replay.

## Production Deployment

The service is prepared for container-based deployment on AWS EC2 in the shared LuxeRetail project in Sydney (`ap-southeast-2`).

The notification consumer requires a continuously running worker because it polls SQS on a schedule.

### Production Authentication

- Cognito M2M client credentials authentication for User Service calls.
- Required scope: `luxeretail-users/customers.read`.
- Cached access tokens with automatic renewal.
- Incoming JWT signature, issuer, expiry, token type and client ID validation.
- ADMIN and STAFF role-based API authorization.
- AWS SDK default credentials provider using the EC2 instance role.

The M2M app client and the user-facing app client serve different purposes and must be configured separately.

Never store production secrets in Git, Docker images or application logs.

### Email Delivery Modes

| Mode | Description |
|---|---|
| ses | Actual Amazon SES email delivery (default) |
| mock | Explicitly simulated hosted email delivery |

Mock delivery records use the `HOSTED-MOCK-` provider message ID prefix.

Mock mode does not automatically activate when SES fails.

While SES remains in sandbox mode, the sender and test recipient must be appropriately verified before actual email testing.

Simulated email delivery must be clearly identified in demonstrations and documentation.

### Required AWS Resources

| Resource | Configuration |
|---|---|
| Region | ap-southeast-2 |
| Compute | EC2 instance running Docker |
| Container port | 8085 |
| SQS queue | order-events |
| Queue type | Standard |
| Dead Letter Queue | order-events-dlq |
| SQS visibility timeout | 180 seconds |
| Source queue retention | 4 days |
| Recommended DLQ retention | 14 days |
| Broker maxReceiveCount | 5 |
| Application maximum delivery attempts | 3 |
| DynamoDB table | notification_deliveries |
| Partition key | event_id (String) |
| Sort key | channel_recipient_key (String) |
| Authentication | Amazon Cognito |
| Email delivery | Amazon SES or hosted mock mode |

The Order Service and Notification Service must use the same order event queue.

The Dead Letter Queue must be associated with the source queue through its redrive policy.

All shared infrastructure changes must be coordinated with the relevant service owners.

### Required Runtime IAM Permissions

#### Amazon SQS

Source queue:

- `sqs:GetQueueUrl`
- `sqs:ReceiveMessage`
- `sqs:DeleteMessage`
- `sqs:ChangeMessageVisibility`

Dead Letter Queue:

- `sqs:GetQueueUrl`
- `sqs:SendMessage`

#### Amazon DynamoDB

- `dynamodb:PutItem`
- `dynamodb:GetItem`
- `dynamodb:Query`

#### Amazon SES

- `ses:SendEmail` (SES mode only)

Restrict permissions to the required AWS resources.

Resource creation permissions are not required by the production notification worker.

### Production Runtime Configuration

The following settings must be configured before enabling hosted event consumption:

```text
SPRING_PROFILES_ACTIVE=prod
AWS_REGION=ap-southeast-2
AWS_SQS_ORDER_QUEUE=order-events
NOTIFICATION_TABLE=notification_deliveries
NOTIFICATION_CONSUMER_ENABLED=true
NOTIFICATION_EMAIL_MODE=ses
```

Additional deployment-specific configuration:

```text
USER_SERVICE_URL=<hosted-user-service-url>
COGNITO_ISSUER_URI=<cognito-issuer-uri>
COGNITO_USER_CLIENT_ID=<user-app-client-id>
COGNITO_TOKEN_URL=<m2m-token-endpoint>
COGNITO_CLIENT_ID=<m2m-client-id>
COGNITO_CLIENT_SECRET=<secure-client-secret>
COGNITO_SCOPE=luxeretail-users/customers.read
SES_FROM_EMAIL=<verified-sender-email>
```

For a hosted simulated email demonstration, explicitly set:

```text
NOTIFICATION_EMAIL_MODE=mock
```

Replace all placeholders with approved deployment settings. Inject secrets securely at runtime.

### Docker Build

```bash
docker build -t luxeretail-notification:prod-test .
```

The Dockerfile uses a multi-stage Maven build and a Java 17 runtime image.

The application runs as a non-root container user and exposes port 8085.

### Pre-deployment Verification

| Verification | Result |
|---|---|
| Automated tests | 40/40 passed |
| Docker image build | SUCCESS |
| Production profile startup | SUCCESS |
| Hosted mock configuration startup | SUCCESS |
| Health endpoint | UP |

Production startup was verified locally using dummy credentials and with SQS event consumption disabled.

This confirms application startup and configuration loading, not connectivity to actual AWS services.

### Pending Cloud Verification

- Team approval for AWS resource provisioning.
- EC2 runtime and IAM configuration.
- SQS queue and Dead Letter Queue configuration.
- DynamoDB table provisioning.
- Actual Cognito M2M authentication.
- Hosted User Service integration.
- Actual Cognito JWT signature verification.
- SES sender and recipient verification.
- Actual SES email delivery.
- Hosted order creation and cancellation event processing.
- Cloud delivery record verification.
- Container restart and broker recovery testing.
- CloudWatch log verification, if configured.

Deployment requires team approval. CI/CD and GitHub OIDC are deferred.

## Known Limitations

- SQS provides at-least-once message delivery.
- Duplicate external emails remain possible if the provider accepts a message before a worker crashes without persisting the SENT status.
- Uncertain delivery outcomes require manual provider
  reconciliation before an authorized replay.
- SES acceptance does not guarantee delivery to the recipient's inbox.
- Mock email mode does not send actual emails.
- SMS delivery is not implemented.
- Notification templates currently use English.
- Live cloud integration has not yet been verified.

## Project

LuxeRetail Flash Sale Microservices Platform

Cloud Computing – Case Study 4

The Open University of Sri Lanka (OUSL)
