package com.orderflow.orderflow;

import com.orderflow.orderflow.dto.ErrorResponse;
import com.orderflow.orderflow.exception.GlobalExceptionHandler;
import com.orderflow.orderflow.exception.InactiveProductException;
import com.orderflow.orderflow.exception.InsufficientStockException;
import com.orderflow.orderflow.exception.InvalidOrderStatusException;
import com.orderflow.orderflow.exception.OrderNotFoundException;
import com.orderflow.orderflow.exception.ProductNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler exceptionHandler;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler();
    }

    @Test
    void handleProductNotFoundException_shouldReturn404() {
        ProductNotFoundException ex = new ProductNotFoundException(42L);

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleProductNotFoundException(ex);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(404, response.getBody().getStatus());
        assertEquals("Product Not Found", response.getBody().getError());
        assertEquals("Product not found with ID: 42", response.getBody().getMessages().get(0));
    }

    @Test
    void handleInsufficientStockException_shouldReturn400() {
        InsufficientStockException ex = new InsufficientStockException("Insufficient stock for product: Laptop");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleInsufficientStockException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Insufficient Stock", response.getBody().getError());
        assertEquals("Insufficient stock for product: Laptop", response.getBody().getMessages().get(0));
    }

    @Test
    void handleInactiveProductException_shouldReturn400() {
        InactiveProductException ex = new InactiveProductException(15L);

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleInactiveProductException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Inactive Product", response.getBody().getError());
        assertEquals("Product is inactive with ID: 15", response.getBody().getMessages().get(0));
    }

    @Test
    void handleIllegalArgumentException_shouldReturn400() {
        IllegalArgumentException ex = new IllegalArgumentException("Invalid parameter");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleIllegalArgumentException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Bad Request", response.getBody().getError());
        assertEquals("Invalid parameter", response.getBody().getMessages().get(0));
    }

    @Test
    void handleOrderNotFoundException_shouldReturn404() {
        OrderNotFoundException ex = new OrderNotFoundException(101L);

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleOrderNotFoundException(ex);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(404, response.getBody().getStatus());
        assertEquals("Order Not Found", response.getBody().getError());
        assertEquals("Order not found with ID: 101", response.getBody().getMessages().get(0));
    }

    @Test
    void handleInvalidOrderStatusException_shouldReturn400() {
        InvalidOrderStatusException ex = new InvalidOrderStatusException("Order with ID 101 cannot be cancelled because it is in CANCELLED status");

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleInvalidOrderStatusException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Invalid Order Status", response.getBody().getError());
        assertEquals("Order with ID 101 cannot be cancelled because it is in CANCELLED status", response.getBody().getMessages().get(0));
    }

    @Test
    void handleMethodArgumentTypeMismatchException_shouldReturn400() {
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "INVALID", com.orderflow.orderflow.model.OrderStatus.class, "status", null,
                new IllegalArgumentException("No enum constant")
        );

        ResponseEntity<ErrorResponse> response = exceptionHandler.handleMethodArgumentTypeMismatchException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(400, response.getBody().getStatus());
        assertEquals("Bad Request", response.getBody().getError());
        assertEquals("Invalid value 'INVALID' for parameter 'status'", response.getBody().getMessages().get(0));
    }
}
