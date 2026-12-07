package com.saga.camel.inventory;

import com.saga.camel.inventory.domain.InventoryStockService;
import com.saga.camel.inventory.domain.ReleaseOutcome;
import com.saga.camel.inventory.domain.ReserveOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(PostgresTestcontainersConfiguration.class)
class InventoryStockServiceTest {

    @Autowired
    InventoryStockService service;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void resetStock() {
        jdbc.sql("DELETE FROM reservations").update();
        jdbc.sql("UPDATE products SET available_stock = 5 WHERE product_id = 'PS5'").update();
    }

    @Test
    void reservesAndReleasesStock() {
        assertEquals(ReserveOutcome.RESERVED, service.reserve("o1", "PS5", 2));
        assertEquals(3, service.getAvailableStock("PS5"));

        assertEquals(ReleaseOutcome.RELEASED, service.release("o1", "PS5", 2));
        assertEquals(5, service.getAvailableStock("PS5"));
    }

    @Test
    void repeatedReserveDoesNotReserveAgain() {
        assertEquals(ReserveOutcome.RESERVED, service.reserve("o1", "PS5", 2));
        assertEquals(ReserveOutcome.ALREADY_RESERVED, service.reserve("o1", "PS5", 2));
        assertEquals(3, service.getAvailableStock("PS5"));
    }

    @Test
    void repeatedReleaseReturnsStockOnlyOnce() {
        service.reserve("o1", "PS5", 2);
        assertEquals(ReleaseOutcome.RELEASED, service.release("o1", "PS5", 2));
        assertEquals(ReleaseOutcome.ALREADY_RELEASED, service.release("o1", "PS5", 2));
        assertEquals(5, service.getAvailableStock("PS5"));
    }

    @Test
    void releaseReturnsTheReservedQuantityNotTheRequestedOne() {
        service.reserve("o1", "PS5", 2);
        service.release("o1", "PS5", 4);
        assertEquals(5, service.getAvailableStock("PS5"));
    }

    @Test
    void insufficientStockLeavesNothingBehind() {
        assertEquals(ReserveOutcome.INSUFFICIENT_STOCK, service.reserve("o1", "PS5", 6));
        assertEquals(5, service.getAvailableStock("PS5"));
        assertEquals(0, jdbc.sql("SELECT count(*) FROM reservations").query(Integer.class).single());
    }

    @Test
    void releaseWithoutReservationReturnsNothingAndBlocksALateReserve() {
        assertEquals(ReleaseOutcome.NOTHING_TO_RELEASE, service.release("o1", "PS5", 2));
        assertEquals(5, service.getAvailableStock("PS5"));

        assertEquals(ReserveOutcome.ALREADY_RELEASED, service.reserve("o1", "PS5", 2));
        assertEquals(5, service.getAvailableStock("PS5"));
    }

    @Test
    void unknownProductIsInsufficientStock() {
        assertEquals(ReserveOutcome.INSUFFICIENT_STOCK, service.reserve("o1", "XBOX", 1));
        assertEquals(0, service.getAvailableStock("XBOX"));
        assertEquals(ReleaseOutcome.NOTHING_TO_RELEASE, service.release("o1", "XBOX", 1));
    }

    @Test
    void concurrentReservesNeverOversell() throws Exception {
        List<Callable<ReserveOutcome>> calls = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            String orderId = "c" + i;
            calls.add(() -> service.reserve(orderId, "PS5", 1));
        }
        int reserved = 0;
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (Future<ReserveOutcome> f : pool.invokeAll(calls)) {
                if (f.get() == ReserveOutcome.RESERVED) {
                    reserved++;
                }
            }
        }
        assertEquals(5, reserved);
        assertEquals(0, service.getAvailableStock("PS5"));
    }
}
