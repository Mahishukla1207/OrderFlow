package com.orderflow.orderflow;

import com.orderflow.orderflow.dto.OrderItemRequest;
import com.orderflow.orderflow.dto.OrderRequest;
import com.orderflow.orderflow.dto.OrderResponse;
import com.orderflow.orderflow.dto.PagedResponse;
import com.orderflow.orderflow.exception.InactiveProductException;
import com.orderflow.orderflow.exception.InsufficientStockException;
import com.orderflow.orderflow.exception.InvalidOrderStatusException;
import com.orderflow.orderflow.exception.OrderNotFoundException;
import com.orderflow.orderflow.exception.ProductNotFoundException;
import com.orderflow.orderflow.model.Order;
import com.orderflow.orderflow.model.OrderItem;
import com.orderflow.orderflow.model.OrderStatus;
import com.orderflow.orderflow.model.Product;
import com.orderflow.orderflow.repository.OrderRepository;
import com.orderflow.orderflow.repository.ProductRepository;
import com.orderflow.orderflow.service.OrderService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CacheManager cacheManager;

    @InjectMocks
    private OrderService orderService;

    @BeforeEach
    void setUpTransactionSynchronization() {
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDownTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void placeOrder_shouldSucceedWithSingleItem() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 10, true);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order o = invocation.getArgument(0);
            o.setId(100L);
            return o;
        });

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 2)));

        // Act
        OrderResponse response = orderService.placeOrder(request);

        // Assert
        assertNotNull(response);
        assertEquals(100L, response.getId());
        assertEquals(OrderStatus.PENDING, response.getStatus());
        assertEquals(new BigDecimal("2400.00"), response.getTotalAmount());
        assertEquals(1, response.getItems().size());
        assertEquals("Laptop", response.getItems().get(0).getProductName());
        assertEquals(2, response.getItems().get(0).getQuantity());
        assertEquals(new BigDecimal("1200.00"), response.getItems().get(0).getUnitPrice());
        assertEquals(new BigDecimal("2400.00"), response.getItems().get(0).getSubtotal());

        // Verify product stock decreased
        assertEquals(8, product.getStockQuantity());
        verify(productRepository).save(product);
        verify(orderRepository).save(any(Order.class));
    }

    @Test
    void placeOrder_shouldSucceedWithMultipleItemsAndCalculateTotalsCorrectly() {
        // Arrange
        Product p1 = new Product(1L, "Keyboard", "Mechanical", new BigDecimal("100.00"), 15, true);
        Product p2 = new Product(2L, "Mouse", "Wireless", new BigDecimal("50.00"), 20, true);

        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(p1));
        when(productRepository.findByIdWithPessimisticLock(2L)).thenReturn(Optional.of(p2));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order o = invocation.getArgument(0);
            o.setId(200L);
            return o;
        });

        OrderRequest request = new OrderRequest(List.of(
                new OrderItemRequest(1L, 2), // 2 * 100 = 200
                new OrderItemRequest(2L, 3)  // 3 * 50 = 150
        ));

        // Act
        OrderResponse response = orderService.placeOrder(request);

        // Assert
        assertNotNull(response);
        assertEquals(new BigDecimal("350.00"), response.getTotalAmount());
        assertEquals(2, response.getItems().size());
        assertEquals(new BigDecimal("200.00"), response.getItems().get(0).getSubtotal());
        assertEquals(new BigDecimal("150.00"), response.getItems().get(1).getSubtotal());

        // Verify stock decreases
        assertEquals(13, p1.getStockQuantity());
        assertEquals(17, p2.getStockQuantity());
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenProductNotFound() {
        // Arrange
        when(productRepository.findByIdWithPessimisticLock(99L)).thenReturn(Optional.empty());
        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(99L, 1)));

        // Act & Assert
        assertThrows(ProductNotFoundException.class, () -> orderService.placeOrder(request));
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenProductIsInactive() {
        // Arrange
        Product inactiveProduct = new Product(1L, "Discontinued Item", "Desc", new BigDecimal("50.00"), 10, false);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(inactiveProduct));
        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 1)));

        // Act & Assert
        assertThrows(InactiveProductException.class, () -> orderService.placeOrder(request));
        verify(productRepository, never()).save(inactiveProduct);
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenStockIsInsufficient() {
        // Arrange
        Product product = new Product(1L, "Limited Item", "Desc", new BigDecimal("10.00"), 3, true);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 5)));

        // Act & Assert
        assertThrows(InsufficientStockException.class, () -> orderService.placeOrder(request));
        assertEquals(3, product.getStockQuantity()); // Stock unchanged
        verify(orderRepository, never()).save(any(Order.class));
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenQuantityIsInvalid() {
        // Arrange
        OrderRequest zeroQtyRequest = new OrderRequest(List.of(new OrderItemRequest(1L, 0)));
        OrderRequest negativeQtyRequest = new OrderRequest(List.of(new OrderItemRequest(1L, -2)));

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> orderService.placeOrder(zeroQtyRequest));
        assertThrows(IllegalArgumentException.class, () -> orderService.placeOrder(negativeQtyRequest));
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenProductIdIsZeroOrNegative() {
        // Arrange
        OrderRequest zeroIdRequest = new OrderRequest(List.of(new OrderItemRequest(0L, 1)));
        OrderRequest negativeIdRequest = new OrderRequest(List.of(new OrderItemRequest(-5L, 1)));

        // Act & Assert
        IllegalArgumentException exZero = assertThrows(IllegalArgumentException.class,
                () -> orderService.placeOrder(zeroIdRequest));
        assertTrue(exZero.getMessage().contains("Product ID must be a positive number"));

        IllegalArgumentException exNeg = assertThrows(IllegalArgumentException.class,
                () -> orderService.placeOrder(negativeIdRequest));
        assertTrue(exNeg.getMessage().contains("Product ID must be a positive number"));

        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_shouldAcquireLocksInAscendingProductIdOrderEvenWhenRequestOrderIsDescending() {
        // Arrange - Request provides product 20 first, then product 10
        Product p10 = new Product(10L, "Item 10", "Desc 10", new BigDecimal("30.00"), 5, true);
        Product p20 = new Product(20L, "Item 20", "Desc 20", new BigDecimal("40.00"), 5, true);

        when(productRepository.findByIdWithPessimisticLock(10L)).thenReturn(Optional.of(p10));
        when(productRepository.findByIdWithPessimisticLock(20L)).thenReturn(Optional.of(p20));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderRequest request = new OrderRequest(List.of(
                new OrderItemRequest(20L, 1),
                new OrderItemRequest(10L, 2)
        ));

        // Act
        OrderResponse response = orderService.placeOrder(request);

        // Assert - Lock acquisition order must be ascending by product ID (10L first, then 20L)
        InOrder inOrder = inOrder(productRepository);
        inOrder.verify(productRepository).findByIdWithPessimisticLock(10L);
        inOrder.verify(productRepository).findByIdWithPessimisticLock(20L);

        assertEquals(new BigDecimal("100.00"), response.getTotalAmount()); // 2*30 + 1*40 = 100
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenDuplicateProductIdsProvided() {
        // Arrange - Request has duplicate product ID 1L
        OrderRequest duplicateRequest = new OrderRequest(List.of(
                new OrderItemRequest(1L, 2),
                new OrderItemRequest(1L, 3)
        ));

        // Act & Assert
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> orderService.placeOrder(duplicateRequest));
        assertTrue(ex.getMessage().contains("Duplicate product ID"));
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_shouldThrowExceptionWhenRequestOrItemsEmpty() {
        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> orderService.placeOrder(null));
        assertThrows(IllegalArgumentException.class, () -> orderService.placeOrder(new OrderRequest(null)));
        assertThrows(IllegalArgumentException.class, () -> orderService.placeOrder(new OrderRequest(List.of())));
    }

    @Test
    void placeOrder_shouldSaveOrderWithAssociationUsingAddOrderItemHelper() {
        // Arrange
        Product product = new Product(1L, "Book", "Fiction", new BigDecimal("25.00"), 10, true);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenReturn(product);

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        when(orderRepository.save(orderCaptor.capture())).thenAnswer(invocation -> {
            Order o = invocation.getArgument(0);
            o.setId(50L);
            return o;
        });

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 2)));

        // Act
        orderService.placeOrder(request);

        // Assert Order entity capture
        Order capturedOrder = orderCaptor.getValue();
        assertEquals(new BigDecimal("50.00"), capturedOrder.getTotalAmount());
        assertEquals(OrderStatus.PENDING, capturedOrder.getStatus());
        assertNotNull(capturedOrder.getCreatedAt());
        assertEquals(1, capturedOrder.getOrderItems().size());
        assertEquals(capturedOrder, capturedOrder.getOrderItems().get(0).getOrder());
    }

    @Test
    void getOrderById_shouldReturnOrderWhenFound() {
        // Arrange
        Product product = new Product(1L, "Book", "Fiction", new BigDecimal("25.00"), 10, true);
        Order order = new Order(new BigDecimal("100.00"), OrderStatus.CONFIRMED, LocalDateTime.now());
        order.setId(10L);
        order.addOrderItem(new OrderItem(product, 4, new BigDecimal("25.00"), new BigDecimal("100.00")));
        when(orderRepository.findByIdWithItems(10L)).thenReturn(Optional.of(order));

        // Act
        Optional<OrderResponse> result = orderService.getOrderById(10L);

        // Assert
        assertTrue(result.isPresent());
        assertEquals(10L, result.get().getId());
        assertEquals(OrderStatus.CONFIRMED, result.get().getStatus());
        assertEquals(1, result.get().getItems().size());
        assertEquals("Book", result.get().getItems().get(0).getProductName());
    }

    @Test
    void getOrderById_shouldReturnEmptyWhenNotFound() {
        // Arrange
        when(orderRepository.findByIdWithItems(999L)).thenReturn(Optional.empty());

        // Act
        Optional<OrderResponse> result = orderService.getOrderById(999L);

        // Assert
        assertTrue(result.isEmpty());
    }

    @Test
    void cancelOrder_shouldCancelPendingOrderAndRestoreProductStock() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 5, true);
        Order order = new Order(new BigDecimal("2400.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(10L);
        order.addOrderItem(new OrderItem(product, 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")));

        when(orderRepository.findByIdWithPessimisticLock(10L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(10L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        OrderResponse response = orderService.cancelOrder(10L);

        // Assert
        assertNotNull(response);
        assertEquals(10L, response.getId());
        assertEquals(OrderStatus.CANCELLED, response.getStatus());
        assertEquals(7, product.getStockQuantity()); // 5 + 2 = 7
        assertEquals(OrderStatus.CANCELLED, order.getStatus());

        verify(orderRepository).findByIdWithPessimisticLock(10L);
        verify(productRepository).findByIdWithPessimisticLock(1L);
        verify(productRepository).save(product);
        verify(orderRepository).save(order);
    }

    @Test
    void cancelOrder_shouldRestoreStockInAscendingProductIdOrder() {
        // Arrange
        Product p50 = new Product(50L, "Monitor", "4K", new BigDecimal("400.00"), 10, true);
        Product p10 = new Product(10L, "Mouse", "Gaming", new BigDecimal("50.00"), 20, true);

        Order order = new Order(new BigDecimal("900.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(20L);
        // Add item with ID 50 first, then ID 10
        order.addOrderItem(new OrderItem(p50, 2, new BigDecimal("400.00"), new BigDecimal("800.00")));
        order.addOrderItem(new OrderItem(p10, 2, new BigDecimal("50.00"), new BigDecimal("100.00")));

        when(orderRepository.findByIdWithPessimisticLock(20L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(20L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdWithPessimisticLock(10L)).thenReturn(Optional.of(p10));
        when(productRepository.findByIdWithPessimisticLock(50L)).thenReturn(Optional.of(p50));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        OrderResponse response = orderService.cancelOrder(20L);

        // Assert
        assertEquals(OrderStatus.CANCELLED, response.getStatus());
        assertEquals(12, p50.getStockQuantity());
        assertEquals(22, p10.getStockQuantity());

        // Verify product locks were acquired in ascending order (10L before 50L)
        InOrder inOrder = inOrder(productRepository);
        inOrder.verify(productRepository).findByIdWithPessimisticLock(10L);
        inOrder.verify(productRepository).findByIdWithPessimisticLock(50L);
    }

    @Test
    void cancelOrder_shouldAggregateQuantityWhenOrderContainsDuplicateProductItems() {
        // Arrange: defensive check for multiple items referencing the same product
        Product product = new Product(1L, "Keyboard", "Mechanical", new BigDecimal("100.00"), 10, true);
        Order order = new Order(new BigDecimal("500.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(30L);
        order.addOrderItem(new OrderItem(product, 2, new BigDecimal("100.00"), new BigDecimal("200.00")));
        order.addOrderItem(new OrderItem(product, 3, new BigDecimal("100.00"), new BigDecimal("300.00")));

        when(orderRepository.findByIdWithPessimisticLock(30L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(30L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        OrderResponse response = orderService.cancelOrder(30L);

        // Assert
        assertEquals(OrderStatus.CANCELLED, response.getStatus());
        assertEquals(15, product.getStockQuantity()); // 10 + 2 + 3 = 15
        verify(productRepository).save(product);
    }

    @Test
    void cancelOrder_shouldThrowOrderNotFoundExceptionWhenOrderDoesNotExist() {
        // Arrange
        when(orderRepository.findByIdWithPessimisticLock(999L)).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(OrderNotFoundException.class, () -> orderService.cancelOrder(999L));
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelOrder_shouldThrowInvalidOrderStatusExceptionWhenOrderIsAlreadyCancelled() {
        // Arrange
        Order order = new Order(new BigDecimal("100.00"), OrderStatus.CANCELLED, LocalDateTime.now());
        order.setId(40L);
        when(orderRepository.findByIdWithPessimisticLock(40L)).thenReturn(Optional.of(order));

        // Act & Assert
        InvalidOrderStatusException ex = assertThrows(InvalidOrderStatusException.class, () -> orderService.cancelOrder(40L));
        assertTrue(ex.getMessage().contains("CANCELLED"));
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void cancelOrder_shouldThrowInvalidOrderStatusExceptionWhenOrderIsConfirmed() {
        // Arrange
        Order order = new Order(new BigDecimal("100.00"), OrderStatus.CONFIRMED, LocalDateTime.now());
        order.setId(41L);
        when(orderRepository.findByIdWithPessimisticLock(41L)).thenReturn(Optional.of(order));

        // Act & Assert
        InvalidOrderStatusException ex = assertThrows(InvalidOrderStatusException.class, () -> orderService.cancelOrder(41L));
        assertTrue(ex.getMessage().contains("CONFIRMED"));
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    void cancelOrder_shouldThrowInvalidOrderStatusExceptionWhenOrderIsCompleted() {
        // Arrange
        Order order = new Order(new BigDecimal("100.00"), OrderStatus.COMPLETED, LocalDateTime.now());
        order.setId(42L);
        when(orderRepository.findByIdWithPessimisticLock(42L)).thenReturn(Optional.of(order));

        // Act & Assert
        InvalidOrderStatusException ex = assertThrows(InvalidOrderStatusException.class, () -> orderService.cancelOrder(42L));
        assertTrue(ex.getMessage().contains("COMPLETED"));
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    void cancelOrder_shouldThrowIllegalArgumentExceptionWhenIdIsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> orderService.cancelOrder(null));
        assertThrows(IllegalArgumentException.class, () -> orderService.cancelOrder(0L));
        assertThrows(IllegalArgumentException.class, () -> orderService.cancelOrder(-5L));
        verify(orderRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    void cancelOrder_shouldThrowProductNotFoundExceptionWhenReferencedProductMissing() {
        // Arrange
        Product product = new Product(1L, "Missing Product", "Desc", new BigDecimal("100.00"), 5, true);
        Order order = new Order(new BigDecimal("100.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(50L);
        order.addOrderItem(new OrderItem(product, 1, new BigDecimal("100.00"), new BigDecimal("100.00")));

        when(orderRepository.findByIdWithPessimisticLock(50L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(50L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(ProductNotFoundException.class, () -> orderService.cancelOrder(50L));
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void getOrders_shouldReturnAllOrdersWithPaginationWhenStatusIsNull() {
        // Arrange
        Product product = new Product(1L, "Keyboard", "Mechanical", new BigDecimal("100.00"), 10, true);
        Order order1 = new Order(new BigDecimal("200.00"), OrderStatus.PENDING, LocalDateTime.now());
        order1.setId(2L);
        order1.addOrderItem(new OrderItem(product, 2, new BigDecimal("100.00"), new BigDecimal("200.00")));

        Order order2 = new Order(new BigDecimal("100.00"), OrderStatus.CANCELLED, LocalDateTime.now().minusHours(1));
        order2.setId(1L);
        order2.addOrderItem(new OrderItem(product, 1, new BigDecimal("100.00"), new BigDecimal("100.00")));

        Pageable pageable = PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Order> orderPage = new PageImpl<>(List.of(order1, order2), pageable, 5);

        when(orderRepository.findAll(pageable)).thenReturn(orderPage);
        when(orderRepository.findAllByIdInWithItems(List.of(2L, 1L))).thenReturn(List.of(order2, order1));

        // Act
        PagedResponse<OrderResponse> result = orderService.getOrders(null, pageable);

        // Assert - Preserves original page sort order (order1 id=2, then order2 id=1)
        assertNotNull(result);
        assertEquals(2, result.getContent().size());
        assertEquals(2L, result.getContent().get(0).getId());
        assertEquals(1L, result.getContent().get(1).getId());
        assertEquals(0, result.getPage());
        assertEquals(2, result.getSize());
        assertEquals(5, result.getTotalElements());
        assertEquals(3, result.getTotalPages());
        assertTrue(result.isFirst());
        assertFalse(result.isLast());

        verify(orderRepository).findAll(pageable);
        verify(orderRepository, never()).findByStatus(any(), any(Pageable.class));
        verify(orderRepository).findAllByIdInWithItems(List.of(2L, 1L));
    }

    @Test
    void getOrders_shouldFilterByStatusWhenStatusIsProvided() {
        // Arrange
        Product product = new Product(1L, "Mouse", "Wireless", new BigDecimal("50.00"), 10, true);
        Order pendingOrder = new Order(new BigDecimal("50.00"), OrderStatus.PENDING, LocalDateTime.now());
        pendingOrder.setId(10L);
        pendingOrder.addOrderItem(new OrderItem(product, 1, new BigDecimal("50.00"), new BigDecimal("50.00")));

        Pageable pageable = PageRequest.of(0, 10);
        Page<Order> orderPage = new PageImpl<>(List.of(pendingOrder), pageable, 1);

        when(orderRepository.findByStatus(OrderStatus.PENDING, pageable)).thenReturn(orderPage);
        when(orderRepository.findAllByIdInWithItems(List.of(10L))).thenReturn(List.of(pendingOrder));

        // Act
        PagedResponse<OrderResponse> result = orderService.getOrders(OrderStatus.PENDING, pageable);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals(OrderStatus.PENDING, result.getContent().get(0).getStatus());
        assertEquals(1, result.getTotalElements());
        assertTrue(result.isFirst());
        assertTrue(result.isLast());

        verify(orderRepository).findByStatus(OrderStatus.PENDING, pageable);
        verify(orderRepository, never()).findAll(any(Pageable.class));
        verify(orderRepository).findAllByIdInWithItems(List.of(10L));
    }

    @Test
    void getOrders_shouldReturnEmptyPagedResponseWithoutFetchingItemsWhenPageIsEmpty() {
        // Arrange
        Pageable pageable = PageRequest.of(2, 10);
        Page<Order> emptyPage = new PageImpl<>(List.of(), pageable, 0);
        when(orderRepository.findAll(pageable)).thenReturn(emptyPage);

        // Act
        PagedResponse<OrderResponse> result = orderService.getOrders(null, pageable);

        // Assert
        assertNotNull(result);
        assertTrue(result.getContent().isEmpty());
        assertEquals(2, result.getPage());
        assertEquals(10, result.getSize());
        assertEquals(0, result.getTotalElements());
        verify(orderRepository, never()).findAllByIdInWithItems(any());
    }

    @Test
    void getOrders_shouldThrowIllegalArgumentExceptionWhenPageableIsNull() {
        assertThrows(IllegalArgumentException.class, () -> orderService.getOrders(null, null));
        verify(orderRepository, never()).findAll(any(Pageable.class));
        verify(orderRepository, never()).findByStatus(any(), any(Pageable.class));
    }

    @Test
    void confirmOrder_shouldConfirmPendingOrderAndNotModifyStock() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 8, true);
        Order order = new Order(new BigDecimal("2400.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(10L);
        order.addOrderItem(new OrderItem(product, 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")));

        when(orderRepository.findByIdWithPessimisticLock(10L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(10L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        OrderResponse response = orderService.confirmOrder(10L);

        // Assert
        assertNotNull(response);
        assertEquals(10L, response.getId());
        assertEquals(OrderStatus.CONFIRMED, response.getStatus());
        assertEquals(1, response.getItems().size());
        assertEquals("Laptop", response.getItems().get(0).getProductName());
        assertEquals(8, product.getStockQuantity());

        verify(orderRepository).findByIdWithPessimisticLock(10L);
        verify(orderRepository).findByIdWithItems(10L);
        verify(orderRepository).save(order);
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(productRepository, never()).save(any());
    }

    @Test
    void confirmOrder_shouldThrowOrderNotFoundExceptionWhenOrderDoesNotExist() {
        when(orderRepository.findByIdWithPessimisticLock(999L)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> orderService.confirmOrder(999L));
        verify(orderRepository, never()).save(any());
        verify(productRepository, never()).save(any());
    }

    @Test
    void confirmOrder_shouldThrowInvalidOrderStatusExceptionWhenOrderIsNotPending() {
        for (OrderStatus nonPending : List.of(OrderStatus.CONFIRMED, OrderStatus.CANCELLED, OrderStatus.COMPLETED)) {
            Order order = new Order(new BigDecimal("100.00"), nonPending, LocalDateTime.now());
            order.setId(11L);
            when(orderRepository.findByIdWithPessimisticLock(11L)).thenReturn(Optional.of(order));

            InvalidOrderStatusException ex = assertThrows(
                    InvalidOrderStatusException.class, () -> orderService.confirmOrder(11L)
            );
            assertTrue(ex.getMessage().contains(nonPending.name()));
        }
        verify(orderRepository, never()).save(any());
    }

    @Test
    void confirmOrder_shouldThrowIllegalArgumentExceptionWhenIdIsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> orderService.confirmOrder(null));
        assertThrows(IllegalArgumentException.class, () -> orderService.confirmOrder(0L));
        assertThrows(IllegalArgumentException.class, () -> orderService.confirmOrder(-5L));
        verify(orderRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    void completeOrder_shouldCompleteConfirmedOrderAndNotModifyStock() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 8, true);
        Order order = new Order(new BigDecimal("2400.00"), OrderStatus.CONFIRMED, LocalDateTime.now());
        order.setId(20L);
        order.addOrderItem(new OrderItem(product, 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")));

        when(orderRepository.findByIdWithPessimisticLock(20L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(20L)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        OrderResponse response = orderService.completeOrder(20L);

        // Assert
        assertNotNull(response);
        assertEquals(20L, response.getId());
        assertEquals(OrderStatus.COMPLETED, response.getStatus());
        assertEquals(1, response.getItems().size());
        assertEquals("Laptop", response.getItems().get(0).getProductName());
        assertEquals(8, product.getStockQuantity());

        verify(orderRepository).findByIdWithPessimisticLock(20L);
        verify(orderRepository).findByIdWithItems(20L);
        verify(orderRepository).save(order);
        verify(productRepository, never()).findByIdWithPessimisticLock(any());
        verify(productRepository, never()).save(any());
    }

    @Test
    void completeOrder_shouldThrowOrderNotFoundExceptionWhenOrderDoesNotExist() {
        when(orderRepository.findByIdWithPessimisticLock(999L)).thenReturn(Optional.empty());

        assertThrows(OrderNotFoundException.class, () -> orderService.completeOrder(999L));
        verify(orderRepository, never()).save(any());
        verify(productRepository, never()).save(any());
    }

    @Test
    void completeOrder_shouldThrowInvalidOrderStatusExceptionWhenOrderIsNotConfirmed() {
        for (OrderStatus nonConfirmed : List.of(OrderStatus.PENDING, OrderStatus.CANCELLED, OrderStatus.COMPLETED)) {
            Order order = new Order(new BigDecimal("100.00"), nonConfirmed, LocalDateTime.now());
            order.setId(21L);
            when(orderRepository.findByIdWithPessimisticLock(21L)).thenReturn(Optional.of(order));

            InvalidOrderStatusException ex = assertThrows(
                    InvalidOrderStatusException.class, () -> orderService.completeOrder(21L)
            );
            assertTrue(ex.getMessage().contains(nonConfirmed.name()));
        }
        verify(orderRepository, never()).save(any());
    }

    @Test
    void completeOrder_shouldThrowIllegalArgumentExceptionWhenIdIsInvalid() {
        assertThrows(IllegalArgumentException.class, () -> orderService.completeOrder(null));
        assertThrows(IllegalArgumentException.class, () -> orderService.completeOrder(0L));
        assertThrows(IllegalArgumentException.class, () -> orderService.completeOrder(-5L));
        verify(orderRepository, never()).findByIdWithPessimisticLock(any());
    }

    @Test
    void placeOrder_shouldRegisterSynchronizationAndClearProductCachesOnlyAfterCommit() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 10, true);
        Cache productByIdCache = mock(Cache.class);
        Cache productListCache = mock(Cache.class);

        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order o = invocation.getArgument(0);
            o.setId(100L);
            return o;
        });
        when(cacheManager.getCache("productById")).thenReturn(productByIdCache);
        when(cacheManager.getCache("productList")).thenReturn(productListCache);

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 2)));

        // Act
        orderService.placeOrder(request);

        // Assert - callback registered, caches NOT cleared before commit
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());
        verifyNoInteractions(cacheManager, productByIdCache, productListCache);

        // Simulate commit
        synchronizations.get(0).afterCommit();

        // Assert - both caches cleared after commit
        verify(cacheManager).getCache("productById");
        verify(cacheManager).getCache("productList");
        verify(productByIdCache).clear();
        verify(productListCache).clear();
    }

    @Test
    void cancelOrder_shouldRegisterSynchronizationAndClearProductCachesOnlyAfterCommit() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 5, true);
        Order order = new Order(new BigDecimal("2400.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(10L);
        order.addOrderItem(new OrderItem(product, 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")));

        Cache productByIdCache = mock(Cache.class);
        Cache productListCache = mock(Cache.class);

        when(orderRepository.findByIdWithPessimisticLock(10L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(10L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(cacheManager.getCache("productById")).thenReturn(productByIdCache);
        when(cacheManager.getCache("productList")).thenReturn(productListCache);

        // Act
        orderService.cancelOrder(10L);

        // Assert - callback registered, caches NOT cleared before commit
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());
        verifyNoInteractions(cacheManager, productByIdCache, productListCache);

        // Simulate commit
        synchronizations.get(0).afterCommit();

        // Assert - both caches cleared after commit
        verify(cacheManager).getCache("productById");
        verify(cacheManager).getCache("productList");
        verify(productByIdCache).clear();
        verify(productListCache).clear();
    }

    @Test
    void placeOrder_shouldNotClearCachesWhenTransactionRollsBack() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 10, true);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> {
            Order o = invocation.getArgument(0);
            o.setId(100L);
            return o;
        });

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 2)));

        // Act
        orderService.placeOrder(request);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());

        // Simulate rollback instead of commit
        synchronizations.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        // Assert
        verifyNoInteractions(cacheManager);
    }

    @Test
    void cancelOrder_shouldNotClearCachesWhenTransactionRollsBack() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 5, true);
        Order order = new Order(new BigDecimal("2400.00"), OrderStatus.PENDING, LocalDateTime.now());
        order.setId(10L);
        order.addOrderItem(new OrderItem(product, 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")));

        when(orderRepository.findByIdWithPessimisticLock(10L)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdWithItems(10L)).thenReturn(Optional.of(order));
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        orderService.cancelOrder(10L);
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());

        // Simulate rollback instead of commit
        synchronizations.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);

        // Assert
        verifyNoInteractions(cacheManager);
    }

    @Test
    void placeOrder_shouldNotRegisterSynchronizationOrClearCachesWhenExceptionOccurs() {
        // Arrange
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 1, true);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 5)));

        // Act & Assert
        assertThrows(InsufficientStockException.class, () -> orderService.placeOrder(request));
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        verifyNoInteractions(cacheManager);
    }

    @Test
    void placeOrder_shouldThrowIllegalStateExceptionWhenTransactionSynchronizationIsInactive() {
        // Arrange
        TransactionSynchronizationManager.clearSynchronization();
        Product product = new Product(1L, "Laptop", "High end", new BigDecimal("1200.00"), 10, true);
        when(productRepository.findByIdWithPessimisticLock(1L)).thenReturn(Optional.of(product));
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(invocation -> invocation.getArgument(0));

        OrderRequest request = new OrderRequest(List.of(new OrderItemRequest(1L, 2)));

        // Act & Assert
        assertThrows(IllegalStateException.class, () -> orderService.placeOrder(request));
        verifyNoInteractions(cacheManager);
    }
}
