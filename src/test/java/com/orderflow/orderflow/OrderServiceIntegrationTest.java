package com.orderflow.orderflow;

import com.orderflow.orderflow.dto.OrderItemRequest;
import com.orderflow.orderflow.dto.OrderRequest;
import com.orderflow.orderflow.dto.OrderResponse;
import com.orderflow.orderflow.dto.PagedResponse;
import com.orderflow.orderflow.exception.InsufficientStockException;
import com.orderflow.orderflow.exception.InvalidOrderStatusException;
import com.orderflow.orderflow.exception.OrderNotFoundException;
import com.orderflow.orderflow.model.Order;
import com.orderflow.orderflow.model.OrderStatus;
import com.orderflow.orderflow.model.Product;
import com.orderflow.orderflow.repository.OrderRepository;
import com.orderflow.orderflow.repository.ProductRepository;
import com.orderflow.orderflow.service.OrderService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class OrderServiceIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @AfterEach
    void cleanUp() {
        orderRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    void shouldPlaceOrderSuccessfullyAndPersistToDatabase() {
        // Arrange
        Product product = new Product(null, "Wireless Headphones", "Noise cancelling", new BigDecimal("150.00"), 20, true);
        Product savedProduct = productRepository.save(product);

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(savedProduct.getId(), 3)));

        // Act
        OrderResponse response = orderService.placeOrder(request);

        // Assert
        assertNotNull(response.getId());
        assertEquals(new BigDecimal("450.00"), response.getTotalAmount());
        assertEquals(OrderStatus.PENDING, response.getStatus());

        // Verify database persistence of Order and cascaded OrderItem
        Optional<Order> fetchedOrderOpt = orderRepository.findByIdWithItems(response.getId());
        assertTrue(fetchedOrderOpt.isPresent());
        Order fetchedOrder = fetchedOrderOpt.get();
        assertEquals(1, fetchedOrder.getOrderItems().size());
        assertEquals(3, fetchedOrder.getOrderItems().get(0).getQuantity());
        assertEquals(new BigDecimal("150.00"), fetchedOrder.getOrderItems().get(0).getUnitPrice());
        assertEquals(new BigDecimal("450.00"), fetchedOrder.getOrderItems().get(0).getSubtotal());

        // Verify product stock in database was decremented
        Product updatedProduct = productRepository.findById(savedProduct.getId()).orElseThrow();
        assertEquals(17, updatedProduct.getStockQuantity());
    }

    @Test
    void shouldRollbackTransactionWhenSubsequentItemFails() {
        // Arrange: Product A has 10 units, Product B has 2 units
        Product productA = productRepository.save(new Product(null, "Product A", "A", new BigDecimal("100.00"), 10, true));
        Product productB = productRepository.save(new Product(null, "Product B", "B", new BigDecimal("50.00"), 2, true));

        long initialOrderCount = orderRepository.count();

        // Request requests 4 of Product A (valid) and 5 of Product B (fails due to insufficient stock)
        OrderRequest request = new OrderRequest(List.of(
                new OrderItemRequest(productA.getId(), 4),
                new OrderItemRequest(productB.getId(), 5)
        ));

        // Act & Assert: Exception is thrown on the second item
        assertThrows(InsufficientStockException.class, () -> orderService.placeOrder(request));

        // Verify rollback: Product A's stock was restored to 10 in the database
        Product reloadedProductA = productRepository.findById(productA.getId()).orElseThrow();
        assertEquals(10, reloadedProductA.getStockQuantity(), "Product A stock should remain 10 after rollback");

        // Product B's stock unchanged
        Product reloadedProductB = productRepository.findById(productB.getId()).orElseThrow();
        assertEquals(2, reloadedProductB.getStockQuantity(), "Product B stock should remain 2");

        // Verify no order was saved
        assertEquals(initialOrderCount, orderRepository.count(), "No order should be created when transaction rolls back");
    }

    @Test
    void shouldPreventOversellingUnderConcurrentOrders() throws Exception {
        // Arrange: Stock of 5. Two concurrent buyers try to order 3 each (Total: 6 > 5)
        Product product = productRepository.save(new Product(null, "Hot Ticket", "Limited item", new BigDecimal("50.00"), 5, true));
        Long productId = product.getId();

        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);

        List<Throwable> exceptions = Collections.synchronizedList(new ArrayList<>());
        List<OrderResponse> successfulOrders = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await(); // wait for both threads to be ready
                    OrderRequest req = new OrderRequest(List.of(new OrderItemRequest(productId, 3)));
                    OrderResponse res = orderService.placeOrder(req);
                    successfulOrders.add(res);
                } catch (Throwable t) {
                    exceptions.add(t);
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown(); // trigger both threads simultaneously
        finishLatch.await();
        executor.shutdown();

        // Assert: Exactly 1 order succeeded, exactly 1 order failed due to InsufficientStockException
        assertEquals(1, successfulOrders.size(), "Only 1 concurrent order should succeed");
        assertEquals(1, exceptions.size(), "1 concurrent order should fail");
        assertTrue(exceptions.get(0) instanceof InsufficientStockException, "Failure should be InsufficientStockException");

        // Product stock in database must be exactly 2 (5 - 3 = 2), never negative!
        Product finalProduct = productRepository.findById(productId).orElseThrow();
        assertEquals(2, finalProduct.getStockQuantity(), "Final product stock must be 2");
    }

    @Test
    void shouldRetrieveOrderWithItemsAndProductNamesWithoutLazyInitializationException() {
        // Arrange
        Product product = productRepository.save(new Product(null, "Mechanical Keyboard", "RGB Gaming", new BigDecimal("120.00"), 10, true));
        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(product.getId(), 2)));
        OrderResponse placedOrder = orderService.placeOrder(request);

        // Act - Retrieve order via getOrderById (uses findByIdWithItems)
        Optional<OrderResponse> fetched = orderService.getOrderById(placedOrder.getId());

        // Assert
        assertTrue(fetched.isPresent());
        OrderResponse orderResponse = fetched.get();
        assertEquals(1, orderResponse.getItems().size());
        assertEquals("Mechanical Keyboard", orderResponse.getItems().get(0).getProductName());
        assertEquals(new BigDecimal("240.00"), orderResponse.getTotalAmount());
    }

    @Test
    void shouldCancelPendingOrderSuccessfullyAndRestoreStockInDatabase() {
        // Arrange: 2 products
        Product p1 = productRepository.save(new Product(null, "USB-C Cable", "Braided", new BigDecimal("20.00"), 10, true));
        Product p2 = productRepository.save(new Product(null, "Power Bank", "10000mAh", new BigDecimal("50.00"), 15, true));

        // Place order for 3 of p1 and 5 of p2
        OrderRequest request = new OrderRequest(List.of(
                new OrderItemRequest(p1.getId(), 3),
                new OrderItemRequest(p2.getId(), 5)
        ));
        OrderResponse placedOrder = orderService.placeOrder(request);

        // Verify stock decremented
        assertEquals(7, productRepository.findById(p1.getId()).orElseThrow().getStockQuantity());
        assertEquals(10, productRepository.findById(p2.getId()).orElseThrow().getStockQuantity());

        // Act - Cancel order
        OrderResponse cancelledOrder = orderService.cancelOrder(placedOrder.getId());

        // Assert response
        assertEquals(OrderStatus.CANCELLED, cancelledOrder.getStatus());
        assertEquals(placedOrder.getId(), cancelledOrder.getId());

        // Assert database state: order status CANCELLED
        Order orderInDb = orderRepository.findById(placedOrder.getId()).orElseThrow();
        assertEquals(OrderStatus.CANCELLED, orderInDb.getStatus());

        // Assert database state: stocks restored exactly to 10 and 15
        assertEquals(10, productRepository.findById(p1.getId()).orElseThrow().getStockQuantity());
        assertEquals(15, productRepository.findById(p2.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void shouldPreventDoubleCancellationFromRestoringStockTwice() {
        // Arrange
        Product product = productRepository.save(new Product(null, "Desk Mat", "Large", new BigDecimal("30.00"), 10, true));
        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(product.getId(), 4)));
        OrderResponse placedOrder = orderService.placeOrder(request);

        // Stock is now 6
        assertEquals(6, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        // Act 1: First cancellation succeeds
        OrderResponse firstCancel = orderService.cancelOrder(placedOrder.getId());
        assertEquals(OrderStatus.CANCELLED, firstCancel.getStatus());
        assertEquals(10, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        // Act 2: Second cancellation fails with InvalidOrderStatusException
        assertThrows(InvalidOrderStatusException.class, () -> orderService.cancelOrder(placedOrder.getId()));

        // Assert: Stock remains 10 (not restored twice to 14!)
        assertEquals(10, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void shouldHandleConcurrentCancellationsSafely() throws Exception {
        // Arrange: Initial stock 20, place order for 5 units -> remaining stock 15
        Product product = productRepository.save(new Product(null, "Webcam", "1080p", new BigDecimal("70.00"), 20, true));
        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(product.getId(), 5)));
        OrderResponse placedOrder = orderService.placeOrder(request);
        Long orderId = placedOrder.getId();

        assertEquals(15, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        int threadCount = 3;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);

        List<OrderResponse> successfulCancellations = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> exceptions = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    OrderResponse res = orderService.cancelOrder(orderId);
                    successfulCancellations.add(res);
                } catch (Throwable t) {
                    exceptions.add(t);
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        finishLatch.await();
        executor.shutdown();

        // Assert: Exactly 1 cancellation succeeded, remaining threads threw InvalidOrderStatusException
        assertEquals(1, successfulCancellations.size(), "Exactly 1 concurrent cancellation should succeed");
        assertEquals(threadCount - 1, exceptions.size(), "Other concurrent cancellations must fail");
        assertTrue(exceptions.stream().allMatch(t -> t instanceof InvalidOrderStatusException),
                "Failures must be InvalidOrderStatusException");

        // Stock must be restored to 20 exactly (15 + 5 = 20), never 25 or 30!
        Product finalProduct = productRepository.findById(product.getId()).orElseThrow();
        assertEquals(20, finalProduct.getStockQuantity(), "Stock must be restored exactly once");
    }

    @Test
    void shouldPreventDeadlockBetweenConcurrentPlacementAndCancellation() throws Exception {
        // Arrange: 2 products
        Product pA = productRepository.save(new Product(null, "Product A", "A", new BigDecimal("40.00"), 10, true));
        Product pB = productRepository.save(new Product(null, "Product B", "B", new BigDecimal("60.00"), 10, true));

        // Create an existing order containing both pA and pB
        OrderRequest initialReq = new OrderRequest(List.of(
                new OrderItemRequest(pA.getId(), 2),
                new OrderItemRequest(pB.getId(), 2)
        ));
        OrderResponse existingOrder = orderService.placeOrder(initialReq);
        Long orderToCancelId = existingOrder.getId();

        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);

        List<Throwable> exceptions = Collections.synchronizedList(new ArrayList<>());

        // Thread 1: Cancels existing order (which restores pA and pB)
        executor.submit(() -> {
            try {
                startLatch.await();
                orderService.cancelOrder(orderToCancelId);
            } catch (Throwable t) {
                exceptions.add(t);
            } finally {
                finishLatch.countDown();
            }
        });

        // Thread 2: Concurrently places a new order requesting pB then pA (input reversed)
        executor.submit(() -> {
            try {
                startLatch.await();
                OrderRequest newReq = new OrderRequest(List.of(
                        new OrderItemRequest(pB.getId(), 1),
                        new OrderItemRequest(pA.getId(), 1)
                ));
                orderService.placeOrder(newReq);
            } catch (Throwable t) {
                exceptions.add(t);
            } finally {
                finishLatch.countDown();
            }
        });

        startLatch.countDown();
        finishLatch.await();
        executor.shutdown();

        // Assert: No deadlocks occurred (exceptions list empty)
        assertTrue(exceptions.isEmpty(), "Both operations should complete without deadlocks: " + exceptions);

        // Verify order status is CANCELLED
        assertEquals(OrderStatus.CANCELLED, orderRepository.findById(orderToCancelId).orElseThrow().getStatus());
    }

    @Test
    void shouldListOrdersWithPaginationAndOptionalStatusFilter() {
        // Arrange
        Product product = productRepository.save(
                new Product(null, "USB Microphone", "Studio condenser", new BigDecimal("80.00"), 20, true)
        );

        OrderResponse pending1 = orderService.placeOrder(new OrderRequest(List.of(new OrderItemRequest(product.getId(), 1))));
        OrderResponse pending2 = orderService.placeOrder(new OrderRequest(List.of(new OrderItemRequest(product.getId(), 2))));
        OrderResponse toCancel = orderService.placeOrder(new OrderRequest(List.of(new OrderItemRequest(product.getId(), 1))));
        orderService.cancelOrder(toCancel.getId());

        // Act 1: All orders paginated (size 2)
        PagedResponse<OrderResponse> allPage = orderService.getOrders(
                null, PageRequest.of(0, 2, Sort.by(Sort.Direction.ASC, "id"))
        );

        // Assert 1
        assertEquals(2, allPage.getContent().size());
        assertEquals(pending1.getId(), allPage.getContent().get(0).getId());
        assertEquals(pending2.getId(), allPage.getContent().get(1).getId());
        assertEquals(3, allPage.getTotalElements());
        assertEquals(2, allPage.getTotalPages());
        assertTrue(allPage.isFirst());
        assertFalse(allPage.isLast());
        assertEquals("USB Microphone", allPage.getContent().get(0).getItems().get(0).getProductName());

        // Act 2: Filtered by CANCELLED status
        PagedResponse<OrderResponse> cancelledPage = orderService.getOrders(
                OrderStatus.CANCELLED, PageRequest.of(0, 10)
        );

        // Assert 2
        assertEquals(1, cancelledPage.getContent().size());
        assertEquals(toCancel.getId(), cancelledPage.getContent().get(0).getId());
        assertEquals(OrderStatus.CANCELLED, cancelledPage.getContent().get(0).getStatus());
    }

    @Test
    void shouldConfirmAndCompleteOrderThroughLifecycleWithoutModifyingStock() {
        // Arrange: initial stock 10, place order for 3 -> remaining stock 7
        Product product = productRepository.save(
                new Product(null, "Ergonomic Chair", "Mesh office chair", new BigDecimal("250.00"), 10, true)
        );
        OrderResponse placedOrder = orderService.placeOrder(
                new OrderRequest(List.of(new OrderItemRequest(product.getId(), 3)))
        );
        Long orderId = placedOrder.getId();
        assertEquals(OrderStatus.PENDING, placedOrder.getStatus());
        assertEquals(7, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        // Act 1: Confirm (PENDING -> CONFIRMED)
        OrderResponse confirmedOrder = orderService.confirmOrder(orderId);
        assertEquals(OrderStatus.CONFIRMED, confirmedOrder.getStatus());
        assertEquals("Ergonomic Chair", confirmedOrder.getItems().get(0).getProductName());
        assertEquals(OrderStatus.CONFIRMED, orderRepository.findById(orderId).orElseThrow().getStatus());
        assertEquals(7, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        // Act 2: Complete (CONFIRMED -> COMPLETED)
        OrderResponse completedOrder = orderService.completeOrder(orderId);
        assertEquals(OrderStatus.COMPLETED, completedOrder.getStatus());
        assertEquals("Ergonomic Chair", completedOrder.getItems().get(0).getProductName());
        assertEquals(OrderStatus.COMPLETED, orderRepository.findById(orderId).orElseThrow().getStatus());
        assertEquals(7, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void shouldRejectInvalidLifecycleTransitionsInDatabase() {
        // Arrange: Create two orders
        Product product = productRepository.save(
                new Product(null, "Mechanical Switch Set", "Tactile", new BigDecimal("40.00"), 10, true)
        );
        Long order1Id = orderService.placeOrder(new OrderRequest(List.of(new OrderItemRequest(product.getId(), 2)))).getId();
        Long order2Id = orderService.placeOrder(new OrderRequest(List.of(new OrderItemRequest(product.getId(), 2)))).getId();
        // Remaining stock = 6

        // 1. PENDING order cannot jump directly to COMPLETED
        assertThrows(InvalidOrderStatusException.class, () -> orderService.completeOrder(order1Id));
        assertEquals(OrderStatus.PENDING, orderRepository.findById(order1Id).orElseThrow().getStatus());

        // 2. Confirm order1 -> cannot confirm again or cancel once CONFIRMED
        orderService.confirmOrder(order1Id);
        assertThrows(InvalidOrderStatusException.class, () -> orderService.confirmOrder(order1Id));
        assertThrows(InvalidOrderStatusException.class, () -> orderService.cancelOrder(order1Id));
        assertEquals(6, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        // 3. Complete order1 -> cannot cancel, confirm, or complete again once COMPLETED
        orderService.completeOrder(order1Id);
        assertThrows(InvalidOrderStatusException.class, () -> orderService.cancelOrder(order1Id));
        assertThrows(InvalidOrderStatusException.class, () -> orderService.confirmOrder(order1Id));
        assertThrows(InvalidOrderStatusException.class, () -> orderService.completeOrder(order1Id));
        assertEquals(6, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());

        // 4. Cancel order2 (stock 6 -> 8) -> cannot confirm or complete CANCELLED order
        orderService.cancelOrder(order2Id);
        assertEquals(8, productRepository.findById(product.getId()).orElseThrow().getStockQuantity());
        assertThrows(InvalidOrderStatusException.class, () -> orderService.confirmOrder(order2Id));
        assertThrows(InvalidOrderStatusException.class, () -> orderService.completeOrder(order2Id));
    }

    @Test
    void shouldHandleConcurrentConfirmAndCancelSafely() throws Exception {
        // Arrange: initial stock 20, place order for 4 units -> remaining stock 16
        Product product = productRepository.save(
                new Product(null, "USB Audio Interface", "2x2 XLR", new BigDecimal("180.00"), 20, true)
        );
        Long orderId = orderService.placeOrder(
                new OrderRequest(List.of(new OrderItemRequest(product.getId(), 4)))
        ).getId();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(2);

        List<OrderResponse> successes = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> exceptions = Collections.synchronizedList(new ArrayList<>());

        executor.submit(() -> {
            try {
                startLatch.await();
                successes.add(orderService.confirmOrder(orderId));
            } catch (Throwable t) {
                exceptions.add(t);
            } finally {
                finishLatch.countDown();
            }
        });

        executor.submit(() -> {
            try {
                startLatch.await();
                successes.add(orderService.cancelOrder(orderId));
            } catch (Throwable t) {
                exceptions.add(t);
            } finally {
                finishLatch.countDown();
            }
        });

        startLatch.countDown();
        finishLatch.await();
        executor.shutdown();

        // Assert: Exactly one transition won, the other failed with InvalidOrderStatusException
        assertEquals(1, successes.size(), "Exactly one concurrent transition should succeed");
        assertEquals(1, exceptions.size(), "The losing concurrent transition must fail");
        assertTrue(exceptions.get(0) instanceof InvalidOrderStatusException);

        Order finalOrder = orderRepository.findById(orderId).orElseThrow();
        int finalStock = productRepository.findById(product.getId()).orElseThrow().getStockQuantity();
        if (finalOrder.getStatus() == OrderStatus.CONFIRMED) {
            assertEquals(16, finalStock, "Stock must stay decremented when confirm wins");
        } else {
            assertEquals(OrderStatus.CANCELLED, finalOrder.getStatus());
            assertEquals(20, finalStock, "Stock must be restored when cancel wins");
        }
    }

    @Test
    void shouldHandleConcurrentCompletionsSafely() throws Exception {
        // Arrange
        Product product = productRepository.save(
                new Product(null, "Studio Monitor", "5-inch", new BigDecimal("200.00"), 10, true)
        );
        Long orderId = orderService.placeOrder(
                new OrderRequest(List.of(new OrderItemRequest(product.getId(), 2)))
        ).getId();
        orderService.confirmOrder(orderId);

        int threadCount = 3;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);

        List<OrderResponse> successes = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> exceptions = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    successes.add(orderService.completeOrder(orderId));
                } catch (Throwable t) {
                    exceptions.add(t);
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        finishLatch.await();
        executor.shutdown();

        // Assert
        assertEquals(1, successes.size(), "Exactly one concurrent completeOrder call should succeed");
        assertEquals(threadCount - 1, exceptions.size());
        assertTrue(exceptions.stream().allMatch(t -> t instanceof InvalidOrderStatusException));
        assertEquals(OrderStatus.COMPLETED, orderRepository.findById(orderId).orElseThrow().getStatus());
    }
}
