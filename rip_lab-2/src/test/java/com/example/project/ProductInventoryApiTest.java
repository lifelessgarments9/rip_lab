package com.example.project;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(PostgresTestConfig.class)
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

    @Test
    void productCrudAndCaseInsensitiveCategory() throws Exception {
        String body = """
                {"name":"Milk","category":"Dairy","unit":"l","price":3.15}
                """;
        var result = mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString()).required("id").asLong();
        mockMvc.perform(get("/api/products/{id}", id))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Milk"));
        mockMvc.perform(put("/api/products/{id}", id).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("3.15", "4.99")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.price").value(4.99));
        mockMvc.perform(get("/api/products").param("category", " dAiRy "))
                .andExpect(jsonPath("$[0].id").value((int) id))
                .andExpect(jsonPath("$[0].price").value(4.99));
        mockMvc.perform(delete("/api/products/{id}", id)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/products/{id}", id)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products").param("category", "Dairy"))
                .andExpect(jsonPath("$.length()").value(0));
    }
}
