package com.example.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProductInventoryApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void rejectsInvalidProductAndPreventsRemovingMoreThanAvailable() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": " ",
                                  "category": "Fruit",
                                  "unit": "kg",
                                  "price": 2.50
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").exists());

        MvcResult created = mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Apples",
                                  "description": "Fresh apples",
                                  "category": "Fruit",
                                  "unit": "kg",
                                  "price": 2.50
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode product = objectMapper.readTree(created.getResponse().getContentAsString());
        long productId = product.get("id").asLong();

        mockMvc.perform(post("/api/products/{id}/inventory/add", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouse": "Central",
                                  "quantity": 3.500
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(3.5));

        mockMvc.perform(post("/api/products/{id}/inventory/remove", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "warehouse": "Central",
                                  "quantity": 4
                                }
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/products/{id}/inventory", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].quantity").value(3.5));
    }
}
