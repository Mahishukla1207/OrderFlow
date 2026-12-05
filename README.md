# OrderFlow — E-commerce Order Management System

<p align="center">
  <strong>A transactional, high-concurrency e-commerce order management backend built with Java 21, Spring Boot, and MySQL.</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-orange?logo=openjdk" alt="Java 21"/>
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F?logo=springboot" alt="Spring Boot"/>
  <img src="https://img.shields.io/badge/Spring%20Data%20JPA-Hibernate-blue" alt="Spring Data JPA"/>
  <img src="https://img.shields.io/badge/MySQL-8.4%20LTS-00758F?logo=mysql" alt="MySQL 8.4 LTS"/>
  <img src="https://img.shields.io/badge/Maven-Build%20Tool-C71A36?logo=apachemaven" alt="Maven"/>
  <img src="https://img.shields.io/badge/Tests-116%20Tests%20Passing-brightgreen" alt="116 Tests Passing"/>
  <img src="https://img.shields.io/badge/Status-In%20Development-blue" alt="In Development"/>
</p>

---

## Table of Contents

- [Project Overview](#project-overview)
- [Technology Stack](#technology-stack)
- [Architecture](#architecture)
  - [Layered Architecture Breakdown](#layered-architecture-breakdown)
  - [Component Responsibilities](#component-responsibilities)
  - [Mermaid Architecture Diagram](#mermaid-architecture-diagram)
- [Core Backend Concepts](#core-backend-concepts)
  - [1. ACID Transactions & Rollback Behavior](#1-acid-transactions--rollback-behavior)
  - [2. Pessimistic Locking & Deadlock Reduction](#2-pessimistic-locking--deadlock-reduction)
  - [3. Stock Validation & Inventory Integrity](#3-stock-validation--inventory-integrity)
  - [4. Entity Relationships & Lifecycle Cascades](#4-entity-relationships--lifecycle-cascades)
  - [5. Historical Price Preservation](#5-historical-price-preservation)
  - [6. Order Status Lifecycle, Transitions & Cancellation](#6-order-status-lifecycle-transitions--cancellation)
- [Database Configuration & Security](#database-configuration--security)
  - [Configuration & Environment Variables](#configuration--environment-variables)
  - [Test Database Isolation](#test-database-isolation)
  - [Hibernate DDL Modes (`update` vs. `create-drop`)](#hibernate-ddl-modes-update-vs-create-drop)
  - [Entity Relationship Diagram & Schema](#entity-relationship-diagram--schema)
- [API Documentation](#api-documentation)
  - [Health Endpoint](#health-endpoint)
  - [Product Management Endpoints](#product-management-endpoints)
  - [Order Management Endpoints](#order-management-endpoints)
  - [Request & Response Examples](#request--response-examples)
- [Automated Testing & Verification](#automated-testing--verification)
  - [Test Suite Breakdown (Latest Verified Result: 116 Passing Tests)](#test-suite-breakdown-latest-verified-result-116-passing-tests)
  - [Testing Methodologies](#testing-methodologies)
- [Project Structure](#project-structure)
- [Setup & Running the Application](#setup--running-the-application)
  - [Prerequisites](#prerequisites)
  - [Database Setup](#database-setup)
  - [Environment Variables](#environment-variables)
  - [Running the Application](#running-the-application)
  - [Running Automated Tests](#running-automated-tests)
  - [Building for Production](#building-for-production)
  - [Manual API Testing with Postman](#manual-api-testing-with-postman)
- [Project Status & Roadmap](#project-status--roadmap)
- [Development & Engineering Principles](#development--engineering-principles)

---

## Project Overview

**OrderFlow** is an e-commerce order management backend system engineered with **Java 21**, **Spring Boot 4.1.2**, and **MySQL 8.4 LTS**. It delivers operational backend foundations for online commerce, focusing on data consistency, inventory integrity, and concurrent order lifecycle management.

The application addresses two critical domain areas:
1. **Product Management**: Complete product lifecycle administration (creation, retrieval, updates, and deletion), inventory tracking, and active/inactive status toggling.
2. **Order Management**: Transactional multi-product checkout, paginated and status-filtered order listing, single-order retrieval, and explicit order status lifecycle management (`PENDING → CONFIRMED`, `CONFIRMED → COMPLETED`, and `PENDING → CANCELLED` with atomic stock restoration), protected by row-level pessimistic locking, deadlock mitigation, and immutable `BigDecimal` pricing math.

Key engineering highlights include:
- **Strict Layered Architecture**: Comprehensive separation of concerns across controllers, business services, repositories, domain entities, and data transfer objects (DTOs).
- **ACID Transaction Guarantees**: Transactional order placement, confirmation, completion, and cancellation using Spring's `@Transactional`, ensuring atomic inventory updates, state transitions, and automatic rollbacks on validation or status failures.
- **Pessimistic Concurrency Control (`SELECT ... FOR UPDATE`)**: Row-level write locking protects both `Order` and `Product` records against overselling, concurrent confirm-vs-cancel races, and duplicate status transitions or stock restoration.
- **Deadlock Risk Mitigation**: Deterministic, ascending numerical product ID lock acquisition during both order placement and cancellation reduces deadlock risk among transactions locking overlapping product rows in a consistent order.
- **Database Isolation**: Dedicated MySQL schemas for development (`orderflow`) and automated testing (`orderflow_test`), preventing test suite cleanups from affecting development data.
- **Automated Test Suite**: 116 passing tests (0 failures, 0 errors, 0 skipped) across unit, WebMvc slice, repository, MySQL integration, and application-context tests as the latest verified test result.

---

## Technology Stack

| Layer / Concern | Technology | Version / Specification | Purpose |
| :--- | :--- | :--- | :--- |
| **Language** | **Java** | 21 (LTS) | Core platform utilizing modern LTS language features |
| **Framework** | **Spring Boot** | 4.1.2 | Application core, dependency injection, and auto-configuration |
| **Persistence / ORM** | **Spring Data JPA & Hibernate** | Managed by Spring Boot BOM | Object-Relational Mapping, entity lifecycle, JPQL queries |
| **Database** | **MySQL** | 8.4 LTS | Relational database persistence |
| **Web / REST** | **Spring Web (MVC)** | Managed by Spring Boot BOM | REST routing, HTTP request/response serialization, content negotiation |
| **Validation** | **Jakarta Bean Validation** | Managed by Spring Boot BOM | Declarative payload constraint validation (`@Valid`, `@NotNull`, `@Positive`) |
| **Exception Handling** | **Spring MVC Advice** | `@RestControllerAdvice` | Centralized exception mapping and standard error contract |
| **Build Automation** | **Apache Maven** | 3.9+ (Wrapper included) | Dependency management, compilation, and testing harness |
| **Testing Harness** | **JUnit 5, Mockito & MockMvc** | Managed by Spring Boot BOM | Unit testing, mock verification, and web-layer slice testing |
| **API Testing** | **Postman** | Latest | Manual endpoint verification and exploratory API testing |
| **Security (Planned)** | **Spring Security & JWT** | Managed by Spring Boot BOM | User authentication, token authorization, and RBAC |
| **DevOps (Planned)** | **Docker & Docker Compose** | Multi-container setup | Containerized runtime environments (planned first) |
| **Caching (Planned)** | **Redis** | 7.x | High-throughput distributed caching and rate limiting (planned second) |
| **Messaging (Future)** | **Apache Kafka** | Distributed Streaming | Asynchronous order event publishing and event-driven architecture (planned third) |

---

## Architecture

OrderFlow follows a classic, robust **Layered Architecture**. Each layer maintains strict boundaries, preventing leaky abstractions and ensuring maintainability, testability, and separation of concerns.

```
┌─────────────────────────────────────────────────────────────┐
│              Client (HTTP / JSON / Postman)                 │
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                      Controller Layer                       │
│     ProductController  │  OrderController  │  Health        │
│     • Handles REST routing and HTTP status codes            │
│     • Validates incoming JSON payloads with @Valid          │
│     • Maps between DTOs and internal domain models          │
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                       Service Layer                         │
│             ProductService  │  OrderService                 │
│     • Enforces domain validation & business invariants      │
│     • Coordinates @Transactional boundaries & rollback rules│
│     • Ascending-ID lock sorting reduces deadlock risk      │
│     • Performs precise financial math using BigDecimal      │
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                      Repository Layer                       │
│           ProductRepository  │  OrderRepository             │
│     • Spring Data JPA abstraction & custom JPQL queries     │
│     • Pessimistic Row Locking (SELECT ... FOR UPDATE)       │
│     • Eager retrieval via JOIN FETCH (prevents N+1 queries) │
└──────────────────────────────┬──────────────────────────────┘
                               │
                               ▼
┌─────────────────────────────────────────────────────────────┐
│                   MySQL 8.4 LTS Database                    │
│     Dev: orderflow  │  Test: orderflow_test                 │
│     Tables: products  │  orders  │  order_items             │
└─────────────────────────────────────────────────────────────┘
```

### Layered Architecture Breakdown

1. **Controller Layer (`com.orderflow.orderflow.controller`)**:
   - Exposes REST endpoints under `/api/v1/products`, `/api/v1/orders`, and `/api/v1/health`.
   - Validates incoming request payloads using Jakarta Bean Validation (`@Valid`).
   - Delegates business operations directly to the service layer.
   - Converts internal entity objects to response DTOs, ensuring domain entities are never exposed across the network boundary.
   - Returns appropriate HTTP status codes (`200 OK`, `201 Created`, `204 No Content`, `400 Bad Request`, `404 Not Found`).

2. **Service Layer (`com.orderflow.orderflow.service`)**:
   - Houses domain business logic, validations, and state transitions (`placeOrder`, `getOrders`, `getOrderById`, `confirmOrder`, `completeOrder`, `cancelOrder`).
   - Manages transactional boundaries using Spring's `@Transactional` (and `@Transactional(readOnly = true)` for read queries).
   - Enforces inventory checks (`stockQuantity >= requestedQuantity`), product active status checks (`Boolean.TRUE.equals(product.getActive())`), and strict order lifecycle transition rules (`PENDING → CONFIRMED`, `CONFIRMED → COMPLETED`, `PENDING → CANCELLED`).
   - Acquires pessimistic write locks on `Order` rows before checking state transitions, and sorts product IDs in ascending numerical order before locking `Product` rows during placement and cancellation.
   - Calculates line item subtotals and overall order totals using immutable `BigDecimal` arithmetic, restores item quantities atomically on cancellation, and leaves product stock untouched during confirmation and completion.

3. **Repository Layer (`com.orderflow.orderflow.repository`)**:
   - Spring Data JPA interfaces extending `JpaRepository<T, ID>`.
   - Encapsulates database queries, custom JPQL queries, and database-level lock acquisition.
   - `ProductRepository`: Provides `findByIdWithPessimisticLock(Long id)` using `@Lock(LockModeType.PESSIMISTIC_WRITE)`.
   - `OrderRepository`: Provides `findByStatus(OrderStatus, Pageable)` for database-level pagination, `findByIdWithItems(Long id)` and `findAllByIdInWithItems(List<Long> ids)` using `LEFT JOIN FETCH` to eagerly load order items and product metadata, and `findByIdWithPessimisticLock(Long id)` using `@Lock(LockModeType.PESSIMISTIC_WRITE)` to serialize concurrent order state updates.

4. **Model / Entity Layer (`com.orderflow.orderflow.model`)**:
   - JPA entities (`Product`, `Order`, `OrderItem`, `OrderStatus`) mapping directly to relational database tables.
   - Manages relationship mappings (`@OneToMany`, `@ManyToOne`) with helper synchronization method (`order.addOrderItem()`) to maintain bidirectional referential integrity in memory.

5. **DTO Layer (`com.orderflow.orderflow.dto`)**:
   - Defines strict client-facing contracts (`ProductRequest`, `ProductResponse`, `OrderRequest`, `OrderItemRequest`, `OrderResponse`, `OrderItemResponse`, `PagedResponse<T>`, `ErrorResponse`).
   - Insulates internal database schemas from external API consumers, shielding against over-posting and mass-assignment vulnerabilities.

6. **Exception Handling Layer (`com.orderflow.orderflow.exception`)**:
   - Centralized `@RestControllerAdvice` (`GlobalExceptionHandler`) intercepting domain exceptions (`ProductNotFoundException`, `InactiveProductException`, `InsufficientStockException`, `OrderNotFoundException`, `InvalidOrderStatusException`), argument/type errors (`IllegalArgumentException`, `MethodArgumentTypeMismatchException`), and validation errors.
   - Translates exceptions into standardized, client-friendly `ErrorResponse` payloads with uniform HTTP status codes (`400 Bad Request`, `404 Not Found`).

### Component Responsibilities

| Component | Responsibility | Examples |
| :--- | :--- | :--- |
| **Controller** | HTTP routing, request parsing, pagination binding, validation, DTO transformation | `ProductController`, `OrderController` |
| **Service** | Business rules, transactions, stock deduction/restoration, status transitions, concurrency control | `ProductService`, `OrderService` |
| **Repository** | Data access, pagination queries, pessimistic row locks, eager fetch queries | `ProductRepository`, `OrderRepository` |
| **Entity** | Relational state representation, relationship mapping, domain state | `Product`, `Order`, `OrderItem`, `OrderStatus` |
| **DTO** | Public contract definition, paginated envelope, boundary validation, entity protection | `ProductRequest`, `OrderRequest`, `OrderResponse`, `PagedResponse` |

### Mermaid Architecture Diagram

```mermaid
flowchart TD
    Client["Client (Web / Mobile / Postman)"] -->|HTTP / JSON| PC["ProductController\n(/api/v1/products)"]
    Client -->|HTTP / JSON| OC["OrderController\n(/api/v1/orders)"]
    
    PC -->|ProductRequest DTO| PS["ProductService"]
    OC -->|OrderRequest / Pageable / Order ID| OS["OrderService"]
    
    subgraph ServiceLayer["Service Layer (Business Logic & Transactions)"]
        PS
        OS
    end
    
    subgraph TransactionBoundary["@Transactional Order Placement & Lifecycle Transitions"]
        OS -->|"Placement: Lock Products (ASC IDs) & Deduct Stock"| PR["ProductRepository"]
        OS -->|"Confirm / Complete / Cancel: Lock Order (SELECT ... FOR UPDATE) & Validate Status"| OR["OrderRepository"]
        OS -->|"Cancel Only: Lock Products (ASC IDs) & Restore Stock"| PR
        OS -->|"Persist Order & Status Transition"| OR
    end
    
    PS --> PR
    
    subgraph Database["MySQL 8.4 LTS Relational Persistence"]
        PR --> TableP[("products table")]
        OR --> TableO[("orders table")]
        OR --> TableOI[("order_items table")]
    end
    
    subgraph ErrorHandling["Centralized Exception Handling"]
        GEH["GlobalExceptionHandler\n(@RestControllerAdvice)"]
        GEH -->|HTTP 400 / 404| ErrorResp["ErrorResponse DTO"]
    end
    
    OS -. Throws Domain Exceptions .-> GEH
    PS -. Throws Domain Exceptions .-> GEH
```

---

## Core Backend Concepts

### 1. ACID Transactions & Rollback Behavior

Order placement and lifecycle transitions require atomic updates across database records: adjusting product inventories, managing line items, and recording order state changes.

`OrderService.placeOrder(OrderRequest)`, `OrderService.confirmOrder(Long)`, `OrderService.completeOrder(Long)`, and `OrderService.cancelOrder(Long)` are annotated with `@Transactional` (while read operations `getOrders` and `getOrderById` use `@Transactional(readOnly = true)`). This ensures **atomicity**, **consistency**, **isolation**, and **durability**:
- During order placement, if any requested product is missing, inactive, or has insufficient inventory, a domain exception is thrown (`ProductNotFoundException`, `InactiveProductException`, or `InsufficientStockException`).
- During order lifecycle transitions (`confirmOrder`, `completeOrder`, `cancelOrder`), if the order is missing (`OrderNotFoundException`), is not in the required source status (`InvalidOrderStatusException`), or any referenced product cannot be loaded during cancellation (`ProductNotFoundException`), the active transaction immediately marks for rollback.
- Any stock deductions, stock restorations, or entity updates executed prior to the failure within that transaction are fully rolled back by the MySQL database engine.
- Transactional rollback prevents partial order and inventory updates when a failure occurs within the managed transaction.

### 2. Pessimistic Locking & Deadlock Reduction

#### Pessimistic Row Locking (`SELECT ... FOR UPDATE`)
In concurrent e-commerce systems, multiple clients may attempt to purchase the final available units of an item simultaneously or submit competing status transition requests (such as concurrent confirm vs. cancel, duplicate confirmations, or duplicate cancellations) for the same order. Reading stock or order status without locks introduces race conditions where two threads observe available stock or the old status simultaneously—resulting in overselling, conflicting state transitions, or duplicate stock restoration.

OrderFlow employs **Pessimistic Write Locking** via Spring Data JPA on both `Product` and `Order` records:
```java
// ProductRepository
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT p FROM Product p WHERE p.id = :id")
Optional<Product> findByIdWithPessimisticLock(@Param("id") Long id);

// OrderRepository
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT o FROM Order o WHERE o.id = :id")
Optional<Order> findByIdWithPessimisticLock(@Param("id") Long id);
```
In MySQL with the InnoDB storage engine, these translate to exclusive `SELECT ... FOR UPDATE` row locks. When Transaction A locks an order or product row, Transaction B attempting to transition or modify the same row must wait until Transaction A commits or rolls back—preventing overselling during placement and ensuring concurrent confirm/complete/cancel requests are serialized safely.

#### Deadlock Risk Reduction via Ascending Lock Acquisition
When multi-product orders involve overlapping items, concurrent transactions (such as two concurrent placements, or a concurrent placement and cancellation) locking items in different sequences can encounter a **deadlock** (circular wait):
- *Transaction 1* requests Product 10, then Product 5 (locks 10, waits for 5).
- *Transaction 2* requests Product 5, then Product 10 (locks 5, waits for 10).
- Both transactions block indefinitely until the database engine detects the deadlock and aborts one transaction.

OrderFlow mitigates this in both `placeOrder()` and `cancelOrder()` by sorting all product IDs in **strictly ascending numerical order** before acquiring any product locks:
```java
List<OrderItemRequest> sortedItemRequests = request.getItems().stream()
        .sorted(Comparator.comparing(OrderItemRequest::getProductId))
        .toList();
```
Because all concurrent transactions acquire product row locks in the exact same global order ($ID_1 < ID_2 < \dots < ID_n$), this reduces deadlock risk among transactions locking overlapping product rows in a consistent order under high concurrency.

### 3. Stock Validation & Inventory Integrity

Inventory validations follow a strict defensive verification sequence:
1. **Input Hygiene**: Product IDs must be `@NotNull` and `@Positive`. Quantities must be `@NotNull` and `@Min(1)`. Requests cannot contain duplicate product IDs.
2. **Existence & State**: The product record must exist in the database, and its `active` flag must evaluate to `Boolean.TRUE`. Inactive products are rejected with `InactiveProductException` (HTTP 400).
3. **Inventory Availability**: Available stock must satisfy the condition `availableStock >= requestedQuantity`. If depleted or insufficient, the order fails immediately with `InsufficientStockException` (HTTP 400).
4. **Atomic Decrement**: Stock is reduced (`availableStock - requestedQuantity`) and persisted within the transactional lock boundary.

### 4. Entity Relationships & Lifecycle Cascades

- **Order to OrderItem (`@OneToMany`)**:
  - `Order` functions as the aggregate root, holding a `List<OrderItem> orderItems`.
  - Configured with `cascade = CascadeType.ALL` and `orphanRemoval = true`.
  - Saving an `Order` automatically persists all associated `OrderItem` entities in a single atomic database operation.
  - The helper method `order.addOrderItem(orderItem)` synchronizes both sides of the relationship in memory by setting the parent order reference on the item.
- **OrderItem to Order (`@ManyToOne`)**:
  - Configured with `@JoinColumn(name = "order_id", nullable = false)`.
- **OrderItem to Product (`@ManyToOne`)**:
  - Configured with `@ManyToOne(fetch = FetchType.LAZY)` and `@JoinColumn(name = "product_id", nullable = false)`.
- **Eager Retrieval via `JOIN FETCH`**:
  - `OrderRepository.findByIdWithItems(Long id)` executes:
    ```jpql
    SELECT o FROM Order o 
    LEFT JOIN FETCH o.orderItems oi 
    LEFT JOIN FETCH oi.product 
    WHERE o.id = :id
    ```
  - This retrieves the order, its items, and product details in a single SQL query, preventing `LazyInitializationException` and avoiding the N+1 query problem during order retrieval.

### 5. Historical Price Preservation

A common anti-pattern in e-commerce database design is relying dynamically on `product.price` when computing order history. Product catalog prices fluctuate regularly due to promotions, inflation, or supplier price changes.

If an order placed six months ago recalculated line item subtotals using the current `product.price`, historical accounting, invoices, and customer receipts would be corrupted.

To preserve historical accuracy and audit integrity:
- `OrderService` reads the product's price at checkout directly from the locked `Product` entity.
- The unit price is frozen and explicitly persisted in `order_items.unit_price`.
- Subtotals (`unit_price * quantity`) and order total amounts are computed using immutable `BigDecimal` arithmetic and permanently persisted.
- Client-supplied prices or subtotals are completely ignored.

### 6. Order Status Lifecycle, Transitions & Cancellation

OrderFlow defines `OrderStatus` values `PENDING`, `CONFIRMED`, `CANCELLED`, and `COMPLETED`. Newly placed orders start in `PENDING` status and follow a strict directed state machine enforced through separate action endpoints (with no generic arbitrary status-update endpoint):

```text
          PATCH /confirm
PENDING ──────────────────▶ CONFIRMED ──────────────────▶ COMPLETED
   │                                   PATCH /complete
   │ POST /cancel
   ▼
CANCELLED
```

| Transition | Endpoint & Method | Stock Behavior | Concurrency & Locking |
| :--- | :--- | :--- | :--- |
| **`PENDING → CONFIRMED`** | `PATCH /api/v1/orders/{id}/confirm` | No stock modification | `@Transactional` + `PESSIMISTIC_WRITE` lock on `Order` row before status check |
| **`CONFIRMED → COMPLETED`** | `PATCH /api/v1/orders/{id}/complete` | No stock modification | `@Transactional` + `PESSIMISTIC_WRITE` lock on `Order` row before status check |
| **`PENDING → CANCELLED`** | `POST /api/v1/orders/{id}/cancel` | Restores item quantities in `Product` rows | `@Transactional` + `PESSIMISTIC_WRITE` lock on `Order` row, then ascending `Product` row locks |

Key lifecycle guarantees in `OrderService`:
1. **Input & Pessimistic Order Lock**: `confirmOrder(Long id)`, `completeOrder(Long id)`, and `cancelOrder(Long id)` first validate that `id` is positive (`IllegalArgumentException`, **HTTP 400**), then acquire a `PESSIMISTIC_WRITE` lock on the `Order` row via `OrderRepository.findByIdWithPessimisticLock(id)` (`OrderNotFoundException`, **HTTP 404** if missing).
2. **Strict Source-Status Validation**: Each action validates the expected source status after locking the row—throwing `InvalidOrderStatusException` (**HTTP 400**) for any invalid transition (such as cancelling a `CONFIRMED` or `COMPLETED` order, completing a `PENDING` order directly, or repeating confirmation/completion/cancellation).
3. **Concurrency Race Protection**: Because concurrent calls (such as simultaneous `confirmOrder` and `cancelOrder` on a `PENDING` order, or duplicate `completeOrder` calls) serialize on the `Order` row lock, only the first transaction commits its transition and competing requests immediately fail with `InvalidOrderStatusException`.
4. **Eager Hydration & Stock Restoration Rules**: Items and products are hydrated via `OrderRepository.findByIdWithItems(id)` inside the active transaction before mapping `OrderResponse`. Only `cancelOrder` locks `Product` rows in ascending ID order and restores aggregated `OrderItem` quantities prior to saving `CANCELLED`; `confirmOrder` and `completeOrder` never modify product inventory.

---

## Database Configuration & Security

### Configuration & Environment Variables

OrderFlow persists data to MySQL 8.4 LTS. To prevent credentials from leaking into source code or Git history, sensitive database credentials are parameterized using environment variable placeholders.

**`src/main/resources/application.properties` (Development)**:
```properties
spring.application.name=orderflow
server.port=8081

# MySQL Database DataSource
spring.datasource.url=jdbc:mysql://localhost:3306/orderflow
spring.datasource.username=root
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

# JPA & Hibernate ORM
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
```

> [!CAUTION]
> **Security Notice**: Never hardcode database passwords into source files or README documentation. Always supply passwords via the `SPRING_DATASOURCE_PASSWORD` environment variable.

### Test Database Isolation

To prevent automated tests from interfering with manual development data, OrderFlow enforces strict database isolation:
- **Development Environment**: Uses the `orderflow` database schema (`src/main/resources/application.properties`).
- **Test Environment**: Uses a dedicated, isolated `orderflow_test` database schema configured in `src/test/resources/application.properties`.

**`src/test/resources/application.properties` (Testing)**:
```properties
spring.application.name=orderflow-test
server.port=0

# Isolated MySQL Test DataSource
spring.datasource.url=jdbc:mysql://localhost:3306/orderflow_test
spring.datasource.username=root
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

# JPA & Hibernate ORM for Tests
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true
```

> [!WARNING]
> **CRITICAL: Test Database Isolation Requirement**
> Automated tests must **always** connect to `orderflow_test` and **NEVER** to the development database `orderflow`.
>
> Because integration tests run with `spring.jpa.hibernate.ddl-auto=create-drop` and execute `@AfterEach` cleanups (`orderRepository.deleteAll()`, `productRepository.deleteAll()`), pointing tests to `orderflow` will completely erase all development and demonstration records.
>
> **Safe Configuration Guidelines to Prevent Accidental Database Overwrite**:
> - **Do NOT set `SPRING_DATASOURCE_URL` globally to the development database**. Because Spring Boot automatically maps the `SPRING_DATASOURCE_URL` environment variable to `spring.datasource.url` in both production/development and test contexts, setting it globally will force tests to connect to `orderflow`.
> - **Rely on default property values**: Leave `spring.datasource.url` configured to its respective defaults in `src/main/resources/application.properties` (`jdbc:mysql://localhost:3306/orderflow`) and `src/test/resources/application.properties` (`jdbc:mysql://localhost:3306/orderflow_test`), and only export `SPRING_DATASOURCE_PASSWORD`.
> - **Safe Test Overrides**: If you must override the datasource URL for tests, supply it specifically to the Maven test runner rather than exporting it globally, e.g.:
>   ```powershell
>   .\mvnw.cmd clean test -Dspring.datasource.url="jdbc:mysql://localhost:3306/orderflow_test"
>   ```

### Hibernate DDL Modes (`update` vs. `create-drop`)

| Mode | Target Scope | Purpose | Behavioral Limitations |
| :--- | :--- | :--- | :--- |
| **`ddl-auto=update`** | Development (`src/main/resources`) | Inspects JPA entity classes and automatically creates or alters tables/columns to match domain models without erasing existing data. | Only performs additions; it never drops columns, renames fields, or cleans up unused constraints, which can lead to schema drift. Not suitable for production migrations (where Flyway or Liquibase is recommended). |
| **`ddl-auto=create-drop`** | Testing (`src/test/resources`) | Creates the entire database schema from scratch when the test `ApplicationContext` boots, and drops all tables when the context shuts down. | All data is ephemeral and discarded upon test completion. Ideal for isolated test repeatability, but hazardous if configured in development or production. |

### Entity Relationship Diagram & Schema

```mermaid
erDiagram
    products ||--o{ order_items : "referenced by"
    orders ||--|{ order_items : "contains (1..N)"

    products {
        BIGINT id PK
        VARCHAR name
        VARCHAR description
        DECIMAL price
        INT stock_quantity
        BOOLEAN active
    }

    orders {
        BIGINT id PK
        DECIMAL total_amount
        VARCHAR status
        DATETIME created_at
    }

    order_items {
        BIGINT id PK
        BIGINT order_id FK
        BIGINT product_id FK
        INT quantity
        DECIMAL unit_price
        DECIMAL subtotal
    }
```

1. **`products` Table**:
   - `id`: `BIGINT` Primary Key (Auto-increment).
   - `name`: `VARCHAR(255)` product title (Non-null).
   - `description`: `VARCHAR(255)` product description.
   - `price`: `DECIMAL(38,2)` unit price.
   - `stock_quantity`: `INT` available inventory count.
   - `active`: `BOOLEAN` catalog visibility and order eligibility flag.
2. **`orders` Table**:
   - `id`: `BIGINT` Primary Key (Auto-increment).
   - `total_amount`: `DECIMAL(38,2)` aggregate order cost.
   - `status`: `VARCHAR(50)` order status enum (`PENDING`, `CONFIRMED`, `CANCELLED`, `COMPLETED`).
   - `created_at`: `DATETIME` placement timestamp.
3. **`order_items` Table**:
   - `id`: `BIGINT` Primary Key (Auto-increment).
   - `order_id`: `BIGINT` Foreign Key referencing `orders.id` (managed via JPA cascade).
   - `product_id`: `BIGINT` Foreign Key referencing `products.id`.
   - `quantity`: `INT` units purchased.
   - `unit_price`: `DECIMAL(38,2)` price per unit locked at checkout.
   - `subtotal`: `DECIMAL(38,2)` line item total (`quantity * unit_price`).

---

## API Documentation

### Health Endpoint

| Verb | Path | Description | Response Codes |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/health` | Application status and connectivity check | `200 OK` |

### Product Management Endpoints

| Verb | Path | Description | Response Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/products` | Create a new product (defaults `active = true`) | `201 Created`, `400 Bad Request` |
| `GET` | `/api/v1/products` | Retrieve all products in catalog | `200 OK` |
| `GET` | `/api/v1/products/{id}` | Retrieve single product details by ID | `200 OK`, `404 Not Found` |
| `PUT` | `/api/v1/products/{id}` | Update existing product (supports `active` toggle) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `DELETE` | `/api/v1/products/{id}` | Delete product by ID | `204 No Content`, `404 Not Found` |

### Order Management Endpoints

| Verb | Path | Purpose & Status Transition | Response Codes |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/orders` | Place a new transactional order (`→ PENDING`, deducts stock) | `201 Created`, `400 Bad Request`, `404 Not Found` |
| `GET` | `/api/v1/orders` | List orders with Spring Data `Pageable` pagination and optional `?status=` filter | `200 OK`, `400 Bad Request` |
| `GET` | `/api/v1/orders/{id}` | Retrieve single order details and line items by ID | `200 OK`, `404 Not Found` |
| `PATCH` | `/api/v1/orders/{id}/confirm` | Confirm a pending order (`PENDING → CONFIRMED`, no stock change) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `PATCH` | `/api/v1/orders/{id}/complete` | Complete a confirmed order (`CONFIRMED → COMPLETED`, no stock change) | `200 OK`, `400 Bad Request`, `404 Not Found` |
| `POST` | `/api/v1/orders/{id}/cancel` | Cancel a pending order (`PENDING → CANCELLED`, restores product stock) | `200 OK`, `400 Bad Request`, `404 Not Found` |

---

### Request & Response Examples

#### 1. Create Product
- **Endpoint**: `POST /api/v1/products`
- **Request Body**:
```json
{
  "name": "Wireless Mechanical Keyboard",
  "description": "Compact 75% layout with hot-swappable switches",
  "price": 89.99,
  "stockQuantity": 50
}
```
- **Response** (`201 Created`):
```json
{
  "id": 1,
  "name": "Wireless Mechanical Keyboard",
  "description": "Compact 75% layout with hot-swappable switches",
  "price": 89.99,
  "stockQuantity": 50,
  "active": true
}
```

#### 2. Update Product (Including `active` Status)
- **Endpoint**: `PUT /api/v1/products/1`
- **Request Body**:
```json
{
  "name": "Wireless Mechanical Keyboard V2",
  "description": "Upgraded with silent switches and PBT keycaps",
  "price": 99.99,
  "stockQuantity": 40,
  "active": false
}
```
- **Response** (`200 OK`):
```json
{
  "id": 1,
  "name": "Wireless Mechanical Keyboard V2",
  "description": "Upgraded with silent switches and PBT keycaps",
  "price": 99.99,
  "stockQuantity": 40,
  "active": false
}
```

#### 3. Place Order (Successful Checkout)
- **Endpoint**: `POST /api/v1/orders`
- **Request Body**:
```json
{
  "items": [
    {
      "productId": 1,
      "quantity": 2
    },
    {
      "productId": 2,
      "quantity": 1
    }
  ]
}
```
- **Response** (`201 Created`):
```json
{
  "id": 101,
  "totalAmount": 229.98,
  "status": "PENDING",
  "createdAt": "2026-11-22T20:30:00",
  "items": [
    {
      "id": 201,
      "productId": 1,
      "productName": "Wireless Mechanical Keyboard",
      "quantity": 2,
      "unitPrice": 89.99,
      "subtotal": 179.98
    },
    {
      "id": 202,
      "productId": 2,
      "productName": "USB-C Multiport Hub",
      "quantity": 1,
      "unitPrice": 50.00,
      "subtotal": 50.00
    }
  ]
}
```
> [!NOTE]
> Upon placement, inventory for Product 1 is automatically decremented by 2, and Product 2 is decremented by 1 within the same transaction.

#### 4. List Orders (Paginated & Optional Status Filter)
- **Endpoint**: `GET /api/v1/orders?status=PENDING&page=0&size=10&sort=createdAt,desc`
- **Response** (`200 OK`):
```json
{
  "content": [
    {
      "id": 101,
      "totalAmount": 229.98,
      "status": "PENDING",
      "createdAt": "2026-11-22T20:30:00",
      "items": [
        {
          "id": 201,
          "productId": 1,
          "productName": "Wireless Mechanical Keyboard",
          "quantity": 2,
          "unitPrice": 89.99,
          "subtotal": 179.98
        }
      ]
    }
  ],
  "page": 0,
  "size": 10,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

#### 5. Get Order by ID
- **Endpoint**: `GET /api/v1/orders/101`
- **Response** (`200 OK`):
```json
{
  "id": 101,
  "totalAmount": 229.98,
  "status": "PENDING",
  "createdAt": "2026-11-22T20:30:00",
  "items": [
    {
      "id": 201,
      "productId": 1,
      "productName": "Wireless Mechanical Keyboard",
      "quantity": 2,
      "unitPrice": 89.99,
      "subtotal": 179.98
    },
    {
      "id": 202,
      "productId": 2,
      "productName": "USB-C Multiport Hub",
      "quantity": 1,
      "unitPrice": 50.00,
      "subtotal": 50.00
    }
  ]
}
```

#### 6. Confirm Order (`PENDING → CONFIRMED`)
- **Endpoint**: `PATCH /api/v1/orders/101/confirm`
- **Response** (`200 OK`):
```json
{
  "id": 101,
  "totalAmount": 229.98,
  "status": "CONFIRMED",
  "createdAt": "2026-11-22T20:30:00",
  "items": [
    {
      "id": 201,
      "productId": 1,
      "productName": "Wireless Mechanical Keyboard",
      "quantity": 2,
      "unitPrice": 89.99,
      "subtotal": 179.98
    },
    {
      "id": 202,
      "productId": 2,
      "productName": "USB-C Multiport Hub",
      "quantity": 1,
      "unitPrice": 50.00,
      "subtotal": 50.00
    }
  ]
}
```

#### 7. Complete Order (`CONFIRMED → COMPLETED`)
- **Endpoint**: `PATCH /api/v1/orders/101/complete`
- **Response** (`200 OK`):
```json
{
  "id": 101,
  "totalAmount": 229.98,
  "status": "COMPLETED",
  "createdAt": "2026-11-22T20:30:00",
  "items": [
    {
      "id": 201,
      "productId": 1,
      "productName": "Wireless Mechanical Keyboard",
      "quantity": 2,
      "unitPrice": 89.99,
      "subtotal": 179.98
    },
    {
      "id": 202,
      "productId": 2,
      "productName": "USB-C Multiport Hub",
      "quantity": 1,
      "unitPrice": 50.00,
      "subtotal": 50.00
    }
  ]
}
```
> [!NOTE]
> `confirm` (`PENDING → CONFIRMED`) and `complete` (`CONFIRMED → COMPLETED`) do not modify product stock.

#### 8. Cancel Order (`PENDING → CANCELLED`)
- **Endpoint**: `POST /api/v1/orders/101/cancel`
- **Response** (`200 OK`):
```json
{
  "id": 101,
  "totalAmount": 229.98,
  "status": "CANCELLED",
  "createdAt": "2026-11-22T20:30:00",
  "items": [
    {
      "id": 201,
      "productId": 1,
      "productName": "Wireless Mechanical Keyboard",
      "quantity": 2,
      "unitPrice": 89.99,
      "subtotal": 179.98
    },
    {
      "id": 202,
      "productId": 2,
      "productName": "USB-C Multiport Hub",
      "quantity": 1,
      "unitPrice": 50.00,
      "subtotal": 50.00
    }
  ]
}
```
> [!NOTE]
> Only orders in `PENDING` status can be cancelled. Upon cancellation, inventory for Product 1 is restored by 2 units and Product 2 by 1 unit within the same transaction before the order status transitions to `CANCELLED`.

#### 9. Validation Failure Handling
- **Endpoint**: `POST /api/v1/orders`
- **Request Body**:
```json
{
  "items": [
    {
      "productId": -1,
      "quantity": 0
    }
  ]
}
```
- **Response** (`400 Bad Request`):
```json
{
  "status": 400,
  "error": "Validation Failed",
  "messages": [
    "items[0].productId: Product ID must be positive",
    "items[0].quantity: Quantity must be at least 1"
  ]
}
```

#### 10. Business Rule Violations
- **Insufficient Stock** (`400 Bad Request`):
```json
{
  "status": 400,
  "error": "Insufficient Stock",
  "messages": [
    "Insufficient stock for product: Wireless Mechanical Keyboard (ID: 1). Requested: 100, Available: 48"
  ]
}
```
- **Inactive Product** (`400 Bad Request`):
```json
{
  "status": 400,
  "error": "Inactive Product",
  "messages": [
    "Product is inactive and cannot be ordered: 1"
  ]
}
```
- **Invalid Order Status / Repeated Cancellation** (`400 Bad Request` — `InvalidOrderStatusException`):
```json
{
  "status": 400,
  "error": "Invalid Order Status",
  "messages": [
    "Order with ID 101 cannot be cancelled because it is in CANCELLED status"
  ]
}
```
- **Product Not Found** (`404 Not Found` — `ProductNotFoundException`):
```json
{
  "status": 404,
  "error": "Product Not Found",
  "messages": [
    "Product not found with id: 999"
  ]
}
```
- **Order Not Found** (`404 Not Found` — `OrderNotFoundException`):
```json
{
  "status": 404,
  "error": "Order Not Found",
  "messages": [
    "Order not found with ID: 999"
  ]
}
```

---

## Automated Testing & Verification

Automated testing is integral to the development of OrderFlow. The test suite is organized into five distinct verification layers: **unit tests**, **WebMvc slice tests**, **repository tests**, **MySQL integration tests**, and **application-context tests**.

### Test Suite Breakdown (Latest Verified Result: 116 Passing Tests)

| Test Class | Category | Scope | Tests Run | Failures | Errors | Skipped | Result |
| :--- | :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| **`OrderServiceTest`** | Unit Test | Placement, listing, status transitions, cancellation & lock ordering (Mockito) | **34** | 0 | 0 | 0 | PASSED |
| **`ProductServiceTest`** | Unit Test | Product business logic & active status updates (Mockito) | **13** | 0 | 0 | 0 | PASSED |
| **`OrderDtoTest`** | Unit Test | DTO Bean Validation constraints, encapsulation & `PagedResponse` mapping | **8** | 0 | 0 | 0 | PASSED |
| **`GlobalExceptionHandlerTest`** | Unit Test | Central `@RestControllerAdvice` exception mapping & HTTP status codes | **7** | 0 | 0 | 0 | PASSED |
| **`OrderControllerTest`** | WebMvc Slice Test | `@WebMvcTest` + `MockMvc` for place, list, get, confirm, complete & cancel | **25** | 0 | 0 | 0 | PASSED |
| **`ProductControllerTest`** | WebMvc Slice Test | `@WebMvcTest` + `MockMvc` for product CRUD & active flag | **11** | 0 | 0 | 0 | PASSED |
| **`OrderRepositoryTest`** | Repository Test | Spring Data JPA save, cascade, pagination, `findByStatus`, batch fetch & order lock | **4** | 0 | 0 | 0 | PASSED |
| **`OrderServiceIntegrationTest`** | MySQL Integration Test | Full MySQL lifecycle transitions, rollback, concurrency & pagination | **13** | 0 | 0 | 0 | PASSED |
| **`OrderflowApplicationTests`** | Application-Context Test | Spring Boot `ApplicationContext` startup verification | **1** | 0 | 0 | 0 | PASSED |
| **Total** | | | **116** | **0** | **0** | **0** | **BUILD SUCCESS** |

*Note: Test counts reflect the latest verified complete Maven test execution (`116` tests passed, `0` failures, `0` errors, `0` skipped) rather than a permanent guarantee or code coverage percentage.*

### Testing Methodologies

1. **Unit Tests (62 tests — `OrderServiceTest`, `ProductServiceTest`, `OrderDtoTest`, `GlobalExceptionHandlerTest`)**:
   - Verify service business rules with Mockito mocks (`OrderServiceTest`, `ProductServiceTest`), DTO Jakarta Bean Validation (`OrderDtoTest`), and `@RestControllerAdvice` error responses (`GlobalExceptionHandlerTest`) without starting a Spring web or database context.
   - Use Mockito's `InOrder` verification to guarantee that product locks are requested in strictly ascending product ID order during both order placement and cancellation, and verify that `confirmOrder` and `completeOrder` never modify product stock.
2. **WebMvc Slice Tests (36 tests — `OrderControllerTest`, `ProductControllerTest`)**:
   - Use `@WebMvcTest` and `MockMvc` to verify REST routing (`POST /api/v1/orders`, `GET /api/v1/orders`, `GET /api/v1/orders/{id}`, `PATCH /api/v1/orders/{id}/confirm`, `PATCH /api/v1/orders/{id}/complete`, `POST /api/v1/orders/{id}/cancel`, and `/api/v1/products`), pagination/filter parameter binding, HTTP status codes (`200`, `201`, `204`, `400`, `404`), and request payload validation with mocked services.
3. **Repository Tests (4 tests — `OrderRepositoryTest`)**:
   - Verify Spring Data JPA persistence against `orderflow_test`, including order/item cascade saving, paginated `findByStatus(OrderStatus, Pageable)`, batch eager loading (`findAllByIdInWithItems`), and pessimistic write locking (`findByIdWithPessimisticLock`).
4. **MySQL Integration Tests (13 tests — `OrderServiceIntegrationTest`)**:
   - Execute end-to-end against the dedicated `orderflow_test` MySQL schema using real InnoDB transactions.
   - **Transaction Rollback**: Orders Item 1 (valid) followed by Item 2 (insufficient stock), asserting Item 1's stock deduction rolls back with zero orphaned records.
   - **Lifecycle Transitions & Unchanged Stock**: Verifies persisted `PENDING → CONFIRMED → COMPLETED` transitions with intact line items and unchanged product stock, plus invalid transition rejections (`PENDING → COMPLETED`, `CONFIRMED → CANCELLED`, `CANCELLED → CONFIRMED`, etc.).
   - **Concurrency & Race Safety**: Runs multi-threaded tests against MySQL for overselling prevention on placement, sequential and concurrent double-cancellation protection, placement-vs-cancellation deadlock prevention, concurrent `confirmOrder` vs `cancelOrder` safety, and concurrent `completeOrder` protection.
   - **Pagination & Eager Fetching**: Verifies paginated and `OrderStatus`-filtered listing and `getOrderById()` eager loading via `JOIN FETCH` without `LazyInitializationException`.
5. **Application-Context Test (1 test — `OrderflowApplicationTests`)**:
   - Verifies that the full Spring Boot `ApplicationContext` (web, JPA repositories, services, and `orderflow_test` datasource wiring) boots cleanly (`contextLoads()`).

---

## Project Structure

```text
orderflow/
├── .mvn/
│   └── wrapper/
│       └── maven-wrapper.properties
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/orderflow/orderflow/
│   │   │       ├── controller/
│   │   │       │   ├── HealthController.java
│   │   │       │   ├── OrderController.java
│   │   │       │   └── ProductController.java
│   │   │       ├── dto/
│   │   │       │   ├── ErrorResponse.java
│   │   │       │   ├── OrderItemRequest.java
│   │   │       │   ├── OrderItemResponse.java
│   │   │       │   ├── OrderRequest.java
│   │   │       │   ├── OrderResponse.java
│   │   │       │   ├── PagedResponse.java
│   │   │       │   ├── ProductRequest.java
│   │   │       │   └── ProductResponse.java
│   │   │       ├── exception/
│   │   │       │   ├── GlobalExceptionHandler.java
│   │   │       │   ├── InactiveProductException.java
│   │   │       │   ├── InsufficientStockException.java
│   │   │       │   ├── InvalidOrderStatusException.java
│   │   │       │   ├── OrderNotFoundException.java
│   │   │       │   └── ProductNotFoundException.java
│   │   │       ├── model/
│   │   │       │   ├── Order.java
│   │   │       │   ├── OrderItem.java
│   │   │       │   ├── OrderStatus.java
│   │   │       │   └── Product.java
│   │   │       ├── repository/
│   │   │       │   ├── OrderRepository.java
│   │   │       │   └── ProductRepository.java
│   │   │       ├── service/
│   │   │       │   ├── OrderService.java
│   │   │       │   └── ProductService.java
│   │   │       └── OrderflowApplication.java
│   │   └── resources/
│   │       └── application.properties
│   └── test/
│       ├── java/
│       │   └── com/orderflow/orderflow/
│       │       ├── GlobalExceptionHandlerTest.java
│       │       ├── OrderControllerTest.java
│       │       ├── OrderDtoTest.java
│       │       ├── OrderRepositoryTest.java
│       │       ├── OrderServiceIntegrationTest.java
│       │       ├── OrderServiceTest.java
│       │       ├── OrderflowApplicationTests.java
│       │       ├── ProductControllerTest.java
│       │       └── ProductServiceTest.java
│       └── resources/
│           └── application.properties
├── mvnw
├── mvnw.cmd
├── pom.xml
└── README.md
```

---

## Setup & Running the Application

### Prerequisites

- **Java Development Kit (JDK) 21** or higher
- **MySQL Server 8.4 LTS** (or compatible 8.0+)
- **Git**
- Maven is bundled via the included Maven Wrapper (`./mvnw` or `mvnw.cmd`)

### Database Setup

Log in to MySQL and create both the development and test databases:

```sql
CREATE DATABASE orderflow;
CREATE DATABASE orderflow_test;
```

### Environment Variables

Set your database password via the `SPRING_DATASOURCE_PASSWORD` environment variable before running the application:

```powershell
# Windows PowerShell
$env:SPRING_DATASOURCE_PASSWORD="your_mysql_password"
```

```bash
# Linux / macOS Bash
export SPRING_DATASOURCE_PASSWORD="your_mysql_password"
```

*(Optional)* You may also override the database username:
```powershell
# Windows PowerShell
$env:SPRING_DATASOURCE_USERNAME="root"
```

> [!CAUTION]
> **Do not set `SPRING_DATASOURCE_URL` globally to `orderflow` if you plan to run automated tests.**
> Since Spring Boot applies environment variable overrides across all profiles and test contexts, exporting `SPRING_DATASOURCE_URL` globally to point to `orderflow` will cause the test suite to execute against your development database, triggering `create-drop` and truncating development data. Rely on the defaults in the properties files and only export `SPRING_DATASOURCE_PASSWORD`.

### Running the Application

Start OrderFlow on port **8081**:

```powershell
# Windows PowerShell
.\mvnw.cmd spring-boot:run
```

```bash
# Linux / macOS
./mvnw spring-boot:run
```

Once started, verify the endpoints:
- **Health Check**: `http://localhost:8081/api/v1/health`
- **Product Catalog**: `http://localhost:8081/api/v1/products`
- **Orders Endpoint**: `http://localhost:8081/api/v1/orders`

### Running Automated Tests

Run the full automated test suite against the isolated `orderflow_test` database (latest verified result: 116 passing tests):

```powershell
# Windows PowerShell
.\mvnw.cmd clean test
```

```bash
# Linux / macOS
./mvnw clean test
```

### Building for Production

Compile and package the application into an executable JAR:

```powershell
# Windows PowerShell
.\mvnw.cmd clean package
```

```bash
# Linux / macOS
./mvnw clean package
```

The resulting artifact is created under `target/orderflow-0.0.1-SNAPSHOT.jar` and can be executed with:
```bash
java -jar target/orderflow-0.0.1-SNAPSHOT.jar
```

### Manual API Testing with Postman

You can use **Postman** to test the API endpoints interactively:
1. **Create Products**: Send a `POST` request to `http://localhost:8081/api/v1/products` with valid product JSON.
2. **Inspect Catalog**: Send a `GET` request to `http://localhost:8081/api/v1/products` to review persisted items.
3. **Place Orders**: Send a `POST` request to `http://localhost:8081/api/v1/orders` specifying product IDs and quantities.
4. **Retrieve Order**: Send a `GET` request to `http://localhost:8081/api/v1/orders/{id}` using the ID returned from the order creation response.
5. **Verify Stock Reduction**: Send a `GET` request to `http://localhost:8081/api/v1/products/{id}` to verify that available inventory decremented accurately.
6. **List Orders with Pagination & Filtering**: Send a `GET` request to `http://localhost:8081/api/v1/orders?status=PENDING&page=0&size=10` to browse paginated orders.
7. **Confirm or Complete an Order**: Send `PATCH` to `http://localhost:8081/api/v1/orders/{id}/confirm` (`PENDING → CONFIRMED`) followed by `PATCH` to `http://localhost:8081/api/v1/orders/{id}/complete` (`CONFIRMED → COMPLETED`), verifying product stock remains unchanged.
8. **Cancel a Pending Order & Verify Stock Restoration**: Send a `POST` request to `http://localhost:8081/api/v1/orders/{id}/cancel` for a `PENDING` order, confirm `status` becomes `CANCELLED`, and check `GET /api/v1/products/{id}` to verify stock restoration.

---

## Project Status & Roadmap

### Milestones

| Milestone | Scope | Status |
| :--- | :--- | :---: |
| **Phase 1: Foundation** | Spring Boot 4.1.2 setup, Java 21, Health endpoint, server configuration | **Completed** |
| **Phase 2: Product Management** | Product domain model, service business logic, DTOs, full CRUD REST API | **Completed** |
| **Phase 3: Validation & Exception Handling** | Jakarta Bean Validation, `@RestControllerAdvice`, standardized `ErrorResponse` | **Completed** |
| **Phase 4: Database Persistence** | MySQL 8.4 LTS, Spring Data JPA, Hibernate ORM, schema generation | **Completed** |
| **Phase 5: Order Foundation & Entities** | `Order`, `OrderItem`, `OrderStatus` enum, JPA mappings, cascade persistence | **Completed** |
| **Phase 6: Transactional Order Placement** | `@Transactional`, stock validation and deduction, `BigDecimal` calculations | **Completed** |
| **Phase 7: Concurrency & Lock Management** | Pessimistic write locking (`SELECT ... FOR UPDATE`), ascending lock ordering | **Completed** |
| **Phase 8: Order REST Controller** | `OrderController` endpoints (`POST /api/v1/orders`, `GET /api/v1/orders/{id}`) | **Completed** |
| **Phase 9: Automated Testing & Test DB Isolation** | Dedicated `orderflow_test` schema, isolated test configuration | **Completed** |
| **Phase 10: Order Cancellation** | `POST /api/v1/orders/{id}/cancel`, `PENDING`-only validation, `Order`/`Product` pessimistic locks, transactional stock restoration | **Completed** |
| **Phase 11: Paginated Order Listing & Filtering** | `GET /api/v1/orders` with Spring Data `Pageable`, optional `status` filter, `PagedResponse<T>` | **Completed** |
| **Phase 12: Order Status Lifecycle Management** | `PATCH /api/v1/orders/{id}/confirm` (`PENDING → CONFIRMED`), `PATCH /api/v1/orders/{id}/complete` (`CONFIRMED → COMPLETED`), pessimistic order locking, 116 verified passing tests | **Completed** |
| **Phase 13: Idempotency & Security** | Idempotency keys, Spring Security & JWT authentication (managed by Spring Boot BOM), user ownership of orders | Planned |
| **Phase 14: Containerization & DevOps** | Docker and Docker Compose multi-container setup, CI/CD pipeline | Planned |
| **Phase 15: Distributed Caching** | Redis caching and performance optimization | Future Milestone |
| **Phase 16: Event-Driven Messaging** | Apache Kafka event streaming and asynchronous order event publishing | Future Milestone |

---

## Development & Engineering Principles

OrderFlow is developed as a rigorous backend portfolio project emphasizing software engineering fundamentals:
- **ACID Transaction Boundaries**: Understanding isolation levels, transaction propagation, and automated rollback semantics.
- **Handling Concurrency in Databases**: Protecting product inventory and order state transitions against overselling and double cancellation using row-level pessimistic locks (`SELECT ... FOR UPDATE`).
- **Deadlock Mitigation**: Acquiring product locks in ascending ID order reduces deadlock risk among transactions locking overlapping product rows in a consistent order.
- **Contract Safety & Decoupling**: Protecting JPA entities from API consumers using clean DTO boundaries and Bean Validation.
- **Precision with Money**: Strictly utilizing `BigDecimal` for currency arithmetic to avoid IEEE 754 floating-point rounding inaccuracies.
- **Test Database Isolation**: Maintaining dedicated schemas for development and testing to ensure safe, repeatable test execution without polluting development data.
- **Comprehensive Verification**: Validating all layers with isolated unit tests and real database integration tests before advancing milestones.

---

<p align="center">
  <em>OrderFlow — Reliable, concurrent, and maintainable backend engineering with Spring Boot & Java 21.</em>
</p>
