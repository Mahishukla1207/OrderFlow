package com.orderflow.orderflow.controller;

import com.orderflow.orderflow.dto.OrderItemResponse;
import com.orderflow.orderflow.dto.OrderRequest;
import com.orderflow.orderflow.dto.OrderResponse;
import com.orderflow.orderflow.dto.PagedResponse;
import com.orderflow.orderflow.exception.InactiveProductException;
import com.orderflow.orderflow.exception.InsufficientStockException;
import com.orderflow.orderflow.exception.InvalidOrderStatusException;
import com.orderflow.orderflow.exception.OrderNotFoundException;
import com.orderflow.orderflow.exception.ProductNotFoundException;
import com.orderflow.orderflow.model.OrderStatus;
import com.orderflow.orderflow.service.OrderService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.orderflow.orderflow.config.TestCacheConfiguration;
import org.springframework.context.annotation.Import;

@WebMvcTest(OrderController.class)
@Import(TestCacheConfiguration.class)
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    @Test
    void placeOrder_shouldReturnCreatedWhenRequestIsValid() throws Exception {
        // Arrange
        OrderItemResponse itemResponse = new OrderItemResponse(
                1L, 10L, "Gaming Keyboard", 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")
        );
        OrderResponse orderResponse = new OrderResponse(
                100L, new BigDecimal("2400.00"), OrderStatus.PENDING, LocalDateTime.now(), List.of(itemResponse)
        );

        when(orderService.placeOrder(any(OrderRequest.class))).thenReturn(orderResponse);

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": 10,
                                            "quantity": 2
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.totalAmount").value(2400.00))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].id").value(1))
                .andExpect(jsonPath("$.items[0].productId").value(10))
                .andExpect(jsonPath("$.items[0].productName").value("Gaming Keyboard"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].unitPrice").value(1200.00))
                .andExpect(jsonPath("$.items[0].subtotal").value(2400.00));

        verify(orderService).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnBadRequestWhenItemsListIsEmpty() throws Exception {
        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": []
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.messages").isArray())
                .andExpect(jsonPath("$.messages").isNotEmpty());

        verify(orderService, never()).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnBadRequestWhenProductIdIsInvalid() throws Exception {
        // Act & Assert (negative productId and zero quantity)
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": -5,
                                            "quantity": 0
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.messages").isArray());

        verify(orderService, never()).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnBadRequestWhenItemHasNullProductId() throws Exception {
        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": null,
                                            "quantity": 2
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Validation Failed"));

        verify(orderService, never()).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnNotFoundWhenProductNotFoundExceptionThrown() throws Exception {
        // Arrange
        when(orderService.placeOrder(any(OrderRequest.class)))
                .thenThrow(new ProductNotFoundException(99L));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": 99,
                                            "quantity": 1
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Product Not Found"))
                .andExpect(jsonPath("$.messages[0]").value("Product not found with ID: 99"));

        verify(orderService).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnBadRequestWhenInsufficientStockExceptionThrown() throws Exception {
        // Arrange
        when(orderService.placeOrder(any(OrderRequest.class)))
                .thenThrow(new InsufficientStockException("Insufficient stock for product: Gaming Keyboard"));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": 10,
                                            "quantity": 50
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Insufficient Stock"))
                .andExpect(jsonPath("$.messages[0]").value("Insufficient stock for product: Gaming Keyboard"));

        verify(orderService).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnBadRequestWhenInactiveProductExceptionThrown() throws Exception {
        // Arrange
        when(orderService.placeOrder(any(OrderRequest.class)))
                .thenThrow(new InactiveProductException(10L));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": 10,
                                            "quantity": 1
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Inactive Product"))
                .andExpect(jsonPath("$.messages[0]").value("Product is inactive with ID: 10"));

        verify(orderService).placeOrder(any(OrderRequest.class));
    }

    @Test
    void placeOrder_shouldReturnBadRequestWhenDuplicateProductIdExceptionThrown() throws Exception {
        // Arrange - Service detects duplicate product IDs
        when(orderService.placeOrder(any(OrderRequest.class)))
                .thenThrow(new IllegalArgumentException("Duplicate product ID found in order request: 10"));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "items": [
                                        {
                                            "productId": 10,
                                            "quantity": 1
                                        },
                                        {
                                            "productId": 10,
                                            "quantity": 2
                                        }
                                    ]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.messages[0]").value("Duplicate product ID found in order request: 10"));

        verify(orderService).placeOrder(any(OrderRequest.class));
    }

    @Test
    void getOrderById_shouldReturnOkWhenOrderExists() throws Exception {
        // Arrange
        OrderItemResponse itemResponse = new OrderItemResponse(
                1L, 10L, "Gaming Keyboard", 1, new BigDecimal("1200.00"), new BigDecimal("1200.00")
        );
        OrderResponse orderResponse = new OrderResponse(
                50L, new BigDecimal("1200.00"), OrderStatus.CONFIRMED, LocalDateTime.now(), List.of(itemResponse)
        );

        when(orderService.getOrderById(50L)).thenReturn(Optional.of(orderResponse));

        // Act & Assert
        mockMvc.perform(get("/api/v1/orders/50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.totalAmount").value(1200.00))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].productName").value("Gaming Keyboard"));

        verify(orderService).getOrderById(50L);
    }

    @Test
    void getOrderById_shouldReturnNotFoundWhenOrderDoesNotExist() throws Exception {
        // Arrange
        when(orderService.getOrderById(eq(999L))).thenReturn(Optional.empty());

        // Act & Assert
        mockMvc.perform(get("/api/v1/orders/999"))
                .andExpect(status().isNotFound());

        verify(orderService).getOrderById(999L);
    }

    @Test
    void cancelOrder_shouldReturnOkWhenOrderIsPending() throws Exception {
        // Arrange
        OrderItemResponse itemResponse = new OrderItemResponse(
                1L, 10L, "Gaming Keyboard", 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")
        );
        OrderResponse orderResponse = new OrderResponse(
                100L, new BigDecimal("2400.00"), OrderStatus.CANCELLED, LocalDateTime.now(), List.of(itemResponse)
        );

        when(orderService.cancelOrder(100L)).thenReturn(orderResponse);

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders/100/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.totalAmount").value(2400.00))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].productName").value("Gaming Keyboard"));

        verify(orderService).cancelOrder(100L);
    }

    @Test
    void cancelOrder_shouldReturnNotFoundWhenOrderDoesNotExist() throws Exception {
        // Arrange
        when(orderService.cancelOrder(999L)).thenThrow(new OrderNotFoundException(999L));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders/999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Order Not Found"))
                .andExpect(jsonPath("$.messages[0]").value("Order not found with ID: 999"));

        verify(orderService).cancelOrder(999L);
    }

    @Test
    void cancelOrder_shouldReturnBadRequestWhenOrderIsNotPending() throws Exception {
        // Arrange
        when(orderService.cancelOrder(100L))
                .thenThrow(new InvalidOrderStatusException("Order with ID 100 cannot be cancelled because it is in CANCELLED status"));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders/100/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Invalid Order Status"))
                .andExpect(jsonPath("$.messages[0]").value("Order with ID 100 cannot be cancelled because it is in CANCELLED status"));

        verify(orderService).cancelOrder(100L);
    }

    @Test
    void cancelOrder_shouldReturnBadRequestWhenIdIsInvalid() throws Exception {
        // Arrange
        when(orderService.cancelOrder(-1L))
                .thenThrow(new IllegalArgumentException("Order ID must be a positive number"));

        // Act & Assert
        mockMvc.perform(post("/api/v1/orders/-1/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.messages[0]").value("Order ID must be a positive number"));

        verify(orderService).cancelOrder(-1L);
    }

    @Test
    void getOrders_shouldReturnPaginatedOrdersWithDefaultPageableWhenNoParamsProvided() throws Exception {
        // Arrange
        OrderItemResponse itemResponse = new OrderItemResponse(
                1L, 10L, "Gaming Keyboard", 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")
        );
        OrderResponse orderResponse = new OrderResponse(
                100L, new BigDecimal("2400.00"), OrderStatus.PENDING, LocalDateTime.now(), List.of(itemResponse)
        );
        PagedResponse<OrderResponse> pagedResponse = new PagedResponse<>(
                List.of(orderResponse), 0, 10, 1L, 1, true, true
        );

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        when(orderService.getOrders(isNull(), pageableCaptor.capture())).thenReturn(pagedResponse);

        // Act & Assert
        mockMvc.perform(get("/api/v1/orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(100))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true));

        Pageable capturedPageable = pageableCaptor.getValue();
        assertEquals(0, capturedPageable.getPageNumber());
        assertEquals(10, capturedPageable.getPageSize());
        assertEquals(Sort.by(Sort.Direction.DESC, "createdAt"), capturedPageable.getSort());
    }

    @Test
    void getOrders_shouldPassStatusAndPaginationParamsToService() throws Exception {
        // Arrange
        OrderResponse orderResponse = new OrderResponse(
                101L, new BigDecimal("500.00"), OrderStatus.PENDING, LocalDateTime.now(), List.of()
        );
        PagedResponse<OrderResponse> pagedResponse = new PagedResponse<>(
                List.of(orderResponse), 1, 5, 8L, 2, false, true
        );

        Pageable expectedPageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.ASC, "totalAmount"));
        when(orderService.getOrders(eq(OrderStatus.PENDING), eq(expectedPageable))).thenReturn(pagedResponse);

        // Act & Assert
        mockMvc.perform(get("/api/v1/orders")
                        .param("status", "PENDING")
                        .param("page", "1")
                        .param("size", "5")
                        .param("sort", "totalAmount,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(101))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true));

        verify(orderService).getOrders(eq(OrderStatus.PENDING), eq(expectedPageable));
    }

    @Test
    void getOrders_shouldReturnBadRequestWhenStatusIsInvalid() throws Exception {
        // Act & Assert
        mockMvc.perform(get("/api/v1/orders")
                        .param("status", "INVALID_STATUS"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.messages").isArray());

        verify(orderService, never()).getOrders(any(), any());
    }

    @Test
    void confirmOrder_shouldReturnOkWhenOrderIsPending() throws Exception {
        // Arrange
        OrderItemResponse itemResponse = new OrderItemResponse(
                1L, 10L, "Gaming Keyboard", 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")
        );
        OrderResponse orderResponse = new OrderResponse(
                100L, new BigDecimal("2400.00"), OrderStatus.CONFIRMED, LocalDateTime.now(), List.of(itemResponse)
        );

        when(orderService.confirmOrder(100L)).thenReturn(orderResponse);

        // Act & Assert
        mockMvc.perform(patch("/api/v1/orders/100/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.totalAmount").value(2400.00))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].productName").value("Gaming Keyboard"));

        verify(orderService).confirmOrder(100L);
    }

    @Test
    void confirmOrder_shouldReturnNotFoundWhenOrderDoesNotExist() throws Exception {
        when(orderService.confirmOrder(999L)).thenThrow(new OrderNotFoundException(999L));

        mockMvc.perform(patch("/api/v1/orders/999/confirm"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Order Not Found"))
                .andExpect(jsonPath("$.messages[0]").value("Order not found with ID: 999"));

        verify(orderService).confirmOrder(999L);
    }

    @Test
    void confirmOrder_shouldReturnBadRequestWhenOrderStatusIsInvalid() throws Exception {
        when(orderService.confirmOrder(100L))
                .thenThrow(new InvalidOrderStatusException("Order with ID 100 cannot be confirmed because it is in CANCELLED status"));

        mockMvc.perform(patch("/api/v1/orders/100/confirm"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Invalid Order Status"))
                .andExpect(jsonPath("$.messages[0]").value("Order with ID 100 cannot be confirmed because it is in CANCELLED status"));

        verify(orderService).confirmOrder(100L);
    }

    @Test
    void confirmOrder_shouldReturnBadRequestWhenIdIsInvalid() throws Exception {
        when(orderService.confirmOrder(-1L))
                .thenThrow(new IllegalArgumentException("Order ID must be a positive number"));

        mockMvc.perform(patch("/api/v1/orders/-1/confirm"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.messages[0]").value("Order ID must be a positive number"));

        verify(orderService).confirmOrder(-1L);
    }

    @Test
    void completeOrder_shouldReturnOkWhenOrderIsConfirmed() throws Exception {
        // Arrange
        OrderItemResponse itemResponse = new OrderItemResponse(
                1L, 10L, "Gaming Keyboard", 2, new BigDecimal("1200.00"), new BigDecimal("2400.00")
        );
        OrderResponse orderResponse = new OrderResponse(
                100L, new BigDecimal("2400.00"), OrderStatus.COMPLETED, LocalDateTime.now(), List.of(itemResponse)
        );

        when(orderService.completeOrder(100L)).thenReturn(orderResponse);

        // Act & Assert
        mockMvc.perform(patch("/api/v1/orders/100/complete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.totalAmount").value(2400.00))
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items[0].productName").value("Gaming Keyboard"));

        verify(orderService).completeOrder(100L);
    }

    @Test
    void completeOrder_shouldReturnNotFoundWhenOrderDoesNotExist() throws Exception {
        when(orderService.completeOrder(999L)).thenThrow(new OrderNotFoundException(999L));

        mockMvc.perform(patch("/api/v1/orders/999/complete"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Order Not Found"))
                .andExpect(jsonPath("$.messages[0]").value("Order not found with ID: 999"));

        verify(orderService).completeOrder(999L);
    }

    @Test
    void completeOrder_shouldReturnBadRequestWhenOrderStatusIsInvalid() throws Exception {
        when(orderService.completeOrder(100L))
                .thenThrow(new InvalidOrderStatusException("Order with ID 100 cannot be completed because it is in PENDING status"));

        mockMvc.perform(patch("/api/v1/orders/100/complete"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Invalid Order Status"))
                .andExpect(jsonPath("$.messages[0]").value("Order with ID 100 cannot be completed because it is in PENDING status"));

        verify(orderService).completeOrder(100L);
    }

    @Test
    void completeOrder_shouldReturnBadRequestWhenIdIsInvalid() throws Exception {
        when(orderService.completeOrder(-1L))
                .thenThrow(new IllegalArgumentException("Order ID must be a positive number"));

        mockMvc.perform(patch("/api/v1/orders/-1/complete"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.messages[0]").value("Order ID must be a positive number"));

        verify(orderService).completeOrder(-1L);
    }
}
