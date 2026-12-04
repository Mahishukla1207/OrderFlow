package com.orderflow.orderflow;

import com.orderflow.orderflow.model.Order;
import com.orderflow.orderflow.model.OrderItem;
import com.orderflow.orderflow.model.OrderStatus;
import com.orderflow.orderflow.model.Product;
import com.orderflow.orderflow.repository.OrderRepository;
import com.orderflow.orderflow.repository.ProductRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class OrderRepositoryTest {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ProductRepository productRepository;

    @Test
    void shouldSaveAndRetrieveOrderWithItems() {
        Product product = new Product(null, "Test Product", "Description", new BigDecimal("100.00"), 10, true);
        product = productRepository.save(product);

        Order order = new Order(new BigDecimal("200.00"), OrderStatus.PENDING, LocalDateTime.now());
        OrderItem item = new OrderItem(product, 2, new BigDecimal("100.00"), new BigDecimal("200.00"));
        order.addOrderItem(item);

        Order savedOrder = orderRepository.save(order);

        assertNotNull(savedOrder.getId());
        Optional<Order> fetched = orderRepository.findById(savedOrder.getId());
        assertTrue(fetched.isPresent());
        assertEquals(1, fetched.get().getOrderItems().size());
        assertEquals(OrderStatus.PENDING, fetched.get().getStatus());
        assertEquals(new BigDecimal("200.00"), fetched.get().getTotalAmount());
    }

    @Test
    void shouldFindOrdersByStatus() {
        Order order = new Order(new BigDecimal("50.00"), OrderStatus.CONFIRMED, LocalDateTime.now());
        Order savedOrder = orderRepository.save(order);

        List<Order> confirmedOrders = orderRepository.findByStatus(OrderStatus.CONFIRMED);
        assertFalse(confirmedOrders.isEmpty());
        assertTrue(confirmedOrders.stream().anyMatch(o -> o.getId().equals(savedOrder.getId())));
    }

    @Test
    void shouldFindOrderByIdWithPessimisticLock() {
        Order order = new Order(new BigDecimal("150.00"), OrderStatus.PENDING, LocalDateTime.now());
        Order savedOrder = orderRepository.save(order);

        Optional<Order> fetched = orderRepository.findByIdWithPessimisticLock(savedOrder.getId());
        assertTrue(fetched.isPresent());
        assertEquals(savedOrder.getId(), fetched.get().getId());
        assertEquals(OrderStatus.PENDING, fetched.get().getStatus());
    }

    @Test
    void shouldFindOrdersByStatusWithPaginationAndFetchItems() {
        Product product = productRepository.save(
                new Product(null, "Monitor", "4K Display", new BigDecimal("300.00"), 10, true)
        );

        Order pending1 = new Order(new BigDecimal("300.00"), OrderStatus.PENDING, LocalDateTime.now().minusHours(2));
        pending1.addOrderItem(new OrderItem(product, 1, new BigDecimal("300.00"), new BigDecimal("300.00")));
        orderRepository.save(pending1);

        Order pending2 = new Order(new BigDecimal("600.00"), OrderStatus.PENDING, LocalDateTime.now().minusHours(1));
        pending2.addOrderItem(new OrderItem(product, 2, new BigDecimal("300.00"), new BigDecimal("600.00")));
        orderRepository.save(pending2);

        Order cancelled = new Order(new BigDecimal("300.00"), OrderStatus.CANCELLED, LocalDateTime.now());
        cancelled.addOrderItem(new OrderItem(product, 1, new BigDecimal("300.00"), new BigDecimal("300.00")));
        orderRepository.save(cancelled);

        Page<Order> page = orderRepository.findByStatus(
                OrderStatus.PENDING,
                PageRequest.of(0, 1, Sort.by(Sort.Direction.DESC, "createdAt"))
        );

        assertEquals(1, page.getContent().size());
        assertEquals(pending2.getId(), page.getContent().get(0).getId());
        assertTrue(page.getTotalElements() >= 2);

        List<Order> loadedWithItems = orderRepository.findAllByIdInWithItems(
                List.of(pending1.getId(), pending2.getId())
        );
        assertEquals(2, loadedWithItems.size());
        assertTrue(loadedWithItems.stream().allMatch(o -> !o.getOrderItems().isEmpty()));
    }
}
