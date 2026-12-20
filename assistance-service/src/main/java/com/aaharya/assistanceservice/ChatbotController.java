package com.aaharya.assistanceservice;

import java.io.IOException;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/chatbot")
class ChatbotController {
    private final ChatbotService service;

    ChatbotController(ChatbotService service) { this.service = service; }

    @PostMapping("/message")
    Map<String,Object> message(@RequestBody ChatbotService.MessageRequest body,
                               @AuthenticationPrincipal Jwt jwt) {
        return service.message(body, jwt);
    }

    @PostMapping("/cart-action")
    Map<String,Object> cartAction(@RequestBody ChatbotService.CartAction body) {
        return service.validateCartAction(body);
    }

    @PostMapping(value="/transcribe", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Map<String,Object> transcribe(@RequestPart("audio") MultipartFile audio,
                                  @RequestParam("language") String language) throws IOException {
        return service.transcribe(audio, language);
    }
}
