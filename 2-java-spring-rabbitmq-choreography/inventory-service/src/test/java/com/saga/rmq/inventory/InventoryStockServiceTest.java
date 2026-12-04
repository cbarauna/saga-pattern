package com.saga.rmq.inventory;

import com.saga.rmq.inventory.domain.InventoryStockService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InventoryStockServiceTest {

    @Test
    void shouldReserveAndReleaseStockProperly() {
        InventoryStockService service = new InventoryStockService();
        assertEquals(5, service.getAvailableStock("PS5"));

        assertTrue(service.reserve("PS5", 3));
        assertEquals(2, service.getAvailableStock("PS5"));

        assertEquals(5, service.release("PS5", 3));
    }
}
