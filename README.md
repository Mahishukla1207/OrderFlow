# OrderFlow

A backend e-commerce order management REST API built with Java 21, Spring Boot, Spring Data JPA, MySQL, and Redis. It provides product catalog management, Redis product caching, transactional order processing, concurrency-safe inventory control, and order lifecycle transitions, packaged with Docker and Docker Compose.

<p>
  <img src="https://img.shields.io/badge/Java-21-orange?logo=openjdk" alt="Java 21"/>
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F?logo=springboot" alt="Spring Boot 4.1.2"/>
  <img src="https://img.shields.io/badge/MySQL-8.4-00758F?logo=mysql" alt="MySQL 8.4"/>
  <img src="https://img.shields.io/badge/Redis-7-DC382D?logo=redis" alt="Redis 7"/>
  <img src="https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker" alt="Docker Compose"/>
  <img src="https://img.shields.io/badge/Tests-116%20Passed-brightgreen" alt="116 Tests Passed"/>
</p>

---

## Technology Stack

| Layer | Technology |
| :--- | :--- |
| Language | Java 21 |
| Framework | Spring Boot 4.1.2 (Spring Web MVC, Jakarta Bean Validation) |
| Persistence | Spring Data JPA, Hibernate |
| Database | MySQL 8.4 |
| Caching | Redis 7 (`spring-boot-starter-cache`, `spring-boot-starter-data-redis`) |
| Build Tool | Maven (Wrapper included) |
| Containerization | Docker, Docker Compose |
| Testing | JUnit 5, Mockito, MockMvc |

---

## Key Features

- **Product Management**: Full CRUD endpoints with validation and `active` flag toggling.
- **Redis Product Caching**: Caches product list (`productList`) and single-product lookups (`productById`) with 10-minute TTL and automatic cache eviction on create, update, and delete.
- **Transactional Order Placement**: Validates product availability and deducts stock atomically within `@Transactional` boundaries using `BigDecimal` pricing calculations.
- **Concurrency Protection**: Uses pessimistic write locking on `Order` and `Product` records (with ascending product ID lock ordering) to prevent overselling and conflicting concurrent updates.
- **Order Status Lifecycle**: Supports explicit state transitions: `PENDING → CONFIRMED`, `CONFIRMED → COMPLETED`, and `PENDING → CANCELLED` (with automatic stock restoration on cancellation).
- **Paginated Order Listing**: Supports Spring Data `Pageable` parameters (`page`, `size`, `sort`) and optional `status` filtering.
- **Centralized Error Handling**: Standardized `ErrorResponse` JSON payloads via `@RestControllerAdvice` (`GlobalExceptionHandler`) and Bean Validation.

---

## Architecture Overview

OrderFlow follows a standard Spring Boot layered architecture:

```text
Client (HTTP / JSON)
        │
        ▼
Controller Layer     ──▶  ProductController, OrderController, HealthController
        │                 (REST routing, @Valid request validation, DTO mapping)
        ▼
Service Layer        ──▶  ProductService, OrderService
        │                 (Business rules, @Transactional workflows, Redis caching)
        ▼
Repository Layer     ──▶  ProductRepository, OrderRepository
        │                 (Spring Data JPA, JPQL queries, pessimistic row locks)
        ▼
Data Stores          ──▶  MySQL 8.4 (products, orders, order_items) + Redis 7 (product cache)
```

---

## API Endpoints

### Health & Product Endpoints

| Method | Endpoint | Description | Response Codes |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Application health check | `200 OK` |
| `POST` | `/api/v1/products` | Create a product (defaults `active = true`) | `201 Created`, `400 Bad Request` |
| `GET` | `/api/v1/products` | List all products (cached in Redis) | `200 OK` |
| `GET` | `/api/v1/products/{id}` | Get product by ID (cached in Redis) | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/products/{id}` | Update product details and `active` status | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `DELETE` | `/api/v1/products/{id}` | Delete product by ID | `204 No Content`, `404 Not Found` |

### Order Endpoints

| Method | Endpoint | Description | Response Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/orders` | Place a new order (`→ PENDING`, deducts stock) | `201 Created`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/orders` | List orders with `Pageable` and optional `?status=` filter | `200 OK`, `400 Bad Request` |
| `GET` | `/api/v1/orders/{id}` | Get order details and line items by ID | `200 OK`, `404 Not Found` |
| `PATCH` | `/api/v1/orders/{id}/confirm` | Confirm a pending order (`PENDING → CONFIRMED`) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `PATCH` | `/api/v1/orders/{id}/complete` | Complete a confirmed order (`CONFIRMED → COMPLETED`) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/orders/{id}/cancel` | Cancel a pending order (`PENDING → CANCELLED`, restores stock) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `DELETE` | `/api/v1/products/{id}` | Delete a product by ID | `204 No Content`, `404 Not Found` |

