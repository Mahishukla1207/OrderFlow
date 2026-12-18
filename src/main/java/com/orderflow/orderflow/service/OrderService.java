package com.orderflow.orderflow.service;

import com.orderflow.orderflow.dto.OrderItemRequest;
import com.orderflow.orderflow.dto.OrderItemResponse;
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
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final CacheManager cacheManager;

    public OrderService(
            OrderRepository orderRepository,
            ProductRepository productRepository,
            CacheManager cacheManager) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.cacheManager = Objects.requireNonNull(cacheManager, "CacheManager must not be null");
    }

    @Transactional
    public OrderResponse placeOrder(OrderRequest request) {
        validateOrderRequest(request);

        // Sort items by product ID in ascending order to prevent deadlocks under concurrent multi-product orders
        List<OrderItemRequest> sortedItemRequests = request.getItems().stream()
                .sorted(Comparator.comparing(OrderItemRequest::getProductId))
                .toList();

        BigDecimal totalAmount = BigDecimal.ZERO;
        Order order = new Order(BigDecimal.ZERO, OrderStatus.PENDING, LocalDateTime.now());

        for (OrderItemRequest itemRequest : sortedItemRequests) {
            Long productId = itemRequest.getProductId();
            Integer requestedQuantity = itemRequest.getQuantity();

            // Retrieve product with pessimistic write lock in ascending product ID order
            Product product = productRepository.findByIdWithPessimisticLock(productId)
                    .orElseThrow(() -> new ProductNotFoundException(productId));

            if (!Boolean.TRUE.equals(product.getActive())) {
                throw new InactiveProductException(productId);
            }

            int availableStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
            if (availableStock < requestedQuantity) {
                throw new InsufficientStockException(
                        "Insufficient stock for product: " + product.getName()
                                + " (ID: " + product.getId() + "). Requested: " + requestedQuantity
                                + ", Available: " + availableStock
                );
            }

            // Decrease product stock by requested quantity
            product.setStockQuantity(availableStock - requestedQuantity);
            productRepository.save(product);

            // Compute unit price and subtotal strictly from persisted Product entity
            BigDecimal unitPrice = product.getPrice();
            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(requestedQuantity));
            totalAmount = totalAmount.add(subtotal);

            // Associate OrderItem with Order via helper method
            OrderItem orderItem = new OrderItem(product, requestedQuantity, unitPrice, subtotal);
            order.addOrderItem(orderItem);
        }

        order.setTotalAmount(totalAmount);
        Order savedOrder = orderRepository.save(order);
        evictProductCachesAfterCommit();

        return mapToOrderResponse(savedOrder);
    }

    @Transactional(readOnly = true)
    public Optional<OrderResponse> getOrderById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return orderRepository.findByIdWithItems(id).map(this::mapToOrderResponse);
    }

    @Transactional(readOnly = true)
    public PagedResponse<OrderResponse> getOrders(OrderStatus status, Pageable pageable) {
        if (pageable == null) {
            throw new IllegalArgumentException("Pageable must not be null");
        }

        Page<Order> orderPage = (status != null)
                ? orderRepository.findByStatus(status, pageable)
                : orderRepository.findAll(pageable);

        if (orderPage.isEmpty()) {
            return PagedResponse.from(orderPage.map(this::mapToOrderResponse));
        }

        List<Long> orderIds = orderPage.getContent().stream()
                .map(Order::getId)
                .filter(Objects::nonNull)
                .toList();

        Map<Long, Order> ordersById = orderIds.isEmpty()
                ? Map.of()
                : orderRepository.findAllByIdInWithItems(orderIds).stream()
                        .collect(Collectors.toMap(Order::getId, Function.identity(), (first, second) -> first));

        Page<OrderResponse> responsePage = orderPage.map(order ->
                mapToOrderResponse(ordersById.getOrDefault(order.getId(), order)));

        return PagedResponse.from(responsePage);
    }

    @Transactional
    public OrderResponse confirmOrder(Long id) {
        return transitionOrderStatus(id, OrderStatus.PENDING, OrderStatus.CONFIRMED, "confirmed");
    }

    @Transactional
    public OrderResponse completeOrder(Long id) {
        return transitionOrderStatus(id, OrderStatus.CONFIRMED, OrderStatus.COMPLETED, "completed");
    }

    @Transactional
    public OrderResponse cancelOrder(Long id) {
        validatePositiveOrderId(id);

        // 1. Acquire dedicated pessimistic write lock on the Order row and validate PENDING status
        Order order = lockOrderAndValidateStatus(id, OrderStatus.PENDING, "cancelled");

        // 2. Retrieve items safely after acquiring the Order lock to avoid lazy-loading issues
        Order orderWithItems = orderRepository.findByIdWithItems(id).orElse(order);

        // 3. Aggregate quantities per product ID to restore
        Map<Long, Integer> productQuantities = new HashMap<>();
        if (orderWithItems.getOrderItems() != null) {
            for (OrderItem item : orderWithItems.getOrderItems()) {
                if (item.getProduct() != null && item.getProduct().getId() != null) {
                    Long productId = item.getProduct().getId();
                    int qty = item.getQuantity() != null ? item.getQuantity() : 0;
                    productQuantities.merge(productId, qty, Integer::sum);
                }
            }
        }

        // 4. Acquire pessimistic write lock on products in ascending product ID order and restore stock
        List<Long> sortedProductIds = productQuantities.keySet().stream()
                .sorted()
                .toList();

        for (Long productId : sortedProductIds) {
            Product product = productRepository.findByIdWithPessimisticLock(productId)
                    .orElseThrow(() -> new ProductNotFoundException(productId));

            int quantityToRestore = productQuantities.get(productId);
            int currentStock = product.getStockQuantity() != null ? product.getStockQuantity() : 0;
            product.setStockQuantity(currentStock + quantityToRestore);
            productRepository.save(product);
        }

        // 5. Update order status to CANCELLED only after stock restoration succeeds
        order.setStatus(OrderStatus.CANCELLED);
        Order savedOrder = orderRepository.save(order);
        evictProductCachesAfterCommit();

        return mapToOrderResponse(savedOrder);
    }

    private OrderResponse transitionOrderStatus(
            Long id,
            OrderStatus expectedStatus,
            OrderStatus targetStatus,
            String actionVerb) {
        validatePositiveOrderId(id);

        Order order = lockOrderAndValidateStatus(id, expectedStatus, actionVerb);
        Order orderWithItems = orderRepository.findByIdWithItems(id).orElse(order);

        orderWithItems.setStatus(targetStatus);
        Order savedOrder = orderRepository.save(orderWithItems);

        return mapToOrderResponse(savedOrder);
    }

    private void validatePositiveOrderId(Long id) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException("Order ID must be a positive number");
        }
    }

    private Order lockOrderAndValidateStatus(Long id, OrderStatus expectedStatus, String actionVerb) {
        Order order = orderRepository.findByIdWithPessimisticLock(id)
                .orElseThrow(() -> new OrderNotFoundException(id));

        if (order.getStatus() != expectedStatus) {
            throw new InvalidOrderStatusException(
                    "Order with ID " + id + " cannot be " + actionVerb + " because it is in " + order.getStatus() + " status"
            );
        }
        return order;
    }

    private void validateOrderRequest(OrderRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Order request must not be null");
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one item");
        }

        // Duplicate policy and ID/quantity validation
        Set<Long> seenProductIds = new HashSet<>();
        for (OrderItemRequest item : request.getItems()) {
            if (item.getProductId() == null || item.getProductId() <= 0) {
                throw new IllegalArgumentException("Product ID must be a positive number");
            }
            if (item.getQuantity() == null || item.getQuantity() < 1) {
                throw new IllegalArgumentException("Quantity must be at least 1 for product ID: " + item.getProductId());
            }
            if (!seenProductIds.add(item.getProductId())) {
                throw new IllegalArgumentException("Duplicate product ID found in order request: " + item.getProductId());
            }
        }
    }

    private void evictProductCachesAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException(
                    "Transaction synchronization must be active to schedule post-commit cache eviction"
            );
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evictProductCaches();
            }
        });
    }

    private void evictProductCaches() {
        for (String cacheName : List.of("productById", "productList")) {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
            }
        }
    }

    private OrderResponse mapToOrderResponse(Order order) {
        List<OrderItemResponse> itemResponses = new ArrayList<>();
        if (order.getOrderItems() != null) {
            for (OrderItem item : order.getOrderItems()) {
                itemResponses.add(new OrderItemResponse(
                        item.getId(),
                        item.getProduct().getId(),
                        item.getProduct().getName(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getSubtotal()
                ));
            }
        }

        return new OrderResponse(
                order.getId(),
                order.getTotalAmount(),
                order.getStatus(),
                order.getCreatedAt(),
                itemResponses
        );
    }
}

