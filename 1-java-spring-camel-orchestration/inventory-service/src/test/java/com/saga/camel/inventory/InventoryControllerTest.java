package com.saga.camel.inventory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainersConfiguration.class)
class InventoryControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void resetStock() {
        jdbc.sql("DELETE FROM reservations").update();
        jdbc.sql("UPDATE products SET available_stock = 5 WHERE product_id = 'PS5'").update();
    }

    @Test
    void mapsOutcomesToHttpStatuses() throws Exception {
        post("/inventory/reserve", "o1", 2).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.availableStock").value(3));
        post("/inventory/reserve", "o1", 2).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ALREADY_RESERVED"));
        post("/inventory/reserve", "o2", 9).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value("INSUFFICIENT_STOCK"));

        post("/inventory/release", "o1", 2).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.availableStock").value(5));
        post("/inventory/reserve", "o1", 2).andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("ALREADY_RELEASED"));

        mvc.perform(get("/inventory/PS5")).andExpect(status().isOk())
                .andExpect(jsonPath("$.availableStock").value(5));
    }

    private org.springframework.test.web.servlet.ResultActions post(String path, String orderId, int quantity)
            throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"orderId":"%s","productId":"PS5","quantity":%d}""".formatted(orderId, quantity)));
    }
}
