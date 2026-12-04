package com.saga.camel.inventory;

import com.saga.camel.inventory.domain.InventoryStockService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InventoryStockServiceTest {

    @Test
    void shouldReserveAndReleaseStockProperly() {
        InventoryStockService service = new InventoryStockService();
        assertEquals(5, service.getAvailableStock("PS5"));

        assertTrue(service.reserve("PS5", 2));
        assertEquals(3, service.getAvailableStock("PS5"));

        assertFalse(service.reserve("PS5", 4));
        assertEquals(3, service.getAvailableStock("PS5"));

        assertEquals(5, service.release("PS5", 2));
    }
}
