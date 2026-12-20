package com.aaharya.assistanceservice;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class ChatbotServiceTest {
    static class StubAi extends AiClient {
        Map<String,Object> response = Map.of();
        Map<String,Object> payload;
        String path;
        StubAi() { super("", "", 30000); }
        @Override Map<String,Object> call(String path, Map<String,Object> payload) {
            this.path=path; this.payload=payload; return response;
        }
    }

    static class StubCatalog implements CatalogClient {
        Map<String,Object> product = Map.of();
        @Override public List<Map<String,Object>> search(Map<String,String> filters) { return List.of(); }
        @Override public Map<String,Object> product(String id) { return product; }
    }

    private static class StubOrders implements OrdersClient {
        @Override public List<Map<String,Object>> customerOrders(String user, String authorization) { return List.of(); }
        @Override public Map<String,Object> customerOrder(String id, String authorization) { return Map.of(); }
    }

    private static class StubShopping implements ShoppingClient {
        @Override public Map<String,Object> wishlist(String authorization) { return Map.of("items", List.of()); }
        @Override public List<Map<String,Object>> coupons() { return List.of(); }
        @Override public Map<String,Object> validateCoupon(Map<String,Object> body) { return Map.of(); }
    }

    @Test
    void generalMessageUsesExistingAiInterpretAndRespondContracts() {
        var ai = new StubAi();
        ai.response=Map.of("intent", "general", "filters", Map.of());
        var result = new ChatbotService(ai, new StubCatalog(), new StubOrders(), new StubShopping())
            .message(new ChatbotService.MessageRequest("Hi", List.of(), List.of(), Map.of(), null), null);
        assertEquals("general", result.get("intent"));
        assertTrue(result.containsKey("answer"));
        assertEquals("/interpret", ai.path);
    }

    @Test
    void voiceInputUsesAiTranscriptionContract() throws Exception {
        var ai = new StubAi();
        ai.response=Map.of("transcript", "  Find a saree  ");
        var audio = new MockMultipartFile("audio", "voice.wav", "audio/wav", new byte[]{1, 2, 3});
        assertEquals("Find a saree", new ChatbotService(ai, new StubCatalog(), new StubOrders(), new StubShopping())
            .transcribe(audio, "en").get("transcript"));
        assertEquals("/transcribe", ai.path);
        assertEquals("en", ai.payload.get("language"));
        assertEquals("audio/wav", ai.payload.get("mime_type"));
    }

    @Test
    void cartActionRequiresSelectionWhenProductHasMultipleSizes() {
        var catalog = new StubCatalog();
        catalog.product=Map.of("_id", "0123456789abcdef01234567", "name", "Saree",
            "price", 1000, "stock", 5, "sizes", List.of("S", "M"), "colors", List.of("Red"));
        var result = new ChatbotService(new StubAi(), catalog, new StubOrders(), new StubShopping())
            .validateCartAction(new ChatbotService.CartAction("add", "0123456789abcdef01234567", 1,
            null, null, List.of()));
        assertEquals(Boolean.FALSE, result.get("valid"));
        assertEquals(Boolean.TRUE, result.get("needsSelection"));
        assertEquals(List.of("S", "M"), result.get("sizeOptions"));
    }
}