---

## Getting Started

### Prerequisites

- **Docker** and **Docker Compose**
- **Git**
- *(Optional, for running tests outside Docker)* **Java 21 (JDK)** and a local **MySQL 8.4** instance (`mvnw` / `mvnw.cmd` included)

### 1. Clone the Repository

```bash
git clone https://github.com/Mahishukla1207/OrderFlow.git
cd OrderFlow
```

### 2. Build the Docker Image

Build the application image before starting Docker Compose:

```bash
docker build -t orderflow:1.0 .
```

### 3. Set `MYSQL_ROOT_PASSWORD`

Set the MySQL root password environment variable expected by `compose.yaml`:

```powershell
# Windows PowerShell
$env:MYSQL_ROOT_PASSWORD = Read-Host "Enter MySQL password"
```

```bash
# Linux / macOS
read -rsp "Enter MySQL password: " MYSQL_ROOT_PASSWORD
export MYSQL_ROOT_PASSWORD
echo
```

### 4. Start Services with Docker Compose

```bash
docker compose up -d
```

To stop the stack:

```bash
docker compose down
```

### 5. Application URL & Service Ports

| Service | Host Address / Port | Purpose |
| :--- | :--- | :--- |
| **OrderFlow API** | `http://localhost:8081` | REST API (`GET /api/v1/health` for health check) |
| **MySQL 8.4** | `localhost:3307` | Persistent relational database (`orderflow` schema) |
| **Redis 7** | `localhost:6379` | Product cache store |

---

## Running Automated Tests

Automated tests run against a dedicated `orderflow_test` MySQL schema configured in `src/test/resources/application.properties` (`create-drop` mode) to keep development data isolated.

1. Ensure the `orderflow_test` schema exists in local MySQL (`CREATE DATABASE orderflow_test;`).
2. Set `SPRING_DATASOURCE_PASSWORD` (do not override `SPRING_DATASOURCE_URL` to point at your development `orderflow` schema):

```powershell
# Windows PowerShell
$env:SPRING_DATASOURCE_PASSWORD = Read-Host "Enter MySQL password"
.\mvnw.cmd clean test
```

```bash
# Linux / macOS
read -rsp "Enter MySQL password: " SPRING_DATASOURCE_PASSWORD
export SPRING_DATASOURCE_PASSWORD
echo
./mvnw clean test
```

---

## Test Results

Latest verified Maven test suite execution:

- **Total Tests**: **116 passed**, **0 failures**, **0 errors**, **0 skipped** (`BUILD SUCCESS`)
- **Test Breakdown**:
  - **Unit Tests (62)**: Service business logic, lock ordering, DTO validation, and global exception handling (`OrderServiceTest`, `ProductServiceTest`, `OrderDtoTest`, `GlobalExceptionHandlerTest`).
  - **WebMvc Slice Tests (36)**: `@WebMvcTest` + `MockMvc` routing, pagination binding, validation, and error payloads (`OrderControllerTest`, `ProductControllerTest`).
  - **Repository Tests (4)**: Spring Data JPA persistence, pagination, batch fetching, and order pessimistic locking (`OrderRepositoryTest`).
  - **MySQL Integration Tests (13)**: End-to-end transaction rollback, lifecycle transitions, stock restoration, and multi-threaded concurrency tests against MySQL (`OrderServiceIntegrationTest`).
  - **Application-Context Test (1)**: Full Spring Boot context startup check (`OrderflowApplicationTests`).

---

## Project Status / Future Improvements

### Implemented
- Product catalog CRUD API with Redis caching and automatic cache eviction
- Transactional order placement, stock deduction, and historical unit-price persistence
- Order cancellation (`PENDING → CANCELLED`) with transactional stock restoration
- Paginated order listing with optional `OrderStatus` filtering
- Order status lifecycle transitions (`PENDING → CONFIRMED → COMPLETED`)
- Pessimistic row-level locking on `Order` and `Product` records
- Dockerized multi-service setup with MySQL 8.4 and Redis 7
- 116 automated tests across unit, WebMvc slice, repository, and MySQL integration layers

### Future Improvements
- Spring Security & JWT authentication with user-owned orders
- Idempotency keys for order creation and lifecycle actions
- Flyway or Liquibase database migrations for production deployments
- CI/CD pipeline automation
