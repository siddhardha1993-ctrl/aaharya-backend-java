package com.aaharya.catalogservice;
import com.aaharya.security.ApiError;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.ObjectMapper;
@RestController @RequestMapping("/reviews")
class ReviewController {
    private final ReviewService reviews;
    private final ObjectMapper json;
    ReviewController(ReviewService reviews,ObjectMapper json) { this.reviews=reviews; this.json=json; }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> create(@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) {
        requireFields(body,Set.of("product","order","rating","title","comment","images"));
        requireTypes(body,true);
        return reviews.create(bind(body,ReviewService.Create.class),jwt.getSubject());
    }
    @GetMapping("/product/{id}")
    Map<String,Object> list(@PathVariable String id,@RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int skip) { return reviews.list(id,limit,skip); }
    @GetMapping("/product/{id}/rating")
    Map<String,Object> rating(@PathVariable String id) { return reviews.summary(id); }
    @GetMapping("/order/{id}")
    List<Map<String,Object>> order(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return reviews.byOrder(id,jwt.getSubject()); }
    @PutMapping("/{id}")
    Map<String,Object> update(@PathVariable String id,@RequestBody Map<String,Object> body,@AuthenticationPrincipal Jwt jwt) {
        requireFields(body,Set.of("rating","title","comment","images"));
        requireTypes(body,false);
        return reviews.change(id,jwt.getSubject(),bind(body,ReviewService.Input.class),false);
    }
    @DeleteMapping("/{id}")
    Map<String,Object> delete(@PathVariable String id,@AuthenticationPrincipal Jwt jwt) { return reviews.change(id,jwt.getSubject(),null,true); }

    private static void requireFields(Map<String,Object> body,Set<String> allowed) {
        if(body==null) throw ApiError.bad("Invalid review payload");
        for(String field:body.keySet()) if(!allowed.contains(field))
            throw ApiError.bad("property "+field+" should not exist");
    }
    private static void requireTypes(Map<String,Object> body,boolean creating) {
        if(creating && (!body.containsKey("product") || !body.containsKey("order") || !body.containsKey("rating")))
            throw ApiError.bad("product, order and rating are required");
        for(String field:List.of("product","order","title","comment")) {
            Object value=body.get(field);
            if(value!=null && !(value instanceof String)) throw ApiError.bad(field+" must be a string");
        }
        Object rating=body.get("rating");
        if(rating!=null && (!(rating instanceof Number n) || n.doubleValue()!=n.intValue()))
            throw ApiError.bad("rating must be an integer number");
        Object images=body.get("images");
        if(images!=null && (!(images instanceof List<?> list) || list.stream().anyMatch(item -> !(item instanceof String))))
            throw ApiError.bad("images must be an array of strings");
    }
    private <T> T bind(Map<String,Object> body,Class<T> type) {
        try { return json.convertValue(body,type); }
        catch(RuntimeException error) { throw ApiError.bad("Invalid review payload"); }
    }
}
